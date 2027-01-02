package com.nlhaiuy.nilbooru

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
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
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Badge
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.scaffold.GlasmioProgressIndicator
import io.github.neoruaa.glasmio.scaffold.GlasmioPullToRefreshBox
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop as GlasmioLocalBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioBottomSheet
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioSheetToolbarButton
import io.github.neoruaa.glasmio.ui.GlasmioSheetTopToolbar
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.glasmioGroupedListRowBackground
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
import coil3.compose.AsyncImage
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
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged

/** 瀑布流卡片圆角；查看器端点开飞行 OverlayClip 共用同一形状。 */
internal val PostCardShape = RoundedCornerShape(12.dp)

/**
 * 共享元素动态开关（官方 SharedContentConfig.isEnabled，asplayer
 * 同接法）：修饰符常驻，只切是否参与匹配，不整段增删修饰符——
 * 增删会让共享节点在切换帧注销/注册，点开瞬间源卡片先消失
 * 露底色再展开（交接空帧）。只有开/关两态，config 用两个单例，
 * 翻转时换实例。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
private val EnabledSharedConfig = object : SharedTransitionScope.SharedContentConfig {
    override val SharedTransitionScope.SharedContentState.isEnabled: Boolean get() = true
}

@OptIn(ExperimentalSharedTransitionApi::class)
private val DisabledSharedConfig = object : SharedTransitionScope.SharedContentConfig {
    override val SharedTransitionScope.SharedContentState.isEnabled: Boolean get() = false
}

@OptIn(ExperimentalSharedTransitionApi::class)
internal fun sharedContentConfig(
    enabled: Boolean,
): SharedTransitionScope.SharedContentConfig =
    if (enabled) EnabledSharedConfig else DisabledSharedConfig
private val ChipShape = RoundedCornerShape(50)

/**
 * feed 分页持有者（官方 Paging 接法）：一条常驻 PagingData 流。
 * 每个保留场景（图库四排序各一、图库搜索一、收藏一，见
 * AppViewModel）各持一个 FeedPager + 各自 LazyPagingItems 常驻收集：
 * 切走不取消、切回恢复已加载页与滚动位置，不重新请求、不回顶
 * （官方多栈保留状态接法的数据层等价物）。
 * 本场景内换条件（改筛选/新搜索/账号变化）才 flatMapLatest 切内层
 * 流，旧内层流取消作废不堆积；cachedIn 只挂一次，界面
 * collectAsLazyPagingItems 的实例不换，换条件时旧列表保留到新
 * PagingData 就绪，不闪空。同一条件重复 load 不重发（currentKey
 * 守卫；账号变化使 key 变化照常切换）。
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

    /** 已 load 的查询；null = 从未访问（不预加载，首次切到才请求）。 */
    var loadedQuery: FeedQuery? = null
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
        loadedQuery = newQuery
        val key = repository.feedKey(newQuery.tagsQuery)
        if (key == currentKey) return
        currentKey = key
        keys.value = key
    }

    /** 退出登录清收藏 pager：流切空，不留旧账号列表在内存。 */
    fun clear() {
        currentKey = null
        loadedQuery = null
        keys.value = null
    }
}

/** peek 的越界安全版：列表收缩瞬间下标可能超界，返回 null 不崩。 */
internal fun LazyPagingItems<Post>.peekOrNull(index: Int): Post? =
    if (index in 0 until itemCount) peek(index) else null

enum class HomeTab(val label: String) {
    GALLERY("图库"),
    FAV("我的收藏"),
}

/** 首页场景（Navigation 3 entry 决定）：图库根/收藏根/搜索单 feed。 */
enum class HomeScene { GALLERY_ROOT, FAV_ROOT, FEED_SEARCH }

/** 收藏页三段：收藏图片/收藏分组/保存的搜索，各自一页左右滑。 */
enum class FavSection(val label: String) {
    POSTS("收藏图片"),
    GROUPS("收藏分组"),
    SAVED("保存的搜索"),
}

/**
 * 首页：图库根 = 四排序 HorizontalPager 左右滑（顶栏分段同步）；
 * 收藏根 = 收藏图片/收藏分组/保存的搜索三页 HorizontalPager
 * （顶栏分段同步），只组合当前页（beyondViewportPageCount=0，
 * 相邻页滑入时才组合），切到收藏页不再三段同屏全组合；
 * 标签搜索/分组/保存的搜索打开时是单 feed 网格（无左右滑，
 * 排序分段点按仍是新条件）。Pager 官方接法：rememberPagerState
 * 为页状态单一真相，分段点按 animateScrollToPage，滑动停稳
 * settledPage 回写排序/分段状态；每页网格滚动状态经根层
 * SaveableStateHolder 按 feed key 保存/恢复，各页位置保留。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun HomeScreen(
    scene: HomeScene,
    feed: FeedPager,
    gallerySortItems: Map<GallerySort, LazyPagingItems<Post>>,
    gallerySearchItems: LazyPagingItems<Post>,
    favItems: LazyPagingItems<Post>,
    gridStateHolder: androidx.compose.runtime.saveable.SaveableStateHolder,
    scrollTopRequest: AppViewModel.ScrollTopRequest?,
    onConsumeScrollTopRequest: (AppViewModel.ScrollTopRequest) -> Unit,
    pendingGridScroll: Int?,
    onPendingGridScrollDone: () -> Unit,
    tab: HomeTab,
    sort: GallerySort,
    onSortChange: (GallerySort) -> Unit,
    onEnsureSortLoaded: (GallerySort) -> Unit,
    favSection: FavSection,
    onFavSectionChange: (FavSection) -> Unit,
    sharedScope: SharedTransitionScope,
    animatedScope: AnimatedVisibilityScope,
    transitionRunning: Boolean,
    onPostClick: (Int) -> Unit,
    filter: FeedFilter,
    onVisibleRangeChange: (IntRange) -> Unit,
    tagData: TagDataController,
    savedSearches: List<String> = emptyList(),
    onDeleteSavedSearch: (String) -> Unit = {},
    savedSearchSeen: Map<String, Long> = emptyMap(),
    onMarkSavedSeen: (String, Long) -> Unit = { _, _ -> },
    savedNewCounts: Map<String, Int> = emptyMap(),
    savedNewLowerBounds: Map<String, Boolean> = emptyMap(),
    savedLatestIds: Map<String, Long> = emptyMap(),
    onCheckBadges: () -> Unit = {},
    favGroups: List<FavoriteGroup> = emptyList(),
    favGroupsLoaded: Boolean = false,
    favGroupsLoadFailed: Boolean = false,
    onRetryFavGroups: () -> Unit = {},
    savedTagInfos: Map<String, TagInfo> = emptyMap(),
    repository: DataRepository,
    vm: AppViewModel,
    loginName: String? = null,
    onBrowseGroup: (Long, String) -> Unit = { _, _ -> },
    onOpenSavedSearch: (String) -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val gridTopPadding = contentPadding.calculateTopPadding()
    val gridBottomPadding = contentPadding.calculateBottomPadding()

    Box {
    Box(Modifier.fillMaxSize().background(GlasmioTheme.colors.groupedBackground)) {
        Box(Modifier.fillMaxSize()) {
            when {
                scene == HomeScene.GALLERY_ROOT -> GallerySortPager(
                    gallerySortItems = gallerySortItems,
                    gridStateHolder = gridStateHolder,
                    scrollTopRequest = scrollTopRequest,
                    onConsumeScrollTopRequest = onConsumeScrollTopRequest,
                    pendingGridScroll = pendingGridScroll,
                    onPendingGridScrollDone = onPendingGridScrollDone,
                    sort = sort,
                    onSortChange = onSortChange,
                    onEnsureSortLoaded = onEnsureSortLoaded,
                    filter = filter,
                    sharedScope = sharedScope,
                    animatedScope = animatedScope,
                    transitionRunning = transitionRunning,
                    onPostClick = onPostClick,
                    onVisibleRangeChange = onVisibleRangeChange,
                    gridTopPadding = gridTopPadding,
                    gridBottomPadding = gridBottomPadding,
                )
                scene == HomeScene.FAV_ROOT -> FavSectionPager(
                    favItems = favItems,
                    gridStateHolder = gridStateHolder,
                    scrollTopRequest = scrollTopRequest,
                    onConsumeScrollTopRequest = onConsumeScrollTopRequest,
                    pendingGridScroll = pendingGridScroll,
                    onPendingGridScrollDone = onPendingGridScrollDone,
                    favSection = favSection,
                    onFavSectionChange = onFavSectionChange,
                    sharedScope = sharedScope,
                    animatedScope = animatedScope,
                    transitionRunning = transitionRunning,
                    onPostClick = onPostClick,
                    onVisibleRangeChange = onVisibleRangeChange,
                    tagData = tagData,
                    savedSearches = savedSearches,
                    onDeleteSavedSearch = onDeleteSavedSearch,
                    savedSearchSeen = savedSearchSeen,
                    onMarkSavedSeen = onMarkSavedSeen,
                    savedNewCounts = savedNewCounts,
                    savedNewLowerBounds = savedNewLowerBounds,
                    savedLatestIds = savedLatestIds,
                    onCheckBadges = onCheckBadges,
                    favGroups = favGroups,
                    favGroupsLoaded = favGroupsLoaded,
                    favGroupsLoadFailed = favGroupsLoadFailed,
                    onRetryFavGroups = onRetryFavGroups,
                    savedTagInfos = savedTagInfos,
                    vm = vm,
                    loginName = loginName,
                    onBrowseGroup = onBrowseGroup,
                    onOpenSavedSearch = onOpenSavedSearch,
                    gridTopPadding = gridTopPadding,
                    gridBottomPadding = gridBottomPadding,
                )
                else -> {
                    // 搜索/分组/保存的搜索单 feed：无左右滑，滚动 key
                    // 与根层 feedScrollKey 同公式，回顶/落点请求照常执行
                    val items = if (tab == HomeTab.FAV) favItems else gallerySearchItems
                    FeedGridPage(
                        scrollKey = "${tab.name}\n${feed.query.tagsQuery}",
                        pagingItems = items,
                        gridStateHolder = gridStateHolder,
                        isActive = true,
                        sharedEnabled = true,
                        scrollTopRequest = scrollTopRequest,
                        onConsumeScrollTopRequest = onConsumeScrollTopRequest,
                        pendingGridScroll = pendingGridScroll,
                        onPendingGridScrollDone = onPendingGridScrollDone,
                        sharedScope = sharedScope,
                        animatedScope = animatedScope,
                        transitionRunning = transitionRunning,
                        onPostClick = onPostClick,
                        onVisibleRangeChange = onVisibleRangeChange,
                        gridTopPadding = gridTopPadding,
                        gridBottomPadding = gridBottomPadding,
                    )
                }
            }
        }

        // 渐隐罩进共享转场 overlay（z=0.5，飞行图之上、查看器
        // 控件 z=1 之下）并随转场淡出/淡入：飞行图穿过顶/底
        // 边缘时被罩正常淡掉，不在起飞/落地帧亮度跳变。
        ScrollEdgeFade(
            Modifier.align(Alignment.TopCenter),
            sharedScope = sharedScope, animatedScope = animatedScope,
        )
        ScrollEdgeFade(
            Modifier.align(Alignment.BottomCenter), top = false,
            sharedScope = sharedScope, animatedScope = animatedScope,
        )

    }
    }
}

/**
 * 图库四排序左右滑：HorizontalPager 官方接法。pagerState 是页
 * 状态真相：顶栏分段点按改 sort 状态，这里 animateScrollToPage
 * 跟随；手指滑动停稳 settledPage 回写 sort（applySort 存
 * Prefs + 切保留流身份）。滑向未访问排序先预载其保留流
 * （currentPage 变化即 ensure，不等停稳才请求）。
 * beyondViewportPageCount=0：只组合当前页，相邻页滑入才组合
 * （数据已在保留流里，首帧即有）；同时避免多页同帖卡片
 * sharedElement key 重复——只有停稳页卡片启用共享匹配
 * （修饰符常驻，isEnabled 开关，见 sharedContentConfig）。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun GallerySortPager(
    gallerySortItems: Map<GallerySort, LazyPagingItems<Post>>,
    gridStateHolder: androidx.compose.runtime.saveable.SaveableStateHolder,
    scrollTopRequest: AppViewModel.ScrollTopRequest?,
    onConsumeScrollTopRequest: (AppViewModel.ScrollTopRequest) -> Unit,
    pendingGridScroll: Int?,
    onPendingGridScrollDone: () -> Unit,
    sort: GallerySort,
    onSortChange: (GallerySort) -> Unit,
    onEnsureSortLoaded: (GallerySort) -> Unit,
    filter: FeedFilter,
    sharedScope: SharedTransitionScope,
    animatedScope: AnimatedVisibilityScope,
    transitionRunning: Boolean,
    onPostClick: (Int) -> Unit,
    onVisibleRangeChange: (IntRange) -> Unit,
    gridTopPadding: androidx.compose.ui.unit.Dp,
    gridBottomPadding: androidx.compose.ui.unit.Dp,
) {
    val pagerState = androidx.compose.foundation.pager.rememberPagerState(
        initialPage = sort.ordinal,
        pageCount = { GallerySort.entries.size },
    )
    val currentSort by androidx.compose.runtime.rememberUpdatedState(sort)
    // 分段点按（sort 外部变化）-> pager 动画跟随；滑动停稳回写
    // sort 时 pager 已在该页，不重复动画
    LaunchedEffect(sort) {
        if (pagerState.currentPage != sort.ordinal && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(sort.ordinal)
        }
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            val settled = GallerySort.entries[page]
            if (settled != currentSort) onSortChange(settled)
        }
    }
    // 滑向哪页预载哪页（当前筛选条件），停稳时数据已就绪；
    // currentPage 走 snapshotFlow 读，不在组合期订阅整页重组
    LaunchedEffect(pagerState, filter) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            onEnsureSortLoaded(GallerySort.entries[page])
        }
    }
    androidx.compose.foundation.pager.HorizontalPager(
        state = pagerState,
        beyondViewportPageCount = 0,
        key = { GallerySort.entries[it].name },
        modifier = Modifier.fillMaxSize(),
    ) { page ->
        val pageSort = GallerySort.entries[page]
        val isSettledPage by remember(page, pagerState) {
            derivedStateOf { pagerState.settledPage == page }
        }
        FeedGridPage(
            scrollKey = "${HomeTab.GALLERY.name}\n${galleryQuery(pageSort, filter).tagsQuery}",
            pagingItems = gallerySortItems.getValue(pageSort),
            gridStateHolder = gridStateHolder,
            // 停稳且排序状态已回写才算活动页：查看器读的活动
            // feed 与本页一致，点开不开错帖
            isActive = isSettledPage && pageSort == sort,
            sharedEnabled = isSettledPage && pageSort == sort,
            scrollTopRequest = scrollTopRequest,
            onConsumeScrollTopRequest = onConsumeScrollTopRequest,
            pendingGridScroll = pendingGridScroll,
            onPendingGridScrollDone = onPendingGridScrollDone,
            sharedScope = sharedScope,
            animatedScope = animatedScope,
            transitionRunning = transitionRunning,
            onPostClick = onPostClick,
            onVisibleRangeChange = onVisibleRangeChange,
            gridTopPadding = gridTopPadding,
            gridBottomPadding = gridBottomPadding,
        )
    }
}

/**
 * 收藏三页左右滑：收藏图片（瀑布流）/收藏分组/保存的搜索，
 * 顶栏分段同步。只组合当前页（beyondViewportPageCount=0），
 * 切到收藏页只组合收藏图片网格，分组/保存搜索列表滑到才
 * 组合——此前三段同屏全组合是切换卡顿来源。各页滚动状态经
 * SaveableStateHolder 按页 key 保留。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun FavSectionPager(
    favItems: LazyPagingItems<Post>,
    gridStateHolder: androidx.compose.runtime.saveable.SaveableStateHolder,
    scrollTopRequest: AppViewModel.ScrollTopRequest?,
    onConsumeScrollTopRequest: (AppViewModel.ScrollTopRequest) -> Unit,
    pendingGridScroll: Int?,
    onPendingGridScrollDone: () -> Unit,
    favSection: FavSection,
    onFavSectionChange: (FavSection) -> Unit,
    sharedScope: SharedTransitionScope,
    animatedScope: AnimatedVisibilityScope,
    transitionRunning: Boolean,
    onPostClick: (Int) -> Unit,
    onVisibleRangeChange: (IntRange) -> Unit,
    tagData: TagDataController,
    savedSearches: List<String>,
    onDeleteSavedSearch: (String) -> Unit,
    savedSearchSeen: Map<String, Long>,
    onMarkSavedSeen: (String, Long) -> Unit,
    savedNewCounts: Map<String, Int>,
    savedNewLowerBounds: Map<String, Boolean>,
    savedLatestIds: Map<String, Long>,
    onCheckBadges: () -> Unit,
    favGroups: List<FavoriteGroup>,
    favGroupsLoaded: Boolean,
    favGroupsLoadFailed: Boolean,
    onRetryFavGroups: () -> Unit,
    savedTagInfos: Map<String, TagInfo>,
    vm: AppViewModel,
    loginName: String?,
    onBrowseGroup: (Long, String) -> Unit,
    onOpenSavedSearch: (String) -> Unit,
    gridTopPadding: androidx.compose.ui.unit.Dp,
    gridBottomPadding: androidx.compose.ui.unit.Dp,
) {
    val pagerState = androidx.compose.foundation.pager.rememberPagerState(
        initialPage = favSection.ordinal,
        pageCount = { FavSection.entries.size },
    )
    val currentSection by androidx.compose.runtime.rememberUpdatedState(favSection)
    LaunchedEffect(favSection) {
        if (pagerState.currentPage != favSection.ordinal && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(favSection.ordinal)
        }
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            val settled = FavSection.entries[page]
            if (settled != currentSection) onFavSectionChange(settled)
        }
    }
    androidx.compose.foundation.pager.HorizontalPager(
        state = pagerState,
        beyondViewportPageCount = 0,
        key = { FavSection.entries[it].name },
        modifier = Modifier.fillMaxSize(),
    ) { page ->
        val isSettledPage by remember(page, pagerState) {
            derivedStateOf { pagerState.settledPage == page }
        }
        when (FavSection.entries[page]) {
            FavSection.POSTS -> {
                ProbeFavComposition(
                    "收藏图片页",
                    "收藏帖=${favItems.itemCount} 分组=${favGroups.size} 保存搜索=${savedSearches.size}",
                )
                FeedGridPage(
                    scrollKey = "${HomeTab.FAV.name}\n${favQuery(loginName ?: "").tagsQuery}",
                    pagingItems = favItems,
                    gridStateHolder = gridStateHolder,
                    isActive = isSettledPage,
                    sharedEnabled = isSettledPage,
                    scrollTopRequest = scrollTopRequest,
                    onConsumeScrollTopRequest = onConsumeScrollTopRequest,
                    pendingGridScroll = pendingGridScroll,
                    onPendingGridScrollDone = onPendingGridScrollDone,
                    sharedScope = sharedScope,
                    animatedScope = animatedScope,
                    transitionRunning = transitionRunning,
                    onPostClick = onPostClick,
                    onVisibleRangeChange = onVisibleRangeChange,
                    gridTopPadding = gridTopPadding,
                    gridBottomPadding = gridBottomPadding,
                )
            }
            FavSection.GROUPS -> {
                ProbeFavComposition(
                    "收藏分组页",
                    "分组=${favGroups.size} 已加载=$favGroupsLoaded",
                )
                FavoriteGroupManageSection(
                    vm,
                    loginName,
                    onBrowseGroup,
                    groups = favGroups,
                    loaded = favGroupsLoaded,
                    loadFailed = favGroupsLoadFailed,
                    onRetry = onRetryFavGroups,
                    gridStateHolder = gridStateHolder,
                    gridTopPadding = gridTopPadding,
                    gridBottomPadding = gridBottomPadding,
                )
            }
            FavSection.SAVED -> {
                ProbeFavComposition(
                    "保存的搜索页",
                    "保存搜索=${savedSearches.size}",
                )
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
                    tagInfos = savedTagInfos,
                    gridStateHolder = gridStateHolder,
                    gridTopPadding = gridTopPadding,
                    gridBottomPadding = gridBottomPadding,
                )
            }
        }
    }
}

/**
 * 探针收藏页组合记录：页面 remember 到首个 SideEffect 的耗时
 * 近似（只含组合，不含布局/绘制）+ 条目数，离开组合也记。
 * 探针关时零记录（只剩 remember 时间戳）。
 */
@Composable
private fun ProbeFavComposition(name: String, detail: String) {
    val startNs = remember { System.nanoTime() }
    var logged by remember { mutableStateOf(false) }
    androidx.compose.runtime.SideEffect {
        if (!logged) {
            logged = true
            val ms = (System.nanoTime() - startNs) / 1_000_000.0
            FlickerProbe.fav("组合 $name $detail 组合耗时≈${"%.1f".format(ms)}ms")
        }
    }
    DisposableEffect(Unit) {
        onDispose { FlickerProbe.fav("离开组合 $name") }
    }
}

/**
 * 收藏分组/保存的搜索列表页：官方 LazyColumn 只组合可见行
 * （此前 Column+verticalScroll 全量组合，30 条保存搜索组合
 * 25.7ms 掉帧，探针实证）；滚动状态 rememberLazyListState
 * 经 SaveableStateHolder 按页 key 保存/恢复（与 feed 网格同
 * 官方接法），切页/进程回收恢复各自位置。
 * key 带 -lazy 后缀：旧版同 key 存的是 ScrollState 像素值，
 * 与 LazyListState 保存类型不同，换 key 避免旧值恢复进新
 * 状态（升级后这两页位置重置一次，声明）。
 */
@Composable
private fun FavLazyListPage(
    scrollKey: String,
    gridStateHolder: androidx.compose.runtime.saveable.SaveableStateHolder,
    gridTopPadding: androidx.compose.ui.unit.Dp,
    gridBottomPadding: androidx.compose.ui.unit.Dp,
    content: LazyListScope.() -> Unit,
) {
    gridStateHolder.SaveableStateProvider(scrollKey) {
        val listState = rememberLazyListState()
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
                ),
            contentPadding = PaddingValues(
                start = 8.dp,
                end = 8.dp,
                top = gridTopPadding,
                bottom = gridBottomPadding,
            ),
            content = content,
        )
    }
}

/** 探针 layoutInfo 派生采样（仅探针开时构造）。 */
private data class ProbeCardLayout(
    val postId: Long,
    val lane: Int,
    val xPx: Int,
    val yPx: Int,
    val heightPx: Int,
)

private data class ProbeScrollSample(
    val first: Int,
    val last: Int,
    val scrolling: Boolean,
    val cards: List<ProbeCardLayout>,
)

/**
 * 单个 feed 瀑布流页（图库排序页/收藏图片页/搜索单 feed 共用）：
 * 网格滚动状态经 SaveableStateHolder 按 scrollKey 保存/恢复；
 * 只有停稳的活动页上报可见范围、执行回顶/查看器落点请求、
 * 卡片启用 sharedElement 匹配（修饰符常驻 isEnabled 开关，
 * 相邻页同帖不重复启用同一 key）。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun FeedGridPage(
    scrollKey: String,
    pagingItems: LazyPagingItems<Post>,
    gridStateHolder: androidx.compose.runtime.saveable.SaveableStateHolder,
    isActive: Boolean,
    sharedEnabled: Boolean,
    scrollTopRequest: AppViewModel.ScrollTopRequest?,
    onConsumeScrollTopRequest: (AppViewModel.ScrollTopRequest) -> Unit,
    pendingGridScroll: Int?,
    onPendingGridScrollDone: () -> Unit,
    sharedScope: SharedTransitionScope,
    animatedScope: AnimatedVisibilityScope,
    transitionRunning: Boolean,
    onPostClick: (Int) -> Unit,
    onVisibleRangeChange: (IntRange) -> Unit,
    gridTopPadding: androidx.compose.ui.unit.Dp,
    gridBottomPadding: androidx.compose.ui.unit.Dp,
) {
    // CompositionLocal 在网格父级一次解析下传每卡（懒布局规范），
    // 卡片内不再各自读 LocalContext/Configuration/Density/Theme
    val cardContext = LocalContext.current
    val cardScreenWidthDp = LocalConfiguration.current.screenWidthDp
    val cardDensity = LocalDensity.current.density
    val cardElevatedBackground = GlasmioTheme.colors.elevatedBackground
    val cardSecondaryContent = GlasmioTheme.colors.secondaryContent
    val cardBodySmall = GlasmioTheme.typography.bodySmall
    val cardLabelSmall = GlasmioTheme.typography.labelSmall
    gridStateHolder.SaveableStateProvider(scrollKey) {
        val gridState = rememberLazyStaggeredGridState()
        // 可见范围上报 + 探针采样：只有活动页，避免相邻页滑入
        // 组合时覆盖活动页记录。可见范围写非快照 holder（关查看器
        // 时读），滚动不触发重组。探针卡片可见/列/位置/高度全部
        // 由 layoutInfo.visibleItemsInfo 派生（lane/offset/size），
        // 每卡不再常挂 onGloballyPositioned/onSizeChanged 回调；
        // 探针关时 snapshotFlow 只产出范围三元组，零卡片采样。
        LaunchedEffect(gridState, isActive) {
            if (!isActive) return@LaunchedEffect
            var probeVisibleIds = emptySet<Long>()
            var probePrevPos = emptyMap<Long, Pair<Int, Int>>()
            try {
                snapshotFlow {
                    val visible = gridState.layoutInfo.visibleItemsInfo
                    val first = visible.firstOrNull()?.index ?: 0
                    val last = visible.lastOrNull()?.index ?: 0
                    val cards = if (FlickerProbe.detectionActive) {
                        visible.mapNotNull { info ->
                            (info.key as? Long)?.let { id ->
                                ProbeCardLayout(
                                    id, info.lane,
                                    info.offset.x, info.offset.y, info.size.height,
                                )
                            }
                        }
                    } else {
                        emptyList()
                    }
                    ProbeScrollSample(first, last, gridState.isScrollInProgress, cards)
                }.collect { sample ->
                    onVisibleRangeChange(sample.first..sample.last)
                    if (FlickerProbe.detectionActive) {
                        FlickerProbe.scrolling = sample.scrolling
                        FlickerProbe.scroll(
                            gridState.firstVisibleItemIndex,
                            gridState.firstVisibleItemScrollOffset,
                        )
                        val nowIds = sample.cards.mapTo(HashSet()) { it.postId }
                        for (goneId in probeVisibleIds - nowIds) {
                            FlickerProbe.cardVisible(goneId, false)
                        }
                        // 位置跳检测：同卡 y 变化扣除整体滚动位移
                        // （两帧共有卡 y 差的中位数）后残差 >24px，
                        // 即同列上下窜（没跳列也会跳位）。
                        val deltas = sample.cards.mapNotNull { card ->
                            probePrevPos[card.postId]?.let { card.yPx - it.second }
                        }.sorted()
                        val scrollDelta = if (deltas.isEmpty()) 0 else deltas[deltas.size / 2]
                        for (card in sample.cards) {
                            if (card.postId !in probeVisibleIds) {
                                FlickerProbe.cardVisible(card.postId, true)
                            }
                            val prev = probePrevPos[card.postId]
                            if (prev != null && prev.first == card.lane) {
                                val residual = (card.yPx - prev.second) - scrollDelta
                                if (kotlin.math.abs(residual) > 24) {
                                    FlickerProbe.positionJump(card.postId, residual)
                                }
                            }
                            FlickerProbe.cardPosition(
                                card.postId, card.lane, card.xPx, card.yPx,
                            )
                            FlickerProbe.cardHeight(card.postId, card.heightPx)
                        }
                        probePrevPos = sample.cards.associate { it.postId to (it.lane to it.yPx) }
                        probeVisibleIds = nowIds
                    } else if (probeVisibleIds.isNotEmpty()) {
                        probeVisibleIds = emptySet()
                    }
                }
            } finally {
                FlickerProbe.clearVisibleCards()
            }
        }
        // 回顶请求只剩重按当前 tab（已在根动画回顶）：只执行
        // 本页 key 的请求。切排序/改筛选/新搜索都不发回顶。
        LaunchedEffect(scrollTopRequest, scrollKey, gridState, isActive) {
            val request = scrollTopRequest ?: return@LaunchedEffect
            if (isActive && request.key == scrollKey) {
                FlickerProbe.retap("回顶执行 key=${request.key} animate=${request.animate}")
                if (request.animate) {
                    gridState.animateScrollToItem(0)
                } else {
                    gridState.scrollToItem(0)
                }
                onConsumeScrollTopRequest(request)
            }
        }
        // 查看器远距离关闭落点：活动页可见后滚动到该帖
        // （收藏表头已拆页，网格无表头偏移，下标即帖下标）
        LaunchedEffect(pendingGridScroll, pagingItems.itemCount, isActive) {
            val target = pendingGridScroll
            if (isActive && target != null && pagingItems.itemCount > 0) {
                gridState.scrollToItem(
                    target.coerceIn(0, pagingItems.itemCount - 1),
                )
                onPendingGridScrollDone()
            }
        }
        GlasmioPullToRefreshBox(
            isRefreshing = pagingItems.loadState.refresh is LoadState.Loading &&
                pagingItems.itemCount > 0,
            onRefresh = { pagingItems.refresh() },
            modifier = Modifier.fillMaxSize(),
            indicatorPadding = PaddingValues(top = gridTopPadding + 6.dp),
        ) {
            if (Ablation.deterministic) {
                DeterministicWaterfall(
                    scrollKey = scrollKey,
                    pagingItems = pagingItems,
                    isActive = isActive,
                    sharedEnabled = sharedEnabled,
                    scrollTopRequest = scrollTopRequest,
                    onConsumeScrollTopRequest = onConsumeScrollTopRequest,
                    pendingGridScroll = pendingGridScroll,
                    onPendingGridScrollDone = onPendingGridScrollDone,
                    sharedScope = sharedScope,
                    animatedScope = animatedScope,
                    transitionRunning = transitionRunning,
                    onPostClick = onPostClick,
                    onVisibleRangeChange = onVisibleRangeChange,
                    gridTopPadding = gridTopPadding,
                    gridBottomPadding = gridBottomPadding,
                    cardContext = cardContext,
                    cardScreenWidthDp = cardScreenWidthDp,
                    cardDensity = cardDensity,
                    cardElevatedBackground = cardElevatedBackground,
                    cardSecondaryContent = cardSecondaryContent,
                    cardBodySmall = cardBodySmall,
                    cardLabelSmall = cardLabelSmall,
                )
            } else LazyVerticalStaggeredGrid(
                // 列数自适应：最小格宽 160dp（自估，竖屏手机 2 列、
                // 横屏/平板自动增列），不再写死 2 列
                columns = if (Ablation.fixedColumns) StaggeredGridCells.Fixed(2) else StaggeredGridCells.Adaptive(160.dp),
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
                if (pagingItems.itemCount == 0) {
                    item(span = StaggeredGridItemSpan.FullLine, key = "state", contentType = "state") {
                        Box(
                            Modifier.fillMaxWidth()
                                .heightIn(min = 560.dp)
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
                // 消融：静态快照代替 Paging（冻结已加载帖子）
                if (Ablation.staticData) {
                    val snapshot = pagingItems.itemSnapshotList.items
                    items(
                        count = snapshot.size,
                        key = { snapshot[it].id },
                        contentType = { "post" },
                    ) { index ->
                        val post = snapshot[index]
                        PostCard(
                            post = post,
                            sharedScope = sharedScope,
                            animatedScope = animatedScope,
                            sharedEnabled = sharedEnabled && !Ablation.noShared,
                            context = cardContext,
                            screenWidthDp = cardScreenWidthDp,
                            density = cardDensity,
                            elevatedBackground = cardElevatedBackground,
                            secondaryContent = cardSecondaryContent,
                            bodySmall = cardBodySmall,
                            labelSmall = cardLabelSmall,
                            onClick = {
                                if (!transitionRunning && isActive) onPostClick(index)
                            },
                        )
                    }
                } else items(
                    count = pagingItems.itemCount,
                    key = pagingItems.itemKey { it.id },
                    contentType = pagingItems.itemContentType { "post" },
                ) { index ->
                    // 读 pagingItems[index] 即触发 Paging 预取下一页
                    val post = pagingItems[index]
                    if (post != null) {
                        PostCard(
                            post = post,
                            sharedScope = sharedScope,
                            animatedScope = animatedScope,
                            sharedEnabled = sharedEnabled && !Ablation.noShared,
                            context = cardContext,
                            screenWidthDp = cardScreenWidthDp,
                            density = cardDensity,
                            elevatedBackground = cardElevatedBackground,
                            secondaryContent = cardSecondaryContent,
                            bodySmall = cardBodySmall,
                            labelSmall = cardLabelSmall,
                            onClick = {
                                // 只停稳活动页可点开：滑页途中点相邻页
                                // 下标与活动 feed 不一致，不开错帖
                                if (!transitionRunning && isActive) onPostClick(index)
                            },
                        )
                    }
                }
                if (pagingItems.itemCount > 0 && !Ablation.noFooter) {
                    item(span = StaggeredGridItemSpan.FullLine, key = "footer", contentType = "footer") {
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

/**
 * 滚动边缘渐隐（iOS 26 scroll edge effect 近似：背景色渐变，
 * 不拦触摸）。首页/设置/搜索页/黑名单子页统一用这一份，
 * 高度 120/110 为自估（声明），与顶栏渐进模糊带叠加使用。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun ScrollEdgeFade(
    modifier: Modifier = Modifier,
    top: Boolean = true,
    sharedScope: SharedTransitionScope? = null,
    animatedScope: AnimatedVisibilityScope? = null,
) {
    val background = GlasmioTheme.colors.groupedBackground
    val brush = remember(background, top) {
        androidx.compose.ui.graphics.Brush.verticalGradient(
            if (top) {
                listOf(background.copy(alpha = 0.88f), Color.Transparent)
            } else {
                listOf(Color.Transparent, background.copy(alpha = 0.88f))
            },
        )
    }
    // 有共享作用域时（图库页）罩子进 overlay 并随转场淡变，
    // 时长与查看器容器淡变一致（打开退出 220 / 返回进入 170）；
    // 无作用域的页面（搜索/设置/黑名单）保持页面层静态罩。
    val overlayModifier = if (sharedScope != null && animatedScope != null) {
        with(sharedScope) {
            with(animatedScope) {
                modifier
                    .renderInSharedTransitionScopeOverlay(zIndexInOverlay = 0.5f)
                    .animateEnterExit(
                        enter = fadeIn(tween(170)),
                        exit = fadeOut(tween(220)),
                    )
            }
        }
    } else {
        modifier
    }
    Box(
        overlayModifier.fillMaxWidth().height(if (top) 120.dp else 110.dp)
            .background(brush),
    )
}

@Composable
private fun PostCard(
    post: Post,
    sharedScope: SharedTransitionScope,
    animatedScope: AnimatedVisibilityScope,
    // 左右滑相邻页同帖卡片不启用共享匹配，避免 sharedElement
    // key 在两页重复；只有停稳活动页启用（点开转场源端就绪）
    sharedEnabled: Boolean = true,
    context: android.content.Context,
    screenWidthDp: Int,
    density: Float,
    elevatedBackground: Color,
    secondaryContent: Color,
    bodySmall: TextStyle,
    labelSmall: TextStyle,
    onClick: () -> Unit,
) {
    // sharedElement 修饰符常驻（官方 SharedContentConfig.isEnabled
    // 开关，asplayer 同接法）：只按页面级 sharedEnabled 切参与
    // 匹配，不做每卡可见门控——返回时网格重新组合，可见状态
    // 首帧为假会让落点卡片 isEnabled=false，返回元素转场整段
    // 消失（compare-219 实测）。预取的屏外卡也建共享节点，
    // 与官方示例挂法一致；可见门控收益未量化，已去掉。
    val sharedModifier = with(sharedScope) {
        Modifier
            .fillMaxWidth()
            // 官方做法：真实宽高比，不钳制（原 0.4..2.2 手写钳制已删）
            .aspectRatio(post.aspect)
            // sharedBounds（消融1 实测不闪）：两端内容都参与渲染，
            // 查看器图飞行中途换解码被源端图盖住；sharedElement
            // 只渲染进入端，硬换图直接露出来闪。enter/exit None
            // 不交叉淡变，resizeMode 官方默认。
            .sharedBounds(
                rememberSharedContentState(
                    "post-${post.id}",
                    config = sharedContentConfig(sharedEnabled),
                ),
                animatedVisibilityScope = animatedScope,
                enter = EnterTransition.None,
                exit = ExitTransition.None,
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
            .clip(PostCardShape)
            .background(elevatedBackground)
            // 官方语义：Role.Button + 打开标签 + 无障碍描述；
            // 无按压反馈（indication=null，点卡片不显示波纹）
            .semantics { contentDescription = "帖子 #${post.id}" }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClickLabel = "打开帖子",
                onClick = onClick,
            )
    }

    // 探针卡片可见/列/位置/高度由网格 layoutInfo 统一派生
    // （FeedGridPage），每卡零常挂布局回调；图片状态仍走
    // AsyncImage 回调（探针关时 cardState 首行返回零记录）。
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(post.aspect),
    ) {
        Box(sharedModifier) {
        val gridUrl = post.gridUrl
        if (gridUrl != null) {
            // 网格按卡片尺寸解码 sample（ImageRequests.kt）：
            // 查看器 sample 请求以网格实际缓存键占位垫图。
            // 加载失败显示文字，不永久转圈/空白
            var loadFailed by remember(post.id) { mutableStateOf(false) }
            // Coil 请求（ImageRequests.kt）：卡片显式尺寸 +
            // INEXACT，切排序回来内存命中首帧直显
            val gridRequest = rememberGridImageRequest(post, context, screenWidthDp, density)
            AsyncImage(
                model = gridRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onLoading = {
                    FlickerProbe.cardState(post.id, FlickerProbe.ImgState.LOADING)
                },
                onError = {
                    loadFailed = true
                    FlickerProbe.cardState(post.id, FlickerProbe.ImgState.ERROR)
                },
                onSuccess = { state ->
                    GridImageCacheKeys.put(post.id, post.gridUrl, state.result.memoryCacheKey)
                    loadFailed = false
                    FlickerProbe.cardState(post.id, FlickerProbe.ImgState.SHOWN)
                },
            )
            if (loadFailed) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "加载失败",
                        color = secondaryContent,
                        style = bodySmall,
                    )
                }
            }
        } else {
            if (FlickerProbe.enabled) {
                SideEffect {
                    FlickerProbe.cardState(post.id, FlickerProbe.ImgState.NO_PREVIEW)
                }
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    when {
                        post.isBanned -> "已封禁"
                        post.isDeleted -> "已删除"
                        else -> "无预览"
                    },
                    color = secondaryContent,
                    style = bodySmall,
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
            // 类型角标走官方 M3 Badge（颜色沿用深色半透明底白字；
            // 观感变化声明：去掉手写高光边，内边距/形状为 M3 默认；
            // 纯装饰，语义并入卡片描述不单独朗读）
            Badge(
                containerColor = Color.Black.copy(alpha = 0.45f),
                contentColor = Color.White,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                    .clearAndSetSemantics { },
            ) {
                Text(badge, style = labelSmall)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchPanel(
    repository: DataRepository,
    onSaveSearch: (String) -> Unit,
    tagData: TagDataController,
    input: String,
    onInputChange: (String) -> Unit,
    tags: List<String>,
    onTagsChange: (List<String>) -> Unit,
    onExecute: (List<String>) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    // 只订阅 readyVersion，不整表 collect 标签状态
    val tagReadyVersion by remember(tagData) {
        tagData.state.map { it.readyVersion }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = tagData.state.value.readyVersion)
    var suggestions by remember { mutableStateOf<List<TagSuggestion>>(emptyList()) }
    var suggestError by remember { mutableStateOf<String?>(null) }
    // 相关标签：空+unknown = 超时未知，不是没有相关标签
    var relatedTags by remember { mutableStateOf<List<TagSuggestion>>(emptyList()) }
    var relatedUnknown by remember { mutableStateOf(false) }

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
    LaunchedEffect(input, tagReadyVersion) {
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
            // 搜索面板内容自己让键盘（官方接法），consume 防子级双算；
            // 底部留白仍是底栏公式，浮动搜索栏 demo 位置不变
            .imePadding()
            .consumeWindowInsets(WindowInsets.ime)
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp, bottom = contentPadding.calculateBottomPadding()),
    ) {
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
                      key(related.value) {
                        Row(
                            Modifier.clip(RoundedCornerShape(50))
                                .background(GlasmioTheme.colors.elevatedBackground)
                                // chip 语义官方化：Role.Button + 标签；
                                // 无 ripple 保持 iOS 胶囊观感（声明）；
                                // 纵向内边距 7->12 加高触达（观感变化
                                // 声明：chip 变高，仍未满 48dp——密集
                                // chip 满 48 会把相关标签区撑成大块，
                                // 按 iOS 密度取舍，声明）
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = "添加标签 ${related.value}",
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) { onTagsChange(tags + related.value) }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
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
            // 建议列表官方 LazyColumn + items(key, contentType)：
            // 只组合可见行，标签身份稳定（此前 Column 全量组合）
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth()
                    .padding(top = 4.dp),
            ) {
                itemsIndexed(
                    suggestions,
                    key = { _, suggestion -> suggestion.value },
                    contentType = { _, _ -> "suggestion" },
                ) { index, suggestion ->
                    if (index > 0) Box(Modifier.fillMaxWidth().padding(start = 20.dp).height(0.5.dp).background(GlasmioTheme.colors.separator))
                    Row(
                        Modifier.fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable(
                                role = Role.Button,
                                onClickLabel = "添加标签 ${suggestion.value}",
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(),
                            ) {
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
    // 与首页一致的滚动边缘渐隐（建议列表滚动时边缘淡出）
    ScrollEdgeFade(Modifier.align(Alignment.TopCenter))
    ScrollEdgeFade(Modifier.align(Alignment.BottomCenter), top = false)
    }
}

// 计数紧凑格式在 Format.kt（ICU 官方紧凑数字，随 locale），
// 此处不再手写 k/M 换算。

@Composable
fun SettingsScreen(
    vm: AppViewModel,
    loginName: String?,
    autoUpdate: Boolean,
    onAutoUpdateChange: (Boolean) -> Unit,
    onLogout: () -> Unit,
    updater: UpdateController,
    tagData: TagDataController,
    onOpenBlacklist: () -> Unit,
    onOpenLog: (String) -> Unit,
    showMessage: (String) -> Unit,
    blacklistTags: Set<String> = emptySet(),
    // 设置页滚动状态由根层 rememberScrollState 持有（可恢复），
    // 重按设置 tab 回顶也由根层执行
    scrollState: ScrollState,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val context = LocalContext.current
    val ioScope = androidx.compose.runtime.rememberCoroutineScope()
    // 登录验证状态在 ViewModel：关设置页不取消在途验证
    // 只订阅登录验证两字段，不整表 collect UiState
    val verifying by remember(vm) {
        vm.uiState.map { it.loginVerifying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = vm.uiState.value.loginVerifying)
    val loginError by remember(vm) {
        vm.uiState.map { it.loginError }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = vm.uiState.value.loginError)
    val tagState by tagData.state.collectAsStateWithLifecycle()
    var usernameInput by rememberSaveable { mutableStateOf("") }
    var apiKeyInput by remember { mutableStateOf("") }
    // 登录成功后清掉输入框里的 API key（凭据只进加密存储）
    SideEffect {
        if (loginName != null && apiKeyInput.isNotEmpty()) apiKeyInput = ""
    }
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

    Box(
        Modifier.fillMaxSize().background(colors.groupedBackground)
            .windowInsetsPadding(
                WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
            ),
    ) {
        // 设置标题改流式布局（与黑名单/日志子页同款）：标题在内容
        // 之上自然占位，不再 overlay 测高算内容顶部留白（第5批收口）。
        // 观感变化声明：内容不再滚到标题行之下，标题恒在顶部；
        // 内容区上/下沿滚动渐隐保留。
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // iOS 26 标题是纯文字，不套胶囊（层内玻璃只会退成假灰）
                Text(
                    "设置",
                    style = GlasmioTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 6.dp),
                )
            }
            Box(Modifier.weight(1f)) {
        Column(
            Modifier.fillMaxSize()
                .verticalScroll(scrollState)
                // 设置内容自己让键盘（登录/黑名单输入框），consume 防双算
                .imePadding()
                .consumeWindowInsets(WindowInsets.ime)
                .padding(
                    top = 8.dp,
                    bottom = contentPadding.calculateBottomPadding(),
                ),
        ) {
            Section("Danbooru 账号") {
                if (loginName != null) {
                    GlasmioListRow("已登录", detail = loginName, showTopSeparator = false, showDisclosure = false)
                    GlasmioListRow(
                        "退出登录",
                        titleColor = colors.destructive,
                        onClick = onLogout,
                    )
                } else {
                    // 官方键盘/自动填充语义：用户名 autofill +
                    // Next，API key 密码键盘 + Password autofill +
                    // Done 直接登录（行为新增声明，与点「登录」同路）
                    GlasmioTextField(
                        value = usernameInput,
                        onValueChange = { usernameInput = it },
                        placeholder = "用户名",
                        modifier = Modifier.semantics {
                            contentType = ContentType.Username
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Next,
                            autoCorrectEnabled = false,
                        ),
                    )
                    GlasmioTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        placeholder = "API key",
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.semantics {
                            contentType = ContentType.Password
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                            autoCorrectEnabled = false,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { vm.login(usernameInput, apiKeyInput) },
                        ),
                    )
                    GlasmioListRow(
                        if (verifying) "验证中…" else "登录",
                        titleColor = colors.accent,
                        // 事件进 ViewModel：验证在 viewModelScope 执行，
                        // 关设置页不取消，结果进状态（错误行/已登录态）
                        onClick = { vm.login(usernameInput, apiKeyInput) },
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
                    onClick = onOpenBlacklist,
                )
            }
            Footer("含黑名单标签的帖子不在列表显示。登录后与账号同步。")

            Section("图片缓存") {
                GlasmioListRow(
                    "清除图片缓存",
                    titleColor = colors.accent,
                    showTopSeparator = false,
                    onClick = { vm.clearImageCache() },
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
                    detail = if (tagState.entryCount > 0) "${tagState.entryCount} 条" else "未下载",
                    showTopSeparator = false,
                    showDisclosure = false,
                )
                GlasmioListRow("更新时间", detail = tagState.updatedAtText, showDisclosure = false)
                val databaseSizeText by produceState(initialValue = "…", tagData) {
                    value = withContext(Dispatchers.IO) { tagData.databaseSizeText() }
                }
                GlasmioListRow("占用空间", detail = databaseSizeText, showDisclosure = false)
                GlasmioListRow(
                    if (tagState.busy) "更新中…" else "检查更新",
                    titleColor = if (tagState.busy) colors.secondaryContent else colors.accent,
                    onClick = { if (!tagState.busy) tagData.checkAndUpdate(manual = true) },
                )
            }
            Footer(
                tagState.status + "。译名、别名与注释来自 amenorira/danbooru-tags-data-zh" +
                    "（MITNC-1.0），回前台自动检查、按分类增量更新。",
            )

            Section("崩溃日志") {
                val crashCount by produceState(initialValue = 0, context) {
                    value = withContext(Dispatchers.IO) { CrashLog.count(context) }
                }
                GlasmioListRow(
                    "崩溃日志",
                    detail = if (crashCount == 0) "无" else "$crashCount 条",
                    showTopSeparator = false,
                    onClick = { if (crashCount > 0) onOpenLog("crash") },
                )
            }

            Section("闪烁探针") {
                val probeCount = remember { FlickerProbe.count() }
                var probeEnabled by remember { mutableStateOf(FlickerProbe.enabled) }
                var probeSavedPath by remember { mutableStateOf<String?>(null) }
                GlasmioSwitchPreference(
                    title = { Text("闪烁探针") },
                    checked = probeEnabled,
                    onCheckedChange = { enabled ->
                        probeEnabled = enabled
                        Prefs(context).flickerProbeEnabled = enabled
                        FlickerProbe.enabled = enabled
                    },
                    switchContentDescription = "闪烁探针开关",
                )
                GlasmioListRow(
                    "切换闪烁记录",
                    detail = if (probeCount == 0 && FlickerProbe.retapCount() == 0 && FlickerProbe.scrollLogCount() == 0) "无" else "$probeCount 条 · 滑动 ${FlickerProbe.scrollLogCount()} 条 · 重按 ${FlickerProbe.retapCount()} 条",
                    onClick = { onOpenLog("probe") },
                )
                GlasmioListRow(
                    "保存报告到下载目录",
                    detail = probeSavedPath ?: "Download/nilbooru-flicker-<时间>.txt",
                    onClick = {
                        ioScope.launch {
                            val path = withContext(Dispatchers.IO) {
                                FlickerProbe.saveToDownloads(context)
                            }
                            probeSavedPath = path
                            showMessage(
                                if (path != null) "已保存到 $path" else "保存失败",
                            )
                        }
                    },
                )
            }
            Section("跳列消融（测试版）") {
                @Composable
                fun AblationSwitch(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
                    GlasmioSwitchPreference(
                        title = { Text(title) },
                        checked = checked,
                        onCheckedChange = {
                            onChange(it)
                            Prefs(context).ablationMask = Ablation.mask()
                            Ablation.jumpTotal = 0
                        },
                        switchContentDescription = title,
                    )
                }
                AblationSwitch("Fixed(2) 列（关=Adaptive160）", Ablation.fixedColumns) { Ablation.fixedColumns = it }
                AblationSwitch("去掉 footer", Ablation.noFooter) { Ablation.noFooter = it }
                AblationSwitch("卡片不挂共享转场", Ablation.noShared) { Ablation.noShared = it }
                AblationSwitch("静态数据（不用 Paging）", Ablation.staticData) { Ablation.staticData = it }
                AblationSwitch("裸网格页（纯色块，无 pager/holder/下拉/图片）", Ablation.bareGrid) { Ablation.bareGrid = it }
                AblationSwitch("确定性瀑布流（自写分配，正式结构保留）", Ablation.deterministic) { Ablation.deterministic = it; FlickerProbe.resetCardColumns() }
                GlasmioListRow(
                    "跳位累计（跳列+同列窜）",
                    detail = "${Ablation.jumpTotal} 次 · ${Ablation.combo()}",
                    onClick = { Ablation.jumpTotal = 0 },
                )
            }
            Footer("滚动中跳列会顶部横幅提醒并震动。翻开关后回图库滚一遍对比。")
            Footer("切 tab/排序/筛选时自动逐帧记录 1.5 秒：空帧、掉帧、图片加载/重载、高度变化、收藏表头。滑动瀑布流时记录 index 样本、条目数变化、卡片高度变化、append 起止，同一时间轴判读跳位。重按测试一并记录。关开关零记录。")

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
        // 内容区滚动边缘渐隐（上沿在标题之下、下沿在底栏之上）
        ScrollEdgeFade(Modifier.align(Alignment.TopCenter))
        ScrollEdgeFade(Modifier.align(Alignment.BottomCenter), top = false)
            }
        }

    }
}


/** 黑名单子页（Navigation 3 entry，返回落设置）：输入添加、长按 chip 移除。 */
@Composable
internal fun BlacklistScreen(
    blacklistTags: Set<String>,
    onBlacklistChange: (Set<String>) -> Unit,
    tagData: TagDataController,
    onBack: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val colors = GlasmioTheme.colors
    val tagReadyVersion by remember(tagData) {
        tagData.state.map { it.readyVersion }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = tagData.state.value.readyVersion)
    var blacklistInput by rememberSaveable { mutableStateOf("") }
    var blacklistInfos by remember { mutableStateOf<Map<String, TagInfo>>(emptyMap()) }
    LaunchedEffect(blacklistTags, tagReadyVersion) {
        blacklistInfos = if (blacklistTags.isEmpty()) emptyMap() else withContext(Dispatchers.IO) {
            runCatchingCancellable { tagData.lookup(blacklistTags.toList()) }.getOrDefault(emptyMap())
        }
    }
        Box(Modifier.fillMaxSize().background(colors.groupedBackground)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlasmioIconButton(onClick = onBack) {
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
                    .imePadding()
                    .consumeWindowInsets(WindowInsets.ime)
                    .padding(horizontal = 16.dp)
                    .padding(
                        bottom = contentPadding.calculateBottomPadding(),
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
                        keyboardOptions = KeyboardOptions(
                            imeAction = ImeAction.Done,
                            autoCorrectEnabled = false,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                val tag = normalizeTagInput(blacklistInput)
                                if (tag.isNotBlank()) {
                                    onBlacklistChange(blacklistTags + tag)
                                    blacklistInput = ""
                                }
                            },
                        ),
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
                        val sortedBlacklist = remember(blacklistTags) { blacklistTags.sorted() }
                        for (tag in sortedBlacklist) {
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
                Text(
                            "含黑名单标签的帖子不在列表显示，长按标签可移除。登录后与账号同步。",
                            color = colors.secondaryContent,
                            style = GlasmioTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        )
            }
        }
        ScrollEdgeFade(Modifier.align(Alignment.TopCenter))
        ScrollEdgeFade(Modifier.align(Alignment.BottomCenter), top = false)
        }
}

/** 日志子页（Navigation 3 entry，崩溃/闪烁共用）：操作固定顶部、逐行虚拟化。 */
@Composable
internal fun LogScreen(
    kind: String,
    showMessage: (String) -> Unit,
    onBack: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val colors = GlasmioTheme.colors
    val context = LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboard.current
    val ioScope = androidx.compose.runtime.rememberCoroutineScope()
        val isCrash = kind == "crash"
        // 日志全文在 IO 线程读（produceState），组合期不读文件；
        // 加载中显示占位行，操作按钮等文本就绪后可用
        val loadedLogText by produceState<String?>(initialValue = null, kind, context) {
            value = withContext(Dispatchers.IO) {
                if (isCrash) CrashLog.latestText(context).orEmpty()
                else FlickerProbe.report()
            }
        }
        val logText = loadedLogText.orEmpty()
        val logLines = remember(logText) { logText.lines() }
        Box(Modifier.fillMaxSize().background(colors.groupedBackground)) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlasmioIconButton(onClick = onBack) {
                        SfIcon("chevron.left", contentDescription = "返回设置")
                    }
                    Spacer(Modifier.size(12.dp))
                    Text(
                        if (isCrash) "崩溃日志" else "闪烁探针报告",
                        style = GlasmioTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GlasmioButton(
                        onClick = {
                            ioScope.launch {
                                copyLogText(
                                    clipboard,
                                    context,
                                    if (isCrash) "nilbooru crash log" else "nilbooru flicker probe",
                                    logText,
                                    showMessage,
                                )
                            }
                        },
                        size = GlasmioButtonSize.Small,
                    ) { Text("复制全文") }
                    if (!isCrash) {
                        GlasmioButton(
                            onClick = {
                                ioScope.launch {
                                    val path = withContext(Dispatchers.IO) {
                                        FlickerProbe.saveToDownloads(context)
                                    }
                                    showMessage(
                                        if (path != null) "已保存到 $path" else "保存失败",
                                    )
                                }
                            },
                            size = GlasmioButtonSize.Small,
                        ) { Text("保存本地") }
                    }
                    GlasmioButton(
                        onClick = { shareLogText(context, logText, if (isCrash) "分享崩溃日志" else "分享闪烁报告") },
                        size = GlasmioButtonSize.Small,
                    ) { Text("分享") }
                    GlasmioButton(
                        onClick = {
                            ioScope.launch {
                                withContext(Dispatchers.IO) {
                                    if (isCrash) CrashLog.clear(context)
                                    else FlickerProbe.clear()
                                }
                                onBack()
                            }
                        },
                        size = GlasmioButtonSize.Small,
                    ) { Text("清空") }
                }
                Text(
                    if (loadedLogText == null) "加载中…"
                    else "共 ${logText.length} 字 / ${logLines.size} 行，复制为全文",
                    color = colors.secondaryContent,
                    style = GlasmioTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp, end = 16.dp, top = 4.dp,
                        bottom = contentPadding.calculateBottomPadding(),
                    ),
                ) {
                    itemsIndexed(
                        logLines,
                        key = { index, _ -> index },
                        contentType = { _, _ -> "log" },
                    ) { _, line ->
                        Text(
                            line.ifEmpty { " " },
                            color = colors.secondaryContent,
                            style = GlasmioTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                        )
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
                    // 长按菜单锚点语义：按钮角色 + 操作说明；
                    // 纵向内边距 5->8 加高触达（观感变化声明）
                    .semantics {
                        role = Role.Button
                        contentDescription = "黑名单标签 $label，长按删除"
                    }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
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
internal fun queryTagNames(query: String): List<String> =
    splitSearchQuery(query).mapNotNull { token ->
        val name = token.trimStart('-', '~')
        name.takeIf { it.isNotEmpty() && ':' !in it }
    }

/** 查询串显示用中文：逐 token 译标签，-/~/metatag 保留原样，查不到保留原名。 */
internal fun displayQueryZh(query: String, infos: Map<String, TagInfo>): String =
    splitSearchQuery(query).joinToString(" ") { token ->
        val name = token.trimStart('-', '~')
        val prefix = token.dropLast(name.length)
        val zh = if (':' in name) null else infos[name]?.zh?.takeIf { it.isNotBlank() && it != name }
        if (zh != null) prefix + zh else token
    }

/**
 * 保存的搜索（收藏页一页）：官方 LazyColumn + itemsIndexed
 * (key, contentType) 只组合可见行；分组卡外观由 Glasmio
 * 虚拟行背景 glasmioGroupedListRowBackground(first, last)
 * 逐行承担（库为虚拟化行提供的同款 grouped 材质与首/末
 * 行圆角），不再 GlasmioGroupedList 容器 Column 全量组合。
 * 红色「N 新」角标，进收藏页时逐条查最新帖与上次看到的
 * id 比较；点按执行搜索并标记已看清角标，删除走账号同步。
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
    // 中文名由 ViewModel 预载保留：切 tab 不再原名->中文闪一下
    tagInfos: Map<String, TagInfo> = emptyMap(),
    gridStateHolder: androidx.compose.runtime.saveable.SaveableStateHolder,
    gridTopPadding: androidx.compose.ui.unit.Dp,
    gridBottomPadding: androidx.compose.ui.unit.Dp,
) {
    // 角标读 Room，检查限频 5 分钟（repository 内），进收藏页不反复请求
    var prevBadgeKey by remember { mutableStateOf<Pair<List<String>, String?>?>(null) }
    SideEffect {
        val badgeKey = savedSearches to loginName
        if (prevBadgeKey != badgeKey) {
            prevBadgeKey = badgeKey
            if (savedSearches.isNotEmpty()) onCheckBadges()
        }
    }
    FavLazyListPage(
        scrollKey = "${HomeTab.FAV.name}\nsaved-lazy",
        gridStateHolder = gridStateHolder,
        gridTopPadding = gridTopPadding,
        gridBottomPadding = gridBottomPadding,
    ) {
        if (savedSearches.isEmpty()) {
            item(key = "saved-empty", contentType = "status") {
                Text(
                    "暂无保存的搜索，在搜索页保存",
                    color = GlasmioTheme.colors.secondaryContent,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
                )
            }
        } else {
            itemsIndexed(
                savedSearches,
                key = { _, saved -> "saved-$saved" },
                contentType = { _, _ -> "saved-search" },
            ) { index, saved ->
                GlasmioListRow(
                    title = displayQueryZh(saved, tagInfos),
                    modifier = Modifier.glasmioGroupedListRowBackground(
                        first = index == 0,
                        last = index == savedSearches.lastIndex,
                    ),
                    showTopSeparator = index > 0,
                    onClick = {
                        savedLatestIds[saved]?.let { onMarkSavedSeen(saved, it) }
                        onOpenSavedSearch(saved)
                    },
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val newCount = savedNewCounts[saved] ?: 0
                            if (newCount > 0) {
                                // 新帖角标走官方 M3 Badge（红色沿用；
                                // 观感变化声明：内边距/形状 M3 默认）
                                Badge(
                                    containerColor = GlasmioTheme.colors.destructive,
                                    contentColor = Color.White,
                                ) {
                                    Text(
                                        // 真实计数显示确切数；只有下限时如实显示「N+」
                                        if (savedNewLowerBounds[saved] == true) {
                                            "$newCount+ 新"
                                        } else {
                                            "$newCount 新"
                                        },
                                        style = GlasmioTheme.typography.labelSmall,
                                    )
                                }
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

/**
 * 收藏分组（收藏页一页）：与保存的搜索同官方接法——
 * LazyColumn + itemsIndexed(key, contentType) 只组合可见
 * 行，虚拟行背景承担 grouped 卡外观；改名状态在组合层
 * 持有（rememberSaveable），行滑出组合不丢。
 */
@Composable
private fun FavoriteGroupManageSection(
    vm: AppViewModel,
    loginName: String?,
    onBrowseGroup: (Long, String) -> Unit,
    // 分组由 ViewModel 预载/保留（Room 观察 + 过期刷新都在 VM），
    // 切 tab 首帧即有分组，不再每次进收藏页从「加载中」重建
    groups: List<FavoriteGroup> = emptyList(),
    loaded: Boolean = false,
    loadFailed: Boolean = false,
    onRetry: () -> Unit = {},
    gridStateHolder: androidx.compose.runtime.saveable.SaveableStateHolder,
    gridTopPadding: androidx.compose.ui.unit.Dp,
    gridBottomPadding: androidx.compose.ui.unit.Dp,
) {
    var renamingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var renameInput by rememberSaveable { mutableStateOf("") }
    // 改名在 ViewModel 执行；成功信号回来退出改名态，切页不丢
    val groupRenamedId by remember(vm) {
        vm.uiState.map { it.groupRenamedId }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = vm.uiState.value.groupRenamedId)
    SideEffect {
        val renamedId = groupRenamedId
        if (renamedId != null) {
            if (renamingId == renamedId) renamingId = null
            vm.consumeGroupRenamed(renamedId)
        }
    }
    FavLazyListPage(
        scrollKey = "${HomeTab.FAV.name}\ngroups-lazy",
        gridStateHolder = gridStateHolder,
        gridTopPadding = gridTopPadding,
        gridBottomPadding = gridBottomPadding,
    ) {
        when {
            loginName == null -> item(key = "groups-login", contentType = "status") {
                Text(
                    "先登录 Danbooru 账号再看收藏分组",
                    color = GlasmioTheme.colors.secondaryContent,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
                )
            }
            !loaded -> item(key = "groups-loading", contentType = "status") {
                GlasmioListRow(
                    "加载中…",
                    modifier = Modifier.glasmioGroupedListRowBackground(first = true, last = true),
                    showTopSeparator = false,
                    showDisclosure = false,
                )
            }
            loadFailed -> item(key = "groups-error", contentType = "status") {
                GlasmioListRow(
                    "加载失败，点按重试",
                    modifier = Modifier.glasmioGroupedListRowBackground(first = true, last = true),
                    titleColor = GlasmioTheme.colors.destructive,
                    showTopSeparator = false,
                    onClick = onRetry,
                )
            }
            groups.isEmpty() -> item(key = "groups-empty", contentType = "status") {
                GlasmioListRow(
                    "暂无分组，在详情里新建",
                    modifier = Modifier.glasmioGroupedListRowBackground(first = true, last = true),
                    showTopSeparator = false,
                    showDisclosure = false,
                )
            }
            else -> itemsIndexed(
                groups,
                key = { _, group -> group.id },
                contentType = { _, _ -> "fav-group" },
            ) { index, group ->
                if (renamingId == group.id) {
                    Row(
                        Modifier.glasmioGroupedListRowBackground(
                            first = index == 0,
                            last = index == groups.lastIndex,
                        )
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlasmioTextField(
                            value = renameInput,
                            onValueChange = { renameInput = it },
                            placeholder = "分组名",
                            modifier = Modifier.weight(1f),
                            keyboardOptions = KeyboardOptions(
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    val name = renameInput.trim()
                                    if (name.isNotEmpty()) {
                                        vm.renameGroup(group.id, name)
                                    }
                                },
                            ),
                        )
                        GlasmioButton(
                            onClick = {
                                val name = renameInput.trim()
                                if (name.isEmpty()) return@GlasmioButton
                                vm.renameGroup(group.id, name)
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
                        modifier = Modifier.glasmioGroupedListRowBackground(
                            first = index == 0,
                            last = index == groups.lastIndex,
                        ),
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
                                    onClick = { vm.deleteGroup(group) },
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


/**
 * 首页顶栏（覆盖层，采样层外）：标题按 iOS 26 纯文字（无胶囊），
 * 排序分段与搜索返回钮在覆盖层采样网格，真玻璃折射。
 * 采样层内同款控件会因 emptyBackdrop 退成假灰，故顶栏整体放覆盖层。
 */
@Composable
fun HomeTopChrome(
    isSearch: Boolean,
    searchTitle: String,
    tab: HomeTab,
    sort: GallerySort,
    onSortChange: (GallerySort) -> Unit,
    showSort: Boolean,
    onExitSearch: () -> Unit,
    showFilter: Boolean,
    filterActiveCount: Int,
    onOpenFilter: () -> Unit,
    // 收藏根三段分段（收藏图片/收藏分组/保存的搜索），与左右滑同步
    favSection: FavSection = FavSection.POSTS,
    onFavSectionChange: (FavSection) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .windowInsetsPadding(
                WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        if (isSearch) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlasmioIconButton(onClick = onExitSearch) {
                    SfIcon("chevron.left", contentDescription = "退出搜索")
                }
                Spacer(Modifier.size(12.dp))
                Text(
                    searchTitle,
                    style = GlasmioTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (showFilter) {
                    FilterButton(filterActiveCount, onOpenFilter)
                }
            }
            if (showSort) {
                Spacer(Modifier.size(6.dp))
                SortSegmented(sort, onSortChange)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (tab == HomeTab.FAV) "我的收藏" else "nilbooru",
                    style = GlasmioTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                        .padding(start = 4.dp, top = 6.dp, bottom = 6.dp),
                )
                if (showFilter) {
                    FilterButton(filterActiveCount, onOpenFilter)
                }
            }
            if (tab != HomeTab.FAV) {
                Spacer(Modifier.size(6.dp))
                SortSegmented(sort, onSortChange)
            } else {
                Spacer(Modifier.size(6.dp))
                GlasmioSegmentedControl(
                    items = FavSection.entries.map { it to it.label },
                    selected = favSection,
                    onSelected = onFavSectionChange,
                    backdrop = GlasmioLocalBackdrop.current,
                    modifier = Modifier.fillMaxWidth(),
                    height = 38.dp,
                )
            }
        }
    }
}

/** 顶栏排序分段：最新/热门/高分/收藏，图库与标签搜索共用，收藏页不显示。 */
@Composable
private fun SortSegmented(sort: GallerySort, onSortChange: (GallerySort) -> Unit) {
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

/** 顶栏筛选按钮：玻璃圆钮，非默认筛选时图标变强调色并带项数角标。 */
@Composable
private fun FilterButton(activeCount: Int, onClick: () -> Unit) {
    Box(
        Modifier.semantics(mergeDescendants = true) {
            contentDescription = if (activeCount > 0) {
                "筛选，已启用 $activeCount 项"
            } else {
                "筛选"
            }
        },
    ) {
        GlasmioIconButton(onClick = onClick) {
            SfIcon(
                "line.3.horizontal.decrease",
                contentDescription = "筛选",
                tint = if (activeCount > 0) {
                    GlasmioTheme.colors.accent
                } else {
                    GlasmioTheme.colors.content
                },
            )
        }
        if (activeCount > 0) {
            // 筛选项数角标走官方 M3 Badge（强调色沿用；观感变化
            // 声明：原 18dp 正圆改为 M3 Badge 默认尺寸/内边距）
            Badge(
                containerColor = GlasmioTheme.colors.accent,
                contentColor = Color.White,
                modifier = Modifier.align(Alignment.TopEnd)
                    .clearAndSetSemantics { },
            ) {
                Text(
                    activeCount.toString(),
                    style = GlasmioTheme.typography.labelSmall,
                )
            }
        }
    }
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

/** 分享日志全文（复制失败的兜底也走这里）。 */
fun shareLogText(context: android.content.Context, text: String, title: String) {
    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_TEXT, text)
    }
    context.startActivity(android.content.Intent.createChooser(intent, title))
}

/**
 * 复制日志：Compose 官方 LocalClipboard setClipEntry 后回读
 * 校验长度，成功报字数；失败（大文本超剪贴板限制/系统拒绝）
 * 明确提示并自动转分享，不静默假成功。
 */
suspend fun copyLogText(
    clipboard: androidx.compose.ui.platform.Clipboard,
    context: android.content.Context,
    label: String,
    text: String,
    showMessage: (String) -> Unit,
) {
    val ok = runCatching {
        clipboard.setClipEntry(
            androidx.compose.ui.platform.ClipEntry(
                android.content.ClipData.newPlainText(label, text),
            ),
        )
        val back = clipboard.getClipEntry()?.clipData
            ?.getItemAt(0)?.coerceToText(context)?.toString()
        back != null && back.length == text.length
    }.getOrDefault(false)
    if (ok) {
        showMessage("已复制全文（${text.length} 字）")
    } else {
        showMessage("复制失败，改用分享")
        shareLogText(context, text, "分享日志")
    }
}


/**
 * 裸网格消融页（测试版）：纯 LazyVerticalStaggeredGrid +
 * 静态帖子宽高比色块。加回开关逐层套回正式结构
 * （pager > holder > 下拉刷新 > 网格，padding/真卡在网格内），
 * 哪层一开就跳，责任在哪层。backdrop 录制层本就在
 * MainActivity 页面层内，裸网格已含，已排除。
 * 跳位检测与 FeedGridPage 同一套（lane + y 残差）。
 */
@Composable
internal fun BareGridOverlay(posts: List<Post>, onLoadMore: () -> Unit, onClose: () -> Unit) {
    Box(Modifier.fillMaxSize().background(GlasmioTheme.colors.groupedBackground)) {
        val grid: @Composable () -> Unit = {
            val gridState = rememberLazyStaggeredGridState()
            BareGridDetection(gridState)
            val content: @Composable () -> Unit = {
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Fixed(2),
                    state = gridState,
                    contentPadding = if (Ablation.addPadding) {
                        PaddingValues(start = 8.dp, end = 8.dp, top = 140.dp, bottom = 120.dp)
                    } else {
                        PaddingValues(0.dp)
                    },
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalItemSpacing = 8.dp,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(
                        count = posts.size,
                        key = { posts[it].id },
                        contentType = { "post" },
                    ) { index ->
                        val post = posts[index]
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(post.aspect)
                                .background(GlasmioTheme.colors.elevatedBackground),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (Ablation.addRealCard && post.gridUrl != null) {
                                AsyncImage(
                                    model = post.gridUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Text("${post.id}", style = GlasmioTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            if (Ablation.addPull) {
                GlasmioPullToRefreshBox(
                    isRefreshing = false,
                    onRefresh = {},
                    modifier = Modifier.fillMaxSize(),
                ) { content() }
            } else {
                content()
            }
        }
        val withHolder: @Composable () -> Unit = {
            if (Ablation.addHolder) {
                val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                holder.SaveableStateProvider("bare-grid") { grid() }
            } else {
                grid()
            }
        }
        if (Ablation.addPager) {
            val pagerState = androidx.compose.foundation.pager.rememberPagerState(
                initialPage = 1,
                pageCount = { 3 },
            )
            androidx.compose.foundation.pager.HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 0,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                if (page == 1) {
                    withHolder()
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("页 $page", style = GlasmioTheme.typography.bodySmall)
                    }
                }
            }
        } else {
            withHolder()
        }
        Column(
            Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .background(GlasmioTheme.colors.elevatedBackground)
                .padding(top = 40.dp),
        ) {
            GlasmioSwitchPreference(
                title = { Text("加回 holder") },
                checked = Ablation.addHolder,
                onCheckedChange = { Ablation.addHolder = it; Ablation.jumpTotal = 0 },
            )
            GlasmioSwitchPreference(
                title = { Text("加回 pager（中间页）") },
                checked = Ablation.addPager,
                onCheckedChange = { Ablation.addPager = it; Ablation.jumpTotal = 0 },
            )
            GlasmioSwitchPreference(
                title = { Text("加回下拉刷新") },
                checked = Ablation.addPull,
                onCheckedChange = { Ablation.addPull = it; Ablation.jumpTotal = 0 },
            )
            GlasmioSwitchPreference(
                title = { Text("加回 contentPadding") },
                checked = Ablation.addPadding,
                onCheckedChange = { Ablation.addPadding = it; Ablation.jumpTotal = 0 },
            )
            GlasmioSwitchPreference(
                title = { Text("加回真实卡片图片") },
                checked = Ablation.addRealCard,
                onCheckedChange = { Ablation.addRealCard = it; Ablation.jumpTotal = 0 },
            )
            GlasmioButton(onClick = onLoadMore) {
                Text("共 ${posts.size} 条（快照×10）")
            }
            GlasmioButton(onClick = onClose) {
                Text("关闭裸网格（累计 ${Ablation.jumpTotal}）")
            }
        }
    }
}

@Composable
private fun BareGridDetection(gridState: LazyStaggeredGridState) {
    LaunchedEffect(gridState) {
        var prevPos = emptyMap<Long, Pair<Int, Int>>()
        var prevIds = emptySet<Long>()
        try {
            snapshotFlow { gridState.layoutInfo.visibleItemsInfo }.collect { visible ->
                val cards = visible.mapNotNull { info ->
                    (info.key as? Long)?.let { id ->
                        ProbeCardLayout(id, info.lane, info.offset.x, info.offset.y, info.size.height)
                    }
                }
                val deltas = cards.mapNotNull { card ->
                    prevPos[card.postId]?.let { card.yPx - it.second }
                }.sorted()
                val scrollDelta = if (deltas.isEmpty()) 0 else deltas[deltas.size / 2]
                val nowIds = cards.mapTo(HashSet()) { it.postId }
                for (goneId in prevIds - nowIds) FlickerProbe.cardVisible(goneId, false)
                for (card in cards) {
                    if (card.postId !in prevIds) FlickerProbe.cardVisible(card.postId, true)
                    val prev = prevPos[card.postId]
                    if (prev != null && prev.first == card.lane) {
                        val residual = (card.yPx - prev.second) - scrollDelta
                        if (kotlin.math.abs(residual) > 24) {
                            FlickerProbe.positionJump(card.postId, residual)
                        }
                    }
                    FlickerProbe.cardPosition(card.postId, card.lane, card.xPx, card.yPx)
                }
                prevPos = cards.associate { it.postId to (it.lane to it.yPx) }
                prevIds = nowIds
            }
        } finally {
            FlickerProbe.clearVisibleCards()
        }
    }
}


/**
 * 确定性瀑布流（测试版）：列分配只取决于数据本身。
 * 从第 0 条起按宽高比算高、最短列分配，位置与滚动方向/
 * 窗口无关，往回滚不重排。只组合可见+缓冲卡片。
 * 正式结构（pager/holder/下拉/卡片/共享转场）不变，
 * 只换网格引擎。footer 状态以底部条呈现。
 */
@Composable
private fun DeterministicWaterfall(
    scrollKey: String,
    pagingItems: LazyPagingItems<Post>,
    isActive: Boolean,
    sharedEnabled: Boolean,
    scrollTopRequest: AppViewModel.ScrollTopRequest?,
    onConsumeScrollTopRequest: (AppViewModel.ScrollTopRequest) -> Unit,
    pendingGridScroll: Int?,
    onPendingGridScrollDone: () -> Unit,
    sharedScope: SharedTransitionScope,
    animatedScope: AnimatedVisibilityScope,
    transitionRunning: Boolean,
    onPostClick: (Int) -> Unit,
    onVisibleRangeChange: (IntRange) -> Unit,
    gridTopPadding: androidx.compose.ui.unit.Dp,
    gridBottomPadding: androidx.compose.ui.unit.Dp,
    cardContext: android.content.Context,
    cardScreenWidthDp: Int,
    cardDensity: Float,
    cardElevatedBackground: androidx.compose.ui.graphics.Color,
    cardSecondaryContent: androidx.compose.ui.graphics.Color,
    cardBodySmall: androidx.compose.ui.text.TextStyle,
    cardLabelSmall: androidx.compose.ui.text.TextStyle,
) {
    val posts = pagingItems.itemSnapshotList.items
    val density = LocalDensity.current
    var offsetPx by rememberSaveable { mutableStateOf(0f) }
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .windowInsetsPadding(
                WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
            ),
    ) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val sidePx = with(density) { 8.dp.toPx() }
        val spacingPx = with(density) { 8.dp.toPx() }
        val topPx = with(density) { gridTopPadding.toPx() }
        val bottomPx = with(density) { gridBottomPadding.toPx() }
        // 列数与正式 Adaptive(160dp) 同口径
        val columns = maxOf(1, ((maxWidth.value + 8f) / 168f).toInt())
        val colWidthPx = (widthPx - sidePx * 2 - spacingPx * (columns - 1)) / columns
        // 确定性分配：只看数据顺序与宽高比
        val placements = remember(posts.size, posts.firstOrNull()?.id, posts.lastOrNull()?.id, colWidthPx, columns) {
            val colHeights = FloatArray(columns)
            posts.map { post ->
                val lane = colHeights.indices.minByOrNull { colHeights[it] } ?: 0
                val h = colWidthPx / post.aspect.coerceAtLeast(0.01f)
                val y = colHeights[lane]
                colHeights[lane] = y + h + spacingPx
                Triple(lane, y, h)
            }
        }
        val contentHeight = (placements.maxOfOrNull { it.second + it.third } ?: 0f) +
            topPx + bottomPx
        val maxOffset = maxOf(0f, contentHeight - heightPx)
        val clampedOffset = offsetPx.coerceIn(0f, maxOffset)
        val scrollState = androidx.compose.foundation.gestures.rememberScrollableState { delta ->
            val old = offsetPx
            offsetPx = (offsetPx - delta).coerceIn(0f, maxOffset)
            old - offsetPx
        }
        // 回顶
        LaunchedEffect(scrollTopRequest, isActive) {
            val request = scrollTopRequest ?: return@LaunchedEffect
            if (isActive && request.key == scrollKey) {
                offsetPx = 0f
                onConsumeScrollTopRequest(request)
            }
        }
        // 查看器远距离关闭落点
        LaunchedEffect(pendingGridScroll, posts.size, isActive) {
            val target = pendingGridScroll
            if (isActive && target != null && posts.isNotEmpty()) {
                val index = target.coerceIn(0, posts.lastIndex)
                offsetPx = (placements[index].second + topPx).coerceIn(0f, maxOffset)
                onPendingGridScrollDone()
            }
        }
        val bufferPx = heightPx
        val visibleIndices by remember(placements, heightPx, topPx) {
            derivedStateOf {
                placements.indices.filter { index ->
                    val (_, y, h) = placements[index]
                    val top = y + topPx - offsetPx.coerceIn(0f, maxOffset)
                    top + h > -bufferPx && top < heightPx + bufferPx
                }
            }
        }
        // 可见范围上报 + Paging 预取 + 跳位检测
        LaunchedEffect(visibleIndices, isActive) {
            if (!isActive || visibleIndices.isEmpty()) return@LaunchedEffect
            onVisibleRangeChange(visibleIndices.first()..visibleIndices.last())
            if (pagingItems.itemCount > 0) {
                pagingItems[visibleIndices.last().coerceAtMost(pagingItems.itemCount - 1)]
            }
        }
        // 探针滚动采样（确定性模式此前不记滚动，阻力无从对照）：
        // offset/index/窗口卡数/滚动状态喂 FlickerProbe，慢帧
        // 由 JankStats 回调同刻记录（见 FlickerProbe.onFrame）。
        LaunchedEffect(placements, heightPx, topPx, isActive) {
            if (!isActive) return@LaunchedEffect
            snapshotFlow {
                Triple(
                    offsetPx.coerceIn(0f, maxOffset),
                    scrollState.isScrollInProgress,
                    visibleIndices,
                )
            }.collect { (offset, scrollingNow, indices) ->
                if (!FlickerProbe.detectionActive) return@collect
                FlickerProbe.detWindowCards = indices.size
                FlickerProbe.scrolling = scrollingNow
                val firstOnScreen = indices.firstOrNull { index ->
                    val (_, y, h) = placements[index]
                    y + topPx - offset + h > 0f
                } ?: indices.firstOrNull() ?: 0
                FlickerProbe.scroll(firstOnScreen, offset.toInt())
            }
        }
        var probePrevPos by remember { mutableStateOf(emptyMap<Long, Pair<Int, Int>>()) }
        var probePrevIds by remember { mutableStateOf(emptySet<Long>()) }
        LaunchedEffect(visibleIndices, isActive) {
            if (!isActive || !FlickerProbe.detectionActive) return@LaunchedEffect
            val nowOffset = offsetPx.coerceIn(0f, maxOffset)
            val cards = visibleIndices.mapNotNull { index ->
                val (lane, y, h) = placements[index]
                val top = y + topPx - nowOffset
                if (top + h <= 0f || top >= heightPx) return@mapNotNull null
                ProbeCardLayout(
                    posts[index].id, lane,
                    (sidePx + lane * (colWidthPx + spacingPx)).toInt(),
                    top.toInt(), h.toInt(),
                )
            }
            val deltas = cards.mapNotNull { card ->
                probePrevPos[card.postId]?.let { card.yPx - it.second }
            }.sorted()
            val scrollDelta = if (deltas.isEmpty()) 0 else deltas[deltas.size / 2]
            val nowIds = cards.mapTo(HashSet()) { it.postId }
            for (goneId in probePrevIds - nowIds) FlickerProbe.cardVisible(goneId, false)
            for (card in cards) {
                if (card.postId !in probePrevIds) FlickerProbe.cardVisible(card.postId, true)
                val prev = probePrevPos[card.postId]
                if (prev != null && prev.first == card.lane) {
                    val residual = (card.yPx - prev.second) - scrollDelta
                    if (kotlin.math.abs(residual) > 24) {
                        FlickerProbe.positionJump(card.postId, residual)
                    }
                }
                FlickerProbe.cardPosition(card.postId, card.lane, card.xPx, card.yPx)
            }
            probePrevPos = cards.associate { it.postId to (it.lane to it.yPx) }
            probePrevIds = nowIds
        }
        Box(
            Modifier.fillMaxSize()
                .scrollable(
                    state = scrollState,
                    orientation = androidx.compose.foundation.gestures.Orientation.Vertical,
                ),
        ) {
            if (posts.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val refreshState = pagingItems.loadState.refresh
                    when {
                        refreshState is LoadState.Loading -> GlasmioProgressIndicator()
                        refreshState is LoadState.Error -> Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text("加载失败", style = GlasmioTheme.typography.headlineSmall)
                            Spacer(Modifier.size(16.dp))
                            GlasmioButton(onClick = { pagingItems.retry() }) { Text("重试") }
                        }
                        else -> Text("没有结果", color = GlasmioTheme.colors.secondaryContent)
                    }
                }
            }
            for (index in visibleIndices) {
                val post = posts[index]
                val (lane, y, h) = placements[index]
                // 身份跟帖走：无 key 时窗口滑动按槽位换帖，整卡
                // 重组+图换请求+sharedBounds 换 key，是下滑回程
                // 深处阻力的候选机制（2027-01-02 林原报告）。
                key(post.id) {
                Box(
                    Modifier
                        .offset {
                            androidx.compose.ui.unit.IntOffset(
                                (sidePx + lane * (colWidthPx + spacingPx)).toInt(),
                                (y + topPx - offsetPx.coerceIn(0f, maxOffset)).toInt(),
                            )
                        }
                        .width(with(density) { colWidthPx.toDp() })
                        .height(with(density) { h.toDp() }),
                ) {
                    PostCard(
                        post = post,
                        sharedScope = sharedScope,
                        animatedScope = animatedScope,
                        sharedEnabled = sharedEnabled && !Ablation.noShared,
                        context = cardContext,
                        screenWidthDp = cardScreenWidthDp,
                        density = cardDensity,
                        elevatedBackground = cardElevatedBackground,
                        secondaryContent = cardSecondaryContent,
                        bodySmall = cardBodySmall,
                        labelSmall = cardLabelSmall,
                        onClick = {
                            if (!transitionRunning && isActive) onPostClick(index)
                        },
                    )
                }
                }
            }
            // append 状态底部条
            val appendState = pagingItems.loadState.append
            if (appendState is LoadState.Error) {
                Box(
                    Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = gridBottomPadding + 8.dp),
                ) {
                    GlasmioButton(
                        onClick = { pagingItems.retry() },
                        size = GlasmioButtonSize.Small,
                    ) { Text("加载更多失败，重试") }
                }
            }
        }
    }
}
