package com.pstation.app.util

import android.content.Context
import coil.ImageLoader
import com.pstation.app.data.Http
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Coil 默认的 OkHttp 不带 Referer，直接加载 i.pximg.net 会 403。
 * 这里给 Coil 塞一个统一加头的 OkHttp 客户端。
 */
object CoilSetup {

    fun build(context: Context): ImageLoader =
        ImageLoader.Builder(context)
            .okHttpClient {
                OkHttpClient.Builder()
                    .dns(com.pstation.app.data.PreferredDns)
                    .connectTimeout(20, TimeUnit.SECONDS)
                    // 大图 + 慢速链路：读超时放到 120 秒，宁可慢也要下完
                    .readTimeout(120, TimeUnit.SECONDS)
                    .addInterceptor { chain ->
                        val request = chain.request().newBuilder()
                            .header("Referer", Http.REFERER)
                            .header("User-Agent", Http.UA)
                            .build()
                        chain.proceed(request)
                    }
                    .build()
            }
            .crossfade(true)
            .build()
}