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
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Coil 官方接法（coil-kt.github.io/coil/compose 与 FAQ）：
 * - AsyncImage 本可按约束推断尺寸，但网格/查看器占位/海报是同一张
 *   sample 在不同约束下复用，推断尺寸不同会让内存缓存键的 extras
 *   不同、反复重解码走占位。故网格档请求显式指定稳定像素尺寸：
 *   列数按 StaggeredGridCells.Adaptive(160.dp) 同公式由屏宽推导
 *   （内容边距 8+8dp、列间距 8dp），卡宽 = 剩余宽均分，卡高 =
 *   卡宽 / 钳制宽高比（0.4..2.2，与 PostCard aspectRatio 同钳制）。
 *   横屏 cutout 横向让位未计入推导（声明：只影响解码尺寸几像素，
 *   Precision.INEXACT 允许缓存大图直接命中，显示由 Crop 缩放）。
 * - Precision.INEXACT：官方推荐可缩放目标使用，内存缓存有更大
 *   尺寸时直接命中，提高命中率；EXACT 会因尺寸差重解码。
 * - placeholderMemoryCacheKey 用上一次请求 SuccessResult 返回的
 *   实际 MemoryCache.Key（官方 FAQ recipe），不用裸字符串——
 *   裸字符串键无 extras，与实际缓存键对不上，永远查不到。
 * - 内存/磁盘/网络缓存策略显式 ENABLED，不靠默认值猜测。
 */
object GridImageCacheKeys {
    private val keys = mutableMapOf<Long, MemoryCache.Key>()
    fun put(postId: Long, key: MemoryCache.Key?) {
        if (key != null) keys[postId] = key
    }
    fun get(postId: Long): MemoryCache.Key? = keys[postId]
}

/** 网格卡片像素尺寸推导（与 Home 网格 Adaptive/边距/间距同参数）。 */
@Composable
fun rememberGridImageSize(post: Post): Pair<Int, Int> {
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val density = LocalDensity.current.density
    return remember(post.id, post.aspect, screenWidthDp, density) {
        val availableDp = screenWidthDp - 16f
        val columns = maxOf(1, floor((availableDp + 8f) / 168f).toInt())
        val cardWidthDp = (availableDp - (columns - 1) * 8f) / columns
        val widthPx = (cardWidthDp * density).roundToInt().coerceAtLeast(1)
        val heightPx = (widthPx / post.aspect.coerceIn(0.4f, 2.2f))
            .roundToInt().coerceAtLeast(1)
        widthPx to heightPx
    }
}

/** 网格档请求：网格、查看器占位、GIF/ugoira 占位、视频海报共用同一请求形态。 */
@Composable
fun rememberGridImageRequest(post: Post): ImageRequest? {
    val url = post.gridUrl ?: return null
    val context = LocalContext.current
    val (widthPx, heightPx) = rememberGridImageSize(post)
    return remember(post.id, url, widthPx, heightPx) {
        gridImageRequest(context, post, url, widthPx, heightPx)
    }
}

fun gridImageRequest(
    context: Context,
    post: Post,
    url: String,
    widthPx: Int,
    heightPx: Int,
): ImageRequest = ImageRequest.Builder(context)
    .data(url)
    .size(widthPx, heightPx)
    .scale(Scale.FILL)
    .precision(Precision.INEXACT)
    .memoryCacheKey("post-${post.id}-grid")
    // 网格请求不设 placeholderMemoryCacheKey：占位与目标是同一张图，
    // Coil 官方 FAQ 的占位键 recipe 用于不同请求（查看器用网格图占位）；
    // 同请求自占位会先画占位 painter 再换成功 painter，尺寸/裁剪
    // 不一致时双重绘制成重影。内存命中时请求本身首帧直显。
    .diskCacheKey("post-${post.id}-grid")
    .memoryCachePolicy(CachePolicy.ENABLED)
    .diskCachePolicy(CachePolicy.ENABLED)
    .networkCachePolicy(CachePolicy.ENABLED)
    .crossfade(false)
    .build()

/** 查看器主图（sample/original）：占位用网格实际缓存键，首帧直显缩略图。 */
fun viewerImageRequest(
    context: Context,
    post: Post,
    url: String,
    original: Boolean,
): ImageRequest {
    val tier = if (original) "original" else "sample"
    return ImageRequest.Builder(context)
        .data(url)
        .scale(Scale.FILL)
        .precision(Precision.INEXACT)
        .memoryCacheKey("post-${post.id}-$tier")
        .placeholderMemoryCacheKey(GridImageCacheKeys.get(post.id))
        .diskCacheKey("post-${post.id}-$tier")
        .memoryCachePolicy(CachePolicy.ENABLED)
        .diskCachePolicy(CachePolicy.ENABLED)
        .networkCachePolicy(CachePolicy.ENABLED)
        .crossfade(false)
        .build()
}
