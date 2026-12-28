package com.nlhaiuy.nilbooru

import android.app.Activity
import android.graphics.RectF
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
 * 共享元素转场：官方 hero 接法（developer.android.com shared-elements 基本用法 +
 * android/snippets SharedBoundsSnippets + API 参考示例对照后重做，compare-4）。
 * 官方要点：
 * 1) 同一张图两端呈现一致 = Modifier.sharedElement（hero），不是 sharedBounds。
 *    sharedBounds 是容器形变（两端内容不同），转场中进入/退出两份内容同时渲染，
 *    靠 enter/exit 交叉淡化衔接；sharedElement 只渲染目标一份。
 * 2) 两端同一 ContentScale.Crop（官方示例 100dp→200dp 两端皆 Crop；
 *    ContentScale 不参与动画、直接跳到目标值，官方明示为当前限制）。
 *    查看器节点是 fitted 矩形（宽高比=图片宽高比），Crop 与 Fit 静止时等价。
 * 3) modifier 顺序：尺寸类（padding/aspectRatio/size）在 sharedElement 左边，
 *    共享的 clip 在右边（API 参考示例注释明示）。
 * 4) AnimatedContent 用官方默认组织：非共享内容 fadeIn/fadeOut，共享元素在
 *    overlay 渲染、不受父级 alpha 影响（API 参考明示）。
 * compare-3 仍两段式的机制：sharedBounds 两份内容同时渲染 + enter/exit=None
 * 两份全不透明叠加 + scaleToBounds(Crop) 图形缩放下两份稳定布局（方形缩略图 /
 * fitted 查看器）缩放进同一动画边界时溢出量不同、查看器端无 clip 裁到边界，
 * 于是先看到一份展开、再看到另一份。compare-4 改 sharedElement 只渲染一份。
 * 时长分层错峰（同源对齐、错峰收尾，两引擎同参数）：
 * 主轴 sharedElement 打开 320ms / 关闭 260ms（boundsTransform 按目标面积大小判方向）；
 * 容器非共享淡化打开 300ms / 关闭 220ms（transitionSpec 按 targetState 方向）；
 * 次要控件（关闭栏/手动顶栏）进入 200ms 延迟 60ms / 退出 140ms 无延迟。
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
        // 网格与查看器同一转场面，共用白底避免转场中背景跳变
        SharedTransitionLayout(Modifier.fillMaxSize().background(VIEWER_BACKGROUND)) {
            val sharedScope = this
            AnimatedContent(
                targetState = open,
                transitionSpec = {
                    // 容器层：打开 300 / 关闭 220，进出淡化同方向时长，与主轴同窗口错峰收尾
                    val containerMs = if (targetState) 300 else 220
                    fadeIn(tween(containerMs)) togetherWith fadeOut(tween(containerMs))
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
                            if (cell == targetIndex) {
                                modifier = with(sharedScope) {
                                    modifier.sharedElement(
                                        rememberSharedContentState("img-$idx"),
                                        animatedVisibilityScope = animatedScope,
                                        boundsTransform = { initial, target ->
                                            tween(if (target.width * target.height > initial.width * initial.height) 320 else 260)
                                        },
                                    )
                                }
                            }
                            modifier = modifier.clip(RoundedCornerShape(8.dp))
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
                                        modifier.sharedElement(
                                            rememberSharedContentState("img-$page"),
                                            animatedVisibilityScope = animatedScope,
                                            boundsTransform = { initial, target ->
                                            tween(if (target.width * target.height > initial.width * initial.height) 320 else 260)
                                        },
                                        )
                                    }
                                }
                                EngineImage(
                                    engine, files[page], page, modifier,
                                    clipToBounds = false,
                                    contentScale = ContentScale.Crop,
                                )
                            }
                        }
                        Box(
                            Modifier.align(Alignment.TopStart).padding(16.dp)
                                .then(
                                    with(animatedScope) {
                                        Modifier.animateEnterExit(
                                            enter = fadeIn(tween(200, delayMillis = 60)),
                                            exit = fadeOut(tween(140)),
                                        )
                                    },
                                )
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
        AnimatedVisibility(
            visible = !open,
            enter = fadeIn(tween(200, delayMillis = 60)),
            exit = fadeOut(tween(140)),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Box(
                Modifier.fillMaxWidth()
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
