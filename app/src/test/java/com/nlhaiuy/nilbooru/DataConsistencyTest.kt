package com.nlhaiuy.nilbooru

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class DataConsistencyTest {

    @Test
    fun runCatchingCancellableRethrowsCancellation() = runBlocking {
        // 协程被取消时取消必须直达调用方，不转 Result.failure 继续跑
        val deferred = async {
            runCatchingCancellable {
                delay(10_000)
                "done"
            }
        }
        deferred.cancel()
        try {
            deferred.await()
            fail("取消应以 CancellationException 抛出")
        } catch (e: CancellationException) {
            // 预期
        }
        // block 内主动抛 CancellationException 同样重抛
        try {
            runCatchingCancellable<Unit> { throw CancellationException("x") }
            fail("CancellationException 应重抛")
        } catch (e: CancellationException) {
            // 预期
        }
    }

    @Test
    fun runCatchingCancellableWrapsOtherErrors() = runBlocking {
        val ok = runCatchingCancellable { 42 }
        assertEquals(42, ok.getOrThrow())
        val failed = runCatchingCancellable<Unit> { throw IOException("断网") }
        assertTrue(failed.isFailure)
        assertTrue(failed.exceptionOrNull() is IOException)
    }

    @Test
    fun syncRetryClassification() {
        // 网络 IO 可重试
        assertTrue(syncErrorIsRetryable(IOException("timeout")))
        // 429/408/5xx 可重试
        assertTrue(syncErrorIsRetryable(DanbooruException("x", httpCode = 429)))
        assertTrue(syncErrorIsRetryable(DanbooruException("x", httpCode = 408)))
        assertTrue(syncErrorIsRetryable(DanbooruException("x", httpCode = 500)))
        assertTrue(syncErrorIsRetryable(DanbooruException("x", httpCode = 503)))
        // 401/403/404/422 等其余 4xx 不可重试（重试不会变好）
        assertFalse(syncErrorIsRetryable(DanbooruException("x", httpCode = 401)))
        assertFalse(syncErrorIsRetryable(DanbooruException("x", httpCode = 403)))
        assertFalse(syncErrorIsRetryable(DanbooruException("x", httpCode = 404)))
        assertFalse(syncErrorIsRetryable(DanbooruException("x", httpCode = 422)))
        // 本地校验失败（无状态码）与未知异常不可重试
        assertFalse(syncErrorIsRetryable(DanbooruException("未登录")))
        assertFalse(syncErrorIsRetryable(IllegalStateException("bug")))
    }

    @Test
    fun retryAfterParsing() {
        val now = 1_700_000_000_000L
        assertEquals(120L, parseRetryAfterSeconds("120", now))
        assertEquals(0L, parseRetryAfterSeconds("0", now))
        assertNull(parseRetryAfterSeconds(null, now))
        assertNull(parseRetryAfterSeconds("", now))
        assertNull(parseRetryAfterSeconds("-5", now))
        assertNull(parseRetryAfterSeconds("soon", now))
        // HTTP-date 形态：now = Wed, 15 Nov 2023 00:13:20 GMT 前 60 秒
        val dateNow = java.time.ZonedDateTime.parse(
            "Wed, 15 Nov 2023 00:12:20 GMT",
            java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME,
        ).toInstant().toEpochMilli()
        assertEquals(
            60L,
            parseRetryAfterSeconds("Wed, 15 Nov 2023 00:13:20 GMT", dateNow),
        )
        // 已过去的日期不猜负数
        assertNull(
            parseRetryAfterSeconds("Wed, 15 Nov 2023 00:11:20 GMT", dateNow),
        )
    }

    @Test
    fun danbooruExceptionKeepsHttpCodeAndRetryAfter() {
        val e = DanbooruException("请求太频繁", httpCode = 429, retryAfterSeconds = 30)
        assertEquals(429, e.httpCode)
        assertEquals(30L, e.retryAfterSeconds)
        assertNull(DanbooruException("未登录").httpCode)
    }
}
