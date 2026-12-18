package com.pstation.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * App 内检查更新：读公开仓库的 latest release（仓库已公开，匿名可读）。
 * 版本号约定：tag = v1.0.<versionCode>，APK 资产名 = PStation-1.0.<versionCode>.apk
 */
object UpdateChecker {

    private const val RELEASE_API =
        "https://api.github.com/repos/change-ouyang/android_pstation/releases/latest"

    data class Latest(
        val versionCode: Int,
        val versionName: String,
        val apkUrl: String,
        val sizeBytes: Long,
    )

    /** 查最新版；网络/解析失败返回 null */
    suspend fun check(): Latest? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(RELEASE_API)
                .header("User-Agent", Http.UA)
                .header("Accept", "application/vnd.github+json")
                .build()

            Http.client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@use null
                val body = r.body?.string().orEmpty()
                if (body.isBlank()) return@use null

                val json = JSONObject(body)
                val tag = json.optString("tag_name").trim()          // v1.0.23
                if (tag.isEmpty()) return@use null

                val versionCode = tag.substringAfterLast('.')
                    .filter { it.isDigit() }
                    .toIntOrNull() ?: return@use null

                val assets = json.optJSONArray("assets") ?: return@use null
                var apkUrl = ""
                var size = 0L
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    val name = a.optString("name")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = a.optString("browser_download_url")
                        size = a.optLong("size")
                        break
                    }
                }
                if (apkUrl.isBlank()) return@use null

                Latest(
                    versionCode = versionCode,
                    versionName = tag.removePrefix("v"),
                    apkUrl = apkUrl,
                    sizeBytes = size,
                )
            }
        }.getOrNull()
    }

    /** 下载 APK 到目标文件，进度回调 0..100（大文件不设总时长限制） */
    suspend fun download(
        url: String,
        dest: File,
        onProgress: (Int) -> Unit,
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            dest.parentFile?.mkdirs()

            val req = Request.Builder()
                .url(url)
                .header("User-Agent", Http.UA)
                .build()

            val call = Http.client.newCall(req)
            call.timeout().timeout(0, TimeUnit.MILLISECONDS)

            call.execute().use { r ->
                if (!r.isSuccessful) return@use false
                val body = r.body ?: return@use false
                val total = body.contentLength()

                var read = 0L
                var lastPct = -1

                body.byteStream().use { input ->
                    dest.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            read += n
                            if (total > 0) {
                                val pct = ((read * 100) / total).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                    }
                }
                true
            }
        }.getOrDefault(false)
    }
}