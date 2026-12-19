package com.pstation.app.data

import com.pstation.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * 图片地址解析。
 *
 * pixiv.re / pixiv.cat / pixiv.nl 是三个公共 pixiv 图片反代：
 *   单图  -> https://pixiv.re/{id}.{ext}
 *   多图  -> https://pixiv.re/{id}-{n}.{ext}   (n 从 1 开始)
 *
 * 注意国内网络下只有 pixiv.re 通常可直连，另两个会连不上——
 * 所以这里「谁先回来用谁」，绝不等注定超时的镜像把首屏拖住。
 */
object PixivSource {

    val mirrors: List<String> = BuildConfig.MIRRORS
        .split(",")
        .map { it.trim().trimEnd('/') }
        .filter { it.isNotEmpty() }

    private val preferred = AtomicReference<String?>(null)

    /** 单次探测硬超时：连不上的镜像早点放弃 */
    private const val PROBE_TIMEOUT_SEC = 8L

    /** 整轮解析硬超时 */
    private const val RESOLVE_TIMEOUT_MS = 12_000L

    /** 同一 id + 格式的结果缓存：60 秒内再次解析直接复用，不再打网络 */
    private const val CACHE_TTL_MS = 60_000L
    private data class CachedPages(val at: Long, val pages: List<PageRef>)
    private val pageCache = ConcurrentHashMap<String, CachedPages>()

    /** 自建 Worker：内容与官方一致，但受链路限制比较慢，只用于「刷新」和兜底 */
    private const val CORRECT_MIRROR = "https://img.schoolday.cc.cd"

    /** 非 0 时给每张图带 `?v=<token>`，用来绕开第三方 CDN 里缓存的旧版本 */
    @Volatile
    private var cacheBustToken: Long = 0L

    /** 刷新后优先走内容正确的自建镜像 */
    @Volatile
    private var preferCorrect = false

    /** 下次解析强制换一批缓存 key（重新回源，拿当前版本的图） */
    fun forceRefresh() {
        cacheBustToken = System.currentTimeMillis()
        preferCorrect = true
        // 清掉记忆的镜像，否则会继续先试原来那个（可能给旧缓存）
        preferred.set(null)
    }

    /** 普通解析时复位，回到「快优先」的默认顺序 */
    fun resetPreference() {
        preferCorrect = false
    }

    private fun orderedMirrors(): List<String> {
        if (!preferCorrect) return mirrors
        return listOf(CORRECT_MIRROR) + mirrors.filterNot { it == CORRECT_MIRROR }
    }

    fun buildUrl(
        mirror: String,
        id: Long,
        page: Int?,
        ext: String,
        version: String = "",
    ): String {
        val base = mirror.trimEnd('/')
        val path = if (page == null || page <= 0) "$base/$id.$ext" else "$base/$id-$page.$ext"
        // version 来自官方 updateDate：同一版本内 URL 恒定（图床与 Coil 都能命中缓存），
        // 作者一改图 official 戳就变，URL 跟着变，旧缓存自动作废。
        val tag = version.ifBlank {
            if (cacheBustToken > 0L) cacheBustToken.toString() else ""
        }
        return if (tag.isNotEmpty()) "$path?v=$tag" else path
    }

    /**
     * 探测地址能否出图。
     * HEAD 成功就看 Content-Type；HEAD 给不出结论（200 无类型 / 403 / 405 / 501）才补一次
     * `Range: bytes=0-0` 的 GET。网络直接失败就判死，不再补第二刀——否则每次都要白等两倍超时。
     */
    suspend fun probe(url: String): Boolean = withContext(Dispatchers.IO) {
        val verdict: Boolean? = try {
            val call = Http.client.newCall(Http.request(url, head = true))
            call.timeout().timeout(PROBE_TIMEOUT_SEC, TimeUnit.SECONDS)
            call.execute().use { r ->
                val type = r.header("Content-Type").orEmpty()
                when {
                    r.code == 200 && type.startsWith("image/") -> true
                    r.code == 200 || r.code == 403 || r.code == 405 || r.code == 501 -> null
                    else -> false
                }
            }
        } catch (t: Throwable) {
            false
        }

        if (verdict != null) return@withContext verdict

        try {
            val call = Http.client.newCall(
                Http.imageRequest(url).newBuilder()
                    .header("Range", "bytes=0-0")
                    .build(),
            )
            call.timeout().timeout(PROBE_TIMEOUT_SEC, TimeUnit.SECONDS)
            call.execute().use { r ->
                val type = r.header("Content-Type").orEmpty()
                (r.code == 200 || r.code == 206) && type.startsWith("image/")
            }
        } catch (t: Throwable) {
            false
        }
    }

    /** 解析单页：命中过的镜像先试，不行再三镜像竞速，第一个成功的立即返回 */
    suspend fun resolve(id: Long, page: Int?, ext: String, version: String = ""): PageRef? {
        preferred.get()?.let { hit ->
            val url = buildUrl(hit, id, page, ext, version)
            if (probe(url)) return PageRef(page ?: 1, url, hit)
            preferred.compareAndSet(hit, null)
        }

        return coroutineScope {
            // 刷新模式：只信内容正确的自建镜像，逐个试（不竞速，避免快的旧缓存胜出）
            if (preferCorrect) {
                for (mirror in orderedMirrors()) {
                    val url = buildUrl(mirror, id, page, ext, version)
                    if (probe(url)) return@coroutineScope PageRef(page ?: 1, url, mirror)
                }
                return@coroutineScope null
            }

            val winner = Channel<PageRef>(Channel.BUFFERED)
            val jobs = mirrors.map { mirror ->
                launch(Dispatchers.IO) {
                    val url = buildUrl(mirror, id, page, ext, version)
                    if (probe(url)) winner.trySend(PageRef(page ?: 1, url, mirror))
                }
            }

            val first = withTimeoutOrNull(RESOLVE_TIMEOUT_MS) { winner.receive() }
            jobs.forEach { it.cancel() }
            winner.close()

            first?.let { preferred.compareAndSet(null, it.mirror) }
            first
        }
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
        version: String = "",
    ): List<PageRef> = coroutineScope {
        val cacheKey = "$id-$ext-$version"
        pageCache[cacheKey]?.let { cached ->
            if (System.currentTimeMillis() - cached.at < CACHE_TTL_MS) {
                return@coroutineScope cached.pages
            }
            pageCache.remove(cacheKey)
        }

        val limit = (pageCount.takeIf { it > 0 } ?: max).coerceIn(1, max)

        val hits = (1..limit).map { n ->
            async(Dispatchers.IO) { resolve(id, n, ext, version) }
        }.awaitAll().filterNotNull().sortedBy { it.page }

        val result = if (hits.isEmpty()) {
            // 少数作品的单图地址不带 -1，回退到无页码形式
            listOfNotNull(resolve(id, null, ext, version))
        } else {
            hits
        }

        if (result.isNotEmpty()) {
            pageCache[cacheKey] = CachedPages(System.currentTimeMillis(), result)
        }
        result
    }

    /** 清空解析缓存（换格式后想强制重新探测时可调） */
    fun clearCache() = pageCache.clear()
}