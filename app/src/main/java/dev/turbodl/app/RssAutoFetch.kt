package dev.turbodl.app

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * RSS 定时抓取：对齐 FluxDown 的「订阅 + 定时队列」。
 * 只在 App 处于前台时由 MainActivity 触发，间隔 30 分钟，避免后台被系统杀掉时反复重试。
 */
object RssAutoFetch {

    private const val INTERVAL_MS = 30 * 60 * 1000L
    private const val PREF = "rss_auto"
    private const val KEY_LAST = "lastRunAt"

    private val running = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun maybeRun(context: Context) {
        val app = context.applicationContext
        val sp = app.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - sp.getLong(KEY_LAST, 0L) < INTERVAL_MS) return
        if (!running.compareAndSet(false, true)) return
        sp.edit().putLong(KEY_LAST, now).apply()
        scope.launch {
            try {
                runOnce(app)
            } catch (_: Throwable) {
                // 单次失败不影响下一轮
            } finally {
                running.set(false)
            }
        }
    }

    /** 抓取所有启用的订阅，按过滤规则把新条目加入下载队列，返回入队数量。 */
    suspend fun runOnce(context: Context): Int {
        val store = RssStore(context)
        val feeds = store.loadFeeds().filter { it.enabled }.toMutableList()
        if (feeds.isEmpty()) return 0
        val seen = store.loadSeen()
        var queued = 0
        for (f in feeds) {
            val items = store.fetch(f).getOrNull() ?: continue
            val fresh = items.filter { store.matches(f, it) && it.guid !in seen }
            if (f.autoDownload) {
                for (it in fresh) {
                    if (!it.url.startsWith("http")) continue
                    val dest = File(downloadDir(context), guessName(it.title, it.url))
                    val id = DownloadManager.submit(it.url, dest)
                    if (id != null) {
                        queued++
                        seen += it.guid
                    }
                }
            }
            val i = feeds.indexOfFirst { it.id == f.id }
            if (i >= 0) feeds[i] = f.copy(lastFetchedAt = System.currentTimeMillis())
        }
        store.saveFeeds(feeds)
        store.saveSeen(seen)
        return queued
    }

    private fun downloadDir(context: Context): File {
        val pub = android.os.Environment.getExternalStoragePublicDirectory(
            android.os.Environment.DIRECTORY_DOWNLOADS
        )
        return if (pub != null && (pub.exists() || pub.mkdirs())) pub else context.filesDir
    }

    private fun guessName(title: String, url: String): String {
        val last = url.substringBefore('?').substringAfterLast('/')
        if (last.contains('.')) return last
        val safe = title.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(120)
            .ifBlank { "rss_" + System.currentTimeMillis() }
        return if (safe.contains('.')) safe else safe + ".bin"
    }
}
