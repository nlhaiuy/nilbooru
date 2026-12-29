package com.nlhaiuy.nilbooru

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.rotate
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import com.kyant.shapes.RoundedRectangle
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.PathData
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.rememberSliderState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import coil3.compose.AsyncImage
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import coil3.request.ImageRequest
import coil3.request.crossfade
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState

// Danbooru 标签分类色（浅色底可读的深色版站点色）
val TagColorGeneral = Color(0xFF0066CC)
val TagColorArtist = Color(0xFFCC0000)
val TagColorCopyright = Color(0xFFAA00AA)
val TagColorCharacter = Color(0xFF007700)
val TagColorMeta = Color(0xFFB25F00)

fun tagCategoryColor(category: Int): Color = when (category) {
    1 -> TagColorArtist
    3 -> TagColorCopyright
    4 -> TagColorCharacter
    5 -> TagColorMeta
    else -> TagColorGeneral
}

/** 视频控制条状态：播放器在页内、控制条在屏幕底栏上方，靠它共享。 */
private class VideoControls {
    var player by mutableStateOf<ExoPlayer?>(null)
    var isPlaying by mutableStateOf(false)
    var positionMs by mutableLongStateOf(0L)
    var durationMs by mutableLongStateOf(0L)
    var scrubFraction by mutableStateOf<Float?>(null)
}

/** 查看器纵向拖拽锚点：上滑详情 / 静止 / 下滑关闭。 */
private enum class ViewerDragAnchor { Detail, Resting, Close }

/**
 * 查看器：HorizontalPager 横滑同列表图。
 * 共享转场按 compare-8 接法：settled 页的 fitted 矩形节点挂 sharedElement，
 * 两端 Crop、clip 在 sharedElement 右边（缩略图端）、Telephoto clipToBounds=false
 * 让放大溢出 fitted 节点铺满全屏；控件 renderInSharedTransitionScopeOverlay 保持在飞行图片上层，animateEnterExit 进 200 延迟 60 / 退 140。
 * 缩放与翻页仲裁按 Telephoto 官方状态读法：zoomFraction 判定是否放大，
 * 放大时禁用 pager 横滑（横滑先平移图片），未放大时翻页。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ViewerScreen(
    posts: List<Post>,
    initialIndex: Int,
    loginName: String?,
    apiKey: String?,
    sharedScope: SharedTransitionScope,
    animatedScope: AnimatedVisibilityScope,
    sharedEnabled: Boolean,
    onSettledPage: (Int) -> Unit,
    onClose: () -> Unit,
    onTagSearch: (String) -> Unit,
    onNeedLogin: () -> Unit,
    showMessage: (String) -> Unit,
    tagData: TagDataController,
    backdrop: LayerBackdrop,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberIosHaptics()
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, (posts.size - 1).coerceAtLeast(0)),
        pageCount = { posts.size },
    )
    var chromeVisible by remember { mutableStateOf(true) }
    var videoMuted by remember { mutableStateOf(Prefs(context).videoMuted) }
    val videoControls = remember { VideoControls() }
    var videoFullscreen by remember { mutableStateOf(false) }
    var detailOpen by remember { mutableStateOf(false) }
    var pagerScrollEnabled by remember { mutableStateOf(true) }
    var favStates by remember { mutableStateOf<Map<Long, Boolean>>(emptyMap()) }
    var favBusy by remember { mutableStateOf(false) }
    // 「查看原图」只对当前 settled 页生效；翻页后回到 sample 档
    var originalPostId by remember { mutableStateOf<Long?>(null) }
    var originalDisplayed by remember { mutableStateOf(false) }

    val settledPost = posts.getOrNull(pagerState.settledPage)

    LaunchedEffect(pagerState.settledPage) {
        originalPostId = null
        originalDisplayed = false
        onSettledPage(pagerState.settledPage)
        if (posts.getOrNull(pagerState.settledPage)?.isVideo == true) {
            chromeVisible = true
        }
    }
    // 翻页后先恢复 pager 横滑，再由新当前页的缩放状态决定是否禁用
    LaunchedEffect(pagerState.currentPage) {
        pagerScrollEnabled = true
    }
    // 当前帖收藏状态（登录后查一次，缓存到本地 map）
    LaunchedEffect(settledPost?.id, loginName) {
        val post = settledPost ?: return@LaunchedEffect
        val user = loginName ?: return@LaunchedEffect
        if (favStates.containsKey(post.id)) return@LaunchedEffect
        val fav = try {
            withContext(Dispatchers.IO) { DanbooruApi.isFavorited(post.id, user, apiKey) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        if (fav != null) favStates = favStates + (post.id to fav)
    }

    fun setVideoFullscreen(fullscreen: Boolean) {
        val activity = context as? Activity ?: return
        videoFullscreen = fullscreen
        activity.requestedOrientation = if (fullscreen) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (fullscreen) {
            WindowCompat.setDecorFitsSystemWindows(activity.window, false)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            chromeVisible = false
        } else {
            WindowCompat.setDecorFitsSystemWindows(activity.window, true)
            controller.show(WindowInsetsCompat.Type.systemBars())
            chromeVisible = true
        }
    }

    // 离开查看器时恢复方向与系统栏
    DisposableEffect(Unit) {
        onDispose {
            val activity = context as? Activity
            if (activity != null) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                WindowCompat.setDecorFitsSystemWindows(activity.window, true)
                WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    BackHandler(enabled = detailOpen) { detailOpen = false }
    BackHandler(enabled = !detailOpen && videoFullscreen) { setVideoFullscreen(false) }
    BackHandler(enabled = !detailOpen && !videoFullscreen) { onClose() }

    fun toggleFavorite(post: Post) {
        if (loginName == null || apiKey == null) {
            onNeedLogin()
            return
        }
        if (favBusy) return
        val current = favStates[post.id] ?: false
        favBusy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (current) {
                        DanbooruApi.removeFavorite(post.id, loginName, apiKey)
                    } else {
                        DanbooruApi.addFavorite(post.id, loginName, apiKey)
                    }
                }
                favStates = favStates + (post.id to !current)
                if (!current) haptics.confirm() else haptics.tick()
                showMessage(if (!current) "已收藏" else "已取消收藏")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                haptics.reject()
                showMessage("收藏操作失败：${e.message ?: e.javaClass.simpleName}")
            } finally {
                favBusy = false
            }
        }
    }

    // iOS 26：图片全屏铺到悬浮玻璃控件下面，pager 层登记为玻璃采样源；
    // 共享转场节点/fitted 矩形/overlay 接法与时长一字不动。
    CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
    // 上滑详情/下滑关闭：官方 AnchoredDraggableState 三锚点（与弹窗同一套机制），
    // 上下都跟手，松手按位置阈值+速度投影落锚点；横向翻页由 pager 方向判定胜出；
    // 缩放/详情打开时禁用。下滑时整页随进度渐隐，露出底下网格。
    val density = LocalDensity.current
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
        Modifier.fillMaxSize().background(IosColors.groupedBackground)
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
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
        // 采样源内容内禁用玻璃控件（采样自己=递归绘制闪退）
        CompositionLocalProvider(LocalGlassBackdrop provides null) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = pagerScrollEnabled,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val post = posts[page]
            // 节点定为图片 fitted 矩形：形变边界即图片边界，不形变全屏容器
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val aspect = post.aspect
                val fittedW = minOf(maxWidth, maxHeight * aspect)
                val fittedH = fittedW / aspect
                var modifier: Modifier = Modifier
                    .align(Alignment.Center)
                    .size(fittedW, fittedH)
                if (sharedEnabled && page == pagerState.settledPage) {
                    modifier = with(sharedScope) {
                        modifier.sharedElement(
                            rememberSharedContentState("post-${post.id}"),
                            animatedVisibilityScope = animatedScope,
                            boundsTransform = { initial, target ->
                                tween(
                                    if (target.width * target.height > initial.width * initial.height) {
                                        240
                                    } else {
                                        200
                                    },
                                )
                            },
                        )
                    }
                }
                Box(modifier) {
                    when {
                        post.isVideo -> VideoPage(
                            post = post,
                            isCurrent = page == pagerState.currentPage,
                            chromeVisible = chromeVisible,
                            muted = videoMuted,
                            onMutedChange = { value ->
                                videoMuted = value
                                Prefs(context).videoMuted = value
                            },
                            onTap = { chromeVisible = !chromeVisible },
                            controls = videoControls,
                            onZoomedOutChange = { if (page == pagerState.currentPage) pagerScrollEnabled = it },
                        )
                        post.isGif -> GifPage(
                            post = post,
                            isCurrent = page == pagerState.currentPage,
                            onTap = { chromeVisible = !chromeVisible },
                            onZoomedOutChange = { if (page == pagerState.currentPage) pagerScrollEnabled = it },
                        )
                        post.isUgoira -> UgoiraPage(
                            post = post,
                            isCurrent = page == pagerState.currentPage,
                            onTap = { chromeVisible = !chromeVisible },
                            onZoomedOutChange = { if (page == pagerState.currentPage) pagerScrollEnabled = it },
                        )
                        else -> StaticPage(
                            post = post,
                            originalRequested = originalPostId == post.id,
                            onOriginalDisplayed = { displayed ->
                                if (page == pagerState.settledPage) {
                                    originalDisplayed = displayed
                                }
                            },
                            isCurrent = page == pagerState.currentPage,
                            isSettled = page == pagerState.settledPage,
                            onTap = { chromeVisible = !chromeVisible },
                            onZoomedOutChange = { if (page == pagerState.currentPage) pagerScrollEnabled = it },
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
            Column(Modifier.fillMaxSize()) {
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
                    IosIconButton(onClick = onClose) {
                        IosIcon(
                            SfChevronLeft,
                            contentDescription = "返回",
                            tint = IosColors.label,
                        )
                    }
                    Spacer(Modifier.size(12.dp))
                    Box(
                        Modifier.height(44.dp)
                            .glassCapsule(backdrop)
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        IosText(
                            (settledPost?.let { "#${it.id}" } ?: "") +
                                "  ·  ${pagerState.currentPage + 1} / ${posts.size}",
                            color = IosColors.label,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                // 视频控制条锚在屏幕底部（操作胶囊上方），不随 fitted 矩形跑到屏幕中间
                val controlPlayer = videoControls.player
                if (settledPost?.isVideo == true && controlPlayer != null) {
                    Box(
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
                            .padding(horizontal = 28.dp, vertical = 8.dp),
                    ) {
                        VideoControlBar(
                            isPlaying = videoControls.isPlaying,
                            muted = videoMuted,
                            fullscreen = videoFullscreen,
                            positionMs = videoControls.scrubFraction
                                ?.let { (it * videoControls.durationMs).toLong() }
                                ?: videoControls.positionMs,
                            durationMs = videoControls.durationMs,
                            fraction = videoControls.scrubFraction
                                ?: if (videoControls.durationMs > 0) {
                                    videoControls.positionMs.toFloat() / videoControls.durationMs
                                } else {
                                    0f
                                },
                            onPlayPause = {
                                if (controlPlayer.isPlaying) controlPlayer.pause()
                                else controlPlayer.play()
                            },
                            onMuteToggle = {
                                videoMuted = !videoMuted
                                Prefs(context).videoMuted = videoMuted
                            },
                            onFullscreenToggle = { setVideoFullscreen(!videoFullscreen) },
                            onScrub = { videoControls.scrubFraction = it },
                            onScrubEnd = { fraction ->
                                if (videoControls.durationMs > 0) {
                                    controlPlayer.seekTo(
                                        (fraction * videoControls.durationMs).toLong(),
                                    )
                                }
                                videoControls.scrubFraction = null
                            },
                        )
                    }
                }
                // 底部悬浮玻璃操作胶囊：与首页标签栏同规格（高 62、距边/底 21，实测值）
                val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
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
                        .padding(horizontal = 21.dp)
                        .padding(bottom = maxOf(21.dp, navBottom + 4.dp))
                        .height(62.dp)
                        .glassCapsule(backdrop)
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val post = settledPost
                    val isFav = post != null && favStates[post.id] == true
                    ViewerAction(
                        icon = if (isFav) SfHeart else SfHeart,
                        label = if (isFav) "已收藏" else "收藏",
                        tint = if (isFav) IosColors.red else IosColors.label,
                        onClick = { post?.let { toggleFavorite(it) } },
                    )
                    if (post != null && !post.isVideo && !post.isGif && !post.isUgoira) {
                        val alreadyOriginal = post.viewerUrl == post.originalUrl
                        val requested = originalPostId == post.id
                        ViewerAction(
                            icon = ExpandIcon,
                            label = when {
                                alreadyOriginal || (requested && originalDisplayed) -> "已加载原图"
                                requested -> "加载原图中"
                                else -> "查看原图"
                            },
                            tint = if (alreadyOriginal || requested) {
                                IosColors.secondaryLabel
                            } else {
                                IosColors.label
                            },
                            enabled = !alreadyOriginal && !requested,
                            onClick = { originalPostId = post.id },
                        )
                    }
                    ViewerAction(
                        icon = SfInfoCircle,
                        label = "详情",
                        onClick = { detailOpen = true },
                    )
                    ViewerAction(
                        icon = DownloadIcon,
                        label = "下载",
                        onClick = {
                            if (post != null) {
                                scope.launch {
                                    try {
                                        val message = withContext(Dispatchers.IO) {
                                            downloadOriginal(context, post)
                                        }
                                        showMessage(message)
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        showMessage("下载失败：${e.message ?: e.javaClass.simpleName}")
                                    }
                                }
                            }
                        },
                    )
                }
            }
        }
    }

    IosSheet(visible = detailOpen && settledPost != null, onDismiss = { detailOpen = false }) {
        settledPost?.let { post ->
            DetailContent(
                post = post,
                tagData = tagData,
                loginName = loginName,
                apiKey = apiKey,
                showMessage = showMessage,
                onTagSearch = { tag ->
                    detailOpen = false
                    onTagSearch(tag)
                },
                onCopyLink = {
                    copyToClipboard(context, post.pageUrl)
                    showMessage("已复制原帖链接")
                },
            )
        }
    }
    }
}

@Composable
private fun ViewerAction(
    icon: ImageVector,
    label: String,
    tint: Color = IosColors.label,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedRectangle(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        IosIcon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(24.dp))
        IosText(label, color = tint, fontSize = 10.sp)
    }
}

/**
 * SF Symbols 风格描边图标（material-icons-core 无 expand/download，
 * 字符字形 ⤢/⬇ 大小粗细与其它图标不一致，改矢量描边统一 24dp）。
 */
private val ExpandIcon: ImageVector = ImageVector.Builder(
    name = "Expand", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24f, viewportHeight = 24f,
).addPath(
    pathData = PathData {
        moveTo(9f, 4f); horizontalLineTo(4f); verticalLineTo(9f)
        moveTo(4f, 4f); lineTo(10f, 10f)
        moveTo(15f, 20f); horizontalLineTo(20f); verticalLineTo(15f)
        moveTo(20f, 20f); lineTo(14f, 14f)
    },
    fill = null, stroke = SolidColor(Color.Black),
    strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
).build()

private val DownloadIcon: ImageVector = ImageVector.Builder(
    name = "Download", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24f, viewportHeight = 24f,
).addPath(
    pathData = PathData {
        moveTo(12f, 3f); verticalLineTo(15f)
        moveTo(7f, 10f); lineTo(12f, 15f); lineTo(17f, 10f)
        moveTo(5f, 17f); verticalLineTo(20f); horizontalLineTo(19f); verticalLineTo(17f)
    },
    fill = null, stroke = SolidColor(Color.Black),
    strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
).build()

/**
 * 静态图：默认 sample 档（无 sample 退 original）；
 * 点「查看原图」后当前页切 original，Telephoto 子采样。
 * 占位用网格同图 sample（同缓存键），就绪后撤掉。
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
    LaunchedEffect(zoomedOut, isCurrent) {
        if (isCurrent) onZoomedOutChange(zoomedOut)
    }
    // 离开 settled 页后重置缩放，下次回到这页不恢复旧缩放（Telephoto 官方 recipe）
    LaunchedEffect(isSettled) {
        if (!isSettled) zoomableState.resetZoom(animationSpec = SnapSpec())
    }

    val url = if (originalRequested) post.originalUrl else post.viewerUrl
    LaunchedEffect(imageState.isImageDisplayed, originalRequested) {
        if (originalRequested) onOriginalDisplayed(imageState.isImageDisplayed)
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
    val context = LocalContext.current
    Box(Modifier.fillMaxSize()) {
        if (!imageState.isImageDisplayed) {
            post.gridUrl?.let { thumb ->
                // 占位直接用网格已解码的同一张图（同缓存键、无交叉淡化），
                // 转场首帧就有图，不闪底色。
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(thumb)
                        .memoryCacheKey("post-${post.id}-viewer-placeholder")
                        .placeholderMemoryCacheKey("post-${post.id}-grid")
                        .crossfade(false)
                        .build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (url != null) {
            ZoomableAsyncImage(
                model = ImageRequest.Builder(context)
                    .data(url)
                    .placeholderMemoryCacheKey("post-${post.id}-grid")
                    .crossfade(false)
                    .build(),
                contentDescription = null,
                state = imageState,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                clipToBounds = false,
                onClick = { onTap() },
            )
        } else {
            Box(
                Modifier.fillMaxSize().clickable { onTap() },
                contentAlignment = Alignment.Center,
            ) {
                IosText("原图不可用（可能已删除或被封禁）", color = IosColors.secondaryLabel, fontSize = 14.sp)
            }
        }
        if (showLoading) {
            IosProgress(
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
    LaunchedEffect(isCurrent) {
        if (isCurrent) onZoomedOutChange(true)
    }
    Box(Modifier.fillMaxSize().clickable { onTap() }) {
        post.gridUrl?.let { placeholder ->
            AsyncImage(
                model = placeholder,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        post.originalUrl?.let { gif ->
            AsyncImage(
                model = gif,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun UgoiraPage(
    post: Post,
    isCurrent: Boolean,
    onTap: () -> Unit,
    onZoomedOutChange: (Boolean) -> Unit,
) {
    LaunchedEffect(isCurrent) {
        if (isCurrent) onZoomedOutChange(true)
    }
    Box(Modifier.fillMaxSize().clickable { onTap() }) {
        val image = post.gridUrl
        if (image != null) {
            AsyncImage(
                model = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 110.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.Black.copy(alpha = 0.45f))
                .border(0.5.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(50))
                .padding(horizontal = 14.dp, vertical = 7.dp),
        ) {
            IosText("ugoira 动图（zip）暂不支持播放，显示静态样本", color = Color.White, fontSize = 13.sp)
        }
    }
}

/**
 * 视频：Media3 ExoPlayer + 官方 Compose PlayerSurface（TextureView）。
 * 只给当前页建播放器，循环播放，离页释放；点画面显隐栏，控制条管播放/进度/静音。
 * 海报兜底首帧并承担打开转场，返回时视频本身缩回缩略图。
 */
@OptIn(UnstableApi::class)
@Composable
private fun VideoPage(
    post: Post,
    isCurrent: Boolean,
    chromeVisible: Boolean,
    muted: Boolean,
    onMutedChange: (Boolean) -> Unit,
    onTap: () -> Unit,
    controls: VideoControls,
    onZoomedOutChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    var error by remember(post.id) { mutableStateOf<String?>(null) }
    var isPlaying by remember(post.id) { mutableStateOf(false) }
    var firstFrameRendered by remember(post.id, isCurrent) { mutableStateOf(false) }
    var buffering by remember(post.id) { mutableStateOf(false) }
    var showBuffering by remember(post.id) { mutableStateOf(false) }
    var positionMs by remember(post.id) { mutableLongStateOf(0L) }
    var durationMs by remember(post.id) { mutableLongStateOf(0L) }

    LaunchedEffect(isCurrent) {
        if (isCurrent) onZoomedOutChange(true)
    }

    val player = remember(post.id, isCurrent) {
        val url = post.originalUrl
        if (!isCurrent || url == null) {
            null
        } else {
            ExoPlayer.Builder(context)
                .setMediaSourceFactory(
                    DefaultMediaSourceFactory(context)
                        .setDataSourceFactory(
                            DefaultHttpDataSource.Factory().setUserAgent(USER_AGENT),
                        ),
                )
                .build()
                .apply {
                    volume = if (muted) 0f else 1f
                    repeatMode = Player.REPEAT_MODE_ONE
                    setMediaItem(MediaItem.fromUri(url))
                    prepare()
                    playWhenReady = true
                }
        }
    }
    DisposableEffect(player) {
        if (player == null) {
            onDispose { }
        } else {
            val listener = object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    buffering = playbackState == Player.STATE_BUFFERING
                }

                override fun onRenderedFirstFrame() {
                    firstFrameRendered = true
                }

                override fun onPlayerError(e: PlaybackException) {
                    error = "视频播放失败：${e.errorCodeName}"
                }
            }
            player.addListener(listener)
            onDispose {
                player.removeListener(listener)
                player.release()
            }
        }
    }

    LaunchedEffect(player, muted) {
        player?.volume = if (muted) 0f else 1f
    }
    // 缓冲指示：等满 200ms 还没好才显示（与原图加载同一阈值）
    LaunchedEffect(buffering) {
        if (buffering) {
            delay(200)
            showBuffering = true
        } else {
            showBuffering = false
        }
    }
    LaunchedEffect(player) {
        while (player != null) {
            if (controls.scrubFraction == null) {
                positionMs = player.currentPosition.coerceAtLeast(0L)
                durationMs = player.duration.takeIf { it > 0 } ?: 0L
            }
            delay(250)
        }
    }
    // 同步到屏幕级控制条（只当前页写，离页清掉）
    LaunchedEffect(player, isPlaying, positionMs, durationMs, isCurrent) {
        if (isCurrent) {
            controls.player = player
            controls.isPlaying = isPlaying
            controls.positionMs = positionMs
            controls.durationMs = durationMs
        } else if (controls.player === player) {
            controls.player = null
        }
    }
    DisposableEffect(player) {
        onDispose {
            if (controls.player === player) controls.player = null
        }
    }

    DisposableEffect(player) {
        val window = (context as? Activity)?.window
        if (player != null) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    Box(Modifier.fillMaxSize()) {
        if (player != null) {
            // TextureView 走正常绘制管线，共享转场形变/裁剪/透明度都作用得到，
            // 返回时正在播的视频缩回缩略图；SurfaceView 是独立硬件层，做不到。
            PlayerSurface(
                player = player,
                modifier = Modifier.fillMaxSize(),
                surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
            )
        }
        // 海报盖在上层兜底首帧：网格同缓存键、无交叉淡化，转场飞行不断；
        // 首帧渲染后淡出。播放器飞行期间已在预加载。
        AnimatedVisibility(
            visible = !firstFrameRendered,
            exit = fadeOut(tween(150)),
        ) {
            post.gridUrl?.let { poster ->
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(poster)
                        .memoryCacheKey("post-${post.id}-viewer-placeholder")
                        .placeholderMemoryCacheKey("post-${post.id}-grid")
                        .crossfade(false)
                        .build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (player != null) {
            // 点按画面显隐栏，与静态图一致；暂停走控制条/中央按钮
            Box(Modifier.fillMaxSize().clickable { onTap() })
            if (showBuffering && firstFrameRendered) {
                IosProgress(
                    modifier = Modifier.align(Alignment.Center).size(28.dp),
                    color = Color.White,
                )
            } else if (!isPlaying && firstFrameRendered && error == null) {
                // 暂停态中央播放按钮，栏隐藏时也可见
                Box(
                    Modifier.align(Alignment.Center).size(56.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.35f))
                        .border(0.5.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(50))
                        .clickable { player.play() },
                    contentAlignment = Alignment.Center,
                ) {
                    PlayGlyph(Modifier.size(28.dp))
                }
            }
        }
        error?.let { message ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                IosText(message, color = IosColors.red, fontSize = 14.sp)
            }
        }
        if (post.originalUrl == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                IosText("视频不可用（可能已删除或被封禁）", color = IosColors.secondaryLabel, fontSize = 14.sp)
            }
        }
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
    val backdrop = LocalGlassBackdrop.current
    Row(
        Modifier.fillMaxWidth()
            // iOS 26 底部工具栏胶囊高 48（实测值）
            .height(48.dp)
            .then(
                if (backdrop != null) {
                    Modifier.glassCapsule(
                        backdrop,
                        surfaceColor = Color.Black.copy(alpha = 0.35f),
                    )
                } else {
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xB3000000))
                },
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable { onPlayPause() },
            contentAlignment = Alignment.Center,
        ) {
            if (isPlaying) PauseGlyph(Modifier.size(22.dp)) else PlayGlyph(Modifier.size(22.dp))
        }
        IosText(formatVideoTime(positionMs), color = Color.White, fontSize = 12.sp)
        VideoScrubber(
            fraction = fraction.coerceIn(0f, 1f),
            onScrub = onScrub,
            onScrubEnd = onScrubEnd,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        IosText(formatVideoTime(durationMs), color = Color.White, fontSize = 12.sp)
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable { onMuteToggle() },
            contentAlignment = Alignment.Center,
        ) {
            SpeakerGlyph(muted = muted, modifier = Modifier.size(22.dp))
        }
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable { onFullscreenToggle() },
            contentAlignment = Alignment.Center,
        ) {
            FullscreenGlyph(fullscreen = fullscreen, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun FullscreenGlyph(fullscreen: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val stroke = size.width * 0.09f
        val inset = size.width * 0.18f
        val arm = size.width * 0.22f
        val corners = listOf(
            Offset(inset, inset) to (1f to 1f),
            Offset(size.width - inset, inset) to (-1f to 1f),
            Offset(inset, size.height - inset) to (1f to -1f),
            Offset(size.width - inset, size.height - inset) to (-1f to -1f),
        )
        // 进入全屏：四角向外张；退出：四角向内收
        for ((corner, dir) in corners) {
            val sign = if (fullscreen) -1f else 1f
            drawLine(
                Color.White, corner,
                Offset(corner.x + dir.first * arm * sign, corner.y), strokeWidth = stroke,
            )
            drawLine(
                Color.White, corner,
                Offset(corner.x, corner.y + dir.second * arm * sign), strokeWidth = stroke,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoScrubber(
    fraction: Float,
    onScrub: (Float) -> Unit,
    onScrubEnd: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val sliderState = rememberSliderState(fraction)
    // 播放进度推进时跟随外部值；用户按住拖动时不抢
    LaunchedEffect(fraction, pressed) {
        if (!pressed) sliderState.value = fraction
    }
    Slider(
        state = sliderState,
        onValueChange = { value ->
            sliderState.value = value
            onScrub(value)
        },
        onValueChangeFinished = { onScrubEnd(sliderState.value) },
        modifier = modifier.height(28.dp),
        interactionSource = interactionSource,
        thumb = {
            Box(
                Modifier.size(12.dp).clip(RoundedCornerShape(6.dp))
                    .background(Color.White),
            )
        },
        track = { state ->
            Box(
                Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                    .background(Color(0x59FFFFFF)),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    Modifier.fillMaxWidth(state.value.coerceIn(0f, 1f))
                        .height(4.dp).clip(RoundedCornerShape(2.dp))
                        .background(Color.White),
                )
            }
        },
    )
}

@Composable
private fun PlayGlyph(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val path = Path().apply {
            moveTo(size.width * 0.32f, size.height * 0.22f)
            lineTo(size.width * 0.78f, size.height * 0.5f)
            lineTo(size.width * 0.32f, size.height * 0.78f)
            close()
        }
        drawPath(path, Color.White)
    }
}

@Composable
private fun PauseGlyph(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val barW = size.width * 0.16f
        drawRect(Color.White, Offset(size.width * 0.28f, size.height * 0.24f),
            androidx.compose.ui.geometry.Size(barW, size.height * 0.52f))
        drawRect(Color.White, Offset(size.width * 0.56f, size.height * 0.24f),
            androidx.compose.ui.geometry.Size(barW, size.height * 0.52f))
    }
}

@Composable
private fun SpeakerGlyph(muted: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val path = Path().apply {
            moveTo(size.width * 0.14f, size.height * 0.4f)
            lineTo(size.width * 0.34f, size.height * 0.4f)
            lineTo(size.width * 0.58f, size.height * 0.22f)
            lineTo(size.width * 0.58f, size.height * 0.78f)
            lineTo(size.width * 0.34f, size.height * 0.6f)
            lineTo(size.width * 0.14f, size.height * 0.6f)
            close()
        }
        drawPath(path, Color.White)
        if (muted) {
            drawLine(Color.White, Offset(size.width * 0.66f, size.height * 0.38f),
                Offset(size.width * 0.88f, size.height * 0.62f), strokeWidth = size.width * 0.09f)
            drawLine(Color.White, Offset(size.width * 0.88f, size.height * 0.38f),
                Offset(size.width * 0.66f, size.height * 0.62f), strokeWidth = size.width * 0.09f)
        } else {
            drawArc(Color.White, startAngle = -50f, sweepAngle = 100f, useCenter = false,
                topLeft = Offset(size.width * 0.52f, size.height * 0.3f),
                size = androidx.compose.ui.geometry.Size(size.width * 0.36f, size.height * 0.4f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = size.width * 0.09f))
        }
    }
}

private fun formatVideoTime(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailContent(
    post: Post,
    tagData: TagDataController,
    loginName: String?,
    apiKey: String?,
    showMessage: (String) -> Unit,
    onTagSearch: (String) -> Unit,
    onCopyLink: () -> Unit,
) {
    val context = LocalContext.current
    var tagInfos by remember(post.id) { mutableStateOf<Map<String, TagInfo>>(emptyMap()) }
    var selectedTag by remember(post.id) { mutableStateOf<String?>(null) }
    var selectedInfo by remember(post.id) { mutableStateOf<TagInfo?>(null) }
    LaunchedEffect(post.id, tagData.readyVersion) {
        tagInfos = withContext(Dispatchers.IO) {
            tagData.lookup(
                post.artistTags + post.copyrightTags + post.characterTags +
                    post.generalTags + post.metaTags,
            )
        }
    }
    LaunchedEffect(selectedTag, tagData.readyVersion) {
        val tag = selectedTag
        selectedInfo = if (tag == null) {
            null
        } else {
            withContext(Dispatchers.IO) { tagData.info(tag) }
        }
    }
    Box {
    Column(
        Modifier.fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 36.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IosText("#${post.id}", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            if (post.isDeleted || post.isBanned) {
                Spacer(Modifier.size(10.dp))
                IosText(
                    if (post.isBanned) "已封禁" else "已删除",
                    color = IosColors.red,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Spacer(Modifier.size(6.dp))
        val ratingName = when (post.rating) {
            "g" -> "全年龄"
            "s" -> "敏感"
            "q" -> "暧昧"
            "e" -> "露骨"
            else -> post.rating
        }
        IosText(
            "分数 ${post.score} · 收藏 ${post.favCount} · " +
                "${post.width} × ${post.height} · $ratingName · ${formatBytes(post.fileSize)}",
            color = IosColors.secondaryLabel,
            fontSize = 14.sp,
        )
        Spacer(Modifier.size(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IosText(
                formatCreatedAt(post.createdAt),
                color = IosColors.tertiaryLabel,
                fontSize = 13.sp,
            )
            val parentId = post.parentId
            if (parentId != null) {
                Spacer(Modifier.size(12.dp))
                IosText(
                    "父帖 #$parentId",
                    color = IosColors.blue,
                    fontSize = 13.sp,
                    modifier = Modifier.clickable { onTagSearch("id:$parentId") },
                )
            }
            if (post.hasChildren) {
                Spacer(Modifier.size(12.dp))
                IosText(
                    "子帖",
                    color = IosColors.blue,
                    fontSize = 13.sp,
                    modifier = Modifier.clickable { onTagSearch("parent:${post.id}") },
                )
            }
        }

        val groups = listOf(
            Triple("画师", post.artistTags, TagColorArtist),
            Triple("作品", post.copyrightTags, TagColorCopyright),
            Triple("角色", post.characterTags, TagColorCharacter),
            Triple("普通", post.generalTags, TagColorGeneral),
            Triple("元标签", post.metaTags, TagColorMeta),
        )
        for ((label, tags, color) in groups) {
            if (tags.isEmpty()) continue
            IosText(
                label,
                color = color,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (tag in tags) {
                    val zh = tagInfos[tag]?.zh?.takeIf { it.isNotBlank() && it != tag }
                    Box(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(color.copy(alpha = 0.12f))
                            .clickable { selectedTag = tag }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        // 单行 chip：中文优先，原名在标签信息里看
                        IosText(zh ?: tag, color = color, fontSize = 13.sp)
                    }
                }
            }
        }

        Spacer(Modifier.size(20.dp))
        IosDivider()
        FavoriteGroupSection(post, loginName, apiKey, showMessage)
        PoolSection(post, onTagSearch)
        IosDivider()
        CommentSection(post, loginName, apiKey, showMessage)
        IosDivider()
        SimilarSection(post, loginName, apiKey, showMessage, onTagSearch)
        IosDivider()

        Spacer(Modifier.size(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IosTextButton("原帖链接", onClick = { openUrl(context, post.pageUrl) })
            val source = post.source
            if (source != null && source.startsWith("http")) {
                IosTextButton("来源链接", onClick = { openUrl(context, source) })
            }
            IosTextButton("复制链接", onClick = onCopyLink)
        }
        if (post.source != null && !post.source.startsWith("http")) {
            InfoRow("来源", post.source)
        }
    }
    IosSheet(visible = selectedTag != null, onDismiss = { selectedTag = null }) {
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
                    copyToClipboard(context, tag)
                    selectedTag = null
                },
            )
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
    Column(
        Modifier.fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 36.dp),
    ) {
        IosText(info?.zh?.takeIf { it.isNotBlank() } ?: tag, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        if (info != null && info.zh != tag) {
            Spacer(Modifier.size(4.dp))
            IosText(tag, color = IosColors.secondaryLabel, fontSize = 14.sp)
        }
        Spacer(Modifier.size(12.dp))
        if (info == null) {
            IosText(
                "中文数据里没有这条标签（未下载或未收录）。",
                color = IosColors.secondaryLabel,
                fontSize = 14.sp,
            )
        } else {
            InfoRow("分类", tagCategoryName(info.category))
            InfoRow("图数", formatCount(info.count))
            if (info.notes.isNotBlank()) {
                Spacer(Modifier.size(8.dp))
                IosText("注释", color = IosColors.secondaryLabel, fontSize = 14.sp)
                Spacer(Modifier.size(4.dp))
                IosText(info.notes, fontSize = 15.sp)
            }
            if (info.aliases.isNotEmpty()) {
                Spacer(Modifier.size(12.dp))
                IosText("别名", color = IosColors.secondaryLabel, fontSize = 14.sp)
                Spacer(Modifier.size(4.dp))
                IosText(info.aliases.joinToString("、"), fontSize = 14.sp)
            }
        }
        Spacer(Modifier.size(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IosButton("搜索此标签", onClick = onSearch)
            IosTextButton("复制原名", onClick = onCopy)
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        IosText(label, color = IosColors.secondaryLabel, fontSize = 14.sp, modifier = Modifier.size(width = 84.dp, height = 20.dp))
        IosText(value, fontSize = 14.sp)
    }
}

fun formatBytes(bytes: Long): String = when {
    bytes <= 0 -> "未知"
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    else -> "%.2f MB".format(bytes / (1024.0 * 1024.0))
}

fun formatCreatedAt(raw: String): String {
    // 2026-12-29T01:23:45.678+09:00 -> 2026-12-29 01:23
    if (raw.length < 16) return raw
    return raw.substring(0, 10) + " " + raw.substring(11, 16)
}

fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}


fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("danbooru post", text))
}

private fun mimeType(ext: String): String = when (ext) {
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "gif" -> "image/gif"
    "webp" -> "image/webp"
    "avif" -> "image/avif"
    "mp4" -> "video/mp4"
    "webm" -> "video/webm"
    "zip" -> "application/zip"
    else -> "application/octet-stream"
}

/**
 * 下载原文件到相册（图片 Pictures/nilbooru、视频 Movies/nilbooru、
 * ugoira zip 到 Download/nilbooru）。Android 10+ 走 MediaStore 无需权限；
 * 失败抛异常由调用方显示，不吞。
 */
fun downloadOriginal(context: Context, post: Post): String {
    val url = post.originalUrl ?: throw DanbooruException("原图不可用，无法下载")
    val fileName = "danbooru_${post.id}.${post.fileExt.ifBlank { "jpg" }}"
    val resolver = context.contentResolver
    val isQ = Build.VERSION.SDK_INT >= 29
    val collection: Uri
    val relativePath: String
    when {
        post.isVideo -> {
            collection = if (isQ) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
            relativePath = "Movies/nilbooru"
        }
        post.isUgoira -> {
            collection = if (isQ) {
                MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Files.getContentUri("external")
            }
            relativePath = "Download/nilbooru"
        }
        else -> {
            collection = if (isQ) {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            relativePath = "Pictures/nilbooru"
        }
    }
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
        put(MediaStore.MediaColumns.MIME_TYPE, mimeType(post.fileExt))
        if (isQ) {
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
    }
    val uri = resolver.insert(collection, values)
        ?: throw DanbooruException("无法在相册创建文件")
    try {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.connectTimeout = 15_000
            conn.readTimeout = 60_000
            if (conn.responseCode !in 200..299) {
                throw DanbooruException("下载失败（HTTP ${conn.responseCode}）")
            }
            val out = resolver.openOutputStream(uri)
                ?: throw DanbooruException("无法打开相册文件写入")
            conn.inputStream.use { input ->
                out.use { output -> input.copyTo(output) }
            }
        } finally {
            conn.disconnect()
        }
        if (isQ) {
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
    } catch (e: Exception) {
        runCatching { resolver.delete(uri, null, null) }
        throw e
    }
    return "已保存到 $relativePath/$fileName"
}

/**
 * 详情折叠行（iOS disclosure 式）：标题 + 右侧值 + 箭头，
 * 展开内容在行下方动画展开。分组/评论共用。
 */
@Composable
private fun DetailDisclosureRow(
    title: String,
    value: String?,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        label = "disclosureChevron",
    )
    Row(
        Modifier.fillMaxWidth().clickable { onToggle() }.padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IosText(
            title,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        if (value != null) {
            IosText(value, color = IosColors.secondaryLabel, fontSize = 14.sp)
            Spacer(Modifier.size(6.dp))
        }
        IosIcon(
            SfChevronRight,
            contentDescription = if (expanded) "收起$title" else "展开$title",
            modifier = Modifier.size(16.dp).rotate(rotation),
            tint = IosColors.tertiaryLabel,
        )
    }
}

@Composable
private fun FavoriteGroupSection(
    post: Post,
    loginName: String?,
    apiKey: String?,
    showMessage: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var expanded by remember(post.id) { mutableStateOf(false) }
    var groups by remember(post.id) { mutableStateOf<List<FavoriteGroup>>(emptyList()) }
    var loaded by remember(post.id) { mutableStateOf(false) }
    var loadFailed by remember(post.id) { mutableStateOf(false) }
    var reloadKey by remember(post.id) { mutableStateOf(0) }
    var newName by remember(post.id) { mutableStateOf("") }
    // 展开才加载分组，打开详情不发这个请求
    LaunchedEffect(expanded, loginName, reloadKey) {
        if (!expanded || loginName == null || (loaded && reloadKey == 0)) return@LaunchedEffect
        loadFailed = false
        try {
            groups = withContext(Dispatchers.IO) {
                DanbooruApi.fetchFavoriteGroups(loginName)
            }
            loaded = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadFailed = true
        }
    }
    val joinedCount = groups.count { post.id in it.postIds }
    DetailDisclosureRow(
        title = "收藏分组",
        value = when {
            loginName == null || apiKey == null -> "未登录"
            loaded && joinedCount > 0 -> "已加入 $joinedCount 个"
            else -> null
        },
        expanded = expanded,
        onToggle = { expanded = !expanded },
    )
    AnimatedVisibility(
        visible = expanded,
        enter = expandVertically(),
        exit = shrinkVertically(),
    ) {
        Column(Modifier.padding(bottom = 14.dp)) {
            if (loginName == null || apiKey == null) {
                IosText("登录后可加入收藏分组", color = IosColors.secondaryLabel, fontSize = 14.sp)
                return@Column
            }
            if (loadFailed) {
                IosText(
                    "加载失败，点按重试",
                    color = IosColors.red,
                    fontSize = 14.sp,
                    modifier = Modifier.clickable { reloadKey++ },
                )
                return@Column
            }
            if (!loaded) {
                IosText("加载中…", color = IosColors.secondaryLabel, fontSize = 14.sp)
            } else if (groups.isEmpty()) {
                IosText("暂无分组，在下面新建", color = IosColors.secondaryLabel, fontSize = 14.sp)
            } else {
                for (group in groups) {
                    val joined = post.id in group.postIds
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IosText(group.name, fontSize = 16.sp, maxLines = 1, modifier = Modifier.weight(1f))
                        IosText("${group.postCount} 张", color = IosColors.secondaryLabel, fontSize = 13.sp)
                        Spacer(Modifier.size(8.dp))
                        IosTextButton(if (joined) "已加入 · 移出" else "加入", onClick = {
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) {
                                        if (joined) {
                                            DanbooruApi.removePostFromFavoriteGroup(group.id, post.id, loginName, apiKey)
                                        } else {
                                            DanbooruApi.addPostToFavoriteGroup(group.id, post.id, loginName, apiKey)
                                        }
                                    }
                                    groups = groups.map {
                                        if (it.id == group.id) {
                                            it.copy(
                                                postIds = if (joined) it.postIds - post.id else it.postIds + post.id,
                                                postCount = it.postCount + if (joined) -1 else 1,
                                            )
                                        } else it
                                    }
                                    showMessage(if (joined) "已移出分组「${group.name}」" else "已加入分组「${group.name}」")
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    showMessage("操作失败：${e.message ?: e.javaClass.simpleName}")
                                }
                            }
                        })
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.foundation.text.BasicTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = IosColors.label, fontSize = 16.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(IosColors.blue),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (newName.isEmpty()) {
                            IosText("新建分组名", color = IosColors.tertiaryLabel, fontSize = 16.sp)
                        }
                        inner()
                    },
                )
                IosTextButton("新建并加入", onClick = {
                    val name = newName.trim()
                    if (name.isEmpty()) return@IosTextButton
                    scope.launch {
                        try {
                            val existing = groups.firstOrNull { it.name.equals(name, ignoreCase = true) }
                            val group = withContext(Dispatchers.IO) {
                                val target = existing ?: DanbooruApi.createFavoriteGroup(name, loginName, apiKey)
                                if (post.id !in target.postIds) {
                                    DanbooruApi.addPostToFavoriteGroup(target.id, post.id, loginName, apiKey)
                                }
                                target
                            }
                            groups = if (existing == null) {
                                groups + group.copy(postIds = listOf(post.id), postCount = 1)
                            } else {
                                groups.map {
                                    if (it.id == group.id && post.id !in it.postIds) {
                                        it.copy(postIds = it.postIds + post.id, postCount = it.postCount + 1)
                                    } else it
                                }
                            }
                            newName = ""
                            showMessage("已新建分组「$name」并加入")
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            showMessage("新建失败：${e.message ?: e.javaClass.simpleName}")
                        }
                    }
                })
            }
        }
    }
}

@Composable
private fun PoolSection(post: Post, onTagSearch: (String) -> Unit) {
    var pools by remember(post.id) { mutableStateOf<List<Pool>>(emptyList()) }
    var loaded by remember(post.id) { mutableStateOf(false) }
    LaunchedEffect(post.id) {
        pools = withContext(Dispatchers.IO) {
            runCatching { DanbooruApi.fetchPools(post.poolIds) }.getOrDefault(emptyList())
        }
        loaded = true
    }
    if (!loaded || pools.isEmpty()) return
    IosDivider()
    IosText(
        "所属图集",
        fontSize = 17.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 13.dp, bottom = 4.dp),
    )
    for (pool in pools) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IosText(
                pool.name.replace('_', ' '),
                fontSize = 16.sp,
                color = IosColors.blue,
                maxLines = 1,
                modifier = Modifier.weight(1f).clickable { onTagSearch("pool:${pool.id}") },
            )
            IosText("${pool.postCount} 张", color = IosColors.secondaryLabel, fontSize = 13.sp)
        }
    }
    Spacer(Modifier.size(10.dp))
}

@Composable
private fun CommentSection(
    post: Post,
    loginName: String?,
    apiKey: String?,
    showMessage: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var expanded by remember(post.id) { mutableStateOf(false) }
    var comments by remember(post.id) { mutableStateOf<List<PostComment>>(emptyList()) }
    var loaded by remember(post.id) { mutableStateOf(false) }
    var loadFailed by remember(post.id) { mutableStateOf(false) }
    var draft by remember(post.id) { mutableStateOf("") }
    var refreshKey by remember(post.id) { mutableStateOf(0) }
    // 展开才加载评论，打开详情不发这个请求
    LaunchedEffect(expanded, post.id, refreshKey) {
        if (!expanded) return@LaunchedEffect
        loadFailed = false
        try {
            comments = withContext(Dispatchers.IO) {
                DanbooruApi.fetchComments(post.id)
            }
            loaded = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadFailed = true
        }
    }
    DetailDisclosureRow(
        title = "评论",
        value = if (loaded) "${comments.size} 条" else null,
        expanded = expanded,
        onToggle = { expanded = !expanded },
    )
    AnimatedVisibility(
        visible = expanded,
        enter = expandVertically(),
        exit = shrinkVertically(),
    ) {
        Column(Modifier.padding(bottom = 14.dp)) {
            if (loadFailed) {
                IosText(
                    "加载失败，点按重试",
                    color = IosColors.red,
                    fontSize = 14.sp,
                    modifier = Modifier.clickable { refreshKey++ },
                )
            } else if (!loaded) {
                IosText("加载中…", color = IosColors.secondaryLabel, fontSize = 14.sp)
            } else if (comments.isEmpty()) {
                IosText("暂无评论", color = IosColors.secondaryLabel, fontSize = 14.sp)
            } else {
                for (comment in comments) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IosText(comment.creatorName, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.size(8.dp))
                            IosText(
                                formatCreatedAt(comment.createdAt),
                                color = IosColors.secondaryLabel,
                                fontSize = 12.sp,
                            )
                            if (comment.score != 0) {
                                Spacer(Modifier.size(8.dp))
                                IosText("${comment.score}", color = IosColors.secondaryLabel, fontSize = 12.sp)
                            }
                        }
                        IosText(comment.body, fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
            if (loginName != null && apiKey != null) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.foundation.text.BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        textStyle = androidx.compose.ui.text.TextStyle(color = IosColors.label, fontSize = 16.sp),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(IosColors.blue),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            if (draft.isEmpty()) {
                                IosText("写评论…", color = IosColors.tertiaryLabel, fontSize = 16.sp)
                            }
                            inner()
                        },
                    )
                    IosTextButton("发送", onClick = {
                        val text = draft.trim()
                        if (text.isEmpty()) return@IosTextButton
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    DanbooruApi.postComment(post.id, text, loginName, apiKey)
                                }
                                draft = ""
                                refreshKey++
                                showMessage("评论已发送")
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                showMessage("发送失败：${e.message ?: e.javaClass.simpleName}")
                            }
                        }
                    })
                }
            }
        }
    }
}

@Composable
private fun SimilarSection(
    post: Post,
    loginName: String?,
    apiKey: String?,
    showMessage: (String) -> Unit,
    onTagSearch: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var results by remember(post.id) { mutableStateOf<List<Pair<Long, Double>>?>(null) }
    var loading by remember(post.id) { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IosText("相似图", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        IosTextButton(if (loading) "查询中…" else "以图搜图", onClick = {
            if (loginName == null || apiKey == null) {
                showMessage("登录后可使用以图搜图")
                return@IosTextButton
            }
            loading = true
            scope.launch {
                try {
                    results = withContext(Dispatchers.IO) {
                        DanbooruApi.fetchSimilarPosts(post.id, loginName, apiKey)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    showMessage("查询失败：${e.message ?: e.javaClass.simpleName}")
                } finally {
                    loading = false
                }
            }
        })
    }
    val list = results
    if (list != null) {
        Spacer(Modifier.size(4.dp))
        if (list.isEmpty()) {
            IosText("没有找到相似图", color = IosColors.secondaryLabel, fontSize = 14.sp)
        } else {
            for ((id, score) in list) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IosText(
                        "#$id",
                        fontSize = 16.sp,
                        color = IosColors.blue,
                        modifier = Modifier.weight(1f).clickable { onTagSearch("id:$id") },
                    )
                    IosText(
                        "相似度 ${(score * 100).toInt()}%",
                        color = IosColors.secondaryLabel,
                        fontSize = 13.sp,
                    )
                }
            }
        }
    }
}
