package com.nlhaiuy.nilbooru

import android.view.Choreographer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * 页面切换闪烁测试工具：切换事件（切 tab/排序/筛选/搜索）打标记，
 * 随后 1.5 秒逐帧记录，区分四种闪烁：
 * - 空帧：网格条目数掉到 0 再回来（新流首帧无数据）
 * - 掉帧：条目数没空，但帧间隔远超刷新周期（主线程卡顿）
 * - 图片闪/占位闪：可见卡片图片回到加载中/占位（底色）再显示，
 *   含已显示过的图片重新加载（重载次数）
 * - 高度跳：可见卡片高度变化/可见高度总和逐帧跳变（布局跳动）
 * 只在事件窗口内挂 Choreographer 回调；卡片状态登记是常驻的
 * 轻量写入（状态变化时才写），平时不逐帧采样。结果在设置里看/复制。
 */
object FlickerProbe {
    private const val WINDOW_MS = 1500L
    private const val MAX_EVENTS = 50
    private const val MAX_EVER_SHOWN = 4000

    /** 网格当前条目数，由组合层 SideEffect 写入，帧回调只读。 */
    @Volatile
    var itemCount: Int = -1

    enum class ImgState { LOADING, SHOWN, ERROR, NO_PREVIEW }

    private class Card(
        var state: ImgState,
        var visible: Boolean = false,
        var heightPx: Int = 0,
    )

    private val cards = HashMap<Long, Card>()
    private val everShown = LinkedHashSet<Long>()

    // 累计计数（帧快照记累计值，报告按事件窗口取差值）
    private var loadStarts = 0
    private var reloads = 0
    private var heightChanges = 0
    private var maxHeightDeltaPx = 0

    /** 卡片图片状态变化（组合层 AsyncImage 回调，主线程）。 */
    fun cardState(postId: Long, state: ImgState) {
        synchronized(cards) {
            val card = cards.getOrPut(postId) { Card(state) }
            if (state == ImgState.LOADING && card.state != ImgState.LOADING) {
                loadStarts++
                // 显示过又回到加载中 = 图片重载（切页回来闪占位的那一下）
                if (postId in everShown) reloads++
            }
            if (state == ImgState.SHOWN) {
                everShown.add(postId)
                while (everShown.size > MAX_EVER_SHOWN) {
                    val it = everShown.iterator()
                    it.next(); it.remove()
                }
            }
            card.state = state
        }
    }

    /** 卡片是否与窗口相交（onGloballyPositioned，只在变化时调用）。 */
    fun cardVisible(postId: Long, visible: Boolean) {
        synchronized(cards) {
            cards.getOrPut(postId) { Card(ImgState.LOADING) }.visible = visible
        }
    }

    /** 卡片高度（onSizeChanged）；同卡高度变了记一次布局跳动。 */
    fun cardHeight(postId: Long, heightPx: Int) {
        if (heightPx <= 0) return
        synchronized(cards) {
            val card = cards.getOrPut(postId) { Card(ImgState.LOADING) }
            if (card.heightPx > 0 && card.heightPx != heightPx) {
                heightChanges++
                val delta = abs(heightPx - card.heightPx)
                if (delta > maxHeightDeltaPx) maxHeightDeltaPx = delta
            }
            card.heightPx = heightPx
        }
    }

    /** 卡片离开组合（切页销毁/滚出回收）：不再计入可见。 */
    fun cardGone(postId: Long) {
        synchronized(cards) { cards.remove(postId) }
    }

    /** 可见卡片聚合快照。占位 = 未显示图片的可见卡（加载中+失败+无预览）。 */
    data class ImgSnapshot(
        val visible: Int,
        val shown: Int,
        val loading: Int,
        val placeholder: Int,
        val heightSumPx: Int,
        val loadStarts: Int,
        val reloads: Int,
        val heightChanges: Int,
    )

    private fun snapshot(): ImgSnapshot = synchronized(cards) {
        var visible = 0; var shown = 0; var loading = 0; var heightSum = 0
        for (card in cards.values) {
            if (!card.visible) continue
            visible++
            heightSum += card.heightPx
            when (card.state) {
                ImgState.SHOWN -> shown++
                ImgState.LOADING -> loading++
                else -> Unit
            }
        }
        ImgSnapshot(
            visible, shown, loading, visible - shown, heightSum,
            loadStarts, reloads, heightChanges,
        )
    }

    data class Frame(
        val atMs: Double,
        val intervalMs: Double,
        val count: Int,
        val img: ImgSnapshot,
    )

    class Event(
        val label: String,
        val wallTimeMs: Long,
        val startNs: Long,
        val beforeCount: Int,
        val beforeImg: ImgSnapshot,
    ) {
        val frames = mutableListOf<Frame>()
    }

    private val events = ArrayDeque<Event>()
    private var running = false
    private var lastFrameNs = 0L

    /** 切换发生时调用（主线程）。 */
    fun mark(label: String) {
        val event = Event(
            label, System.currentTimeMillis(), System.nanoTime(), itemCount, snapshot(),
        )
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
            val img = snapshot()
            var active = false
            synchronized(events) {
                for (event in events) {
                    val atMs = (frameTimeNs - event.startNs) / 1_000_000.0
                    if (atMs in 0.0..WINDOW_MS.toDouble()) {
                        event.frames.add(Frame(atMs, intervalMs, count, img))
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
        sb.appendLine(
            "判读：空帧>0=新流首帧无数据；最大帧间隔大=掉帧；" +
                "占位峰值>0/重载>0=图片闪占位；高度变化>0/高度和跳变大=布局跳",
        )
        sb.appendLine("帧明细：+时刻/帧间隔/n=条目 v=可见 s=已显示 l=加载中 p=占位 h=可见高度和px")
        for (event in snapshot.takeLast(20)) {
            val frames = event.frames
            val empty = frames.count { it.count == 0 }
            val minCount = frames.minOfOrNull { it.count } ?: -1
            val maxInterval = frames.maxOfOrNull { it.intervalMs } ?: 0.0
            val over34 = frames.count { it.intervalMs > 34.0 }
            val over50 = frames.count { it.intervalMs > 50.0 }
            val firstNonEmpty = frames.firstOrNull { it.count > 0 }?.atMs
            // 图片层
            val b = event.beforeImg
            val last = frames.lastOrNull()?.img ?: b
            val placeholderPeak = frames.maxOfOrNull { it.img.placeholder } ?: 0
            val loadingPeak = frames.maxOfOrNull { it.img.loading } ?: 0
            val shownMin = frames.minOfOrNull { it.img.shown } ?: 0
            val visibleMin = frames.minOfOrNull { it.img.visible } ?: 0
            val placeholderFrames = frames.count { it.img.placeholder > 0 }
            val firstAllShown = frames.firstOrNull {
                it.img.visible > 0 && it.img.placeholder == 0
            }?.atMs
            val heightJumpMax = frames.zipWithNext { a, c ->
                abs(c.img.heightSumPx - a.img.heightSumPx)
            }.maxOrNull() ?: 0
            sb.appendLine()
            sb.appendLine(
                "[${timeFmt.format(Date(event.wallTimeMs))}] ${event.label} " +
                    "切换前条目=${event.beforeCount} 帧数=${frames.size} " +
                    "空帧=$empty 最小条目=$minCount " +
                    "首个非空=${firstNonEmpty?.let { "%.1fms".format(it) } ?: "无"} " +
                    "最大帧间隔=${"%.1f".format(maxInterval)}ms >34ms=$over34 >50ms=$over50",
            )
            sb.appendLine(
                "  图片层 切换前可见=${b.visible} 已显示=${b.shown} 占位=${b.placeholder} | " +
                    "窗口内可见最小=$visibleMin 已显示最小=$shownMin " +
                    "加载中峰值=$loadingPeak 占位峰值=$placeholderPeak 占位帧=$placeholderFrames " +
                    "首个全显示=${firstAllShown?.let { "%.1fms".format(it) } ?: "无"} " +
                    "新加载=${last.loadStarts - b.loadStarts} 重载=${last.reloads - b.reloads} " +
                    "高度变化=${last.heightChanges - b.heightChanges} 高度和最大跳变=${heightJumpMax}px",
            )
            sb.appendLine(
                frames.take(40).joinToString(" ") {
                    "+%.0f/%.0f/n=%d/v=%d/s=%d/l=%d/p=%d/h=%d".format(
                        it.atMs, it.intervalMs, it.count,
                        it.img.visible, it.img.shown, it.img.loading,
                        it.img.placeholder, it.img.heightSumPx,
                    )
                },
            )
        }
        return sb.toString()
    }
}
