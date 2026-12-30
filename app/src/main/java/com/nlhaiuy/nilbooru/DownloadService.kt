package com.nlhaiuy.nilbooru

import android.app.Notification
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.MediaStore
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 一个下载任务的状态；界面观察它更新横幅/提示，下载本身在前台服务里跑。 */
data class DownloadTaskState(
    val key: String,
    val title: String,
    val doneBytes: Long = 0,
    val totalBytes: Long = -1,
    val finished: Boolean = false,
    val success: Boolean = false,
    val message: String? = null,
    val filePath: String? = null,
)

/** 下载任务状态表（进程内）。服务写入，界面读取；进程被杀后由通知与缓存文件兜底。 */
object DownloadTasks {
    private val _states = MutableStateFlow<Map<String, DownloadTaskState>>(emptyMap())
    val states: StateFlow<Map<String, DownloadTaskState>> = _states.asStateFlow()

    fun put(state: DownloadTaskState) {
        _states.update { it + (state.key to state) }
    }

    fun isActive(key: String): Boolean = _states.value[key]?.finished == false
}

/**
 * 下载前台服务（Android 标准做法）：foregroundServiceType=dataSync，
 * 常驻通知即进度通知。离开应用、划掉最近任务都不中断，系统不会随便回收。
 * 更新 APK 与原图下载都走这里；界面只发指令、观察 [DownloadTasks]。
 *
 * POST_NOTIFICATIONS 未授权时：服务照常运行，startForeground 仍须传通知，
 * 系统不把通知显示在通知栏（只在任务管理器可见），应用内横幅照常。
 */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeKeys = mutableSetOf<String>()
    private var foregroundKey: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        val key = intent.getStringExtra(EXTRA_KEY) ?: run {
            stopSelf()
            return START_NOT_STICKY
        }
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "下载"
        val notifyId = intent.getIntExtra(EXTRA_NOTIFY_ID, DownloadNotify.UPDATE_ID)
        // 无论是否重复触发，先进前台状态（startForegroundService 的系统要求）
        if (foregroundKey == null) {
            foregroundKey = key
            startForegroundCompat(
                notifyId,
                DownloadNotify.buildProgress(this, title, 0, intent.getLongExtra(EXTRA_TOTAL, -1)),
            )
        }
        synchronized(activeKeys) {
            if (key in activeKeys) return START_NOT_STICKY // 同一下载不重复下
            activeKeys += key
        }
        DownloadTasks.put(
            DownloadTaskState(key, title, totalBytes = intent.getLongExtra(EXTRA_TOTAL, -1)),
        )
        scope.launch {
            try {
                val result = when (intent.getStringExtra(EXTRA_KIND)) {
                    KIND_UPDATE -> downloadUpdate(intent, key, title, notifyId)
                    KIND_ORIGINAL -> downloadOriginal(intent, key, title, notifyId)
                    else -> throw IllegalArgumentException("未知下载类型")
                }
                DownloadTasks.put(
                    DownloadTaskState(
                        key, title,
                        doneBytes = result.second, totalBytes = result.second,
                        finished = true, success = true,
                        message = result.first, filePath = result.third,
                    ),
                )
                finishTask(key, notifyId, DownloadNotify.buildDone(this@DownloadService, title, result.first))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = "下载失败：${e.message ?: e.javaClass.simpleName}"
                DownloadTasks.put(
                    DownloadTaskState(key, title, finished = true, success = false, message = message),
                )
                finishTask(key, notifyId, DownloadNotify.buildFailed(this@DownloadService, title, message))
            }
        }
        return START_NOT_STICKY
    }

    /** 任务结束：发完成/失败通知；还有别的任务则前台通知切到下一个，否则停服务。 */
    private fun finishTask(key: String, notifyId: Int, notification: Notification) {
        val nextKey: String?
        synchronized(activeKeys) {
            activeKeys -= key
            nextKey = activeKeys.firstOrNull()
        }
        val nm = NotificationManagerCompat.from(this)
        if (nextKey == null) {
            // 保留通知（DETACH），再更新为完成/失败状态
            stopForeground(STOP_FOREGROUND_DETACH)
            foregroundKey = null
            runCatching { nm.notify(notifyId, notification) }
            stopSelf()
        } else {
            if (foregroundKey == key) {
                foregroundKey = nextKey
                val next = DownloadTasks.states.value[nextKey]
                if (next != null) {
                    startForegroundCompat(
                        notifyIdOf(nextKey),
                        DownloadNotify.buildProgress(this, next.title, next.doneBytes, next.totalBytes),
                    )
                }
            }
            runCatching { nm.notify(notifyId, notification) }
        }
    }

    private fun notifyIdOf(key: String): Int =
        if (key.startsWith("original:")) {
            DownloadNotify.originalId(key.removePrefix("original:").toLongOrNull() ?: 0)
        } else {
            DownloadNotify.UPDATE_ID
        }

    private fun startForegroundCompat(id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(id, notification)
        }
    }

    private fun reportProgress(key: String, title: String, notifyId: Int, done: Long, total: Long) {
        DownloadTasks.put(DownloadTaskState(key, title, doneBytes = done, totalBytes = total))
        val notification = DownloadNotify.buildProgress(this, title, done, total)
        if (foregroundKey == key) {
            startForegroundCompat(notifyId, notification)
        } else {
            runCatching { NotificationManagerCompat.from(this).notify(notifyId, notification) }
        }
    }

    /** 更新 APK 下载到 cacheDir/updates；返回（完成文案，字节数，文件路径）。 */
    private fun downloadUpdate(
        intent: Intent,
        key: String,
        title: String,
        notifyId: Int,
    ): Triple<String, Long, String?> {
        val tag = intent.getStringExtra(EXTRA_TAG) ?: throw IllegalArgumentException("缺少版本标签")
        val url = intent.getStringExtra(EXTRA_URL) ?: throw IllegalArgumentException("缺少下载地址")
        val size = intent.getLongExtra(EXTRA_TOTAL, -1)
        val dir = File(cacheDir, "updates").apply { mkdirs() }
        val out = File(dir, "nilbooru-$tag.apk")
        if (out.exists() && size > 0 && out.length() == size) {
            return Triple("已下载 ${formatBytes(out.length())}，即将安装", out.length(), out.absolutePath)
        }
        val tmp = File(dir, "download-$tag.tmp")
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.setRequestProperty("User-Agent", "nilbooru-updater")
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        try {
            conn.inputStream.use { input ->
                tmp.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    var lastNotify = 0L
                    reportProgress(key, title, notifyId, 0, size)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (done - lastNotify >= 512 * 1024) {
                            lastNotify = done
                            reportProgress(key, title, notifyId, done, size)
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        if (size > 0 && tmp.length() != size) {
            throw IllegalStateException("下载不完整 ${tmp.length()}/$size")
        }
        out.delete()
        if (!tmp.renameTo(out)) throw IllegalStateException("下载文件落盘失败")
        return Triple("已下载 ${formatBytes(out.length())}，即将安装", out.length(), out.absolutePath)
    }

    /** 原图下载到相册（图片 Pictures/nilbooru、视频 Movies/nilbooru、ugoira zip 到 Download/nilbooru）。 */
    private fun downloadOriginal(
        intent: Intent,
        key: String,
        title: String,
        notifyId: Int,
    ): Triple<String, Long, String?> {
        val postId = intent.getLongExtra(EXTRA_POST_ID, 0)
        val url = intent.getStringExtra(EXTRA_URL) ?: throw DanbooruException("原图不可用，无法下载")
        val ext = intent.getStringExtra(EXTRA_EXT)?.ifBlank { "jpg" } ?: "jpg"
        val fileSize = intent.getLongExtra(EXTRA_TOTAL, -1)
        val fileName = "danbooru_$postId.$ext"
        val resolver = contentResolver
        val isQ = Build.VERSION.SDK_INT >= 29
        val collection: Uri
        val relativePath: String
        when {
            ext == "mp4" || ext == "webm" -> {
                collection = if (isQ) {
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                }
                relativePath = "Movies/nilbooru"
            }
            ext == "zip" -> {
                collection = if (isQ) {
                    MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Files.getContentUri("external")
                }
                relativePath = "Download/nilbooru"
            }
            else -> {
                collection = if (isQ) {
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                }
                relativePath = "Pictures/nilbooru"
            }
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType(ext))
            if (isQ) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(collection, values)
            ?: throw DanbooruException("无法在相册创建文件")
        var doneBytes = 0L
        try {
            val conn = URL(url).openConnection() as HttpURLConnection
            try {
                conn.setRequestProperty("User-Agent", USER_AGENT)
                conn.connectTimeout = 15_000
                conn.readTimeout = 60_000
                if (conn.responseCode !in 200..299) {
                    throw DanbooruException("下载失败（HTTP ${conn.responseCode}）")
                }
                val out = resolver.openOutputStream(uri)
                    ?: throw DanbooruException("无法打开相册文件写入")
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: fileSize
                reportProgress(key, title, notifyId, 0, total)
                conn.inputStream.use { input ->
                    out.use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var lastNotify = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            doneBytes += read
                            if (doneBytes - lastNotify >= 512 * 1024) {
                                lastNotify = doneBytes
                                reportProgress(key, title, notifyId, doneBytes, total)
                            }
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
            if (isQ) {
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        return Triple("已保存到 $relativePath/$fileName", doneBytes, null)
    }

    private fun mimeType(ext: String): String = when (ext) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "avif" -> "image/avif"
        "mp4" -> "video/mp4"
        "webm" -> "video/webm"
        "zip" -> "application/zip"
        else -> "application/octet-stream"
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val KIND_UPDATE = "update"
        private const val KIND_ORIGINAL = "original"
        private const val EXTRA_KIND = "kind"
        private const val EXTRA_KEY = "key"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_NOTIFY_ID = "notify_id"
        private const val EXTRA_URL = "url"
        private const val EXTRA_TOTAL = "total"
        private const val EXTRA_TAG = "tag"
        private const val EXTRA_POST_ID = "post_id"
        private const val EXTRA_EXT = "ext"

        fun updateKey(tag: String): String = "update:$tag"
        fun originalKey(postId: Long): String = "original:$postId"

        fun startUpdate(context: Context, tag: String, url: String, size: Long) {
            val intent = Intent(context, DownloadService::class.java).apply {
                putExtra(EXTRA_KIND, KIND_UPDATE)
                putExtra(EXTRA_KEY, updateKey(tag))
                putExtra(EXTRA_TITLE, "下载更新 $tag")
                putExtra(EXTRA_NOTIFY_ID, DownloadNotify.UPDATE_ID)
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_TOTAL, size)
                putExtra(EXTRA_TAG, tag)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun startOriginal(context: Context, post: Post) {
            val intent = Intent(context, DownloadService::class.java).apply {
                putExtra(EXTRA_KIND, KIND_ORIGINAL)
                putExtra(EXTRA_KEY, originalKey(post.id))
                putExtra(EXTRA_TITLE, "下载原图 #${post.id}")
                putExtra(EXTRA_NOTIFY_ID, DownloadNotify.originalId(post.id))
                putExtra(EXTRA_URL, post.originalUrl)
                putExtra(EXTRA_TOTAL, post.fileSize)
                putExtra(EXTRA_POST_ID, post.id)
                putExtra(EXTRA_EXT, post.fileExt)
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
