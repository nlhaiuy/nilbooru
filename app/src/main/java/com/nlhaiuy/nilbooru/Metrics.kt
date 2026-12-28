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

fun nowMs(): Long = SystemClock.elapsedRealtime()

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
