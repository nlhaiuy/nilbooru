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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.layout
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
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.material3.Text
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop as GlasmioLocalBackdrop
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.rememberDetachedSharedGlassBackdrop
import io.github.neoruaa.glasmio.glass.rememberSharedGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.scaffold.GlasmioAdaptiveNavigationDefaults
import io.github.neoruaa.glasmio.scaffold.GlasmioHeaderAction
import io.github.neoruaa.glasmio.scaffold.GlasmioHeaderGroup
import io.github.neoruaa.glasmio.scaffold.GlasmioHeaderScrollState
import io.github.neoruaa.glasmio.scaffold.GlasmioHeaderSpec
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationOperation
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationScaffold
import io.github.neoruaa.glasmio.scaffold.glasmioNavigationScrollHint
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioNavigationScrollState
import androidx.compose.ui.input.nestedscroll.nestedScroll
import io.github.neoruaa.glasmio.scaffold.navigation.GlasmioNavHeaderMotion
import io.github.neoruaa.glasmio.ui.GlasmioBarButtonItemBadge
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationBarWithTrailingItem
import io.github.neoruaa.glasmio.scaffold.glasmioNavigationBarBottomMargin
import io.github.neoruaa.glasmio.scaffold.glasmioNavigationBarStyle
import io.github.neoruaa.glasmio.ui.GlasmioNavigationBarStyle
import io.github.neoruaa.glasmio.ui.CompactBottomControlSize
import io.github.neoruaa.glasmio.ui.GlasmioSearchBar
import io.github.neoruaa.glasmio.ui.GlasmioSearchToken
import io.github.neoruaa.glasmio.ui.GlasmioTabItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
    style: GlasmioNavigationBarStyle,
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

class MainActivity : ComponentActivity() {
    // 状态层 ViewModel：配置变更不重建，SavedStateHandle 恢复进程回收
    private val viewModel: AppViewModel by viewModels { AppViewModel.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 通知权限 ActivityResult launcher（官方接法，替代 requestPermissions）
        DownloadNotify.permissionLauncher = registerForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
        ) { /* 结果不阻塞下载：无权限时服务照常、通知不显示 */ }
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
    val blacklistTags = state.blacklistTags
    val savedEntities = state.savedEntities
    val savedSearches = savedEntities.map { it.query }
    val savedSearchSeen = savedEntities.mapNotNull { entity ->
        entity.seenLatestId?.let { entity.query to it }
    }.toMap()
    val toastMessage = state.toastMessage

    // 页面框架按 Glasmio demo：NavigationScaffold + HeaderSpec 管顶栏
    // （标题/返回/筛选钮组随页面转场 morph），每页 PageBody 管滚动
    // 边缘模糊与大标题收缩。entryKey 是页面身份，motion 是 header
    // 与页面共用的转场时钟（demo 同一 motion 喂 scaffold 与 NavDisplay；
    // 这里页面切换仍是 AnimatedContent 共享转场，motion 只驱动 header。
    // 声明差异：未换 NavDisplay/AdaptiveNavigationScaffold 侧栏/
    // NavigationBackMenu——NavDisplay 保留 tab 场景在 AnimatedContent
    // 外渲染，网格端拿不到 AnimatedVisibilityScope，查看器共享元素
    // 转场会断；侧栏/TopTabs 是大窗形态，手机竖屏与短横屏走底栏
    // 布局本就不用；BackMenu 是长按返回历史菜单，本应用返回只有一层。
    val homeEntryKey = when {
        feed.query.isSearch -> "search:" + feed.query.title
        tab == HomeTab.FAV -> "fav"
        else -> "gallery"
    }
    val entryKey = when {
        viewerOpen -> "viewer"
        settingsOpen -> "settings"
        searchPanelOpen -> "searchPanel"
        else -> homeEntryKey
    }
    val registry = remember { PageChromeRegistry() }
    // 底栏滚动收缩接真（demo 同法）：当前页滚动容器驱动
    // GlasmioNavigationScrollState，nestedScrollConnection 挂页面
    // 内容上只观察不消费；查看器/搜索面板打开时禁用。
    val navigationScrollState = rememberGlasmioNavigationScrollState(
        scrollState = registry.currentScrollable,
        enabled = !viewerOpen && !searchPanelOpen,
    )
    val headerMotion = remember {
        GlasmioNavHeaderMotion(entryKey) { from, to, pop ->
            val roots = setOf("gallery", "fav", "settings")
            when {
                from in roots && to in roots -> GlasmioNavigationOperation.Tab
                pop -> GlasmioNavigationOperation.Pop
                else -> GlasmioNavigationOperation.Push
            }
        }
    }
    var previousEntryKey by remember { mutableStateOf(entryKey) }
    LaunchedEffect(entryKey) {
        if (previousEntryKey != entryKey) {
            val from = previousEntryKey
            val isPop = entryKey in setOf("gallery", "fav") &&
                (from.startsWith("search:") || from == "viewer" ||
                    from == "settings" || from == "searchPanel")
            headerMotion.beginNavigation(from, entryKey, isPop)
            previousEntryKey = entryKey
            delay(500)
            if (previousEntryKey == entryKey) headerMotion.finish(entryKey)
        }
    }
    // scaffold header 内边距顶值，排序悬浮行据此定位在 header 下
    var headerTopPadding by remember { mutableStateOf(0.dp) }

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
    //   LocalBlurBackdrop 提供 detached 扁平源（demo modalBackdrop）：
    //   三处 sheet 已统一实色、显式传 canvas backdrop 不读它；保留
    //   提供是给 GlasmioMenu 等内部读 LocalBlurBackdrop 的弹出层，
    //   删掉会让菜单退回默认空采样（声明保留原因，非无用接线）。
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
    // HeaderSpec 按 entryKey 出（demo header lambda 同法）：根页只有
    // 筛选钮组，搜索结果页带返回钮组；筛选只对图库/标签搜索生效，
    // 收藏页（含分组/保存的搜索）不显示。查看器/搜索面板无 header。
    val headerSpec: (String) -> GlasmioHeaderSpec = { key ->
        val scroll = GlasmioHeaderScrollState(
            collapseProgress = {
                registry.collapseStates[key]?.value
                    ?: if (key.startsWith("search:")) 1f else 0f
            },
        )
        val filterGroup = listOf(
            GlasmioHeaderGroup(
                "primary",
                listOf(
                    GlasmioHeaderAction(
                        key = "filter",
                        visualKey = "line.3.horizontal.decrease",
                        contentDescription = "筛选",
                        onClick = { vm.update { it.copy(filterSheetOpen = true) } },
                        badge = if (filter.activeCount > 0) {
                            GlasmioBarButtonItemBadge.badgeWithCount(filter.activeCount)
                        } else {
                            null
                        },
                    ) {
                        SfIcon(
                            "line.3.horizontal.decrease",
                            null,
                            tint = if (filter.activeCount > 0) {
                                GlasmioTheme.colors.accent
                            } else {
                                GlasmioTheme.colors.content
                            },
                        )
                    },
                ),
            ),
        )
        when {
            key == "gallery" -> GlasmioHeaderSpec(
                title = "nilbooru",
                trailing = filterGroup,
                scrollState = scroll,
            )
            key == "fav" -> GlasmioHeaderSpec(title = "我的收藏", scrollState = scroll)
            key == "settings" -> GlasmioHeaderSpec(title = "设置", scrollState = scroll)
            key.startsWith("search:") -> GlasmioHeaderSpec(
                title = key.removePrefix("search:"),
                leading = listOf(
                    GlasmioHeaderGroup(
                        "navigation",
                        listOf(
                            GlasmioHeaderAction(
                                key = "back",
                                visualKey = "chevron.left",
                                contentDescription = "退出搜索",
                                onClick = { exitSearch() },
                            ) { SfIcon("chevron.left", null) },
                        ),
                    ),
                ),
                trailing = if (gallerySearchTags != null) filterGroup else emptyList(),
                scrollState = scroll,
            )
            else -> GlasmioHeaderSpec(
                title = "",
                scrollState = GlasmioHeaderScrollState(collapseProgress = { 1f }),
            )
        }
    }
    Box(Modifier.fillMaxSize().imePadding().background(GlasmioTheme.colors.groupedBackground)) {
      GlasmioBackdropHost(
        sampledColor = GlasmioTheme.colors.groupedBackground,
        modifier = Modifier.fillMaxSize(),
      ) {
        CompositionLocalProvider(LocalBlurBackdrop provides modalBackdrop) {
        // NavigationScaffold 把页面内容录入 pageBackdrop（demo
        // navigationBackdrop），header 钮组在录制外采样真折射；
        // 底栏/搜索栏/横幅在 scaffold 外的 chrome 层同采样源。
        GlasmioNavigationScaffold(
            motion = headerMotion,
            header = { key -> headerSpec(key as String) },
            contentBackdrop = pageBackdrop,
        ) { headerPadding ->
        SideEffect { headerTopPadding = headerPadding.calculateTopPadding() }
        Box(
            Modifier.fillMaxSize()
                .nestedScroll(navigationScrollState.nestedScrollConnection),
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
                            val headerOffset = (if (feed.query.isSearch) 0 else 1) +
                                if (tab == HomeTab.FAV && !feed.query.isSearch) {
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
                        headerPadding = headerPadding,
                        entryKey = homeEntryKey,
                        active = !settingsOpen && !searchPanelOpen,
                        registry = registry,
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
                    vm.onLogout()
                    if (tab == HomeTab.FAV) {
                        vm.update { it.copy(tab = HomeTab.GALLERY, gallerySearchTags = null) }
                        vm.loadFeed(galleryQuery(sort, filter))
                    } else {
                        // 当前 feed 换匿名 cacheKey 重拉，不看旧账号缓存
                        vm.reloadCurrentFeed()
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
                headerPadding = headerPadding,
                entryKey = "settings",
                active = settingsOpen,
                registry = registry,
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
        }
        GlasmioBackdropProvider(chromeBackdrop) {
        // 排序分段：HeaderSpec 没有分段槽位，作 chrome 悬浮行钉在
        // header 下（采样页面录制，压花图可读）；网格顶部留白已给
        // 它留 50dp。查看器/设置/搜索面板/收藏页不显示。
        AnimatedVisibility(
            visible = !viewerOpen && !settingsOpen && !searchPanelOpen &&
                (tab != HomeTab.FAV || gallerySearchTags != null),
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(100)),
            modifier = Modifier.align(Alignment.TopCenter)
                .padding(top = headerTopPadding)
                .padding(horizontal = 16.dp)
                .windowInsetsPadding(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
                ),
        ) {
            SortSegmented(sort) { applySort(it) }
        }
        // Glasmio 一体底栏：图库/收藏/设置 + 尾部搜索项（分离融合）
        // 位置按 demo：style 判断横竖、左右边距 20/36dp、bottomMargin + bottomBarInsets
        val bottomBarStyle = glasmioNavigationBarStyle()
        val bottomBarInsets = bottomBarInsets(bottomBarStyle)
        val bottomBarMargin = glasmioNavigationBarBottomMargin(bottomBarInsets)
        AnimatedVisibility(
            visible = !viewerOpen && !searchPanelOpen,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(100)),
            modifier = Modifier.align(Alignment.BottomCenter)
                // 键盘升起底栏不抬：根部 imePadding 抬高了整个容器，
                // 底栏反向平移 ime 高度回到屏幕底（被键盘盖住，
                // 与 iOS 键盘升起时 tab bar 不跟随一致）；页面内容
                // 与搜索栏仍按 imePadding/demo 公式让位，不受影响
                .graphicsLayer { translationY = rawIme.getBottom(this).toFloat() },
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
                // 底栏滚动收缩：当前页滚动驱动 compactProgress，
                // 点按收缩态底栏 onExpand 展开（demo 同法）
                onExpand = navigationScrollState::expand,
                compactProgress = navigationScrollState.compactProgress,
                style = bottomBarStyle,
                compactSize = CompactBottomControlSize,
                backdrop = GlasmioLocalBackdrop.current,
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = bottomBarSideMargin(bottomBarStyle))
                    .padding(bottom = bottomBarMargin)
                    .glasmioNavigationScrollHint(navigationScrollState.scrollHintProgress)
                    .windowInsetsPadding(bottomBarInsets),
            )
        }
        // 搜索打开：GlasmioSearchBar 在页底，已选标签作 tokens；位置按 demo inset 计算。
        // 声明：GlasmioFloatingSearch 无 token/多标签入口（query 只是
        // TextFieldValue），接它会丢已选标签 chips，故不接搜索形变，
        // 保留 token 搜索栏（用户此前亦定「动画不用，位置按他的来」）。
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
