package com.pstation.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * pixiv 官方作品接口（只读）。
 *
 * GET https://www.pixiv.net/ajax/illust/{id}
 * 部分网络环境会被 WAF 拦，失败时静默返回 null，不影响看图下载。
 * 要长期稳定就换成自建反代域名（见 tools/pixiv-proxy-worker.js）。
 */
object PixivApi {

    suspend fun illust(id: Long, apiHost: String = "https://www.pixiv.net"): IllustInfo? =
        withContext(Dispatchers.IO) {
            runCatching {
                val call = Http.client.newCall(Http.apiRequest("$apiHost/ajax/illust/$id"))
                // 国内直连 pixiv.net 基本是超时，别让它拖住整个解析：5 秒拿不到就算了
                call.timeout().timeout(5, TimeUnit.SECONDS)
                call.execute().use { r ->
                    if (!r.isSuccessful) return@use null
                    val raw = r.body?.string().orEmpty()
                    if (raw.isBlank()) return@use null

                    val root = JSONObject(raw)
                    if (root.optBoolean("error", false)) return@use null
                    val body = root.optJSONObject("body") ?: return@use null

                    IllustInfo(
                        id = id,
                        title = body.optString("illustTitle")
                            .ifBlank { body.optString("title") },
                        user = body.optString("userName"),
                        userId = body.optLong("userId", 0L),
                        tags = readTags(body.optJSONArray("tags")),
                        pageCount = body.optInt("pageCount", 0),
                        date = body.optString("createDate").take(10),
                        version = versionOf(body),
                    )
                }
            }.getOrNull()
        }

    /**
     * 把 updateDate / uploadDate（2026-12-17T12:56:00+09:00）压成 202612171256。
     * 只要作者重新上传或改过图，这个值就变，图片 URL 跟着变，旧缓存自然作废。
     */
    private fun versionOf(body: JSONObject): String {
        val raw = body.optString("updateDate")
            .ifBlank { body.optString("uploadDate") }
            .ifBlank { body.optString("createDate") }
        val digits = raw.filter { it.isDigit() }
        return if (digits.length >= 12) digits.take(12) else ""
    }

    private fun readTags(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            when (val el = arr.opt(i)) {
                is JSONObject -> el.optString("tag").takeIf { it.isNotEmpty() }?.let(out::add)
                is String -> el.takeIf { it.isNotEmpty() }?.let(out::add)
            }
        }
        return out
    }
}