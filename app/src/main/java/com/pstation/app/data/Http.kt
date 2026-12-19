package com.pstation.app.data

import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 全局 HTTP 入口。
 * pixiv 的原图 CDN (i.pximg.net) 强制校验 Referer，缺了就是 403，
 * 所以所有请求统一带上 Referer + 桌面 UA。
 */
object Http {

    const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    const val REFERER = "https://www.pixiv.net/"

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(PreferredDns)
            .connectTimeout(15, TimeUnit.SECONDS)
            // 大图在慢速链路上可能要几十秒，读超时放到 90 秒（探测另有 8 秒的 call timeout 兜着）
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun request(url: String, head: Boolean = false): Request =
        Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Referer", REFERER)
            .apply { if (head) head() }
            .build()

    fun imageRequest(url: String): Request =
        Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Referer", REFERER)
            .build()

    fun apiRequest(url: String, referer: String = REFERER): Request =
        Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Referer", referer)
            .header("Accept", "application/json, text/plain, */*")
            .build()
}