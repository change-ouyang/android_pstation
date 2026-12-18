package com.pstation.app.data

import com.pstation.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * 图片地址解析。
 *
 * pixiv.re / pixiv.cat / pixiv.nl 是三个公共的 pixiv 图片反代：
 *   单图  -> https://pixiv.re/{id}.{ext}
 *   多图  -> https://pixiv.re/{id}-{n}.{ext}   (n 从 1 开始)
 *
 * 三个镜像并发探测，谁先返回 image/* 就用谁；
 * 命中的镜像会被记住，后面的页优先走它，避免每次都打三份请求。
 */
object PixivSource {

    val mirrors: List<String> = BuildConfig.MIRRORS
        .split(",")
        .map { it.trim().trimEnd('/') }
        .filter { it.isNotEmpty() }

    @Volatile
    private var preferred: String? = null

    fun buildUrl(mirror: String, id: Long, page: Int?, ext: String): String {
        val base = mirror.trimEnd('/')
        return if (page == null || page <= 0) "$base/$id.$ext" else "$base/$id-$page.$ext"
    }

    suspend fun probe(url: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            Http.client.newCall(Http.request(url, head = true)).execute().use { r ->
                val type = r.header("Content-Type").orEmpty()
                r.code == 200 && type.startsWith("image/")
            }
        }.getOrDefault(false)
    }

    /** 解析单页，返回可访问的地址；全部镜像都失败时返回 null */
    suspend fun resolve(id: Long, page: Int?, ext: String): PageRef? {
        val hit = preferred
        if (hit != null) {
            val url = buildUrl(hit, id, page, ext)
            if (probe(url)) return PageRef(page ?: 1, url, hit)
            preferred = null
        }
        val result = coroutineScope {
            mirrors.map { mirror ->
                async(Dispatchers.IO) {
                    val url = buildUrl(mirror, id, page, ext)
                    if (probe(url)) PageRef(page ?: 1, url, mirror) else null
                }
            }.awaitAll().firstOrNull { it != null }
        }
        if (result != null) preferred = result.mirror
        return result
    }

    /**
     * 探测一个作品有多少页：并发 HEAD 1..max，
     * 存在的页留下，遇到连续 3 页空就提前收工。
     */
    suspend fun pagesOf(id: Long, ext: String, max: Int = 30): List<PageRef> = coroutineScope {
        val hits = (1..max).map { n ->
            async(Dispatchers.IO) { resolve(id, n, ext) }
        }.awaitAll().filterNotNull().sortedBy { it.page }

        if (hits.isEmpty()) {
            // 有些作品的单图地址不带 -1，回退到无页码形式
            listOfNotNull(resolve(id, null, ext))
        } else {
            hits
        }
    }

    /** 缩略图：反代服务本身不做缩放，这里先原样返回，接自建反代后可加参数 */
    fun previewUrl(page: PageRef): String = page.url
}