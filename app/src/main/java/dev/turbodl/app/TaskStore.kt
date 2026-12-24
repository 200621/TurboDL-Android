package dev.turbodl.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 一条持久化的下载任务记录。 */
data class TaskRecord(
    val id: String,
    val url: String,
    val fileName: String,
    val destPath: String,
    val state: String,
    val totalBytes: Long,
    val downloadedBytes: Long,
    val error: String?,
    val createdAt: Long,
    val headers: Map<String, String> = emptyMap(),
)

/**
 * 任务列表持久化（JSON 文件）。
 * 应用重启后恢复任务；引擎层通过 sidecar 分片文件支持断点续传。
 */
class TaskStore(context: Context) {

    private val file = File(context.filesDir, "tasks.json")

    fun load(): MutableList<TaskRecord> {
        if (!file.exists()) return mutableListOf()
        return try {
            val arr = JSONArray(file.readText())
            val out = mutableListOf<TaskRecord>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val hdr = mutableMapOf<String, String>()
                o.optJSONObject("headers")?.let { h ->
                    for (k in h.keys()) hdr[k] = h.getString(k)
                }
                out.add(
                    TaskRecord(
                        id = o.getString("id"),
                        url = o.getString("url"),
                        fileName = o.getString("fileName"),
                        destPath = o.getString("destPath"),
                        state = o.optString("state", "QUEUED"),
                        totalBytes = o.optLong("totalBytes", -1),
                        downloadedBytes = o.optLong("downloadedBytes", 0),
                        error = if (o.isNull("error")) null else o.optString("error"),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        headers = hdr,
                    )
                )
            }
            out
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    fun save(tasks: List<TaskRecord>) {
        val arr = JSONArray()
        for (t in tasks) {
            val o = JSONObject()
            o.put("id", t.id)
            o.put("url", t.url)
            o.put("fileName", t.fileName)
            o.put("destPath", t.destPath)
            o.put("state", t.state)
            o.put("totalBytes", t.totalBytes)
            o.put("downloadedBytes", t.downloadedBytes)
            o.put("error", t.error ?: JSONObject.NULL)
            o.put("createdAt", t.createdAt)
            val h = JSONObject()
            for ((k, v) in t.headers) h.put(k, v)
            o.put("headers", h)
            arr.put(o)
        }
        runCatching { file.writeText(arr.toString()) }
    }
}
