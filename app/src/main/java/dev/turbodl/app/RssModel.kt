package dev.turbodl.app

/** 一个订阅源。 */
data class RssFeed(
    val id: String,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    /** 关键词过滤（空 = 不过滤）；多个用逗号分隔，任一命中即下载 */
    val include: String = "",
    /** 排除关键词，优先级高于 include */
    val exclude: String = "",
    /** 自动下载新条目 */
    val autoDownload: Boolean = false,
    /** 最近一次抓取时间 */
    val lastFetchedAt: Long = 0L,
)

/** 从 feed 解析出的条目。 */
data class RssItem(
    val feedId: String,
    val guid: String,
    val title: String,
    /** enclosure 直链，可能为空（磁力/网页链接走 link） */
    val url: String,
    val size: Long = -1L,
    val pubDate: Long = 0L,
)
