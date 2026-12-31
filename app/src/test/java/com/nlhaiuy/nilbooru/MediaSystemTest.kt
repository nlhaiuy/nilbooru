package com.nlhaiuy.nilbooru

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 第8批媒体与系统：ugoira 绝对时间轴帧定位 + 下载重试分类。 */
class MediaSystemTest {

    @Test
    fun ugoiraFrameAtUsesCumulativeDelays() {
        val delays = listOf(100, 50, 200)
        assertEquals(0, ugoiraFrameAt(0, delays))
        assertEquals(0, ugoiraFrameAt(99, delays))
        assertEquals(1, ugoiraFrameAt(100, delays))
        assertEquals(1, ugoiraFrameAt(149, delays))
        assertEquals(2, ugoiraFrameAt(150, delays))
        assertEquals(2, ugoiraFrameAt(349, delays))
    }

    @Test
    fun ugoiraFrameAtLoopsAndSkipsWhenBehind() {
        val delays = listOf(100, 50, 200)
        // 一整轮 350ms 后回到第 0 帧
        assertEquals(0, ugoiraFrameAt(350, delays))
        // 落后多帧（解码慢）直接跳到应播帧，不慢动作补播
        assertEquals(2, ugoiraFrameAt(350 * 3 + 160, delays))
        assertEquals(1, ugoiraFrameAt(350 * 10 + 120, delays))
    }

    @Test
    fun ugoiraFrameAtKeepsRawDelaysUnclamped() {
        // 极短/极长帧时长原值使用，不钳制到 10..10000
        val delays = listOf(1, 60_000)
        assertEquals(0, ugoiraFrameAt(0, delays))
        assertEquals(1, ugoiraFrameAt(1, delays))
        assertEquals(1, ugoiraFrameAt(59_999, delays))
        assertEquals(0, ugoiraFrameAt(60_001, delays))
        assertEquals(60_001L, ugoiraFrameEndMs(1, delays))
    }

    @Test
    fun downloadRetryClassification() {
        assertTrue(downloadErrorIsRetryable(IOException("断网")))
        assertTrue(downloadErrorIsRetryable(DownloadHttpException(429, "限流")))
        assertTrue(downloadErrorIsRetryable(DownloadHttpException(408, "超时")))
        assertTrue(downloadErrorIsRetryable(DownloadHttpException(503, "服务端")))
        assertFalse(downloadErrorIsRetryable(DownloadHttpException(404, "不存在")))
        assertFalse(downloadErrorIsRetryable(DownloadHttpException(403, "拒绝")))
        assertFalse(downloadErrorIsRetryable(IllegalArgumentException("参数")))
    }
}
