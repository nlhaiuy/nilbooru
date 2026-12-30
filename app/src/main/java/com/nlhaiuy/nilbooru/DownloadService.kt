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
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 一个下载任务的状态；界面观察它更新横幅/提示，下载本身在前台服务里跑。
 * runId 区分同一 key 的 successive 任务：完成态保留给本次等待者读，
 * 下一次任务换新 runId，旧完成态永不冒充新任务结果。
 */
data class DownloadTaskState(
    val key: String,
    val title: String,
    val runId: Long = 0,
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
    private val lock = Any()
    private val runCounter = AtomicLong(0)

    /**
     * 开始一次任务（原子）：同 key 已有进行中任务则复用它（返回其
     * runId、isNew=false，调用方不再重复启动服务，等待者等同一结果，
     * 不会等一个被去重掉的任务而挂起）；否则登记新 runId 的进行中
     * 状态，覆盖旧完成态。
     */
    fun begin(key: String, title: String, totalBytes: Long): Pair<DownloadTaskState, Boolean> =
        synchronized(lock) {
            val current = _states.value[key]
            if (current != null && !current.finished) {
                current to false
            } else {
                val state = DownloadTaskState(
                    key = key,
                    title = title,
                    runId = runCounter.incrementAndGet(),
                    totalBytes = totalBytes,
                )
                _states.value = _states.value + (key to state)
                state to true
            }
        }

    /** 服务写入进度/完成态；旧 runId 的迟到写入不覆盖新任务。 */
    fun put(state: DownloadTaskState) {
        _states.update { states ->
            val current = states[state.key]
            if (current != null && current.runId > state.runId) {
                states
            } else {
                states + (state.key to state)
            }
        }
    }

    fun isActive(key: String): Boolean = _states.value[key]?.finished == false

    /** 等指定 runId 的完成态；服务每条终止路径都写完成态，不挂起。 */
    suspend fun awaitFinished(key: String, runId: Long): DownloadTaskState =
        states.first { it[key]?.let { state -> state.runId == runId && state.finished } == true }
            .getValue(key)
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
    // 最近一次 onStartCommand 的 startId（与 activeKeys 同锁更新）：
    // finishTask 用它 stopSelf(startId)，新任务已启动时不误停服务。
    private var latestStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val key = intent?.getStringExtra(EXTRA_KEY)
        if (intent == null || key == null) {
            // 无效启动：没有任务在跑才停，有任务不误杀
            val shouldStop = synchronized(activeKeys) {
                latestStartId = startId
                activeKeys.isEmpty()
            }
            if (shouldStop) stopSelf(startId)
            return START_NOT_STICKY
        }
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "下载"
        val notifyId = intent.getIntExtra(EXTRA_NOTIFY_ID, DownloadNotify.UPDATE_ID)
        val runId = intent.getLongExtra(EXTRA_RUN_ID, 0)
        val isNewTask = synchronized(activeKeys) {
            latestStartId = startId
            if (key in activeKeys) {
                false // 同一下载不重复下（正常路径已被 DownloadTasks.begin 复用拦截）
            } else {
                activeKeys += key
                true
            }
        }
        // 无论是否重复触发，先进前台状态（startForegroundService 的系统要求）
        if (foregroundKey == null) {
            foregroundKey = key
            try {
                startForegroundCompat(
                    notifyId,
                    DownloadNotify.buildProgress(this, title, 0, intent.getLongExtra(EXTRA_TOTAL, -1)),
                )
            } catch (e: Exception) {
                // 进前台失败也写完成态，等待者不挂起、activeKeys 不留死任务
                foregroundKey = null
                val message = "下载失败：${e.message ?: e.javaClass.simpleName}"
                if (isNewTask) {
                    DownloadTasks.put(
                        DownloadTaskState(
                            key, title, runId = runId,
                            finished = true, success = false, message = message,
                        ),
                    )
                    finishTask(
                        key, notifyId,
                        DownloadNotify.buildFailed(this, title, message),
                    )
                } else {
                    stopSelf(startId)
                }
                return START_NOT_STICKY
            }
        }
        if (!isNewTask) return START_NOT_STICKY
        DownloadTasks.put(
            DownloadTaskState(
                key, title, runId = runId,
                totalBytes = intent.getLongExtra(EXTRA_TOTAL, -1),
            ),
        )
        scope.launch {
            try {
                val result = when (intent.getStringExtra(EXTRA_KIND)) {
                    KIND_UPDATE -> downloadUpdate(intent, key, title, runId, notifyId)
                    KIND_ORIGINAL -> downloadOriginal(intent, key, title, runId, notifyId)
                    else -> throw IllegalArgumentException("未知下载类型")
                }
                DownloadTasks.put(
                    DownloadTaskState(
                        key, title, runId = runId,
                        doneBytes = result.second, totalBytes = result.second,
                        finished = true, success = true,
                        message = result.first, filePath = result.third,
                    ),
                )
                finishTask(key, notifyId, DownloadNotify.buildDone(this@DownloadService, title, result.first))
            } catch (e: CancellationException) {
                // 取消也写完成态，等待者不挂起
                val message = "下载已取消"
                DownloadTasks.put(
                    DownloadTaskState(
                        key, title, runId = runId,
                        finished = true, success = false, message = message,
                    ),
                )
                runCatching {
                    finishTask(key, notifyId, DownloadNotify.buildFailed(this@DownloadService, title, message))
                }
                throw e
            } catch (e: Exception) {
                val message = "下载失败：${e.message ?: e.javaClass.simpleName}"
                DownloadTasks.put(
                    DownloadTaskState(
                        key, title, runId = runId,
                        finished = true, success = false, message = message,
                    ),
                )
                finishTask(key, notifyId, DownloadNotify.buildFailed(this@DownloadService, title, message))
            }
        }
        return START_NOT_STICKY
    }

    /** 任务结束：发完成/失败通知；还有别的任务则前台通知切到下一个，否则停服务。 */
    private fun finishTask(key: String, notifyId: Int, notification: Notification) {
        val nextKey: String?
        val stopStartId: Int
        synchronized(activeKeys) {
            activeKeys -= key
            nextKey = activeKeys.firstOrNull()
            // 在锁内捕获：此后新启动的任务会更新 latestStartId，
            // stopSelf(旧 startId) 不会停掉带新任务的服务
            stopStartId = latestStartId
        }
        val nm = NotificationManagerCompat.from(this)
        if (nextKey == null) {
            // 保留通知（DETACH），再更新为完成/失败状态
            stopForeground(STOP_FOREGROUND_DETACH)
            foregroundKey = null
            runCatching { nm.notify(notifyId, notification) }
            stopSelf(stopStartId)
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

    private fun reportProgress(
        key: String,
        title: String,
        runId: Long,
        notifyId: Int,
        done: Long,
        total: Long,
    ) {
        DownloadTasks.put(
            DownloadTaskState(key, title, runId = runId, doneBytes = done, totalBytes = total),
        )
        val notification = DownloadNotify.buildProgress(this, title, done, total)
        if (foregroundKey == key) {
            startForegroundCompat(notifyId, notification)
        } else {
            runCatching { NotificationManagerCompat.from(this).notify(notifyId, notification) }
        }
    }

    /** 更新 APK 下载到 cacheDir/updates；返回（完成文案，字节数，文件路径）。 */
    private suspend fun downloadUpdate(
        intent: Intent,
        key: String,
        title: String,
        runId: Long,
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
            // 先查状态码：404 等错误页不能当 APK 落盘（大小未知时无校验可拦）
            if (conn.responseCode !in 200..299) {
                throw IllegalStateException("下载更新失败（HTTP ${conn.responseCode}）")
            }
            conn.inputStream.use { input ->
                tmp.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    var lastNotify = 0L
                    reportProgress(key, title, runId, notifyId, 0, size)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (done - lastNotify >= 512 * 1024) {
                            lastNotify = done
                            reportProgress(key, title, runId, notifyId, done, size)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            tmp.delete()
            throw e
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
    private suspend fun downloadOriginal(
        intent: Intent,
        key: String,
        title: String,
        runId: Long,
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
                reportProgress(key, title, runId, notifyId, 0, total)
                conn.inputStream.use { input ->
                    out.use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var lastNotify = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            doneBytes += read
                            if (doneBytes - lastNotify >= 512 * 1024) {
                                lastNotify = doneBytes
                                reportProgress(key, title, runId, notifyId, doneBytes, total)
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
        private const val EXTRA_RUN_ID = "run_id"

        fun updateKey(tag: String): String = "update:$tag"
        fun originalKey(postId: Long): String = "original:$postId"

        /** 返回本次任务 runId（同 key 进行中则复用其 runId，不重复启动）。 */
        fun startUpdate(context: Context, tag: String, url: String, size: Long): Long {
            val key = updateKey(tag)
            val title = "下载更新 $tag"
            val (state, isNew) = DownloadTasks.begin(key, title, size)
            if (!isNew) return state.runId
            val intent = Intent(context, DownloadService::class.java).apply {
                putExtra(EXTRA_KIND, KIND_UPDATE)
                putExtra(EXTRA_KEY, key)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_RUN_ID, state.runId)
                putExtra(EXTRA_NOTIFY_ID, DownloadNotify.UPDATE_ID)
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_TOTAL, size)
                putExtra(EXTRA_TAG, tag)
            }
            startServiceOrFail(context, intent, key, title, state.runId)
            return state.runId
        }

        /** 返回本次任务 runId（同帖进行中则复用其 runId，不重复启动）。 */
        fun startOriginal(context: Context, post: Post): Long {
            val key = originalKey(post.id)
            val title = "下载原图 #${post.id}"
            val (state, isNew) = DownloadTasks.begin(key, title, post.fileSize)
            if (!isNew) return state.runId
            val intent = Intent(context, DownloadService::class.java).apply {
                putExtra(EXTRA_KIND, KIND_ORIGINAL)
                putExtra(EXTRA_KEY, key)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_RUN_ID, state.runId)
                putExtra(EXTRA_NOTIFY_ID, DownloadNotify.originalId(post.id))
                putExtra(EXTRA_URL, post.originalUrl)
                putExtra(EXTRA_TOTAL, post.fileSize)
                putExtra(EXTRA_POST_ID, post.id)
                putExtra(EXTRA_EXT, post.fileExt)
            }
            startServiceOrFail(context, intent, key, title, state.runId)
            return state.runId
        }

        /** 启动服务失败（后台限制等）写完成态，等待者拿到失败而不是挂起。 */
        private fun startServiceOrFail(
            context: Context,
            intent: Intent,
            key: String,
            title: String,
            runId: Long,
        ) {
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                DownloadTasks.put(
                    DownloadTaskState(
                        key, title, runId = runId,
                        finished = true, success = false,
                        message = "下载失败：${e.message ?: e.javaClass.simpleName}",
                    ),
                )
            }
        }
    }
}
