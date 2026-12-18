package com.pstation.app.util

import android.content.Context
import coil.ImageLoader
import com.pstation.app.data.Http
import okhttp3.OkHttpClient

/**
 * Coil 默认的 OkHttp 不带 Referer，直接加载 i.pximg.net 会 403。
 * 这里给 Coil 塞一个统一加头的 OkHttp 客户端。
 */
object CoilSetup {

    fun build(context: Context): ImageLoader =
        ImageLoader.Builder(context)
            .okHttpClient {
                OkHttpClient.Builder()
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