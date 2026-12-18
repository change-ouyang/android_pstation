package com.pstation.app.dl

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.pstation.app.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ResponseBody
import java.io.File
import java.io.IOException

/**
 * 把网络图片写进系统相册。
 * Android 10 (Q) 及以上走 MediaStore + IS_PENDING，全程不要存储权限；
 * 9 及以下走公共 Pictures 目录 + MediaScanner，需要外部存储写权限。
 */
object SaveToGallery {

    private const val ALBUM = "PStation"

    fun hasStoragePermission(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED

    suspend fun save(
        context: Context,
        url: String,
        displayName: String,
        mime: String,
    ): Uri? = withContext(Dispatchers.IO) {
        if (!hasStoragePermission(context)) return@withContext null

        runCatching {
            Http.client.newCall(Http.imageRequest(url)).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body ?: return@use null
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    saveViaMediaStore(context, body, displayName, mime)
                } else {
                    saveViaPublicDir(context, body, displayName, mime)
                }
            }
        }.getOrNull()
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveViaMediaStore(
        context: Context,
        body: ResponseBody,
        displayName: String,
        mime: String,
    ): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$ALBUM")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return null

        try {
            val out = resolver.openOutputStream(uri)
                ?: throw IOException("openOutputStream returned null")
            out.use { stream -> body.byteStream().use { it.copyTo(stream) } }
        } catch (t: Throwable) {
            // 失败时把这行 pending 记录删掉，别在相册数据库里留半截空行
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }

        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return uri
    }

    @Suppress("DEPRECATION")
    private fun saveViaPublicDir(
        context: Context,
        body: ResponseBody,
        displayName: String,
        mime: String,
    ): Uri? {
        val root = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        val dir = File(root, ALBUM)
        if (!dir.exists() && !dir.mkdirs()) return null

        val file = File(dir, displayName)
        file.outputStream().use { out ->
            body.byteStream().use { it.copyTo(out) }
        }

        MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(mime), null)
        return Uri.fromFile(file)
    }
}