package dev.turbodl.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * RSS 订阅：抓取、解析、去重、按规则自动下载。
 * 与 FluxDown 的 RSS 订阅行为对齐（关键词过滤 + 自动下载 + 去重）。
 * 解析与过滤逻辑在 [RssParser]（纯 JVM，可独立验证）。
 */
class RssStore(context: Context) {

    private val file = File(context.filesDir, "rss_feeds.json")
    private val seenFile = File(context.filesDir, "rss_seen.json")

    fun loadFeeds(): MutableList<RssFeed> {
        if (!file.exists()) return mutableListOf()
        return runCatching {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                RssFeed(
                    id = o.getString("id"),
                    name = o.optString("name", ""),
                    url = o.getString("url"),
                    enabled = o.optBoolean("enabled", true),
                    include = o.optString("include", ""),
                    exclude = o.optString("exclude", ""),
                    autoDownload = o.optBoolean("auto", false),
                    lastFetchedAt = o.optLong("lastFetchedAt", 0L),
                )
            }.toMutableList()
        }.getOrDefault(mutableListOf())
    }

    fun saveFeeds(feeds: List<RssFeed>) {
        val arr = JSONArray()
        for (f in feeds) {
            arr.put(
                JSONObject()
                    .put("id", f.id)
                    .put("name", f.name)
                    .put("url", f.url)
                    .put("enabled", f.enabled)
                    .put("include", f.include)
                    .put("exclude", f.exclude)
                    .put("auto", f.autoDownload)
                    .put("lastFetchedAt", f.lastFetchedAt)
            )
        }
        runCatching { file.writeText(arr.toString()) }
    }

    /** 已下载过的条目 guid（去重）。 */
    fun loadSeen(): MutableSet<String> = runCatching {
        if (!seenFile.exists()) mutableSetOf()
        else {
            val arr = JSONArray(seenFile.readText())
            (0 until arr.length()).map { arr.getString(it) }.toMutableSet()
        }
    }.getOrDefault(mutableSetOf())

    fun saveSeen(seen: Set<String>) {
        val arr = JSONArray()
        seen.toList().takeLast(5000).forEach { arr.put(it) }
        runCatching { seenFile.writeText(arr.toString()) }
    }

    suspend fun fetch(feed: RssFeed): Result<List<RssItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = URL(feed.url).openConnection() as HttpURLConnection
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            conn.setRequestProperty("User-Agent", SettingsStore.DEFAULT_UA)
            conn.inputStream.use { it.readBytes() }.let { bytes ->
                RssParser.parse(feed.id, bytes)
            }
        }
    }

    fun parse(feedId: String, bytes: ByteArray): List<RssItem> = RssParser.parse(feedId, bytes)

    fun matches(feed: RssFeed, item: RssItem): Boolean = RssParser.matches(feed, item)
}
