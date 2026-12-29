package com.nlhaiuy.nilbooru

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.kyant.shapes.RoundedRectangle
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 列表数据控制器：分页追加、id 去重、generation 守卫
 * （旧查询的迟到结果不得污染新搜索）。
 */
class FeedController(
    private val scope: CoroutineScope,
    private val blacklist: () -> Set<String> = { emptySet() },
    private val credentials: () -> Pair<String, String>? = { null },
) {
    var query by mutableStateOf(latestQuery())
        private set
    var posts by mutableStateOf<List<Post>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var loadingMore by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var endReached by mutableStateOf(false)
        private set

    private var page = 0
    private var generation = 0

    fun load(newQuery: FeedQuery) {
        generation++
        query = newQuery
        posts = emptyList()
        error = null
        endReached = false
        page = 0
        fetchPage(refresh = true)
    }

    fun refresh() {
        if (loading) return
        generation++
        error = null
        endReached = false
        page = 0
        fetchPage(refresh = true)
    }

    fun loadMore() {
        if (loading || loadingMore || endReached || posts.isEmpty()) return
        fetchPage(refresh = false)
    }

    fun retry() {
        if (posts.isEmpty()) refresh() else loadMore()
    }

    private fun fetchPage(refresh: Boolean) {
        val gen = generation
        val currentQuery = query
        val nextPage = page + 1
        if (refresh) loading = true else loadingMore = true
        scope.launch {
            try {
                val auth = credentials()
                val result = withContext(Dispatchers.IO) {
                    DanbooruApi.fetchPosts(
                        currentQuery.tagsQuery,
                        nextPage,
                        login = auth?.first,
                        apiKey = auth?.second,
                    )
                }
                if (gen != generation) return@launch
                page = nextPage
                if (result.isEmpty()) endReached = true
                val blocked = blacklist()
                val visible = if (blocked.isEmpty()) result else result.filter { post ->
                    (post.artistTags + post.copyrightTags + post.characterTags +
                        post.generalTags + post.metaTags).none { it in blocked }
                }
                posts = if (refresh) {
                    visible
                } else {
                    val knownIds = posts.map { it.id }.toHashSet()
                    posts + visible.filter { it.id !in knownIds }
                }
                error = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen != generation) return@launch
                error = e.message ?: e.javaClass.simpleName
            } finally {
                if (gen == generation) {
                    loading = false
                    loadingMore = false
                }
            }
        }
    }
}


enum class HomeTab(val label: String) {
    LATEST("最新"),
    HOT("热门"),
    FAV("我的收藏"),
}

private enum class BottomTab { GALLERY, FAVORITES, SETTINGS }

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun HomeScreen(
    feed: FeedController,
    gridState: LazyStaggeredGridState,
    tab: HomeTab,
    onTabChange: (HomeTab) -> Unit,
    sharedScope: SharedTransitionScope,
    animatedScope: AnimatedVisibilityScope,
    sharedTargetPostId: Long?,
    transitionRunning: Boolean,
    onPostClick: (Int) -> Unit,
    onExitSearch: () -> Unit,
    onSearch: (List<String>, RatingFilter) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenFavorites: () -> Boolean,
    searchPanelOpen: Boolean,
    onSearchPanelOpenChange: (Boolean) -> Unit,
    searchInput: String,
    onSearchInputChange: (String) -> Unit,
    searchTags: List<String>,
    onSearchTagsChange: (List<String>) -> Unit,
    searchRating: RatingFilter,
    onSearchRatingChange: (RatingFilter) -> Unit,
    onVisibleRangeChange: (IntRange) -> Unit,
    tagData: TagDataController,
    backdrop: LayerBackdrop,
    savedSearches: List<String> = emptyList(),
    onSaveSearch: (String) -> Unit = {},
    onDeleteSavedSearch: (String) -> Unit = {},
    savedSearchSeen: Map<String, Long> = emptyMap(),
    onMarkSavedSeen: (String, Long) -> Unit = { _, _ -> },
    loginName: String? = null,
    apiKey: String? = null,
    onBrowseGroup: (Long, String) -> Unit = { _, _ -> },
    showMessage: (String) -> Unit = {},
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
            if (feed.posts.isNotEmpty() && last >= feed.posts.size - 8) {
                feed.loadMore()
            }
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

    // iOS 26 布局：瀑布流全屏铺到悬浮玻璃 chrome 下面，
    // 内容层登记为玻璃采样源，顶/底 chrome 与搜索面板在层外采样折射。
    CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
    Box(Modifier.fillMaxSize().background(IosColors.groupedBackground)) {
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val gridTopPadding = statusTop + if (isSearch || tab == HomeTab.FAV) 68.dp else 120.dp
        // iOS 26 标签栏实测：胶囊高 62、距屏底 21（苹果不公布尺寸，真机实测值）；
        // 三键导航时避开导航键。网格底部留白 = 底距 + 胶囊高 + 12
        val bottomBarGap = maxOf(21.dp, navBottom + 4.dp)
        val gridBottomPadding = bottomBarGap + 74.dp

        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
          // 采样源内容内禁用玻璃控件（采样自己=递归绘制闪退），如重试按钮走实色
          CompositionLocalProvider(LocalGlassBackdrop provides null) {
            IosPullRefresh(
                refreshing = feed.loading && feed.posts.isNotEmpty(),
                onRefresh = { feed.refresh() },
                modifier = Modifier.fillMaxSize(),
                indicatorTopPadding = gridTopPadding + 6.dp,
            ) {
                // 收藏页：收藏分组作瀑布流整行表头随列表滚走（设置里不再放）；
                // 收藏为空/加载中/失败时分组照常显示，不被空状态吞掉
                val showGroups = tab == HomeTab.FAV && !isSearch &&
                    loginName != null && apiKey != null
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Fixed(2),
                    state = gridState,
                    contentPadding = PaddingValues(
                        start = 8.dp,
                        end = 8.dp,
                        top = gridTopPadding,
                        bottom = gridBottomPadding,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalItemSpacing = 8.dp,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (showGroups) {
                        item(span = StaggeredGridItemSpan.FullLine, key = "favgroups") {
                            FavoriteGroupManageSection(
                                loginName!!,
                                apiKey!!,
                                onBrowseGroup,
                                showMessage,
                                horizontalPadding = 0.dp,
                                titleTopPadding = 2.dp,
                            )
                        }
                    }
                    if (feed.posts.isEmpty()) {
                        item(span = StaggeredGridItemSpan.FullLine, key = "state") {
                            Box(
                                Modifier.fillMaxWidth()
                                    .heightIn(min = if (showGroups) 280.dp else 560.dp)
                                    .padding(horizontal = 24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                when {
                                    feed.loading -> IosProgress()
                                    feed.error != null -> Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        IosText(
                                            "加载失败",
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Spacer(Modifier.size(8.dp))
                                        IosText(
                                            feed.error ?: "",
                                            color = IosColors.secondaryLabel,
                                            fontSize = 14.sp,
                                        )
                                        Spacer(Modifier.size(16.dp))
                                        IosButton("重试", onClick = { feed.retry() })
                                    }
                                    else -> IosText("没有结果", color = IosColors.secondaryLabel)
                                }
                            }
                        }
                    }
                    items(feed.posts, key = { it.id }) { post ->
                        PostCard(
                            post = post,
                            sharedScope = sharedScope,
                            animatedScope = animatedScope,
                            onClick = {
                                if (!transitionRunning) {
                                    val index = feed.posts.indexOfFirst { it.id == post.id }
                                    if (index >= 0) onPostClick(index)
                                }
                            },
                        )
                    }
                    if (feed.posts.isNotEmpty()) {
                        item(span = StaggeredGridItemSpan.FullLine, key = "footer") {
                            Box(
                                Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                when {
                                    feed.loadingMore -> IosProgress(Modifier.size(22.dp))
                                    feed.error != null -> Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        IosText(
                                            "加载更多失败：${feed.error}",
                                            color = IosColors.red,
                                            fontSize = 13.sp,
                                        )
                                        IosTextButton("重试", onClick = { feed.retry() })
                                    }
                                    feed.endReached -> IosText(
                                        "到底了",
                                        color = IosColors.secondaryLabel,
                                        fontSize = 13.sp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
          }
        }

        // 滚动边缘渐隐（iOS 26 scroll edge effect 近似：背景色渐变，不拦触摸）
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().height(120.dp)
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(
                            IosColors.groupedBackground.copy(alpha = 0.88f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(110.dp)
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(
                            Color.Transparent,
                            IosColors.groupedBackground.copy(alpha = 0.88f),
                        ),
                    ),
                ),
        )

        // 顶部悬浮：玻璃标题胶囊 + 玻璃分段胶囊
        Column(
            Modifier.align(Alignment.TopCenter)
                .fillMaxWidth()
                .then(chromeModifier)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            if (isSearch) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IosIconButton(onClick = onExitSearch) {
                        IosIcon(
                            SfChevronLeft,
                            contentDescription = "退出搜索",
                            tint = IosColors.label,
                        )
                    }
                    Spacer(Modifier.size(12.dp))
                    Box(
                        Modifier.weight(1f)
                            .height(44.dp)
                            .glassCapsule(backdrop)
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        IosText(
                            feed.query.title,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.height(44.dp)
                            .glassCapsule(backdrop)
                            .padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        IosText(if (tab == HomeTab.FAV) "我的收藏" else "nilbooru", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (tab != HomeTab.FAV) {
                    Spacer(Modifier.size(12.dp))
                    // 收藏已升为底栏 tab，分段只留最新/热门
                    IosSegmentedControl(
                        items = listOf(HomeTab.LATEST, HomeTab.HOT),
                        selected = tab,
                        label = { it.label },
                        onSelect = onTabChange,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // 专用搜索页（iOS 26）：整屏实色页，底栏搜索框形变在页底
        AnimatedVisibility(
            visible = searchPanelOpen,
            enter = fadeIn(tween(200)) + slideInVertically(tween(200)) { it / 6 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(160)) { it / 6 },
            modifier = Modifier.fillMaxSize().then(chromeModifier),
        ) {
            SearchPanel(
                loginName = loginName,
                apiKey = apiKey,
                savedSearches = savedSearches,
                savedSearchSeen = savedSearchSeen,
                onMarkSavedSeen = onMarkSavedSeen,
                onSaveSearch = onSaveSearch,
                onDeleteSavedSearch = onDeleteSavedSearch,
                tagData = tagData,
                input = searchInput,
                onInputChange = onSearchInputChange,
                tags = searchTags,
                onTagsChange = onSearchTagsChange,
                rating = searchRating,
                onRatingChange = onSearchRatingChange,
                onExecute = { finalTags ->
                    onSearchPanelOpenChange(false)
                    onSearch(finalTags, searchRating)
                },
            )
        }

    }
    }
}

/**
 * 底部悬浮栏：液态玻璃标签胶囊 + 独立玻璃搜索圆钮（iOS 26 专用搜索页 pattern）。
 * 实测规格：胶囊高 62、宽 n×86+16（3 tab=274）、距左/右/底 21，
 * 搜索圆 62，选中块 54（LiquidTabs 内 height-8），标签字 10。
 * 全 app 单实例（MainActivity 悬浮层）：切页时选中块连续滑动，与顶栏分段同一手感。
 * 点搜索圆：标签胶囊收起，搜索框展开占满整条底栏（贴键盘上方），右侧关闭圆钮；
 * 标签 chips/建议/分级/保存的搜索在搜索框上方的内容面板里。
 */
@Composable
fun GlassBottomBar(
    selectedIndex: Int,
    searchPanelOpen: Boolean,
    backdrop: LayerBackdrop,
    onGallery: () -> Boolean,
    onFavorites: () -> Boolean,
    onSettings: () -> Boolean,
    onSearchOpen: () -> Unit,
    onSearchClose: () -> Unit,
    searchInput: String,
    onSearchInputChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    canSearch: Boolean,
    modifier: Modifier = Modifier,
) {
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomBarGap = maxOf(21.dp, navBottom + 4.dp)
    val haptics = rememberIosHaptics()
    // 点按切 tab 一下刻度感（拖动落位已在拖动中逐段震过，不重复）
    fun selectTab(index: Int, action: () -> Boolean) {
        if (index != selectedIndex) haptics.tick()
        action()
    }
    val tabCapsuleWidth by animateDpAsState(
        targetValue = if (searchPanelOpen) 0.dp else 274.dp,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 350f),
        label = "searchMorphTabs",
    )
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(searchPanelOpen) {
        if (searchPanelOpen) searchFocus.requestFocus()
    }
    Row(
        modifier
            .fillMaxWidth()
            .imePadding()
            .padding(horizontal = 21.dp)
            .padding(bottom = bottomBarGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 胶囊本身宽度弹簧收起（不套 alpha/clip 层，会弄坏玻璃采样露矩形底）
        LiquidTabs(
                selectedIndex = { selectedIndex },
                onSelect = { index ->
                    when (BottomTab.entries[index]) {
                        BottomTab.GALLERY -> onGallery()
                        BottomTab.FAVORITES -> onFavorites()
                        BottomTab.SETTINGS -> onSettings()
                    }
                },
                backdrop = backdrop,
                tabsCount = 3,
            modifier = Modifier.width(tabCapsuleWidth),
            height = 62.dp,
        ) {
                LiquidTabItem(onClick = { selectTab(0, onGallery) }) {
                    IosIcon(
                        SfHouse,
                        contentDescription = "图库",
                        modifier = Modifier.size(24.dp),
                        tint = IosColors.secondaryLabel,
                    )
                    IosText("图库", color = IosColors.secondaryLabel, fontSize = 10.sp)
                }
                LiquidTabItem(onClick = { selectTab(1, onFavorites) }) {
                    IosIcon(
                        SfHeart,
                        contentDescription = "收藏",
                        modifier = Modifier.size(24.dp),
                        tint = IosColors.secondaryLabel,
                    )
                    IosText("收藏", color = IosColors.secondaryLabel, fontSize = 10.sp)
                }
                LiquidTabItem(onClick = { selectTab(2, onSettings) }) {
                    IosIcon(
                        SfGearshape,
                        contentDescription = "设置",
                        modifier = Modifier.size(24.dp),
                        tint = IosColors.secondaryLabel,
                    )
                    IosText("设置", color = IosColors.secondaryLabel, fontSize = 10.sp)
                }
        }
        if (searchPanelOpen) {
            Spacer(Modifier.size(12.dp))
            Row(
                Modifier.weight(1f).height(62.dp)
                    .clip(RoundedCornerShape(50))
                    .background(IosColors.solidPanel)
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IosIcon(
                    SfMagnifyingglass,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = IosColors.secondaryLabel,
                )
                Spacer(Modifier.size(8.dp))
                Box(Modifier.weight(1f)) {
                    if (searchInput.isEmpty()) {
                        IosText(
                            "搜索标签",
                            color = IosColors.secondaryLabel,
                            fontSize = 17.sp,
                            maxLines = 1,
                        )
                    }
                    BasicTextField(
                        value = searchInput,
                        onValueChange = onSearchInputChange,
                        singleLine = true,
                        textStyle = TextStyle(color = IosColors.label, fontSize = 17.sp),
                        cursorBrush = SolidColor(IosColors.blue),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
                    )
                }
                if (searchInput.isNotEmpty()) {
                    Spacer(Modifier.size(8.dp))
                    Box(
                        Modifier.size(22.dp).clip(CircleShape)
                            .background(IosColors.separator)
                            .clickable { onSearchInputChange("") },
                        contentAlignment = Alignment.Center,
                    ) {
                        IosIcon(
                            SfXmark,
                            contentDescription = "清除",
                            modifier = Modifier.size(12.dp),
                            tint = IosColors.secondaryLabel,
                        )
                    }
                }
            if (canSearch) {
                Spacer(Modifier.size(8.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(IosColors.blue)
                        .clickable { onSearchSubmit() }
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                ) {
                    IosText("搜索", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            }
            Spacer(Modifier.size(12.dp))
            Box(
                Modifier.size(62.dp)
                    .clip(CircleShape)
                    .background(IosColors.solidPanel)
                    .clickable { onSearchClose() },
                contentAlignment = Alignment.Center,
            ) {
                IosIcon(
                    SfXmark,
                    contentDescription = "关闭搜索",
                    modifier = Modifier.size(24.dp),
                    tint = IosColors.label,
                )
            }
        } else {
            Spacer(Modifier.weight(1f))
            LiquidButton(
                onClick = onSearchOpen,
                backdrop = backdrop,
                modifier = Modifier.size(62.dp),
                height = 62.dp,
                horizontalPadding = 0.dp,
                surfaceColor = IosColors.glassSurface,
            ) {
                IosIcon(
                    SfMagnifyingglass,
                    contentDescription = "搜索",
                    modifier = Modifier.size(26.dp),
                    tint = IosColors.label,
                )
            }
        }
    }
}

/**
 * 瀑布流卡片（sample 档）。共享转场按 compare-8：尺寸类 modifier 在
 * sharedElement 左边，共享的 clip 在右边；两端同一 ContentScale.Crop。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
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
            .clip(RoundedRectangle(18.dp))
            .background(IosColors.card)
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
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(gridUrl)
                    .memoryCacheKey("post-${post.id}-grid")
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                IosText(
                    when {
                        post.isBanned -> "已封禁"
                        post.isDeleted -> "已删除"
                        else -> "无预览"
                    },
                    color = IosColors.secondaryLabel,
                    fontSize = 13.sp,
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
                IosText(badge, color = Color.White, fontSize = 11.sp)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchPanel(
    loginName: String? = null,
    apiKey: String? = null,
    savedSearches: List<String>,
    onSaveSearch: (String) -> Unit,
    onDeleteSavedSearch: (String) -> Unit,
    savedSearchSeen: Map<String, Long> = emptyMap(),
    onMarkSavedSeen: (String, Long) -> Unit = { _, _ -> },
    tagData: TagDataController,
    input: String,
    onInputChange: (String) -> Unit,
    tags: List<String>,
    onTagsChange: (List<String>) -> Unit,
    rating: RatingFilter,
    onRatingChange: (RatingFilter) -> Unit,
    onExecute: (List<String>) -> Unit,
) {
    var suggestions by remember { mutableStateOf<List<TagSuggestion>>(emptyList()) }
    var selectedZh by remember { mutableStateOf<Map<String, TagInfo>>(emptyMap()) }
    LaunchedEffect(tags, tagData.readyVersion) {
        selectedZh = withContext(Dispatchers.IO) { tagData.lookup(tags) }
    }
    var suggestError by remember { mutableStateOf<String?>(null) }
    // 保存的搜索看更新：打开面板时逐条查最新帖，与上次看到的 id 比较
    var savedNewCounts by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var savedLatestIds by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    LaunchedEffect(savedSearches) {
        if (savedSearches.isEmpty()) return@LaunchedEffect
        val counts = mutableMapOf<String, Int>()
        val latests = mutableMapOf<String, Long>()
        for (saved in savedSearches) {
            val posts = withContext(Dispatchers.IO) {
                runCatching {
                    DanbooruApi.fetchPosts(saved, 1, 20, login = loginName, apiKey = apiKey)
                }.getOrDefault(emptyList())
            }
            val latest = posts.maxOfOrNull { it.id } ?: continue
            latests[saved] = latest
            val seen = savedSearchSeen[saved]
            if (seen == null) {
                // 首次见到：记基线，不报更新
                onMarkSavedSeen(saved, latest)
            } else {
                counts[saved] = posts.count { it.id > seen }
            }
        }
        savedNewCounts = counts
        savedLatestIds = latests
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
            val remote = withContext(Dispatchers.IO) { DanbooruApi.autocomplete(query) }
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

    fun execute() {
        val typed = normalizeTagInput(input)
        val finalTags = if (typed.isNotBlank() && typed !in tags) tags + typed else tags
        if (finalTags.isEmpty() && rating == RatingFilter.ALL) return
        onInputChange("")
        suggestions = emptyList()
        onExecute(finalTags)
    }

    CompositionLocalProvider(LocalGlassBackdrop provides null) {
    Column(
        Modifier.fillMaxSize()
            .background(IosColors.groupedBackground)
            .statusBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp, bottom = 86.dp),
    ) {
        if (tags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                for (tag in tags) {
                    Row(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(IosColors.blue)
                            .clickable { onTagsChange(tags - tag) }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IosText(selectedZh[tag]?.zh?.takeIf { it.isNotBlank() } ?: tag, color = Color.White, fontSize = 14.sp)
                        Spacer(Modifier.size(4.dp))
                        IosIcon(
                            SfXmark,
                            contentDescription = "删除标签 $tag",
                            modifier = Modifier.size(14.dp),
                            tint = Color.White,
                        )
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IosText("分级", fontSize = 14.sp, color = IosColors.secondaryLabel)
            Spacer(Modifier.size(10.dp))
            IosSegmentedControl(
                items = RatingFilter.entries,
                selected = rating,
                label = { it.label },
                onSelect = onRatingChange,
                modifier = Modifier.weight(1f),
                height = 38.dp,
            )
        }
        suggestError?.let { message ->
            IosText(
                message,
                color = IosColors.red,
                fontSize = 12.sp,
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
                    if (index > 0) IosDivider(Modifier.padding(start = 20.dp))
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
                            IosText(
                                suggestion.zh ?: suggestion.value,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (suggestion.zh != null) {
                                IosText(
                                    suggestion.value,
                                    color = IosColors.secondaryLabel,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        IosText(
                            formatCount(suggestion.postCount),
                            color = IosColors.secondaryLabel,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        }
        if (input.isBlank() && savedSearches.isNotEmpty()) {
            IosText(
                "保存的搜索",
                fontSize = 13.sp,
                color = IosColors.secondaryLabel,
                modifier = Modifier.padding(top = 12.dp, bottom = 6.dp),
            )
            for (saved in savedSearches) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IosText(
                        saved,
                        fontSize = 15.sp,
                        color = IosColors.blue,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                            .clickable {
                                savedLatestIds[saved]?.let { onMarkSavedSeen(saved, it) }
                                onExecute(saved.split(" ").filter { it.isNotBlank() })
                            },
                    )
                    val newCount = savedNewCounts[saved] ?: 0
                    if (newCount > 0) {
                        IosText(
                            if (newCount >= 20) "20+ 新" else "$newCount 新",
                            fontSize = 12.sp,
                            color = Color.White,
                            modifier = Modifier
                                .background(IosColors.red, RoundedCornerShape(50))
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                    }
                    IosTextButton("删除", onClick = { onDeleteSavedSearch(saved) }, color = IosColors.red)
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
            if (tags.isNotEmpty() || rating != RatingFilter.ALL) {
                IosTextButton("清空", onClick = {
                    onTagsChange(emptyList())
                    onRatingChange(RatingFilter.ALL)
                })
                Spacer(Modifier.size(8.dp))
            }
            if (tags.isNotEmpty()) {
                IosTextButton("保存此搜索", onClick = { onSaveSearch(tags.joinToString(" ")) })
                Spacer(Modifier.size(8.dp))
            }
        }
    }
    }
}

fun formatCount(count: Int): String = when {
    count >= 1_000_000 -> "%.1fM".format(count / 1_000_000.0)
    count >= 1_000 -> "%.1fk".format(count / 1_000.0)
    else -> count.toString()
}

@Composable
fun SettingsScreen(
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
    backdrop: LayerBackdrop,
    blacklistTags: Set<String> = emptySet(),
    onBlacklistChange: (Set<String>) -> Unit = {},
    savedSearches: List<String> = emptyList(),
    onDeleteSavedSearch: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var blacklistInput by remember { mutableStateOf("") }
    var usernameInput by remember { mutableStateOf("") }
    var apiKeyInput by remember { mutableStateOf("") }
    var verifying by remember { mutableStateOf(false) }
    var loginError by remember { mutableStateOf<String?>(null) }

    // iOS 26：分组列表滚动到悬浮玻璃顶栏下面，内容层登记为采样源
    CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
    Box(Modifier.fillMaxSize().background(IosColors.groupedBackground)) {
    Column(
        Modifier.fillMaxSize()
            .layerBackdrop(backdrop)
            .verticalScroll(rememberScrollState())
            .padding(
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 68.dp,
                // 底栏保留（tab 页）：内容滚到底不被悬浮底栏遮
                bottom = maxOf(
                    21.dp,
                    WindowInsets.navigationBars.asPaddingValues()
                        .calculateBottomPadding() + 4.dp,
                ) + 74.dp,
            ),
    ) {
      // 采样源内容内禁用玻璃控件（采样自己=递归绘制闪退，compare-28 开关即此）
      CompositionLocalProvider(LocalGlassBackdrop provides null) {
        IosGroupedSection("Danbooru 账号") {
            if (loginName != null) {
                IosListRow("已登录", value = loginName)
                IosDivider(Modifier.padding(start = 16.dp))
                IosListRow("退出登录", titleColor = IosColors.red, onClick = onLogout)
            } else {
                IosFormField("用户名", usernameInput, { usernameInput = it })
                IosDivider(Modifier.padding(start = 16.dp))
                IosFormField(
                    "API key",
                    apiKeyInput,
                    { apiKeyInput = it },
                    visualTransformation = PasswordVisualTransformation(),
                )
                IosDivider(Modifier.padding(start = 16.dp))
                IosListRow(
                    if (verifying) "验证中…" else "登录",
                    titleColor = IosColors.blue,
                    onClick = {
                        if (verifying) return@IosListRow
                        val name = usernameInput.trim()
                        val key = apiKeyInput.trim()
                        if (name.isEmpty() || key.isEmpty()) {
                            loginError = "用户名和 API key 都要填"
                            return@IosListRow
                        }
                        verifying = true
                        loginError = null
                        scope.launch {
                            try {
                                val verifiedName = withContext(Dispatchers.IO) {
                                    DanbooruApi.verifyLogin(name, key)
                                }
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
        IosText(
            "在 danbooru.donmai.us 登录后于个人资料页生成 API key，填到这里。" +
                "只保存在本机应用私有存储，用于收藏与查看我的收藏。",
            color = IosColors.secondaryLabel,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        loginError?.let { message ->
            IosText(
                message,
                color = IosColors.red,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }

        IosGroupedSection("黑名单") {
            if (blacklistTags.isEmpty()) {
                IosListRow("暂无黑名单标签", titleColor = IosColors.secondaryLabel)
            } else {
                for (tag in blacklistTags.sorted()) {
                    IosListRow(tag, onClick = { onBlacklistChange(blacklistTags - tag) })
                    IosDivider(Modifier.padding(start = 16.dp))
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.foundation.text.BasicTextField(
                    value = blacklistInput,
                    onValueChange = { blacklistInput = it },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(
                        color = IosColors.label,
                        fontSize = 17.sp,
                    ),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(IosColors.blue),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (blacklistInput.isEmpty()) {
                            IosText("输入要屏蔽的标签", color = IosColors.tertiaryLabel, fontSize = 17.sp)
                        }
                        inner()
                    },
                )
                IosTextButton("添加", onClick = {
                    val tag = normalizeTagInput(blacklistInput)
                    if (tag.isNotBlank()) {
                        onBlacklistChange(blacklistTags + tag)
                        blacklistInput = ""
                    }
                })
            }
        }
        IosText(
            "含黑名单标签的帖子不在列表显示，点标签可移除。本机保存，不同步账号。",
            color = IosColors.secondaryLabel,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )

        IosGroupedSection("保存的搜索") {
            if (savedSearches.isEmpty()) {
                IosListRow("暂无，在搜索面板保存", titleColor = IosColors.secondaryLabel)
            } else {
                for (saved in savedSearches) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IosText(saved, fontSize = 17.sp, maxLines = 1, modifier = Modifier.weight(1f))
                        IosTextButton("删除", onClick = { onDeleteSavedSearch(saved) }, color = IosColors.red)
                    }
                    IosDivider(Modifier.padding(start = 16.dp))
                }
            }
        }

        IosGroupedSection("图片缓存") {
            IosListRow("清除图片缓存", titleColor = IosColors.blue, onClick = {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        val loader = SingletonImageLoader.get(context)
                        loader.memoryCache?.clear()
                        loader.diskCache?.clear()
                    }
                    showMessage("图片缓存已清除")
                }
            })
        }

        IosGroupedSection("更新") {
            IosListRow("当前版本", value = "${updater.versionName} (${updater.versionCode})")
            IosDivider(Modifier.padding(start = 16.dp))
            IosListRow("启动时自动检查更新") {
                IosSwitch(checked = autoUpdate, onCheckedChange = onAutoUpdateChange)
            }
            IosDivider(Modifier.padding(start = 16.dp))
            IosListRow(
                "检查更新",
                titleColor = if (updater.busy) IosColors.tertiaryLabel else IosColors.blue,
                onClick = { if (!updater.busy) updater.updateNow() },
            )
        }
        IosText(
            updater.status,
            color = IosColors.secondaryLabel,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )

        IosGroupedSection("标签中文数据") {
            IosListRow("数据条数", value = if (tagData.entryCount > 0) "${tagData.entryCount} 条" else "未下载")
            IosDivider(Modifier.padding(start = 16.dp))
            IosListRow("更新时间", value = tagData.updatedAtText)
            IosDivider(Modifier.padding(start = 16.dp))
            IosListRow("占用空间", value = tagData.databaseSizeText())
            IosDivider(Modifier.padding(start = 16.dp))
            IosListRow(
                if (tagData.busy) "更新中…" else "检查更新",
                titleColor = if (tagData.busy) IosColors.tertiaryLabel else IosColors.blue,
                onClick = { if (!tagData.busy) tagData.checkAndUpdate(manual = true) },
            )
        }
        IosText(
            tagData.status + "。译名、别名与注释来自 amenorira/danbooru-tags-data-zh" +
                "（MITNC-1.0），回前台自动检查、按分类增量更新。",
            color = IosColors.secondaryLabel,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )

        IosGroupedSection("关于") {
            IosText(
                "nilbooru 是 danbooru.donmai.us 的第三方客户端，内容来自该站点。" +
                    "标签中文译名来自社区数据 danbooru-tags-data-zh。" +
                    "瀑布流用 sample、查看器用 sample、查看原图与下载用 original。",
                color = IosColors.secondaryLabel,
                fontSize = 13.sp,
                modifier = Modifier.padding(18.dp),
            )
        }
      }
    }

    // 悬浮玻璃标题胶囊（tab 根页无返回钮，靠底栏切回图库）
    Row(
        Modifier.align(Alignment.TopCenter)
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.height(44.dp)
                .glassCapsule(backdrop)
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            IosText("设置", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    }

    }
    }
}

@Composable
private fun FavoriteGroupManageSection(
    loginName: String,
    apiKey: String,
    onBrowseGroup: (Long, String) -> Unit,
    showMessage: (String) -> Unit,
    horizontalPadding: androidx.compose.ui.unit.Dp = 16.dp,
    titleTopPadding: androidx.compose.ui.unit.Dp = 22.dp,
) {
    val scope = rememberCoroutineScope()
    var groups by remember { mutableStateOf<List<FavoriteGroup>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var loadFailed by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableStateOf(0) }
    var renamingId by remember { mutableStateOf<Long?>(null) }
    var renameInput by remember { mutableStateOf("") }
    LaunchedEffect(loginName, reloadKey) {
        loaded = false
        loadFailed = false
        try {
            groups = withContext(Dispatchers.IO) {
                DanbooruApi.fetchFavoriteGroups(loginName)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadFailed = true
        }
        loaded = true
    }
    IosGroupedSection(
        "收藏分组",
        horizontalPadding = horizontalPadding,
        titleTopPadding = titleTopPadding,
    ) {
        if (!loaded) {
            IosListRow("加载中…", titleColor = IosColors.secondaryLabel)
        } else if (loadFailed) {
            IosListRow(
                "加载失败，点按重试",
                titleColor = IosColors.red,
                onClick = { reloadKey++ },
            )
        } else if (groups.isEmpty()) {
            IosListRow("暂无分组，在详情里新建", titleColor = IosColors.secondaryLabel)
        } else {
            for (group in groups) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (renamingId == group.id) {
                        androidx.compose.foundation.text.BasicTextField(
                            value = renameInput,
                            onValueChange = { renameInput = it },
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(
                                color = IosColors.label,
                                fontSize = 17.sp,
                            ),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(IosColors.blue),
                            modifier = Modifier.weight(1f),
                        )
                        IosTextButton("保存", onClick = {
                            val name = renameInput.trim()
                            if (name.isEmpty()) return@IosTextButton
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) {
                                        DanbooruApi.renameFavoriteGroup(group.id, name, loginName, apiKey)
                                    }
                                    groups = groups.map {
                                        if (it.id == group.id) it.copy(name = name) else it
                                    }
                                    renamingId = null
                                    showMessage("已改名")
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    showMessage("改名失败：${e.message ?: e.javaClass.simpleName}")
                                }
                            }
                        })
                        IosTextButton("取消", onClick = { renamingId = null })
                    } else {
                        IosText(
                            group.name,
                            fontSize = 17.sp,
                            maxLines = 1,
                            modifier = Modifier.weight(1f).clickable { onBrowseGroup(group.id, group.name) },
                        )
                        IosText(
                            "${group.postCount} 张",
                            color = IosColors.secondaryLabel,
                            fontSize = 13.sp,
                        )
                        Spacer(Modifier.size(6.dp))
                        IosTextButton("改名", onClick = {
                            renamingId = group.id
                            renameInput = group.name
                        })
                        IosTextButton("删除", color = IosColors.red, onClick = {
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) {
                                        DanbooruApi.deleteFavoriteGroup(group.id, loginName, apiKey)
                                    }
                                    groups = groups - group
                                    showMessage("已删除分组「${group.name}」")
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    showMessage("删除失败：${e.message ?: e.javaClass.simpleName}")
                                }
                            }
                        })
                    }
                }
                IosDivider(Modifier.padding(start = 16.dp))
            }
        }
    }
    IosText(
        "点分组名浏览该分组的帖子。",
        color = IosColors.secondaryLabel,
        fontSize = 13.sp,
        modifier = Modifier.padding(horizontal = horizontalPadding + 4.dp, vertical = 8.dp),
    )
}

