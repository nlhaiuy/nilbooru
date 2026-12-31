package com.nlhaiuy.nilbooru

import java.io.IOException
import java.io.OutputStream
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/**
 * 全应用唯一 HTTP 栈（OkHttp）：API、Coil 图片、Media3 视频、下载、
 * 标签数据、更新检查共用同一个 [client]（同一连接池与分发器，
 * 不各建一份）。需要不同超时/重定向策略时用 newBuilder 派生，
 * 派生客户端仍共享连接池与分发器。
 *
 * 取消传播：协程取消即 Call.cancel()——Retrofit suspend 接口
 * 取消协程即取消底层 Call，流式下载阶段靠 Job 完成回调 +
 * 循环内 ensureActive，取消不留后台请求继续跑、不用等读超时。
 *
 * JSON API 一律 Retrofit 声明式接口 + kotlinx.serialization
 * 类型化反序列化（[AppJson] + [retrofit]）；二进制/CSV/zip
 * 下载不是 JSON 接口，仍走 [download] 流式循环，同一 client。
 */
object Http {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val request = chain.request()
            // 已显式带 User-Agent 的请求（如 updater）不覆盖
            if (request.header("User-Agent") != null) {
                chain.proceed(request)
            } else {
                chain.proceed(
                    request.newBuilder().header("User-Agent", USER_AGENT).build(),
                )
            }
        }
        .build()

    data class DownloadResult(
        val code: Int,
        val doneBytes: Long,
        /** Content-Length；-1 = 服务端未给。 */
        val totalBytes: Long,
        val etag: String?,
        /** Retry-After 折算秒数（非 2xx 时）；未给为 null。 */
        val retryAfterSeconds: Long? = null,
    )

    /**
     * 全应用唯一下载循环：更新 APK、原图、标签 CSV 都走这里，
     * 不再各写一份读循环。非 2xx 不写 sink，原样返回状态码由
     * 调用方决定文案/回退（如标签数据 304 跳过、HF 镜像兜底）。
     * 进度每 512KB 回调一次（与旧实现一致，不刷通知）；回调是
     * suspend，下载 worker 可在里面节流后 setProgress。
     * main-safe：读循环内部切 IO，onProgress 在 IO 线程回调
     * （写 Compose 状态/通知均跨线程安全，调用方不得在回调里碰主线程专属物）。
     */
    suspend fun download(
        request: Request,
        sink: OutputStream,
        client: OkHttpClient = this.client,
        onProgress: suspend (done: Long, total: Long) -> Unit = { _, _ -> },
    ): DownloadResult {
        val call = client.newCall(request)
        val job = currentCoroutineContext()[kotlinx.coroutines.Job]
        val cancelHandle = job?.invokeOnCompletion { cause ->
            if (cause != null) call.cancel()
        }
        try {
            val response = suspendCancellableCoroutine<Response> { cont ->
                cont.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (!cont.isCancelled) cont.resumeWithException(e)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        if (cont.isCancelled) {
                            response.close()
                        } else {
                            cont.resume(response)
                        }
                    }
                })
            }
            return withContext(Dispatchers.IO) {
                response.use { resp ->
                    val total = resp.body?.contentLength() ?: -1L
                    if (resp.code !in 200..299) {
                        return@withContext DownloadResult(
                            resp.code,
                            0L,
                            total,
                            resp.header("ETag"),
                            parseRetryAfterSeconds(
                                resp.header("Retry-After"),
                                System.currentTimeMillis(),
                            ),
                        )
                    }
                    val input = resp.body?.byteStream()
                        ?: throw IOException("响应无内容")
                    var done = 0L
                    var lastNotify = 0L
                    onProgress(0L, total)
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        sink.write(buffer, 0, read)
                        done += read
                        if (done - lastNotify >= 512 * 1024) {
                            lastNotify = done
                            onProgress(done, total)
                        }
                    }
                    sink.flush()
                    onProgress(done, total)
                    DownloadResult(resp.code, done, total, resp.header("ETag"))
                }
            }
        } finally {
            cancelHandle?.dispose()
        }
    }
}


/**
 * 全应用唯一 Json 配置：ignoreUnknownKeys（服务端加字段不打挂
 * 旧客户端，官方推荐）；其余保持严格默认——缺字段/类型不符
 * 直接抛 SerializationException 显式失败，不 coerceInputValues、
 * 不 isLenient，不再有 org.json opt* 的静默默认值。
 */
internal val AppJson = Json { ignoreUnknownKeys = true }

/**
 * Retrofit 统一构造：共享 [Http.client]（连接池/分发器/超时/
 * User-Agent 同一份），kotlinx.serialization converter。
 * 需要不同策略（关重定向）时传派生 client，仍共享连接池。
 */
internal fun retrofit(baseUrl: String, client: OkHttpClient = Http.client): Retrofit =
    Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(AppJson.asConverterFactory("application/json".toMediaType()))
        .build()

/**
 * Retry-After 头折算秒数（RFC 9110 两种形态：delay-seconds 或
 * HTTP-date）。负数/不可解析返回 null，不猜。纯逻辑，可单测。
 */
internal fun parseRetryAfterSeconds(header: String?, nowMillis: Long): Long? {
    val value = header?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    value.toLongOrNull()?.let { return it.takeIf { seconds -> seconds >= 0 } }
    val dateMillis = try {
        ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME)
            .toInstant().toEpochMilli()
    } catch (e: Exception) {
        return null
    }
    return ((dateMillis - nowMillis) / 1000).takeIf { it >= 0 }
}
