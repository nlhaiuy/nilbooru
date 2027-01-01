package com.nlhaiuy.nilbooru

import coil3.memory.MemoryCache
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ImageCacheTest {

    @Before
    fun setUp() = GridImageCacheKeys.clear()

    @After
    fun tearDown() = GridImageCacheKeys.clear()

    @Test
    fun gridCacheKeysUrlGuard() {
        val key = MemoryCache.Key("https://example.com/a.jpg")
        GridImageCacheKeys.put(1L, "https://example.com/a.jpg", key)
        assertEquals(key, GridImageCacheKeys.get(1L, "https://example.com/a.jpg"))
        // 变体 URL 已换：旧键不冒充新图的占位
        assertNull(GridImageCacheKeys.get(1L, "https://example.com/b.jpg"))
        assertNull(GridImageCacheKeys.get(2L, "https://example.com/a.jpg"))
        // null 不登记
        GridImageCacheKeys.put(3L, null, key)
        GridImageCacheKeys.put(4L, "https://example.com/a.jpg", null)
        assertEquals(1, GridImageCacheKeys.size())
    }

    @Test
    fun gridCacheKeysLruCap() {
        for (id in 1L..600L) {
            GridImageCacheKeys.put(id, "https://example.com/$id.jpg", MemoryCache.Key("$id"))
        }
        assertEquals(512, GridImageCacheKeys.size())
        // 最旧的被淘汰，最新的保留
        assertNull(GridImageCacheKeys.get(1L, "https://example.com/1.jpg"))
        assertEquals(
            MemoryCache.Key("600"),
            GridImageCacheKeys.get(600L, "https://example.com/600.jpg"),
        )
    }

    @Test
    fun gridCacheKeysAccessOrderEviction() {
        for (id in 1L..512L) {
            GridImageCacheKeys.put(id, "https://example.com/$id.jpg", MemoryCache.Key("$id"))
        }
        // 访问 1 号使其成为最近使用，再塞一条应淘汰 2 号而非 1 号
        GridImageCacheKeys.get(1L, "https://example.com/1.jpg")
        GridImageCacheKeys.put(513L, "https://example.com/513.jpg", MemoryCache.Key("513"))
        assertEquals(512, GridImageCacheKeys.size())
        assertEquals(
            MemoryCache.Key("1"),
            GridImageCacheKeys.get(1L, "https://example.com/1.jpg"),
        )
        assertNull(GridImageCacheKeys.get(2L, "https://example.com/2.jpg"))
    }

    @Test
    fun ugoiraZipValidation() {
        val dir = Files.createTempDirectory("ugoira-test").toFile()
        try {
            val zip = File(dir, "post-1.zip")
            ZipOutputStream(zip.outputStream()).use { out ->
                out.putNextEntry(ZipEntry("000000.jpg"))
                out.write(byteArrayOf(1, 2, 3))
                out.closeEntry()
            }
            assertTrue(isValidUgoiraZip(zip, zip.length()))
            assertTrue(isValidUgoiraZip(zip, expectedSize = 0))
            // 尺寸与 fileSize 不符 = 截断/旧包
            assertFalse(isValidUgoiraZip(zip, zip.length() + 1))
            assertFalse(isValidUgoiraZip(File(dir, "missing.zip"), 0))

            // 非 zip 内容（错误页 HTML 等）
            val garbage = File(dir, "post-2.zip").apply {
                writeText("<html>not a zip</html>")
            }
            assertFalse(isValidUgoiraZip(garbage, garbage.length()))

            // zip 完整但没有图片帧
            val noFrames = File(dir, "post-3.zip")
            ZipOutputStream(noFrames.outputStream()).use { out ->
                out.putNextEntry(ZipEntry("animation.json"))
                out.write("{}".toByteArray())
                out.closeEntry()
            }
            assertFalse(isValidUgoiraZip(noFrames, noFrames.length()))

            // 截断的 zip（中央目录损坏）
            val truncated = File(dir, "post-4.zip")
            truncated.writeBytes(zip.readBytes().copyOf((zip.length() / 2).toInt()))
            assertFalse(isValidUgoiraZip(truncated, expectedSize = 0))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun viewerFittedSizePx() {
        // 竖图：高先顶满屏高，宽按宽高比
        assertEquals(1680 to 2400, viewerFittedSizePx(0.7f, 1080, 800, 3f))
        // 横图：宽顶满屏宽
        assertEquals(3240 to 1620, viewerFittedSizePx(2f, 1080, 800, 3f))
        // 方图
        assertEquals(2400 to 2400, viewerFittedSizePx(1f, 1080, 800, 3f))
        // 极端长图不为零
        val (w, h) = viewerFittedSizePx(0.05f, 360, 800, 3f)
        assertTrue(w >= 1 && h == 2400)
    }
}
