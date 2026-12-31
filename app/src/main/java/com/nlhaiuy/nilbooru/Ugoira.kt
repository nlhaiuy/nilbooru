package com.nlhaiuy.nilbooru

import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * ugoira 原图播放：下载 original zip 帧包逐帧播放（原尺寸帧）。
 * 帧时序来自 Danbooru media_metadata 的 Ugoira:FrameDelays（毫秒数组，
 * gallery-dl / Danbooru 源码同源）；接口拿不到时退 zip 内 animation.json
 * 的 frames[].delay；都没有则报错回退 webm，不猜帧率。
 *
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
            withContext(Dispatchers.IO) {
                ZipFile(zip).use { zf ->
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
                        ?: parseAnimationJsonDelays(zf, entries)
                        ?: throw IllegalStateException("拿不到帧时序")
                    fun decode(index: Int): Bitmap {
                        val bytes = zf.getInputStream(frames[index]).use { it.readBytes() }
                        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            ?: throw CorruptUgoiraCacheException("帧解码失败")
                    }
                    var index = 0
                    var next: Bitmap? = decode(0)
                    var announced = false
                    while (true) {
                        ensureActive()
                        val current = next ?: decode(index)
                        withContext(Dispatchers.Main) {
                            bitmap = current
                            if (!announced) {
                                announced = true
                                onPlaying()
                            }
                        }
                        val waitMs = frameDelays[index].coerceIn(10, 10_000).toLong()
                        val nextIndex = (index + 1) % frames.size
                        // 播放当前帧期间预解下一帧，帧间隔不被解码吃掉
                        val started = System.nanoTime()
                        next = decode(nextIndex)
                        val elapsedMs = (System.nanoTime() - started) / 1_000_000
                        if (elapsedMs < waitMs) delay(waitMs - elapsedMs)
                        index = nextIndex
                    }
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

internal fun parseAnimationJsonDelays(text: String): List<Int>? {
    val root = runCatching { JSONObject(text) }.getOrNull()
    val frames: JSONArray = when {
        root?.optJSONArray("frames") != null -> root.optJSONArray("frames")!!
        root?.optJSONObject("ugokuIllustData")?.optJSONArray("frames") != null ->
            root.optJSONObject("ugokuIllustData")!!.optJSONArray("frames")!!
        else -> runCatching { JSONArray(text) }.getOrNull() ?: return null
    }
    val delays = (0 until frames.length()).map { i ->
        frames.optJSONObject(i)?.optInt("delay", -1) ?: -1
    }
    return delays.takeIf { it.isNotEmpty() && it.all { d -> d > 0 } }
}

/** media_metadata 响应解析：metadata["Ugoira:FrameDelays"] 毫秒数组。 */
internal fun parseUgoiraFrameDelays(body: String): List<Int> {
    val metadata = JSONObject(body)
        .optJSONObject("media_metadata")
        ?.optJSONObject("metadata")
        ?: return emptyList()
    val array = metadata.optJSONArray("Ugoira:FrameDelays") ?: return emptyList()
    return (0 until array.length()).map { array.optInt(it, -1) }
        .takeIf { it.isNotEmpty() && it.all { d -> d > 0 } } ?: emptyList()
}
