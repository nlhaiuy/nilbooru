package com.nlhaiuy.nilbooru

import android.view.Choreographer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 页面切换闪烁测试工具：切换事件（切 tab/排序/筛选/搜索）打标记，
 * 随后 1.5 秒逐帧记录帧间隔与网格条目数，区分两种闪烁：
 * - 空帧：条目数掉到 0 再回来（新流首帧无数据）
 * - 掉帧：条目数没空，但帧间隔远超刷新周期（主线程卡顿）
 * 只在事件窗口内挂 Choreographer 回调，平时零开销；结果在设置里看/复制。
 */
object FlickerProbe {
    private const val WINDOW_MS = 1500L
    private const val MAX_EVENTS = 50

    /** 网格当前条目数，由组合层 SideEffect 写入，帧回调只读。 */
    @Volatile
    var itemCount: Int = -1

    data class Frame(val atMs: Double, val intervalMs: Double, val count: Int)

    class Event(
        val label: String,
        val wallTimeMs: Long,
        val startNs: Long,
        val beforeCount: Int,
    ) {
        val frames = mutableListOf<Frame>()
    }

    private val events = ArrayDeque<Event>()
    private var running = false
    private var lastFrameNs = 0L

    /** 切换发生时调用（主线程）。 */
    fun mark(label: String) {
        val event = Event(label, System.currentTimeMillis(), System.nanoTime(), itemCount)
        synchronized(events) {
            events.addLast(event)
            while (events.size > MAX_EVENTS) events.removeFirst()
        }
        if (!running) {
            running = true
            lastFrameNs = 0L
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNs: Long) {
            val intervalMs = if (lastFrameNs == 0L) 0.0
            else (frameTimeNs - lastFrameNs) / 1_000_000.0
            lastFrameNs = frameTimeNs
            val count = itemCount
            var active = false
            synchronized(events) {
                for (event in events) {
                    val atMs = (frameTimeNs - event.startNs) / 1_000_000.0
                    if (atMs in 0.0..WINDOW_MS.toDouble()) {
                        event.frames.add(Frame(atMs, intervalMs, count))
                        active = true
                    }
                }
            }
            if (active) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                running = false
            }
        }
    }

    fun clear() = synchronized(events) { events.clear() }

    fun count(): Int = synchronized(events) { events.size }

    fun report(): String {
        val snapshot = synchronized(events) { events.toList() }
        if (snapshot.isEmpty()) return "无记录：切 tab/排序/筛选后回来查看。"
        val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
        val sb = StringBuilder()
        sb.appendLine("闪烁探针报告（窗口 ${WINDOW_MS}ms/事件，共 ${snapshot.size} 条，只列最近 20 条）")
        sb.appendLine("判读：空帧>0 = 新流首帧无数据；空帧=0 但最大帧间隔大 = 掉帧卡顿")
        for (event in snapshot.takeLast(20)) {
            val frames = event.frames
            val empty = frames.count { it.count == 0 }
            val minCount = frames.minOfOrNull { it.count } ?: -1
            val maxInterval = frames.maxOfOrNull { it.intervalMs } ?: 0.0
            val over34 = frames.count { it.intervalMs > 34.0 }
            val over50 = frames.count { it.intervalMs > 50.0 }
            val firstNonEmpty = frames.firstOrNull { it.count > 0 }?.atMs
            sb.appendLine()
            sb.appendLine(
                "[${timeFmt.format(Date(event.wallTimeMs))}] ${event.label} " +
                    "切换前条目=${event.beforeCount} 帧数=${frames.size} " +
                    "空帧=$empty 最小条目=$minCount " +
                    "首个非空=${firstNonEmpty?.let { "%.1fms".format(it) } ?: "无"} " +
                    "最大帧间隔=${"%.1f".format(maxInterval)}ms >34ms=$over34 >50ms=$over50",
            )
            sb.appendLine(
                frames.take(40).joinToString(" ") {
                    "+%.0fms/%.0fms/n=%d".format(it.atMs, it.intervalMs, it.count)
                },
            )
        }
        return sb.toString()
    }
}
