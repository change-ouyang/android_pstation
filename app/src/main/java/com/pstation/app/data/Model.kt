package com.pstation.app.data

/** 一页图片：页码、真实可访问地址、命中的镜像 */
data class PageRef(
    val page: Int,
    val url: String,
    val mirror: String,
)

/** pixiv 作品元信息 */
data class IllustInfo(
    val id: Long = 0L,
    val title: String = "",
    val user: String = "",
    /** 作者主页 id，用来拼 pixiv://users/{id} 深链 */
    val userId: Long = 0L,
    val tags: List<String> = emptyList(),
    val pageCount: Int = 0,
    val date: String = "",
    /**
     * 作品当前版本戳（官方 updateDate 压成 yyyyMMddHHmm）。
     * 拼进图片 URL 的 ?v= 里：作者改图后官方戳会变，图床与 Coil 的旧缓存自然失效；
     * 没改就一直是同一个值，缓存照常命中，不会每次都回源。
     */
    val version: String = "",
)