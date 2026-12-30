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
import androidx.compose.material3.Text
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.render.backdrops.emptyBackdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioBottomSheet
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioSlider
import io.github.neoruaa.glasmio.ui.GlasmioTextField
import io.github.neoruaa.glasmio.scaffold.GlasmioProgressIndicator
import coil3.compose.AsyncImage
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
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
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
        Box(Modifier.fillMaxSize()) {
        // 采样源内容内禁用玻璃控件（采样自己=递归绘制闪退）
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
                    GlasmioIconButton(onClick = onClose, backdrop = emptyBackdrop()) {
                        SfIcon("chevron.left", contentDescription = "返回", tint = Color.White)
                    }
                    Spacer(Modifier.size(12.dp))
                    GlassSurface(
                        modifier = Modifier.height(44.dp),
                        backdrop = emptyBackdrop(),
                        shape = RoundedCornerShape(50),
                    ) {
                        Box(
                            Modifier.fillMaxSize().padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                (settledPost?.let { "#${it.id}" } ?: "") +
                                    "  ·  ${pagerState.currentPage + 1} / ${posts.size}",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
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
                                (context as? android.app.Activity)
                                    ?.let { DownloadNotify.requestPermission(it) }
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

    GlasmioBottomSheet(
        visible = detailOpen && settledPost != null,
        onDismissRequest = { detailOpen = false },
        skipPartiallyExpanded = true,
        title = "详情",
    ) {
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

@Composable
private fun ViewerAction(
    icon: String,
    label: String,
    tint: Color = GlasmioTheme.colors.content,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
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
            Text("ugoira 动图（zip）暂不支持播放，显示静态样本", color = Color.White, fontSize = 13.sp)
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
                GlasmioProgressIndicator(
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
                    SfIcon("play.fill", contentDescription = "播放", tint = Color.White, size = 28.dp)
                }
            }
        }
        error?.let { message ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(message, color = GlasmioTheme.colors.destructive, fontSize = 14.sp)
            }
        }
        if (post.originalUrl == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("视频不可用（可能已删除或被封禁）", color = GlasmioTheme.colors.secondaryContent, fontSize = 14.sp)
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
    Row(
        Modifier.fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.45f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable { onPlayPause() },
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(
                if (isPlaying) "pause.fill" else "play.fill",
                contentDescription = if (isPlaying) "暂停" else "播放",
                tint = Color.White,
                size = 22.dp,
            )
        }
        Text(formatVideoTime(positionMs), color = Color.White, fontSize = 12.sp)
        GlasmioSlider(
            value = fraction.coerceIn(0f, 1f),
            onValueChange = onScrub,
            onValueChangeFinished = { onScrubEnd(fraction) },
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        Text(formatVideoTime(durationMs), color = Color.White, fontSize = 12.sp)
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable { onMuteToggle() },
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
            Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable { onFullscreenToggle() },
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
            "g" -> "全年龄"
            "s" -> "敏感"
            "q" -> "暧昧"
            "e" -> "露骨"
            else -> post.rating
        }
        Text(
            "分数 ${post.score} · 收藏 ${post.favCount} · " +
                "${post.width} × ${post.height} · $ratingName · ${formatBytes(post.fileSize)}",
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
                    modifier = Modifier.clickable { onTagSearch("id:$parentId") },
                )
            }
            if (post.hasChildren) {
                Spacer(Modifier.size(12.dp))
                Text(
                    "子帖",
                    color = GlasmioTheme.colors.accent,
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
            Text(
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
                        Text(zh ?: tag, color = color, fontSize = 13.sp)
                    }
                }
            }
        }

        Spacer(Modifier.size(20.dp))
        GlasmioDivider()
        FavoriteGroupSection(post, loginName, apiKey, showMessage)
        PoolSection(post, onTagSearch)
        GlasmioDivider()
        CommentSection(post, loginName, apiKey, showMessage)
        GlasmioDivider()
        SimilarSection(post, loginName, apiKey, showMessage, onTagSearch)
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
    GlasmioBottomSheet(
        visible = selectedTag != null,
        onDismissRequest = { selectedTag = null },
        skipPartiallyExpanded = false,
        title = "标签",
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
            GlasmioButton(onClick = onCopy, size = GlasmioButtonSize.Small) { Text("复制原名") }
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

fun formatBytes(bytes: Long): String = when {
    bytes <= 0 -> "未知"
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    else -> "%.1f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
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
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: post.fileSize
            val notifyId = DownloadNotify.originalId(post.id)
            DownloadNotify.progress(context, notifyId, "下载原图 #${post.id}", 0, total)
            conn.inputStream.use { input ->
                out.use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var doneBytes = 0L
                    var lastNotify = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        doneBytes += read
                        if (doneBytes - lastNotify >= 512 * 1024) {
                            lastNotify = doneBytes
                            DownloadNotify.progress(
                                context, notifyId, "下载原图 #${post.id}", doneBytes, total,
                            )
                        }
                    }
                }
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
        DownloadNotify.failed(
            context, DownloadNotify.originalId(post.id),
            "下载原图 #${post.id}", "下载失败：${e.message ?: e.javaClass.simpleName}",
        )
        throw e
    }
    DownloadNotify.done(
        context, DownloadNotify.originalId(post.id),
        "下载原图 #${post.id}", "已保存到 $relativePath/$fileName",
    )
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
            modifier = Modifier.size(16.dp).rotate(rotation),
            tint = GlasmioTheme.colors.tertiaryContent,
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
                Text("登录后可加入收藏分组", color = GlasmioTheme.colors.secondaryContent, fontSize = 14.sp)
                return@Column
            }
            if (loadFailed) {
                Text(
                    "加载失败，点按重试",
                    color = GlasmioTheme.colors.destructive,
                    fontSize = 14.sp,
                    modifier = Modifier.clickable { reloadKey++ },
                )
                return@Column
            }
            if (!loaded) {
                Text("加载中…", color = GlasmioTheme.colors.secondaryContent, fontSize = 14.sp)
            } else if (groups.isEmpty()) {
                Text("暂无分组，在下面新建", color = GlasmioTheme.colors.secondaryContent, fontSize = 14.sp)
            } else {
                for (group in groups) {
                    val joined = post.id in group.postIds
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(group.name, fontSize = 16.sp, maxLines = 1, modifier = Modifier.weight(1f))
                        Text("${group.postCount} 张", color = GlasmioTheme.colors.secondaryContent, fontSize = 13.sp)
                        Spacer(Modifier.size(8.dp))
                        GlasmioButton(onClick = {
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
                        }, size = GlasmioButtonSize.Small) {
                            Text(if (joined) "已加入 · 移出" else "加入")
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    GlasmioTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        placeholder = "新建分组名",
                    )
                }
                GlasmioButton(onClick = {
                    val name = newName.trim()
                    if (name.isEmpty()) return@GlasmioButton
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
                }, size = GlasmioButtonSize.Small) { Text("新建并加入") }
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
    GlasmioDivider()
    Text(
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
            Text(
                pool.name.replace('_', ' '),
                fontSize = 16.sp,
                color = GlasmioTheme.colors.accent,
                maxLines = 1,
                modifier = Modifier.weight(1f).clickable { onTagSearch("pool:${pool.id}") },
            )
            Text("${pool.postCount} 张", color = GlasmioTheme.colors.secondaryContent, fontSize = 13.sp)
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
                Text(
                    "加载失败，点按重试",
                    color = GlasmioTheme.colors.destructive,
                    fontSize = 14.sp,
                    modifier = Modifier.clickable { refreshKey++ },
                )
            } else if (!loaded) {
                Text("加载中…", color = GlasmioTheme.colors.secondaryContent, fontSize = 14.sp)
            } else if (comments.isEmpty()) {
                Text("暂无评论", color = GlasmioTheme.colors.secondaryContent, fontSize = 14.sp)
            } else {
                for (comment in comments) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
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
            if (loginName != null && apiKey != null) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) {
                        GlasmioTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            placeholder = "写评论…",
                        )
                    }
                    GlasmioButton(onClick = {
                        val text = draft.trim()
                        if (text.isEmpty()) return@GlasmioButton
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
                    }, size = GlasmioButtonSize.Small) { Text("发送") }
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
        Text("相似图", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        GlasmioButton(onClick = {
            if (loginName == null || apiKey == null) {
                showMessage("登录后可使用以图搜图")
                return@GlasmioButton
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
        }, size = GlasmioButtonSize.Small) { Text(if (loading) "查询中…" else "以图搜图") }
    }
    val list = results
    if (list != null) {
        Spacer(Modifier.size(4.dp))
        if (list.isEmpty()) {
            Text("没有找到相似图", color = GlasmioTheme.colors.secondaryContent, fontSize = 14.sp)
        } else {
            for ((id, score) in list) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "#$id",
                        fontSize = 16.sp,
                        color = GlasmioTheme.colors.accent,
                        modifier = Modifier.weight(1f).clickable { onTagSearch("id:$id") },
                    )
                    Text(
                        "相似度 ${(score * 100).toInt()}%",
                        color = GlasmioTheme.colors.secondaryContent,
                        fontSize = 13.sp,
                    )
                }
            }
        }
    }
}
