package com.nlhaiuy.nilbooru

import android.content.ContentValues
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.provider.MediaStore
import androidx.core.app.NotificationManagerCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.await
import androidx.work.workDataOf
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Request

/** 下载完成结果（WorkInfo.outputData 还原）：完成文案 + 更新 APK 路径（原图为 null）。 */
data class DownloadResult(val message: String, val filePath: String?)

/**
 * 下载入口（官方 WorkManager 接法，替代手写 DownloadService +
 * DownloadTasks 进程内注册表）：更新 APK 与原图各一条 unique work
 * （update:<tag> / original:<postId>，ExistingWorkPolicy.KEEP 去重），
 * 输入/进度/结果全走 WorkManager 持久化的 inputData / setProgress /
 * outputData，界面观察 WorkInfo flow。进程被杀、重启后任务由
 * WorkManager 重新排队（输入数据在它的数据库里，不靠进程内存）；
 * 已下载完整的更新 APK 命中文件直接完成。
 *
 * 去重竞态：先查 unique work 是否有未完成任务，有则复用其 id
 * 等同一结果（KEEP 会丢弃新请求，等新 id 会挂起）；查+入队用
 * 进程内 Mutex 串行（单进程应用），不是任务注册表——任务状态
 * 本体只在 WorkManager。
 */
object DownloadWork {
    private val enqueueMutex = Mutex()

    suspend fun startUpdate(context: Context, tag: String, url: String, size: Long): UUID =
        enqueue(
            context,
            uniqueName = "download:update:$tag",
            input = workDataOf(
                DownloadWorker.KEY_KIND to DownloadWorker.KIND_UPDATE,
                DownloadWorker.KEY_TITLE to "下载更新 $tag",
                DownloadWorker.KEY_NOTIFY_ID to DownloadNotify.UPDATE_ID,
                DownloadWorker.KEY_URL to url,
                DownloadWorker.KEY_TOTAL to size,
                DownloadWorker.KEY_TAG to tag,
            ),
        )

    suspend fun startOriginal(context: Context, post: Post): UUID =
        enqueue(
            context,
            uniqueName = "download:original:${post.id}",
            input = workDataOf(
                DownloadWorker.KEY_KIND to DownloadWorker.KIND_ORIGINAL,
                DownloadWorker.KEY_TITLE to "下载原图 #${post.id}",
                DownloadWorker.KEY_NOTIFY_ID to DownloadNotify.originalId(post.id),
                DownloadWorker.KEY_URL to post.originalUrl,
                DownloadWorker.KEY_TOTAL to post.fileSize,
                DownloadWorker.KEY_POST_ID to post.id,
                DownloadWorker.KEY_EXT to post.fileExt,
            ),
        )

    private suspend fun enqueue(context: Context, uniqueName: String, input: Data): UUID =
        enqueueMutex.withLock {
            val workManager = WorkManager.getInstance(context.applicationContext)
            val existing = workManager.getWorkInfosForUniqueWorkFlow(uniqueName).first()
                .firstOrNull { !it.state.isFinished }
            if (existing != null) return@withLock existing.id
            val request = OneTimeWorkRequestBuilder<DownloadWorker>()
                .setInputData(input)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            workManager.enqueueUniqueWork(uniqueName, ExistingWorkPolicy.KEEP, request).await()
            request.id
        }

    /** 观察一条下载的 WorkInfo（进度在 progress Data：done/total）。 */
    fun workInfo(context: Context, id: UUID): Flow<WorkInfo?> =
        WorkManager.getInstance(context.applicationContext).getWorkInfoByIdFlow(id)

    /**
     * 等下载终态：成功返回结果；失败/取消抛带文案的
     * IllegalStateException（取消文案「下载已取消」）。
     * 等待者被取消（关查看器不取消 viewModelScope 等待）不影响任务本体。
     */
    suspend fun awaitResult(context: Context, id: UUID): DownloadResult {
        val info = workInfo(context, id).first { it == null || it.state.isFinished }
            ?: throw IllegalStateException("下载任务不存在")
        return when (info.state) {
            WorkInfo.State.SUCCEEDED -> DownloadResult(
                message = info.outputData.getString(DownloadWorker.KEY_MESSAGE) ?: "下载完成",
                filePath = info.outputData.getString(DownloadWorker.KEY_FILE_PATH),
            )
            WorkInfo.State.CANCELLED -> throw IllegalStateException("下载已取消")
            else -> throw IllegalStateException(
                info.outputData.getString(DownloadWorker.KEY_MESSAGE) ?: "下载失败",
            )
        }
    }
}

/** HTTP 状态失败（与 IO 失败同分类：可重试才 Result.retry）。 */
internal class DownloadHttpException(val code: Int, message: String) : Exception(message)

/** 可重试分类：网络 IO、HTTP 429/408/5xx（与账号同步同一分类）。 */
internal fun downloadErrorIsRetryable(error: Throwable): Boolean = when (error) {
    is IOException -> true
    is DownloadHttpException -> error.code == 429 || error.code == 408 || error.code in 500..599
    else -> false
}

/**
 * 下载长任务 worker（官方 long-running 接法）：doWork 先
 * setForeground(ForegroundInfo(dataSync)) 进前台服务
 * （SystemForegroundService 由 WorkManager 持有，manifest 合并
 * foregroundServiceType=dataSync），进度通知即前台通知，带
 * createCancelPendingIntent 取消入口。Android 15 dataSync
 * 6 小时/24 小时超时由 SystemForegroundService.onTimeout 处理：
 * worker 被停（stopReason=FOREGROUND_SERVICE_TIMEOUT）、任务回
 * ENQUEUED 重新排队，本类取消路径不发失败通知、清半成品，
 * 重跑从头下载（声明：无 Range 断点续传）。
 *
 * setForeground 被后台启动限制拒绝时（进程被杀后重排、应用在
 * 后台）降级为普通 worker 继续（10 分钟上限），通知照发——
 * 声明的降级，不让已排队任务直接失败。
 *
 * 重试：可重试失败 Result.retry() 指数退避（30 秒起，Retry-After
 * 不单独生效、由退避策略管，声明）；总尝试（含进程被杀/超时
 * 重启）上限 [MAX_ATTEMPTS] 次（自选），超限失败通知，用户
 * 重新点下载即新任务。不可重试失败直接 failure + 通知。
 */
class DownloadWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    private val title: String get() = inputData.getString(KEY_TITLE) ?: "下载"
    private val notifyId: Int get() = inputData.getInt(KEY_NOTIFY_ID, DownloadNotify.UPDATE_ID)
    private val totalBytes: Long get() = inputData.getLong(KEY_TOTAL, -1)

    private fun foregroundInfo(done: Long, total: Long): ForegroundInfo {
        val cancelIntent = WorkManager.getInstance(applicationContext)
            .createCancelPendingIntent(id)
        return ForegroundInfo(
            notifyId,
            DownloadNotify.buildProgress(applicationContext, title, done, total, cancelIntent),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(0, totalBytes)

    override suspend fun doWork(): Result {
        if (runAttemptCount >= MAX_ATTEMPTS) {
            val message = "下载多次中断，已停止，可重新下载"
            notifyFinish(success = false, message)
            return Result.failure(workDataOf(KEY_MESSAGE to message))
        }
        try {
            setForeground(foregroundInfo(0, totalBytes))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 后台启动前台服务被拒：降级普通 worker 继续，进度通知照发
            notifyProgress(0, totalBytes)
        }
        var lastReportMs = 0L
        val reportProgress: suspend (Long, Long) -> Unit = { done, total ->
            val now = System.currentTimeMillis()
            if (done >= total && total > 0 || now - lastReportMs >= PROGRESS_THROTTLE_MS) {
                lastReportMs = now
                setProgress(workDataOf(KEY_DONE to done, KEY_TOTAL to total))
                notifyProgress(done, total)
            }
        }
        return try {
            val result = when (inputData.getString(KEY_KIND)) {
                KIND_UPDATE -> downloadUpdate(reportProgress)
                KIND_ORIGINAL -> downloadOriginal(reportProgress)
                else -> throw IllegalArgumentException("未知下载类型")
            }
            notifyFinish(success = true, result.message)
            Result.success(
                workDataOf(
                    KEY_MESSAGE to result.message,
                    KEY_FILE_PATH to result.filePath,
                ),
            )
        } catch (e: CancellationException) {
            // 只有用户点通知「取消」才发取消通知；系统停
            // （超时/配额/约束丢失）任务会重排，发失败通知是误报
            if (stopReason == WorkInfo.STOP_REASON_CANCELLED_BY_APP) {
                notifyFinish(success = false, "下载已取消")
            }
            throw e
        } catch (e: Exception) {
            if (downloadErrorIsRetryable(e) && runAttemptCount + 1 < MAX_ATTEMPTS) {
                Result.retry()
            } else {
                val message = "下载失败：${e.message ?: e.javaClass.simpleName}"
                notifyFinish(success = false, message)
                Result.failure(workDataOf(KEY_MESSAGE to message))
            }
        }
    }

    private fun notifyProgress(done: Long, total: Long) {
        val cancelIntent = WorkManager.getInstance(applicationContext)
            .createCancelPendingIntent(id)
        runCatching {
            NotificationManagerCompat.from(applicationContext).notify(
                notifyId,
                DownloadNotify.buildProgress(applicationContext, title, done, total, cancelIntent),
            )
        }
    }

    private fun notifyFinish(success: Boolean, message: String) {
        runCatching {
            NotificationManagerCompat.from(applicationContext).notify(
                notifyId,
                if (success) {
                    DownloadNotify.buildDone(applicationContext, title, message)
                } else {
                    DownloadNotify.buildFailed(applicationContext, title, message)
                },
            )
        }
    }

    /** 更新 APK 下载到 cacheDir/updates（tmp+rename，大小校验）。 */
    private suspend fun downloadUpdate(
        reportProgress: suspend (Long, Long) -> Unit,
    ): DownloadResult {
        val tag = inputData.getString(KEY_TAG) ?: throw IllegalArgumentException("缺少版本标签")
        val url = inputData.getString(KEY_URL) ?: throw IllegalArgumentException("缺少下载地址")
        val size = totalBytes
        val dir = File(applicationContext.cacheDir, "updates").apply { mkdirs() }
        val out = File(dir, "nilbooru-$tag.apk")
        if (out.exists() && size > 0 && out.length() == size) {
            return DownloadResult("已下载 ${formatBytes(out.length())}，即将安装", out.absolutePath)
        }
        val tmp = File(dir, "download-$tag.tmp")
        try {
            val request = Request.Builder().url(url)
                .header("User-Agent", "nilbooru-updater")
                .build()
            val result = tmp.outputStream().use { sink ->
                Http.download(request, sink) { done, _ -> reportProgress(done, size) }
            }
            // 先查状态码：404 等错误页不能当 APK 落盘（大小未知时无校验可拦）
            if (result.code !in 200..299) {
                throw DownloadHttpException(result.code, "下载更新失败（HTTP ${result.code}）")
            }
        } catch (e: Exception) {
            tmp.delete()
            throw e
        }
        if (size > 0 && tmp.length() != size) {
            tmp.delete()
            throw IOException("下载不完整 ${tmp.length()}/$size")
        }
        out.delete()
        if (!tmp.renameTo(out)) throw IOException("下载文件落盘失败")
        return DownloadResult("已下载 ${formatBytes(out.length())}，即将安装", out.absolutePath)
    }

    /** 原图下载到相册（图片 Pictures/nilbooru、视频 Movies/nilbooru、ugoira zip 到 Download/nilbooru）。 */
    private suspend fun downloadOriginal(
        reportProgress: suspend (Long, Long) -> Unit,
    ): DownloadResult {
        val postId = inputData.getLong(KEY_POST_ID, 0)
        val url = inputData.getString(KEY_URL) ?: throw DanbooruException("原图不可用，无法下载")
        val ext = inputData.getString(KEY_EXT)?.ifBlank { "jpg" } ?: "jpg"
        val fileSize = totalBytes
        val fileName = "danbooru_$postId.$ext"
        val resolver = applicationContext.contentResolver
        // minSdk 31，MediaStore 分区存储（RELATIVE_PATH/IS_PENDING）恒可用
        val collection: Uri
        val relativePath: String
        when {
            ext == "mp4" || ext == "webm" -> {
                collection = MediaStore.Video.Media
                    .getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                relativePath = "Movies/nilbooru"
            }
            ext == "zip" -> {
                collection = MediaStore.Downloads
                    .getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                relativePath = "Download/nilbooru"
            }
            else -> {
                collection = MediaStore.Images.Media
                    .getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                relativePath = "Pictures/nilbooru"
            }
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType(ext))
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values)
            ?: throw DanbooruException("无法在相册创建文件")
        try {
            val out = resolver.openOutputStream(uri)
                ?: throw DanbooruException("无法打开相册文件写入")
            val request = Request.Builder().url(url).build()
            // 原图可能很大，读超时放宽到 60 秒（派生客户端共享连接池）
            val client = Http.client.newBuilder()
                .readTimeout(60, TimeUnit.SECONDS)
                .build()
            val result = out.use { sink ->
                Http.download(request, sink, client) { done, total ->
                    reportProgress(done, if (total > 0) total else fileSize)
                }
            }
            if (result.code !in 200..299) {
                throw DownloadHttpException(result.code, "下载失败（HTTP ${result.code}）")
            }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        return DownloadResult("已保存到 $relativePath/$fileName", null)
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

    companion object {
        const val KIND_UPDATE = "update"
        const val KIND_ORIGINAL = "original"
        const val KEY_KIND = "kind"
        const val KEY_TITLE = "title"
        const val KEY_NOTIFY_ID = "notify_id"
        const val KEY_URL = "url"
        const val KEY_TOTAL = "total"
        const val KEY_TAG = "tag"
        const val KEY_POST_ID = "post_id"
        const val KEY_EXT = "ext"
        const val KEY_DONE = "done"
        const val KEY_MESSAGE = "message"
        const val KEY_FILE_PATH = "file_path"

        /** 总尝试上限（含首次与系统重启）：自选 5，防杀进程/超时无限重跑。 */
        private const val MAX_ATTEMPTS = 5

        /** 进度通知/setProgress 节流间隔（自选 500ms，完成时必报）。 */
        private const val PROGRESS_THROTTLE_MS = 500L
    }
}
