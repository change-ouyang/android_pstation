package com.pstation.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.pstation.app.data.PreferredDns
import com.pstation.app.util.CoilSetup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 让 Coil 全局走带 Referer 的 OkHttp，不再依赖已废弃的 LocalImageLoader。
 * 另外在启动时后台测一遍镜像 IP，把最快的排到前面。
 */
class PStationApp : Application(), ImageLoaderFactory {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()

        PreferredDns.loadCache(this)
        appScope.launch {
            runCatching { PreferredDns.refreshRanking(this@PStationApp) }
        }
    }

    override fun newImageLoader(): ImageLoader = CoilSetup.build(this)
}