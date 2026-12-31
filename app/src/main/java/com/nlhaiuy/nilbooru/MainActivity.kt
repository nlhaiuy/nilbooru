package com.nlhaiuy.nilbooru

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationSource
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.offset
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop as GlasmioLocalBackdrop
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.progressiveBlurBackdrop
import io.github.neoruaa.glasmio.glass.rememberDetachedSharedGlassBackdrop
import io.github.neoruaa.glasmio.glass.rememberSharedGlassBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.scaffold.GlasmioAdaptiveNavigationDefaults
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationBarWithTrailingItem
import io.github.neoruaa.glasmio.scaffold.glasmioNavigationBarBottomMargin
import io.github.neoruaa.glasmio.scaffold.glasmioNavigationBarStyle
import io.github.neoruaa.glasmio.ui.GlasmioNavigationBarStyle
import io.github.neoruaa.glasmio.ui.CompactBottomControlSize
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioSearchBar
import io.github.neoruaa.glasmio.ui.GlasmioSearchToken
import io.github.neoruaa.glasmio.ui.GlasmioTabItem
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.mutableStateOf
import androidx.paging.compose.collectAsLazyPagingItems

/** 底栏位置按 Glasmio demo（SampleBottomBar）做法，底栏/搜索栏/内容留白共用一份。 */
@Composable
internal fun bottomBarInsets(style: GlasmioNavigationBarStyle): WindowInsets {
    // displayCutout 让位审计：demo 只让底部；横屏刘海在左右侧，
    // 底栏/搜索栏/顶栏/内容都要让横向 cutout，这里底栏补上
    // （声明与 demo 的差异：cutout 横向让位，导航栏规则不变）
    val cutout = WindowInsets.displayCutout
        .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
    val safe = WindowInsets.navigationBars.union(cutout)
    return if (style == GlasmioNavigationBarStyle.Horizontal) {
        safe.only(WindowInsetsSides.Bottom)
            .union(cutout.only(WindowInsetsSides.Horizontal))
    } else safe
}

/** 左右边距：竖屏 20dp、横屏（Horizontal style）36dp。 */
internal fun bottomBarSideMargin(style: GlasmioNavigationBarStyle): Dp =
    if (style == GlasmioNavigationBarStyle.Horizontal) {
        GlasmioAdaptiveNavigationDefaults.HorizontalLayoutSideMargin
    } else GlasmioAdaptiveNavigationDefaults.PortraitLayoutSideMargin

/** 内容底部留白 = 底栏 insets + 底栏 surfaceHeight + bottomMargin（demo bottomPadding）。 */
@Composable
internal fun bottomContentPadding(): Dp {
    val style = glasmioNavigationBarStyle()
    val insets = bottomBarInsets(style)
    return insets.asPaddingValues().calculateBottomPadding() +
        style.surfaceHeight + glasmioNavigationBarBottomMargin(insets)
}

/** demo floatingSearchSideMargin（库内 internal，按原公式复刻）：静止 20dp，键盘升起插值收窄到 8dp。 */
private fun floatingSearchSideMargin(
    imeBottom: Int,
    sourceBottom: Int,
    targetBottom: Int,
    style: GlasmioNavigationBarStyle,
): Dp {
    // 静止边距跟随底栏：竖屏 20dp、横屏 36dp（此前横屏仍 20，与底栏不对齐）
    val resting = bottomBarSideMargin(style)
    val keyboard = 8.dp
    if (imeBottom <= 0) return resting
    if (minOf(sourceBottom, targetBottom) > 0) return keyboard
    val fullHeight = maxOf(sourceBottom, targetBottom, 1)
    val fraction = (imeBottom.toFloat() / fullHeight).coerceAtMost(1f)
    return resting + (keyboard - resting) * fraction
}

/**
 * 搜索栏位置按 Glasmio demo（GlasmioFloatingSearch），不做形变动画：
 * 底边距 = glasmioBottomControlInsets（导航栏/刘海底部与 20dp 取大）与
 * (ime + 8dp) 取并集的 Bottom；左右边距 floatingSearchSideMargin 随键盘
 * 动画插值，另加导航栏横向 inset（demo sidePadding）。
 * 根部不做 imePadding（第5批官方 insets 接法：只有需要让键盘的
 * 组件自己 imePadding，见搜索面板/设置/黑名单/提示），搜索栏底边距
 * 直接用 demo 全值 max(静止边距, ime + 8dp)，最终屏幕位置与此前
 * 「根部抬高 + 补差值」完全一致，demo 位置不破坏（声明）。
 * insets 对象在根部捕获（原始值未被消费），在 layout 阶段读，
 * 与 demo 同步键盘动画帧。
 */
private fun Modifier.floatingSearchPosition(
    ime: WindowInsets,
    imeSource: WindowInsets,
    imeTarget: WindowInsets,
    navigationBars: WindowInsets,
    displayCutout: WindowInsets,
    style: GlasmioNavigationBarStyle,
): Modifier = layout { measurable, constraints ->
    val imeBottom = ime.getBottom(this)
    val restingBottom = maxOf(
        navigationBars.getBottom(this),
        displayCutout.getBottom(this),
        GlasmioAdaptiveNavigationDefaults.PortraitLayoutSideMargin.roundToPx(),
    )
    val demoBottom = maxOf(restingBottom, if (imeBottom > 0) imeBottom + 8.dp.roundToPx() else 0)
    val bottomPadding = demoBottom
    val sideMargin = floatingSearchSideMargin(
        imeBottom, imeSource.getBottom(this), imeTarget.getBottom(this), style,
    ).roundToPx().coerceAtMost(constraints.maxWidth / 2)
    // 横向让位：导航栏 + 刘海（横屏 cutout 在侧边）
    val left = sideMargin + navigationBars.getLeft(this, layoutDirection) +
        displayCutout.getLeft(this, layoutDirection)
    val right = sideMargin + navigationBars.getRight(this, layoutDirection) +
        displayCutout.getRight(this, layoutDirection)
    val placeable = measurable.measure(
        constraints.offset(horizontal = -(left + right), vertical = -bottomPadding),
    )
    layout(placeable.width + left + right, placeable.height + bottomPadding) {
        placeable.place(left, 0)
    }
}

/** 底栏恒展开的 compactProgress（收缩接线已删，见底栏处声明）。 */
private val ExpandedNavCompact = mutableFloatStateOf(0f)

class MainActivity : ComponentActivity() {
    // 状态层 ViewModel：配置变更不重建，SavedStateHandle 恢复进程回收
    private val viewModel: AppViewModel by viewModels { AppViewModel.Factory }

    // 闪烁探针帧统计：官方 JankStats 挂 window，探针关时回调零记录
    private var jankStats: androidx.metrics.performance.JankStats? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        FlickerProbe.enabled = Prefs(this).flickerProbeEnabled
        jankStats = androidx.metrics.performance.JankStats.createAndTrack(window) { frameData ->
            FlickerProbe.onFrame(frameData)
        }
        // 通知权限 launcher 在根组合 rememberLauncherForActivityResult
        // 注册（生命周期与组合一致），不在此静态持有
        showCrashDialogIfNeeded()
        setContent {
            GlasmioTheme(isDark = isSystemInDarkTheme()) {
                AppRoot(this, viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        jankStats?.isTrackingEnabled = true
    }

    override fun onPause() {
        jankStats?.isTrackingEnabled = false
        super.onPause()
    }

    /**
     * 系统原生弹窗提示崩溃日志位置，不依赖 Compose/Glasmio 界面层。
     * 补写/同步/读日志是 IO 重活：冷启动在 IO 线程跑完
     * （ApplicationExitInfo 补写 + 下载目录同步 + 未查看检查），
     * 回主线程再弹窗，不阻塞 onCreate（旧版 Application.onCreate
     * 主线程同步补写 + 此处同步读文件）。
     */
    private fun showCrashDialogIfNeeded() {
        lifecycleScope.launch {
            val report = withContext(Dispatchers.IO) {
                CrashLog.checkPreviousExit(this@MainActivity)
                CrashLog.latestUnseen(this@MainActivity)
            } ?: return@launch
            if (!isFinishing && !isDestroyed) showCrashDialog(report)
        }
    }

    private fun showCrashDialog(report: CrashLog.Report) {
        fun dismiss() = CrashLog.markSeen(this, report.fileName)
        android.app.AlertDialog.Builder(this)
            .setTitle("上次崩溃了")
            .setMessage(report.summary)
            .setPositiveButton("复制日志") { _, _ ->
                val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                    as android.content.ClipboardManager
                clipboard.setPrimaryClip(
                    android.content.ClipData.newPlainText("nilbooru crash log", report.fullText),
                )
                dismiss()
            }
            .setNeutralButton("分享") { _, _ ->
                val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_TEXT, report.fullText)
                }
                startActivity(android.content.Intent.createChooser(intent, "分享崩溃日志"))
                dismiss()
            }
            .setNegativeButton("关闭") { _, _ -> dismiss() }
            .setOnCancelListener { dismiss() }
            .show()
    }
}

private fun queryForTab(
    tab: HomeTab,
    loginName: String?,
    filter: FeedFilter,
    sort: GallerySort,
): FeedQuery = when (tab) {
    HomeTab.GALLERY -> galleryQuery(sort, filter)
    // 筛选与排序都不对收藏页生效
    HomeTab.FAV -> favQuery(loginName ?: "")
}

/**
 * 根组织：网格与查看器同一转场面（compare-8 接法）。
 * SharedTransitionLayout + AnimatedContent(open)，容器淡化打开 220 / 关闭 170，
 * 共享元素在 overlay 渲染、不受父级 alpha 影响；不叠整屏缩放。
 * 全部界面状态在 AppViewModel（StateFlow + SavedStateHandle）：
 * 配置变更/进程回收不丢 tab/搜索/查看器/排序筛选/滚动；
 * 每 feed 独立网格滚动状态，切页恢复各自位置。
 * 重按当前 tab 按 iOS 标准：已在根则动画回顶，不在根（搜索/分组/
 * 保存的搜索）先回根；设置页重按回顶。
 */
@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalLayoutApi::class)
@Composable
private fun AppRoot(activity: MainActivity, vm: AppViewModel) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    // 组合层 scope 只做界面动画（设置页回顶滚动），业务操作全在
    // ViewModel 的 viewModelScope，关页不取消
    val scope = rememberCoroutineScope()
    // 设置页滚动：rememberScrollState 官方可恢复接法（配置变更/
    // 进程回收都恢复），不再由 ViewModel 持裸 ScrollState(0)
    val settingsScrollState = rememberScrollState()
    // 收藏操作触感：结果可能在查看器已关时到达，根层常驻消费
    val haptics = rememberHaptics()
    LaunchedEffect(state.favHaptic) {
        when (state.favHaptic) {
            FavHaptic.CONFIRM -> haptics.confirm()
            FavHaptic.TICK -> haptics.tick()
            FavHaptic.REJECT -> haptics.reject()
            null -> return@LaunchedEffect
        }
        vm.consumeFavHaptic()
    }
    // 通知权限官方接法：根组合 rememberLauncherForActivityResult
    // 注册，请求动作交给 ViewModel（下载/更新触发时调用），
    // 组合离开注销——不静态持有 launcher，Activity 重建后
    // 新组合重新注册，不指向已销毁实例
    val notificationPermissionLauncher =
        androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
        ) { /* 结果不阻塞下载：无权限时服务照常、通知不显示 */ }
    androidx.compose.runtime.DisposableEffect(notificationPermissionLauncher) {
        vm.setNotificationPermissionRequester {
            notificationPermissionLauncher.launch(
                android.Manifest.permission.POST_NOTIFICATIONS,
            )
        }
        onDispose { vm.setNotificationPermissionRequester(null) }
    }
    val prefs = vm.prefs
    val repository = vm.repository
    val updater = vm.updater
    val tagData = vm.tagData
    val tagState by tagData.state.collectAsStateWithLifecycle()
    SideEffect { vm.attachActivity(activity) }

    val tab = state.tab
    val settingsOpen = state.settingsOpen
    val searchPanelOpen = state.searchPanelOpen
    val searchInput = state.searchInput
    val searchField = state.searchField
    val searchTags = state.searchTags
    val filter = state.filter
    val sort = state.sort
    // 当前 tab 的标签搜索标签（每 tab 保留，与各自 feed 身份一致）
    val gallerySearchTags = if (tab == HomeTab.FAV) state.favSearchTags else state.gallerySearchTags
    val viewerOpen = state.viewerOpen
    val loginName = state.loginName
    val blacklistTags = state.blacklistTags
    val savedEntities = state.savedEntities
    val savedSearches = savedEntities.map { it.query }
    val savedSearchSeen = savedEntities.mapNotNull { entity ->
        entity.seenLatestId?.let { entity.query to it }
    }.toMap()
    val toastMessage = state.toastMessage

    // 每保留场景一条分页流、各 LazyPagingItems 常驻收集（场景保留）：
    // 图库四排序各一份 + 图库搜索一份 + 收藏一份。切排序/切 tab/
    // 进出搜索只换读哪一份，已访问场景数据都已就绪，首帧即该场景
    // 列表与原滚动位置，不重新请求、不回顶。未访问排序流未 load，
    // 收集的是空流，首次切到才请求。
    // 网格与查看器读当前场景同一个 LazyPagingItems，单一数据源，
    // 点卡片下标与查看器页码恒指同一帖，shared transition key 对齐；
    // 只组合当前场景网格，共享 key 不重复。
    val gallerySortItems = GallerySort.entries.associateWith { sortEntry ->
        vm.gallerySortFeeds.getValue(sortEntry).pagingData.collectAsLazyPagingItems()
    }
    val gallerySearchItems = vm.gallerySearchFeed.pagingData.collectAsLazyPagingItems()
    val favItems = vm.favFeed.pagingData.collectAsLazyPagingItems()
    val feed = vm.activeFeed(state)
    // 搜索结果标签中文名：本地标签库查，标签数据更新后重查；
    // 查不到保留原名（displayQueryZh）。顶栏标题与底栏 token 共用。
    var searchTagInfos by remember { mutableStateOf<Map<String, TagInfo>>(emptyMap()) }
    val searchTitleRaw = if (feed.query.isSearch) feed.query.title else ""
    LaunchedEffect(searchTitleRaw, tagState.readyVersion) {
        val names = queryTagNames(searchTitleRaw)
        searchTagInfos = if (names.isEmpty()) {
            emptyMap()
        } else {
            try {
                withContext(Dispatchers.IO) { tagData.lookup(names) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyMap()
            }
        }
    }
    val pagingItems = when {
        tab == HomeTab.FAV -> favItems
        state.galleryFeedIsSearch -> gallerySearchItems
        else -> gallerySortItems.getValue(sort)
    }
    // 闪烁探针：网格条目数供逐帧采样（空帧判读）
    SideEffect {
        FlickerProbe.itemCount = pagingItems.itemCount
        FlickerProbe.appendState(
            when (pagingItems.loadState.append) {
                is androidx.paging.LoadState.Loading -> "Loading"
                is androidx.paging.LoadState.Error -> "Error"
                else -> "NotLoading"
            },
        )
    }

    // 每 feed 独立滚动状态：只靠 SaveableStateHolder 按 feed key
    // 保存/恢复 rememberLazyStaggeredGridState（官方状态保存接法），
    // 切页恢复各自位置，进程回收靠 holder 的 saved state 恢复；
    // 不再 snapshotFlow 每帧再写一份进 ViewModel SavedState。
    val feedScrollKey = vm.feedScrollKey(state)
    val gridStateHolder = rememberSaveableStateHolder()
    // 滚动 key 上限（自选 16 个 feed）：每条搜索/分组一个 key，
    // 无上限会让 saved state Bundle 随浏览无限涨；超限淘汰最久
    // 未访问的非当前 feed 位置（回到它时从顶部开始，声明）。
    // LRU 列表本身也 saveable：进程回收恢复后上限对旧 key 同样生效
    var gridScrollKeys by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(feedScrollKey) {
        val keys = (gridScrollKeys - feedScrollKey + feedScrollKey).toMutableList()
        while (keys.size > 16) {
            val oldest = keys.firstOrNull { it != feedScrollKey } ?: break
            keys.remove(oldest)
            gridStateHolder.removeState(oldest)
        }
        gridScrollKeys = keys
    }
    val scrollTopRequest by vm.scrollTopRequest.collectAsStateWithLifecycle()

    // 非冷启动回到前台也检查更新/标签数据，每次都查。
    // 生命周期走官方 LifecycleEventEffect，不再手写
    // DisposableEffect + LifecycleEventObserver 注册/注销。
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.onResume() }

    val showMessage: (String) -> Unit = { vm.showToast(it) }

    // 条件切换分工（规范保留接法）：
    // 切排序 = 切到该排序的保留场景（独立流 + 独立滚动状态），
    //   切回恢复已加载页与原位置，不清状态、不回顶、不重新请求；
    // 改筛选/执行新搜索 = 新条件新 feed，查询串变化使滚动 key
    //   变化，新场景从顶部开始，旧条件场景状态不带过来；
    // 重复执行完全相同的搜索 = 同一 feed，保留位置（去重不重发）。

    fun openPost(index: Int) {
        vm.update {
            it.copy(
                viewerIndex = index,
                viewerPostId = pagingItems.peekOrNull(index)?.id,
                sharedEnabled = true,
                viewerOpen = true,
            )
        }
    }

    fun closeViewer() {
        val targetIndex = state.viewerIndex
        val range = state.lastVisibleRange
        if (targetIndex in (range.first - 4)..(range.last + 4)) {
            // 落点缩略图在网格已组合范围内：共享形变落到对应缩略图
            vm.update { it.copy(sharedEnabled = true, viewerOpen = false) }
        } else {
            // 翻页太远、落点缩略图未组合：如实降级为淡出关闭，
            // 回到首页后滚动到该帖，不默默跳变
            vm.update {
                it.copy(
                    sharedEnabled = false,
                    pendingGridScroll = targetIndex,
                    viewerOpen = false,
                )
            }
        }
    }

    fun startSearch(tags: List<String>) {
        FlickerProbe.mark("执行搜索")
        val query = searchQuery(tags, filter, sort)
        vm.update {
            it.copy(
                sharedEnabled = false,
                viewerOpen = false,
                settingsOpen = false,
                gallerySearchTags = if (tab == HomeTab.FAV) it.gallerySearchTags else tags,
                favSearchTags = if (tab == HomeTab.FAV) tags else it.favSearchTags,
            )
        }
        // 新搜索是新条件新 feed，从顶部开始
        vm.loadFeed(query, owner = tab)
    }

    /** 改筛选：存 Prefs，当前图库/搜索场景换新条件 feed 从顶部开始；收藏页不动。其余排序场景切到时才换新条件。 */
    fun applyFilter(updated: FeedFilter) {
        if (updated == filter) return
        FlickerProbe.mark("切筛选")
        prefs.feedFilter = updated
        vm.update { it.copy(filter = updated) }
        val searchTagsNow = gallerySearchTags
        when {
            searchTagsNow != null -> {
                val query = searchQuery(searchTagsNow, updated, sort)
                vm.loadFeed(query, owner = tab)
            }
            tab != HomeTab.FAV && !feed.query.isSearch -> {
                val query = queryForTab(tab, loginName, updated, sort)
                vm.loadFeed(query, owner = HomeTab.GALLERY)
            }
            // 收藏页（分组/保存的搜索/我的收藏）不生效，不刷新
        }
    }

    /**
     * 切顶栏排序：存 Prefs。图库根切到该排序的保留场景，恢复已加载
     * 页与滚动位置，不回顶不重新请求；标签搜索内改排序是新条件，
     * 搜索场景换新查询从顶部开始。收藏页不显示分段（收藏内搜索除外，
     * 同新条件处理）。
     */
    fun applySort(updated: GallerySort) {
        if (updated == sort) return
        FlickerProbe.mark("切排序 ${sort.label}->${updated.label}")
        prefs.gallerySort = updated
        vm.update { it.copy(sort = updated) }
        val searchTagsNow = gallerySearchTags
        when {
            searchTagsNow != null -> {
                val query = searchQuery(searchTagsNow, filter, updated)
                vm.loadFeed(query, owner = tab)
            }
            tab != HomeTab.FAV && !feed.query.isSearch -> {
                val query = queryForTab(tab, loginName, filter, updated)
                vm.loadFeed(query, owner = HomeTab.GALLERY)
            }
        }
    }

    fun executeSearch() {
        val typed = normalizeTagInput(searchInput)
        val finalTags = if (typed.isNotBlank() && typed !in searchTags) {
            searchTags + typed
        } else {
            searchTags
        }
        if (finalTags.isEmpty() && filter.isDefault && sort == GallerySort.LATEST) return
        vm.update {
            it.copy(
                searchInput = "",
                searchField = TextFieldValue(),
                searchPanelOpen = false,
            )
        }
        startSearch(finalTags)
    }

    fun openFavorites(): Boolean {
        return if (loginName != null) {
            if (tab != HomeTab.FAV) {
                vm.update {
                    it.copy(
                        searchPanelOpen = false,
                        settingsOpen = false,
                        tab = HomeTab.FAV,
                    )
                }
                // 收藏流已预载/保留：只切 tab，场景与滚动位置原样恢复，
                // 不换流、不回顶（此前每次切都 loadFeed 换流致首帧闪烁）
            } else {
                vm.update { it.copy(searchPanelOpen = false, settingsOpen = false) }
            }
            true
        } else {
            vm.update { it.copy(searchPanelOpen = false, settingsOpen = true) }
            showMessage("先登录 Danbooru 账号再看收藏")
            false
        }
    }

    /** 回当前 tab 的根 feed（退出搜索/分组/保存的搜索），恢复根 feed 滚动位置。 */
    fun exitSearch() {
        FlickerProbe.mark("退出搜索回根")
        vm.update {
            if (tab == HomeTab.FAV) it.copy(favSearchTags = null)
            else it.copy(gallerySearchTags = null)
        }
        vm.loadFeed(queryForTab(tab, loginName, filter, sort), owner = tab)
    }

    BackHandler(enabled = settingsOpen) { vm.update { it.copy(settingsOpen = false) } }
    BackHandler(enabled = !viewerOpen && !settingsOpen && feed.query.isSearch) { exitSearch() }
    // 搜索面板打开时返回先关面板（后注册优先于退出搜索）；面板与设置互斥打开
    BackHandler(enabled = searchPanelOpen && !viewerOpen) {
        vm.update { it.copy(searchPanelOpen = false) }
    }

    // 键盘三件套不变：enableEdgeToEdge + adjustResize + imePadding；
    // imePadding 不再挂根容器抬整屏（底栏还要反向抵消，是凑法），
    // 改官方接法：只给需要让键盘的组件（搜索面板/设置/黑名单
    // 内容列、轻提示）各自 imePadding + consumeWindowInsets(ime)
    // 防子级双算；底栏/结果搜索栏只吃 navigationBars insets，
    // 键盘升起时留在屏幕底被键盘盖住（与此前反向抵消后位置一致，
    // 与 iOS 键盘升起 tab bar 不跟随一致，声明无观感变化）。
    // 按 Glasmio demo 的两层接法（sample MainActivity）：
    // 页面层：BackdropHost sampledColor=groupedBackground，页面内容在 overlay，
    //   页内玻璃控件（按钮/分段/开关）采样纯色源，与 demo 的 Controls 页一致，
    //   不再 emptyBackdrop 退假灰。
    // Chrome 层：页面整体录制进 pageBackdrop（demo 的 navigationBackdrop，
    //   layerBackdrop reuseContent），顶栏/底栏/搜索栏/横幅/提示在录制层外，
    //   经 GlasmioBackdropProvider(chromeBackdrop) 采样页面真折射；
    //   LocalBlurBackdrop 提供 detached 扁平源（demo modalBackdrop）：
    //   三处 sheet 已统一实色、显式传 canvas backdrop 不读它；保留
    //   提供是给 GlasmioMenu 等内部读 LocalBlurBackdrop 的弹出层，
    //   删掉会让菜单退回默认空采样（声明保留原因，非无用接线）。
    // 不变量：玻璃控件绝不采样包含自身的录制层（递归采样→原生栈溢出，
    // compare-108/110 SIGSEGV）。页内控件采样纯色源、chrome 采样页面录制，
    // 两者都不包含自身。
    // 搜索栏定位用原始 insets（未被任何 imePadding 消费）
    val rawIme = WindowInsets.ime
    val rawImeSource = WindowInsets.imeAnimationSource
    val rawImeTarget = WindowInsets.imeAnimationTarget
    val rawNavigationBars = WindowInsets.navigationBars
    val rawDisplayCutout = WindowInsets.displayCutout
    // 顶栏实测高度（px）：全应用只在顶栏处测一次（onSizeChanged），
    // 模糊带高度与内容顶部留白都读这一份，不再各处测高/估算。
    var topChromeHeightPx by remember { mutableIntStateOf(0) }
    // 内容留白单一来源（Scaffold contentPadding 机制的等价收口）：
    // 根部算一份 PaddingValues 传给首页网格/搜索面板/设置消费，
    // 三处不再各自测高算 padding。未用真 M3 Scaffold 槽位的原因
    // （声明）：Scaffold 的 topBar/bottomBar 与 content 同在一棵
    // 组合子树，chrome 的 GlasmioBackdropProvider 会泄漏进页面层，
    // 页内玻璃控件将采样包含自身的页面录制层（递归采样原生
    // SIGSEGV，compare-108/110 实证的不变量）；两层 backdrop 分离
    // 与 Scaffold 槽位结构冲突，故保留 overlay chrome + 单一
    // PaddingValues 下发，数值与 Scaffold 测量顶/底栏的结果一致：
    // top = 顶栏实测高 + 12dp 间隔，bottom = 底栏 insets +
    // surfaceHeight + bottomMargin（bottomContentPadding）。
    // 首帧未测到时估算兜底一帧（自估：带排序分段 status+120、
    // 只有标题 status+68），测到后即以实测为准。
    val showSortChrome = tab != HomeTab.FAV || gallerySearchTags != null
    val contentPadding = PaddingValues(
        top = if (topChromeHeightPx > 0) {
            with(LocalDensity.current) { topChromeHeightPx.toDp() } + 12.dp
        } else {
            WindowInsets.statusBars.asPaddingValues().calculateTopPadding() +
                if (showSortChrome) 120.dp else 68.dp
        },
        bottom = bottomContentPadding(),
    )
    val pageBackdrop = rememberLayerBackdrop()
    val chromeBackdrop = rememberSharedGlassBackdrop(pageBackdrop, pageBackdrop)
    val modalBackdrop = rememberDetachedSharedGlassBackdrop(chromeBackdrop) { true }
    Box(Modifier.fillMaxSize().background(GlasmioTheme.colors.groupedBackground)) {
      GlasmioBackdropHost(
        sampledColor = GlasmioTheme.colors.groupedBackground,
        modifier = Modifier.fillMaxSize(),
      ) {
        CompositionLocalProvider(LocalBlurBackdrop provides modalBackdrop) {
        Box(
            Modifier.fillMaxSize()
                .layerBackdrop(pageBackdrop, reuseContent = true)
                .trackBackdropPosition(pageBackdrop),
        ) {
        SharedTransitionLayout(Modifier.fillMaxSize().background(GlasmioTheme.colors.groupedBackground)) {
            val sharedScope = this
            AnimatedContent(
                targetState = viewerOpen,
                transitionSpec = {
                    val containerMs = if (targetState) 220 else 170
                    fadeIn(tween(containerMs)) togetherWith fadeOut(tween(containerMs))
                },
                label = "gallery",
            ) { isOpen ->
                val animatedScope = this
                if (!isOpen) {
                    gridStateHolder.SaveableStateProvider(feedScrollKey) {
                    // 初始位置由 holder 恢复的 saved state 决定（无保存
                    // 值即顶部）；不再传 ViewModel 另存的初始 index/offset
                    val gridState = rememberLazyStaggeredGridState()
                    // 探针滚动采样（关探针零记录）；滚动位置本身只靠
                    // holder 保存，不再每帧写 SavedState
                    LaunchedEffect(gridState, feedScrollKey) {
                        snapshotFlow {
                            Triple(
                                gridState.firstVisibleItemIndex,
                                gridState.firstVisibleItemScrollOffset,
                                gridState.isScrollInProgress,
                            )
                        }.collect { (index, offset, scrolling) ->
                            FlickerProbe.scrolling = scrolling
                            FlickerProbe.scroll(index, offset)
                        }
                    }
                    // 回顶请求只剩重按当前 tab（已在根动画回顶）：只执行
                    // 当前 feed 的请求。切排序/改筛选/新搜索都不发回顶
                    // ——保留场景恢复原位置，新条件场景滚动 key 变化
                    // 本身从顶部开始。
                    LaunchedEffect(scrollTopRequest, feedScrollKey, gridState) {
                        val request = scrollTopRequest ?: return@LaunchedEffect
                        if (request.key == feedScrollKey) {
                            FlickerProbe.retap("回顶执行 key=${request.key} animate=${request.animate}")
                            if (request.animate) {
                                gridState.animateScrollToItem(0)
                            } else {
                                gridState.scrollToItem(0)
                            }
                            vm.consumeScrollTopRequest(request)
                        }
                    }
                    // 查看器远距离关闭落点：首页可见后滚动到该帖
                    LaunchedEffect(state.pendingGridScroll, pagingItems.itemCount) {
                        val target = state.pendingGridScroll
                        if (target != null && pagingItems.itemCount > 0) {
                            val headerOffset = if (tab == HomeTab.FAV && !feed.query.isSearch) {
                                (if (loginName != null) 1 else 0) +
                                    (if (savedSearches.isNotEmpty()) 1 else 0)
                            } else {
                                0
                            }
                            val gridIndex = if (target == 0) 0 else target + headerOffset
                            gridState.scrollToItem(
                                gridIndex.coerceIn(
                                    0,
                                    pagingItems.itemCount - 1 + headerOffset,
                                ),
                            )
                            vm.update { it.copy(pendingGridScroll = null) }
                        }
                    }
                    HomeScreen(
                        feed = feed,
                        pagingItems = pagingItems,
                        gridState = gridState,
                        tab = tab,
                        sort = sort,
                        sharedScope = sharedScope,
                        animatedScope = animatedScope,
                        sharedTargetPostId = state.viewerPostId,
                        transitionRunning = transition.isRunning,
                        onPostClick = { index -> openPost(index) },
                        onExitSearch = { exitSearch() },
                        onSearch = { tags -> startSearch(tags) },
                        onOpenSettings = { vm.update { it.copy(settingsOpen = true) } },
                        onOpenFavorites = { openFavorites() },
                        searchPanelOpen = searchPanelOpen,
                        onSearchPanelOpenChange = { open -> vm.update { it.copy(searchPanelOpen = open) } },
                        searchInput = searchInput,
                        onSearchInputChange = { input -> vm.update { it.copy(searchInput = input, searchField = if (input.isEmpty()) TextFieldValue() else it.searchField) } },
                        searchTags = searchTags,
                        onSearchTagsChange = { tags -> vm.update { it.copy(searchTags = tags) } },
                        filter = filter,
                        onVisibleRangeChange = { range -> if (range != state.lastVisibleRange) vm.update { it.copy(lastVisibleRange = range) } },
                        tagData = tagData,
                        savedSearches = savedSearches,
                        savedSearchSeen = savedSearchSeen,
                        onMarkSavedSeen = { saved, latestId -> vm.markSavedSeen(saved, latestId) },
                        savedNewCounts = savedEntities.associate { it.query to it.newCount },
                        savedNewLowerBounds = savedEntities.associate {
                            it.query to it.newCountLowerBound
                        },
                        savedLatestIds = savedEntities.mapNotNull { entity ->
                            entity.latestId?.let { entity.query to it }
                        }.toMap(),
                        onCheckBadges = { vm.checkBadges() },
                        favGroups = state.favGroups,
                        favGroupsLoaded = state.favGroupsLoaded,
                        favGroupsLoadFailed = state.favGroupsLoadFailed,
                        onRetryFavGroups = { vm.refreshFavGroups(force = true) },
                        savedTagInfos = state.savedTagInfos,
                        repository = repository,
                        vm = vm,
                        onSaveSearch = { saved ->
                            if (saved !in savedSearches) vm.addSavedSearch(saved)
                        },
                        onDeleteSavedSearch = { saved -> vm.deleteSavedSearch(saved) },
                        loginName = loginName,
                        onBrowseGroup = { groupId, name ->
                            // 分组在收藏页内打开，返回落点仍是收藏；
                            // 用 favgroup:<id> 查，不靠名字解析
                            vm.update { it.copy(tab = HomeTab.FAV, favSearchTags = null) }
                            // 分组 feed 独立滚动状态，再次打开恢复上次位置
                            vm.loadFeed(
                                FeedQuery(
                                    tagsQuery = "favgroup:$groupId",
                                    title = name,
                                    isSearch = true,
                                ),
                                owner = HomeTab.FAV,
                            )
                        },
                        onOpenSavedSearch = { saved ->
                            // 保存的搜索在收藏页内打开，返回落点仍是收藏
                            vm.update {
                                it.copy(
                                    tab = HomeTab.FAV,
                                    settingsOpen = false,
                                    searchPanelOpen = false,
                                    favSearchTags = null,
                                )
                            }
                            // 保存的搜索在收藏页内，筛选不生效；独立滚动状态恢复位置
                            vm.loadFeed(
                                searchQuery(splitSearchQuery(saved), FeedFilter(), GallerySort.LATEST),
                                owner = HomeTab.FAV,
                            )
                        },
                        showMessage = showMessage,
                        contentPadding = contentPadding,
                    )
                    }
                } else {
                    ViewerScreen(
                        pagingItems = pagingItems,
                        initialIndex = state.viewerIndex,
                        loginName = loginName,
                        sharedScope = sharedScope,
                        animatedScope = animatedScope,
                        sharedEnabled = state.sharedEnabled,
                        onSettledPage = { index ->
                            vm.update {
                                it.copy(
                                    viewerIndex = index,
                                    viewerPostId = pagingItems.peekOrNull(index)?.id,
                                )
                            }
                            // APPEND 由查看器读 pagingItems[page] 触发 Paging
                            // 官方预取（prefetchDistance），不再触碰尾项 hack
                        },
                        onClose = { closeViewer() },
                        onTagSearch = { tag -> startSearch(listOf(tag)) },
                        onNeedLogin = {
                            vm.update {
                                it.copy(
                                    sharedEnabled = false,
                                    viewerOpen = false,
                                    settingsOpen = true,
                                )
                            }
                            showMessage("先登录 Danbooru 账号再收藏")
                        },
                        showMessage = showMessage,
                        tagData = tagData,
                        repository = repository,
                        vm = vm,
                    )
                }
            }
        }

        if (settingsOpen) {
            SettingsScreen(
                vm = vm,
                loginName = loginName,
                autoUpdate = state.autoUpdate,
                onAutoUpdateChange = { enabled ->
                    prefs.autoUpdate = enabled
                    vm.update { it.copy(autoUpdate = enabled) }
                },
                onLogout = {
                    // VM 内：收藏流清内存、图库换匿名 cacheKey 重拉
                    vm.onLogout()
                    if (tab == HomeTab.FAV) {
                        vm.update { it.copy(tab = HomeTab.GALLERY) }
                    }
                    showMessage("已退出登录")
                },
                updater = updater,
                tagData = tagData,
                onGallery = { vm.update { it.copy(settingsOpen = false) } },
                onFavorites = { openFavorites() },
                onSearch = {
                    vm.update { it.copy(settingsOpen = false, searchPanelOpen = true) }
                },
                showMessage = showMessage,
                blacklistTags = blacklistTags,
                onBlacklistChange = { updated ->
                    // 先本地（Room）后推账号，失败留 dirty + WorkManager 补推；
                    // 黑名单在分页查询层过滤，Room 自动失效分页源重查
                    vm.setBlacklist(updated)
                },
                scrollState = settingsScrollState,
                contentPadding = contentPadding,
            )
        }

        FilterSheet(
            visible = state.filterSheetOpen,
            filter = filter,
            onFilterChange = { applyFilter(it) },
            onDismiss = { vm.update { it.copy(filterSheetOpen = false) } },
        )
        }
        }
        GlasmioBackdropProvider(chromeBackdrop) {
        // 首页顶栏在 chrome 层：标题纯文字（iOS 26），分段/返回钮采样页面录制真折射。
        // 查看器/设置/搜索页打开时隐藏。
        AnimatedVisibility(
            visible = !viewerOpen && !settingsOpen && !searchPanelOpen,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(100)),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            // 滚动边缘材质（demo: GlasmioPageBody topBarBlurProgress + scrollEdge state）：
            // 顶栏下渐进模糊带采样页面录制，标题/分段/筛选钮在任何图片上可读。
            // 差异：未换 demo 整套 NavigationScaffold/HeaderSpec（与共享转场冲突），
            // 模糊带常开（网格图始终滚到顶栏下），高度随顶栏实测 + 渐隐延伸。
            val density = LocalDensity.current
            Box(Modifier.fillMaxWidth()) {
                if (topChromeHeightPx > 0) {
                    Box(
                        Modifier.fillMaxWidth()
                            .height(with(density) { topChromeHeightPx.toDp() } + 28.dp)
                            .progressiveBlurBackdrop(chromeBackdrop, progress = 1f)
                            // demo 靠 scrollEdgeContentFade 把顶栏下内容淡向背景色；
                            // 这里等价用背景色渐变罩，保证文字对比度
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        GlasmioTheme.colors.groupedBackground.copy(alpha = 0.72f),
                                        GlasmioTheme.colors.groupedBackground.copy(alpha = 0.45f),
                                        GlasmioTheme.colors.groupedBackground.copy(alpha = 0f),
                                    ),
                                ),
                            ),
                    )
                }
                Box(Modifier.onSizeChanged { topChromeHeightPx = it.height }) {
            HomeTopChrome(
                isSearch = feed.query.isSearch,
                searchTitle = displayQueryZh(feed.query.title, searchTagInfos),
                tab = tab,
                sort = sort,
                onSortChange = { applySort(it) },
                showSort = tab != HomeTab.FAV || gallerySearchTags != null,
                onExitSearch = { exitSearch() },
                // 筛选只对图库/标签搜索生效，收藏页（含分组/保存的搜索）不显示按钮
                showFilter = tab != HomeTab.FAV || gallerySearchTags != null,
                filterActiveCount = filter.activeCount,
                onOpenFilter = { vm.update { it.copy(filterSheetOpen = true) } },
            )
                }
            }
        }
        // Glasmio 一体底栏：图库/收藏/设置 + 尾部搜索项（分离融合）
        // 位置按 demo：style 判断横竖、左右边距 20/36dp、bottomMargin + bottomBarInsets
        val bottomBarStyle = glasmioNavigationBarStyle()
        val bottomBarInsets = bottomBarInsets(bottomBarStyle)
        val bottomBarMargin = glasmioNavigationBarBottomMargin(bottomBarInsets)
        // 搜索结果页：底栏展开为搜索栏（iOS 26 形态），关键词/标签
        // token 在框内（中文名），点开回搜索页改，删光 token 或顶栏
        // 返回退出搜索后恢复 tab 底栏。位置与底栏同一公式。
        val showResultSearchBar = !viewerOpen && !searchPanelOpen && !settingsOpen &&
            gallerySearchTags != null && feed.query.isSearch
        AnimatedVisibility(
            visible = !viewerOpen && !searchPanelOpen && !showResultSearchBar,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(100)),
            // 底栏只吃 navigationBars insets（下方 windowInsetsPadding），
            // 不挂 imePadding：键盘升起时留在屏幕底被键盘盖住，
            // 与此前根部抬高+反向抵消的位置一致（声明）
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            GlasmioNavigationBarWithTrailingItem(
                items = listOf(
                    GlasmioTabItem("gallery", "图库", SfSymbol.House),
                    GlasmioTabItem("favorites", "收藏", SfSymbol.Heart),
                    GlasmioTabItem("settings", "设置", SfSymbol.Gearshape),
                ),
                trailingItem = GlasmioTabItem("search", "搜索", SfSymbol.Search),
                selectedKey = when {
                    settingsOpen -> "settings"
                    tab == HomeTab.FAV -> "favorites"
                    else -> "gallery"
                },
                onSelected = { key: String ->
                    val selectedBefore = when {
                        settingsOpen -> "settings"
                        tab == HomeTab.FAV -> "favorites"
                        else -> "gallery"
                    }
                    FlickerProbe.retap(
                        "底栏 onSelected key=$key 已选=$selectedBefore " +
                            if (key == selectedBefore) "(重按已选)" else "(切换)",
                    )
                    // 重按当前 tab 按 iOS 标准：不在根（搜索/分组/保存的搜索）
                    // 先回根，已在根动画回顶；切 tab 恢复该 feed 滚动位置
                    when (key) {
                        "gallery" -> {
                            FlickerProbe.mark("切tab 图库")
                            val wasSettings = settingsOpen
                            vm.update {
                                it.copy(settingsOpen = false, searchPanelOpen = false)
                            }
                            when {
                                tab == HomeTab.FAV -> {
                                    // 图库流保留：只切 tab，场景/滚动原样恢复；
                                    // gallerySearchTags 与图库 feed 身份一致保留，
                                    // 不再切回就丢搜索场景重拉根 feed
                                    vm.update { it.copy(tab = HomeTab.GALLERY) }
                                }
                                wasSettings -> Unit // 从设置返回图库，不回顶
                                feed.query.isSearch -> exitSearch()
                                else -> vm.scrollFeedToTop(animate = true)
                            }
                        }
                        "favorites" -> {
                            FlickerProbe.mark("切tab 收藏")
                            val wasSettings = settingsOpen
                            if (tab == HomeTab.FAV && !wasSettings) {
                                vm.update { it.copy(searchPanelOpen = false) }
                                if (feed.query.isSearch) {
                                    exitSearch()
                                } else {
                                    vm.scrollFeedToTop(animate = true)
                                }
                            } else {
                                openFavorites()
                            }
                        }
                        "settings" -> {
                            FlickerProbe.mark("切tab 设置")
                            if (settingsOpen) {
                                FlickerProbe.retap("设置页回顶请求")
                                scope.launch { settingsScrollState.animateScrollTo(0) }
                            } else {
                                vm.update { it.copy(settingsOpen = true) }
                            }
                        }
                        "search" -> {
                            FlickerProbe.mark("开搜索面板")
                            vm.update {
                                it.copy(settingsOpen = false, searchPanelOpen = true)
                            }
                        }
                    }
                },
                // 重按已选 tab：组件 onReselect 专回调（探针证 onSelected
                // 重按不触发）。不在根先回根，已在根动画回顶，设置回顶。
                onReselect = { key: String ->
                    FlickerProbe.retap("底栏 onReselect key=$key (重按已选)")
                    when (key) {
                        "gallery" -> if (feed.query.isSearch) exitSearch()
                            else vm.scrollFeedToTop(animate = true)
                        "favorites" -> if (feed.query.isSearch) exitSearch()
                            else vm.scrollFeedToTop(animate = true)
                        "settings" -> {
                            FlickerProbe.retap("设置页回顶请求")
                            scope.launch { settingsScrollState.animateScrollTo(0) }
                        }
                    }
                },
                // 底栏收缩（iOS 26 滚动收缩）未接真、已删除接线并声明：
                // 恒展开（compactProgress 恒 0），onExpand 永不触发。
                // 要接真需网格/设置滚动方向驱动，属新功能不在本批。
                onExpand = {},
                compactProgress = ExpandedNavCompact,
                style = bottomBarStyle,
                compactSize = CompactBottomControlSize,
                backdrop = GlasmioLocalBackdrop.current,
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = bottomBarSideMargin(bottomBarStyle))
                    .padding(bottom = bottomBarMargin)
                    .windowInsetsPadding(bottomBarInsets),
            )
        }
        AnimatedVisibility(
            visible = showResultSearchBar,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(100)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            val resultTags = gallerySearchTags.orEmpty()
            // inactive 搜索栏组件只画半透明轨道、无关闭钮（active 才玻璃
            // +关闭钮，但会抢焦点弹键盘）。结果页用库 GlassSurface 采样
            // 页面录制做玻璃底衬 + 同搜索页圆形关闭钮组合，不手写玻璃。
            Row(
                Modifier.fillMaxWidth()
                    .padding(horizontal = bottomBarSideMargin(bottomBarStyle))
                    .padding(bottom = bottomBarMargin)
                    .windowInsetsPadding(bottomBarInsets),
                verticalAlignment = Alignment.CenterVertically,
            ) {
            GlassSurface(
                modifier = Modifier.weight(1f),
                backdrop = GlasmioLocalBackdrop.current,
                shape = RoundedCornerShape(50),
            ) {
            GlasmioSearchBar(
                query = TextFieldValue(),
                onQueryChange = {},
                active = false,
                onActiveChange = { active ->
                    if (active) {
                        // 点开回搜索页改：已选标签带回搜索页
                        vm.update {
                            it.copy(
                                settingsOpen = false,
                                searchPanelOpen = true,
                                searchTags = resultTags,
                                searchInput = "",
                                searchField = TextFieldValue(),
                            )
                        }
                    }
                },
                onClose = { exitSearch() },
                onSearch = {},
                placeholder = "",
                closeContentDescription = "退出搜索",
                tokens = if (resultTags.isEmpty()) null else {
                    {
                        for (tag in resultTags) {
                            GlasmioSearchToken(
                                label = displayQueryZh(tag, searchTagInfos),
                                onRemove = {
                                    val remaining = resultTags - tag
                                    if (remaining.isEmpty()) exitSearch()
                                    else startSearch(remaining)
                                },
                                removeLabel = "删除标签 $tag",
                            )
                        }
                    }
                },
                backdrop = GlasmioLocalBackdrop.current,
                modifier = Modifier.fillMaxWidth(),
            )
            }
            Spacer(Modifier.width(12.dp))
            GlasmioIconButton(
                onClick = { exitSearch() },
                backdrop = GlasmioLocalBackdrop.current,
            ) {
                SfIcon("xmark", contentDescription = "退出搜索")
            }
            }
        }
        // 搜索打开：GlasmioSearchBar 在页底，已选标签作 tokens；位置按 demo inset 计算
        AnimatedVisibility(
            visible = !viewerOpen && searchPanelOpen,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(100)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            GlasmioSearchBar(
                query = searchField,
                onQueryChange = { field -> vm.update { it.copy(searchField = field, searchInput = field.text) } },
                active = true,
                onActiveChange = {},
                onClose = { vm.update { it.copy(searchPanelOpen = false) } },
                onSearch = { executeSearch() },
                placeholder = "搜索标签",
                closeContentDescription = "关闭搜索",
                tokens = if (searchTags.isEmpty()) null else {
                    {
                        for (tag in searchTags) {
                            GlasmioSearchToken(
                                label = tag,
                                onRemove = { vm.update { it.copy(searchTags = it.searchTags - tag) } },
                                removeLabel = "删除标签 $tag",
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
                    .floatingSearchPosition(
                        rawIme, rawImeSource, rawImeTarget, rawNavigationBars,
                        rawDisplayCutout, bottomBarStyle,
                    ),
            )
        }
        Box(Modifier.fillMaxSize()) {
            androidx.compose.foundation.layout.Column(
                Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 60.dp, start = 16.dp, end = 16.dp),
            ) {
                GlasmioUpdateBanner(text = updater.status, progress = updater.downloadProgress)
                GlasmioUpdateBanner(text = tagState.status, progress = tagState.progress)
                // 同步失败/待补推可见：横幅常驻直到同步成功，点按立即重试，
                // 后台另有 WorkManager 联网自动补推
                if (loginName != null && (state.syncFailed || state.syncPendingCount > 0)) {
                    GlassSurface(
                        modifier = Modifier.fillMaxWidth()
                            .padding(top = 8.dp)
                            .heightIn(min = 48.dp)
                            .clickable(
                                role = Role.Button,
                                onClickLabel = "重试同步",
                            ) { vm.syncNow() },
                        backdrop = GlasmioLocalBackdrop.current,
                        shape = RoundedCornerShape(24.dp),
                    ) {
                        Text(
                            when {
                                state.syncPendingCount > 0 ->
                                    "有 ${state.syncPendingCount} 项待同步到账号，联网后自动补推，点按重试"
                                else -> "账号同步失败，点按重试"
                            },
                            style = GlasmioTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }
            }

            // 轻提示走官方 SnackbarHost/SnackbarHostState 机制，
            // 外观仍是 Glasmio 玻璃胶囊（自定义 snackbar 内容，
            // 声明）；显示时长仍由 ViewModel 状态计时（2.6 秒后
            // toastMessage 置空，这里 dismiss），行为不变。
            val snackbarHostState = remember { SnackbarHostState() }
            LaunchedEffect(toastMessage) {
                if (toastMessage == null) {
                    snackbarHostState.currentSnackbarData?.dismiss()
                } else {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(
                        message = toastMessage,
                        duration = SnackbarDuration.Indefinite,
                    )
                }
            }
            SnackbarHost(
                hostState = snackbarHostState,
                snackbar = { data ->
                    GlassSurface(
                        backdrop = GlasmioLocalBackdrop.current,
                        shape = RoundedCornerShape(50),
                    ) {
                        Text(
                            data.visuals.message,
                            style = GlasmioTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        )
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter)
                    // 轻提示自己 imePadding 让键盘（此前靠根部抬高），
                    // 位置与此前一致
                    .imePadding()
                    .padding(bottom = contentPadding.calculateBottomPadding() + 8.dp),
            )
        }
        }
      }
    }
}

/** 更新/标签数据进度横幅：Glasmio 玻璃面板 + 进度条。 */
@Composable
private fun GlasmioUpdateBanner(text: String, progress: Float?, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = progress != null,
        enter = fadeIn(tween(200)) + slideInVertically(tween(200)) { -it / 2 },
        exit = fadeOut(tween(200)) + slideOutVertically(tween(200)) { -it / 2 },
        modifier = modifier,
    ) {
        GlassSurface(
            modifier = Modifier.fillMaxWidth(),
            backdrop = GlasmioLocalBackdrop.current,
            shape = RoundedCornerShape(24.dp),
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(text, style = GlasmioTheme.typography.bodySmall)
                // 进度条走官方 LinearProgressIndicator，玻璃横幅外观
                // 保留；颜色/高度与此前手写条一致（accent 4dp 圆角），
                // 关掉 M3 默认的轨道间隙与末端停点（观感不变，声明）
                LinearProgressIndicator(
                    progress = { (progress ?: 0f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = GlasmioTheme.colors.accent,
                    trackColor = GlasmioTheme.colors.content.copy(alpha = 0.12f),
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
            }
        }
    }
}
