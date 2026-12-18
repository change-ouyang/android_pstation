package com.pstation.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 锁住镜像 URL 的拼法。这行字符串是整套 App 的核心，
 * pixiv.re 的分页格式（-1 起、不是 -0）一旦写错就全盘皆错。
 */
class PixivSourceTest {

    @Test
    fun buildsSinglePageUrl() {
        assertEquals(
            "https://pixiv.re/82775556.jpg",
            PixivSource.buildUrl("https://pixiv.re", 82775556L, null, "jpg"),
        )
    }

    @Test
    fun buildsMultiPageUrl() {
        assertEquals(
            "https://pixiv.re/78286152-3.png",
            PixivSource.buildUrl("https://pixiv.re/", 78286152L, 3, "png"),
        )
    }

    @Test
    fun pageZeroFallsBackToSinglePageForm() {
        assertEquals(
            "https://pixiv.cat/1.jpg",
            PixivSource.buildUrl("https://pixiv.cat", 1L, 0, "jpg"),
        )
    }

    @Test
    fun mirrorsAreHttpsAndNormalized() {
        assertTrue(PixivSource.mirrors.isNotEmpty())
        assertTrue(PixivSource.mirrors.all { it.startsWith("https://") })
        assertTrue(PixivSource.mirrors.none { it.endsWith("/") })
    }
}