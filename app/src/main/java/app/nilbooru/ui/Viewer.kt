package app.nilbooru.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import app.nilbooru.data.Post
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import me.saket.telephoto.zoomable.ZoomSpec
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState

data class ViewerRequest(val posts: List<Post>, val index: Int)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SharedTransitionScope.ViewerScreen(
    request: ViewerRequest,
    animatedVisibilityScope: AnimatedVisibilityScope,
    isFavorite: (Long) -> Boolean,
    onToggleFavorite: (Post) -> Unit,
    onDownload: (Post) -> Unit,
    onShare: (Post) -> Unit,
    onTagClick: (String) -> Unit,
    onClose: () -> Unit,
) {
    val posts = request.posts
    if (posts.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val pagerState = rememberPagerState(
        initialPage = request.index.coerceIn(0, posts.lastIndex),
        pageCount = { posts.size },
    )
    val settledPage = pagerState.settledPage.coerceIn(0, posts.lastIndex)
    val current = posts[settledPage]

    var controlsVisible by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var originalIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var detailPost by remember { mutableStateOf<Post?>(null) }

    BackHandler { onClose() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !zoomed,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val post = posts[page]
            ViewerPage(
                post = post,
                isSettled = page == settledPage,
                showOriginal = post.id in originalIds,
                animatedVisibilityScope = animatedVisibilityScope,
                onClick = { controlsVisible = !controlsVisible },
                onZoomedChanged = { pageZoomed ->
                    if (page == settledPage) zoomed = pageZoomed
                },
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .then(
                    with(animatedVisibilityScope) {
                        Modifier.animateEnterExit(
                            enter = fadeIn(tween(300)),
                            exit = fadeOut(tween(200)),
                        )
                    },
                ),
        ) {
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        tint = Color.White,
                    )
                }
                Text(
                    text = "${settledPage + 1} / ${posts.size}",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "#${current.id}",
                    color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.bodyMedium,
                )
                IconButton(onClick = { detailPost = current }) {
                    Icon(Icons.Filled.Info, contentDescription = "详情", tint = Color.White)
                }
            }
        }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .then(
                    with(animatedVisibilityScope) {
                        Modifier.animateEnterExit(
                            enter = fadeIn(tween(300)),
                            exit = fadeOut(tween(200)),
                        )
                    },
                ),
        ) {
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { onToggleFavorite(current) }) {
                    Icon(
                        imageVector = if (isFavorite(current.id)) {
                            Icons.Filled.Favorite
                        } else {
                            Icons.Filled.FavoriteBorder
                        },
                        contentDescription = "收藏",
                        tint = if (isFavorite(current.id)) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Color.White
                        },
                    )
                }
                if (!current.isVideo && !current.isGif && !current.isUgoira) {
                    val showingOriginal = current.id in originalIds
                    AssistChip(
                        onClick = {
                            originalIds = if (showingOriginal) {
                                originalIds - current.id
                            } else {
                                originalIds + current.id
                            }
                        },
                        label = { Text(if (showingOriginal) "原图" else "查看原图") },
                    )
                }
                IconButton(onClick = { onDownload(current) }) {
                    Icon(rememberDownloadIcon(), contentDescription = "下载原图", tint = Color.White)
                }
                IconButton(onClick = { onShare(current) }) {
                    Icon(Icons.Filled.Share, contentDescription = "分享", tint = Color.White)
                }
            }
        }
        }
    }

    detailPost?.let { post ->
        PostDetailSheet(
            post = post,
            onDismiss = { detailPost = null },
            onTagClick = { tag ->
                detailPost = null
                onTagClick(tag)
            },
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun SharedTransitionScope.ViewerPage(
    post: Post,
    isSettled: Boolean,
    showOriginal: Boolean,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onClick: () -> Unit,
    onZoomedChanged: (Boolean) -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val trueAspect = run {
            val w = post.width
            val h = post.height
            if (w != null && h != null && w > 0 && h > 0) w.toFloat() / h.toFloat() else 1f
        }
        val fittedWidth: androidx.compose.ui.unit.Dp
        val fittedHeight: androidx.compose.ui.unit.Dp
        if (maxWidth / maxHeight > trueAspect) {
            fittedHeight = maxHeight
            fittedWidth = maxHeight * trueAspect
        } else {
            fittedWidth = maxWidth
            fittedHeight = maxWidth / trueAspect
        }

        val context = LocalContext.current
        // The shared node is the image itself, matching the grid end. During
        // the flight only this (target) content is rendered, so every request
        // below uses the grid's decoded sample as placeholderMemoryCacheKey:
        // the node shows that bitmap on the first frame while the viewer-size
        // decode runs, instead of an empty box over the black background.
        val sharedModifier = if (isSettled) {
            Modifier.sharedElement(
                sharedContentState = rememberSharedContentState(key = "post-${post.id}"),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = BoundsTransform { _, _ -> tween(300) },
            )
        } else {
            Modifier
        }

        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .width(fittedWidth)
                .height(fittedHeight),
        ) {
            when {
                post.isVideo -> {
                    // Poster flies in as the shared element; the PlayerView
                    // (an AndroidView, which shared elements cannot animate)
                    // is only mounted once the transition has finished.
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(post.sampleUrl)
                            .memoryCacheKey(post.sampleCacheKey)
                            .placeholderMemoryCacheKey(post.sampleCacheKey)
                            .crossfade(200)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = sharedModifier
                            .fillMaxSize()
                            .clickable { onClick() },
                    )
                }
                post.isGif -> {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(post.originalUrl ?: post.sampleUrl)
                            .memoryCacheKey(post.originalCacheKey)
                            .placeholderMemoryCacheKey(post.sampleCacheKey)
                            .crossfade(200)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = sharedModifier
                            .fillMaxSize()
                            .clickable { onClick() },
                    )
                }
                else -> {
                    val zoomableState = rememberZoomableState(
                        zoomSpec = ZoomSpec(maxZoomFactor = 5f),
                    )
                    LaunchedEffect(zoomableState, isSettled) {
                        snapshotFlow { zoomableState.zoomFraction }
                            .collect { fraction ->
                                if (isSettled) onZoomedChanged((fraction ?: 0f) > 0.01f)
                            }
                    }
                    ZoomableAsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(if (showOriginal) post.originalUrl else post.sampleUrl)
                            .memoryCacheKey(
                                if (showOriginal) post.originalCacheKey else post.sampleCacheKey,
                            )
                            .placeholderMemoryCacheKey(post.sampleCacheKey)
                            .crossfade(200)
                            .build(),
                        contentDescription = null,
                        state = rememberZoomableImageState(zoomableState),
                        contentScale = ContentScale.Crop,
                        onClick = { onClick() },
                        modifier = sharedModifier.fillMaxSize(),
                    )
                }
            }
        }

        if (post.isVideo && isSettled && !isTransitionActive) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(fittedWidth)
                    .height(fittedHeight),
            ) {
                VideoPage(post = post, isSettled = isSettled)
            }
        }

        if (post.isUgoira) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(fittedWidth)
                    .height(fittedHeight),
            ) {
                Surface(
                    color = Color.Black.copy(alpha = 0.6f),
                    contentColor = Color.White,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(12.dp),
                ) {
                    Text(
                        text = "ugoira 静态图",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoPage(post: Post, isSettled: Boolean) {
    val context = LocalContext.current
    var firstFrameRendered by remember(post.id) { mutableStateOf(false) }
    val player = remember(post.id) {
        ExoPlayer.Builder(context).build().apply {
            post.originalUrl?.let { url ->
                setMediaItem(MediaItem.fromUri(url))
                prepare()
            }
            repeatMode = ExoPlayer.REPEAT_MODE_ONE
        }
    }
    LaunchedEffect(isSettled) {
        if (isSettled) player.play() else player.pause()
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                firstFrameRendered = true
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    // Stay transparent until the first frame so the poster underneath shows
    // instead of the PlayerView's black surface.
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                this.player = player
                useController = true
            }
        },
        update = { view -> view.player = player },
        modifier = Modifier
            .fillMaxSize()
            .alpha(if (firstFrameRendered) 1f else 0f),
    )
}

/**
 * Material "download" icon as a local vector: it is not in
 * material-icons-core, and one icon is not worth the 35MB extended library.
 */
@Composable
private fun rememberDownloadIcon(): ImageVector = remember {
    ImageVector.Builder(
        name = "Download",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(19f, 9f)
            horizontalLineToRelative(-4f)
            verticalLineTo(3f)
            horizontalLineTo(9f)
            verticalLineToRelative(6f)
            horizontalLineTo(5f)
            lineToRelative(7f, 7f)
            lineToRelative(7f, -7f)
            close()
            moveTo(5f, 18f)
            verticalLineToRelative(2f)
            horizontalLineToRelative(14f)
            verticalLineToRelative(-2f)
            horizontalLineTo(5f)
            close()
        }
    }.build()
}
