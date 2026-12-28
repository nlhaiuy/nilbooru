package app.nilbooru.data

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

object Downloads {
    /** Downloads [url] into Pictures/nilbooru. Returns the display name. */
    suspend fun downloadOriginal(context: Context, post: Post): String =
        withContext(Dispatchers.IO) {
            val url = post.originalUrl ?: throw IOException("没有可下载的原图地址")
            val ext = post.ext.ifBlank { "jpg" }
            val displayName = "danbooru_${post.id}.$ext"
            val mime = when (ext) {
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "gif" -> "image/gif"
                "webp" -> "image/webp"
                "mp4" -> "video/mp4"
                "webm" -> "video/webm"
                "zip" -> "application/zip"
                else -> "application/octet-stream"
            }
            val collection = if (mime.startsWith("video/")) {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            val relativePath = if (mime.startsWith("video/")) {
                Environment.DIRECTORY_MOVIES + "/nilbooru"
            } else {
                Environment.DIRECTORY_PICTURES + "/nilbooru"
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(collection, values)
                ?: throw IOException("无法创建下载文件")
            try {
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 120_000
                    setRequestProperty("User-Agent", "nilbooru/1.0 (Android; danbooru client)")
                }
                try {
                    if (connection.responseCode !in 200..299) {
                        throw IOException("下载失败（HTTP ${connection.responseCode}）")
                    }
                    val output = resolver.openOutputStream(uri)
                        ?: throw IOException("无法写入下载文件")
                    connection.inputStream.use { input ->
                        output.use { input.copyTo(it) }
                    }
                } finally {
                    connection.disconnect()
                }
                val done = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(uri, done, null, null)
                displayName
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        }
}
