package dev.turbodl.app

import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

/**
 * RSS/Atom 解析与关键词过滤 —— 纯 JVM 实现（无 Android 依赖），便于独立验证。
 * 对齐 FluxDown 的 RSS 订阅行为：enclosure 直链优先、关键词包含/排除、guid 去重。
 */
object RssParser {

    /** 支持 RSS 2.0（item/enclosure）与 Atom（entry/link）。 */
    fun parse(feedId: String, bytes: ByteArray): List<RssItem> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            // 关闭外部实体，避免 XXE
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        }
        val doc = factory.newDocumentBuilder().parse(bytes.inputStream())
        val out = mutableListOf<RssItem>()

        val items = doc.getElementsByTagName("item")
        for (i in 0 until items.length) {
            val el = items.item(i) as Element
            val title = el.text("title")
            val link = el.text("link")
            val guid = el.text("guid").ifBlank { link }.ifBlank { title }
            if (guid.isBlank()) continue
            val enclosure = el.getElementsByTagName("enclosure").item(0) as? Element
            val encUrl = enclosure?.getAttribute("url")?.takeIf { it.isNotBlank() }
            val encLen = enclosure?.getAttribute("length")?.toLongOrNull() ?: -1L
            out += RssItem(
                feedId = feedId,
                guid = guid,
                title = title,
                url = encUrl ?: link,
                size = encLen,
                pubDate = parseDate(el.text("pubDate")),
            )
        }

        if (out.isEmpty()) {
            val entries = doc.getElementsByTagName("entry")
            for (i in 0 until entries.length) {
                val el = entries.item(i) as Element
                val title = el.text("title")
                val guid = el.text("id").ifBlank { title }
                if (guid.isBlank()) continue
                var link = ""
                val links = el.getElementsByTagName("link")
                for (j in 0 until links.length) {
                    val l = links.item(j) as Element
                    val href = l.getAttribute("href")
                    if (href.isNotBlank()) {
                        val rel = l.getAttribute("rel")
                        if (rel.isBlank() || rel == "alternate" || rel == "enclosure") {
                            link = href
                            if (rel == "enclosure") break
                        }
                    }
                }
                out += RssItem(feedId, guid, title, link, -1L, parseDate(el.text("updated")))
            }
        }
        return out
    }

    private fun Element.text(tag: String): String {
        val list = getElementsByTagName(tag)
        if (list.length == 0) return ""
        return list.item(0).textContent?.trim() ?: ""
    }

    private fun parseDate(s: String): Long {
        if (s.isBlank()) return 0L
        val patterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd HH:mm:ss",
        )
        for (p in patterns) {
            runCatching {
                val fmt = java.text.SimpleDateFormat(p, java.util.Locale.US)
                return fmt.parse(s)?.time ?: 0L
            }
        }
        return 0L
    }

    /** 关键词过滤：include 为空则全部通过；exclude 命中则拒绝。 */
    fun matches(feed: RssFeed, item: RssItem): Boolean {
        val hay = item.title.lowercase()
        val inc = feed.include.split(',').map { it.trim().lowercase() }.filter { it.isNotBlank() }
        if (inc.isNotEmpty() && inc.none { hay.contains(it) }) return false
        val exc = feed.exclude.split(',').map { it.trim().lowercase() }.filter { it.isNotBlank() }
        if (exc.any { hay.contains(it) }) return false
        return true
    }
}
