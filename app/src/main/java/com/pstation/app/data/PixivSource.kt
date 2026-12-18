package com.pstation.app.data

import com.pstation.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference

/**
 * 图片地址解析。
 *
 * pixiv.re / pixiv.cat / pixiv.nl 是三个公共 pixiv 图片反代：
 *   单图  -> https://pixiv.re/{id}.{ext}
 *   多图  -> https://pixiv.re/{id}-{n}.{ext}   (n 从 1 开始)
 *
 * 三个镜像并发探测，谁先返回图片（Content-Type 以 image 开头）就用谁；命中的镜像记下来，后续优先复用。
 */
object PixivSource {

    val mirrors: List<String> = BuildConfig.MIRRORS
        .split(",")
        .map { it.trim().trimEnd('/') }
        .filter { it.isNotEmpty() }

    private val preferred = AtomicReference<String?>(null)

    fun buildUrl(mirror: String, id: Long, page: Int?, ext: String): String {
        val base = mirror.trimEnd('/')
        return if (page == null || page <= 0) "$base/$id.$ext" else "$base/$id-$page.$ext"
    }

    /**
     * 探测地址是否真能出图。
     * 先发 HEAD（省流量）；HEAD 被拒 403/405/501 或 200 但没给 Content-Type 时，
     * 退回 `Range: bytes=0-0` 的 GET，只取一个字节再判一次。
     */
    suspend fun probe(url: String): Boolean = withContext(Dispatchers.IO) {
        val byHead: Boolean? = runCatching {
            Http.client.newCall(Http.request(url, head = true)).execute().use { r ->
                val type = r.header("Content-Type").orEmpty()
                when {
                    r.code == 200 && type.startsWith("image/") -> true
                    r.code == 200 -> null
                    r.code == 403 || r.code == 405 || r.code == 501 -> null
                    else -> false
                }
            }
        }.getOrNull()

        if (byHead != null) return@withContext byHead

        runCatching {
            val req = Http.imageRequest(url).newBuilder()
                .header("Range", "bytes=0-0")
                .build()
            Http.client.newCall(req).execute().use { r ->
                val type = r.header("Content-Type").orEmpty()
                (r.code == 200 || r.code == 206) && type.startsWith("image/")
            }
        }.getOrDefault(false)
    }

    /** 解析单页，返回可访问的地址；所有镜像都失败时返回 null */
    suspend fun resolve(id: Long, page: Int?, ext: String): PageRef? {
        preferred.get()?.let { hit ->
            val url = buildUrl(hit, id, page, ext)
            if (probe(url)) return PageRef(page ?: 1, url, hit)
            preferred.compareAndSet(hit, null)
        }

        val result = coroutineScope {
            mirrors.map { mirror ->
                async(Dispatchers.IO) {
                    val url = buildUrl(mirror, id, page, ext)
                    if (probe(url)) PageRef(page ?: 1, url, mirror) else null
                }
            }.awaitAll().firstOrNull { it != null }
        }

        if (result != null) preferred.compareAndSet(null, result.mirror)
        return result
    }

    /**
     * 探测一个作品有多少页。
     * 接口已经给了 pageCount 就按它探，拿不到时最多探 max 页。
     */
    suspend fun pagesOf(
        id: Long,
        ext: String,
        max: Int = 30,
        pageCount: Int = 0,
    ): List<PageRef> = coroutineScope {
        val limit = (pageCount.takeIf { it > 0 } ?: max).coerceIn(1, max)

        val hits = (1..limit).map { n ->
            async(Dispatchers.IO) { resolve(id, n, ext) }
        }.awaitAll().filterNotNull().sortedBy { it.page }

        if (hits.isEmpty()) {
            // 少数作品的单图地址不带 -1，回退到无页码形式
            listOfNotNull(resolve(id, null, ext))
        } else {
            hits
        }
    }
}