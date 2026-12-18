package com.pstation.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * 打开 pixiv 页面：优先交给手机里已安装的 pixiv App（深链），
 * 没装或深链没人接就退回浏览器。
 */
object PixivLinks {

    /** 作者主页 */
    fun openUser(context: Context, userId: Long): Boolean {
        if (userId <= 0L) return false

        // pixiv App 的用户页 scheme 各版本写法不一，按顺序试
        val candidates = listOf(
            "pixiv://users/$userId",
            "pixiv://user/$userId",
        )
        for (link in candidates) {
            if (launch(context, link)) return true
        }
        return launch(context, "https://www.pixiv.net/users/$userId")
    }

    /** 作品详情页 */
    fun openIllust(context: Context, illustId: Long): Boolean {
        if (illustId <= 0L) return false

        val candidates = listOf(
            "pixiv://illusts/$illustId",
            "pixiv://illust/$illustId",
        )
        for (link in candidates) {
            if (launch(context, link)) return true
        }
        return launch(context, "https://www.pixiv.net/artworks/$illustId")
    }

    private fun launch(context: Context, url: String): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}