package com.nlhaiuy.nilbooru

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import android.view.MotionEvent
import android.view.PixelCopy
import kotlin.coroutines.resume
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine

fun nowMs(): Long = SystemClock.uptimeMillis() // 与 Choreographer frameTimeNanos 同钟，上轮全0即两钟混用

/** Choreographer 帧时间采样，按时间段切分统计。 */
class FrameSampler {
    private val frames = mutableListOf<Long>()
    @Volatile private var running = false
    private val callback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            synchronized(frames) { frames.add(frameTimeNanos / 1_000_000) }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun start() {
        running = true
        Choreographer.getInstance().postFrameCallback(callback)
    }

    fun stop() {
        running = false
        Choreographer.getInstance().removeFrameCallback(callback)
    }

    /** [fromMs, toMs] 内帧间隔统计。 */
    fun stats(fromMs: Long, toMs: Long): FrameStats {
        val ts = synchronized(frames) { frames.filter { it in fromMs..toMs } }
        if (ts.size < 3) return FrameStats(0, 0.0, 0.0, 0)
        val intervals = ts.zipWithNext { a, b -> (b - a).toDouble() }.sorted()
        val p95 = intervals[((intervals.size - 1) * 0.95).toInt()]
        return FrameStats(
            frames = intervals.size,
            p95Ms = p95,
            maxMs = intervals.last(),
            jank = intervals.count { it > 20.0 },
        )
    }
}

data class FrameStats(val frames: Int, val p95Ms: Double, val maxMs: Double, val jank: Int)

data class SharpSample(val atMs: Long, val sharpness: Double, val luminance: Double)

/** PixelCopy 截屏幕中心区域，算拉普拉斯方差（锐度）与平均亮度。 */
suspend fun captureSharpness(activity: Activity): SharpSample {
    val decor = activity.window.decorView
    val w = decor.width
    val h = decor.height
    if (w == 0 || h == 0) return SharpSample(nowMs(), 0.0, 0.0)
    val size = minOf(600, w, h)
    val left = (w - size) / 2
    val top = (h - size) / 2
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val ok = suspendCancellableCoroutine<Boolean> { cont ->
        try {
            PixelCopy.request(
                activity.window,
                Rect(left, top, left + size, top + size),
                bitmap,
                { result -> if (cont.isActive) cont.resume(result == PixelCopy.SUCCESS) },
                Handler(Looper.getMainLooper()),
            )
        } catch (e: Exception) {
            if (cont.isActive) cont.resume(false)
        }
    }
    if (!ok) {
        bitmap.recycle()
        return SharpSample(nowMs(), 0.0, 0.0)
    }
    val step = 2
    val gw = size / step
    val gray = DoubleArray(gw * gw)
    var lumSum = 0.0
    var idx = 0
    var y = 0
    while (y < size) {
        var x = 0
        while (x < size) {
            val p = bitmap.getPixel(x, y)
            val g = 0.299 * ((p shr 16) and 0xFF) + 0.587 * ((p shr 8) and 0xFF) + 0.114 * (p and 0xFF)
            gray[idx++] = g
            lumSum += g
            x += step
        }
        y += step
    }
    bitmap.recycle()
    var mean = 0.0
    var count = 0
    val lap = DoubleArray(gw * gw)
    for (j in 1 until gw - 1) {
        for (i in 1 until gw - 1) {
            val c = gray[j * gw + i]
            val v = 4 * c - gray[j * gw + i - 1] - gray[j * gw + i + 1] -
                gray[(j - 1) * gw + i] - gray[(j + 1) * gw + i]
            lap[j * gw + i] = v
            mean += v
            count++
        }
    }
    if (count == 0) return SharpSample(nowMs(), 0.0, 0.0)
    mean /= count
    var variance = 0.0
    for (j in 1 until gw - 1) {
        for (i in 1 until gw - 1) {
            val d = lap[j * gw + i] - mean
            variance += d * d
        }
    }
    variance /= count
    return SharpSample(nowMs(), variance, lumSum / (gw * gw))
}

/**
 * 放大后周期采样锐度，直到连续 3 个样本变化 <7%（平台期）或超时。
 * 返回 (变清晰耗时ms（自fromMs起）, 平台期锐度中位数)。
 */
suspend fun waitSharpPlateau(
    activity: Activity,
    fromMs: Long,
    timeoutMs: Long = 2500,
): Pair<Long, Double> {
    val samples = mutableListOf<SharpSample>()
    val deadline = nowMs() + timeoutMs
    while (nowMs() < deadline) {
        samples.add(captureSharpness(activity))
        if (samples.size >= 3) {
            val last3 = samples.takeLast(3).map { it.sharpness }
            val mx = last3.max()
            val mn = last3.min()
            val elapsed = samples.last().atMs - fromMs
            if (mx > 0 && (mx - mn) / mx < 0.07 && elapsed >= 450) {
                return (samples[samples.size - 3].atMs - fromMs) to last3.sorted()[1]
            }
        }
        delay(150)
    }
    val tail = samples.takeLast(3).map { it.sharpness }.sorted()
    val sharp = if (tail.isEmpty()) 0.0 else tail[tail.size / 2]
    return (nowMs() - fromMs) to sharp
}

// ---------- 程序注入触摸：三家同一坐标、同一时序 ----------

private fun dispatch(activity: Activity, event: MotionEvent) {
    activity.window.decorView.dispatchTouchEvent(event)
    event.recycle()
}

private fun singleEvent(
    downTime: Long,
    action: Int,
    x: Float,
    y: Float,
): MotionEvent = MotionEvent.obtain(downTime, nowMs(), action, x, y, 0)

suspend fun injectPinch(activity: Activity, cx: Float, cy: Float, fromSep: Float, toSep: Float) {
    val downTime = nowMs()
    val props = arrayOf(
        MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER },
        MotionEvent.PointerProperties().apply { id = 1; toolType = MotionEvent.TOOL_TYPE_FINGER },
    )
    fun coords(sep: Float): Array<MotionEvent.PointerCoords> = arrayOf(
        MotionEvent.PointerCoords().apply { x = cx - sep / 2; y = cy; pressure = 1f; size = 1f },
        MotionEvent.PointerCoords().apply { x = cx + sep / 2; y = cy; pressure = 1f; size = 1f },
    )
    fun multi(action: Int, sep: Float, count: Int): MotionEvent = MotionEvent.obtain(
        downTime, nowMs(), action, count, props, coords(sep),
        0, 0, 1f, 1f, 0, 0, 0, 0,
    )
    dispatch(activity, multi(MotionEvent.ACTION_DOWN, fromSep, 1))
    delay(30)
    dispatch(
        activity,
        multi(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), fromSep, 2),
    )
    val steps = 14
    for (i in 1..steps) {
        val sep = fromSep + (toSep - fromSep) * i / steps
        dispatch(activity, multi(MotionEvent.ACTION_MOVE, sep, 2))
        delay(50)
    }
    dispatch(
        activity,
        multi(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), toSep, 2),
    )
    delay(30)
    dispatch(activity, multi(MotionEvent.ACTION_UP, toSep, 1))
}

suspend fun injectDrag(
    activity: Activity,
    fromX: Float,
    fromY: Float,
    toX: Float,
    toY: Float,
    durationMs: Long = 800,
) {
    val downTime = nowMs()
    dispatch(activity, singleEvent(downTime, MotionEvent.ACTION_DOWN, fromX, fromY))
    val steps = (durationMs / 50).toInt().coerceAtLeast(4)
    for (i in 1..steps) {
        val x = fromX + (toX - fromX) * i / steps
        val y = fromY + (toY - fromY) * i / steps
        dispatch(activity, singleEvent(downTime, MotionEvent.ACTION_MOVE, x, y))
        delay(durationMs / steps)
    }
    dispatch(activity, singleEvent(downTime, MotionEvent.ACTION_UP, toX, toY))
}

suspend fun injectDoubleTap(activity: Activity, x: Float, y: Float) {
    repeat(2) {
        val downTime = nowMs()
        dispatch(activity, singleEvent(downTime, MotionEvent.ACTION_DOWN, x, y))
        delay(60)
        dispatch(activity, singleEvent(downTime, MotionEvent.ACTION_UP, x, y))
        delay(120)
    }
}

fun pssMb(): Double = Debug.getPss() / 1024.0

// ---------- 结果 ----------

data class BenchResult(
    val engine: Engine,
    val image: TestImage,
    val round: Int,
    val cold: Boolean,
    val firstFrameMs: Long,
    val fitSharpness: Double,
    val sharp2Ms: Long,
    val sharpness2: Double,
    val sharp4Ms: Long,
    val sharpness4: Double,
    val pinchFrames: FrameStats,
    val panFrames: FrameStats,
    val pagerFrames: FrameStats,
    val pagerMoved: Boolean,
    val peakPssMb: Double,
    val baselinePssMb: Double,
)

fun medianLong(values: List<Long>): Long =
    if (values.isEmpty()) 0 else values.sorted()[values.size / 2]

fun medianDouble(values: List<Double>): Double =
    if (values.isEmpty()) 0.0 else values.sorted()[values.size / 2]

fun formatResults(results: List<BenchResult>, header: String): String {
    val sb = StringBuilder()
    sb.appendLine(header)
    sb.appendLine("指标说明: 首帧=打开到图显示; 变清晰=捏合结束到锐度平台期; 锐度=中心区拉普拉斯方差(越大越清);")
    sb.appendLine("帧p95/最差/掉帧(>20ms) 分别为捏合/平移/翻页段; 内存=进程PSS峰值(基线). 每格为3轮中位数, 首帧另列第1轮(冷).")
    sb.appendLine()
    for (image in TEST_IMAGES) {
        sb.appendLine("== ${image.label} ==")
        for (engine in Engine.entries) {
            val rows = results.filter { it.engine == engine && it.image == image }
            if (rows.isEmpty()) {
                sb.appendLine("${engine.label}: 无数据")
                continue
            }
            val cold = rows.firstOrNull { it.cold }
            sb.appendLine(
                "${engine.label} ${engine.version}: " +
                    "首帧冷=${cold?.firstFrameMs ?: -1}ms 首帧中位=${medianLong(rows.map { it.firstFrameMs })}ms | " +
                    "锐度 完整=${"%.0f".format(medianDouble(rows.map { it.fitSharpness }))} " +
                    "2倍=${"%.0f".format(medianDouble(rows.map { it.sharpness2 }))} " +
                    "4倍=${"%.0f".format(medianDouble(rows.map { it.sharpness4 }))} | " +
                    "变清晰 2倍=${medianLong(rows.map { it.sharp2Ms })}ms 4倍=${medianLong(rows.map { it.sharp4Ms })}ms | " +
                    "帧p95 捏合=${"%.1f".format(medianDouble(rows.map { it.pinchFrames.p95Ms }))} " +
                    "平移=${"%.1f".format(medianDouble(rows.map { it.panFrames.p95Ms }))} " +
                    "翻页=${"%.1f".format(medianDouble(rows.map { it.pagerFrames.p95Ms }))} | " +
                    "最差帧=${"%.0f".format(medianDouble(rows.map { maxOf(it.pinchFrames.maxMs, it.panFrames.maxMs, it.pagerFrames.maxMs) }))}ms " +
                    "掉帧=${medianLong(rows.map { (it.pinchFrames.jank + it.panFrames.jank + it.pagerFrames.jank).toLong() })} | " +
                    "翻页成功=${rows.count { it.pagerMoved }}/${rows.size} | " +
                    "内存峰值=${"%.0f".format(medianDouble(rows.map { it.peakPssMb }))}MB" +
                    "(基线${"%.0f".format(medianDouble(rows.map { it.baselinePssMb }))})",
            )
        }
        sb.appendLine()
    }
    sb.appendLine("原始轮次:")
    for (r in results) {
        sb.appendLine(
            "${r.engine.label} ${r.image.label} 第${r.round}轮${if (r.cold) "(冷)" else ""}: " +
                "首帧=${r.firstFrameMs}ms 锐度=${"%.0f".format(r.fitSharpness)}/${"%.0f".format(r.sharpness2)}/${"%.0f".format(r.sharpness4)} " +
                "变清晰=${r.sharp2Ms}/${r.sharp4Ms}ms " +
                "p95=${"%.1f".format(r.pinchFrames.p95Ms)}/${"%.1f".format(r.panFrames.p95Ms)}/${"%.1f".format(r.pagerFrames.p95Ms)} " +
                "掉帧=${r.pinchFrames.jank + r.panFrames.jank + r.pagerFrames.jank} " +
                "翻页=${if (r.pagerMoved) "成" else "败"} 内存峰=${"%.0f".format(r.peakPssMb)}MB",
        )
    }
    return sb.toString()
}

// ---------- 共享转场逐帧画面采样 ----------

data class ScreenStats(
    val samples: Int,
    val jumpFrames: Int,
    val blankFrames: Int,
    val maxDiff: Double,
)

/**
 * 逐帧 PixelCopy 全屏降采样（180x400），算相邻帧平均绝对差。
 * diff>25 记跳变帧（正常 320ms 形变逐帧变化远小于此，突变=闪/跳/内容替换）；
 * 画面方差极低记空白/纯色帧。
 */
class ScreenSampler(private val activity: Activity) {
    @Volatile var running = false
        private set
    private var prev: IntArray? = null
    private var samples = 0
    private var jumps = 0
    private var blanks = 0
    private var maxDiff = 0.0

    suspend fun run() {
        running = true
        val decor = activity.window.decorView
        val w = 180
        val h = 400
        while (running) {
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val ok = suspendCancellableCoroutine<Boolean> { cont ->
                try {
                    PixelCopy.request(
                        activity.window,
                        Rect(0, 0, decor.width, decor.height),
                        bitmap,
                        { r -> if (cont.isActive) cont.resume(r == PixelCopy.SUCCESS) },
                        Handler(Looper.getMainLooper()),
                    )
                } catch (e: Exception) {
                    if (cont.isActive) cont.resume(false)
                }
            }
            if (ok) {
                val px = IntArray(w * h)
                bitmap.getPixels(px, 0, w, 0, 0, w, h)
                var mean = 0.0
                for (p in px) mean += ((p shr 16) and 0xFF) + ((p shr 8) and 0xFF) + (p and 0xFF)
                mean /= px.size * 3
                var variance = 0.0
                for (p in px) {
                    val g = (((p shr 16) and 0xFF) + ((p shr 8) and 0xFF) + (p and 0xFF)) / 3.0
                    variance += (g - mean) * (g - mean)
                }
                variance /= px.size
                if (variance < 4.0) blanks++
                val previous = prev
                if (previous != null && previous.size == px.size) {
                    var diff = 0.0
                    for (i in px.indices) {
                        val a = px[i]
                        val b = previous[i]
                        diff += kotlin.math.abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)) +
                            kotlin.math.abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)) +
                            kotlin.math.abs((a and 0xFF) - (b and 0xFF))
                    }
                    diff /= px.size * 3
                    if (diff > maxDiff) maxDiff = diff
                    if (diff > 25.0) jumps++
                }
                prev = px
                samples++
            }
            bitmap.recycle()
            delay(8)
        }
    }

    fun stop(): ScreenStats {
        running = false
        return ScreenStats(samples, jumps, blanks, maxDiff)
    }
}

suspend fun injectTap(activity: Activity, x: Float, y: Float) {
    val downTime = nowMs()
    dispatch(activity, singleEvent(downTime, MotionEvent.ACTION_DOWN, x, y))
    delay(60)
    dispatch(activity, singleEvent(downTime, MotionEvent.ACTION_UP, x, y))
}

// ---------- 共享转场结果 ----------

enum class SharedPath(val label: String) {
    OPEN("打开"),
    ZOOM_CLOSE("放大2倍关闭"),
    PAGE_CLOSE("翻页后关闭"),
    RAPID("快速开-关-开"),
}

/** 图片 fitted 矩形（屏幕坐标），与查看器节点同算法。 */
fun fittedRect(screenW: Int, screenH: Int, image: TestImage): android.graphics.RectF {
    val aspect = image.width.toFloat() / image.height
    val w = minOf(screenW.toFloat(), screenH * aspect)
    val h = w / aspect
    return android.graphics.RectF((screenW - w) / 2, (screenH - h) / 2, (screenW + w) / 2, (screenH + h) / 2)
}

/**
 * 两段式指标：打开形变 320ms 内逐帧 PixelCopy，找与白色背景可区分像素的包围盒（图片内容边界），
 * 与缩略图矩形→fitted 矩形线性插值的期望边界比，最大边差（px，屏幕坐标）。
 * 一段动画时内容边界应贴着期望曲线走，偏差小；两段式（容器先长、图片后长
 * 或交叉淡化）偏差大。采样约每 16ms 一帧，覆盖 500ms。
 */
suspend fun measureMorphDeviation(
    activity: Activity,
    from: android.graphics.RectF,
    to: android.graphics.RectF,
): Double {
    val decor = activity.window.decorView
    val sw = 270
    val sh = 600
    val scaleX = decor.width.toFloat() / sw
    val scaleY = decor.height.toFloat() / sh
    var maxDev = 0.0
    val t0 = nowMs()
    while (nowMs() - t0 < 500) {
        val bitmap = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        val ok = suspendCancellableCoroutine<Boolean> { cont ->
            try {
                PixelCopy.request(
                    activity.window,
                    Rect(0, 0, decor.width, decor.height),
                    bitmap,
                    { r -> if (cont.isActive) cont.resume(r == PixelCopy.SUCCESS) },
                    Handler(Looper.getMainLooper()),
                )
            } catch (e: Exception) {
                if (cont.isActive) cont.resume(false)
            }
        }
        val elapsed = nowMs() - t0
        if (ok && elapsed in 40..400) {
            val px = IntArray(sw * sh)
            bitmap.getPixels(px, 0, sw, 0, 0, sw, sh)
            // 宽度：中间横带扫描（避开关闭按钮/底部条）；高度：中间竖带扫描（避开底部条）
            var minX = sw; var maxX = -1; var minY = sh; var maxY = -1
            fun bright(x: Int, y: Int): Boolean {
                // 白底：与纯白的通道差之和 >40 判为图片内容（粉彩块差约95+，网格/文字更大）
                val p = px[y * sw + x]
                return (255 - ((p shr 16) and 0xFF)) + (255 - ((p shr 8) and 0xFF)) +
                    (255 - (p and 0xFF)) > 40
            }
            for (y in (sh * 0.4).toInt() until (sh * 0.6).toInt()) {
                for (x in 0 until sw) if (bright(x, y)) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                }
            }
            for (y in 0 until (sh * 0.88).toInt()) {
                for (x in (sw * 0.45).toInt() until (sw * 0.55).toInt()) if (bright(x, y)) {
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
            if (maxX >= 0 && maxY >= 0) {
                val t = (elapsed / 320f).coerceIn(0f, 1f)
                fun lerp(a: Float, b: Float) = a + (b - a) * t
                val dev = maxOf(
                    kotlin.math.abs(minX * scaleX - lerp(from.left, to.left)),
                    kotlin.math.abs((maxX + 1) * scaleX - lerp(from.right, to.right)),
                    kotlin.math.abs(minY * scaleY - lerp(from.top, to.top)),
                    kotlin.math.abs((maxY + 1) * scaleY - lerp(from.bottom, to.bottom)),
                ).toDouble()
                if (dev > maxDev) maxDev = dev
            }
        }
        bitmap.recycle()
        delay(8)
    }
    return maxDev
}

data class SharedResult(
    val engine: Engine,
    val image: TestImage,
    val path: SharedPath,
    val round: Int,
    val success: Boolean,
    val frames: FrameStats,
    val screen: ScreenStats,
    val landingDevPx: Double,
    val openSharpness: Double,
    val morphDevPx: Double = -1.0,
)

fun formatSharedResults(results: List<SharedResult>, header: String): String {
    val sb = StringBuilder()
    sb.appendLine(header)
    sb.appendLine("指标说明: 帧p95/最差/掉帧(>20ms)=转场全程Choreographer帧间隔; 跳变帧=逐帧画面平均差>25的帧数;")
    sb.appendLine("空白帧=画面近纯色的采样帧数; 落点偏差=关闭后源缩略图边界与关闭前边界最大边差(px,测网格落点稳定性;overlay绘制落点由跳变/空白帧反映);")
    sb.appendLine("打开锐度=打开后中心区拉普拉斯方差(子采样变清晰后); 形变偏差=打开时逐帧图片内容边界与期望插值边界最大边差px(两段式越大,一段动画应小,仅打开路径); 每格3轮中位数, 成功为成功轮数/3.")
    sb.appendLine()
    for (image in TEST_IMAGES.filter { it.asset != "long.jpg" }) {
        sb.appendLine("== ${image.label} ==")
        for (engine in Engine.entries) {
            for (path in SharedPath.entries) {
                val rows = results.filter { it.engine == engine && it.image == image && it.path == path }
                if (rows.isEmpty()) continue
                sb.appendLine(
                    "${engine.label} ${engine.version} ${path.label}: 成功=${rows.count { it.success }}/${rows.size} | " +
                        "帧p95=${"%.1f".format(medianDouble(rows.map { it.frames.p95Ms }))}ms " +
                        "最差=${"%.0f".format(medianDouble(rows.map { it.frames.maxMs }))}ms " +
                        "掉帧=${medianLong(rows.map { it.frames.jank.toLong() })} 采样帧=${medianLong(rows.map { it.frames.frames.toLong() })} | " +
                        "跳变帧=${medianLong(rows.map { it.screen.jumpFrames.toLong() })} " +
                        "空白帧=${medianLong(rows.map { it.screen.blankFrames.toLong() })} " +
                        "最大帧差=${"%.1f".format(medianDouble(rows.map { it.screen.maxDiff }))} | " +
                        "落点偏差=${"%.0f".format(medianDouble(rows.map { it.landingDevPx }))}px | " +
                        "打开锐度=${"%.0f".format(medianDouble(rows.map { it.openSharpness }))} " +
                        "形变偏差=${"%.0f".format(medianDouble(rows.map { it.morphDevPx }))}px",
                )
            }
        }
        sb.appendLine()
    }
    sb.appendLine("原始轮次:")
    for (r in results) {
        sb.appendLine(
            "${r.engine.label} ${r.image.label} ${r.path.label} 第${r.round}轮: " +
                "${if (r.success) "成" else "败"} p95=${"%.1f".format(r.frames.p95Ms)} 最差=${"%.0f".format(r.frames.maxMs)} " +
                "掉帧=${r.frames.jank} 跳变=${r.screen.jumpFrames} 空白=${r.screen.blankFrames} " +
                "落点=${"%.0f".format(r.landingDevPx)}px 锐度=${"%.0f".format(r.openSharpness)} 形变偏差=${"%.0f".format(r.morphDevPx)}px",
        )
    }
    return sb.toString()
}
