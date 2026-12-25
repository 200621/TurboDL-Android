package dev.turbodl.app

import android.content.Context
import android.util.Log
import dev.turbodl.nativebridge.NativeBridge
import dev.turbodl.nativebridge.NativeTransferClient
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 官方 native 引擎（libturbodl_engine.so）的宿主。
 *
 * 职责只有三件：加载 .so、建一个进程级 client、把「能不能用」这个问题回答清楚。
 * 加载失败时 [available] 为 false，调用方继续走纯 Kotlin HTTP 后端，不改变既有行为。
 */
object NativeEngine {

    private const val TAG = "TurboDL-Native"
    private val tried = AtomicBoolean(false)

    @Volatile
    private var clientOrNull: NativeTransferClient? = null

    /** .so 已加载且 client 已创建。 */
    val available: Boolean get() = clientOrNull != null

    val client: NativeTransferClient? get() = clientOrNull

    /** 供界面展示的诊断信息。 */
    @Volatile
    var status: String = "未初始化"
        private set

    /**
     * 幂等初始化。失败不抛异常，只记录原因并让 [available] 保持 false。
     */
    fun init(context: Context): Boolean {
        if (clientOrNull != null) return true
        if (!tried.compareAndSet(false, true)) return clientOrNull != null
        try {
            NativeBridge.loadPackaged()
            val dir = File(context.filesDir, "native-checkpoints")
            dir.mkdirs()
            clientOrNull = NativeTransferClient(
                checkpointDirectory = dir,
                maxTasks = 8,
                maxConnections = 64,
                bufferBudgetBytes = 32L * 1024 * 1024,
            )
            val caps = runCatching { NativeBridge.nCapabilities() }.getOrNull()
            status = caps ?: "已加载（能力读取失败）"
            Log.i(TAG, "native engine ready: " + (caps ?: "no caps"))
        } catch (t: Throwable) {
            status = "加载失败: " + t.javaClass.simpleName + ": " + t.message
            clientOrNull = null
            Log.e(TAG, "native engine unavailable", t)
        }
        return available
    }

    /** 引擎报告的能力 JSON，未加载时返回 null。 */
    fun capabilities(): String? =
        if (available) runCatching { NativeBridge.nCapabilities() }.getOrNull() else null

    fun shutdown() {
        clientOrNull?.let { runCatching { it.close() } }
        clientOrNull = null
    }
}
