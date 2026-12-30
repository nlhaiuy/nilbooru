package com.nlhaiuy.nilbooru

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.glass.createAnimatedBlurComposeRenderEffect
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.scaffold.GlasmioProgressIndicator
import io.github.neoruaa.glasmio.scaffold.GlasmioHeaderCollapseDefaults
import io.github.neoruaa.glasmio.scaffold.GlasmioPageBody
import io.github.neoruaa.glasmio.scaffold.GlasmioPageTitle
import io.github.neoruaa.glasmio.scaffold.GlasmioPullToRefreshBox
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop as GlasmioLocalBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioBottomSheet
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioSheetToolbarButton
import io.github.neoruaa.glasmio.ui.GlasmioSheetTopToolbar
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.ui.LocalGlasmioSheetContentPadding
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import io.github.neoruaa.glasmio.ui.GlasmioTextField
import io.github.neoruaa.glasmio.preference.GlasmioPreferenceGroupTitle
import io.github.neoruaa.glasmio.preference.GlasmioSwitchPreference
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.paging.LoadState
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.compose.LazyPagingItems
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest

/**
 * feed 分页持有者（官方 Paging 接法）：一条常驻 PagingData 流。
 * 查询条件进 MutableStateFlow，flatMapLatest 切内层 feed 流——切排序/
 * 筛选/搜索/页时旧内层流被取消作废，不堆积；cachedIn 只挂一次，
 * 界面 collectAsLazyPagingItems 的实例不换，切换时旧列表保留到新
 * PagingData 就绪，不闪空。同一条件重复 load 不重发（StateFlow 去重
 * 加 currentKey 守卫，账号变化使 key 变化照常切换）。
 * 加载/错误/到底全读 LazyPagingItems.loadState；网格与查看器读同一
 * 个 LazyPagingItems（单一数据源），这里不再抄第二份帖子列表。
 *
 * scope 是 AppViewModel 的 viewModelScope：跨查看器/搜索/切页与
 * 配置变更（深色/字号/语言/旋转）都保留，不重建不取消。
 */
class FeedPager(
    scope: CoroutineScope,
    private val repository: DataRepository,
) {
    var query by mutableStateOf(galleryQuery())
        private set

    private val keys = MutableStateFlow<FeedKey?>(null)
    private var currentKey: FeedKey? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    val pagingData: Flow<PagingData<Post>> = keys
        .flatMapLatest { key ->
            if (key == null) emptyFlow() else repository.feedFlow(key)
        }
        .cachedIn(scope)

    fun load(newQuery: FeedQuery) {
        query = newQuery
        val key = repository.feedKey(newQuery.tagsQuery)
        if (key == currentKey) return
        currentKey = key
        keys.value = key
    }
}


/**
 * 页面 chrome 注册表（demo SampleHeaderEntry 的对应物）：每页把自己的
 * 大标题收缩进度与滚动容器登记进来，HeaderSpec 按 entryKey 读收缩
 * 进度，底栏收缩读当前页滚动容器。页面不登记，顶栏就不知道滚到哪。
 */
class PageChromeRegistry {
    val collapseStates = mutableStateMapOf<String, State<Float>>()
    var currentScrollable by mutableStateOf<androidx.compose.foundation.gestures.ScrollableState?>(null)
        private set

    fun register(
        key: String,
        collapse: State<Float>,
        scrollable: androidx.compose.foundation.gestures.ScrollableState,
        active: Boolean,
    ) {
        collapseStates[key] = collapse
        if (active) currentScrollable = scrollable
    }

    fun unregister(scrollable: androidx.compose.foundation.gestures.ScrollableState) {
        if (currentScrollable === scrollable) currentScrollable = null
    }
}

/**
 * 大标题收缩（断点状态机）：库只提供 LazyList/LazyGrid 版
 * rememberGlasmioHeaderCollapseState，瀑布流 LazyStaggeredGridState
 * 没有重载，这里按库同一公式适配（进入 56dp/退出 24dp 断点、
 * GlasmioHeaderCollapseDefaults.Spring、首项索引>0 即收缩），
 * 数值全部取库默认值，不自估。声明为适配，非库原样。
 */
@Composable
private fun rememberBreakpointCollapseState(
    stateKey: Any,
    firstVisibleItemIndex: () -> Int,
    firstVisibleItemScrollOffset: () -> Int,
): State<Float> {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val enterPx = with(density) { GlasmioHeaderCollapseDefaults.EnterBreakpoint.toPx() }
    val exitPx = with(density) { GlasmioHeaderCollapseDefaults.ExitBreakpoint.toPx() }
    var collapsed by remember(stateKey, enterPx, exitPx) {
        mutableStateOf(
            firstVisibleItemIndex() > 0 ||
                firstVisibleItemScrollOffset() >= enterPx,
        )
    }
    LaunchedEffect(stateKey, enterPx, exitPx) {
        snapshotFlow { firstVisibleItemIndex() to firstVisibleItemScrollOffset() }
            .collect { (index, offset) ->
                collapsed = when {
                    index > 0 -> true
                    collapsed -> offset > exitPx
                    else -> offset >= enterPx
                }
            }
    }
    return animateFloatAsState(
        targetValue = if (collapsed) 1f else 0f,
        animationSpec = GlasmioHeaderCollapseDefaults.Spring,
        label = "headerCollapse",
    )
}

@Composable
private fun rememberStaggeredCollapseState(state: LazyStaggeredGridState): State<Float> =
    rememberBreakpointCollapseState(
        stateKey = state,
        firstVisibleItemIndex = { state.firstVisibleItemIndex },
        firstVisibleItemScrollOffset = { state.firstVisibleItemScrollOffset },
    )

@Composable
private fun rememberScrollCollapseState(state: ScrollState): State<Float> =
    rememberBreakpointCollapseState(
        stateKey = state,
        firstVisibleItemIndex = { 0 },
        firstVisibleItemScrollOffset = { state.value },
    )

/** 滚动边缘进度：库公式首项索引>0 为 1，否则 offset/56dp 钳制（适配瀑布流/普通滚动）。 */
@Composable
private fun rememberScrollEdgeState(
    stateKey: Any,
    firstVisibleItemIndex: () -> Int,
    firstVisibleItemScrollOffset: () -> Int,
): State<Float> {
    val distancePx = with(androidx.compose.ui.platform.LocalDensity.current) {
        GlasmioHeaderCollapseDefaults.EnterBreakpoint.toPx().coerceAtLeast(1f)
    }
    return remember(stateKey, distancePx) {
        derivedStateOf {
            if (firstVisibleItemIndex() > 0) {
                1f
            } else {
                (firstVisibleItemScrollOffset() / distancePx).coerceIn(0f, 1f)
            }
        }
    }
}

/** 大标题（demo SampleLargeTitle 原样）：随收缩淡出、微缩、模糊，列表首项随滚走。 */
@Composable
internal fun LargeTitle(title: String, collapse: State<Float>) {
    Text(
        title,
        style = IosTypography.largeTitle,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth()
            .graphicsLayer {
                val progress = collapse.value.coerceIn(0f, 1f)
                alpha = 1f - progress
                scaleX = 1f - 0.04f * progress
                scaleY = scaleX
                transformOrigin = TransformOrigin(0f, 0.5f)
                val blurPx = 6.dp.toPx() * progress
                clip = blurPx >= 0.5f
                renderEffect = if (blurPx >= 0.5f) {
                    createAnimatedBlurComposeRenderEffect(
                        blurPx,
                        android.graphics.Shader.TileMode.CLAMP,
                        size,
                    )
                } else {
                    null
                }
            }
            .padding(horizontal = 4.dp, vertical = 6.dp),
    )
}

/** peek 的越界安全版：列表收缩瞬间下标可能超界，返回 null 不崩。 */
internal fun LazyPagingItems<Post>.peekOrNull(index: Int): Post? =
    if (index in 0 until itemCount) peek(index) else null

enum class HomeTab(val label: String) {
    GALLERY("图库"),
    FAV("我的收藏"),
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun HomeScreen(
    feed: FeedPager,
    pagingItems: LazyPagingItems<Post>,
    gridState: LazyStaggeredGridState,
    tab: HomeTab,
    sort: GallerySort,
    showSort: Boolean,
    sharedScope: SharedTransitionScope,
    animatedScope: AnimatedVisibilityScope,
    sharedTargetPostId: Long?,
    transitionRunning: Boolean,
    onPostClick: (Int) -> Unit,
    onExitSearch: () -> Unit,
    onSearch: (List<String>) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenFavorites: () -> Boolean,
    searchPanelOpen: Boolean,
    onSearchPanelOpenChange: (Boolean) -> Unit,
    searchInput: String,
    onSearchInputChange: (String) -> Unit,
    searchTags: List<String>,
    onSearchTagsChange: (List<String>) -> Unit,
    filter: FeedFilter,
    onVisibleRangeChange: (IntRange) -> Unit,
    tagData: TagDataController,
    savedSearches: List<String> = emptyList(),
    onSaveSearch: (String) -> Unit = {},
    onDeleteSavedSearch: (String) -> Unit = {},
    savedSearchSeen: Map<String, Long> = emptyMap(),
    onMarkSavedSeen: (String, Long) -> Unit = { _, _ -> },
    savedNewCounts: Map<String, Int> = emptyMap(),
    savedNewLowerBounds: Map<String, Boolean> = emptyMap(),
    savedLatestIds: Map<String, Long> = emptyMap(),
    onCheckBadges: () -> Unit = {},
    repository: DataRepository,
    loginName: String? = null,
    onBrowseGroup: (Long, String) -> Unit = { _, _ -> },
    onOpenSavedSearch: (String) -> Unit = {},
    showMessage: (String) -> Unit = {},
    /** NavigationScaffold 给的 header 内边距（顶栏占位），页面内容据此让位。 */
    headerPadding: PaddingValues,
    /** 本页在 NavigationScaffold 里的 entryKey（gallery/fav/search:<标题>）。 */
    entryKey: String,
    /** 本页是否为当前页（设置/搜索面板盖住时不登记滚动容器）。 */
    active: Boolean,
    registry: PageChromeRegistry,
) {
    val isSearch = feed.query.isSearch

    LaunchedEffect(gridState) {
        snapshotFlow {
            val visible = gridState.layoutInfo.visibleItemsInfo
            val first = visible.firstOrNull()?.index ?: 0
            val last = visible.lastOrNull()?.index ?: 0
            first to last
        }.collect { (first, last) ->
            onVisibleRangeChange(first..last)
        }
    }

    // 首页顶/底栏与查看器栏同款：overlay 层级在飞行图片上层，animateEnterExit 管淡入淡出
    val chromeModifier = with(sharedScope) {
        with(animatedScope) {
            Modifier
                .renderInSharedTransitionScopeOverlay(zIndexInOverlay = 1f)
                .animateEnterExit(
                    enter = fadeIn(tween(150, delayMillis = 40)),
                    exit = fadeOut(tween(100)),
                )
        }
    }

    // 页面框架按 Glasmio demo：GlasmioPageBody 管滚动边缘模糊
    // （topBarBlurProgress 由滚动进度驱动，不再常开），大标题是网格
    // 首项随滚收缩，折叠标题由 GlasmioPageTitle 在 header 位显示。
    // 排序分段 HeaderSpec 没有对应槽位，仍是 chrome 层悬浮行
    // （MainActivity），这里只给它留 50dp（38 高 + 12 间隔）。
    val collapseState = rememberStaggeredCollapseState(gridState)
    val scrollEdgeState = rememberScrollEdgeState(
        stateKey = gridState,
        firstVisibleItemIndex = { gridState.firstVisibleItemIndex },
        firstVisibleItemScrollOffset = { gridState.firstVisibleItemScrollOffset },
    )
    // 搜索结果页无大标题项，header 标题恒显（demo alwaysCompact 同法）
    val headerCollapse = if (isSearch) {
        remember { mutableFloatStateOf(1f) }
    } else {
        collapseState
    }
    SideEffect { registry.register(entryKey, headerCollapse, gridState, active) }
    DisposableEffect(gridState) {
        onDispose { registry.unregister(gridState) }
    }
    val gridBottomPadding = bottomContentPadding()
    Box {
    GlasmioPageBody(
        contentPadding = PaddingValues(
            top = headerPadding.calculateTopPadding() + if (showSort) 50.dp else 0.dp,
            bottom = gridBottomPadding,
        ),
        scrollBarState = gridState,
        topBarBlurProgress = { scrollEdgeState.value },
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
    Box(Modifier.fillMaxSize().background(GlasmioTheme.colors.groupedBackground)) {
        val gridTopPadding = padding.calculateTopPadding()

        Box(Modifier.fillMaxSize()) {
          // 采样源内容内禁用玻璃控件（采样自己=递归绘制闪退），如重试按钮走实色
          Box {
            GlasmioPullToRefreshBox(
                isRefreshing = pagingItems.loadState.refresh is LoadState.Loading &&
                    pagingItems.itemCount > 0,
                onRefresh = { pagingItems.refresh() },
                modifier = Modifier.fillMaxSize(),
                indicatorPadding = PaddingValues(top = gridTopPadding + 6.dp),
            ) {
                // 收藏页：收藏分组作瀑布流整行表头随列表滚走（设置里不再放）；
                // 收藏为空/加载中/失败时分组照常显示，不被空状态吞掉
                val showGroups = tab == HomeTab.FAV && !isSearch && loginName != null
                // 保存的搜索在收藏页（分组之下、图片流之上），未登录本地也照常显示
                val showSaved = tab == HomeTab.FAV && !isSearch && savedSearches.isNotEmpty()
                LazyVerticalStaggeredGrid(
                    // 列数自适应：最小格宽 160dp（自估，竖屏手机 2 列、
                    // 横屏/平板自动增列），不再写死 2 列
                    columns = StaggeredGridCells.Adaptive(160.dp),
                    state = gridState,
                    contentPadding = PaddingValues(
                        start = 8.dp,
                        end = 8.dp,
                        top = gridTopPadding,
                        bottom = gridBottomPadding,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalItemSpacing = 8.dp,
                    // 横屏刘海在侧边：网格横向让 cutout
                    modifier = Modifier.fillMaxSize()
                        .windowInsetsPadding(
                            WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
                        ),
                ) {
                    if (!isSearch) {
                        item(span = StaggeredGridItemSpan.FullLine, key = "large-title") {
                            LargeTitle(
                                if (tab == HomeTab.FAV) "我的收藏" else "nilbooru",
                                collapseState,
                            )
                        }
                    }
                    if (showGroups) {
                        item(span = StaggeredGridItemSpan.FullLine, key = "favgroups") {
                            FavoriteGroupManageSection(
                                repository,
                                loginName!!,
                                onBrowseGroup,
                                showMessage,
                            )
                        }
                    }
                    if (showSaved) {
                        item(span = StaggeredGridItemSpan.FullLine, key = "savedsearches") {
                            SavedSearchSection(
                                tagData = tagData,
                                savedSearches = savedSearches,
                                savedSearchSeen = savedSearchSeen,
                                onMarkSavedSeen = onMarkSavedSeen,
                                savedNewCounts = savedNewCounts,
                                savedNewLowerBounds = savedNewLowerBounds,
                                savedLatestIds = savedLatestIds,
                                onCheckBadges = onCheckBadges,
                                onOpenSavedSearch = onOpenSavedSearch,
                                onDeleteSavedSearch = onDeleteSavedSearch,
                                loginName = loginName,
                            )
                        }
                    }
                    if (pagingItems.itemCount == 0) {
                        item(span = StaggeredGridItemSpan.FullLine, key = "state") {
                            Box(
                                Modifier.fillMaxWidth()
                                    .heightIn(min = if (showGroups || showSaved) 280.dp else 560.dp)
                                    .padding(horizontal = 24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                val refreshState = pagingItems.loadState.refresh
                                when {
                                    refreshState is LoadState.Loading ->
                                        GlasmioProgressIndicator()
                                    refreshState is LoadState.Error -> Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text("加载失败", style = GlasmioTheme.typography.headlineSmall)
                                        Spacer(Modifier.size(8.dp))
                                        Text(
                                            refreshState.error.message
                                                ?: refreshState.error.javaClass.simpleName,
                                            color = GlasmioTheme.colors.secondaryContent,
                                            style = GlasmioTheme.typography.bodyMedium,
                                        )
                                        Spacer(Modifier.size(16.dp))
                                        GlasmioButton(onClick = { pagingItems.retry() }) { Text("重试") }
                                    }
                                    else -> Text("没有结果", color = GlasmioTheme.colors.secondaryContent)
                                }
                            }
                        }
                    }
                    items(
                        count = pagingItems.itemCount,
                        key = { index -> pagingItems.peekOrNull(index)?.id ?: "ph-$index" },
                    ) { index ->
                        // 读 pagingItems[index] 即触发 Paging 预取下一页
                        val post = pagingItems[index]
                        if (post != null) {
                            PostCard(
                                post = post,
                                sharedScope = sharedScope,
                                animatedScope = animatedScope,
                                onClick = {
                                    if (!transitionRunning) onPostClick(index)
                                },
                            )
                        }
                    }
                    if (pagingItems.itemCount > 0) {
                        item(span = StaggeredGridItemSpan.FullLine, key = "footer") {
                            Box(
                                Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                val appendState = pagingItems.loadState.append
                                val refreshState = pagingItems.loadState.refresh
                                when {
                                    appendState is LoadState.Loading ->
                                        GlasmioProgressIndicator()
                                    appendState is LoadState.Error -> Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text(
                                            "加载更多失败：" +
                                                (appendState.error.message
                                                    ?: appendState.error.javaClass.simpleName),
                                            color = GlasmioTheme.colors.destructive,
                                            style = GlasmioTheme.typography.bodySmall,
                                        )
                                        GlasmioButton(
                                            onClick = { pagingItems.retry() },
                                            size = GlasmioButtonSize.Small,
                                        ) { Text("重试") }
                                    }
                                    // 有缓存时刷新失败：保留列表，底部提示可重试
                                    refreshState is LoadState.Error -> Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text(
                                            "刷新失败：" +
                                                (refreshState.error.message
                                                    ?: refreshState.error.javaClass.simpleName),
                                            color = GlasmioTheme.colors.destructive,
                                            style = GlasmioTheme.typography.bodySmall,
                                        )
                                        GlasmioButton(
                                            onClick = { pagingItems.retry() },
                                            size = GlasmioButtonSize.Small,
                                        ) { Text("重试") }
                                    }
                                    appendState is LoadState.NotLoading &&
                                        appendState.endOfPaginationReached -> Text(
                                        "到底了",
                                        color = GlasmioTheme.colors.secondaryContent,
                                        style = GlasmioTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }
                    }
                }
            }
          }
        }

    }
    }
    // 折叠标题（demo 每页 overlay 末尾 GlasmioPageTitle）：随收缩进度
    // 在 header 位淡入，与大标题首项交接
    GlasmioPageTitle(entryKey)
        // 专用搜索页（iOS 26）：整屏实色页，底栏搜索框形变在页底
        AnimatedVisibility(
            visible = searchPanelOpen,
            enter = fadeIn(tween(200)) + slideInVertically(tween(200)) { it / 6 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(160)) { it / 6 },
            modifier = Modifier.fillMaxSize().then(chromeModifier),
        ) {
            SearchPanel(
                repository = repository,
                onSaveSearch = onSaveSearch,
                tagData = tagData,
                input = searchInput,
                onInputChange = onSearchInputChange,
                tags = searchTags,
                onTagsChange = onSearchTagsChange,
                filter = filter,
                sort = sort,
                onExecute = { finalTags ->
                    onSearchPanelOpenChange(false)
                    onSearch(finalTags)
                },
            )
        }

    }
}

@Composable
private fun PostCard(
    post: Post,
    sharedScope: SharedTransitionScope,
    animatedScope: AnimatedVisibilityScope,
    onClick: () -> Unit,
) {
    // 每张卡片常驻注册 sharedElement：点击时才给目标卡片挂共享节点，
    // 转场首帧源端未就绪，图片会先闪一下再展开。
    val sharedModifier = with(sharedScope) {
        Modifier
            .fillMaxWidth()
            // 宽高比钳制 0.4..2.2（自估，声明）：极端长图/宽图不占满整屏
            .aspectRatio(post.aspect.coerceIn(0.4f, 2.2f))
            .sharedElement(
                rememberSharedContentState("post-${post.id}"),
                animatedVisibilityScope = animatedScope,
                boundsTransform = { initial, target ->
                    tween(
                        if (target.width * target.height > initial.width * initial.height) {
                            240
                        } else {
                            200
                        },
                    )
                },
            )
            .clip(RoundedCornerShape(18.dp))
            .background(GlasmioTheme.colors.elevatedBackground)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
    }

    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(post.aspect.coerceIn(0.4f, 2.2f)),
    ) {
        Box(sharedModifier) {
        val gridUrl = post.gridUrl
        if (gridUrl != null) {
            // 缓存键统一：网格/查看器占位/视频海报同键 post-<id>-grid
            // （内存+磁盘），同一张 sample 只解码/存一份；列表关
            // crossfade（全局已关，这里显式）；加载失败显示文字，
            // 不永久转圈/空白
            var loadFailed by remember(post.id) { mutableStateOf(false) }
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(gridUrl)
                    .memoryCacheKey("post-${post.id}-grid")
                    .diskCacheKey("post-${post.id}-grid")
                    .crossfade(false)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onError = { loadFailed = true },
                onSuccess = { loadFailed = false },
            )
            if (loadFailed) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "加载失败",
                        color = GlasmioTheme.colors.secondaryContent,
                        style = GlasmioTheme.typography.bodySmall,
                    )
                }
            }
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    when {
                        post.isBanned -> "已封禁"
                        post.isDeleted -> "已删除"
                        else -> "无预览"
                    },
                    color = GlasmioTheme.colors.secondaryContent,
                    style = GlasmioTheme.typography.bodySmall,
                )
            }
        }
        }
        val badge = when {
            post.isVideo -> "▶ 视频"
            post.isGif -> "GIF"
            post.isUgoira -> "ugoira"
            else -> null
        }
        if (badge != null) {
            // 类型徽章：深色玻璃小胶囊（列表内不逐个上 backdrop，高光边模拟）
            Box(
                Modifier.align(Alignment.TopEnd).padding(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .border(0.5.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(badge, color = Color.White, style = GlasmioTheme.typography.labelSmall)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchPanel(
    repository: DataRepository,
    onSaveSearch: (String) -> Unit,
    tagData: TagDataController,
    input: String,
    onInputChange: (String) -> Unit,
    tags: List<String>,
    onTagsChange: (List<String>) -> Unit,
    filter: FeedFilter,
    sort: GallerySort,
    onExecute: (List<String>) -> Unit,
) {
    var suggestions by remember { mutableStateOf<List<TagSuggestion>>(emptyList()) }
    var suggestError by remember { mutableStateOf<String?>(null) }
    // 结果数预估：null+unknown = 计数超时未知，不是 0 张
    var postCount by remember { mutableStateOf<Long?>(null) }
    var countUnknown by remember { mutableStateOf(false) }
    var countLoading by remember { mutableStateOf(false) }
    // 相关标签：空+unknown = 超时未知，不是没有相关标签
    var relatedTags by remember { mutableStateOf<List<TagSuggestion>>(emptyList()) }
    var relatedUnknown by remember { mutableStateOf(false) }

    LaunchedEffect(tags, filter, sort) {
        val query = buildSearchTags(tags, filter, sort)
        if (query.isBlank()) {
            postCount = null; countUnknown = false; countLoading = false
            return@LaunchedEffect
        }
        delay(400)
        countLoading = true
        try {
            val count = repository.postCount(query)
            postCount = count
            countUnknown = count == null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            postCount = null
            countUnknown = true
        } finally {
            countLoading = false
        }
    }

    LaunchedEffect(tags) {
        val seed = tags.lastOrNull { !it.contains(':') }
        if (seed == null) {
            relatedTags = emptyList(); relatedUnknown = false
            return@LaunchedEffect
        }
        delay(400)
        try {
            val related = repository.relatedTags(seed)
                .filter { it.name !in tags && it.name != seed }
                .take(12)
            val zhByTag = withContext(Dispatchers.IO) {
                tagData.lookup(related.map { it.name })
            }
            relatedTags = related.map { item ->
                TagSuggestion(
                    value = item.name,
                    label = item.name,
                    category = item.category,
                    postCount = item.postCount,
                    zh = zhByTag[item.name]?.zh?.takeIf { it.isNotBlank() && it != item.name },
                )
            }
            relatedUnknown = related.isEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            relatedTags = emptyList()
            relatedUnknown = true
        }
    }
    LaunchedEffect(input, tagData.readyVersion) {
        val query = input.trim()
        if (query.isEmpty()) {
            suggestions = emptyList()
            suggestError = null
            return@LaunchedEffect
        }
        suggestError = null
        // 本地中文数据先出（译名/别名/原名），英文补全随后合并去重
        val local = withContext(Dispatchers.IO) {
            tagData.search(query).map { hit ->
                TagSuggestion(
                    value = hit.tag,
                    label = hit.tag,
                    category = hit.category,
                    postCount = hit.count,
                    zh = hit.zh.takeIf { it.isNotBlank() && it != hit.tag },
                )
            }
        }
        suggestions = local
        delay(300)
        try {
            val remote = repository.autocomplete(query)
            val localValues = local.map { it.value }.toSet()
            val zhByTag = withContext(Dispatchers.IO) {
                tagData.lookup(remote.map { it.value })
            }
            suggestions = local + remote.filter { it.value !in localValues }.map { item ->
                item.copy(zh = zhByTag[item.value]?.zh?.takeIf { it.isNotBlank() && it != item.value })
            }
            suggestError = null
        } catch (e: CancellationException) {
            // 改输入/离开组合时旧补全被取消，不是失败，不显示
            throw e
        } catch (e: Exception) {
            if (local.isEmpty()) {
                suggestError = "补全失败：${e.message ?: e.javaClass.simpleName}"
            }
        }
    }

    Box {
    Column(
        Modifier.fillMaxSize()
            .background(GlasmioTheme.colors.groupedBackground)
            .statusBarsPadding()
            .windowInsetsPadding(
                WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
            )
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp, bottom = bottomContentPadding()),
    ) {
        if (!filter.isDefault) {
            Text(
                "已启用 ${filter.activeCount} 项筛选（主页顶栏筛选按钮里改）",
                color = GlasmioTheme.colors.secondaryContent,
                style = GlasmioTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        if (tags.isNotEmpty() || !filter.isDefault) {
            Text(
                when {
                    countLoading -> "计数中…"
                    countUnknown -> "结果数未知（计数超时）"
                    postCount != null -> "约 ${formatCount(postCount!!)} 张"
                    else -> ""
                },
                color = GlasmioTheme.colors.secondaryContent,
                style = GlasmioTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        if (input.isBlank() && tags.isNotEmpty() && (relatedTags.isNotEmpty() || relatedUnknown)) {
            Text(
                "相关标签",
                color = GlasmioTheme.colors.secondaryContent,
                style = GlasmioTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
            )
            if (relatedUnknown) {
                Text(
                    "相关标签未知（请求超时）",
                    color = GlasmioTheme.colors.secondaryContent,
                    style = GlasmioTheme.typography.bodySmall,
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (related in relatedTags) {
                        Row(
                            Modifier.clip(RoundedCornerShape(50))
                                .background(GlasmioTheme.colors.elevatedBackground)
                                .clickable { onTagsChange(tags + related.value) }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.size(8.dp)
                                    .clip(CircleShape)
                                    .background(tagCategoryColor(related.category)),
                            )
                            Spacer(Modifier.size(6.dp))
                            Text(
                                related.zh ?: related.value,
                                style = GlasmioTheme.typography.bodyMedium,
                                maxLines = 1,
                            )
                            if (related.postCount > 0) {
                                Spacer(Modifier.size(5.dp))
                                Text(
                                    formatCount(related.postCount),
                                    color = GlasmioTheme.colors.secondaryContent,
                                    style = GlasmioTheme.typography.bodySmall,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
        suggestError?.let { message ->
            Text(
                message,
                color = GlasmioTheme.colors.destructive,
                style = GlasmioTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (input.isNotBlank() && suggestions.isNotEmpty()) {
            Column(
                Modifier.weight(1f).fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(top = 4.dp),
            ) {
                for ((index, suggestion) in suggestions.withIndex()) {
                    if (index > 0) Box(Modifier.fillMaxWidth().padding(start = 20.dp).height(0.5.dp).background(GlasmioTheme.colors.separator))
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                if (suggestion.value !in tags) {
                                    onTagsChange(tags + suggestion.value)
                                }
                                onInputChange("")
                                suggestions = emptyList()
                            }
                            .padding(vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(10.dp)
                                .clip(CircleShape)
                                .background(tagCategoryColor(suggestion.category)),
                        )
                        Spacer(Modifier.size(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                suggestion.zh ?: suggestion.value,
                                style = GlasmioTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (suggestion.zh != null) {
                                Text(
                                    suggestion.value,
                                    color = GlasmioTheme.colors.secondaryContent,
                                    style = GlasmioTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Text(
                            formatCount(suggestion.postCount),
                            color = GlasmioTheme.colors.secondaryContent,
                            style = GlasmioTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
        if (input.isBlank() || suggestions.isEmpty()) {
            Spacer(Modifier.weight(1f))
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (tags.isNotEmpty()) {
                GlasmioButton(
                    onClick = { onTagsChange(emptyList()) },
                    size = GlasmioButtonSize.Small,
                ) { Text("清空") }
                Spacer(Modifier.size(8.dp))
            }
            if (tags.isNotEmpty()) {
                GlasmioButton(onClick = { onSaveSearch(tags.joinToString(" ")) }, size = GlasmioButtonSize.Small) { Text("保存此搜索") }
                Spacer(Modifier.size(8.dp))
            }
        }
    }
    }
}

fun formatCount(count: Int): String = formatCount(count.toLong())

fun formatCount(count: Long): String = when {
    count >= 1_000_000 -> "%.1fM".format(count / 1_000_000.0)
    count >= 1_000 -> "%.1fk".format(count / 1_000.0)
    else -> count.toString()
}

@Composable
fun SettingsScreen(
    repository: DataRepository,
    loginName: String?,
    autoUpdate: Boolean,
    onAutoUpdateChange: (Boolean) -> Unit,
    onLogin: (String, String) -> Unit,
    onLogout: () -> Unit,
    updater: UpdateController,
    tagData: TagDataController,
    onGallery: () -> Unit,
    onFavorites: () -> Boolean,
    onSearch: () -> Unit,
    showMessage: (String) -> Unit,
    blacklistTags: Set<String> = emptySet(),
    onBlacklistChange: (Set<String>) -> Unit = {},
    // 设置页滚动状态由 ViewModel 持有：配置变更保留、重按设置 tab 回顶
    scrollState: ScrollState = ScrollState(0),
    headerPadding: PaddingValues,
    entryKey: String,
    active: Boolean,
    registry: PageChromeRegistry,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var blacklistInput by rememberSaveable { mutableStateOf("") }
    var blacklistOpen by rememberSaveable { mutableStateOf(false) }
    var blacklistInfos by remember { mutableStateOf<Map<String, TagInfo>>(emptyMap()) }
    LaunchedEffect(blacklistTags, tagData.readyVersion) {
        blacklistInfos = if (blacklistTags.isEmpty()) emptyMap() else withContext(Dispatchers.IO) {
            runCatching { tagData.lookup(blacklistTags.toList()) }.getOrDefault(emptyMap())
        }
    }
    var usernameInput by rememberSaveable { mutableStateOf("") }
    var apiKeyInput by remember { mutableStateOf("") }
    var verifying by remember { mutableStateOf(false) }
    var loginError by remember { mutableStateOf<String?>(null) }
    val colors = GlasmioTheme.colors

    @Composable
    fun Section(title: String, content: @Composable () -> Unit) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            // 标题自带标准内边距（横 20/上 8/下 6），这里只留区块间隔
            GlasmioPreferenceGroupTitle(title, Modifier.padding(top = 22.dp))
            GlasmioGroupedList { content() }
        }
    }

    @Composable
    fun Footer(text: String, color: Color = colors.secondaryContent) {
        Text(
            text,
            color = color,
            style = GlasmioTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
    }

    // 设置页同框架：PageBody 滚动边缘模糊（进度驱动）+ 大标题首项收缩
    val collapseState = rememberScrollCollapseState(scrollState)
    val scrollEdgeState = rememberScrollEdgeState(
        stateKey = scrollState,
        firstVisibleItemIndex = { 0 },
        firstVisibleItemScrollOffset = { scrollState.value },
    )
    SideEffect { registry.register(entryKey, collapseState, scrollState, active) }
    DisposableEffect(scrollState) {
        onDispose { registry.unregister(scrollState) }
    }
    Box(
        Modifier.fillMaxSize().background(colors.groupedBackground)
            .windowInsetsPadding(
                WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
            ),
    ) {
      GlasmioPageBody(
        contentPadding = PaddingValues(
            top = headerPadding.calculateTopPadding(),
            bottom = bottomContentPadding(),
        ),
        scrollBarState = scrollState,
        topBarBlurProgress = { scrollEdgeState.value },
        modifier = Modifier.fillMaxSize(),
      ) { padding ->
        Column(
            Modifier.fillMaxSize()
                .verticalScroll(scrollState)
                .padding(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding(),
                ),
        ) {
            Box(Modifier.padding(horizontal = 16.dp)) {
                LargeTitle("设置", collapseState)
            }
            Section("Danbooru 账号") {
                if (loginName != null) {
                    GlasmioListRow("已登录", detail = loginName, showTopSeparator = false, showDisclosure = false)
                    GlasmioListRow(
                        "退出登录",
                        titleColor = colors.destructive,
                        onClick = onLogout,
                    )
                } else {
                    GlasmioTextField(
                        value = usernameInput,
                        onValueChange = { usernameInput = it },
                        placeholder = "用户名",
                    )
                    GlasmioTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        placeholder = "API key",
                        visualTransformation = PasswordVisualTransformation(),
                    )
                    GlasmioListRow(
                        if (verifying) "验证中…" else "登录",
                        titleColor = colors.accent,
                        onClick = {
                            if (verifying) return@GlasmioListRow
                            val name = usernameInput.trim()
                            val key = apiKeyInput.trim()
                            if (name.isEmpty() || key.isEmpty()) {
                                loginError = "用户名和 API key 都要填"
                                return@GlasmioListRow
                            }
                            verifying = true
                            loginError = null
                            scope.launch {
                                try {
                                    val verifiedName = repository.verifyLogin(name, key)
                                    apiKeyInput = ""
                                    onLogin(verifiedName, key)
                                    showMessage("已登录：$verifiedName")
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    loginError = e.message ?: e.javaClass.simpleName
                                } finally {
                                    verifying = false
                                }
                            }
                        },
                    )
                }
            }
            Footer(
                "在 danbooru.donmai.us 登录后于个人资料页生成 API key，填到这里。" +
                    "只保存在本机应用私有存储，用于收藏与查看我的收藏。",
            )
            loginError?.let { Footer(it, colors.destructive) }

            Section("黑名单") {
                GlasmioListRow(
                    "黑名单",
                    detail = "${blacklistTags.size} 个",
                    showTopSeparator = false,
                    onClick = { blacklistOpen = true },
                )
            }
            Footer("含黑名单标签的帖子不在列表显示。登录后与账号同步。")

            Section("图片缓存") {
                GlasmioListRow(
                    "清除图片缓存",
                    titleColor = colors.accent,
                    showTopSeparator = false,
                    onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                val loader = SingletonImageLoader.get(context)
                                loader.memoryCache?.clear()
                                loader.diskCache?.clear()
                            }
                            showMessage("图片缓存已清除")
                        }
                    },
                )
            }

            Section("更新") {
                GlasmioListRow(
                    "当前版本",
                    detail = "${updater.versionName} (${updater.versionCode})",
                    showTopSeparator = false,
                    showDisclosure = false,
                )
                GlasmioSwitchPreference(
                    title = { Text("启动时自动检查更新") },
                    checked = autoUpdate,
                    onCheckedChange = onAutoUpdateChange,
                    switchContentDescription = "启动时自动检查更新",
                )
                GlasmioListRow(
                    "检查更新",
                    titleColor = if (updater.busy) colors.secondaryContent else colors.accent,
                    onClick = { if (!updater.busy) updater.updateNow() },
                )
            }
            Footer(updater.status)

            Section("标签中文数据") {
                GlasmioListRow(
                    "数据条数",
                    detail = if (tagData.entryCount > 0) "${tagData.entryCount} 条" else "未下载",
                    showTopSeparator = false,
                    showDisclosure = false,
                )
                GlasmioListRow("更新时间", detail = tagData.updatedAtText, showDisclosure = false)
                GlasmioListRow("占用空间", detail = tagData.databaseSizeText(), showDisclosure = false)
                GlasmioListRow(
                    if (tagData.busy) "更新中…" else "检查更新",
                    titleColor = if (tagData.busy) colors.secondaryContent else colors.accent,
                    onClick = { if (!tagData.busy) tagData.checkAndUpdate(manual = true) },
                )
            }
            Footer(
                tagData.status + "。译名、别名与注释来自 amenorira/danbooru-tags-data-zh" +
                    "（MITNC-1.0），回前台自动检查、按分类增量更新。",
            )

            Section("崩溃日志") {
                var crashExpanded by rememberSaveable { mutableStateOf(false) }
                var crashTick by remember { mutableIntStateOf(0) }
                val crashCount = remember(crashTick) { CrashLog.count(context) }
                GlasmioListRow(
                    "崩溃日志",
                    detail = if (crashCount == 0) "无" else "$crashCount 条",
                    showTopSeparator = false,
                    onClick = { if (crashCount > 0) crashExpanded = !crashExpanded },
                )
                if (crashExpanded && crashCount > 0) {
                    val crashText = remember(crashTick) { CrashLog.latestText(context).orEmpty() }
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(
                            crashText,
                            color = colors.secondaryContent,
                            style = GlasmioTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                        )
                    }
                    GlasmioListRow(
                        "复制日志",
                        onClick = {
                            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                                as android.content.ClipboardManager
                            clipboard.setPrimaryClip(
                                android.content.ClipData.newPlainText("nilbooru crash log", crashText),
                            )
                            showMessage("崩溃日志已复制")
                        },
                    )
                    GlasmioListRow(
                        "分享日志",
                        onClick = {
                            val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(android.content.Intent.EXTRA_TEXT, crashText)
                            }
                            context.startActivity(
                                android.content.Intent.createChooser(intent, "分享崩溃日志"),
                            )
                        },
                    )
                    GlasmioListRow(
                        "清空日志",
                        onClick = {
                            CrashLog.clear(context)
                            crashExpanded = false
                            crashTick++
                        },
                    )
                }
            }

            Section("关于") {
                Text(
                    "nilbooru 是 danbooru.donmai.us 的第三方客户端，内容来自该站点。" +
                        "标签中文译名来自社区数据 danbooru-tags-data-zh。" +
                        "瀑布流用 sample、查看器用 sample、查看原图与下载用 original。",
                    color = colors.secondaryContent,
                    style = GlasmioTheme.typography.bodySmall,
                    modifier = Modifier.padding(18.dp),
                )
            }
        }

      }
        if (!blacklistOpen) GlasmioPageTitle(entryKey)

        // 黑名单子页：设置内覆盖层，返回落设置（BackHandler 后注册优先于设置页的）
        BackHandler(enabled = blacklistOpen) { blacklistOpen = false }
        if (blacklistOpen) {
            Box(Modifier.fillMaxSize().background(colors.groupedBackground)) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlasmioIconButton(onClick = { blacklistOpen = false }) {
                        SfIcon("chevron.left", contentDescription = "返回设置")
                    }
                    Spacer(Modifier.size(12.dp))
                    Text(
                        "黑名单",
                        style = GlasmioTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Column(
                    Modifier.fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .padding(
                            bottom = bottomContentPadding(),
                        ),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlasmioTextField(
                            value = blacklistInput,
                            onValueChange = { blacklistInput = it },
                            placeholder = "输入要屏蔽的标签",
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.size(8.dp))
                        GlasmioButton(
                            onClick = {
                                val tag = normalizeTagInput(blacklistInput)
                                if (tag.isNotBlank()) {
                                    onBlacklistChange(blacklistTags + tag)
                                    blacklistInput = ""
                                }
                            },
                            size = GlasmioButtonSize.Small,
                        ) { Text("添加") }
                    }
                    Spacer(Modifier.size(8.dp))
                    if (blacklistTags.isEmpty()) {
                        Text(
                            "暂无黑名单标签",
                            color = colors.secondaryContent,
                            style = GlasmioTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (tag in blacklistTags.sorted()) {
                                key(tag) {
                                    BlacklistChip(
                                        label = blacklistInfos[tag]?.zh
                                            ?.takeIf { it.isNotBlank() && it != tag } ?: tag,
                                        onDelete = { onBlacklistChange(blacklistTags - tag) },
                                    )
                                }
                            }
                        }
                    }
                    Footer("含黑名单标签的帖子不在列表显示，长按标签可移除。登录后与账号同步。")
                }
            }
            }
        }
    }
}

/**
 * 黑名单标签 chip：点按不删除，长按弹 GlasmioMenu 上下文菜单，菜单「删除」才删。
 * GlasmioMenu 锚点自带按住打开手势（库内 glasmioMenuGesture），锚点不挂点按即点按无动作；
 * chip 不带 ×，× 暗示点按删除，与长按菜单语义冲突。
 */
@Composable
private fun BlacklistChip(label: String, onDelete: () -> Unit) {
    val colors = GlasmioTheme.colors
    var menuExpanded by remember { mutableStateOf(false) }
    GlasmioMenu(
        expanded = menuExpanded,
        onExpandedChange = { menuExpanded = it },
        itemCount = 1,
        anchor = {
            Row(
                Modifier.clip(RoundedCornerShape(50))
                    .background(colors.destructive.copy(alpha = 0.12f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, color = colors.destructive, fontSize = 13.sp)
            }
        },
    ) { backdrop, close ->
        GlasmioMenuItem(
            title = "删除",
            onClick = { close(); onDelete() },
            destructive = true,
            systemName = "trash",
            backdrop = backdrop,
        )
    }
}

/** 查询串里可译的标签名：去掉 -/~ 前缀，metatag（含冒号）不译。 */
private fun queryTagNames(query: String): List<String> =
    splitSearchQuery(query).mapNotNull { token ->
        val name = token.trimStart('-', '~')
        name.takeIf { it.isNotEmpty() && ':' !in it }
    }

/** 查询串显示用中文：逐 token 译标签，-/~/metatag 保留原样，查不到保留原名。 */
private fun displayQueryZh(query: String, infos: Map<String, TagInfo>): String =
    splitSearchQuery(query).joinToString(" ") { token ->
        val name = token.trimStart('-', '~')
        val prefix = token.dropLast(name.length)
        val zh = if (':' in name) null else infos[name]?.zh?.takeIf { it.isNotBlank() && it != name }
        if (zh != null) prefix + zh else token
    }

/**
 * 保存的搜索（收藏页，分组卡片之下）：与分组同款 grouped list，
 * 红色「N 新」角标，进收藏页时逐条查最新帖与上次看到的 id 比较；
 * 点按执行搜索并标记已看清角标，删除走账号同步删除。
 */
@Composable
private fun SavedSearchSection(
    tagData: TagDataController,
    savedSearches: List<String>,
    savedSearchSeen: Map<String, Long>,
    onMarkSavedSeen: (String, Long) -> Unit,
    savedNewCounts: Map<String, Int>,
    savedNewLowerBounds: Map<String, Boolean>,
    savedLatestIds: Map<String, Long>,
    onCheckBadges: () -> Unit,
    onOpenSavedSearch: (String) -> Unit,
    onDeleteSavedSearch: (String) -> Unit,
    loginName: String?,
) {
    var tagInfos by remember { mutableStateOf<Map<String, TagInfo>>(emptyMap()) }
    LaunchedEffect(savedSearches, tagData.readyVersion) {
        val names = savedSearches.flatMap { queryTagNames(it) }.distinct()
        tagInfos = if (names.isEmpty()) emptyMap() else withContext(Dispatchers.IO) {
            runCatching { tagData.lookup(names) }.getOrDefault(emptyMap())
        }
    }
    // 角标读 Room，检查限频 5 分钟（repository 内），进收藏页不反复请求
    LaunchedEffect(savedSearches, loginName) {
        if (savedSearches.isNotEmpty()) onCheckBadges()
    }
    Column {
        GlasmioPreferenceGroupTitle("保存的搜索")
        GlasmioGroupedList {
            for ((index, saved) in savedSearches.withIndex()) {
                GlasmioListRow(
                    title = displayQueryZh(saved, tagInfos),
                    showTopSeparator = index > 0,
                    onClick = {
                        savedLatestIds[saved]?.let { onMarkSavedSeen(saved, it) }
                        onOpenSavedSearch(saved)
                    },
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val newCount = savedNewCounts[saved] ?: 0
                            if (newCount > 0) {
                                Text(
                                    // 真实计数显示确切数；只有下限时如实显示「N+」
                                    if (savedNewLowerBounds[saved] == true) {
                                        "$newCount+ 新"
                                    } else {
                                        "$newCount 新"
                                    },
                                    color = Color.White,
                                    style = GlasmioTheme.typography.labelSmall,
                                    modifier = Modifier
                                        .background(
                                            GlasmioTheme.colors.destructive,
                                            RoundedCornerShape(50),
                                        )
                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                                Spacer(Modifier.size(6.dp))
                            }
                            GlasmioButton(
                                onClick = { onDeleteSavedSearch(saved) },
                                size = GlasmioButtonSize.Small,
                                destructive = true,
                            ) { Text("删除") }
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun FavoriteGroupManageSection(
    repository: DataRepository,
    loginName: String,
    onBrowseGroup: (Long, String) -> Unit,
    showMessage: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    // 分组读 Room 本地，过期才后台刷新写库；断网显示缓存
    var groups by remember { mutableStateOf<List<FavoriteGroup>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var loadFailed by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableStateOf(0) }
    var renamingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var renameInput by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(loginName) {
        repository.observeGroups(loginName).collect {
            groups = it
            if (it.isNotEmpty()) loaded = true
        }
    }
    LaunchedEffect(loginName, reloadKey) {
        val ok = repository.refreshGroups(loginName, force = reloadKey > 0)
        loadFailed = !ok && groups.isEmpty()
        loaded = true
    }
    Column {
        GlasmioPreferenceGroupTitle("收藏分组")
        GlasmioGroupedList {
            if (!loaded) {
                GlasmioListRow("加载中…", showTopSeparator = false, showDisclosure = false)
            } else if (loadFailed) {
                GlasmioListRow(
                    "加载失败，点按重试",
                    titleColor = GlasmioTheme.colors.destructive,
                    showTopSeparator = false,
                    onClick = { reloadKey++ },
                )
            } else if (groups.isEmpty()) {
                GlasmioListRow("暂无分组，在详情里新建", showTopSeparator = false, showDisclosure = false)
            } else {
                for ((index, group) in groups.withIndex()) {
                    if (renamingId == group.id) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlasmioTextField(
                                value = renameInput,
                                onValueChange = { renameInput = it },
                                placeholder = "分组名",
                                modifier = Modifier.weight(1f),
                            )
                            GlasmioButton(
                                onClick = {
                                    val name = renameInput.trim()
                                    if (name.isEmpty()) return@GlasmioButton
                                    scope.launch {
                                        repository.renameGroup(loginName, group.id, name)
                                            .onSuccess {
                                                renamingId = null
                                                showMessage("已改名")
                                            }
                                            .onFailure {
                                                showMessage("改名失败：${it.message ?: it.javaClass.simpleName}")
                                            }
                                    }
                                },
                                size = GlasmioButtonSize.Small,
                            ) { Text("保存") }
                            Spacer(Modifier.size(6.dp))
                            GlasmioButton(
                                onClick = { renamingId = null },
                                size = GlasmioButtonSize.Small,
                            ) { Text("取消") }
                        }
                    } else {
                        GlasmioListRow(
                            title = group.name,
                            detail = "${group.postCount} 张",
                            showTopSeparator = index > 0,
                            onClick = { onBrowseGroup(group.id, group.name) },
                            trailing = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    GlasmioButton(
                                        onClick = {
                                            renamingId = group.id
                                            renameInput = group.name
                                        },
                                        size = GlasmioButtonSize.Small,
                                    ) { Text("改名") }
                                    Spacer(Modifier.size(6.dp))
                                    GlasmioButton(
                                        onClick = {
                                            scope.launch {
                                                repository.deleteGroup(loginName, group.id)
                                                    .onSuccess { showMessage("已删除分组「${group.name}」") }
                                                    .onFailure {
                                                        showMessage("删除失败：${it.message ?: it.javaClass.simpleName}")
                                                    }
                                            }
                                        },
                                        size = GlasmioButtonSize.Small,
                                        destructive = true,
                                    ) { Text("删除") }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}


/**
 * 首页顶栏（覆盖层，采样层外）：标题按 iOS 26 纯文字（无胶囊），
 * 排序分段与搜索返回钮在覆盖层采样网格，真玻璃折射。
 * 采样层内同款控件会因 emptyBackdrop 退成假灰，故顶栏整体放覆盖层。
 */
/** 排序分段：最新/热门/高分/收藏。HeaderSpec 无分段槽位，作 chrome 悬浮行在 header 下（MainActivity），收藏页不显示。 */
@Composable
internal fun SortSegmented(sort: GallerySort, onSortChange: (GallerySort) -> Unit) {
    GlasmioSegmentedControl(
        items = GallerySort.entries.map { it to it.label },
        selected = sort,
        onSelected = onSortChange,
        // 顶栏浮在网格图上：采样 chrome 层页面录制（默认 emptyBackdrop 轨道透明压花图）
        backdrop = GlasmioLocalBackdrop.current,
        modifier = Modifier.fillMaxWidth(),
        height = 38.dp,
    )
}

/**
 * 筛选面板：分级/类型/分数下限/收藏数下限/
 * 时间范围/分辨率下限，全部用分段。状态与搜索页共用一份，
 * 改动即时生效（调用方刷新 feed），「重置」回全部默认。
 */
@Composable
fun FilterSheet(
    visible: Boolean,
    filter: FeedFilter,
    onFilterChange: (FeedFilter) -> Unit,
    onDismiss: () -> Unit,
) {
    GlasmioBottomSheet(
        visible = visible,
        onDismissRequest = onDismiss,
        // 三处 sheet 统一实色材质：库按档位变材质（large 实色、medium/fit 玻璃采样页面），
        // 统一采样纯色 groupedBackground，任何档位都不透出下方内容
        backdrop = rememberCanvasBackdrop(GlasmioTheme.colors.groupedBackground),
        skipPartiallyExpanded = true,
        fitContent = true,
        title = "筛选",
        topBar = {
            GlasmioSheetTopToolbar("筛选", actions = {
                GlasmioSheetToolbarButton(onClick = onDismiss) {
                    SfIcon("xmark", "关闭")
                }
            })
        },
    ) {
        // topBar 浮在内容上（demo 标准接法）：内容消费 sheet 内边距给顶栏让位
        val sheetPadding = LocalGlasmioSheetContentPadding.current
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(
                    top = sheetPadding.calculateTopPadding() + 8.dp,
                    bottom = sheetPadding.calculateBottomPadding() + 20.dp,
                ),
        ) {
            FilterSegmentSection(
                title = "分级",
                items = RatingFilter.entries.map { it to it.label },
                selected = filter.rating,
                onSelected = { onFilterChange(filter.copy(rating = it)) },
            )

            FilterSegmentSection(
                title = "类型",
                items = TypeFilter.entries.map { it to it.label },
                selected = filter.type,
                onSelected = { onFilterChange(filter.copy(type = it)) },
            )
            FilterSegmentSection(
                title = "分数下限",
                items = MIN_COUNT_PRESETS.map { it to if (it == 0) "不限" else "≥$it" },
                selected = filter.minScore,
                onSelected = { onFilterChange(filter.copy(minScore = it)) },
            )
            FilterSegmentSection(
                title = "收藏数下限",
                items = MIN_COUNT_PRESETS.map { it to if (it == 0) "不限" else "≥$it" },
                selected = filter.minFav,
                onSelected = { onFilterChange(filter.copy(minFav = it)) },
            )
            FilterSegmentSection(
                title = "时间范围",
                items = DateFilter.entries.map { it to it.label },
                selected = filter.date,
                onSelected = { onFilterChange(filter.copy(date = it)) },
            )
            FilterSegmentSection(
                title = "分辨率下限",
                items = ResolutionFilter.entries.map { it to it.label },
                selected = filter.resolution,
                onSelected = { onFilterChange(filter.copy(resolution = it)) },
            )

            Spacer(Modifier.size(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                GlasmioButton(
                    onClick = { onFilterChange(FeedFilter()) },
                    enabled = !filter.isDefault,
                ) { Text("重置筛选") }
            }
        }
    }
}

@Composable
private fun <T> FilterSegmentSection(
    title: String,
    items: List<Pair<T, String>>,
    selected: T,
    onSelected: (T) -> Unit,
) {
    GlasmioPreferenceGroupTitle(title)
    GlasmioSegmentedControl(
        items = items,
        selected = selected,
        onSelected = onSelected,
        modifier = Modifier.fillMaxWidth(),
        height = 38.dp,
    )
}
