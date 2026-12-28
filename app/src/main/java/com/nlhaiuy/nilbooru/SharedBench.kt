package com.nlhaiuy.nilbooru

import android.app.Activity
import android.graphics.RectF
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * 共享元素转场：官方 SharedTransitionLayout + Modifier.sharedBounds。
 * 选 sharedBounds 而非 sharedElement：缩略图是方形 Crop、查看器是全屏 Fit，
 * 两端内容呈现不同（裁切/完整），属 sharedBounds 的适用情形；
 * sharedElement 要求两端同一内容同一呈现。
 * 两引擎同结构裸套：sharedBounds 挂在引擎组件外层 modifier 上，
 * 不拆手势面、不加占位图、不改引擎内部——测的就是裸套形态。
 * 转场 300ms tween，两引擎一致。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SharedGallery(
    engine: Engine,
    files: List<File>,
    open: Boolean,
    targetIndex: Int,
    session: Int,
    onOpenChange: (Boolean) -> Unit,
    onTargetChange: (Int) -> Unit,
    onPageChanged: (Int) -> Unit,
    onThumbBounds: (Int, RectF) -> Unit,
) {
    key(session, engine) {
        SharedTransitionLayout {
            val sharedScope = this
            AnimatedContent(
                targetState = open,
                transitionSpec = {
                    fadeIn(tween(300)) togetherWith fadeOut(tween(300))
                },
                label = "shared-gallery",
            ) { isOpen ->
                val animatedScope = this
                if (!isOpen) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxSize().padding(8.dp),
                    ) {
                        items(9) { cell ->
                            val idx = cell % files.size
                            var modifier: Modifier = Modifier
                                .padding(4.dp)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(8.dp))
                            if (cell == targetIndex) {
                                modifier = with(sharedScope) {
                                    modifier.sharedBounds(
                                        rememberSharedContentState("img-$idx"),
                                        animatedVisibilityScope = animatedScope,
                                        boundsTransform = { _, _ -> tween(300) },
                                    )
                                }
                            }
                            if (cell < files.size) {
                                modifier = modifier.onGloballyPositioned { coords ->
                                    val pos = coords.positionInWindow()
                                    onThumbBounds(
                                        cell,
                                        RectF(
                                            pos.x,
                                            pos.y,
                                            pos.x + coords.size.width,
                                            pos.y + coords.size.height,
                                        ),
                                    )
                                }
                            }
                            AsyncImage(
                                model = files[idx],
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = modifier.clickable {
                                    if (cell < files.size) {
                                        onTargetChange(cell)
                                        onOpenChange(true)
                                    }
                                },
                            )
                        }
                    }
                } else {
                    val pagerState = rememberPagerState(
                        initialPage = targetIndex,
                        pageCount = { files.size },
                    )
                    LaunchedEffect(pagerState.settledPage) {
                        onPageChanged(pagerState.settledPage)
                        onTargetChange(pagerState.settledPage)
                    }
                    Box(Modifier.fillMaxSize().background(Color.Black)) {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize(),
                        ) { page ->
                            var modifier: Modifier = Modifier.fillMaxSize()
                            if (page == pagerState.settledPage) {
                                modifier = with(sharedScope) {
                                    modifier.sharedBounds(
                                        rememberSharedContentState("img-$page"),
                                        animatedVisibilityScope = animatedScope,
                                        boundsTransform = { _, _ -> tween(300) },
                                    )
                                }
                            }
                            EngineImage(engine, files[page], page, modifier)
                        }
                        Box(
                            Modifier.align(Alignment.TopStart).padding(16.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color(0x99000000))
                                .clickable { onOpenChange(false) }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            BasicText(
                                "‹ 关闭 ${engine.label} ${pagerState.currentPage + 1}/${files.size}",
                                style = TextStyle(color = Color.White, fontSize = 15.sp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ManualSharedScreen(engine: Engine, files: List<File>, onBack: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    var target by remember { mutableIntStateOf(0) }
    var session by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize()) {
        SharedGallery(
            engine = engine,
            files = files,
            open = open,
            targetIndex = target,
            session = session,
            onOpenChange = { open = it },
            onTargetChange = { target = it },
            onPageChanged = {},
            onThumbBounds = { _, _ -> },
        )
        if (!open) {
            Box(
                Modifier.align(Alignment.TopCenter).fillMaxWidth()
                    .background(Color(0xCC000000)).padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                BasicText(
                    "‹ 返回   ${engine.label} ${engine.version} 共享转场手动（点缩略图打开）",
                    style = TextStyle(color = Color.White, fontSize = 15.sp),
                    modifier = Modifier.clickable { onBack() }.padding(6.dp),
                )
            }
        }
    }
}

@Composable
fun SharedBenchScreen(
    activity: Activity,
    files: List<File>,
    onDone: (List<SharedResult>, String) -> Unit,
    onCancel: () -> Unit,
) {
    var engine by remember { mutableStateOf(Engine.TELEPHOTO) }
    var open by remember { mutableStateOf(false) }
    var target by remember { mutableIntStateOf(0) }
    var session by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf("准备") }
    var currentPage by remember { mutableIntStateOf(0) }
    val thumbBounds = remember { mutableMapOf<Int, RectF>() }

    LaunchedEffect(Unit) {
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val results = mutableListOf<SharedResult>()
        // 帧埋点自检：上轮全0是时钟混用已修，这里先验非零再跑
        val check = FrameSampler()
        check.start()
        val checkStart = nowMs()
        delay(600)
        val checkStats = check.stats(checkStart, nowMs())
        check.stop()
        val selfCheck = "帧埋点自检: 采样帧=${checkStats.frames} p95=${"%.1f".format(checkStats.p95Ms)}ms " +
            if (checkStats.frames > 10 && checkStats.p95Ms > 0) "(正常)" else "(异常!帧数据不可信)"

        val decor = activity.window.decorView
        val cx = decor.width / 2f
        val cy = decor.height / 2f
        val imageIndices = listOf(0, 2) // 超大图 + 普通图

        suspend fun runPath(
            eng: Engine,
            imageIndex: Int,
            path: SharedPath,
            round: Int,
        ): SharedResult {
            engine = eng
            target = imageIndex
            currentPage = imageIndex
            open = false
            session++
            delay(600)
            val thumbBefore = thumbBounds[imageIndex]?.let { RectF(it) }
            val sampler = FrameSampler()
            sampler.start()
            val screen = ScreenSampler(activity)
            val screenJob = async { screen.run() }
            val t0 = nowMs()
            var success = false
            var sharpness = 0.0
            var landingTarget = imageIndex
            try {
                when (path) {
                    SharedPath.OPEN -> {
                        phase = "打开"
                        open = true
                        delay(1000)
                        sharpness = captureSharpness(activity).sharpness
                        success = open && sharpness > 5.0
                        open = false
                        delay(700)
                    }
                    SharedPath.ZOOM_CLOSE -> {
                        phase = "打开放大关闭"
                        open = true
                        delay(800)
                        injectPinch(activity, cx, cy, fromSep = 220f, toSep = 440f)
                        delay(700)
                        sharpness = captureSharpness(activity).sharpness
                        open = false
                        delay(800)
                        success = !open
                    }
                    SharedPath.PAGE_CLOSE -> {
                        phase = "翻页后关闭"
                        open = true
                        delay(800)
                        val before = currentPage
                        if (before < files.size - 1) {
                            injectDrag(activity, decor.width * 0.85f, cy, decor.width * 0.15f, cy, durationMs = 500)
                        } else {
                            injectDrag(activity, decor.width * 0.15f, cy, decor.width * 0.85f, cy, durationMs = 500)
                        }
                        delay(900)
                        val moved = currentPage != before
                        landingTarget = currentPage
                        sharpness = captureSharpness(activity).sharpness
                        open = false
                        delay(800)
                        success = moved && !open
                    }
                    SharedPath.RAPID -> {
                        phase = "快速开-关-开"
                        open = true
                        delay(130)
                        open = false
                        delay(130)
                        open = true
                        delay(1000)
                        sharpness = captureSharpness(activity).sharpness
                        success = open && sharpness > 5.0
                        open = false
                        delay(700)
                    }
                }
            } finally {
                // 采样窗口覆盖整条路径
            }
            val t1 = nowMs()
            val frameStats = sampler.stats(t0, t1)
            sampler.stop()
            val screenStats = screen.stop()
            screenJob.cancel()
            val thumbAfter = thumbBounds[landingTarget]
            val ref = if (landingTarget == imageIndex) thumbBefore else thumbBounds[landingTarget]
            val dev = if (thumbAfter != null && ref != null) {
                maxOf(
                    abs(thumbAfter.left - ref.left),
                    abs(thumbAfter.top - ref.top),
                    abs(thumbAfter.right - ref.right),
                    abs(thumbAfter.bottom - ref.bottom),
                ).toDouble()
            } else {
                -1.0
            }
            delay(400)
            return SharedResult(
                engine = eng,
                image = TEST_IMAGES[imageIndex],
                path = path,
                round = round,
                success = success,
                frames = frameStats,
                screen = screenStats,
                landingDevPx = dev,
                openSharpness = sharpness,
            )
        }

        for (round in 1..3) {
            val engines = if (round % 2 == 1) Engine.entries else Engine.entries.reversed()
            for (imageIndex in imageIndices) {
                for (eng in engines) {
                    for (path in SharedPath.entries) {
                        phase = "第${round}轮 ${eng.label} ${TEST_IMAGES[imageIndex].label} ${path.label}"
                        results.add(runPath(eng, imageIndex, path, round))
                    }
                }
            }
        }
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDone(results, selfCheck)
    }

    Box(Modifier.fillMaxSize()) {
        SharedGallery(
            engine = engine,
            files = files,
            open = open,
            targetIndex = target,
            session = session,
            onOpenChange = { open = it },
            onTargetChange = { target = it },
            onPageChanged = { currentPage = it },
            onThumbBounds = { idx, rect -> thumbBounds[idx] = rect },
        )
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Color(0xCC000000)).padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Column {
                BasicText(
                    "共享转场自动对比 · $phase",
                    style = TextStyle(color = Color.White, fontSize = 14.sp),
                )
                BasicText(
                    "请勿触摸屏幕（点此取消）",
                    style = TextStyle(color = Color(0xFFAAAAAA), fontSize = 13.sp),
                    modifier = Modifier.clickable {
                        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        onCancel()
                    }.padding(top = 4.dp),
                )
            }
        }
    }
}
