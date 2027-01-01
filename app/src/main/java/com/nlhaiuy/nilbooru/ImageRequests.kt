package com.nlhaiuy.nilbooru

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import coil3.memory.MemoryCache
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Precision
import coil3.size.Scale
import kotlin.math.roundToInt

/**
 * 网格与查看器 sample 是同一张图（同 URL），不再走「小图占位、
 * 解码完换大图」——换图那一帧就是打开闪烁。改法（林原
 * 2027-01-01 批准）：网格直接按查看器 fitted 尺寸解码，两端
 * 请求同 URL、同显式尺寸、同 Scale/Precision，内存缓存键
 * extras 完全一致，打开查看器首帧直接命中网格已解码的同一
 * bitmap，没有占位、没有换图、没有第二帧。
 *
 * 内存代价（声明）：每卡 bitmap 从卡片尺寸涨到 fitted 尺寸，
 * 约 2~3 倍（sample 宽上限 850，竖图典型 850x1214 ≈ 4.1MB，
 * 旧卡片档约 1.7MB）；Coil 内存缓存 LRU 上限不变（默认堆
 * 25%），代价是缓存里能留的张数变少、滑远回来更可能重解码，
 * 不会无界增长。极端长图（宽高比 < 屏宽/屏高约 0.45）fitted
 * 宽小于卡宽时网格 Crop 放大显示会略糊，声明。
 *
 * 占位只保留给真正不同的图：查看原图（original URL ≠ 网格
 * sample URL）与 GIF 原图，加载期垫网格图、就绪自动撤——
 * 那是 Telephoto 官方 Placeholders recipe 的适用场景。
 * placeholderMemoryCacheKey 用网格加载成功时 SuccessResult
 * 的实际 MemoryCache.Key（Coil 官方 FAQ recipe），不用裸
 * 字符串——裸字符串键无 extras，与实际缓存键对不上。
 *
 * 缓存键用 Coil 官方默认 URL 键：Danbooru 变体 URL 内含文件
 * 哈希，文件被替换时 URL 变化、键自动失效。内存/磁盘/网络
 * 缓存策略显式 ENABLED；crossfade 关（换图淡化本身就是闪）。
 */

/**
 * 网格图实际缓存键登记表：postId -> (gridUrl, 实际 MemoryCache.Key)。
 * 只供原图/GIF（不同 URL）请求作 placeholderMemoryCacheKey。
 * 上限 LRU（访问序 LinkedHashMap，超限淘汰最久未用）；
 * 登记带 gridUrl，取用时 URL 不符视为无登记，旧键不冒充
 * 新图占位。用户清除图片缓存时同步 clear()。
 */
object GridImageCacheKeys {
    private const val MAX_ENTRIES = 512
    private val keys = object : LinkedHashMap<Long, Pair<String, MemoryCache.Key>>(
        64, 0.75f, true,
    ) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<Long, Pair<String, MemoryCache.Key>>,
        ): Boolean = size > MAX_ENTRIES
    }

    @Synchronized
    fun put(postId: Long, gridUrl: String?, key: MemoryCache.Key?) {
        if (gridUrl != null && key != null) keys[postId] = gridUrl to key
    }

    @Synchronized
    fun get(postId: Long, gridUrl: String?): MemoryCache.Key? =
        keys[postId]?.takeIf { it.first == gridUrl }?.second

    @Synchronized
    fun clear() = keys.clear()

    @Synchronized
    internal fun size(): Int = keys.size
}

/**
 * 查看器 fitted 像素尺寸：宽高比在屏幕内最大内接（与 Viewer
 * FittedLayout 同公式）。网格与查看器 sample 共用此函数、共用
 * 同一组输入（屏宽高 dp + density），保证两端请求尺寸逐像素
 * 一致、缓存键相同。纯函数可单测。
 */
internal fun viewerFittedSizePx(
    aspect: Float,
    screenWidthDp: Int,
    screenHeightDp: Int,
    density: Float,
): Pair<Int, Int> {
    val maxW = (screenWidthDp * density).roundToInt().coerceAtLeast(1)
    val maxH = (screenHeightDp * density).roundToInt().coerceAtLeast(1)
    var fittedW = maxW
    var fittedH = (fittedW / aspect).roundToInt().coerceAtLeast(1)
    if (fittedH > maxH) {
        fittedH = maxH
        fittedW = (fittedH * aspect).roundToInt().coerceAtLeast(1)
    }
    return fittedW to fittedH
}

/** sample 档统一请求形态：网格卡片/视频海报/查看器 sample 共用。 */
private fun sampleImageRequest(
    context: Context,
    url: String,
    widthPx: Int,
    heightPx: Int,
): ImageRequest = ImageRequest.Builder(context)
    .data(url)
    .size(widthPx, heightPx)
    .scale(Scale.FILL)
    .precision(Precision.INEXACT)
    .memoryCachePolicy(CachePolicy.ENABLED)
    .diskCachePolicy(CachePolicy.ENABLED)
    .networkCachePolicy(CachePolicy.ENABLED)
    .crossfade(false)
    .build()

/**
 * 网格档请求（父级已解析 CompositionLocal 的版本）：按查看器
 * fitted 尺寸解码 sample，打开查看器直接命中，无占位换图。
 */
@Composable
fun rememberGridImageRequest(
    post: Post,
    context: Context,
    screenWidthDp: Int,
    screenHeightDp: Int,
    density: Float,
): ImageRequest? {
    val url = post.gridUrl ?: return null
    val (widthPx, heightPx) = remember(post.id, post.aspect, screenWidthDp, screenHeightDp, density) {
        viewerFittedSizePx(post.aspect, screenWidthDp, screenHeightDp, density)
    }
    return remember(post.id, url, widthPx, heightPx) {
        sampleImageRequest(context, url, widthPx, heightPx)
    }
}

/** 网格档请求：视频海报用，与网格卡片同形态同键。 */
@Composable
fun rememberGridImageRequest(post: Post): ImageRequest? {
    val url = post.gridUrl ?: return null
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current.density
    val (widthPx, heightPx) = remember(
        post.id,
        post.aspect,
        configuration.screenWidthDp,
        configuration.screenHeightDp,
        density,
    ) {
        viewerFittedSizePx(
            post.aspect,
            configuration.screenWidthDp,
            configuration.screenHeightDp,
            density,
        )
    }
    return remember(post.id, url, widthPx, heightPx) {
        sampleImageRequest(context, url, widthPx, heightPx)
    }
}

/**
 * 查看器主图请求（remember 版）：请求对象跨重组复用。
 * sample 档且与网格同 URL 时与网格请求逐项一致，首帧命中
 * 同一 bitmap 零换图；原图/GIF 是不同 URL，走占位垫网格图。
 */
@Composable
fun rememberViewerImageRequest(
    post: Post,
    url: String,
    original: Boolean,
): ImageRequest {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current.density
    return remember(
        post.id,
        url,
        original,
        post.aspect,
        configuration.screenWidthDp,
        configuration.screenHeightDp,
        density,
    ) {
        viewerImageRequest(
            context,
            post,
            url,
            original,
            configuration.screenWidthDp,
            configuration.screenHeightDp,
            density,
        )
    }
}

fun viewerImageRequest(
    context: Context,
    post: Post,
    url: String,
    original: Boolean,
    screenWidthDp: Int,
    screenHeightDp: Int,
    density: Float,
): ImageRequest {
    // 同图（sample 且与网格同 URL）：与网格请求完全一致，
    // 直接命中已解码 bitmap，不设占位、不存在换图帧。
    if (!original && url == post.gridUrl) {
        val (widthPx, heightPx) = viewerFittedSizePx(
            post.aspect,
            screenWidthDp,
            screenHeightDp,
            density,
        )
        return sampleImageRequest(context, url, widthPx, heightPx)
    }
    // 不同图（原图/GIF，或无 sample 时查看器退 original）：
    // 占位垫网格已解码图，就绪自动撤。
    return ImageRequest.Builder(context)
        .data(url)
        .scale(Scale.FILL)
        .precision(Precision.INEXACT)
        .placeholderMemoryCacheKey(GridImageCacheKeys.get(post.id, post.gridUrl))
        .memoryCachePolicy(CachePolicy.ENABLED)
        .diskCachePolicy(CachePolicy.ENABLED)
        .networkCachePolicy(CachePolicy.ENABLED)
        .crossfade(false)
        .build()
}
