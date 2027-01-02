package com.nlhaiuy.nilbooru

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.metrics.performance.FrameData
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/**
 * 页面切换闪烁测试工具：切换事件（切 tab/排序/筛选/搜索）打标记，
 * 随后 1.5 秒逐帧记录，区分四种闪烁：
 * - 空帧：网格条目数掉到 0 再回来（新流首帧无数据）
 * - 掉帧：条目数没空，但帧间隔远超刷新周期（主线程卡顿）
 * - 图片闪：可见有预览卡片回到加载中，含已显示过的图片重新加载
 *   （重载次数）。无预览/失败卡不计入——它们恒为文字占位，
 *   计入会污染指标（旧版占位帧误判来源，已删）。
 * - 高度跳：同一帖卡片高度变化（可见高度总和随可见集变化，
 *   不是跳动指标，旧版已删）。
 * 另有滑动记录：滑动中 index 变化样本 + 条目数变化 + 卡片高度
 * 变化 + append 状态变化，同一时间轴对齐，判读滑动跳位与
 * 加载下一页/高度变化是否同刻。只记原始事件，不下跳位结论。
 * 帧统计走官方 JankStats（MainActivity createAndTrack，帧时长/
 * isJank 由库按刷新率判定）；领域记录（卡片/表头/滚动/重按）
 * 保留自有登记，帧回调时与领域快照同刻对齐。JankStats 只报
 * 真实绘制帧（不像 Choreographer 回调自激发生成帧），静态
 * 窗口帧数少是如实记录。结果在设置里看/复制。
 */
/**
 * 跳列消融开关（测试版）：一次装好、组合翻着测。
 * fixedColumns=Fixed(2) 代替 Adaptive；noFooter=去掉
 * FullLine footer；noShared=卡片不挂 sharedBounds；
 * staticData=静态快照列表代替 Paging。
 */
object Ablation {
    var fixedColumns by mutableStateOf(false)
    var noFooter by mutableStateOf(false)
    var noShared by mutableStateOf(false)
    var staticData by mutableStateOf(false)
    var bareGrid by mutableStateOf(false)
    // 裸网格加回层（逐层加回定位）
    var addHolder by mutableStateOf(false)
    var addPager by mutableStateOf(false)
    var addPull by mutableStateOf(false)
    var addPadding by mutableStateOf(false)
    var addRealCard by mutableStateOf(false)
    var deterministic by mutableStateOf(false)
    var jumpAlert by mutableStateOf<String?>(null)
    var jumpAlertAt by mutableStateOf(0L)
    var jumpTotal by mutableStateOf(0)

    fun load(mask: Int) {
        fixedColumns = mask and 1 != 0
        noFooter = mask and 2 != 0
        noShared = mask and 4 != 0
        staticData = mask and 8 != 0
        bareGrid = mask and 16 != 0
        addHolder = mask and 32 != 0
        addPager = mask and 64 != 0
        addPull = mask and 128 != 0
        addPadding = mask and 256 != 0
        addRealCard = mask and 512 != 0
        deterministic = mask and 1024 != 0
    }

    fun mask(): Int =
        (if (fixedColumns) 1 else 0) or (if (noFooter) 2 else 0) or
            (if (noShared) 4 else 0) or (if (staticData) 8 else 0) or (if (bareGrid) 16 else 0) or (if (addHolder) 32 else 0) or
            (if (addPager) 64 else 0) or (if (addPull) 128 else 0) or
            (if (addPadding) 256 else 0) or (if (addRealCard) 512 else 0) or (if (deterministic) 1024 else 0)

    fun combo(): String = buildString {
        append(if (fixedColumns) "Fixed2" else "Adaptive")
        if (noFooter) append("+无footer")
        if (noShared) append("+无共享")
        if (staticData) append("+静态")
        if (bareGrid) append("+裸网格")
        if (addHolder) append("+holder")
        if (addPager) append("+pager")
        if (addPull) append("+下拉")
        if (addPadding) append("+padding")
        if (addRealCard) append("+真卡")
        if (deterministic) append("+确定性")
    }
}

object FlickerProbe {
    private val TIME_FMT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm:ss.SSS", Locale.US)
            .withZone(ZoneId.systemDefault())
    private val FILE_FMT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.US)
            .withZone(ZoneId.systemDefault())
    private const val WINDOW_MS = 1500L
    private const val MAX_EVENTS = 50
    private const val MAX_EVER_SHOWN = 4000

    /** 网格当前条目数，由组合层 SideEffect 写入，帧回调只读。
     *  变化记入滑动记录（append/刷新/筛选增删的时刻）。 */
    @Volatile
    var itemCount: Int = -1
        set(value) {
            val old = field
            field = value
            if (enabled && old >= 0 && value != old) {
                scrollLogLine("条目数 $old->$value index=$scrollIndex offset=${scrollOffset}px")
            }
        }

    /** 网格首个可见项 index/offset，由组合层 snapshotFlow 写入，帧回调只读。 */
    @Volatile
    var scrollIndex: Int = -1

    @Volatile
    var scrollOffset: Int = 0

    @Volatile
    var scrolling: Boolean = false
        set(value) {
            if (enabled && value != field) {
                scrollLogLine(if (value) "滑动开始 index=$scrollIndex" else "滑动结束 index=$scrollIndex offset=${scrollOffset}px")
            }
            field = value
        }

    fun scroll(index: Int, offset: Int) {
        if (!enabled) return
        if (scrolling && index != scrollIndex) {
            scrollLogLine("滑动样本 index $scrollIndex->$index offset=${offset}px 条目=$itemCount")
        }
        scrollIndex = index
        scrollOffset = offset
    }

    /** append 状态变化（组合层 SideEffect 写入）：加载下一页的起止时刻。 */
    @Volatile
    var lastAppendState: String? = null
        private set

    /** 确定性窗口当前组合卡数（缓冲含屏外），慢帧记录同刻对照。 */
    @Volatile
    var detWindowCards: Int = -1
    fun appendState(state: String) {
        if (!enabled || state == lastAppendState) return
        val old = lastAppendState
        lastAppendState = state
        if (old != null) {
            scrollLogLine("append $old->$state index=$scrollIndex 条目=$itemCount")
        }
    }

    // 滑动记录：原始事件同一时间轴，不自动判跳位（快速滑动 index
    // 本就大步变化，自动标记会误判）。
    private val scrollLog = ArrayDeque<String>()
    private fun scrollLogLine(message: String) {
        if (!detectionActive) return
        val stamp = TIME_FMT.format(Instant.now())
        synchronized(scrollLog) {
            scrollLog.addLast("[$stamp] $message")
            while (scrollLog.size > 300) scrollLog.removeFirst()
        }
    }
    fun scrollLogCount(): Int = synchronized(scrollLog) { scrollLog.size }

    /**
     * 探针开关（设置页，Prefs 持久化）：关时 mark/登记全部零记录。
     * 快照状态背衬：组合层读 enabled 时订阅，开关切换只重组
     * 读它的作用域（探针采样 effect/无预览登记），不靠常挂回调。
     */
    private val enabledState = mutableStateOf(true)

    /** 开关变化监听（MainActivity 启停 JankStats 跟踪）。 */
    @Volatile
    var onEnabledChange: ((Boolean) -> Unit)? = null

    /** 跳位检测：探针开，或任一消融开关开（消融不依赖探针）。 */
    val detectionActive: Boolean get() = enabled || Ablation.mask() != 0

    var enabled: Boolean
        get() = enabledState.value
        set(value) {
            if (enabledState.value == value) return
            enabledState.value = value
            if (!value) {
                clear()
                synchronized(cards) { cards.clear(); headers.clear() }
            }
            onEnabledChange?.invoke(value)
        }

    /** 活动网格离开组合：可见卡登记全部失效，不留陈旧可见集。 */
    fun clearVisibleCards() {
        synchronized(cards) { cards.values.forEach { it.visible = false } }
    }

    enum class ImgState { LOADING, SHOWN, ERROR, NO_PREVIEW }

    private class Card(
        var state: ImgState,
        var visible: Boolean = false,
        var heightPx: Int = 0,
        var column: Int = -1,
        var xPx: Int = 0,
        var yPx: Int = 0,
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
        if (!enabled) return
        synchronized(cards) {
            val existed = postId in cards
            val card = cards.getOrPut(postId) { Card(state) }
            if (state == ImgState.LOADING && (!existed || card.state != ImgState.LOADING)) {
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

    /** 卡片是否可见（网格 layoutInfo 派生，只在变化时调用）。 */
    fun cardVisible(postId: Long, visible: Boolean) {
        if (!detectionActive) return
        synchronized(cards) {
            cards.getOrPut(postId) { Card(ImgState.LOADING) }.visible = visible
        }
    }

    /** 可见卡位置（网格 layoutInfo 的 lane/offset 派生）：列号/x/y 静默更新，
     *  同一帖列号变化记换列事件进滑动时间轴，与条目数/append/
     *  高度变化同刻对照。不可见时不记，避免滚出回收误判换列。 */
    /** 切换网格引擎时清列记录，避免拿旧引擎列号比新引擎误报。 */
    fun resetCardColumns() {
        synchronized(cards) { cards.values.forEach { it.column = -1; it.visible = false } }
    }

    fun cardPosition(postId: Long, column: Int, xPx: Int, yPx: Int) {
        if (!detectionActive) return
        synchronized(cards) {
            val card = cards.getOrPut(postId) { Card(ImgState.LOADING) }
            if (card.visible && card.column >= 0 && column >= 0 && card.column != column) {
                scrollLogLine(
                    "换列 post=$postId 列${card.column}->列$column " +
                        "x=${card.xPx}->${xPx}px y=${yPx}px index=$scrollIndex 条目=$itemCount 组合=${Ablation.combo()}",
                )
                jumpDetected("跳列")
            }
            card.column = column
            card.xPx = xPx
            card.yPx = yPx
        }
    }

    /** 位置跳动当场提醒：不限滚动状态（翻转常在滑动停稳后
     *  的布局帧才被采样到），2 秒内合并。 */
    fun jumpDetected(kind: String) {
        Ablation.jumpTotal++
        val now = System.currentTimeMillis()
        if (now - Ablation.jumpAlertAt > 2000) {
            Ablation.jumpAlertAt = now
            Ablation.jumpAlert =
                "$kind！累计 ${Ablation.jumpTotal} 次 · ${Ablation.combo()} · index=$scrollIndex"
        }
    }

    /** 同列上下窜：y 变化扣除整体滚动位移后的残差超阈值。 */
    fun positionJump(postId: Long, residualPx: Int) {
        if (!detectionActive) return
        scrollLogLine(
            "位置跳 post=$postId 残差=${residualPx}px index=$scrollIndex 条目=$itemCount 组合=${Ablation.combo()}",
        )
        jumpDetected("位置跳")
    }

    /** 卡片高度（网格 layoutInfo size 派生）；同卡高度变了记一次布局跳动。 */
    fun cardHeight(postId: Long, heightPx: Int) {
        if (!enabled || heightPx <= 0) return
        synchronized(cards) {
            val card = cards.getOrPut(postId) { Card(ImgState.LOADING) }
            if (card.heightPx > 0 && card.heightPx != heightPx) {
                heightChanges++
                val delta = abs(heightPx - card.heightPx)
                if (delta > maxHeightDeltaPx) maxHeightDeltaPx = delta
                scrollLogLine("卡片高度变化 post=$postId ${card.heightPx}->${heightPx}px index=$scrollIndex")
            }
            card.heightPx = heightPx
        }
    }

    /** 卡片离开组合（切页销毁/滚出回收）：不再计入可见。 */
    fun cardGone(postId: Long) {
        synchronized(cards) { cards.remove(postId) }
    }

    // 收藏页表头（收藏分组/保存的搜索）：高度/条目数/出现消失，
    // 与 feed 条目数同帧采样，区分表头跳动与 feed 空缺。
    private class Header(var heightPx: Int = 0, var count: Int = -1)
    private val headers = HashMap<String, Header>()
    private var headerHeightChanges = 0

    /** 表头高度或条目数变化（count=-1 表示加载中/未知）。 */
    fun header(name: String, heightPx: Int, count: Int) {
        if (!enabled) return
        synchronized(cards) {
            val h = headers.getOrPut(name) { Header() }
            if (h.heightPx > 0 && heightPx > 0 && h.heightPx != heightPx) {
                headerHeightChanges++
            }
            if (heightPx > 0) h.heightPx = heightPx
            h.count = count
        }
    }

    fun headerGone(name: String) {
        synchronized(cards) { headers.remove(name) }
    }

    /** 可见卡片聚合快照。只计有预览的卡：无预览/失败恒为文字，
     *  计入会让指标恒不为零、误判闪烁。 */
    data class ImgSnapshot(
        val visible: Int,
        val shown: Int,
        val loading: Int,
        val loadStarts: Int,
        val reloads: Int,
        val heightChanges: Int,
        val headerHeightPx: Int = 0,
        val groupCount: Int = -1,
        val savedCount: Int = -1,
        val headerHeightChanges: Int = 0,
    )

    private fun snapshot(): ImgSnapshot = synchronized(cards) {
        var visible = 0; var shown = 0; var loading = 0
        for (card in cards.values) {
            if (!card.visible) continue
            when (card.state) {
                ImgState.SHOWN -> { visible++; shown++ }
                ImgState.LOADING -> { visible++; loading++ }
                else -> Unit
            }
        }
        ImgSnapshot(
            visible, shown, loading,
            loadStarts, reloads, heightChanges,
            headerHeightPx = headers.values.sumOf { it.heightPx },
            groupCount = headers["favgroups"]?.count ?: -1,
            savedCount = headers["savedsearches"]?.count ?: -1,
            headerHeightChanges = headerHeightChanges,
        )
    }

    data class Frame(
        val atMs: Double,
        /** JankStats 帧 UI 时长（非 vsync 间隔）。 */
        val durationMs: Double,
        val isJank: Boolean,
        val count: Int,
        val img: ImgSnapshot,
        val scrollIndex: Int,
        val scrollOffset: Int,
    )

    class Event(
        val label: String,
        val wallTimeMs: Long,
        val startNs: Long,
        val beforeCount: Int,
        val beforeImg: ImgSnapshot,
        val beforeScrollIndex: Int,
        val beforeScrollOffset: Int,
    ) {
        val frames = mutableListOf<Frame>()
    }

    private val events = ArrayDeque<Event>()

    /** 切换发生时调用（主线程）。 */
    fun mark(label: String) {
        if (!enabled) return
        val event = Event(
            label, System.currentTimeMillis(), System.nanoTime(), itemCount, snapshot(),
            scrollIndex, scrollOffset,
        )
        synchronized(events) {
            events.addLast(event)
            while (events.size > MAX_EVENTS) events.removeFirst()
        }
    }

    /**
     * JankStats 帧回调（MainActivity 挂 window）：帧时长/isJank
     * 用库的判定，时刻用回调到达时间与事件窗口对齐（帧完成后
     * 回调，时刻略晚于帧起始，声明），同刻采样领域快照
     * （条目数/图片层/滚动位置）。探针关时零记录。
     */
    private var lastDetFrameLogMs = 0L

    fun onFrame(frameData: FrameData) {
        if (!enabled) return
        val nowNs = System.nanoTime()
        // 确定性模式慢帧：阻力段与顺段对照（index/offset/append/
        // 窗口卡数同刻）。>34ms 全记，20-34ms 最多 100ms 一条，
        // 防滚动记录被帧行淹没。只记原始量，不下结论。
        if (Ablation.deterministic) {
            val durationMs = frameData.frameDurationUiNanos / 1_000_000.0
            val nowMs = System.currentTimeMillis()
            if (durationMs > 34.0 || (durationMs > 20.0 && nowMs - lastDetFrameLogMs > 100)) {
                lastDetFrameLogMs = nowMs
                scrollLogLine(
                    "确定性慢帧 时长=${"%.1f".format(durationMs)}ms jank=${frameData.isJank} " +
                        "index=$scrollIndex offset=${scrollOffset}px 条目=$itemCount " +
                        "append=$lastAppendState 窗口卡=$detWindowCards 滑动中=$scrolling",
                )
            }
        }
        val count = itemCount
        val img = snapshot()
        synchronized(events) {
            for (event in events) {
                val atMs = (nowNs - event.startNs) / 1_000_000.0
                if (atMs in 0.0..WINDOW_MS.toDouble()) {
                    event.frames.add(
                        Frame(
                            atMs = atMs,
                            durationMs = frameData.frameDurationUiNanos / 1_000_000.0,
                            isJank = frameData.isJank,
                            count = count,
                            img = img,
                            scrollIndex = scrollIndex,
                            scrollOffset = scrollOffset,
                        ),
                    )
                }
            }
        }
    }

    // 重按测试：底栏 onSelected 回调/回顶请求/执行逐条记录，
    // 判读重按已选 tab 时回调是否触发、请求是否发出并执行。
    private val retapLog = ArrayDeque<String>()

    fun retap(message: String) {
        if (!enabled) return
        val stamp = TIME_FMT.format(Instant.now())
        synchronized(retapLog) {
            retapLog.addLast("[$stamp] $message")
            while (retapLog.size > 100) retapLog.removeFirst()
        }
    }

    fun retapCount(): Int = synchronized(retapLog) { retapLog.size }

    // 收藏页掉帧记录：切到收藏页/切收藏分段的帧间隔已由事件窗口
    // （mark + JankStats）记录；这里补组合相关原始事件——哪一页
    // 何时组合/离开组合、组合耗时近似、分组/保存搜索/收藏帖条目数，
    // 与事件窗口同时间轴对照，改前改后可比（改前三段同屏组合，
    // 改后只组合当前页）。只记原始事件，不下卡顿结论。
    private val favLog = ArrayDeque<String>()

    fun fav(message: String) {
        if (!enabled) return
        val stamp = TIME_FMT.format(Instant.now())
        synchronized(favLog) {
            favLog.addLast("[$stamp] $message")
            while (favLog.size > 200) favLog.removeFirst()
        }
    }

    fun favCount(): Int = synchronized(favLog) { favLog.size }

    fun clear() {
        synchronized(events) { events.clear() }
        synchronized(retapLog) { retapLog.clear() }
        synchronized(scrollLog) { scrollLog.clear() }
        synchronized(favLog) { favLog.clear() }
    }

    fun count(): Int = synchronized(events) { events.size }

    /**
     * 报告保存到下载目录（文件名带时间），返回相对路径，失败 null。
     * MediaStore 样板走 [writeTextToDownloads] 统一入口；suspend，
     * 调用方在 IO 线程跑，不在点击主线程做 MediaStore IO。
     */
    suspend fun saveToDownloads(context: Context): String? {
        val stamp = FILE_FMT.format(Instant.now())
        val name = "nilbooru-flicker-$stamp.txt"
        return runCatching {
            writeTextToDownloads(context, name, report())
            "Download/$name"
        }.getOrNull()
    }

    fun report(): String {
        val snapshot = synchronized(events) { events.toList() }
        val retaps = synchronized(retapLog) { retapLog.toList() }
        val scrolls = synchronized(scrollLog) { scrollLog.toList() }
        val favs = synchronized(favLog) { favLog.toList() }
        if (snapshot.isEmpty() && retaps.isEmpty() && scrolls.isEmpty() && favs.isEmpty()) return "无记录：切 tab/排序/筛选或滑动瀑布流后回来查看。"
        val timeFmt = TIME_FMT
        val sb = StringBuilder()
        sb.appendLine("闪烁探针报告（窗口 ${WINDOW_MS}ms/事件，共 ${snapshot.size} 条，只列最近 20 条）")
        sb.appendLine(
            "判读：空帧>0=新流首帧无数据；jank帧>0=JankStats 判定掉帧（帧时长超刷新预算）；" +
                "加载中峰值>0=切换后有图在加载，重载>0=显示过的图重新加载（闪的直接证据）；" +
                "高度变化>0=同一帖卡片高度变了。无预览/失败卡不计入图片层。",
        )
        sb.appendLine("帧明细：+时刻/帧时长UI/n=条目 v=可见有预览 s=已显示 l=加载中 hd=表头高px g=分组数 i=首个可见index o=offsetpx")
        for (event in snapshot.takeLast(20)) {
            val frames = event.frames
            val empty = frames.count { it.count == 0 }
            val minCount = frames.minOfOrNull { it.count } ?: -1
            val maxDuration = frames.maxOfOrNull { it.durationMs } ?: 0.0
            val jankFrames = frames.count { it.isJank }
            val over34 = frames.count { it.durationMs > 34.0 }
            val over50 = frames.count { it.durationMs > 50.0 }
            val firstNonEmpty = frames.firstOrNull { it.count > 0 }?.atMs
            // 图片层
            val b = event.beforeImg
            val last = frames.lastOrNull()?.img ?: b
            val loadingPeak = frames.maxOfOrNull { it.img.loading } ?: 0
            val shownMin = frames.minOfOrNull { it.img.shown } ?: 0
            val visibleMin = frames.minOfOrNull { it.img.visible } ?: 0
            val firstAllShown = frames.firstOrNull {
                it.img.visible > 0 && it.img.loading == 0
            }?.atMs
            sb.appendLine()
            sb.appendLine(
                "[${timeFmt.format(Instant.ofEpochMilli(event.wallTimeMs))}] ${event.label} " +
                    "切换前条目=${event.beforeCount} 帧数=${frames.size} " +
                    "空帧=$empty 最小条目=$minCount " +
                    "首个非空=${firstNonEmpty?.let { "%.1fms".format(it) } ?: "无"} " +
                    "jank帧=$jankFrames 最大帧时长=${"%.1f".format(maxDuration)}ms >34ms=$over34 >50ms=$over50",
            )
            sb.appendLine(
                "  图片层 切换前可见=${b.visible} 已显示=${b.shown} 加载中=${b.loading} | " +
                    "窗口内可见最小=$visibleMin 已显示最小=$shownMin " +
                    "加载中峰值=$loadingPeak " +
                    "首个全显示=${firstAllShown?.let { "%.1fms".format(it) } ?: "无"} " +
                    "新加载=${last.loadStarts - b.loadStarts} 重载=${last.reloads - b.reloads} " +
                    "高度变化=${last.heightChanges - b.heightChanges}",
            )
            val headerFirst = frames.firstOrNull { it.img.headerHeightPx > 0 }?.atMs
            val headerPeak = frames.maxOfOrNull { it.img.headerHeightPx } ?: 0
            val groupFirst = frames.firstOrNull { it.img.groupCount >= 0 }?.atMs
            sb.appendLine(
                "  表头层 切换前表头高=${b.headerHeightPx}px 分组=${b.groupCount} 保存=${b.savedCount} | " +
                    "表头出现=${headerFirst?.let { "%.1fms".format(it) } ?: "无"} " +
                    "分组数就绪=${groupFirst?.let { "%.1fms".format(it) } ?: "无"} " +
                    "feed就绪=${firstNonEmpty?.let { "%.1fms".format(it) } ?: "无"} " +
                    "表头高峰值=${headerPeak}px " +
                    "表头高度变化=${last.headerHeightChanges - b.headerHeightChanges} " +
                    "窗口末分组=${last.groupCount} 保存=${last.savedCount}",
            )
            val atTopBefore = event.beforeScrollIndex <= 0 && event.beforeScrollOffset <= 0
            val backTop = if (atTopBefore) null else frames.firstOrNull {
                it.scrollIndex == 0 && it.scrollOffset == 0
            }?.atMs
            val scrollJumps = frames.zipWithNext { a, c ->
                if (a.scrollIndex != c.scrollIndex) 1 else 0
            }.sum()
            val maxScrollIndex = frames.maxOfOrNull { it.scrollIndex } ?: -1
            sb.appendLine(
                "  滚动层 切换前首个可见index=${event.beforeScrollIndex} offset=${event.beforeScrollOffset}px " +
                    "(${if (atTopBefore) "顶部切换" else "滑动后切换"}) | " +
                    "回顶时刻=${backTop?.let { "%.1fms".format(it) } ?: if (atTopBefore) "已在顶部" else "窗口内未回顶"} " +
                    "index变化次数=$scrollJumps 窗口内最大index=$maxScrollIndex " +
                    "窗口末index=${frames.lastOrNull()?.scrollIndex ?: -1} offset=${frames.lastOrNull()?.scrollOffset ?: 0}px",
            )
            sb.appendLine(
                frames.take(40).joinToString(" ") {
                    "+%.0f/%.0f/n=%d/v=%d/s=%d/l=%d/hd=%d/g=%d/i=%d/o=%d".format(
                        it.atMs, it.durationMs, it.count,
                        it.img.visible, it.img.shown, it.img.loading,
                        it.img.headerHeightPx, it.img.groupCount,
                        it.scrollIndex, it.scrollOffset,
                    )
                },
            )
        }
        if (scrolls.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("滑动记录（原始事件同一时间轴，共 ${scrolls.size} 条，只列最近 150 条）：")
            sb.appendLine("判读：跳位时刻若同刻有条目数变化/append 完成=新页插入重排；同刻有卡片高度变化=高度跳；有换列=瀑布流列分配重算；都无=index/offset 本身被改（滚动状态恢复/回顶请求）。快速滑动 index 大步变化是正常，不算跳位。")
            scrolls.takeLast(150).forEach { sb.appendLine(it) }
        }
        if (favs.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("收藏页记录（组合原始事件同一时间轴，共 ${favs.size} 条，只列最近 100 条）：")
            sb.appendLine(
                "判读：与上方「切tab 收藏/切收藏分段」事件的 jank帧/最大帧时长/>34ms/>50ms 对照改前改后；" +
                    "组合耗时=页面 remember 到首个 SideEffect 的近似（只含组合，不含布局/绘制）；" +
                    "条目数=该页组合时分组/保存搜索/收藏帖数。滑页时相邻页组合/离开组合是正常事件，看是否与掉帧同刻。",
            )
            favs.takeLast(100).forEach { sb.appendLine(it) }
        }
        val visibleCards = synchronized(cards) {
            cards.entries.filter { it.value.visible && it.value.column >= 0 }
                .map { Triple(it.key, it.value.column, it.value.xPx to it.value.yPx) }
                .sortedWith(compareBy({ it.second }, { it.third.second }))
        }
        if (visibleCards.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("当前可见卡（post/列/x/y，报告生成时刻）：")
            visibleCards.forEach { (postId, column, xy) ->
                sb.appendLine("  post=$postId 列=$column x=${xy.first}px y=${xy.second}px")
            }
        }
        if (retaps.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("重按测试记录（底栏回调/回顶请求/执行，共 ${retaps.size} 条）：")
            sb.appendLine("判读：重按已选 tab 无 onSelected 行=底栏组件不触发回调；有回调无回顶请求=应用逻辑问题；有请求无执行=滚动状态未接上。")
            retaps.forEach { sb.appendLine(it) }
        }
        return sb.toString()
    }
}
