package com.pstation.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 教训：每个修过的坑都配一条回归断言，别让同一个 bug 回来第二次。
 * 这批断言锁住「ID 解析」这个唯一的输入入口。
 */
class IdParserTest {

    @Test
    fun parsesBareId() {
        assertEquals(82775556L, IdParser.parse("82775556"))
        assertEquals(82775556L, IdParser.parse("  82775556  "))
    }

    @Test
    fun parsesArtworkUrl() {
        assertEquals(82775556L, IdParser.parse("https://www.pixiv.net/artworks/82775556"))
        assertEquals(
            82775556L,
            IdParser.parse("https://www.pixiv.net/member_illust.php?illust_id=82775556"),
        )
    }

    @Test
    fun parsesMirrorUrl() {
        assertEquals(82775556L, IdParser.parse("https://pixiv.re/82775556.jpg"))
        assertEquals(78286152L, IdParser.parse("https://pixiv.re/78286152-3.png"))
    }

    @Test
    fun parsesDeepLink() {
        assertEquals(82775556L, IdParser.parse("pstation://82775556"))
        assertEquals(82775556L, IdParser.parse("pstation://open?id=82775556"))
    }

    /** 数字被汉字、英文、标点、表情打散，都要能拼回一个 ID */
    @Test
    fun parsesDigitsEmbeddedInNoise() {
        assertEquals(153305913L, IdParser.parse("153猫305娘913"))
        assertEquals(82775556L, IdParser.parse("🎉 82775556 🎉"))
        assertEquals(82775556L, IdParser.parse("ID：82775556（P站）"))
        assertEquals(82775556L, IdParser.parse("pixiv id is 82775556"))
        assertEquals(82775556L, IdParser.parse("８２７７５５５６"))          // 全角数字
        assertEquals(82775556L, IdParser.parse("8 2 7 7 5 5 5 6"))         // 空格打断
        assertEquals(153305913L, IdParser.parse("153-305-913"))            // 标点打断
    }

    @Test
    fun rejectsTooShortOrTooLongDigitRuns() {
        assertNull(IdParser.parse("abc123"))               // 只有 3 位
        assertNull(IdParser.parse("82775556, 78286152"))   // 拼起来 16 位：这是两个 ID，不能硬凑
    }

    @Test
    fun rejectsNonNumericGarbage() {
        assertNull(IdParser.parse(""))
        assertNull(IdParser.parse("   "))
        assertNull(IdParser.parse("hello"))
    }

    /**
     * 纯数字输入一律当作品 ID —— 这是有意取舍：用户手动输入时最可能就是 ID，
     * 不做「猜它是不是日期/手机号」的过度智能。
     */
    @Test
    fun bareDigitsAlwaysTreatedAsId() {
        assertEquals(20240618L, IdParser.parse("20240618"))
        assertEquals(13800138000L, IdParser.parse("13800138000"))
    }

    @Test
    fun bareIdWithPageKeepsId() {
        assertEquals(82775556L, IdParser.parse("82775556-3"))
    }

    @Test
    fun pageNumberOnlyForPixivLinkOrBarePair() {
        assertEquals(3, IdParser.parsePage("https://pixiv.re/78286152-3.png"))
        assertEquals(3, IdParser.parsePage("78286152-3"))
        assertNull(IdParser.parsePage("82775556"))
        assertNull(IdParser.parsePage("2024-06-18"))
    }

    @Test
    fun detectsPixivLikeInput() {
        assertTrue(IdParser.isPixivLike("https://pixiv.cat/1.jpg"))
        assertTrue(IdParser.isPixivLike("https://www.pixiv.net/artworks/1"))
        assertTrue(IdParser.isPixivLike("pstation://1"))
        assertFalse(IdParser.isPixivLike("https://example.com/1.jpg"))
        assertFalse(IdParser.isPixivLike("82775556"))
    }
}