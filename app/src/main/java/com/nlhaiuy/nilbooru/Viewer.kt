package com.nlhaiuy.nilbooru

import android.app.Activity
import android.content.ClipData
import android.content.pm.ActivityInfo
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import androidx.media3.ui.compose.state.PlayPauseButtonState
import androidx.media3.ui.compose.state.ProgressStateWithTickInterval
import androidx.media3.ui.compose.state.rememberErrorState
import androidx.media3.ui.compose.state.rememberPlayPauseButtonState
import androidx.media3.ui.compose.state.rememberPresentationState
import androidx.media3.ui.compose.state.rememberProgressStateWithTickInterval
import java.io.File
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioBottomSheet
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.ui.LocalGlasmioSheetContentPadding
import io.github.neoruaa.glasmio.ui.GlasmioSheetToolbarButton
import io.github.neoruaa.glasmio.ui.GlasmioSheetTopToolbar
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioSlider
import io.github.neoruaa.glasmio.ui.GlasmioTextField
import io.github.neoruaa.glasmio.scaffold.GlasmioProgressIndicator
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState
import androidx.paging.compose.LazyPagingItems

// Danbooru 标签分类色：浅色底用深色版站点色；深色底改亮色版
// （自估提亮，保证深色 groupedBackground 上可读，声明）
val TagColorGeneral = Color(0xFF0066CC)
val TagColorArtist = Color(0xFFCC0000)
val TagColorCopyright = Color(0xFFAA00AA)
val TagColorCharacter = Color(0xFF007700)
val TagColorMeta = Color(0xFFB25F00)
private val TagColorGeneralDark = Color(0xFF5EA8FF)
private val TagColorArtistDark = Color(0xFFFF7A72)
private val TagColorCopyrightDark = Color(0xFFE58AE5)
private val TagColorCharacterDark = Color(0xFF5FD35F)
private val TagColorMetaDark = Color(0xFFFFB25E)

@Composable
fun tagCategoryColor(category: Int): Color {
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    return when (category) {
        1 -> if (dark) TagColorArtistDark else TagColorArtist
        3 -> if (dark) TagColorCopyrightDark else TagColorCopyright
        4 -> if (dark) TagColorCharacterDark else TagColorCharacter
        5 -> if (dark) TagColorMetaDark else TagColorMeta
        else -> if (dark) TagColorGeneralDark else TagColorGeneral
    }
}

/**
 * 视频控制条状态：播放器在页内、控制条在屏幕底栏上方，靠它共享
 * Media3 官方状态持有者（PlayPauseButtonState /
 * ProgressStateWithTickInterval 本身是 Compose 可观察状态，
 * 控制条直接读持有者，不再手写 Listener 拷贝 + 250ms 轮询）。
 */
@OptIn(UnstableApi::class)
private class VideoControls {
    var player by mutableStateOf<ExoPlayer?>(null)
    var playPause by mutableStateOf<PlayPauseButtonState?>(null)
    var progress by mutableStateOf<ProgressStateWithTickInterval?>(null)
    var scrubFraction by mutableStateOf<Float?>(null)
}

/**
 * 视频 SimpleCache 单例（官方接法）：同一目录只允许一个实例，
 * 进程级持有不释放；LRU 上限 512MB（自选）。重播/循环/翻回
 * 同一帖走缓存不重拉流（customCacheKey 按帖 id，CDN 地址
 * 变化也命中）；缓存出错忽略缓存回网络
 * （FLAG_IGNORE_CACHE_ON_ERROR）。设置页「清图片缓存」只清
 * Coil，不清视频缓存（声明，靠 LRU 上限回收）。
 */
@OptIn(UnstableApi::class)
private object VideoCache {
    @Volatile
    private var cache: SimpleCache? = null

    fun get(context: Context): SimpleCache =
        cache ?: synchronized(this) {
            cache ?: SimpleCache(
                File(context.cacheDir, "media3-video"),
                LeastRecentlyUsedCacheEvictor(512L * 1024 * 1024),
                StandaloneDatabaseProvider(context),
            ).also { cache = it }
        }

    fun dataSourceFactory(context: Context): CacheDataSource.Factory =
        CacheDataSource.Factory()
            .setCache(get(context))
            .setUpstreamDataSourceFactory(OkHttpDataSource.Factory(Http.client))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
}

/**
 * fitted 矩形布局：内容按宽高比在约束内最大内接、居中。
 * 尺寸计算在 Layout 阶段完成（官方 Modifier.layout/Layout 接法），
 * 替代 BoxWithConstraints 子组合；共享转场节点即内容节点，
 * 形变边界仍是图片 fitted 矩形。
 */
@Composable
private fun FittedLayout(
    aspect: Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val maxW = constraints.maxWidth
        val maxH = constraints.maxHeight
        var fittedW = maxW
        var fittedH = (fittedW / aspect).toInt().coerceAtLeast(1)
        if (fittedH > maxH) {
            fittedH = maxH
            fittedW = (fittedH * aspect).toInt().coerceAtLeast(1)
        }
        val placeable = measurables.first().measure(
            Constraints.fixed(fittedW, fittedH),
        )
        layout(maxW, maxH) {
            placeable.place((maxW - fittedW) / 2, (maxH - fittedH) / 2)
        }
    }
}

/** 查看器纵向拖拽锚点：上滑详情 / 静止 / 下滑关闭。 */
private enum class ViewerDragAnchor { Detail, Resting, Close }

/**
 * 查看器：HorizontalPager 横滑同列表图。
 * 共享转场：fitted 矩形节点常驻 sharedElement 修饰符、settled 页才启用匹配
 * （官方 SharedContentConfig.isEnabled 开关，asplayer 同接法），
 * 两端 Crop、clip 在 sharedElement 右边（缩略图端）、Telephoto clipToBounds=false
 * 让放大溢出 fitted 节点铺满全屏；控件 renderInSharedTransitionScopeOverlay 保持在飞行图片上层，animateEnterExit 进 200 延迟 60 / 退 140。
 * 缩放与翻页仲裁按 Telephoto 官方状态读法：zoomFraction 判定是否放大，
 * 放大时禁用 pager 横滑（横滑先平移图片），未放大时翻页。
 */
@OptIn(ExperimentalSharedTransitionApi::class, UnstableApi::class)
@Composable
fun ViewerScreen(
    pagingItems: LazyPagingItems<Post>,
    initialIndex: Int,
    loginName: String?,
    sharedScope: SharedTransitionScope,
    animatedScope: AnimatedVisibilityScope,
    sharedEnabled: Boolean,
    onSettledPage: (Int) -> Unit,
    onClose: () -> Unit,
    onTagSearch: (String) -> Unit,
    onNeedLogin: () -> Unit,
    showMessage: (String) -> Unit,
    tagData: TagDataController,
    repository: DataRepository,
    vm: AppViewModel,
) {
    val context = LocalContext.current
    // 复制走 Compose 官方 LocalClipboard（suspend setClipEntry），
    // scope 只做这次界面动作
    val clipboard = LocalClipboard.current
    val copyScope = androidx.compose.runtime.rememberCoroutineScope()
    // 收藏状态在 ViewModel：关查看器不取消在途收藏、结果不丢
    // 只订阅收藏状态与标签版本，不整表 collect
    val favStates by remember(vm) {
        vm.uiState.map { it.favStates }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = vm.uiState.value.favStates)
    val tagReadyVersion by remember(tagData) {
        tagData.state.map { it.readyVersion }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = tagData.state.value.readyVersion)
    // 与网格同一份 LazyPagingItems：读 pagingItems[page] 即 Paging 官方
    // 预取（翻近尾部自动 APPEND），peek 只读已加载项不触发加载。
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, (pagingItems.itemCount - 1).coerceAtLeast(0)),
        pageCount = { pagingItems.itemCount },
    )
    var chromeVisible by rememberSaveable { mutableStateOf(true) }
    var videoMuted by remember { mutableStateOf(Prefs(context).videoMuted) }
    val videoControls = remember { VideoControls() }
    // 全屏状态 rememberSaveable：manifest 不再用 configChanges
    // 绕过重建，旋转/切全屏重建 Activity 后全屏状态恢复，
    // 下方 LaunchedEffect 按恢复值重新应用方向与系统栏
    var videoFullscreen by rememberSaveable { mutableStateOf(false) }
    var detailOpen by rememberSaveable { mutableStateOf(false) }
    var pagerScrollEnabled by remember { mutableStateOf(true) }
    // 详情译名预查缓存：翻页停稳就查好，打开详情已有中文，动画中途不整表重排
    var tagInfoCache by remember { mutableStateOf<Map<Long, Map<String, TagInfo>>>(emptyMap()) }
    // 「查看原图」只对当前 settled 页生效；翻页后回到 sample 档
    var originalPostId by rememberSaveable { mutableStateOf<Long?>(null) }
    var originalDisplayed by remember { mutableStateOf(false) }
    // 官方 sharedElement 前提（SharedTransitionScope 源码注释）：
    // 两端内容在相同约束下视觉与布局完全一致，飞行只渲染进入端。
    // 故进入飞行期间查看器端渲染与网格卡片完全相同的内容
    // （同一网格请求、同一 AsyncImage、同一底色），转场结束
    // （isTransitionActive 落假且入场完成）才换真实查看器页；
    // 查看器档请求在飞行期间预取解码，换页时缓存命中。
    // 返回飞行渲染进入端网格卡片，本就与落点一致，不动。
    var enteringFlight by remember { mutableStateOf(true) }
    val transitionActive = sharedScope.isTransitionActive
    val enterState = animatedScope.transition.currentState
    LaunchedEffect(transitionActive, enterState) {
        if (!transitionActive && enterState == EnterExitState.Visible) {
            enteringFlight = false
        }
    }

    val settledPost = pagingItems.peekOrNull(pagerState.settledPage)

    LaunchedEffect(pagerState.settledPage) {
        // 翻到别的帖才退出原图档；配置变更重组时 settled 页未变，
        // 不清掉已恢复的原图状态
        if (originalPostId != pagingItems.peekOrNull(pagerState.settledPage)?.id) {
            originalPostId = null
            originalDisplayed = false
        }
        onSettledPage(pagerState.settledPage)
        if (pagingItems.peekOrNull(pagerState.settledPage)?.let { it.isVideo || it.isUgoira } == true) {
            chromeVisible = true
        }
    }
    // 翻页后先恢复 pager 横滑，再由新当前页的缩放状态决定是否禁用；
    // currentPage 走 snapshotFlow，不在组合期订阅
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect {
            pagerScrollEnabled = true
        }
    }
    // 相邻页图片预取（Coil 官方 enqueue 无 target 请求）：settled 后
    // 预热左右各一页的查看器档（静态 sample / GIF 原图），翻页时
    // 免网络等待。只 peek 已加载项，不触发 Paging 加载；视频/
    // ugoira 是 webm 不走 Coil，不预取。请求与页内
    // rememberViewerImageRequest 逐项一致，预取解码的
    // bitmap 翻页时直接命中。
    // 不取消已发出的预取（取消会浪费已下载字节，且页内请求独立
    // 不受影响）；同一帖只预取一次，快速翻页不重复入队。
    val prefetchedIds = remember { mutableSetOf<Long>() }
    LaunchedEffect(pagerState.settledPage) {
        val loader = SingletonImageLoader.get(context)
        for (offset in listOf(-1, 1)) {
            val neighbor = pagingItems.peekOrNull(pagerState.settledPage + offset)
                ?: continue
            if (!prefetchedIds.add(neighbor.id)) continue
            val (url, original) = when {
                neighbor.isGif -> (neighbor.originalUrl ?: continue) to true
                neighbor.isVideo || neighbor.isUgoira -> continue
                else -> (neighbor.viewerUrl ?: continue) to false
            }
            loader.enqueue(
                viewerImageRequest(context, neighbor, url, original),
            )
        }
        // 当前页查看器档也在飞行期间预取：进入飞行渲染的是卡片
        // 内容，真实页转场后才挂载，预取让换页首帧缓存命中，
        // 不在落地后占位换图。
        val current = pagingItems.peekOrNull(pagerState.settledPage)
        if (current != null && prefetchedIds.add(-current.id)) {
            val (url, original) = when {
                current.isGif -> (current.originalUrl ?: null) to true
                current.isVideo || current.isUgoira -> null to false
                else -> current.viewerUrl to false
            }
            if (url != null) {
                loader.enqueue(viewerImageRequest(context, current, url, original))
            }
        }
    }
    LaunchedEffect(settledPost?.id, tagReadyVersion) {
        val post = settledPost ?: return@LaunchedEffect
        val infos = withContext(Dispatchers.IO) {
            tagData.lookup(
                post.artistTags + post.copyrightTags + post.characterTags +
                    post.generalTags + post.metaTags,
            )
        }
        tagInfoCache = tagInfoCache + (post.id to infos)
    }
    // 当前帖收藏状态：事件进 ViewModel 查并缓存进状态
    LaunchedEffect(settledPost?.id, loginName) {
        val post = settledPost ?: return@LaunchedEffect
        if (loginName != null) vm.loadFavoriteState(post.id)
    }

    fun setVideoFullscreen(fullscreen: Boolean) {
        videoFullscreen = fullscreen
        chromeVisible = !fullscreen
    }

    // 方向与系统栏按全屏状态应用：切全屏与配置变更重建后恢复
    // 都走这里（旧版只在点击时应用，靠 configChanges 不重建才
    // 不丢；去掉 configChanges 后重建必须能重新应用）。
    LaunchedEffect(videoFullscreen) {
        val activity = context as? Activity ?: return@LaunchedEffect
        activity.requestedOrientation = if (videoFullscreen) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        // 与 enableEdgeToEdge 一致：decor 不 fit 系统窗，内容铺到
        // 系统栏下由 insets 处理，不双倍空白
        WindowCompat.setDecorFitsSystemWindows(activity.window, false)
        if (videoFullscreen) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // 离开查看器时恢复方向与系统栏
    DisposableEffect(Unit) {
        onDispose {
            val activity = context as? Activity
            if (activity != null) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                // 与 MainActivity enableEdgeToEdge 一致，不改回 fit
                WindowCompat.setDecorFitsSystemWindows(activity.window, false)
                WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    BackHandler(enabled = detailOpen) { detailOpen = false }
    BackHandler(enabled = !detailOpen && videoFullscreen) { setVideoFullscreen(false) }
    BackHandler(enabled = !detailOpen && !videoFullscreen) { onClose() }

    fun toggleFavorite(post: Post) {
        if (loginName == null) {
            onNeedLogin()
            return
        }
        // 事件进 ViewModel：viewModelScope 执行，关查看器不取消
        vm.toggleFavorite(post.id)
    }

    // iOS 26：图片全屏铺到悬浮玻璃控件下面，pager 层登记为玻璃采样源；
    // 共享转场节点/fitted 矩形/overlay 接法与时长一字不动。
    // 上滑详情/下滑关闭：官方 AnchoredDraggableState 三锚点（与弹窗同一套机制），
    // 上下都跟手，松手按位置阈值+速度投影落锚点；横向翻页由 pager 方向判定胜出；
    // 缩放/详情打开时禁用。下滑时整页随进度渐隐，露出底下网格。
    val density = LocalDensity.current
    // 手势锚点/阈值/spring 均为自估（iOS 无公开数值，声明）：
    // 上滑 96dp 进详情、下滑 128dp 关闭、位置阈值 48dp、
    // spring 阻尼 0.9/刚度 300（接近临界阻尼不回弹过头）
    val detailAnchorPx = with(density) { 96.dp.toPx() }
    val closeAnchorPx = with(density) { 128.dp.toPx() }
    val dragState = remember(density) {
        AnchoredDraggableState(
            initialValue = ViewerDragAnchor.Resting,
            anchors = DraggableAnchors {
                ViewerDragAnchor.Detail at -detailAnchorPx
                ViewerDragAnchor.Resting at 0f
                ViewerDragAnchor.Close at closeAnchorPx
            },
        )
    }
    LaunchedEffect(dragState.settledValue) {
        when (dragState.settledValue) {
            ViewerDragAnchor.Detail -> {
                detailOpen = true
                dragState.animateTo(ViewerDragAnchor.Resting)
            }
            ViewerDragAnchor.Close -> {
                onClose()
                dragState.animateTo(ViewerDragAnchor.Resting)
            }
            ViewerDragAnchor.Resting -> Unit
        }
    }
    Box(
        Modifier.fillMaxSize().background(GlasmioTheme.colors.groupedBackground)
            .graphicsLayer {
                val offset = dragState.requireOffset()
                translationY = offset
                alpha = if (offset > 0f) {
                    1f - (offset / closeAnchorPx).coerceIn(0f, 1f) * 0.35f
                } else {
                    1f
                }
            }
            .anchoredDraggable(
                state = dragState,
                orientation = Orientation.Vertical,
                enabled = pagerScrollEnabled && !detailOpen,
                flingBehavior = AnchoredDraggableDefaults.flingBehavior(
                    state = dragState,
                    positionalThreshold = { with(density) { 48.dp.toPx() } },
                    animationSpec = spring(dampingRatio = 0.9f, stiffness = 300f),
                ),
            ),
    ) {
        // 采样源内容内禁用玻璃控件（采样自己=递归绘制闪退）
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = pagerScrollEnabled,
            // 页 key 用帖 id（占位未加载时用负下标兜底，与正 id 不撞）：
            // 列表刷新/插入时页状态跟帖走，不跟下标走
            key = { page -> pagingItems.peekOrNull(page)?.id ?: -(page + 1L) },
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            // 读下标触发 Paging 预取下一页；刷新失效瞬间可能为 null，跳过该页
            val post = pagingItems[page] ?: return@HorizontalPager
            // 当前/停稳判定走 derivedStateOf：滑动中 currentPage 每帧
            // 变化只在布尔翻转时失效本页，不整页重组
            val isCurrent by remember(page, pagerState) {
                derivedStateOf { pagerState.currentPage == page }
            }
            val isSettled by remember(page, pagerState) {
                derivedStateOf { pagerState.settledPage == page }
            }
            // 节点定为图片 fitted 矩形：形变边界即图片边界，不形变全屏容器。
            // fitted 尺寸在 Layout 阶段由约束算（自定义 Layout），
            // 不用 BoxWithConstraints 子组合（每页热路径）
            FittedLayout(aspect = post.aspect, modifier = Modifier.fillMaxSize()) {
                // sharedElement 修饰符常驻（官方 SharedContentConfig
                // .isEnabled 开关，asplayer 同接法）：只有停稳页参与
                // 匹配，翻页时只切开关不增删修饰符，避免共享节点
                // 在切换帧注销/注册造成交接空帧。
                val modifier = with(sharedScope) {
                    Modifier.fillMaxSize().sharedElement(
                        rememberSharedContentState(
                            "post-${post.id}",
                            config = sharedContentConfig(sharedEnabled && isSettled),
                        ),
                        animatedVisibilityScope = animatedScope,
                        // 与网格端一致：官方默认 spring bounds、
                        // 默认 ContentSize placeholder、两端同传
                        // OverlayClip(卡片 shape)；不加静态 clip，
                        // 落地全屏直角、缩放不被 fitted 矩形裁剪。
                        clipInOverlayDuringTransition = OverlayClip(PostCardShape),
                    )
                }
                Box(modifier) {
                    // 对照版：飞行画卡片层，落地静止后交叉淡入
                    // 真实查看器页（160ms），换图无感路线。
                    Crossfade(
                        targetState = enteringFlight,
                        animationSpec = tween(160),
                        label = "viewerEnterCrossfade",
                    ) { flight ->
                    if (flight) {
                        // 视频/GIF/ugoira 进入飞行：与网格卡片
                        // 完全相同的内容（同一网格请求 AsyncImage
                        // + 卡片底色），播放器/GIF 原图转场结束
                        // 后才挂载。静态图两端同请求同 bitmap，
                        // 真实页从飞行开始挂载，落地不换层。
                        Box(
                            Modifier.fillMaxSize()
                                .background(GlasmioTheme.colors.elevatedBackground),
                        ) {
                            AsyncImage(
                                model = rememberGridImageRequest(post),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    } else when {
                        post.isVideo -> VideoPage(
                            post = post,
                            isCurrent = isCurrent,
                            chromeVisible = chromeVisible,
                            muted = videoMuted,
                            onMutedChange = { value ->
                                videoMuted = value
                                Prefs(context).videoMuted = value
                            },
                            onTap = { chromeVisible = !chromeVisible },
                            controls = videoControls,
                            onZoomedOutChange = { if (isCurrent) pagerScrollEnabled = it },
                        )
                        post.isGif -> GifPage(
                            post = post,
                            isCurrent = isCurrent,
                            onTap = { chromeVisible = !chromeVisible },
                            onZoomedOutChange = { if (isCurrent) pagerScrollEnabled = it },
                        )
                        post.isUgoira && originalPostId == post.id &&
                            isCurrent -> UgoiraOriginalPage(
                            post = post,
                            repository = repository,
                            isCurrent = isCurrent,
                            onTap = { chromeVisible = !chromeVisible },
                            onPlaying = { originalDisplayed = true },
                            onError = { message ->
                                // 原图帧包失败回退 webm，不卡在加载页
                                originalPostId = null
                                originalDisplayed = false
                                showMessage("原图加载失败，已回退 webm：$message")
                            },
                        )
                        post.isUgoira -> VideoPage(
                            post = post,
                            url = post.ugoiraWebmUrl,
                            isCurrent = isCurrent,
                            chromeVisible = chromeVisible,
                            muted = videoMuted,
                            onMutedChange = { value ->
                                videoMuted = value
                                Prefs(context).videoMuted = value
                            },
                            onTap = { chromeVisible = !chromeVisible },
                            controls = videoControls,
                            onZoomedOutChange = { if (isCurrent) pagerScrollEnabled = it },
                        )
                        else -> StaticPage(
                            post = post,
                            originalRequested = originalPostId == post.id,
                            onOriginalDisplayed = { displayed ->
                                if (isSettled) {
                                    originalDisplayed = displayed
                                }
                            },
                            isCurrent = isCurrent,
                            isSettled = isSettled,
                            onTap = { chromeVisible = !chromeVisible },
                            onZoomedOutChange = { if (isCurrent) pagerScrollEnabled = it },
                        )
                    }
                    }
                }
            }
        }
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(120)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                Modifier.fillMaxSize()
                    .windowInsetsPadding(
                        WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
                    ),
            ) {
                // 顶部悬浮：玻璃返回圆钮 + 玻璃胶囊（#id 与页码）
                Row(
                    Modifier.fillMaxWidth()
                        .then(
                            with(sharedScope) {
                                with(animatedScope) {
                                    Modifier
                                        .renderInSharedTransitionScopeOverlay(zIndexInOverlay = 1f)
                                        .animateEnterExit(
                                            enter = fadeIn(tween(150, delayMillis = 40)),
                                            exit = fadeOut(tween(100)),
                                        )
                                }
                            },
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 查看器顶栏在采样层内，玻璃会退假灰；改 iOS 相册式深色衬底
                    Box(
                        // 触达 44->48dp（观感变化声明：圆钮略大），
                        // Role.Button 语义；无 ripple 保持深色衬底观感
                        Modifier.size(48.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.35f))
                            .clickable(
                                role = Role.Button,
                                onClickLabel = "返回",
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { onClose() },
                        contentAlignment = Alignment.Center,
                    ) {
                        SfIcon("chevron.left", contentDescription = "返回", tint = Color.White)
                    }
                    Spacer(Modifier.size(12.dp))
                    Box(
                        Modifier.height(48.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.35f))
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        ViewerPageLabel(
                            postId = settledPost?.id,
                            pagerState = pagerState,
                            itemCount = pagingItems.itemCount,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                // 视频控制条锚在屏幕底部（操作胶囊上方），不随 fitted 矩形跑到屏幕中间；
                // 进度读取下沉 VideoControlsHost，250ms tick 只重组控制条
                if (settledPost?.let {
                        it.isVideo || (it.isUgoira && originalPostId != it.id)
                    } == true) {
                    VideoControlsHost(
                        controls = videoControls,
                        muted = videoMuted,
                        fullscreen = videoFullscreen,
                        onMuteToggle = {
                            videoMuted = !videoMuted
                            Prefs(context).videoMuted = videoMuted
                        },
                        onFullscreenToggle = { setVideoFullscreen(!videoFullscreen) },
                        modifier = Modifier.fillMaxWidth()
                            .then(
                                with(sharedScope) {
                                    with(animatedScope) {
                                        Modifier
                                            .renderInSharedTransitionScopeOverlay(zIndexInOverlay = 1f)
                                            .animateEnterExit(
                                                enter = fadeIn(tween(150, delayMillis = 40)),
                                                exit = fadeOut(tween(100)),
                                            )
                                    }
                                },
                            )
                            .padding(horizontal = 28.dp, vertical = 8.dp),
                    )
                }
                // 底部悬浮操作胶囊：规格直接取底栏 style 实测值
                // （surfaceHeight/边距/bottomMargin+insets），与首页
                // 标签栏恒同规格，不再硬编码 62/21
                val barStyle = io.github.neoruaa.glasmio.scaffold.glasmioNavigationBarStyle()
                val barInsets = bottomBarInsets(barStyle)
                val barBottom = barInsets.asPaddingValues().calculateBottomPadding() +
                    io.github.neoruaa.glasmio.scaffold.glasmioNavigationBarBottomMargin(barInsets)
                Row(
                    Modifier.fillMaxWidth()
                        .then(
                            with(sharedScope) {
                                with(animatedScope) {
                                    Modifier
                                        .renderInSharedTransitionScopeOverlay(zIndexInOverlay = 1f)
                                        .animateEnterExit(
                                            enter = fadeIn(tween(150, delayMillis = 40)),
                                            exit = fadeOut(tween(100)),
                                        )
                                }
                            },
                        )
                        .padding(horizontal = bottomBarSideMargin(barStyle))
                        .padding(bottom = barBottom)
                        .height(barStyle.surfaceHeight)
                        .clip(RoundedCornerShape(50))
                        .background(GlasmioTheme.colors.elevatedBackground.copy(alpha = 0.92f))
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val post = settledPost
                    val isFav = post != null && favStates[post.id] == true
                    ViewerAction(
                        icon = if (isFav) "heart.fill" else "heart",
                        label = if (isFav) "已收藏" else "收藏",
                        selected = isFav,
                        tint = if (isFav) GlasmioTheme.colors.destructive else GlasmioTheme.colors.content,
                        onClick = { post?.let { toggleFavorite(it) } },
                    )
                    if (post != null && !post.isVideo && !post.isGif && !post.isUgoira) {
                        val alreadyOriginal = post.viewerUrl == post.originalUrl
                        val requested = originalPostId == post.id
                        ViewerAction(
                            icon = "arrow.up.left.and.arrow.down.right",
                            label = when {
                                alreadyOriginal || (requested && originalDisplayed) -> "已加载原图"
                                requested -> "加载原图中"
                                else -> "查看原图"
                            },
                            tint = if (alreadyOriginal || requested) {
                                GlasmioTheme.colors.secondaryContent
                            } else {
                                GlasmioTheme.colors.content
                            },
                            enabled = !alreadyOriginal && !requested,
                            onClick = { originalPostId = post.id },
                        )
                    }
                    if (post != null && post.isUgoira) {
                        val requested = originalPostId == post.id
                        ViewerAction(
                            icon = "arrow.up.left.and.arrow.down.right",
                            label = when {
                                requested && originalDisplayed -> "已加载原图"
                                requested -> "加载原图中"
                                else -> "查看原图"
                            },
                            tint = if (requested) {
                                GlasmioTheme.colors.secondaryContent
                            } else {
                                GlasmioTheme.colors.content
                            },
                            enabled = !requested,
                            onClick = {
                                originalDisplayed = false
                                originalPostId = post.id
                            },
                        )
                    }
                    ViewerAction(
                        icon = "info.circle",
                        label = "详情",
                        onClick = { detailOpen = true },
                    )
                    ViewerAction(
                        icon = "arrow.down.circle",
                        label = "下载",
                        onClick = {
                            if (post != null) {
                                vm.requestNotificationPermission()
                                // 下载在前台服务里跑；等结果提示在
                                // ViewModel，关查看器不丢提示
                                vm.downloadOriginal(post)
                            }
                        },
                    )
                }
            }
        }

    GlasmioBottomSheet(
        visible = detailOpen && settledPost != null,
        onDismissRequest = { detailOpen = false },
        // 三处 sheet 统一实色材质：采样纯色源，任何档位都不透出下方图片
        backdrop = rememberCanvasBackdrop(GlasmioTheme.colors.groupedBackground),
        skipPartiallyExpanded = true,
        title = "详情",
        topBar = {
            GlasmioSheetTopToolbar("详情", actions = {
                GlasmioSheetToolbarButton(onClick = { detailOpen = false }) {
                    SfIcon("xmark", "关闭")
                }
            })
        },
    ) {
        settledPost?.let { post ->
            DetailContent(
                post = post,
                vm = vm,
                tagData = tagData,
                // lambda 延迟读缓存：只有标签区读这个状态，重组范围不扩散到整表
                tagInfos = { tagInfoCache[post.id] ?: emptyMap() },
                loginName = loginName,
                showMessage = showMessage,
                repository = repository,
                onTagSearch = { tag ->
                    detailOpen = false
                    onTagSearch(tag)
                },
                onCopyLink = {
                    copyScope.launch {
                        clipboard.setClipEntry(
                            ClipEntry(ClipData.newPlainText("danbooru post", post.pageUrl)),
                        )
                        showMessage("已复制原帖链接")
                    }
                },
            )
        }
    }
}

@Composable
private fun ViewerAction(
    icon: String,
    label: String,
    tint: Color = GlasmioTheme.colors.content,
    enabled: Boolean = true,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            // 胶囊动作触达补满 48dp（宽/高下限，观感变化声明：
            // 动作区略宽，胶囊总高不变——surfaceHeight 本就更高）；
            // Role.Button + 标签 + 选中状态语义；无 ripple 保持
            // iOS 胶囊观感（声明）
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .semantics {
                if (selected) stateDescription = "已选中"
            }
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClickLabel = label,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        SfIcon(icon, contentDescription = label, tint = tint, size = 24.dp)
        Text(label, color = tint, fontSize = 10.sp)
    }
}

@Composable
private fun GlasmioDivider() {
    Box(
        Modifier.fillMaxWidth().height(0.5.dp)
            .background(GlasmioTheme.colors.separator),
    )
}

/**
 * 静态图：默认 sample 档（无 sample 退 original）；
 * 点「查看原图」后当前页切 original，Telephoto 子采样。
 * sample 请求以网格实际缓存键占位，打开首帧垫网格图
 * 网格已解码的同一 bitmap，无占位、无换图帧；只有切原图
 * （不同 URL）才走 placeholderMemoryCacheKey 垫网格图。
 */
@Composable
private fun StaticPage(
    post: Post,
    originalRequested: Boolean,
    onOriginalDisplayed: (Boolean) -> Unit,
    isCurrent: Boolean,
    isSettled: Boolean,
    onTap: () -> Unit,
    onZoomedOutChange: (Boolean) -> Unit,
) {
    val zoomableState = rememberZoomableState()
    val imageState = rememberZoomableImageState(zoomableState)
    val zoomedOut by remember {
        derivedStateOf { (zoomableState.zoomFraction ?: 0f) < 0.01f }
    }
    var prevZoomKey by remember { mutableStateOf<Pair<Boolean, Boolean>?>(null) }
    SideEffect {
        val zoomKey = zoomedOut to isCurrent
        if (prevZoomKey != zoomKey) {
            prevZoomKey = zoomKey
            if (isCurrent) onZoomedOutChange(zoomedOut)
        }
    }
    // 离开 settled 页后重置缩放，下次回到这页不恢复旧缩放（Telephoto 官方 recipe）
    LaunchedEffect(isSettled) {
        if (!isSettled) zoomableState.resetZoom(animationSpec = SnapSpec())
    }

    val url = if (originalRequested) post.originalUrl else post.viewerUrl
    var prevDisplayedKey by remember { mutableStateOf<Pair<Boolean, Boolean>?>(null) }
    SideEffect {
        val displayedKey = imageState.isImageDisplayed to originalRequested
        if (prevDisplayedKey != displayedKey) {
            prevDisplayedKey = displayedKey
            if (originalRequested) onOriginalDisplayed(imageState.isImageDisplayed)
        }
    }
    // 加载指示：默认打开不显示；点原图后等满 200ms 还没好才显示（Material 阈值）
    var showLoading by remember(post.id) { mutableStateOf(false) }
    LaunchedEffect(originalRequested, imageState.isImageDisplayed) {
        if (originalRequested && !imageState.isImageDisplayed) {
            delay(200)
            showLoading = true
        } else {
            showLoading = false
        }
    }
    Box(Modifier.fillMaxSize()) {
        if (url != null) {
            ZoomableAsyncImage(
                model = rememberViewerImageRequest(post, url, originalRequested),
                contentDescription = null,
                state = imageState,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                clipToBounds = false,
                onClick = { onTap() },
            )
        } else {
            Box(
                Modifier.fillMaxSize().clickable(
                    role = Role.Button,
                    onClickLabel = "显隐工具栏",
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { onTap() },
                contentAlignment = Alignment.Center,
            ) {
                Text("原图不可用（可能已删除或被封禁）", color = GlasmioTheme.colors.secondaryContent, fontSize = 14.sp)
            }
        }
        if (showLoading) {
            GlasmioProgressIndicator(
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).size(20.dp),
            )
        }
    }
}

@Composable
private fun GifPage(
    post: Post,
    isCurrent: Boolean,
    onTap: () -> Unit,
    onZoomedOutChange: (Boolean) -> Unit,
) {
    var prevIsCurrent by remember { mutableStateOf<Boolean?>(null) }
    SideEffect {
        if (prevIsCurrent != isCurrent) {
            prevIsCurrent = isCurrent
            if (isCurrent) onZoomedOutChange(true)
        }
    }
    var loadFailed by remember(post.id) { mutableStateOf(false) }
    Box(
        Modifier.fillMaxSize().clickable(
            role = Role.Button,
            onClickLabel = "显隐工具栏",
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
        ) { onTap() },
    ) {
        // GIF 原图与网格 sample 是不同 URL：请求内
        // placeholderMemoryCacheKey 首帧垫网格图，GIF 就绪后
        // Coil 自动撤占位，不叠加第二层。
        val gif = post.originalUrl
        if (gif != null) {
            AsyncImage(
                model = rememberViewerImageRequest(post, gif, original = true),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onError = { loadFailed = true },
                onSuccess = { loadFailed = false },
            )
        } else if (!loadFailed) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("GIF 不可用（可能已删除或被封禁）", color = GlasmioTheme.colors.secondaryContent, fontSize = 14.sp)
            }
        }
        if (loadFailed) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("GIF 加载失败", color = GlasmioTheme.colors.secondaryContent, fontSize = 14.sp)
            }
        }
    }
}

/**
 * 视频：Media3 ExoPlayer + 官方 Compose PlayerSurface（TextureView）
 * + 官方状态持有者。只给当前页建播放器（组合外 DisposableEffect），
 * 循环播放，离页释放；点画面显隐栏，控制条管播放/进度/静音。
 * 海报兜底首帧并承担打开转场，返回时视频本身缩回缩略图。
 */
@OptIn(UnstableApi::class)
@Composable
private fun VideoPage(
    post: Post,
    url: String? = post.originalUrl,
    isCurrent: Boolean,
    chromeVisible: Boolean,
    muted: Boolean,
    onMutedChange: (Boolean) -> Unit,
    onTap: () -> Unit,
    controls: VideoControls,
    onZoomedOutChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    var showBuffering by remember(post.id) { mutableStateOf(false) }

    // 非挂起同步改 keyed SideEffect（holder 记上次值，只在变化时跑）
    var prevIsCurrent by remember { mutableStateOf<Boolean?>(null) }
    SideEffect {
        if (prevIsCurrent != isCurrent) {
            prevIsCurrent = isCurrent
            if (isCurrent) onZoomedOutChange(true)
        }
    }

    // ExoPlayer 创建移出组合期：DisposableEffect（副作用期）建、
    // 离页释放，组合只读 player 状态。音频属性/焦点/耳机拔出
    // 暂停在 Builder 期定（官方接法），不播放中途重设属性
    // （会重建音频轨、断一下）；静音切换只改音量 + 焦点开关。
    // 数据源走 SimpleCache（上游共享 OkHttpClient），重播不重拉流。
    var player by remember(post.id, isCurrent, url) { mutableStateOf<ExoPlayer?>(null) }
    // 播放位置/播放意图 rememberSaveable 按帖保存：去掉
    // configChanges 后旋转/切全屏重建 Activity、播放器重建，
    // 按保存值 seek 回原位置并恢复播/停（旧版靠不重建保住
    // 播放器实例）。离页释放时也写入，翻回同帖续播。
    var savedPositionMs by rememberSaveable(post.id) { mutableStateOf(0L) }
    var savedPlayWhenReady by rememberSaveable(post.id) { mutableStateOf(true) }
    if (isCurrent && url != null) DisposableEffect(post.id, url) {
            val created = ExoPlayer.Builder(context)
                .setMediaSourceFactory(
                    DefaultMediaSourceFactory(context)
                        .setDataSourceFactory(VideoCache.dataSourceFactory(context)),
                )
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(),
                    !muted,
                )
                .setHandleAudioBecomingNoisy(true)
                .build()
                .apply {
                    volume = if (muted) 0f else 1f
                    repeatMode = Player.REPEAT_MODE_ONE
                    setMediaItem(
                        MediaItem.Builder()
                            .setUri(url)
                            .setCustomCacheKey("post-${post.id}")
                            .build(),
                    )
                    prepare()
                    if (savedPositionMs > 0) seekTo(savedPositionMs)
                    playWhenReady = savedPlayWhenReady
                }
            player = created
            onDispose {
                savedPositionMs = created.currentPosition.coerceAtLeast(0)
                savedPlayWhenReady = created.playWhenReady
                if (player === created) player = null
                created.release()
            }
    }
    // 控制状态全走 Media3 官方状态持有者：播放/缓冲、进度
    // （tickInterval 250ms 媒体时钟对齐更新，替代手写轮询）、
    // 错误、首帧遮盖（coverSurface）。
    val playPauseState = rememberPlayPauseButtonState(player)
    val progressState = rememberProgressStateWithTickInterval(player, tickIntervalMs = 250)
    val errorState = rememberErrorState(player)
    val presentationState = rememberPresentationState(player)
    val error = errorState.error?.let { "视频播放失败：${it.errorCodeName}" }
    val firstFrameRendered = !presentationState.coverSurface

    // 静音切换：音量 + 音频焦点开关（静音不抢焦点，非静音由
    // ExoPlayer 请求/释放，来电/其他应用播放自动 duck/暂停）。
    // 初始值已在 Builder 期定，effect 首跑与创建值相同也无害：
    // 属性对象不变、只切焦点开关。
    LaunchedEffect(player, muted) {
        val current = player ?: return@LaunchedEffect
        current.volume = if (muted) 0f else 1f
        current.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            !muted,
        )
    }
    // 生命周期暂停：退后台暂停、回前台恢复（仅恢复退后台前在播的）。
    // 官方 LifecycleEventEffect，不再手写 observer 注册/注销；
    // wasPlaying 按 player 记忆，换页/换播放器重置。
    var wasPlaying by remember(player) { mutableStateOf(false) }
    key(player) {
        LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
            wasPlaying = player?.isPlaying == true
            if (wasPlaying) player?.pause()
        }
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
            if (wasPlaying) player?.play()
            wasPlaying = false
        }
    }
    // 缓冲指示：等满 200ms 还没好才显示（与原图加载同一阈值）
    LaunchedEffect(playPauseState.showBuffering) {
        if (playPauseState.showBuffering) {
            delay(200)
            showBuffering = true
        } else {
            showBuffering = false
        }
    }
    // 同步到屏幕级控制条（只当前页写持有者，离页清掉）：
    // 非挂起同步走 SideEffect，不分配协程
    SideEffect {
        if (isCurrent) {
            controls.player = player
            controls.playPause = playPauseState
            controls.progress = progressState
        } else if (controls.player === player) {
            controls.player = null
            controls.playPause = null
            controls.progress = null
        }
    }
    DisposableEffect(player) {
        onDispose {
            if (controls.player === player) {
                controls.player = null
                controls.playPause = null
                controls.progress = null
            }
        }
    }

    // 常亮走 Compose 官方 keepScreenOn 修饰符：多页重叠时
    // 引用计数由框架管，不再手写 addFlags/clearFlags 误清别页的
    Box(Modifier.fillMaxSize().then(if (player != null) Modifier.keepScreenOn() else Modifier)) {
        if (player != null) {
            // TextureView 走正常绘制管线，共享转场形变/裁剪/透明度都作用得到，
            // 返回时正在播的视频缩回缩略图；SurfaceView 是独立硬件层，做不到。
            PlayerSurface(
                player = player,
                modifier = Modifier.fillMaxSize(),
                surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
            )
        }
        // 海报盖在上层兜底首帧：网格同请求形态、无交叉淡化，转场飞行
        // 不断；首帧渲染后淡出撤除。下层是 ExoPlayer 播放器而非 Coil
        // 请求，没有 placeholderMemoryCacheKey 可收一层，海报层是
        // 唯一占位、不是双层同绘（与静态/GIF 页的收层不冲突）。
        // 播放器飞行期间已在预加载。
        AnimatedVisibility(
            visible = !firstFrameRendered,
            exit = fadeOut(tween(150)),
        ) {
            post.gridUrl?.let { poster ->
                AsyncImage(
                    model = rememberGridImageRequest(post),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (player != null) {
            // 点按画面显隐栏，与静态图一致；暂停走控制条/中央按钮
            Box(
                Modifier.fillMaxSize().clickable(
                    role = Role.Button,
                    onClickLabel = "显隐工具栏",
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { onTap() },
            )
            if (showBuffering && firstFrameRendered) {
                GlasmioProgressIndicator(
                    modifier = Modifier.align(Alignment.Center).size(28.dp),
                    color = Color.White,
                )
            } else if (playPauseState.showPlay && firstFrameRendered && error == null) {
                // 暂停态中央播放按钮，栏隐藏时也可见
                Box(
                    Modifier.align(Alignment.Center).size(56.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.35f))
                        .border(0.5.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(50))
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "播放",
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { playPauseState.onClick() },
                    contentAlignment = Alignment.Center,
                ) {
                    SfIcon("play.fill", contentDescription = "播放", tint = Color.White, size = 28.dp)
                }
            }
        }
        error?.let { message ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(message, color = GlasmioTheme.colors.destructive, fontSize = 14.sp)
            }
        }
        if (url == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (post.isUgoira) "ugoira webm 不可用（可能已删除或被封禁）" else "视频不可用（可能已删除或被封禁）", color = GlasmioTheme.colors.secondaryContent, fontSize = 14.sp)
            }
        }
    }
}


/** 顶栏帖号+页码：currentPage 只在这里读，滑动不重组整个 chrome。 */
@Composable
private fun ViewerPageLabel(
    postId: Long?,
    pagerState: androidx.compose.foundation.pager.PagerState,
    itemCount: Int,
) {
    Text(
        (postId?.let { "#$it" } ?: "") + "  ·  ${pagerState.currentPage + 1} / $itemCount",
        color = Color.White,
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
    )
}

/**
 * 视频控制条宿主：进度/播放状态（250ms tick）只在这里读，
 * 重组范围限于控制条本身，不再整屏 chrome 重组（审计高优先3）。
 */
@OptIn(UnstableApi::class)
@Composable
private fun VideoControlsHost(
    controls: VideoControls,
    muted: Boolean,
    fullscreen: Boolean,
    onMuteToggle: () -> Unit,
    onFullscreenToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val controlPlayer = controls.player ?: return
    val progress = controls.progress
    val durationMs = progress?.durationMs?.takeIf { it > 0 } ?: 0L
    val positionMs = progress?.currentPositionMs?.coerceAtLeast(0L) ?: 0L
    val scrub = controls.scrubFraction
    Box(modifier) {
        VideoControlBar(
            isPlaying = controls.playPause?.showPlay == false,
            muted = muted,
            fullscreen = fullscreen,
            positionMs = scrub?.let { (it * durationMs).toLong() } ?: positionMs,
            durationMs = durationMs,
            fraction = scrub ?: if (durationMs > 0) {
                positionMs.toFloat() / durationMs
            } else {
                0f
            },
            onPlayPause = { controls.playPause?.onClick() },
            onMuteToggle = onMuteToggle,
            onFullscreenToggle = onFullscreenToggle,
            onScrub = { controls.scrubFraction = it },
            onScrubEnd = { fraction ->
                if (durationMs > 0) {
                    controlPlayer.seekTo((fraction * durationMs).toLong())
                }
                controls.scrubFraction = null
            },
        )
    }
}

/** 视频控制条：播放/暂停、进度拖动、时长、静音，随查看器栏显隐。 */
@Composable
private fun VideoControlBar(
    isPlaying: Boolean,
    muted: Boolean,
    fullscreen: Boolean,
    positionMs: Long,
    durationMs: Long,
    fraction: Float,
    onPlayPause: () -> Unit,
    onMuteToggle: () -> Unit,
    onFullscreenToggle: () -> Unit,
    onScrub: (Float) -> Unit,
    onScrubEnd: (Float) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            // 控制条 48->56dp、钮 40->48dp 补满触达
            // （观感变化声明：控制条略高）
            .height(56.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.45f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).clickable(
                role = Role.Button,
                onClickLabel = if (isPlaying) "暂停" else "播放",
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onPlayPause() },
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(
                if (isPlaying) "pause.fill" else "play.fill",
                contentDescription = if (isPlaying) "暂停" else "播放",
                tint = Color.White,
                size = 22.dp,
            )
        }
        Text(formatElapsed(positionMs), color = Color.White, fontSize = 12.sp)
        GlasmioSlider(
            value = fraction.coerceIn(0f, 1f),
            onValueChange = onScrub,
            onValueChangeFinished = { onScrubEnd(fraction) },
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        Text(formatElapsed(durationMs), color = Color.White, fontSize = 12.sp)
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).clickable(
                role = Role.Button,
                onClickLabel = if (muted) "取消静音" else "静音",
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onMuteToggle() },
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(
                if (muted) "speaker.slash.fill" else "speaker.wave.2.fill",
                contentDescription = if (muted) "取消静音" else "静音",
                tint = Color.White,
                size = 22.dp,
            )
        }
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).clickable(
                role = Role.Button,
                onClickLabel = if (fullscreen) "退出全屏" else "全屏",
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onFullscreenToggle() },
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(
                if (fullscreen) "arrow.down.right.and.arrow.up.left" else "arrow.up.left.and.arrow.down.right",
                contentDescription = if (fullscreen) "退出全屏" else "全屏",
                tint = Color.White,
                size = 20.dp,
            )
        }
    }
}

@Composable
private fun DetailContent(
    post: Post,
    vm: AppViewModel,
    tagData: TagDataController,
    tagInfos: () -> Map<String, TagInfo>,
    loginName: String?,
    showMessage: (String) -> Unit,
    repository: DataRepository,
    onTagSearch: (String) -> Unit,
    onCopyLink: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val copyScope = androidx.compose.runtime.rememberCoroutineScope()
    val artistColor = tagCategoryColor(1)
    val copyrightColor = tagCategoryColor(3)
    val characterColor = tagCategoryColor(4)
    val generalColor = tagCategoryColor(0)
    val metaColor = tagCategoryColor(5)
    // 标签 sheet 嵌在详情里：medium 档位库默认玻璃采样页面会透图，
    // 与详情/筛选统一采样纯色源
    val sheetBackdrop = rememberCanvasBackdrop(GlasmioTheme.colors.groupedBackground)
    val tagReadyVersion by remember(tagData) {
        tagData.state.map { it.readyVersion }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = tagData.state.value.readyVersion)
    var selectedTag by remember(post.id) { mutableStateOf<String?>(null) }
    var selectedInfo by remember(post.id) { mutableStateOf<TagInfo?>(null) }
    LaunchedEffect(selectedTag, tagReadyVersion) {
        val tag = selectedTag
        selectedInfo = if (tag == null) {
            null
        } else {
            withContext(Dispatchers.IO) { tagData.info(tag) }
        }
    }

    // 详情各区块状态上提到这里（第5批）：分组/图集/评论/相似图
    // 平铺进详情 LazyColumn 的 items(key, contentType)，不再是
    // 单个 item 里 Column 全量 for 循环；嵌套 LazyColumn 在
    // LazyColumn item 内会无限高崩溃，平铺是官方接法。
    // 展开/草稿/新分组名仍 rememberSaveable 按帖保存，行为不变；
    // 展开动画由 AnimatedVisibility 改 item 的 animateItem
    // 淡入/位移（观感变化声明：不再整块高度展开动画）。
    // 只订阅详情用到的字段（selector flow），不整表 collect UiState；
    // 分组列表读 ViewModel 已有的 Room 观察结果，不再详情里重复
    // collect 同一条 observeGroups Flow（单一观察者）
    val groupCreatedPostId by remember(vm) {
        vm.uiState.map { it.groupCreatedPostId }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = vm.uiState.value.groupCreatedPostId)
    val commentSentPostId by remember(vm) {
        vm.uiState.map { it.commentSentPostId }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = vm.uiState.value.commentSentPostId)
    val favGroups by remember(vm) {
        vm.uiState.map { it.favGroups }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = vm.uiState.value.favGroups)
    val favGroupsLoaded by remember(vm) {
        vm.uiState.map { it.favGroupsLoaded }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = vm.uiState.value.favGroupsLoaded)
    val similarResults by remember(vm) {
        vm.uiState.map { it.similarResults }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = vm.uiState.value.similarResults)
    val similarLoadingPostId by remember(vm) {
        vm.uiState.map { it.similarLoadingPostId }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = vm.uiState.value.similarLoadingPostId)

    var favExpanded by rememberSaveable(post.id) { mutableStateOf(false) }
    var favLoadFailed by remember(post.id) { mutableStateOf(false) }
    var favReloadKey by remember(post.id) { mutableIntStateOf(0) }
    var favNewName by rememberSaveable(post.id) { mutableStateOf("") }
    // 新建分组在 ViewModel 执行；成功信号回来清输入框，关详情不丢
    SideEffect {
        if (groupCreatedPostId == post.id) {
            favNewName = ""
            vm.consumeGroupCreated(post.id)
        }
    }
    // 分组展开时过期才刷新（结果经 VM 的 Room 观察回流）；打开详情不发请求
    LaunchedEffect(favExpanded, loginName, favReloadKey) {
        if (!favExpanded || loginName == null) return@LaunchedEffect
        favLoadFailed = false
        val ok = repository.refreshGroups(loginName, force = favReloadKey > 0)
        favLoadFailed = !ok && favGroups.isEmpty()
    }
    val favLoaded = favGroupsLoaded || favGroups.isNotEmpty()

    var pools by remember(post.id) { mutableStateOf<List<Pool>>(emptyList()) }
    var poolsLoaded by remember(post.id) { mutableStateOf(false) }
    LaunchedEffect(post.id) {
        if (post.poolIds.isEmpty()) {
            poolsLoaded = true
            return@LaunchedEffect
        }
        // 等 sheet 打开动画结束再请求，不和动画抢主线程；占位已留高，返回不跳动
        delay(350)
        pools = runCatchingCancellable { repository.pools(post.poolIds) }.getOrDefault(emptyList())
        poolsLoaded = true
    }

    var commentsExpanded by rememberSaveable(post.id) { mutableStateOf(false) }
    var comments by remember(post.id) { mutableStateOf<List<PostComment>>(emptyList()) }
    var commentsLoaded by remember(post.id) { mutableStateOf(false) }
    var commentsLoadFailed by remember(post.id) { mutableStateOf(false) }
    var commentDraft by rememberSaveable(post.id) { mutableStateOf("") }
    var commentsRefreshKey by remember(post.id) { mutableIntStateOf(0) }
    // 发评论在 ViewModel 执行；成功信号回来清草稿并刷新，关详情不丢
    var prevCommentSent by remember(post.id) { mutableStateOf<Long?>(null) }
    SideEffect {
        if (commentSentPostId == post.id && prevCommentSent != commentSentPostId) {
            prevCommentSent = commentSentPostId
            commentDraft = ""
            commentsRefreshKey++
            vm.consumeCommentSent(post.id)
        }
    }
    // 展开才加载评论，打开详情不发这个请求
    LaunchedEffect(commentsExpanded, post.id, commentsRefreshKey) {
        if (!commentsExpanded) return@LaunchedEffect
        commentsLoadFailed = false
        try {
            comments = repository.comments(post.id)
            commentsLoaded = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            commentsLoadFailed = true
        }
    }

    Box {
    // topBar 浮在内容上（demo 标准接法）：内容消费 sheet 内边距给顶栏让位
    val sheetPadding = LocalGlasmioSheetContentPadding.current
    // LazyColumn 只组合可见区块（Jetpack 规范），打开瞬间不全量测上百个 chip；
    // 评论/分组/图集/相似图逐条 items(key, contentType) 平铺（第5批）
    LazyColumn(
        Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = sheetPadding.calculateTopPadding() + 8.dp,
            bottom = sheetPadding.calculateBottomPadding() + 20.dp,
        ),
    ) {
        item(key = "summary", contentType = "summary") {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("#${post.id}", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    if (post.isDeleted || post.isBanned) {
                        Spacer(Modifier.size(10.dp))
                        Text(
                            if (post.isBanned) "已封禁" else "已删除",
                            color = GlasmioTheme.colors.destructive,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Spacer(Modifier.size(6.dp))
                val ratingName = when (post.rating) {
                    "g" -> "一般"
                    "s" -> "敏感"
                    "q" -> "可疑"
                    "e" -> "露骨"
                    else -> post.rating
                }
                Text(
                    "分数 ${post.score} · 收藏 ${post.favCount} · " +
                        "${post.width} × ${post.height} · $ratingName · ${formatBytes(context, post.fileSize)}",
                    color = GlasmioTheme.colors.secondaryContent,
                    fontSize = 14.sp,
                )
                Spacer(Modifier.size(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        formatCreatedAt(post.createdAt),
                        color = GlasmioTheme.colors.tertiaryContent,
                        fontSize = 13.sp,
                    )
                    val parentId = post.parentId
                    if (parentId != null) {
                        Spacer(Modifier.size(12.dp))
                        Text(
                            "父帖 #$parentId",
                            color = GlasmioTheme.colors.accent,
                            fontSize = 13.sp,
                            // 行内链接语义官方化；纵向内边距加高触达
                            // （观感变化声明：该行略高，仍未满 48dp，
                            // 行内链接按密度取舍，声明）
                            modifier = Modifier
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = "打开父帖 #$parentId",
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(),
                                ) { onTagSearch("id:$parentId") }
                                .padding(vertical = 8.dp),
                        )
                    }
                    if (post.hasChildren) {
                        Spacer(Modifier.size(12.dp))
                        Text(
                            "子帖",
                            color = GlasmioTheme.colors.accent,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = "查看子帖",
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(),
                                ) { onTagSearch("parent:${post.id}") }
                                .padding(vertical = 8.dp),
                        )
                    }
                }
            }
        }
        val groups = listOf(
            Triple("画师", post.artistTags, artistColor),
            Triple("作品", post.copyrightTags, copyrightColor),
            Triple("角色", post.characterTags, characterColor),
            Triple("普通", post.generalTags, generalColor),
            Triple("元标签", post.metaTags, metaColor),
        )
        for ((label, tags, color) in groups) {
            if (tags.isEmpty()) continue
            // 标签组拆成标题 item + 每 16 个 chip 一个 FlowRow item：
            // 普通标签上百个时不再单个巨型 item 全量组合，LazyColumn
            // 只组合可见块（观感声明：块边界处可能多一次换行）
            item(key = "tags-$label", contentType = "tags-header") {
                Text(
                    label,
                    color = color,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
                )
            }
            val chunks = tags.chunked(16)
            items(
                count = chunks.size,
                key = { index -> "tags-$label-$index" },
                contentType = { "tags-chunk" },
            ) { index ->
                DetailTagChunk(chunks[index], color, tagInfos) { selectedTag = it }
            }
        }
        favoriteGroupItems(
            post = post,
            vm = vm,
            loginName = loginName,
            expanded = favExpanded,
            onExpandedChange = { favExpanded = it },
            groups = favGroups,
            loaded = favLoaded,
            loadFailed = favLoadFailed,
            onReload = { favReloadKey++ },
            newName = favNewName,
            onNewNameChange = { favNewName = it },
        )
        poolItems(
            post = post,
            pools = pools,
            loaded = poolsLoaded,
            onTagSearch = onTagSearch,
        )
        commentItems(
            post = post,
            vm = vm,
            loginName = loginName,
            expanded = commentsExpanded,
            onExpandedChange = { commentsExpanded = it },
            comments = comments,
            loaded = commentsLoaded,
            loadFailed = commentsLoadFailed,
            onReload = { commentsRefreshKey++ },
            draft = commentDraft,
            onDraftChange = { commentDraft = it },
        )
        similarItems(
            post = post,
            results = similarResults[post.id],
            loading = similarLoadingPostId == post.id,
            onLoad = { vm.loadSimilar(post.id) },
            onTagSearch = onTagSearch,
        )
        item(key = "links", contentType = "links") {
            Column {
                GlasmioDivider()
                Spacer(Modifier.size(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlasmioButton(onClick = { openUrl(context, post.pageUrl) }, size = GlasmioButtonSize.Small) { Text("原帖链接") }
                    val source = post.source
                    if (source != null && source.startsWith("http")) {
                        GlasmioButton(onClick = { openUrl(context, source) }, size = GlasmioButtonSize.Small) { Text("来源链接") }
                    }
                    GlasmioButton(onClick = onCopyLink, size = GlasmioButtonSize.Small) { Text("复制链接") }
                }
                if (post.source != null && !post.source.startsWith("http")) {
                    InfoRow("来源", post.source)
                }
            }
        }
    }
    GlasmioBottomSheet(
        visible = selectedTag != null,
        onDismissRequest = { selectedTag = null },
        backdrop = sheetBackdrop,
        skipPartiallyExpanded = false,
        title = "标签",
        topBar = {
            GlasmioSheetTopToolbar("标签", actions = {
                GlasmioSheetToolbarButton(onClick = { selectedTag = null }) {
                    SfIcon("xmark", "关闭")
                }
            })
        },
    ) {
        val tag = selectedTag
        if (tag != null) {
            TagInfoContent(
                tag = tag,
                info = selectedInfo,
                onSearch = {
                    selectedTag = null
                    onTagSearch(tag)
                },
                onCopy = {
                    copyScope.launch {
                        clipboard.setClipEntry(
                            ClipEntry(ClipData.newPlainText("danbooru tag", tag)),
                        )
                    }
                    selectedTag = null
                },
            )
        }
    }
    }
}

/** 一块标签 chips（16 个）：译名状态只在这里读，预查返回时只重组标签区。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailTagChunk(
    tags: List<String>,
    color: Color,
    tagInfos: () -> Map<String, TagInfo>,
    onTagClick: (String) -> Unit,
) {
    val infos = tagInfos()
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(bottom = 8.dp),
    ) {
        for (tag in tags) {
          key(tag) {
            val zh = infos[tag]?.zh?.takeIf { it.isNotBlank() && it != tag }
            Box(
                Modifier.clip(RoundedCornerShape(50))
                    .background(color.copy(alpha = 0.12f))
                    // chip 语义官方化；无 ripple 保持 iOS 胶囊
                    // 观感；纵向内边距 5->10 加高触达（观感变化
                    // 声明：chip 变高，仍未满 48dp——上百个标签
                    // 满 48 会把详情撑成数屏，按密度取舍，声明）
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "标签 $tag",
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onTagClick(tag) }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
            ) {
                // 单行 chip：中文优先，原名在标签信息里看
                Text(zh ?: tag, color = color, fontSize = 13.sp)
            }
          }
        }
    }
}

/** 标签信息页：译名/原名/分类/图数/别名/注释 + 搜索与复制。 */
@Composable
private fun TagInfoContent(
    tag: String,
    info: TagInfo?,
    onSearch: () -> Unit,
    onCopy: () -> Unit,
) {
    // topBar 浮在内容上（demo 标准接法）：内容消费 sheet 内边距给顶栏让位
    val sheetPadding = LocalGlasmioSheetContentPadding.current
    Column(
        Modifier.fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(
                top = sheetPadding.calculateTopPadding() + 8.dp,
                bottom = sheetPadding.calculateBottomPadding() + 20.dp,
            ),
    ) {
        Text(info?.zh?.takeIf { it.isNotBlank() } ?: tag, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        if (info != null && info.zh != tag) {
            Spacer(Modifier.size(4.dp))
            Text(tag, color = GlasmioTheme.colors.secondaryContent, fontSize = 14.sp)
        }
        Spacer(Modifier.size(12.dp))
        if (info == null) {
            Text(
                "中文数据里没有这条标签（未下载或未收录）。",
                color = GlasmioTheme.colors.secondaryContent,
                fontSize = 14.sp,
            )
        } else {
            InfoRow("分类", tagCategoryName(info.category))
            InfoRow("图数", formatCount(info.count))
            if (info.notes.isNotBlank()) {
                Spacer(Modifier.size(8.dp))
                Text("注释", color = GlasmioTheme.colors.secondaryContent, fontSize = 14.sp)
                Spacer(Modifier.size(4.dp))
                Text(info.notes, fontSize = 15.sp)
            }
            if (info.aliases.isNotEmpty()) {
                Spacer(Modifier.size(12.dp))
                Text("别名", color = GlasmioTheme.colors.secondaryContent, fontSize = 14.sp)
                Spacer(Modifier.size(4.dp))
                Text(info.aliases.joinToString("、"), fontSize = 14.sp)
            }
        }
        Spacer(Modifier.size(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlasmioButton(onClick = onSearch) { Text("搜索此标签") }
            GlasmioButton(onClick = onCopy) { Text("复制原名") }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, color = GlasmioTheme.colors.secondaryContent, fontSize = 14.sp, modifier = Modifier.size(width = 84.dp, height = 20.dp))
        Text(value, fontSize = 14.sp)
    }
}

// 字节/时长/日期格式化在 Format.kt（官方 Formatter/DateUtils/
// 本地化 DateTimeFormatter），此处不再手写。

fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}


// 复制走 Compose 官方 LocalClipboard（见 ViewerScreen/DetailContent），
// 不再手写 ClipboardManager 样板；非组合层（崩溃弹窗）仍用平台
// ClipboardManager，那是该层官方 API，声明。

/**
 * 详情折叠行（iOS disclosure 式）：标题 + 右侧值 + 箭头，
 * 展开内容平铺在行下方的 LazyColumn items 里。分组/评论共用。
 * 语义官方化：Role.Button + 展开/收起标签与状态 + ripple，
 * 触达补满 48dp。
 */
@Composable
private fun DetailDisclosureRow(
    title: String,
    value: String?,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    // 旋转读数下沉 Draw 阶段（graphicsLayer lambda），动画帧不重组整行
    val rotationState = animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        label = "disclosureChevron",
    )
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics {
                stateDescription = if (expanded) "已展开" else "已收起"
            }
            .clickable(
                role = Role.Button,
                onClickLabel = if (expanded) "收起$title" else "展开$title",
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
            ) { onToggle() }
            .padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        if (value != null) {
            Text(value, color = GlasmioTheme.colors.secondaryContent, fontSize = 14.sp)
            Spacer(Modifier.size(6.dp))
        }
        SfIcon(
            "chevron.right",
            contentDescription = if (expanded) "收起$title" else "展开$title",
            modifier = Modifier.size(16.dp).graphicsLayer { rotationZ = rotationState.value },
            tint = GlasmioTheme.colors.tertiaryContent,
        )
    }
}

/** 收藏分组区块：折叠头 + 分组逐条 items(key, contentType) + 新建行。 */
private fun LazyListScope.favoriteGroupItems(
    post: Post,
    vm: AppViewModel,
    loginName: String?,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    groups: List<FavoriteGroup>,
    loaded: Boolean,
    loadFailed: Boolean,
    onReload: () -> Unit,
    newName: String,
    onNewNameChange: (String) -> Unit,
) {
    val joinedCount = groups.count { post.id in it.postIds }
    item(key = "favgroups-header", contentType = "disclosure") {
        Column {
            Spacer(Modifier.size(20.dp))
            GlasmioDivider()
            DetailDisclosureRow(
                title = "收藏分组",
                value = when {
                    loginName == null -> "未登录"
                    loaded && joinedCount > 0 -> "已加入 $joinedCount 个"
                    else -> null
                },
                expanded = expanded,
                onToggle = { onExpandedChange(!expanded) },
            )
        }
    }
    if (!expanded) return
    if (loginName == null) {
        item(key = "favgroups-login", contentType = "status") {
            Text(
                "登录后可加入收藏分组",
                color = GlasmioTheme.colors.secondaryContent,
                fontSize = 14.sp,
                modifier = Modifier.animateItem().padding(bottom = 14.dp),
            )
        }
        return
    }
    if (loadFailed) {
        item(key = "favgroups-error", contentType = "status") {
            Text(
                "加载失败，点按重试",
                color = GlasmioTheme.colors.destructive,
                fontSize = 14.sp,
                modifier = Modifier.animateItem()
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "重试加载收藏分组",
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(),
                    ) { onReload() }
                    .padding(vertical = 8.dp),
            )
        }
        return
    }
    if (!loaded) {
        item(key = "favgroups-loading", contentType = "status") {
            Text(
                "加载中…",
                color = GlasmioTheme.colors.secondaryContent,
                fontSize = 14.sp,
                modifier = Modifier.animateItem().padding(bottom = 14.dp),
            )
        }
    } else if (groups.isEmpty()) {
        item(key = "favgroups-empty", contentType = "status") {
            Text(
                "暂无分组，在下面新建",
                color = GlasmioTheme.colors.secondaryContent,
                fontSize = 14.sp,
                modifier = Modifier.animateItem(),
            )
        }
    } else {
        items(
            groups,
            key = { "favgroup-${it.id}" },
            contentType = { "favgroup" },
        ) { group ->
            val joined = post.id in group.postIds
            Row(
                Modifier.animateItem().fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(group.name, fontSize = 16.sp, maxLines = 1, modifier = Modifier.weight(1f))
                Text("${group.postCount} 张", color = GlasmioTheme.colors.secondaryContent, fontSize = 13.sp)
                Spacer(Modifier.size(8.dp))
                GlasmioButton(onClick = {
                    vm.toggleGroupPost(group, post.id, joined)
                }, size = GlasmioButtonSize.Small) {
                    Text(if (joined) "已加入 · 移出" else "加入")
                }
            }
        }
    }
    item(key = "favgroups-new", contentType = "input") {
        Row(
            Modifier.animateItem().fillMaxWidth()
                .padding(top = 8.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                GlasmioTextField(
                    value = newName,
                    onValueChange = onNewNameChange,
                    placeholder = "新建分组名",
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            val name = newName.trim()
                            if (name.isNotEmpty()) {
                                vm.createGroupAndAdd(name, post.id)
                            }
                        },
                    ),
                )
            }
            GlasmioButton(onClick = {
                val name = newName.trim()
                if (name.isEmpty()) return@GlasmioButton
                vm.createGroupAndAdd(name, post.id)
            }, size = GlasmioButtonSize.Small) { Text("新建并加入") }
        }
    }
}

/** 所属图集区块：标题 + 图集逐条 items(key, contentType)，整行可点。 */
private fun LazyListScope.poolItems(
    post: Post,
    pools: List<Pool>,
    loaded: Boolean,
    onTagSearch: (String) -> Unit,
) {
    if (post.poolIds.isEmpty()) return
    if (!loaded) {
        item(key = "pools-placeholder", contentType = "status") {
            // 占位留高（标题+每行图集），请求返回插入时不顶动下方内容
            Spacer(Modifier.size(height = (62 + 36 * post.poolIds.size).dp, width = 1.dp))
        }
        return
    }
    if (pools.isEmpty()) return
    item(key = "pools-header", contentType = "header") {
        Column {
            GlasmioDivider()
            Text(
                "所属图集",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 13.dp, bottom = 4.dp),
            )
        }
    }
    items(
        pools,
        key = { "pool-${it.id}" },
        contentType = { "pool" },
    ) { pool ->
        Row(
            Modifier.animateItem().fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(
                    role = Role.Button,
                    onClickLabel = "打开图集 ${pool.name}",
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(),
                ) { onTagSearch("pool:${pool.id}") }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                pool.name.replace('_', ' '),
                fontSize = 16.sp,
                color = GlasmioTheme.colors.accent,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Text("${pool.postCount} 张", color = GlasmioTheme.colors.secondaryContent, fontSize = 13.sp)
        }
    }
    item(key = "pools-end", contentType = "spacer") {
        Spacer(Modifier.size(10.dp))
    }
}

/** 评论区块：折叠头 + 评论逐条 items(key, contentType) + 输入行。 */
private fun LazyListScope.commentItems(
    post: Post,
    vm: AppViewModel,
    loginName: String?,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    comments: List<PostComment>,
    loaded: Boolean,
    loadFailed: Boolean,
    onReload: () -> Unit,
    draft: String,
    onDraftChange: (String) -> Unit,
) {
    item(key = "comments-header", contentType = "disclosure") {
        Column {
            GlasmioDivider()
            DetailDisclosureRow(
                title = "评论",
                value = if (loaded) "${comments.size} 条" else null,
                expanded = expanded,
                onToggle = { onExpandedChange(!expanded) },
            )
        }
    }
    if (!expanded) return
    if (loadFailed) {
        item(key = "comments-error", contentType = "status") {
            Text(
                "加载失败，点按重试",
                color = GlasmioTheme.colors.destructive,
                fontSize = 14.sp,
                modifier = Modifier.animateItem()
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "重试加载评论",
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(),
                    ) { onReload() }
                    .padding(vertical = 8.dp),
            )
        }
    } else if (!loaded) {
        item(key = "comments-loading", contentType = "status") {
            Text(
                "加载中…",
                color = GlasmioTheme.colors.secondaryContent,
                fontSize = 14.sp,
                modifier = Modifier.animateItem().padding(bottom = 14.dp),
            )
        }
    } else if (comments.isEmpty()) {
        item(key = "comments-empty", contentType = "status") {
            Text(
                "暂无评论",
                color = GlasmioTheme.colors.secondaryContent,
                fontSize = 14.sp,
                modifier = Modifier.animateItem(),
            )
        }
    } else {
        items(
            comments,
            key = { "comment-${it.id}" },
            contentType = { "comment" },
        ) { comment ->
            Column(
                Modifier.animateItem().fillMaxWidth().padding(vertical = 6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(comment.creatorName, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.size(8.dp))
                    Text(
                        formatCreatedAt(comment.createdAt),
                        color = GlasmioTheme.colors.secondaryContent,
                        fontSize = 12.sp,
                    )
                    if (comment.score != 0) {
                        Spacer(Modifier.size(8.dp))
                        Text("${comment.score}", color = GlasmioTheme.colors.secondaryContent, fontSize = 12.sp)
                    }
                }
                Text(comment.body, fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
    if (loginName != null) {
        item(key = "comments-input", contentType = "input") {
            Row(
                Modifier.animateItem().fillMaxWidth()
                    .padding(top = 10.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    GlasmioTextField(
                        value = draft,
                        onValueChange = onDraftChange,
                        placeholder = "写评论…",
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                val text = draft.trim()
                                if (text.isNotEmpty()) {
                                    vm.postComment(post.id, text)
                                }
                            },
                        ),
                    )
                }
                GlasmioButton(onClick = {
                    val text = draft.trim()
                    if (text.isEmpty()) return@GlasmioButton
                    vm.postComment(post.id, text)
                }, size = GlasmioButtonSize.Small) { Text("发送") }
            }
        }
    }
}

/** 相似图区块：标题行 + 结果逐条 items(key, contentType)，整行可点。 */
private fun LazyListScope.similarItems(
    post: Post,
    results: List<Pair<Long, Double>>?,
    loading: Boolean,
    onLoad: () -> Unit,
    onTagSearch: (String) -> Unit,
) {
    item(key = "similar-header", contentType = "header") {
        Column {
            GlasmioDivider()
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("相似图", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                GlasmioButton(onClick = onLoad, size = GlasmioButtonSize.Small) {
                    Text(if (loading) "查询中…" else "以图搜图")
                }
            }
        }
    }
    val list = results ?: return
    if (list.isEmpty()) {
        item(key = "similar-empty", contentType = "status") {
            Text(
                "没有找到相似图",
                color = GlasmioTheme.colors.secondaryContent,
                fontSize = 14.sp,
                modifier = Modifier.animateItem().padding(top = 4.dp),
            )
        }
        return
    }
    items(
        list,
        key = { "similar-${it.first}" },
        contentType = { "similar" },
    ) { (id, score) ->
        Row(
            Modifier.animateItem().fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(
                    role = Role.Button,
                    onClickLabel = "打开帖子 #$id",
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(),
                ) { onTagSearch("id:$id") }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "#$id",
                fontSize = 16.sp,
                color = GlasmioTheme.colors.accent,
                modifier = Modifier.weight(1f),
            )
            Text(
                "相似度 ${(score * 100).toInt()}%",
                color = GlasmioTheme.colors.secondaryContent,
                fontSize = 13.sp,
            )
        }
    }
}
