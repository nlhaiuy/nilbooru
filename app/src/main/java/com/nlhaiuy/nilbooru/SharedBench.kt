package com.nlhaiuy.nilbooru

import android.app.Activity
import android.graphics.RectF
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionScope.ResizeMode.Companion.scaleToBounds
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
 * compare-2 两段式叠层根源（真机指出：缩略图先展开、图片后展开）三层叠加：
 * 1) AnimatedContent 整屏 fadeIn/fadeOut 300ms 与形变同时跑；
 * 2) sharedBounds 默认 enter/exit 内容交叉淡化，两端图片两层互淡；
 * 3) 查看器 sharedBounds 挂 fillMaxSize 全屏节点，形变的是全屏容器，
 *    引擎 Fit 图片在容器内按另一条曲线长，容器与图片不同步。
 * compare-3 修法：一张图一个节点一段动画——整屏淡化删掉（根节点黑底两端共用），
 * sharedBounds enter/exit=None 不交叉淡化，resizeMode=scaleToBounds(Crop)
 * 内容按 Crop 缩放到形变边界（裁切量连续插值），查看器节点定为图片 fitted 矩形
 * 而非全屏，形变边界即图片边界。转场 300ms tween，两引擎同结构。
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
        SharedTransitionLayout(Modifier.fillMaxSize().background(Color.Black)) {
            val sharedScope = this
            AnimatedContent(
                targetState = open,
                transitionSpec = {
                    EnterTransition.None togetherWith ExitTransition.None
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
                                        enter = EnterTransition.None,
                                        exit = ExitTransition.None,
                                        boundsTransform = { _, _ -> tween(300) },
                                        resizeMode = scaleToBounds(ContentScale.Crop),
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
                    Box(Modifier.fillMaxSize()) {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize(),
                        ) { page ->
                            // 节点定为图片 fitted 矩形：形变边界即图片边界，不再形变全屏容器
                            BoxWithConstraints(Modifier.fillMaxSize()) {
                                val img = TEST_IMAGES[page]
                                val aspect = img.width.toFloat() / img.height
                                val fittedW = minOf(maxWidth, maxHeight * aspect)
                                val fittedH = fittedW / aspect
                                var modifier: Modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(fittedW, fittedH)
                                if (page == pagerState.settledPage) {
                                    modifier = with(sharedScope) {
                                        modifier.sharedBounds(
                                            rememberSharedContentState("img-$page"),
                                            animatedVisibilityScope = animatedScope,
                                            enter = EnterTransition.None,
                                            exit = ExitTransition.None,
                                            boundsTransform = { _, _ -> tween(300) },
                                            resizeMode = scaleToBounds(ContentScale.Crop),
                                        )
                                    }
                                }
                                EngineImage(engine, files[page], page, modifier, clipToBounds = false)
                            }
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
            var morphDev = -1.0
            var landingTarget = imageIndex
            try {
                when (path) {
                    SharedPath.OPEN -> {
                        phase = "打开"
                        val morphJob = if (thumbBefore != null) {
                            async {
                                measureMorphDeviation(
                                    activity, thumbBefore,
                                    fittedRect(decor.width, decor.height, TEST_IMAGES[imageIndex]),
                                )
                            }
                        } else null
                        open = true
                        morphDev = morphJob?.await() ?: -1.0
                        delay(600)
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
                morphDevPx = morphDev,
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
