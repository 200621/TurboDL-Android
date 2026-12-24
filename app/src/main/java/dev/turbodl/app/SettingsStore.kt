package dev.turbodl.app

import android.content.Context
import android.content.SharedPreferences

/**
 * 应用设置，持久化在 SharedPreferences。
 * 覆盖 TurboConfig 的全部可调参数（50 项）。
 */
class SettingsStore(context: Context) {

    /** 供 DownloadManager 落盘任务列表时复用 */
    val context: Context = context.applicationContext

    private val sp: SharedPreferences =
        context.getSharedPreferences("turbodl_settings", Context.MODE_PRIVATE)

    private fun i(key: String, def: Int) = sp.getInt(key, def)
    private fun setI(key: String, v: Int) = sp.edit().putInt(key, v).apply()
    private fun l(key: String, def: Long) = sp.getLong(key, def)
    private fun setL(key: String, v: Long) = sp.edit().putLong(key, v).apply()
    private fun b(key: String, def: Boolean) = sp.getBoolean(key, def)
    private fun setB(key: String, v: Boolean) = sp.edit().putBoolean(key, v).apply()
    private fun s(key: String, def: String) = sp.getString(key, def) ?: def
    private fun setS(key: String, v: String) = sp.edit().putString(key, v).apply()

    // ===== 并发 =====
    var maxConnectionsPerTask: Int
        get() = i("maxConnPerTask", 16); set(v) = setI("maxConnPerTask", v.coerceIn(1, 256))
    var maxConcurrentTasks: Int
        get() = i("maxConcurrent", 3); set(v) = setI("maxConcurrent", v.coerceIn(1, 32))
    var maxTotalConnections: Int
        get() = i("maxTotalConn", 0); set(v) = setI("maxTotalConn", v.coerceAtLeast(0))

    // ===== 限速 =====
    var globalSpeedLimitKBps: Int
        get() = i("speedLimitKBps", 0); set(v) = setI("speedLimitKBps", v.coerceAtLeast(0))

    // ===== 重试 =====
    var maxRetries: Int
        get() = i("maxRetries", 5); set(v) = setI("maxRetries", v.coerceIn(0, 50))

    // ===== 分段 =====
    var dynamicSegmentation: Boolean
        get() = b("dynamicSeg", true); set(v) = setB("dynamicSeg", v)
    var tailAssist: Boolean
        get() = b("tailAssist", true); set(v) = setB("tailAssist", v)
    var tailAssistMinKB: Int
        get() = i("tailAssistMinKB", 8); set(v) = setI("tailAssistMinKB", v.coerceAtLeast(0))
    var maxSplitsPerSegment: Int
        get() = i("maxSplits", 6); set(v) = setI("maxSplits", v.coerceIn(0, 64))
    var overlapMerge: Boolean
        get() = b("overlapMerge", false); set(v) = setB("overlapMerge", v)
    var bufferedSegmentWrite: Boolean
        get() = b("bufferedWrite", false); set(v) = setB("bufferedWrite", v)
    var minSegmentSizeKB: Int
        get() = i("minSegKB", 256); set(v) = setI("minSegKB", v.coerceIn(1, 1024 * 1024))
    var blockSizeKB: Int
        get() = i("blockKB", 16384); set(v) = setI("blockKB", v.coerceIn(1, 1024 * 1024))
    var segmentsPerConnection: Int
        get() = i("segPerConn", 4); set(v) = setI("segPerConn", v.coerceIn(1, 64))
    var maxSegmentsPerTask: Int
        get() = i("maxSegPerTask", 0); set(v) = setI("maxSegPerTask", v.coerceAtLeast(0))
    var backpressureConsecutiveFailures: Int
        get() = i("backpressure", 4); set(v) = setI("backpressure", v.coerceIn(0, 50))

    // ===== 代理 / DNS / TLS =====
    var proxyMode: String
        get() = s("proxyMode", "direct"); set(v) = setS("proxyMode", v)
    var proxyHost: String
        get() = s("proxyHost", ""); set(v) = setS("proxyHost", v)
    var proxyPort: Int
        get() = i("proxyPort", 0); set(v) = setI("proxyPort", v.coerceAtLeast(0))
    var proxyUser: String
        get() = s("proxyUser", ""); set(v) = setS("proxyUser", v)
    var proxyPass: String
        get() = s("proxyPass", ""); set(v) = setS("proxyPass", v)
    var trustAllCerts: Boolean
        get() = b("trustAllCerts", false); set(v) = setB("trustAllCerts", v)

    // ===== 超时 =====
    var connectTimeoutMs: Long
        get() = l("connTimeoutMs", 15_000L); set(v) = setL("connTimeoutMs", v.coerceIn(1000L, 600_000L))
    var readTimeoutMs: Long
        get() = l("readTimeoutMs", 30_000L); set(v) = setL("readTimeoutMs", v.coerceIn(1000L, 600_000L))
    var probeTimeoutMs: Long
        get() = l("probeTimeoutMs", 6_000L); set(v) = setL("probeTimeoutMs", v.coerceIn(1000L, 600_000L))
    var probeRetries: Int
        get() = i("probeRetries", 1); set(v) = setI("probeRetries", v.coerceIn(0, 20))
    var stallTimeoutMs: Long
        get() = l("stallTimeoutMs", 30_000L); set(v) = setL("stallTimeoutMs", v.coerceIn(1000L, 600_000L))
    var maxStallRecoveries: Int
        get() = i("maxStallRecoveries", 3); set(v) = setI("maxStallRecoveries", v.coerceIn(0, 50))
    var warmUpTimeoutMs: Long
        get() = l("warmUpTimeoutMs", 8_000L); set(v) = setL("warmUpTimeoutMs", v.coerceIn(0L, 600_000L))

    // ===== HTTP 连接池 =====
    var userAgent: String
        get() = s("userAgent", DEFAULT_UA); set(v) = setS("userAgent", v)
    var maxIdleConnections: Int
        get() = i("maxIdleConn", 256); set(v) = setI("maxIdleConn", v.coerceIn(1, 4096))
    var maxConnectionsPerHost: Int
        get() = i("maxConnPerHost", 0); set(v) = setI("maxConnPerHost", v.coerceAtLeast(0))
    var keepAliveSeconds: Int
        get() = i("keepAliveSec", 300); set(v) = setI("keepAliveSec", v.coerceIn(0, 86400))
    var forceHttp1: Boolean
        get() = b("forceHttp1", true); set(v) = setB("forceHttp1", v)

    // ===== 加速 =====
    var warmUpConnections: Boolean
        get() = b("warmUp", true); set(v) = setB("warmUp", v)
    var warmUpConnectionCount: Int
        get() = i("warmUpCount", 0); set(v) = setI("warmUpCount", v.coerceAtLeast(0))
    var warmUpMaxParallel: Int
        get() = i("warmUpParallel", 4); set(v) = setI("warmUpParallel", v.coerceIn(1, 64))
    var slowStart: Boolean
        get() = b("slowStart", true); set(v) = setB("slowStart", v)
    var slowStartInitial: Int
        get() = i("slowStartInit", 0); set(v) = setI("slowStartInit", v.coerceAtLeast(0))
    var adaptiveConcurrency: Boolean
        get() = b("adaptive", true); set(v) = setB("adaptive", v)
    var adaptiveConcurrencyMode: String
        get() = s("adaptiveMode", "DOWNWARD"); set(v) = setS("adaptiveMode", v)

    // ===== DNS =====
    var dnsMode: String
        get() = s("dnsMode", "system"); set(v) = setS("dnsMode", v)
    var dnsHosts: String
        get() = s("dnsHosts", ""); set(v) = setS("dnsHosts", v)
    var dnsDohUrl: String
        get() = s("dnsDoh", ""); set(v) = setS("dnsDoh", v)

    // ===== HTTP 版本策略 =====
    var httpVersionPolicy: String
        get() = s("httpPolicy", "UNSET"); set(v) = setS("httpPolicy", v)

    // ===== 工作目录（空 = 目标文件同级） =====
    var workDir: String
        get() = s("workDir", ""); set(v) = setS("workDir", v)

    // ===== 探测 =====
    var skipProbeWhenSizeKnown: Boolean
        get() = b("skipProbe", true); set(v) = setB("skipProbe", v)
    var trustWeakValidator: Boolean
        get() = b("trustWeak", false); set(v) = setB("trustWeak", v)

    // ===== IO =====
    var ioBufferSizeKB: Int
        get() = i("ioBufKB", 1024); set(v) = setI("ioBufKB", v.coerceIn(1, 65536))
    var ioBufferTotalBudgetMB: Int
        get() = i("ioBudgetMB", 32); set(v) = setI("ioBudgetMB", v.coerceIn(1, 4096))
    var useDirectIoBuffers: Boolean
        get() = b("directIo", true); set(v) = setB("directIo", v)
    var progressIntervalMs: Int
        get() = i("progressMs", 200); set(v) = setI("progressMs", v.coerceIn(50, 10000))

    // ===== 应用行为 =====
    var wifiOnly: Boolean
        get() = b("wifiOnly", false); set(v) = setB("wifiOnly", v)
    var foregroundService: Boolean
        get() = b("fgService", true); set(v) = setB("fgService", v)
    var notifications: Boolean
        get() = b("notify", true); set(v) = setB("notify", v)
    var useHls: Boolean
        get() = b("useHls", true); set(v) = setB("useHls", v)
    var useJsLoader: Boolean
        get() = b("useJs", false); set(v) = setB("useJs", v)
    var useParser: Boolean
        get() = b("useParser", true); set(v) = setB("useParser", v)

    companion object {
        const val DEFAULT_UA =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/120.0.0.0 Mobile Safari/537.36"
    }
}
