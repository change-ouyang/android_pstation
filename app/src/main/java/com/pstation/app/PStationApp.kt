package com.pstation.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.pstation.app.util.CoilSetup

/**
 * 让 Coil 全局走带 Referer 的 OkHttp，不再依赖已废弃的 LocalImageLoader。
 */
class PStationApp : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader = CoilSetup.build(this)
}