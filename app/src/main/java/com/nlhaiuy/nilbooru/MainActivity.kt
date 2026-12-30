package com.nlhaiuy.nilbooru

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.offset
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.text.input.TextFieldValue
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
import io.github.neoruaa.glasmio.ui.GlasmioSearchBar
import io.github.neoruaa.glasmio.ui.GlasmioSearchToken
import io.github.neoruaa.glasmio.ui.GlasmioTabItem
import kotlinx.coroutines.launch
import androidx.paging.compose.collectAsLazyPagingItems

/** 底栏位置按 Glasmio demo（SampleBottomBar）做法，底栏/搜索栏/内容留白共用一份。 */
@Composable
internal fun bottomBarInsets(style: GlasmioNavigationBarStyle): WindowInsets {
    val safe = WindowInsets.navigationBars
        .union(WindowInsets.displayCutout.only(WindowInsetsSides.Bottom))
    return if (style == GlasmioNavigationBarStyle.Horizontal) {
        safe.only(WindowInsetsSides.Bottom)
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
private fun floatingSearchSideMargin(imeBottom: Int, sourceBottom: Int, targetBottom: Int): Dp {
    val resting = GlasmioAdaptiveNavigationDefaults.PortraitLayoutSideMargin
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
 * 根部 imePadding 已把容器抬高 ime 高度，这里只补 demo 底边距与 ime 的
 * 差值，不双算键盘；insets 对象在根部 imePadding 外捕获（原始值未被消费），
 * 在 layout 阶段读，与 demo 同步键盘动画帧。
 */
private fun Modifier.floatingSearchPosition(
    ime: WindowInsets,
    imeSource: WindowInsets,
    imeTarget: WindowInsets,
    navigationBars: WindowInsets,
    displayCutout: WindowInsets,
): Modifier = layout { measurable, constraints ->
    val imeBottom = ime.getBottom(this)
    val restingBottom = maxOf(
        navigationBars.getBottom(this),
        displayCutout.getBottom(this),
        GlasmioAdaptiveNavigationDefaults.PortraitLayoutSideMargin.roundToPx(),
    )
    val demoBottom = maxOf(restingBottom, if (imeBottom > 0) imeBottom + 8.dp.roundToPx() else 0)
    val bottomPadding = (demoBottom - imeBottom).coerceAtLeast(0)
    val sideMargin = floatingSearchSideMargin(
        imeBottom, imeSource.getBottom(this), imeTarget.getBottom(this),
    ).roundToPx().coerceAtMost(constraints.maxWidth / 2)
    val left = sideMargin + navigationBars.getLeft(this, layoutDirection)
    val right = sideMargin + navigationBars.getRight(this, layoutDirection)
    val placeable = measurable.measure(
        constraints.offset(horizontal = -(left + right), vertical = -bottomPadding),
    )
    layout(placeable.width + left + right, placeable.height + bottomPadding) {
        placeable.place(left, 0)
    }
}

class MainActivity : ComponentActivity() {
    // 状态层 ViewModel：配置变更不重建，SavedStateHandle 恢复进程回收
    private val viewModel: AppViewModel by viewModels { AppViewModel.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        showCrashDialogIfNeeded()
        setContent {
            GlasmioTheme(isDark = isSystemInDarkTheme()) {
                AppRoot(this, viewModel)
            }
        }
    }

    /** 系统原生弹窗提示崩溃日志位置，不依赖 Compose/Glasmio 界面层。 */
    private fun showCrashDialogIfNeeded() {
        val report = CrashLog.latestUnseen(this) ?: return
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
    val scope = rememberCoroutineScope()
    val prefs = vm.prefs
    val repository = vm.repository
    val feed = vm.feed
    val updater = vm.updater
    val tagData = vm.tagData
    SideEffect { vm.attachActivity(activity) }

    val tab = state.tab
    val settingsOpen = state.settingsOpen
    val searchPanelOpen = state.searchPanelOpen
    val searchInput = state.searchInput
    val searchField = state.searchField
    val searchTags = state.searchTags
    val filter = state.filter
    val sort = state.sort
    val gallerySearchTags = state.gallerySearchTags
    val viewerOpen = state.viewerOpen
    val loginName = state.loginName
    val apiKey = state.apiKey
    val blacklistTags = state.blacklistTags
    val savedEntities = state.savedEntities
    val savedSearches = savedEntities.map { it.query }
    val savedSearchSeen = savedEntities.mapNotNull { entity ->
        entity.seenLatestId?.let { entity.query to it }
    }.toMap()
    val toastMessage = state.toastMessage

    // 单一数据源：网格与查看器读同一个 LazyPagingItems，不抄第二份列表，
    // 点卡片的下标与查看器页码恒指同一帖，shared transition key 对齐。
    // 分页流挂 viewModelScope（FeedPager），配置变更不取消。
    val pagingItems = feed.pagingData.collectAsLazyPagingItems()

    // 每 feed 独立滚动状态：SaveableStateHolder 按 feed key 保存/恢复
    // rememberLazyStaggeredGridState（官方状态保存接法），切页恢复各自位置；
    // 位置同时写 ViewModel 的 SavedState，进程回收后作初始值恢复。
    val feedScrollKey = vm.feedScrollKey(state)
    val gridStateHolder = rememberSaveableStateHolder()
    val scrollTopRequest by vm.scrollTopRequest.collectAsStateWithLifecycle()

    // 非冷启动回到前台也检查更新/标签数据，每次都查
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) vm.onResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val showMessage: (String) -> Unit = { vm.showToast(it) }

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
        val query = searchQuery(tags, filter, sort)
        vm.update {
            it.copy(
                sharedEnabled = false,
                viewerOpen = false,
                settingsOpen = false,
                gallerySearchTags = tags,
            )
        }
        vm.loadFeed(query)
        // 执行新搜索回顶（该 feed 之前的位置不带过来）
        vm.scrollFeedToTop("${tab.name}\n${query.tagsQuery}")
    }

    /** 改筛选：存 Prefs，并按新筛选刷新当前图库/搜索 feed 回顶；收藏页不动。 */
    fun applyFilter(updated: FeedFilter) {
        if (updated == filter) return
        prefs.feedFilter = updated.encode()
        vm.update { it.copy(filter = updated) }
        val searchTagsNow = gallerySearchTags
        when {
            searchTagsNow != null -> {
                val query = searchQuery(searchTagsNow, updated, sort)
                vm.loadFeed(query)
                vm.scrollFeedToTop("${tab.name}\n${query.tagsQuery}")
            }
            tab != HomeTab.FAV && !feed.query.isSearch -> {
                val query = queryForTab(tab, loginName, updated, sort)
                vm.loadFeed(query)
                vm.scrollFeedToTop("${tab.name}\n${query.tagsQuery}")
            }
            // 收藏页（分组/保存的搜索/我的收藏）不生效，不刷新
        }
    }

    /** 切顶栏排序：存 Prefs，刷新当前图库/标签搜索 feed 回顶；收藏页不显示分段。 */
    fun applySort(updated: GallerySort) {
        if (updated == sort) return
        prefs.gallerySort = updated.name
        vm.update { it.copy(sort = updated) }
        val searchTagsNow = gallerySearchTags
        when {
            searchTagsNow != null -> {
                val query = searchQuery(searchTagsNow, filter, updated)
                vm.loadFeed(query)
                vm.scrollFeedToTop("${tab.name}\n${query.tagsQuery}")
            }
            tab != HomeTab.FAV && !feed.query.isSearch -> {
                val query = queryForTab(tab, loginName, filter, updated)
                vm.loadFeed(query)
                vm.scrollFeedToTop("${tab.name}\n${query.tagsQuery}")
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
                        gallerySearchTags = null,
                    )
                }
                // 切到收藏恢复收藏 feed 自己的滚动位置，不回顶
                vm.loadFeed(queryForTab(HomeTab.FAV, loginName, filter, sort))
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
        vm.update { it.copy(gallerySearchTags = null) }
        vm.loadFeed(queryForTab(tab, loginName, filter, sort))
    }

    BackHandler(enabled = settingsOpen) { vm.update { it.copy(settingsOpen = false) } }
    BackHandler(enabled = !viewerOpen && !settingsOpen && feed.query.isSearch) { exitSearch() }
    // 搜索面板打开时返回先关面板（后注册优先于退出搜索）；面板与设置互斥打开
    BackHandler(enabled = searchPanelOpen && !viewerOpen) {
        vm.update { it.copy(searchPanelOpen = false) }
    }

    // 键盘高度只在根容器消费一次：页面与底栏一起让位，任何输入法都走同一机制
    // 按 Glasmio demo 的两层接法（sample MainActivity）：
    // 页面层：BackdropHost sampledColor=groupedBackground，页面内容在 overlay，
    //   页内玻璃控件（按钮/分段/开关）采样纯色源，与 demo 的 Controls 页一致，
    //   不再 emptyBackdrop 退假灰。
    // Chrome 层：页面整体录制进 pageBackdrop（demo 的 navigationBackdrop，
    //   layerBackdrop reuseContent），顶栏/底栏/搜索栏/横幅/提示在录制层外，
    //   经 GlasmioBackdropProvider(chromeBackdrop) 采样页面真折射；
    //   sheet 等跨窗口表面经 LocalBlurBackdrop 采样 detached 扁平源（demo modalBackdrop）。
    // 不变量：玻璃控件绝不采样包含自身的录制层（递归采样→原生栈溢出，
    // compare-108/110 SIGSEGV）。页内控件采样纯色源、chrome 采样页面录制，
    // 两者都不包含自身。
    // 搜索栏定位用原始 insets：在根部 imePadding 消费前捕获
    val rawIme = WindowInsets.ime
    val rawImeSource = WindowInsets.imeAnimationSource
    val rawImeTarget = WindowInsets.imeAnimationTarget
    val rawNavigationBars = WindowInsets.navigationBars
    val rawDisplayCutout = WindowInsets.displayCutout
    val pageBackdrop = rememberLayerBackdrop()
    val chromeBackdrop = rememberSharedGlassBackdrop(pageBackdrop, pageBackdrop)
    val modalBackdrop = rememberDetachedSharedGlassBackdrop(chromeBackdrop) { true }
    Box(Modifier.fillMaxSize().imePadding().background(GlasmioTheme.colors.groupedBackground)) {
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
                    val savedScroll = vm.savedGridScroll(feedScrollKey)
                    val gridState = rememberLazyStaggeredGridState(
                        initialFirstVisibleItemIndex = savedScroll.first,
                        initialFirstVisibleItemScrollOffset = savedScroll.second,
                    )
                    LaunchedEffect(gridState, feedScrollKey) {
                        snapshotFlow {
                            gridState.firstVisibleItemIndex to
                                gridState.firstVisibleItemScrollOffset
                        }.collect { (index, offset) ->
                            vm.saveGridScroll(feedScrollKey, index, offset)
                        }
                    }
                    // 回顶请求（新搜索/改排序筛选/重按 tab）：只执行当前 feed 的
                    LaunchedEffect(scrollTopRequest) {
                        val request = scrollTopRequest ?: return@LaunchedEffect
                        if (request.key == feedScrollKey) {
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
                                (if (loginName != null && apiKey != null) 1 else 0) +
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
                        // 排序分段只在图库/标签搜索显示，收藏页（含分组/保存的搜索）不显示
                        showSort = tab != HomeTab.FAV || gallerySearchTags != null,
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
                        repository = repository,
                        onSaveSearch = { saved ->
                            if (saved !in savedSearches) vm.addSavedSearch(saved)
                        },
                        onDeleteSavedSearch = { saved -> vm.deleteSavedSearch(saved) },
                        loginName = loginName,
                        apiKey = apiKey,
                        onBrowseGroup = { groupId, name ->
                            // 分组在收藏页内打开，返回落点仍是收藏；
                            // 用 favgroup:<id> 查，不靠名字解析
                            vm.update { it.copy(tab = HomeTab.FAV, gallerySearchTags = null) }
                            // 分组 feed 独立滚动状态，再次打开恢复上次位置
                            vm.loadFeed(
                                FeedQuery(
                                    tagsQuery = "favgroup:$groupId",
                                    title = name,
                                    isSearch = true,
                                ),
                            )
                        },
                        onOpenSavedSearch = { saved ->
                            // 保存的搜索在收藏页内打开，返回落点仍是收藏
                            vm.update {
                                it.copy(
                                    tab = HomeTab.FAV,
                                    settingsOpen = false,
                                    searchPanelOpen = false,
                                    gallerySearchTags = null,
                                )
                            }
                            // 保存的搜索在收藏页内，筛选不生效；独立滚动状态恢复位置
                            vm.loadFeed(
                                searchQuery(splitSearchQuery(saved), FeedFilter(), GallerySort.LATEST),
                            )
                        },
                        showMessage = showMessage,
                    )
                    }
                } else {
                    ViewerScreen(
                        pagingItems = pagingItems,
                        initialIndex = state.viewerIndex,
                        loginName = loginName,
                        apiKey = apiKey,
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
                    )
                }
            }
        }

        if (settingsOpen) {
            SettingsScreen(
                repository = repository,
                loginName = loginName,
                autoUpdate = state.autoUpdate,
                onAutoUpdateChange = { enabled ->
                    prefs.autoUpdate = enabled
                    vm.update { it.copy(autoUpdate = enabled) }
                },
                onLogin = { name, key -> vm.onLogin(name, key) },
                onLogout = {
                    prefs.clearLogin()
                    vm.update { it.copy(loginName = null, apiKey = null) }
                    if (tab == HomeTab.FAV) {
                        vm.update { it.copy(tab = HomeTab.GALLERY, gallerySearchTags = null) }
                        vm.loadFeed(galleryQuery(sort, filter))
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
                scrollState = vm.settingsScrollState,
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
            var chromeHeightPx by remember { mutableIntStateOf(0) }
            val density = LocalDensity.current
            Box(Modifier.fillMaxWidth()) {
                if (chromeHeightPx > 0) {
                    Box(
                        Modifier.fillMaxWidth()
                            .height(with(density) { chromeHeightPx.toDp() } + 28.dp)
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
                Box(Modifier.onSizeChanged { chromeHeightPx = it.height }) {
            HomeTopChrome(
                isSearch = feed.query.isSearch,
                searchTitle = feed.query.title,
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
        val navCompact = remember { mutableFloatStateOf(0f) }
        AnimatedVisibility(
            visible = !viewerOpen && !searchPanelOpen,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(100)),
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
                    // 重按当前 tab 按 iOS 标准：不在根（搜索/分组/保存的搜索）
                    // 先回根，已在根动画回顶；切 tab 恢复该 feed 滚动位置
                    when (key) {
                        "gallery" -> {
                            val wasSettings = settingsOpen
                            vm.update {
                                it.copy(settingsOpen = false, searchPanelOpen = false)
                            }
                            when {
                                tab == HomeTab.FAV -> {
                                    vm.update {
                                        it.copy(
                                            tab = HomeTab.GALLERY,
                                            gallerySearchTags = null,
                                        )
                                    }
                                    vm.loadFeed(
                                        queryForTab(HomeTab.GALLERY, loginName, filter, sort),
                                    )
                                }
                                wasSettings -> Unit // 从设置返回图库，不回顶
                                feed.query.isSearch -> exitSearch()
                                else -> vm.scrollFeedToTop(animate = true)
                            }
                        }
                        "favorites" -> {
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
                            if (settingsOpen) {
                                scope.launch { vm.settingsScrollState.animateScrollTo(0) }
                            } else {
                                vm.update { it.copy(settingsOpen = true) }
                            }
                        }
                        "search" -> {
                            vm.update {
                                it.copy(settingsOpen = false, searchPanelOpen = true)
                            }
                        }
                    }
                },
                onExpand = {},
                compactProgress = navCompact,
                style = bottomBarStyle,
                compactSize = CompactBottomControlSize,
                backdrop = GlasmioLocalBackdrop.current,
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = bottomBarSideMargin(bottomBarStyle))
                    .padding(bottom = bottomBarMargin)
                    .windowInsetsPadding(bottomBarInsets),
            )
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
                        rawIme, rawImeSource, rawImeTarget, rawNavigationBars, rawDisplayCutout,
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
                GlasmioUpdateBanner(text = tagData.status, progress = tagData.progress)
                // 同步失败/待补推可见：横幅常驻直到同步成功，点按立即重试，
                // 后台另有 WorkManager 联网自动补推
                if (loginName != null && (state.syncFailed || state.syncPendingCount > 0)) {
                    GlassSurface(
                        modifier = Modifier.fillMaxWidth()
                            .padding(top = 8.dp)
                            .clickable { vm.syncNow() },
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

            GlasmioToast(
                message = toastMessage,
                modifier = Modifier.align(Alignment.BottomCenter)
                    .padding(bottom = bottomContentPadding() + 8.dp),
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
                Box(
                    Modifier.fillMaxWidth().padding(top = 8.dp).height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(GlasmioTheme.colors.content.copy(alpha = 0.12f)),
                ) {
                    val fraction = (progress ?: 0f).coerceIn(0f, 1f)
                    if (fraction > 0f) {
                        Box(
                            Modifier.fillMaxWidth(fraction).height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(GlasmioTheme.colors.accent),
                        )
                    }
                }
            }
        }
    }
}

/** 轻提示胶囊：Glasmio 玻璃。 */
@Composable
private fun GlasmioToast(message: String?, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(tween(200)) + slideInVertically(tween(200)) { it / 2 },
        exit = fadeOut(tween(200)) + slideOutVertically(tween(200)) { it / 2 },
        modifier = modifier,
    ) {
        GlassSurface(
            backdrop = GlasmioLocalBackdrop.current,
            shape = RoundedCornerShape(50),
        ) {
            Text(
                message ?: "",
                style = GlasmioTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
            )
        }
    }
}
