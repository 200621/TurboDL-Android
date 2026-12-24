package dev.turbodl.app

/**
 * 剧集标题识别 —— 移植自 FluxDown `crates/downloads/src/model/series_title.rs`，
 * 行为与官方 `series_title_cases.json` 一致（含 44 个用例）。
 *
 * 目的：把 `Show.S01E100` / `剧名第05话` / `Show - 05` 这类同剧多集折叠成一组。
 */
object SeriesTitle {

    /** 与 Rust 侧 EPISODE 正则等价。 */
    private val EPISODE = Regex(
        "(?:[ ._\\[\\]()-][Ss][0-9]{2}[Ee][0-9]{2,3}|第[0-9]{1,3}[话話集])(?:$|[ ._\\[\\]()-])" +
            "| - [0-9]{2,3}(?:[Vv][0-9]{1,2})?(?: +[Ee][Nn][Dd])?(?: *(?:\\[[^\\]]*\\]|\\([^)]*\\)))*$"
    )

    private val SUBTITLE_LANGUAGE_SUFFIX = Regex("\\.[A-Za-z]{2,3}(?:[-_][A-Za-z0-9]{2,8}){0,2}$")
    private val SUBTITLE_FLAGS = Regex(
        "(?:\\.(?:forced|default|sdh|cc|hi))+$", RegexOption.IGNORE_CASE
    )

    /** FluxDown `FileKind::Video` 的视频扩展名集合。 */
    private val VIDEO_EXT = setOf(
        "mkv", "mp4", "avi", "mov", "webm", "m4v", "flv", "wmv", "mpg", "mpeg", "m2ts", "rmvb"
    )
    private val SUBTITLE_EXT = setOf("ass", "ssa", "srt", "vtt")

    private fun extOf(name: String): String =
        name.substringAfterLast('.', "").lowercase()

    private fun isVideo(name: String): Boolean = extOf(name) in VIDEO_EXT

    private fun stripSuffix(re: Regex, name: String): String? {
        val m = re.find(name) ?: return null
        return name.substring(0, m.range.first)
    }

    /** 字幕文件先还原出对应的“视频名”。 */
    private fun subtitleStem(stem: String): String {
        val afterFlags = stripSuffix(SUBTITLE_FLAGS, stem) ?: stem
        val candidate: String
        if (isVideo(afterFlags)) {
            candidate = afterFlags
        } else {
            val base = stripSuffix(SUBTITLE_LANGUAGE_SUFFIX, afterFlags) ?: return afterFlags
            // 去掉语言标签后仍不是视频名（如 Show - 05.iso.en.srt 的 .iso）：直接返回，
            // 不再剥一层扩展名，否则会把 .iso 当成可剥后缀而误判成剧集
            if (!isVideo(base)) return base
            candidate = base
        }
        val dot = candidate.lastIndexOf('.')
        return if (dot >= 0) candidate.substring(0, dot) else candidate
    }

    /**
     * 返回剧名；无法识别为剧集时返回 null。
     */
    fun of(rawName: String): String? {
        var name = rawName.substringAfterLast('/').substringAfterLast('\\').trimStart(' ')
        // 剥掉开头的 [字幕组] / [HEVC] 等方括号标签（可能多个）
        while (name.startsWith('[')) {
            val close = name.indexOf(']')
            if (close < 0) break
            name = name.substring(close + 1).trimStart(' ')
        }
        val ext = extOf(name)
        if (name.contains(" - ") && name.contains('.')) {
            val stem = name.substringBeforeLast('.')
            if (ext in SUBTITLE_EXT) {
                name = subtitleStem(stem)
            } else if (ext == "nfo" || isVideo(name)) {
                name = stem
            }
        }
        val m = EPISODE.find(name) ?: return null
        val title = name.substring(0, m.range.first).trim(' ', '.', '_', '-')
        return title.ifEmpty { null }
    }
}
