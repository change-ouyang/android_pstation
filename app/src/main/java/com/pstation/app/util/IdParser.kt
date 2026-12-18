package com.pstation.app.util

/**
 * 从各种输入里抽出 pixiv 作品 ID / 页码。
 *
 * 认得的写法：
 *   82775556
 *   https://www.pixiv.net/artworks/82775556
 *   https://pixiv.re/78286152-2.png
 *   pstation://82775556 / pstation://open?id=82775556
 *   82775556-3                     手打的「ID-页码」
 *   153猫305娘913                  -> 153305913（被汉字/英文/标点/表情打散的数字自动拼回来）
 *   🎉 ID: 82775556（P站）🎉       -> 82775556
 *   ８２７７５５５６                -> 82775556（全角数字同样认）
 *
 * 先按结构化规则（链接、深链、纯数字）精确解析，都对不上才走「抽数字拼接」兜底。
 * 拼接后长度不在 4..12 位就当没认出来——避免把一串无关数字（多个 ID、日期+手机号）硬凑成 ID。
 */
object IdParser {

    private val idPatterns = listOf(
        Regex("""artworks/(\d+)"""),
        Regex("""illust_id=(\d+)"""),
        Regex("""[?&]id=(\d+)"""),
        Regex("""(?:^|/)(\d{4,12})(?:-\d+)?\.(?:jpg|png|gif)"""),
        Regex("""pstation://(?:open\?id=)?(\d{4,12})"""),
        // 手打的「ID-页码」，要排在纯数字之前，否则页码会被一起当数字拼进去
        Regex("""^\s*(\d{4,12})\s*-\s*\d{1,3}\s*$"""),
        Regex("""^\s*(\d{4,12})\s*$"""),
    )

    private val pagePattern = Regex("""(\d{4,12})-(\d{1,3})(?:\.(?:jpg|png|gif))?""")
    private val barePagePattern = Regex("""^\s*\d{4,12}\s*-\s*(\d{1,3})\s*$""")

    private const val MIN_ID_LEN = 4
    private const val MAX_ID_LEN = 12

    fun parse(text: String): Long? {
        val t = text.trim()
        if (t.isEmpty()) return null

        // 1) 结构化输入优先
        for (p in idPatterns) {
            val m = p.find(t) ?: continue
            val id = m.groupValues[1].toLongOrNull() ?: continue
            if (id > 0L) return id
        }

        // 2) 兜底：把散落在文字、英文、标点、表情里的数字抽出来拼回一个 ID
        val joined = digitsOf(t) ?: return null
        return joined.toLongOrNull()?.takeIf { it > 0L }
    }

    /** 输入里带 "-2" 这种页码时返回 2，否则 null */
    fun parsePage(text: String): Int? {
        val t = text.trim()
        val raw = if (isPixivLike(t)) {
            pagePattern.find(t)?.groupValues?.get(2)
        } else {
            barePagePattern.find(t)?.groupValues?.get(1)
        }
        val page = raw?.toIntOrNull() ?: return null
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

    /**
     * 抽出所有数字字符（`Character.isDigit` 覆盖全角、阿拉伯-印度数字等 Unicode 数字），
     * 按出现顺序拼接。
     */
    private fun digitsOf(text: String): String? {
        val sb = StringBuilder()
        for (c in text) {
            if (Character.isDigit(c)) {
                val v = Character.getNumericValue(c)
                if (v in 0..9) sb.append(v)
            }
        }
        return if (sb.length in MIN_ID_LEN..MAX_ID_LEN) sb.toString() else null
    }
}