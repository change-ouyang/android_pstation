package com.pstation.app.data

import okhttp3.Dns
import java.net.InetAddress

/**
 * 把自建 Worker 域名钉到 Cloudflare 的 Workers 段 IP（162.159.x）。
 *
 * 实测（国内直连同一张 1.7MB 图）：
 *   - 域名默认解析到的 104.21.x  → 约 25 KB/s，经常下不完
 *   - pixiv.re 所在的 172.67.x   → 约 37 B/s，几乎卡死
 *   - 162.159.x（Workers 专用段）→ 450–937 KB/s，2–4 秒下完
 *
 * 只对自建 Worker 域名生效，其余域名一律走系统 DNS；
 * 优选 IP 放在最前，系统解析结果兜底，避免某个 IP 在特定网络不通。
 */
object PreferredDns : Dns {

    private const val WORKER_HOST = "img.schoolday.cc.cd"

    private val PREFERRED_IPS = listOf(
        "162.159.152.1",
        "162.159.128.1",
        "162.159.140.1",
        "162.159.132.1",
        "162.159.136.1",
    )

    override fun lookup(hostname: String): List<InetAddress> {
        if (!hostname.equals(WORKER_HOST, ignoreCase = true)) {
            return Dns.SYSTEM.lookup(hostname)
        }

        val preferred = PREFERRED_IPS.mapNotNull { ip ->
            runCatching { InetAddress.getByName(ip) }.getOrNull()
        }
        if (preferred.isEmpty()) return Dns.SYSTEM.lookup(hostname)

        val system = runCatching { Dns.SYSTEM.lookup(hostname) }.getOrDefault(emptyList())
        return (preferred + system).distinctBy { it.hostAddress }
    }
}