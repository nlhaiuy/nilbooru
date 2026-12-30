package com.nlhaiuy.nilbooru

import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.material3.Text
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mobilenativefoundation.store.store5.StoreReadResponse

/**
 * 列表数据控制器：读 Store5/Room 本地缓存，网络写库后读回。
 * 切页/切回旧条件在 TTL 内直接读缓存不请求；条件变了是新 key；
 * 下拉刷新强制重拉；黑名单在读时过滤，改黑名单只重过滤不请求。
 */
class FeedController(
    private val scope: CoroutineScope,
    private val repository: DataRepository,
    private val blacklist: () -> Set<String> = { emptySet() },
) {
    var query by mutableStateOf(galleryQuery())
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

    private var rawPosts: List<Post> = emptyList()
    private var currentKey: FeedKey? = null
    private var cached: CachedFeed? = null
    private var collectJob: kotlinx.coroutines.Job? = null
    private var generation = 0

    private fun applyFilter() {
        val blocked = blacklist()
        posts = if (blocked.isEmpty()) {
            rawPosts
        } else {
            rawPosts.filter { post ->
                (post.artistTags + post.copyrightTags + post.characterTags +
                    post.generalTags + post.metaTags).none { it in blocked }
            }
        }
    }

    /** 黑名单变更：只重过滤当前列表，不发请求。 */
    fun refilter() = applyFilter()

    fun load(newQuery: FeedQuery, refresh: Boolean = false) {
        val key = repository.feedKey(newQuery.tagsQuery)
        if (key == currentKey && !refresh && cached != null) {
            // 同一条件切回：缓存还在，直接显示，不请求
            query = newQuery
            return
        }
        generation++
        val gen = generation
        query = newQuery
        currentKey = key
        error = null
        endReached = false
        collectJob?.cancel()
        loading = true
        collectJob = scope.launch {
            repository.streamFeed(key, refresh).collect { response ->
                if (gen != generation) return@collect
                when (response) {
                    is StoreReadResponse.Data -> {
                        val feed = response.value
                        // 分页写库后旧内存值可能迟到：只接受不旧于当前的数据
                        if (cached == null || feed.fetchedAt >= cached!!.fetchedAt) {
                            cached = feed
                            rawPosts = feed.posts
                            endReached = feed.endReached
                            applyFilter()
                            error = null
                        }
                        loading = false
                    }
                    is StoreReadResponse.Loading -> {
                        if (posts.isEmpty()) loading = true
                    }
                    is StoreReadResponse.Error -> {
                        // 有缓存时保留缓存只记错误（断网可看），无缓存才整页报错
                        error = response.errorMessageOrNull()
                        loading = false
                    }
                    else -> Unit
                }
            }
        }
    }

    fun refresh() {
        if (loading && posts.isEmpty()) return
        load(query, refresh = true)
    }

    fun loadMore() {
        val key = currentKey ?: return
        val current = cached ?: return
        if (loading || loadingMore || endReached || rawPosts.isEmpty()) return
        val gen = generation
        loadingMore = true
        scope.launch {
            try {
                val merged = repository.loadMoreFeed(key, current)
                if (gen != generation) return@launch
                cached = merged
                rawPosts = merged.posts
                endReached = merged.endReached
                applyFilter()
                error = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == generation) error = e.message ?: e.javaClass.simpleName
            } finally {
                if (gen == generation) loadingMore = false
            }
        }
    }

    fun retry() {
        if (posts.isEmpty()) refresh() else loadMore()
    }
}


enum class HomeTab(val label: String) {
    GALLERY("图库"),
    FAV("我的收藏"),
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun HomeScreen(
    feed: FeedController,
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
    loginName: String? = null,
    apiKey: String? = null,
    onBrowseGroup: (Long, String) -> Unit = { _, _ -> },
    onOpenSavedSearch: (String) -> Unit = {},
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
    Box {
    Box(Modifier.fillMaxSize().background(GlasmioTheme.colors.groupedBackground)) {
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        // 顶栏带排序分段时更高（图库/标签搜索），收藏页只有标题行
        val gridTopPadding = statusTop + if (showSort) 120.dp else 68.dp
        // 网格底部留白按 demo：底栏 insets + surfaceHeight + bottomMargin
        val gridBottomPadding = bottomContentPadding()

        Box(Modifier.fillMaxSize()) {
          // 采样源内容内禁用玻璃控件（采样自己=递归绘制闪退），如重试按钮走实色
          Box {
            GlasmioPullToRefreshBox(
                isRefreshing = feed.loading && feed.posts.isNotEmpty(),
                onRefresh = { feed.refresh() },
                modifier = Modifier.fillMaxSize(),
                indicatorPadding = PaddingValues(top = gridTopPadding + 6.dp),
            ) {
                // 收藏页：收藏分组作瀑布流整行表头随列表滚走（设置里不再放）；
                // 收藏为空/加载中/失败时分组照常显示，不被空状态吞掉
                val showGroups = tab == HomeTab.FAV && !isSearch &&
                    loginName != null && apiKey != null
                // 保存的搜索在收藏页（分组之下、图片流之上），未登录本地也照常显示
                val showSaved = tab == HomeTab.FAV && !isSearch && savedSearches.isNotEmpty()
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
                                onOpenSavedSearch = onOpenSavedSearch,
                                onDeleteSavedSearch = onDeleteSavedSearch,
                                loginName = loginName,
                                apiKey = apiKey,
                            )
                        }
                    }
                    if (feed.posts.isEmpty()) {
                        item(span = StaggeredGridItemSpan.FullLine, key = "state") {
                            Box(
                                Modifier.fillMaxWidth()
                                    .heightIn(min = if (showGroups || showSaved) 280.dp else 560.dp)
                                    .padding(horizontal = 24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                when {
                                    feed.loading -> GlasmioProgressIndicator()
                                    feed.error != null -> Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text("加载失败", style = GlasmioTheme.typography.headlineSmall)
                                        Spacer(Modifier.size(8.dp))
                                        Text(
                                            feed.error ?: "",
                                            color = GlasmioTheme.colors.secondaryContent,
                                            style = GlasmioTheme.typography.bodyMedium,
                                        )
                                        Spacer(Modifier.size(16.dp))
                                        GlasmioButton(onClick = { feed.retry() }) { Text("重试") }
                                    }
                                    else -> Text("没有结果", color = GlasmioTheme.colors.secondaryContent)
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
                                    feed.loadingMore -> GlasmioProgressIndicator()
                                    feed.error != null -> Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text(
                                            "加载更多失败：${feed.error}",
                                            color = GlasmioTheme.colors.destructive,
                                            style = GlasmioTheme.typography.bodySmall,
                                        )
                                        GlasmioButton(
                                            onClick = { feed.retry() },
                                            size = GlasmioButtonSize.Small,
                                        ) { Text("重试") }
                                    }
                                    feed.endReached -> Text(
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

        // 滚动边缘渐隐（iOS 26 scroll edge effect 近似：背景色渐变，不拦触摸）
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().height(120.dp)
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(
                            GlasmioTheme.colors.groupedBackground.copy(alpha = 0.88f),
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
                            GlasmioTheme.colors.groupedBackground.copy(alpha = 0.88f),
                        ),
                    ),
                ),
        )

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
    loginName: String? = null,
    apiKey: String? = null,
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
            val count = withContext(Dispatchers.IO) {
                DanbooruApi.fetchPostCount(query, login = loginName, apiKey = apiKey)
            }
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
            val related = withContext(Dispatchers.IO) { DanbooruApi.fetchRelatedTags(seed) }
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
        if (finalTags.isEmpty() && filter.isDefault) return
        onInputChange("")
        suggestions = emptyList()
        onExecute(finalTags)
    }

    Box {
    Column(
        Modifier.fillMaxSize()
            .background(GlasmioTheme.colors.groupedBackground)
            .statusBarsPadding()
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
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var blacklistInput by remember { mutableStateOf("") }
    var blacklistOpen by remember { mutableStateOf(false) }
    var blacklistInfos by remember { mutableStateOf<Map<String, TagInfo>>(emptyMap()) }
    LaunchedEffect(blacklistTags, tagData.readyVersion) {
        blacklistInfos = if (blacklistTags.isEmpty()) emptyMap() else withContext(Dispatchers.IO) {
            runCatching { tagData.lookup(blacklistTags.toList()) }.getOrDefault(emptyMap())
        }
    }
    var usernameInput by remember { mutableStateOf("") }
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

    Box(Modifier.fillMaxSize().background(colors.groupedBackground)) {
        Column(
            Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 68.dp,
                    bottom = bottomContentPadding(),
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
                var crashExpanded by remember { mutableStateOf(false) }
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

        Row(
            Modifier.align(Alignment.TopCenter)
                .fillMaxWidth()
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

        // 黑名单子页：设置内覆盖层，返回落设置（BackHandler 后注册优先于设置页的）
        BackHandler(enabled = blacklistOpen) { blacklistOpen = false }
        if (blacklistOpen) {
            Column(
                Modifier.fillMaxSize().background(colors.groupedBackground),
            ) {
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
    onOpenSavedSearch: (String) -> Unit,
    onDeleteSavedSearch: (String) -> Unit,
    loginName: String?,
    apiKey: String?,
) {
    var tagInfos by remember { mutableStateOf<Map<String, TagInfo>>(emptyMap()) }
    LaunchedEffect(savedSearches, tagData.readyVersion) {
        val names = savedSearches.flatMap { queryTagNames(it) }.distinct()
        tagInfos = if (names.isEmpty()) emptyMap() else withContext(Dispatchers.IO) {
            runCatching { tagData.lookup(names) }.getOrDefault(emptyMap())
        }
    }
    var savedNewCounts by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var savedLatestIds by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    LaunchedEffect(savedSearches, loginName, apiKey) {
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
                                    if (newCount >= 20) "20+ 新" else "$newCount 新",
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
    loginName: String,
    apiKey: String,
    onBrowseGroup: (Long, String) -> Unit,
    showMessage: (String) -> Unit,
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
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .statusBarsPadding()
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
    Box {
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
            Box(
                Modifier.align(Alignment.TopEnd)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(GlasmioTheme.colors.accent),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    activeCount.toString(),
                    color = Color.White,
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
