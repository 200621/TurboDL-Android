package dev.turbodl.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * 前台服务：保持下载进程存活，并在通知栏展示进度。
 */
class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var settings: SettingsStore

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(this)
        DownloadManager.init(this)
        createChannel()
        startForeground(NOTIF_ID, buildNotification(0, 0, 0L, "准备中"))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        scope.launch {
            DownloadManager.tasks.collect { list ->
                if (!settings.notifications) return@collect
                val active = list.filter { it.isActive() }
                if (active.isEmpty()) {
                    val all = list.count { it.state == "COMPLETED" }
                    notify(buildNotification(0, 0, 0L, "空闲 · 已完成 " + all + " 个任务"))
                } else {
                    val totalDown = active.sumOf { it.downloaded }
                    val totalSize = active.sumOf { if (it.total > 0) it.total else 0L }
                    val speed = active.sumOf { it.speed }
                    val pct = if (totalSize > 0) (totalDown * 100 / totalSize).toInt() else 0
                    val title = active.size.toString() + " 个任务下载中"
                    val body = fmtBytes(totalDown) + " / " + fmtBytes(totalSize) +
                        "  ·  " + fmtBytes(speed) + "/s  ·  " + pct + "%"
                    notify(buildNotification(pct, speed, totalDown, body, title))
                }
            }
        }
        return START_STICKY
    }

    private fun TaskView.isActive(): Boolean =
        state == "QUEUED" || state == "PROBING" || state == "DOWNLOADING" || state == "MERGING"

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID, "下载进度", NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "显示下载任务进度"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(
        pct: Int,
        speed: Long,
        downloaded: Long,
        body: String,
        title: String = "TurboDL",
    ): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val b = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(body)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        if (pct in 1..100) {
            b.setProgress(100, pct, false)
        } else if (speed > 0) {
            b.setProgress(0, 0, true)
        }
        return b.build()
    }

    private fun notify(n: Notification) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ID, n)
    }

    private fun fmtBytes(b: Long): String {
        if (b < 1024) return b.toString() + "B"
        val kb = b / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1fKB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.1fMB", mb)
        return String.format(Locale.US, "%.2fGB", mb / 1024.0)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "turbodl_download"
        const val NOTIF_ID = 1001

        fun start(context: Context) {
            val i = Intent(context, DownloadService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(i)
            } else {
                context.startService(i)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, DownloadService::class.java))
        }
    }
}
