package com.nlhaiuy.nilbooru

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.nio.ByteBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString

/**
 * ugoira 原图播放：下载 original zip 帧包逐帧播放（原尺寸帧）。
 * 帧时序来自 Danbooru media_metadata 的 Ugoira:FrameDelays（毫秒数组，
 * gallery-dl / Danbooru 源码同源）；接口拿不到时退 zip 内 animation.json
 * 的 frames[].delay；都没有则报错回退 webm，不猜帧率。
 *
 * 时钟：withFrameMillis 绝对时间轴——帧位置由起始帧时刻 +
 * 累计帧时长算出，解码慢/卡顿时跳帧追赶、不慢动作；帧时长
 * 用数据源原值（已校验为正数），不钳制。解码走 ImageDecoder。
 * 内存：同一时刻只解码当前帧 + 预解下一帧（2 张原尺寸位图），
 * 不整包帧进内存。zip 缓存在 cacheDir/ugoira，超 200MB 按旧到新清，
 * 命中更新 mtime（真 LRU，不是只按下载时间）。
 * 缓存自愈：命中先校验 fileSize 与 zip 完整性（能打开且含图片帧），
 * 坏包删除重下；播放中发现帧包损坏（ZipException/帧解码失败）
 * 同样删缓存，下次打开重新下载，本次回退 webm。
 * 失败（下载/解压/解码/时序缺失）回调 onError，调用方回退 webm。
 */
@Composable
fun UgoiraOriginalPage(
    post: Post,
    repository: DataRepository,
    isCurrent: Boolean,
    onTap: () -> Unit,
    onPlaying: () -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    var bitmap by remember(post.id) { mutableStateOf<Bitmap?>(null) }
    var status by remember(post.id) { mutableStateOf("加载原图中…") }

    LaunchedEffect(post.id, isCurrent) {
        if (!isCurrent) return@LaunchedEffect
        try {
            val delays = runCatching { repository.ugoiraFrameDelays(post.id) }
                .getOrElse { if (it is CancellationException) throw it else emptyList() }
            val zip = withContext(Dispatchers.IO) {
                downloadUgoiraZip(context.cacheDir, post) { done, total ->
                    status = if (total > 0) {
                        "加载原图中 ${done * 100 / total}%"
                    } else {
                        "加载原图中…"
                    }
                }
            }
            coroutineScope {
                val player = withContext(Dispatchers.IO) {
                    val zf = ZipFile(zip)
                    try {
                        val entries = zf.entries().toList()
                        val frames = entries
                            .filter { e ->
                                !e.isDirectory && e.name.substringAfterLast('.', "")
                                    .lowercase() in UGOIRA_FRAME_EXTS
                            }
                            .sortedBy { it.name }
                        if (frames.isEmpty()) {
                            throw CorruptUgoiraCacheException("帧包里没有图片帧")
                        }
                        val frameDelays = delays.takeIf { it.size >= frames.size }
                            ?.take(frames.size)
                            ?: parseAnimationJsonDelays(zf, entries)
                                ?.takeIf { it.size >= frames.size }?.take(frames.size)
                            ?: throw IllegalStateException("拿不到帧时序")
                        UgoiraPlayer(zf, frames, frameDelays)
                    } catch (e: Exception) {
                        runCatching { zf.close() }
                        throw e
                    }
                }
                try {
                    player.play(this) { bmp ->
                        bitmap = bmp
                        if (status.isNotEmpty()) {
                            status = ""
                            onPlaying()
                        }
                    }
                } finally {
                    withContext(Dispatchers.IO) { player.close() }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 帧包损坏（校验漏过的 CRC/帧数据损坏）：删缓存自愈，
            // 下次打开重新下载；时序缺失/网络错误不删好包。
            if (e is CorruptUgoiraCacheException || e is ZipException) {
                withContext(Dispatchers.IO) {
                    ugoiraZipFile(context.cacheDir, post.id).delete()
                }
            }
            onError(e.message ?: e.javaClass.simpleName)
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).clickable(
            role = androidx.compose.ui.semantics.Role.Button,
            onClickLabel = "显隐工具栏",
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
        ) { onTap() },
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White)
                Text(
                    status,
                    color = Color.White,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 72.dp),
                )
            }
        }
    }
}


/**
 * ugoira 帧播放器：withFrameMillis 绝对时间轴。起始帧时刻为
 * 零点，当前帧 = 已过时间落在累计帧时长区间的位置
 * （[ugoiraFrameAt]）；等下一帧边界期间在 IO 预解下一帧，
 * 醒来时若已落后多帧直接跳到应播帧（预解作废），总时长
 * 恒等于帧时长之和循环，不因解码耗时慢动作。帧时长原值
 * 使用（数据源已校验为正数），不钳制——极短帧被跳过、
 * 极长帧停留，都是数据本身。
 */
private class UgoiraPlayer(
    private val zf: ZipFile,
    private val frames: List<java.util.zip.ZipEntry>,
    private val delays: List<Int>,
) {
    // 累计帧时长预计算一次：帧定位二分查找 O(log n)，
    // 不再每帧 O(n) 线性扫描 delays
    private val cumulativeMs: LongArray = LongArray(delays.size).also { cum ->
        var acc = 0L
        for (i in delays.indices) {
            acc += delays[i]
            cum[i] = acc
        }
    }
    private val totalMs: Long = cumulativeMs.lastOrNull() ?: 0L

    fun close() {
        runCatching { zf.close() }
    }

    private fun decode(index: Int): Bitmap {
        // ZipFile 并发读不保证安全：预解与跳帧解码串行化
        val bytes = synchronized(zf) {
            zf.getInputStream(frames[index]).use { it.readBytes() }
        }
        return try {
            ImageDecoder.decodeBitmap(
                ImageDecoder.createSource(ByteBuffer.wrap(bytes)),
            ) { decoder, _, _ -> decoder.isMutableRequired = false }
        } catch (e: Exception) {
            throw CorruptUgoiraCacheException("帧解码失败")
        }
    }

    suspend fun play(scope: CoroutineScope, show: (Bitmap) -> Unit) {
        val startMs = withFrameMillis { it }
        var shownIndex = -1
        var prefetched: Deferred<Bitmap>? = null
        var prefetchedIndex = -1
        while (true) {
            scope.ensureActive()
            val nowMs = withFrameMillis { it }
            val elapsedMs = nowMs - startMs
            val index = ugoiraFrameAtCumulative(elapsedMs, cumulativeMs, totalMs)
            if (index != shownIndex) {
                val bmp = if (index == prefetchedIndex) {
                    prefetched?.await()
                } else {
                    prefetched?.cancel()
                    null
                } ?: withContext(Dispatchers.IO) { decode(index) }
                prefetched = null
                prefetchedIndex = -1
                shownIndex = index
                show(bmp)
                // 预解下一帧（等帧边界期间并行解码）
                val nextIndex = (index + 1) % frames.size
                prefetchedIndex = nextIndex
                prefetched = scope.async(Dispatchers.IO) { decode(nextIndex) }
            }
            // 等到下一帧边界（帧时钟逐帧核对，边界前不换帧）
            val cycleElapsed = elapsedMs % totalMs
            val boundaryMs = startMs + elapsedMs - cycleElapsed +
                cumulativeMs[index]
            // 长帧期间 delay 睡到边界附近再对齐 vsync，不逐帧
            // withFrameMillis 空转唤醒主线程
            var frameMs = nowMs
            while (frameMs < boundaryMs) {
                val waitMs = boundaryMs - frameMs
                if (waitMs > 1) delay(waitMs - 1)
                frameMs = withFrameMillis { it }
            }
        }
    }
}

/** 已过 [elapsedMs] 时应播帧下标（累计帧时长区间，循环取模）。 */
internal fun ugoiraFrameAt(elapsedMs: Long, delays: List<Int>): Int {
    val cumulative = LongArray(delays.size)
    var acc = 0L
    for (i in delays.indices) {
        acc += delays[i]
        cumulative[i] = acc
    }
    return ugoiraFrameAtCumulative(elapsedMs, cumulative, acc)
}

/** 累计数组二分定位：第一个累计结束时刻 > 周期内已过时间的帧。 */
internal fun ugoiraFrameAtCumulative(
    elapsedMs: Long,
    cumulativeMs: LongArray,
    totalMs: Long,
): Int {
    if (cumulativeMs.isEmpty() || totalMs <= 0) return 0
    val remaining = elapsedMs % totalMs
    var lo = 0
    var hi = cumulativeMs.lastIndex
    while (lo < hi) {
        val mid = (lo + hi) / 2
        if (remaining < cumulativeMs[mid]) hi = mid else lo = mid + 1
    }
    return lo
}

/** 第 [index] 帧在本轮循环内的结束时刻（累计毫秒）。 */
internal fun ugoiraFrameEndMs(index: Int, delays: List<Int>): Long =
    delays.take(index + 1).sumOf { it.toLong() }

private val UGOIRA_FRAME_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif")

/** 帧包损坏（与时序缺失/网络错误区分：只有损坏才删缓存自愈）。 */
internal class CorruptUgoiraCacheException(message: String) : Exception(message)

internal fun ugoiraZipFile(cacheDir: File, postId: Long): File =
    File(File(cacheDir, "ugoira"), "post-$postId.zip")

/**
 * 帧包完整性校验：文件存在、尺寸与 API fileSize 一致（fileSize
 * 未知时跳过尺寸项）、zip 能打开（中央目录完整）且含图片帧。
 * 不逐帧读 CRC——那要整包解压一遍才出首帧；CRC/帧数据损坏在
 * 播放时由 ZipException/解码失败捕获并删缓存自愈。
 */
internal fun isValidUgoiraZip(file: File, expectedSize: Long): Boolean {
    if (!file.isFile || file.length() <= 0) return false
    if (expectedSize > 0 && file.length() != expectedSize) return false
    return try {
        ZipFile(file).use { zf ->
            zf.entries().asSequence().any { e ->
                !e.isDirectory && e.name.substringAfterLast('.', "")
                    .lowercase() in UGOIRA_FRAME_EXTS
            }
        }
    } catch (e: Exception) {
        false
    }
}

private suspend fun downloadUgoiraZip(
    cacheDir: File,
    post: Post,
    onProgress: (Long, Long) -> Unit,
): File {
    val dir = File(cacheDir, "ugoira").apply { mkdirs() }
    val target = ugoiraZipFile(cacheDir, post.id)
    if (target.isFile) {
        if (isValidUgoiraZip(target, post.fileSize)) {
            // 命中更新 mtime：prune 按 mtime 淘汰时是真 LRU
            target.setLastModified(System.currentTimeMillis())
            return target
        }
        // 坏包（截断/尺寸不符/非 zip）删除后重新下载，不永久卡死
        target.delete()
    }
    val url = post.originalUrl ?: throw IllegalStateException("原图地址缺失")
    val tmp = File(dir, "post-${post.id}.zip.tmp")
    tmp.outputStream().use { sink ->
        val result = Http.download(Request.Builder().url(url).build(), sink) { done, total ->
            onProgress(done, total)
        }
        require(result.code in 200..299) { "原图下载失败（HTTP ${result.code}）" }
        require(result.doneBytes > 0) { "原图下载为空" }
        require(result.totalBytes <= 0 || result.doneBytes == result.totalBytes) {
            "原图下载不完整（${result.doneBytes}/${result.totalBytes}）"
        }
    }
    // 新下载以 zip 完整性为准入缓存：尺寸与 fileSize 不符但 zip
    // 完整时仍缓存（API 元数据可能滞后于 CDN）；下次命中校验会
    // 因尺寸不符删包重下一次——声明残余，不为此加 sidecar 状态。
    if (!isValidUgoiraZip(tmp, expectedSize = 0)) {
        tmp.delete()
        throw CorruptUgoiraCacheException("原图帧包损坏")
    }
    if (!tmp.renameTo(target)) {
        tmp.copyTo(target, overwrite = true)
        tmp.delete()
    }
    pruneUgoiraCache(dir, keep = target)
    return target
}

/**
 * 缓存上限 200MB，超了按修改时间旧到新删（不删刚下的；命中已
 * 更新 mtime，故是真 LRU）。中断下载残留的 .tmp 一并清掉——
 * prune 只在一次下载完成并改名后调用，此时目录里的 .tmp
 * 必然是历史残留，不会误删进行中的下载。
 */
private fun pruneUgoiraCache(dir: File, keep: File) {
    dir.listFiles()?.filter { it.isFile && it.name.endsWith(".zip.tmp") }
        ?.forEach { it.delete() }
    val files = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".zip") }
        ?.sortedBy { it.lastModified() } ?: return
    var total = files.sumOf { it.length() }
    for (file in files) {
        if (total <= 200L * 1024 * 1024) break
        if (file == keep) continue
        total -= file.length()
        file.delete()
    }
}

/** zip 内 animation.json 的帧时序（Danbooru/Pixiv 格式 frames[].delay，毫秒）。 */
internal fun parseAnimationJsonDelays(
    zf: ZipFile,
    entries: List<java.util.zip.ZipEntry>,
): List<Int>? {
    val entry = entries.firstOrNull { it.name.substringAfterLast('/') == "animation.json" }
        ?: return null
    val text = zf.getInputStream(entry).use { it.readBytes().decodeToString() }
    return parseAnimationJsonDelays(text)
}

@Serializable
internal data class AnimationJsonDto(
    val frames: List<FrameDto>? = null,
    val ugokuIllustData: UgokuDto? = null,
) {
    @Serializable
    data class FrameDto(val delay: Int)

    @Serializable
    data class UgokuDto(val frames: List<FrameDto>? = null)
}

/**
 * animation.json 帧时序类型化解码：{frames:[{delay}]} /
 * {ugokuIllustData:{frames:[...]}} / 裸数组三种已知形态。
 * 解码失败或时序非正数返回 null，调用方回退 webm，不猜帧率
 * （zip 内文件形态不可控，回退链是既有语义，非静默默认值）。
 */
internal fun parseAnimationJsonDelays(text: String): List<Int>? {
    val frames = runCatching {
        val dto = AppJson.decodeFromString<AnimationJsonDto>(text)
        dto.frames ?: dto.ugokuIllustData?.frames
    }.getOrNull() ?: runCatching {
        AppJson.decodeFromString<List<AnimationJsonDto.FrameDto>>(text)
    }.getOrNull() ?: return null
    val delays = frames.map { it.delay }
    return delays.takeIf { it.isNotEmpty() && it.all { d -> d > 0 } }
}
