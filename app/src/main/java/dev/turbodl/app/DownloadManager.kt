package dev.turbodl.app

import android.content.Context
import dev.turbodl.core.AdaptiveConcurrencyMode
import dev.turbodl.core.DnsMode
import dev.turbodl.core.DownloadRequest
import dev.turbodl.core.HttpVersionPolicy
import dev.turbodl.core.ProxyMode
import dev.turbodl.core.ProxyType
import dev.turbodl.core.TaskProgress
import dev.turbodl.core.TurboConfig
import dev.turbodl.core.TurboEvent
import dev.turbodl.plugin.bootstrap.TurboBootstrap
import dev.turbodl.plugin.hls.HlsPlugin
import dev.turbodl.plugin.js.JsPluginLoaderPlugin
import dev.turbodl.plugin.parser.PlatformParserPlugin
import dev.turbodl.plugin.runtime.Plugin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** 运行期任务视图模型（UI 直接观察）。 */
data class TaskView(
    val taskId: Long,
    val url: String,
    val fileName: String,
    val destPath: String,
    val state: String,
    val downloaded: Long,
    val total: Long,
    val speed: Long,
    val connections: Int,
    val etaMillis: Long,
    val error: String?,
    val createdAt: Long = System.currentTimeMillis(),
    /** false = 从磁盘恢复的历史记录，引擎中已无此任务，只能重新提交 */
    val resumable: Boolean = true,
)

/**
 * 下载引擎门面：进程级单例，前台服务与 UI 共用同一个 TurboClient。
 * 装配官方全部可选插件：HLS / JS 加载器 / 平台解析器。
 */
object DownloadManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var boot: TurboBootstrap? = null
    private var settings: SettingsStore? = null
    private var store: TaskStore? = null

    private val views = ConcurrentHashMap<Long, TaskView>()
    /** 用户已删除的任务 id：引擎收尾时仍可能推送事件，凭此忽略，避免卡片复活 */
    private val removedIds = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()
    private val _tasks = MutableStateFlow<List<TaskView>>(emptyList())
    val tasks: StateFlow<List<TaskView>> = _tasks.asStateFlow()

    private val _activeCount = MutableStateFlow(0)
    val activeCount: StateFlow<Int> = _activeCount.asStateFlow()

    private val _pluginInfo = MutableStateFlow("")
    val pluginInfo: StateFlow<String> = _pluginInfo.asStateFlow()

    val client get() = boot?.client

    fun init(context: Context) {
        if (boot != null) return
        val app = context.applicationContext
        // 官方 native 引擎（HTTP/3、BitTorrent、SFTP、Metalink、DASH 全在此）
        NativeEngine.init(app)
        val s = SettingsStore(app)
        settings = s
        store = TaskStore(app)
        rebuild(s)
        restore()
    }

    /** 按当前设置构建 TurboConfig（覆盖官方全部 50 个可调项）。 */
    private fun buildConfig(s: SettingsStore): TurboConfig = TurboConfig(
        maxConnectionsPerTask = s.maxConnectionsPerTask,
        maxConcurrentTasks = s.maxConcurrentTasks,
        maxTotalConnections = s.maxTotalConnections,
        globalSpeedLimitBytesPerSec = s.globalSpeedLimitKBps.toLong() * 1024L,
        maxRetries = s.maxRetries,
        dynamicSegmentation = s.dynamicSegmentation,
        tailAssist = s.tailAssist,
        tailAssistMinBytes = s.tailAssistMinKB.toLong() * 1024L,
        maxSplitsPerSegment = s.maxSplitsPerSegment,
        overlapMerge = s.overlapMerge,
        bufferedSegmentWrite = s.bufferedSegmentWrite,
        minSegmentSize = s.minSegmentSizeKB.toLong() * 1024L,
        blockSize = s.blockSizeKB.toLong() * 1024L,
        segmentsPerConnection = s.segmentsPerConnection,
        maxSegmentsPerTask = s.maxSegmentsPerTask,
        backpressureConsecutiveFailures = s.backpressureConsecutiveFailures,
        proxy = buildProxy(s),
        dns = buildDns(s),
        trustAllCerts = s.trustAllCerts,
        connectTimeoutMs = s.connectTimeoutMs,
        readTimeoutMs = s.readTimeoutMs,
        userAgent = s.userAgent,
        maxIdleConnections = s.maxIdleConnections,
        maxConnectionsPerHost = s.maxConnectionsPerHost,
        keepAliveSeconds = s.keepAliveSeconds.toLong(),
        forceHttp1 = s.forceHttp1,
        httpVersionPolicy = when (s.httpVersionPolicy.uppercase()) {
            "AUTO" -> HttpVersionPolicy.AUTO
            "FORCE_HTTP1", "HTTP1" -> HttpVersionPolicy.FORCE_HTTP1
            "FORCE_HTTP2", "HTTP2" -> HttpVersionPolicy.FORCE_HTTP2
            else -> HttpVersionPolicy.UNSET
        },
        workDir = s.workDir.trim().takeIf { it.isNotBlank() }?.let { File(it) },
        warmUpConnections = s.warmUpConnections,
        warmUpConnectionCount = s.warmUpConnectionCount,
        slowStart = s.slowStart,
        slowStartInitial = s.slowStartInitial,
        adaptiveConcurrency = s.adaptiveConcurrency,
        adaptiveConcurrencyMode = if (s.adaptiveConcurrencyMode.uppercase() == "UPWARD")
            AdaptiveConcurrencyMode.UPWARD else AdaptiveConcurrencyMode.DOWNWARD,
        warmUpMaxParallel = s.warmUpMaxParallel,
        skipProbeWhenSizeKnown = s.skipProbeWhenSizeKnown,
        trustWeakValidator = s.trustWeakValidator,
        ioBufferSize = s.ioBufferSizeKB * 1024,
        ioBufferTotalBudgetBytes = s.ioBufferTotalBudgetMB * 1024 * 1024,
        useDirectIoBuffers = s.useDirectIoBuffers,
        progressIntervalMs = s.progressIntervalMs.toLong(),
        probeTimeoutMs = s.probeTimeoutMs,
        probeRetries = s.probeRetries,
        stallTimeoutMs = s.stallTimeoutMs,
        maxStallRecoveries = s.maxStallRecoveries,
        warmUpTimeoutMs = s.warmUpTimeoutMs,
    )

    private fun buildProxy(s: SettingsStore): ProxyMode = when (s.proxyMode.lowercase()) {
        "system" -> ProxyMode.System
        "manual", "http", "socks" -> if (s.proxyHost.isNotBlank() && s.proxyPort > 0) {
            val type = if (s.proxyMode.lowercase() == "socks") ProxyType.SOCKS else ProxyType.HTTP
            ProxyMode.Manual(
                type = type,
                host = s.proxyHost,
                port = s.proxyPort,
                username = s.proxyUser.ifBlank { null },
                password = s.proxyPass.ifBlank { null },
            )
        } else ProxyMode.Direct
        else -> ProxyMode.Direct
    }

    /** 解析 DNS 设置：system / static / doh。 */
    private fun buildDns(s: SettingsStore): DnsMode = when (s.dnsMode.lowercase()) {
        "static", "hosts" -> {
            val map = mutableMapOf<String, List<String>>()
            for (line in s.dnsHosts.lines()) {
                val parts = line.trim().split(Regex("\\s+"))
                if (parts.size >= 2 && parts[0].isNotBlank() && !parts[0].startsWith("#")) {
                    map[parts[0]] = parts.drop(1).filter { it.isNotBlank() }
                }
            }
            if (map.isEmpty()) DnsMode.System else DnsMode.StaticHosts(map)
        }
        "doh" -> s.dnsDohUrl.trim().takeIf { it.startsWith("http") }
            ?.let { DnsMode.DoH(it) } ?: DnsMode.System
        else -> DnsMode.System
    }

    private fun buildPlugins(s: SettingsStore, cfg: TurboConfig): List<Plugin> {
        val list = mutableListOf<Plugin>()
        if (s.useHls) list.add(HlsPlugin())
        if (s.useParser) list.add(PlatformParserPlugin())
        if (s.useJsLoader) list.add(JsPluginLoaderPlugin(cfg))
        return list
    }

    /** 按当前设置重建引擎（设置变更后调用）。 */
    fun rebuild(s: SettingsStore) {
        runCatching { boot?.shutdown() }
        // 引擎重建会丢弃所有在跑的任务：把它们标成失败保留在列表里，而不是静默消失
        val interrupted = views.keys.toList()
        for (id in interrupted) {
            val cur = views[id] ?: continue
            if (cur.isRunning()) {
                views[id] = cur.copy(
                    state = "FAILED",
                    speed = 0,
                    error = "引擎已按新设置重建，此任务已中断，可点重试继续",
                )
            }
        }
        val cfg = buildConfig(s)
        val plugins = buildPlugins(s, cfg)
        val b = TurboBootstrap.create(config = cfg, extraPlugins = plugins)
        boot = b
        _pluginInfo.value = "插件：" + (plugins.map { it.name }.joinToString(" / ").ifBlank { "无" })
        observe(b)
        publish()
    }

    /** 从磁盘恢复上次的任务列表（重启后调用）。 */
    private fun restore() {
        val s = store ?: return
        for (r in s.load()) {
            val id = r.id.toLongOrNull() ?: continue
            if (views.containsKey(id)) continue
            val wasRunning = r.state == "QUEUED" || r.state == "PROBING" ||
                r.state == "DOWNLOADING" || r.state == "MERGING"
            views[id] = TaskView(
                taskId = id,
                url = r.url,
                fileName = r.fileName,
                destPath = r.destPath,
                state = if (wasRunning) "FAILED" else r.state,
                downloaded = r.downloadedBytes,
                total = r.totalBytes,
                speed = 0,
                connections = 0,
                etaMillis = -1,
                error = if (wasRunning) "上次退出时未完成，可点重试继续" else r.error,
                createdAt = r.createdAt,
                resumable = false,
            )
        }
        publish()
    }

    private fun observe(b: TurboBootstrap) {
        scope.launch {
            b.client.events.collect { ev ->
                when (ev) {
                    is TurboEvent.Created -> upsert(
                        TaskView(
                            taskId = ev.taskId,
                            url = ev.request.url,
                            fileName = ev.request.destination.name,
                            destPath = ev.request.destination.absolutePath,
                            state = "QUEUED",
                            downloaded = 0,
                            total = -1,
                            speed = 0,
                            connections = 0,
                            etaMillis = -1,
                            error = null,
                            createdAt = System.currentTimeMillis(),
                        )
                    )
                    is TurboEvent.Progress -> applyProgress(ev.progress)
                    is TurboEvent.StateChanged -> patch(ev.taskId) { it.copy(state = ev.state.name) }
                    is TurboEvent.Completed -> patch(ev.taskId) {
                        it.copy(
                            state = "COMPLETED",
                            downloaded = ev.totalBytes,
                            total = ev.totalBytes,
                            speed = 0,
                            etaMillis = 0,
                        )
                    }
                    is TurboEvent.Failed -> patch(ev.taskId) {
                        it.copy(state = "FAILED", error = ev.reason, speed = 0)
                    }
                    else -> Unit
                }
                refreshCounters()
            }
        }
    }

    private fun applyProgress(p: TaskProgress) {
        // 用户已删除 / 取消的任务：引擎收尾阶段仍可能推来进度，必须无视，否则卡片会重新冒出来
        if (removedIds.contains(p.taskId)) return
        val cur = views[p.taskId] ?: return
        views[p.taskId] = cur.copy(
            state = p.state.name,
            downloaded = p.downloadedBytes,
            total = p.totalBytes,
            speed = p.speedBytesPerSec,
            connections = p.activeConnections,
            etaMillis = p.etaMillis,
            error = p.error ?: cur.error,
        )
        publish()
    }

    private fun upsert(v: TaskView) {
        if (removedIds.contains(v.taskId)) return
        views[v.taskId] = v
        publish()
    }

    private fun patch(id: Long, f: (TaskView) -> TaskView) {
        if (removedIds.contains(id)) return
        val cur = views[id] ?: return
        views[id] = f(cur)
        publish()
    }

    private fun refreshCounters() {
        val active = views.values.count {
            it.state == "QUEUED" || it.state == "PROBING" ||
                it.state == "DOWNLOADING" || it.state == "MERGING"
        }
        _activeCount.value = active
    }

    private fun publish() {
        _tasks.value = views.values.sortedBy { it.taskId }
        refreshCounters()
        saveThrottled()
    }

    /** 定期落盘，避免进程被系统杀掉时丢失任务列表。 */
    @Volatile
    private var lastSaveAt = 0L

    private fun saveThrottled() {
        val ctx = settings?.context ?: return
        val now = System.currentTimeMillis()
        if (now - lastSaveAt < 2000) return
        lastSaveAt = now
        writeSnapshot(ctx)
    }

    /** 立即落盘（删除任务等不可延迟的场合）。 */
    private fun forceSave() {
        val ctx = settings?.context ?: return
        lastSaveAt = System.currentTimeMillis()
        writeSnapshot(ctx)
    }

    private fun writeSnapshot(ctx: Context) {
        val snapshot = views.values.toList()
        scope.launch(Dispatchers.IO) {
            runCatching {
                val s = store ?: TaskStore(ctx).also { store = it }
                s.save(
                    snapshot.map {
                        TaskRecord(
                            id = it.taskId.toString(),
                            url = it.url,
                            fileName = it.fileName,
                            destPath = it.destPath,
                            state = it.state,
                            totalBytes = it.total,
                            downloadedBytes = it.downloaded,
                            error = it.error,
                            createdAt = it.createdAt,
                        )
                    }
                )
            }
        }
    }

    /** 提交下载，返回引擎任务 ID。 */
    fun submit(url: String, dest: File, headers: Map<String, String> = emptyMap()): Long? {
        // 官方 native 引擎优先：HTTP/3、BitTorrent、SFTP、Metalink、DASH 都要靠它。
        // 加载失败（available=false）或该 URL 不被支持时，自动回退纯 Kotlin HTTP 后端。
        NativeEngine.client?.let { n ->
            runCatching {
                n.submit(url, dest, stableKey = "t:${dest.name}", headers = headers)
            }.getOrNull()?.let { return it }
        }
        val c = client ?: return null
        val id = runCatching {
            c.submit(DownloadRequest(url = url, destination = dest, headers = headers))
        }.getOrNull() ?: return null
        removedIds.remove(id)
        // 立刻插入占位卡，不等 Created 事件：界面点击后马上有反馈
        if (!views.containsKey(id)) {
            views[id] = TaskView(
                taskId = id,
                url = url,
                fileName = dest.name,
                destPath = dest.absolutePath,
                state = "QUEUED",
                downloaded = 0,
                total = -1,
                speed = 0,
                connections = 0,
                etaMillis = -1,
                error = null,
                createdAt = System.currentTimeMillis(),
            )
            publish()
        }
        return id
    }

    /**
     * BitTorrent / Magnet 提交。native 引擎要求目标是一个目录（种子内含多个文件）。
     * 返回 null 表示引擎不可用或提交失败，调用方应提示用户。
     */
    fun submitTorrent(magnetOrTorrent: String, destDir: File): Long? {
        val n = NativeEngine.client ?: return null
        destDir.mkdirs()
        return runCatching {
            n.submitTorrent(magnetOrTorrent, destDir, stableKey = "bt:" + destDir.name)
        }.getOrNull()
    }

    /** native 引擎是否已就绪（.so 已加载）。 */
    val nativeReady: Boolean get() = NativeEngine.available

    fun pause(id: Long) {
        client?.pause(id)
    }

    fun resume(id: Long) {
        client?.resume(id)
    }

    fun cancel(id: Long, delete: Boolean = true) {
        removedIds.add(id)
        client?.cancel(id, delete)
        views.remove(id)
        publish()
        // 删除后立刻落盘，不等 2 秒节流，否则重启会把已删任务又恢复出来
        forceSave()
    }

    fun shutdown() {
        runCatching { boot?.shutdown() }
        boot = null
    }

    fun persist(context: Context) {
        lastSaveAt = 0
        val s = store ?: TaskStore(context).also { store = it }
        s.save(
            views.values.map {
                TaskRecord(
                    id = it.taskId.toString(),
                    url = it.url,
                    fileName = it.fileName,
                    destPath = it.destPath,
                    state = it.state,
                    totalBytes = it.total,
                    downloadedBytes = it.downloaded,
                    error = it.error,
                    createdAt = it.createdAt,
                )
            }
        )
    }
}
