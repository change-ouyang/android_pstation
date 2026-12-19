package com.pstation.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/**
 * 把自建 Worker 域名钉到 Cloudflare 的 Workers 段 IP（162.159.x），
 * 并在每次启动时并发测速，把最快的排到最前面。
 *
 * 为什么需要：
 *   同一张 1.7MB 的图，CF 不同 IP 段在国内速度能差几百倍
 *   （104.21/172.67 → 25KB/s ~ 37B/s；162.159 → 450-937KB/s）
 *   IP 段归属稳定，但「哪个 IP 在你这条线路上快」会随运营商/拥塞变化。
 *
 * 兜底顺序：测速排序结果 → 其余候选 → 系统 DNS。
 */
object PreferredDns : Dns {

    private const val WORKER_HOST = "img.schoolday.cc.cd"
    private const val PREFS = "pstation_dns"
    private const val KEY_RANKED = "ranked_ips"

    /** 162.158.0.0/15 段内的候选（CF Workers 常用） */
    private val CANDIDATES = listOf(
        "162.159.152.1",
        "162.159.128.1",
        "162.159.140.1",
        "162.159.132.1",
        "162.159.136.1",
        "162.159.144.1",
        "162.159.148.1",
        "162.159.156.1",
    )

    @Volatile
    private var ranked: List<String> = CANDIDATES

    /** 上次测速结果（下次启动先按它排，测速完再更新） */
    fun loadCache(context: Context) {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_RANKED, null)
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() && it in CANDIDATES }
            ?: return

        if (saved.isNotEmpty()) {
            ranked = saved + CANDIDATES.filterNot { it in saved }
        }
    }

    private fun saveCache(context: Context, list: List<String>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RANKED, list.joinToString(","))
            .apply()
    }

    override fun lookup(hostname: String): List<InetAddress> {
        if (!hostname.equals(WORKER_HOST, ignoreCase = true)) {
            return Dns.SYSTEM.lookup(hostname)
        }

        val preferred = ranked.mapNotNull { ip ->
            runCatching { InetAddress.getByName(ip) }.getOrNull()
        }
        if (preferred.isEmpty()) return Dns.SYSTEM.lookup(hostname)

        val system = runCatching { Dns.SYSTEM.lookup(hostname) }.getOrDefault(emptyList())
        return (preferred + system).distinctBy { it.hostAddress }
    }

    /**
     * 并发测一遍候选 IP 的首字节耗时，按快慢重排。
     * 只发 HEAD 到根路径（返回 400 用法提示，不触发图片回源），流量几乎为零。
     */
    suspend fun refreshRanking(context: Context) = withContext(Dispatchers.IO) {
        val measured = coroutineScope {
            CANDIDATES.map { ip ->
                async { ip to measure(ip) }
            }.awaitAll()
        }

        val usable = measured
            .filter { it.second in 1..4000 }
            .sortedBy { it.second }
            .map { it.first }

        if (usable.size >= 2) {
            val ordered = usable + CANDIDATES.filterNot { it in usable }
            ranked = ordered
            saveCache(context, ordered)
        }
    }

    private fun measure(ip: String): Long = runCatching {
        val probeClient = OkHttpClient.Builder()
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> =
                    listOf(InetAddress.getByName(ip))
            })
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .build()

        probeClient.newCall(
            Request.Builder().url("https://$WORKER_HOST/").head().build(),
        ).execute().use { r ->
            // 任何状态码都算链路通，用「发出→收到首响应」的耗时衡量
            r.receivedResponseAtMillis - r.sentRequestAtMillis
        }
    }.getOrDefault(Long.MAX_VALUE)
}