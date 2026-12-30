package com.nlhaiuy.nilbooru

import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * 全应用唯一 HTTP 栈（OkHttp）：API、Coil 图片、Media3 视频、下载、
 * 标签数据、更新检查共用同一个 [client]（同一连接池与分发器，
 * 不各建一份）。需要不同超时/重定向策略时用 newBuilder 派生，
 * 派生客户端仍共享连接池与分发器。
 *
 * 取消传播：协程取消即 Call.cancel()——请求阶段靠
 * suspendCancellableCoroutine 的 invokeOnCancellation，流式下载
 * 阶段靠 Job 完成回调 + 循环内 ensureActive，取消不留后台请求
 * 继续跑、不用等读超时。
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

    /** 可取消地执行请求，拿到响应头即返回；响应体由调用方关闭。 */
    suspend fun execute(request: Request, client: OkHttpClient = this.client): Response {
        val call = client.newCall(request)
        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isCancelled) return
                    cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    if (cont.isCancelled) {
                        response.close()
                        return
                    }
                    cont.resume(response)
                }
            })
        }
    }

    data class TextResponse(val code: Int, val body: String, val etag: String?)

    /** 可取消地执行并读完整响应体（API/更新检查用）。 */
    suspend fun executeText(
        request: Request,
        client: OkHttpClient = this.client,
    ): TextResponse {
        val call = client.newCall(request)
        val job = currentCoroutineContext()[kotlinx.coroutines.Job]
        val cancelHandle = job?.invokeOnCompletion { cause ->
            if (cause != null) call.cancel()
        }
        try {
            return suspendCancellableCoroutine { cont ->
                cont.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (cont.isCancelled) return
                        cont.resumeWithException(e)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        try {
                            val body = response.body?.string() ?: ""
                            if (cont.isCancelled) return
                            cont.resume(
                                TextResponse(
                                    code = response.code,
                                    body = body,
                                    etag = response.header("ETag"),
                                ),
                            )
                        } catch (e: IOException) {
                            if (!cont.isCancelled) cont.resumeWithException(e)
                        } finally {
                            response.close()
                        }
                    }
                })
            }
        } finally {
            cancelHandle?.dispose()
        }
    }

    data class DownloadResult(
        val code: Int,
        val doneBytes: Long,
        /** Content-Length；-1 = 服务端未给。 */
        val totalBytes: Long,
        val etag: String?,
    )

    /**
     * 全应用唯一下载循环：更新 APK、原图、标签 CSV 都走这里，
     * 不再各写一份读循环。非 2xx 不写 sink，原样返回状态码由
     * 调用方决定文案/回退（如标签数据 304 跳过、HF 镜像兜底）。
     * 进度每 512KB 回调一次（与旧实现一致，不刷通知）。
     */
    suspend fun download(
        request: Request,
        sink: OutputStream,
        client: OkHttpClient = this.client,
        onProgress: (done: Long, total: Long) -> Unit = { _, _ -> },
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
            response.use { resp ->
                val total = resp.body?.contentLength() ?: -1L
                if (resp.code !in 200..299) {
                    return DownloadResult(resp.code, 0L, total, resp.header("ETag"))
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
                return DownloadResult(resp.code, done, total, resp.header("ETag"))
            }
        } finally {
            cancelHandle?.dispose()
        }
    }
}
