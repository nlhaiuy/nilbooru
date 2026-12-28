package com.nlhaiuy.nilbooru

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 列表数据控制器：分页追加、id 去重、generation 守卫
 * （旧查询的迟到结果不得污染新搜索）。
 */
class FeedController(private val scope: CoroutineScope) {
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
                val result = withContext(Dispatchers.IO) {
                    DanbooruApi.fetchPosts(currentQuery.tagsQuery, nextPage)
                }
                if (gen != generation) return@launch
                page = nextPage
                if (result.isEmpty()) endReached = true
                posts = if (refresh) {
                    result
                } else {
                    val knownIds = posts.map { it.id }.toHashSet()
                    posts + result.filter { it.id !in knownIds }
                }
                error = null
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

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    feed: FeedController,
    gridState: LazyStaggeredGridState,
    tab: HomeTab,
    onTabChange: (HomeTab) -> Unit,
    loggedIn: Boolean,
    sharedScope: SharedTransitionScope,
    animatedScope: AnimatedVisibilityScope,
    sharedTargetPostId: Long?,
    transitionRunning: Boolean,
    onPostClick: (Int) -> Unit,
    onExitSearch: () -> Unit,
    onSearch: (List<String>, RatingFilter) -> Unit,
    onOpenSettings: () -> Unit,
    onVisibleRangeChange: (IntRange) -> Unit,
) {
    var searchPanelOpen by remember { mutableStateOf(false) }
    var searchTags by remember { mutableStateOf<List<String>>(emptyList()) }
    var rating by remember { mutableStateOf(RatingFilter.ALL) }
    val isSearch = feed.query.isSearch

    // 可见范围上报（查看器关闭落点判定）+ 接近底部自动加载下一页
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

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier.fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isSearch) {
                IconButton(onClick = onExitSearch) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "退出搜索")
                }
                Text(
                    feed.query.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Text(
                    "nilbooru",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
            }
            IconButton(onClick = { searchPanelOpen = !searchPanelOpen }) {
                Icon(Icons.Filled.Search, contentDescription = "搜索")
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Filled.Settings, contentDescription = "设置")
            }
        }

        if (!isSearch) {
            val tabs = if (loggedIn) {
                listOf(HomeTab.LATEST, HomeTab.HOT, HomeTab.FAV)
            } else {
                listOf(HomeTab.LATEST, HomeTab.HOT)
            }
            PrimaryTabRow(selectedTabIndex = tabs.indexOf(tab).coerceAtLeast(0)) {
                for (item in tabs) {
                    Tab(
                        selected = tab == item,
                        onClick = { onTabChange(item) },
                        text = { Text(item.label) },
                    )
                }
            }
        }

        AnimatedVisibility(visible = searchPanelOpen) {
            SearchPanel(
                tags = searchTags,
                onTagsChange = { searchTags = it },
                rating = rating,
                onRatingChange = { rating = it },
                onExecute = { finalTags ->
                    searchPanelOpen = false
                    onSearch(finalTags, rating)
                },
            )
        }

        Box(Modifier.weight(1f)) {
            PullToRefreshBox(
                isRefreshing = feed.loading && feed.posts.isNotEmpty(),
                onRefresh = { feed.refresh() },
                modifier = Modifier.fillMaxSize(),
            ) {
                when {
                    feed.posts.isEmpty() && feed.loading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    feed.posts.isEmpty() && feed.error != null -> {
                        Column(
                            Modifier.fillMaxSize().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text("加载失败", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.size(8.dp))
                            Text(
                                feed.error ?: "",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 14.sp,
                            )
                            Spacer(Modifier.size(16.dp))
                            Button(onClick = { feed.retry() }) { Text("重试") }
                        }
                    }
                    feed.posts.isEmpty() -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("没有结果", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    else -> {
                        LazyVerticalStaggeredGrid(
                            columns = StaggeredGridCells.Fixed(2),
                            state = gridState,
                            contentPadding = PaddingValues(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalItemSpacing = 8.dp,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(feed.posts, key = { it.id }) { post ->
                                PostCard(
                                    post = post,
                                    isSharedTarget = post.id == sharedTargetPostId,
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
                            item(span = StaggeredGridItemSpan.FullLine, key = "footer") {
                                Box(
                                    Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    when {
                                        feed.loadingMore -> CircularProgressIndicator(
                                            modifier = Modifier.size(24.dp),
                                            strokeWidth = 2.dp,
                                        )
                                        feed.error != null -> Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Text(
                                                "加载更多失败：${feed.error}",
                                                color = MaterialTheme.colorScheme.error,
                                                fontSize = 13.sp,
                                            )
                                            TextButton(onClick = { feed.retry() }) { Text("重试") }
                                        }
                                        feed.endReached -> Text(
                                            "到底了",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    }
}

/**
 * 瀑布流卡片。共享转场按 compare-8：尺寸类 modifier 在 sharedElement 左边，
 * 共享的 clip 在右边；两端同一 ContentScale.Crop。
 * 极端宽高比钳制显示比例（形变时 Crop 衔接）。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun PostCard(
    post: Post,
    isSharedTarget: Boolean,
    sharedScope: SharedTransitionScope,
    animatedScope: AnimatedVisibilityScope,
    onClick: () -> Unit,
) {
    var modifier: Modifier = Modifier
        .fillMaxWidth()
        .aspectRatio(post.aspect.coerceIn(0.4f, 2.2f))
    if (isSharedTarget) {
        modifier = with(sharedScope) {
            modifier.sharedElement(
                rememberSharedContentState("post-${post.id}"),
                animatedVisibilityScope = animatedScope,
                boundsTransform = { initial, target ->
                    tween(
                        if (target.width * target.height > initial.width * initial.height) {
                            320
                        } else {
                            260
                        },
                    )
                },
            )
        }
    }
    modifier = modifier
        .clip(RoundedCornerShape(10.dp))
        .background(MaterialTheme.colorScheme.surface)
        .clickable(onClick = onClick)

    Box(modifier) {
        val gridUrl = post.gridUrl
        if (gridUrl != null) {
            AsyncImage(
                model = gridUrl,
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                )
            }
        }
        val badge = when {
            post.isVideo -> "▶ 视频"
            post.isGif -> "GIF"
            post.isUgoira -> "ugoira"
            else -> null
        }
        if (badge != null) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xAA000000))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(badge, color = Color.White, fontSize = 11.sp)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun SearchPanel(
    tags: List<String>,
    onTagsChange: (List<String>) -> Unit,
    rating: RatingFilter,
    onRatingChange: (RatingFilter) -> Unit,
    onExecute: (List<String>) -> Unit,
) {
    var input by remember { mutableStateOf("") }
    var suggestions by remember { mutableStateOf<List<TagSuggestion>>(emptyList()) }
    var suggestError by remember { mutableStateOf<String?>(null) }

    // 标签补全：300ms 防抖；输入变化会取消上一次请求
    LaunchedEffect(input) {
        val query = input.trim()
        if (query.isEmpty()) {
            suggestions = emptyList()
            suggestError = null
            return@LaunchedEffect
        }
        delay(300)
        try {
            val result = withContext(Dispatchers.IO) { DanbooruApi.autocomplete(query) }
            suggestions = result
            suggestError = null
        } catch (e: Exception) {
            suggestions = emptyList()
            suggestError = "补全失败：${e.message ?: e.javaClass.simpleName}"
        }
    }

    fun execute() {
        val typed = normalizeTagInput(input)
        val finalTags = if (typed.isNotBlank() && typed !in tags) tags + typed else tags
        if (finalTags.isEmpty() && rating == RatingFilter.ALL) return
        input = ""
        suggestions = emptyList()
        onExecute(finalTags)
    }

    Column(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        if (tags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                for (tag in tags) {
                    InputChip(
                        selected = true,
                        onClick = { onTagsChange(tags - tag) },
                        label = { Text(tag) },
                        trailingIcon = {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "删除标签 $tag",
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                }
            }
        }
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            placeholder = { Text("输入标签，如 hatsune_miku") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { execute() }),
            modifier = Modifier.fillMaxWidth(),
        )
        suggestError?.let { message ->
            Text(
                message,
                color = MaterialTheme.colorScheme.error,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (suggestions.isNotEmpty()) {
            Column(
                Modifier.fillMaxWidth()
                    .heightIn(max = 264.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(top = 4.dp),
            ) {
                for (suggestion in suggestions) {
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                if (suggestion.value !in tags) {
                                    onTagsChange(tags + suggestion.value)
                                }
                                input = ""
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
                        Text(
                            suggestion.value,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            formatCount(suggestion.postCount),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("分级", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            for (item in RatingFilter.entries) {
                FilterChip(
                    selected = rating == item,
                    onClick = { onRatingChange(item) },
                    label = { Text(item.label) },
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (tags.isNotEmpty() || rating != RatingFilter.ALL) {
                TextButton(onClick = {
                    onTagsChange(emptyList())
                    onRatingChange(RatingFilter.ALL)
                }) { Text("清空") }
            }
            Button(onClick = { execute() }) { Text("搜索") }
        }
    }
}

fun formatCount(count: Int): String = when {
    count >= 1_000_000 -> "%.1fM".format(count / 1_000_000.0)
    count >= 1_000 -> "%.1fk".format(count / 1_000.0)
    else -> count.toString()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    loginName: String?,
    qualitySample: Boolean,
    onQualityChange: (Boolean) -> Unit,
    onLogin: (String, String) -> Unit,
    onLogout: () -> Unit,
    updater: UpdateController,
    onBack: () -> Unit,
    showMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var usernameInput by remember { mutableStateOf("") }
    var apiKeyInput by remember { mutableStateOf("") }
    var verifying by remember { mutableStateOf(false) }
    var loginError by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(bottom = 32.dp),
    ) {
        Row(
            Modifier.fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
            }
            Text("设置", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }

        SettingsSection("Danbooru 账号")
        Column(Modifier.padding(horizontal = 20.dp)) {
            if (loginName != null) {
                Text("已登录：$loginName", fontSize = 15.sp)
                Spacer(Modifier.size(10.dp))
                Button(onClick = onLogout) { Text("退出登录") }
            } else {
                OutlinedTextField(
                    value = usernameInput,
                    onValueChange = { usernameInput = it },
                    label = { Text("用户名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(10.dp))
                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    label = { Text("API key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    "在 danbooru.donmai.us 登录后于个人资料页生成 API key，填到这里。" +
                        "只保存在本机应用私有存储，用于收藏与查看我的收藏。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                )
                loginError?.let { message ->
                    Spacer(Modifier.size(8.dp))
                    Text(message, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                }
                Spacer(Modifier.size(12.dp))
                Button(
                    onClick = {
                        val name = usernameInput.trim()
                        val key = apiKeyInput.trim()
                        if (name.isEmpty() || key.isEmpty()) {
                            loginError = "用户名和 API key 都要填"
                            return@Button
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
                            } catch (e: Exception) {
                                loginError = e.message ?: e.javaClass.simpleName
                            } finally {
                                verifying = false
                            }
                        }
                    },
                    enabled = !verifying,
                ) {
                    Text(if (verifying) "验证中…" else "登录")
                }
            }
        }

        SettingsSection("查看器画质")
        Row(
            Modifier.padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = !qualitySample,
                onClick = { onQualityChange(false) },
                label = { Text("原图") },
            )
            FilterChip(
                selected = qualitySample,
                onClick = { onQualityChange(true) },
                label = { Text("样本") },
            )
        }
        Text(
            "样本画质省流量；视频与 GIF 始终加载原文件。",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )

        SettingsSection("图片缓存")
        Column(Modifier.padding(horizontal = 20.dp)) {
            Button(onClick = {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        val loader = SingletonImageLoader.get(context)
                        loader.memoryCache?.clear()
                        loader.diskCache?.clear()
                    }
                    showMessage("图片缓存已清除")
                }
            }) { Text("清除图片缓存") }
        }

        SettingsSection("更新")
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text("当前版本 ${updater.versionName}（${updater.versionCode}）", fontSize = 15.sp)
            Spacer(Modifier.size(6.dp))
            Text(
                updater.status,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
            )
            Spacer(Modifier.size(10.dp))
            Button(
                onClick = { updater.updateNow() },
                enabled = !updater.busy,
            ) { Text("检查更新") }
        }

        SettingsSection("关于")
        Text(
            "nilbooru 是 danbooru.donmai.us 的第三方客户端，内容来自该站点。" +
                "标签保持英文原文：Danbooru 没有中文标签接口。",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
    }
}

@Composable
private fun SettingsSection(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 10.dp),
    )
}
