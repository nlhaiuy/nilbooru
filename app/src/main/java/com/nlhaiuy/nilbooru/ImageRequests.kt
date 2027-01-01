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
 * Coil 官方接法（coil-kt.github.io/coil/compose 与 FAQ）：
 * - 官方 sharedElement 前提是两端同一内容：网格与查看器 sample
 *   用同一请求（同 URL、同显式 fitted 解码尺寸、同 Scale/
 *   Precision），内存缓存键一致，飞行与落地都是同一张 bitmap，
 *   不占位、不换图。代价：网格按查看器 fitted 尺寸解码，
 *   内存约卡片尺寸的 2–3 倍（林原 2027-01-01 选定）。
 *   fitted 尺寸 = 图片在全屏内完整显示的矩形像素尺寸。
 * - Precision.INEXACT：官方推荐可缩放目标使用，内存缓存有更大
 *   尺寸时直接命中，提高命中率；EXACT 会因尺寸差重解码。
 * - placeholderMemoryCacheKey 用上一次请求 SuccessResult 返回的
 *   实际 MemoryCache.Key（官方 FAQ recipe），不用裸字符串——
 *   裸字符串键无 extras，与实际缓存键对不上，永远查不到。
 *   占位只走请求内这一层（Telephoto 官方 Placeholders recipe 同此），
 *   不再在查看器叠加一层网格图 AsyncImage：双层渲染是重影温床，
 *   且叠加层与主图各自解码/裁剪，时序不一致就会闪。
 * - 缓存键用 Coil 官方默认的 URL 键，不再自定义 post-id 键：
 *   Danbooru 变体 URL 内含文件哈希，帖子文件被替换时 URL 随之
 *   变化，URL 键自动失效；post-id 键则会把旧图永久钉在磁盘缓存
 *   里（Coil 磁盘缓存无 TTL，只有容量 LRU）。改回 URL 键不破坏
 *   占位机制——登记表存的是 SuccessResult 的实际键，与键的命名
 *   方式无关。网格/海报共用同一 gridUrl，URL 键下仍是同一条目；
 *   网格与查看器同 URL 时磁盘只存一份（旧 post-id 键的磁盘条目
 *   成为孤儿，由 Coil 磁盘 LRU 自然淘汰，声明一次性重下）。
 * - 内存/磁盘/网络缓存策略显式 ENABLED，不靠默认值猜测。
 */

/**
 * 网格图实际缓存键登记表：postId -> (gridUrl, 实际 MemoryCache.Key)。
 * 查看器/海报请求以此作 placeholderMemoryCacheKey，首帧直显缩略图。
 * 上限 LRU（访问序 LinkedHashMap，超限淘汰最久未用），不无界增长；
 * 登记时带 gridUrl，取用时 URL 不符（变体已换）视为无登记，
 * 旧键不冒充新图的占位。用户清除图片缓存时同步 clear()。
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
 * 查看器 fitted 矩形像素尺寸：全屏内按宽高比完整显示。
 * 网格与查看器 sample 共用同一尺寸解码（同缓存键同一 bitmap）。
 */
fun viewerFittedSizePx(
    aspect: Float,
    screenWidthDp: Int,
    screenHeightDp: Int,
    density: Float,
): Pair<Int, Int> {
    val screenW = screenWidthDp * density
    val screenH = screenHeightDp * density
    val width = minOf(screenW, screenH * aspect)
    val height = width / aspect
    return width.roundToInt().coerceAtLeast(1) to
        height.roundToInt().coerceAtLeast(1)
}

/**
 * 网格档请求（父级已解析 CompositionLocal 的版本）：网格父级
 * 一次读 LocalContext/Configuration/Density 下传，每卡不再各自
 * 读 CompositionLocal（懒布局规范）。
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
    val (widthPx, heightPx) =
        remember(post.id, post.aspect, screenWidthDp, density) {
            // 对照版：网格按卡片尺寸解码（Adaptive 160dp 同公式）
            val availableDp = screenWidthDp - 16f
            val columns = maxOf(1, kotlin.math.floor((availableDp + 8f) / 168f).toInt())
            val cardWidthDp = (availableDp - (columns - 1) * 8f) / columns
            val w = (cardWidthDp * density).roundToInt().coerceAtLeast(1)
            w to (w / post.aspect).roundToInt().coerceAtLeast(1)
        }
    return remember(post.id, url, widthPx, heightPx) {
        gridImageRequest(context, post, url, widthPx, heightPx)
    }
}

/** 网格档请求：网格卡片与视频海报共用同一请求形态（同 URL 同尺寸同键）。 */
@Composable
fun rememberGridImageRequest(post: Post): ImageRequest? {
    val url = post.gridUrl ?: return null
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current.density
    val (widthPx, heightPx) = remember(post.id, post.aspect, configuration.screenWidthDp, density) {
        val availableDp = configuration.screenWidthDp - 16f
        val columns = maxOf(1, kotlin.math.floor((availableDp + 8f) / 168f).toInt())
        val cardWidthDp = (availableDp - (columns - 1) * 8f) / columns
        val w = (cardWidthDp * density).roundToInt().coerceAtLeast(1)
        w to (w / post.aspect).roundToInt().coerceAtLeast(1)
    }
    // 占位键在构建时捕获：登记表非 snapshot state，put 不触发重组；
    // 把键放进 remember keys 会在首次成功后重建请求、重启加载（闪烁），
    // 故不放——首次加载无占位、回访时构建即带上次实际键，够用。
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
    .placeholderMemoryCacheKey(GridImageCacheKeys.get(post.id, url))
    .memoryCachePolicy(CachePolicy.ENABLED)
    .diskCachePolicy(CachePolicy.ENABLED)
    .networkCachePolicy(CachePolicy.ENABLED)
    .crossfade(false)
    .build()

/**
 * 查看器主图请求（remember 版）：请求对象跨重组复用，不再每次重组
 * 新建——新对象会让 AsyncImage/ZoomableAsyncImage 重新判定模型
 * 是否变化，是无谓重组与潜在重启加载的来源。url/original 变化
 * （切原图档）才重建，占位键随重建重新捕获。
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
        post.id, url, original,
        configuration.screenWidthDp, configuration.screenHeightDp, density,
    ) {
        viewerImageRequest(
            context, post, url, original,
            configuration.screenWidthDp, configuration.screenHeightDp, density,
        )
    }
}

/** 查看器主图（sample/original/GIF）：占位用网格实际缓存键，首帧直显缩略图。 */
fun viewerImageRequest(
    context: Context,
    post: Post,
    url: String,
    original: Boolean,
    screenWidthDp: Int = 0,
    screenHeightDp: Int = 0,
    density: Float = 1f,
): ImageRequest = ImageRequest.Builder(context)
    .data(url)
    .scale(Scale.FILL)
    .precision(Precision.INEXACT)
    .placeholderMemoryCacheKey(GridImageCacheKeys.get(post.id, post.gridUrl))
    .memoryCachePolicy(CachePolicy.ENABLED)
    .diskCachePolicy(CachePolicy.ENABLED)
    .networkCachePolicy(CachePolicy.ENABLED)
    .crossfade(false)
    .build()
