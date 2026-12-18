package com.pstation.app.util

/**
 * 从各种输入里抽出 pixiv 作品 ID / 页码。
 *
 * 支持：
 *   82775556
 *   https://www.pixiv.net/artworks/82775556
 *   https://www.pixiv.net/member_illust.php?illust_id=82775556
 *   https://pixiv.re/82775556.jpg
 *   https://pixiv.re/78286152-2.png
 *   pstation://82775556
 *
 * 不做「随便一串数字就当作 ID」的兜底，避免把日期、手机号当作品号去请求。
 */
object IdParser {

    private val idPatterns = listOf(
        Regex("""artworks/(\d+)"""),
        Regex("""illust_id=(\d+)"""),
        Regex("""[?&]id=(\d+)"""),
        Regex("""(?:^|/)(\d{4,12})(?:-\d+)?\.(?:jpg|png|gif)"""),
        Regex("""pstation://(?:open\?id=)?(\d{4,12})"""),
        Regex("""^\s*(\d{4,12})\s*$"""),
    )

    private val pagePattern = Regex("""(\d{4,12})-(\d{1,3})(?:\.(?:jpg|png|gif))?""")

    fun parse(text: String): Long? {
        val t = text.trim()
        if (t.isEmpty()) return null
        for (p in idPatterns) {
            val m = p.find(t) ?: continue
            val id = m.groupValues[1].toLongOrNull() ?: continue
            if (id > 0L) return id
        }
        return null
    }

    /** 输入里带 "-2" 这种页码时返回 2，否则 null */
    fun parsePage(text: String): Int? {
        if (!isPixivLike(text)) return null
        val m = pagePattern.find(text.trim()) ?: return null
        val page = m.groupValues[2].toIntOrNull() ?: return null
        return page.takeIf { it in 1..999 }
    }

    fun isPixivLike(text: String): Boolean {
        val t = text.lowercase()
        return t.contains("pixiv.net") ||
            t.contains("pixiv.re") ||
            t.contains("pixiv.cat") ||
            t.contains("pixiv.nl") ||
            t.startsWith("pstation://")
    }
}