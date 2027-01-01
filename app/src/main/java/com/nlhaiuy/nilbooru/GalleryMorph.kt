package com.nlhaiuy.nilbooru

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SharedTransitionScope.ResizeMode.Companion.scaleToBounds
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/*
 * asplayer 插画→查看器共享转场移植（共存试版）：
 * 两端 sharedBounds、enter/exit None、形变 250ms emphasized、
 * 动态圆角 OverlayClip 成对插值、自定义 ContentScale 让图片
 * 缩放与裁剪矩形同一进度（crop→fit）。查看器节点全屏、图在
 * 里面 fitted 居中；源端卡片静止 crop。
 * 与 asplayer 的差异（声明）：修饰符常驻 + isEnabled 开关
 * （nilbooru Nav3 接法，asplayer 是 AnimatedVisibility 单状态）；
 * 缩放仍 Telephoto ZoomableAsyncImage fitted 视口，未移植
 * asplayer 的手势面/渲染节点拆分与子采样自定义 layout；
 * fitted/全屏几何按屏幕配置估算，未移植宿主 morphGeometry 登记。
 */

internal const val GALLERY_MORPH_MS = 250
internal const val GALLERY_FADE_MS = 125
internal val GalleryMorphEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

private val GalleryBoundsTransform = BoundsTransform { _, _ ->
    tween<Rect>(GALLERY_MORPH_MS, easing = GalleryMorphEasing)
}

/** fitted 矩形尺寸（asplayer galleryFittedSize 原样）。 */
internal fun galleryFittedSize(
    containerWidth: Float,
    containerHeight: Float,
    aspectRatio: Float?,
): Pair<Float, Float> {
    if (aspectRatio == null || aspectRatio <= 0f || !aspectRatio.isFinite() ||
        containerWidth <= 0f || containerHeight <= 0f
    ) {
        return containerWidth to containerHeight
    }
    val width = minOf(containerWidth, containerHeight * aspectRatio)
    return width to width / aspectRatio
}

/** 形变期图片相对 fitted 的缩放 S(p)（asplayer galleryMorphScale 原样）。 */
internal fun galleryMorphScale(
    animatedSize: Size,
    viewportSize: Size,
    fittedSize: Size,
    progress: Float,
): Float {
    val p = progress.coerceIn(0f, 1f)
    if (fittedSize.width <= 0f || fittedSize.height <= 0f) return 1f
    val scale = p + maxOf(
        (animatedSize.width - p * viewportSize.width) / fittedSize.width,
        (animatedSize.height - p * viewportSize.height) / fittedSize.height,
    )
    return if (scale.isFinite() && scale > 0f) scale else 1f
}

/** scaleToBounds 自定义 ContentScale（asplayer GalleryMorphContentScale 原样）。 */
private class GalleryMorphContentScale(
    private val progress: State<Float>,
    private val fittedSize: Size,
    private val viewportSize: Size,
    private val viewerNode: Boolean,
) : ContentScale {
    override fun computeScaleFactor(srcSize: Size, dstSize: Size): ScaleFactor {
        val morph = galleryMorphScale(
            dstSize, viewportSize, fittedSize, progress.value,
        )
        val rest = if (viewerNode) {
            1f
        } else {
            maxOf(
                srcSize.width / fittedSize.width,
                srcSize.height / fittedSize.height,
            )
        }
        val factor = if (rest.isFinite() && rest > 0f) morph / rest else morph
        return ScaleFactor(factor, factor)
    }
}

/** 动态圆角 OverlayClip（asplayer GalleryRoundedOverlayClip 原样）。 */
private class GalleryRoundedOverlayClip(
    private val radius: () -> Dp,
) : SharedTransitionScope.OverlayClip {
    private val path = Path()

    override fun getClipPath(
        sharedContentState: SharedTransitionScope.SharedContentState,
        bounds: Rect,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Path {
        path.reset()
        val corner = with(density) { radius().toPx() }
        path.addRoundRect(RoundRect(bounds, CornerRadius(corner)))
        return path
    }
}

@Composable
private fun rememberGalleryOverlayClip(
    radius: State<Dp>,
): SharedTransitionScope.OverlayClip {
    val current = rememberUpdatedState(radius)
    return remember {
        GalleryRoundedOverlayClip(radius = { current.value.value })
    }
}

/** isMatchFound 首帧为 false 时的圆角解析（asplayer resolveGalleryRadius 原样）。 */
internal fun resolveGalleryRadius(
    isMatchFound: Boolean,
    currentState: EnterExitState,
    animated: Dp,
    rest: Dp,
    preMorph: Dp,
): Dp = when {
    isMatchFound -> animated
    currentState == EnterExitState.PreEnter -> preMorph
    else -> rest
}

@Composable
private fun rememberGalleryCornerRadius(
    scope: AnimatedVisibilityScope,
    sharedContentState: SharedTransitionScope.SharedContentState,
    rest: Dp,
    counterpart: Dp,
    preMorph: Dp,
): State<Dp> {
    val transition = scope.transition
    val animated = transition.animateDp(
        transitionSpec = {
            tween(GALLERY_MORPH_MS, easing = GalleryMorphEasing)
        },
        label = "galleryMorphRadius",
    ) { state ->
        if (state == EnterExitState.Visible) rest else counterpart
    }
    return remember(animated, sharedContentState, rest, preMorph) {
        derivedStateOf {
            resolveGalleryRadius(
                isMatchFound = sharedContentState.isMatchFound,
                currentState = transition.currentState,
                animated = animated.value,
                rest = rest,
                preMorph = preMorph,
            )
        }
    }
}

/**
 * 源端/查看器共用 sharedBounds（asplayer gallerySharedBounds 移植）：
 * enter/exit None、scaleToBounds + 自定义 ContentScale、形变
 * 250ms、动态圆角 OverlayClip、graphicsLayer 读半径裁剪。
 * viewerNode=true 为查看器全屏节点，false 为网格卡片源端。
 */
@Composable
internal fun Modifier.gallerySharedBounds(
    sharedScope: SharedTransitionScope,
    key: String,
    enabled: Boolean,
    scope: AnimatedVisibilityScope,
    restCorner: Dp,
    counterpartCorner: Dp,
    viewerNode: Boolean,
    aspectRatio: Float,
    preMorphCorner: Dp = restCorner,
    overlayZIndex: Float = 0f,
): Modifier {
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    // 形变进度（1=查看器稳态，0=源格）：源端可见性与查看器相反，
    // 目标值取反使两端读到同一 p，与 boundsTransform 同规格
    val morphProgress = scope.transition.animateFloat(
        transitionSpec = {
            tween(GALLERY_MORPH_MS, easing = GalleryMorphEasing)
        },
        label = "galleryMorphProgress",
    ) { state ->
        if (viewerNode) {
            if (state == EnterExitState.Visible) 1f else 0f
        } else {
            if (state == EnterExitState.Visible) 0f else 1f
        }
    }
    val viewport = Size(
        with(density) { configuration.screenWidthDp.dp.toPx() },
        with(density) { configuration.screenHeightDp.dp.toPx() },
    )
    val (fittedWidth, fittedHeight) = galleryFittedSize(
        configuration.screenWidthDp.toFloat(),
        configuration.screenHeightDp.toFloat(),
        aspectRatio,
    )
    val fitted = Size(
        with(density) { fittedWidth.dp.toPx() },
        with(density) { fittedHeight.dp.toPx() },
    )
    val morphContentScale = remember(fitted, viewport, viewerNode) {
        GalleryMorphContentScale(
            progress = morphProgress,
            fittedSize = fitted,
            viewportSize = viewport,
            viewerNode = viewerNode,
        )
    }
    val base = this
    return with(sharedScope) {
        val sharedContentState = rememberSharedContentState(
            key = key,
            config = sharedContentConfig(enabled),
        )
        val radius = rememberGalleryCornerRadius(
            scope = scope,
            sharedContentState = sharedContentState,
            rest = restCorner,
            counterpart = counterpartCorner,
            preMorph = preMorphCorner,
        )
        val overlayClip = rememberGalleryOverlayClip(radius)
        base.sharedBounds(
            sharedContentState = sharedContentState,
            animatedVisibilityScope = scope,
            enter = EnterTransition.None,
            exit = ExitTransition.None,
            boundsTransform = GalleryBoundsTransform,
            resizeMode = scaleToBounds(morphContentScale, Alignment.Center),
            renderInOverlayDuringTransition = true,
            zIndexInOverlay = overlayZIndex,
            clipInOverlayDuringTransition = overlayClip,
        ).graphicsLayer {
            clip = true
            shape = RoundedCornerShape(radius.value)
        }
    }
}
