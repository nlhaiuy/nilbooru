package app.nilbooru.ui

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Hd
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.nilbooru.BuildConfig
import app.nilbooru.data.Danbooru
import app.nilbooru.data.Downloads
import app.nilbooru.data.Post
import app.nilbooru.data.Suggestion
import app.nilbooru.update.UpdateInfo
import app.nilbooru.update.Updater
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Tab(val label: String) {
    Latest("最新"),
    Hot("热门"),
    Favorites("收藏"),
}

private class FeedState(val key: String) {
    val posts = mutableStateListOf<Post>()
    val gridState = LazyStaggeredGridState()
    var page by mutableStateOf(0)
    var loading by mutableStateOf(false)
    var refreshing by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var endReached by mutableStateOf(false)
}

private class Account(context: Context) {
    private val prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE)
    var username by mutableStateOf(prefs.getString("username", null))
    var apiKey by mutableStateOf(prefs.getString("api_key", null))
    val loggedIn: Boolean get() = !username.isNullOrBlank() && !apiKey.isNullOrBlank()

    fun save(username: String, apiKey: String) {
        this.username = username
        this.apiKey = apiKey
        prefs.edit().putString("username", username).putString("api_key", apiKey).apply()
    }

    fun clear() {
        username = null
        apiKey = null
        prefs.edit().clear().apply()
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun NilbooruRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val account = remember { Account(context) }
    val feeds = remember { mutableMapOf<String, FeedState>() }
    var tab by remember { mutableStateOf(Tab.Latest) }
    var activeSearch by remember { mutableStateOf<String?>(null) }
    var searchOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var viewerRequest by remember { mutableStateOf<ViewerRequest?>(null) }
    var viewerOpen by remember { mutableStateOf(false) }
    var favoriteIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    var updateDismissed by remember { mutableStateOf(false) }
    var installing by remember { mutableStateOf(false) }

    fun feedFor(key: String): FeedState = feeds.getOrPut(key) { FeedState(key) }

    fun tagsFor(key: String): String = when {
        key == Tab.Latest.name -> ""
        key == Tab.Hot.name -> "order:rank"
        key == Tab.Favorites.name -> account.username?.let { "fav:$it" } ?: ""
        key.startsWith("search:") -> key.removePrefix("search:")
        else -> ""
    }

    fun loadFeed(state: FeedState, refresh: Boolean) {
        if (state.loading) return
        if (!refresh && state.endReached) return
        if (state.key == Tab.Favorites.name && !account.loggedIn) return
        state.loading = true
        if (refresh) state.refreshing = true
        val targetPage = if (refresh) 1 else state.page + 1
        scope.launch {
            try {
                val result = Danbooru.posts(
                    tags = tagsFor(state.key),
                    page = targetPage,
                    username = account.username,
                    apiKey = account.apiKey,
                )
                if (refresh) state.posts.clear()
                val known = state.posts.map { it.id }.toHashSet()
                state.posts.addAll(result.filter { it.id !in known })
                state.page = targetPage
                state.endReached = result.size < 40
                state.error = null
                if (state.key == Tab.Favorites.name) {
                    favoriteIds = favoriteIds + result.map { it.id }
                }
            } catch (e: Exception) {
                val message = e.message ?: "加载失败"
                if (state.posts.isEmpty()) state.error = message
                else snackbar.showSnackbar(message)
            } finally {
                state.loading = false
                state.refreshing = false
            }
        }
    }

    val currentKey = activeSearch?.let { "search:$it" } ?: tab.name
    val currentFeed = feedFor(currentKey)

    LaunchedEffect(currentKey, account.username) {
        if (currentFeed.posts.isEmpty() && !currentFeed.loading) {
            loadFeed(currentFeed, refresh = true)
        }
    }

    LaunchedEffect(Unit) {
        runCatching { Updater.check() }.getOrNull()?.let { updateInfo = it }
    }

    fun openViewer(posts: List<Post>, index: Int) {
        viewerRequest = ViewerRequest(posts, index)
        viewerOpen = true
    }

    fun startSearch(query: String) {
        activeSearch = query
        searchOpen = false
        viewerOpen = false
    }

    fun toggleFavorite(post: Post) {
        if (!account.loggedIn) {
            scope.launch { snackbar.showSnackbar("先在设置里登录 Danbooru 账号") }
            settingsOpen = true
            return
        }
        val username = account.username ?: return
        val apiKey = account.apiKey ?: return
        val wasFavorite = post.id in favoriteIds
        favoriteIds = if (wasFavorite) favoriteIds - post.id else favoriteIds + post.id
        scope.launch {
            try {
                if (wasFavorite) {
                    Danbooru.removeFavorite(post.id, username, apiKey)
                    snackbar.showSnackbar("已取消收藏")
                } else {
                    Danbooru.addFavorite(post.id, username, apiKey)
                    snackbar.showSnackbar("已收藏")
                }
            } catch (e: Exception) {
                favoriteIds = if (wasFavorite) favoriteIds + post.id else favoriteIds - post.id
                snackbar.showSnackbar(e.message ?: "收藏操作失败")
            }
        }
    }

    fun download(post: Post) {
        scope.launch {
            snackbar.showSnackbar("开始下载原图…")
            try {
                val name = Downloads.downloadOriginal(context, post)
                snackbar.showSnackbar("已保存到相册 nilbooru/$name")
            } catch (e: Exception) {
                snackbar.showSnackbar(e.message ?: "下载失败")
            }
        }
    }

    fun share(post: Post) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, post.pageUrl)
        }
        context.startActivity(Intent.createChooser(intent, "分享"))
    }

    SharedTransitionLayout {
        AnimatedContent(
            targetState = viewerOpen,
            // Non-shared content (grid / viewer background) cross-fades over the
            // same duration as the shared-element flight. The shared element
            // itself renders in the transition overlay, so it is not faded by
            // this. With None/None the black viewer background replaced the
            // grid in a single frame before the image expanded: the flash.
            transitionSpec = {
                fadeIn(tween(300)) togetherWith fadeOut(tween(300)) using null
            },
            label = "viewer",
        ) { open ->
            if (open && viewerRequest != null) {
                ViewerScreen(
                    request = viewerRequest!!,
                    animatedVisibilityScope = this,
                    isFavorite = { it in favoriteIds },
                    onToggleFavorite = ::toggleFavorite,
                    onDownload = ::download,
                    onShare = ::share,
                    onTagClick = { tag -> startSearch(tag) },
                    onClose = { viewerOpen = false },
                )
            } else {
                MainScaffold(
                    tab = tab,
                    onTabChange = { tab = it; activeSearch = null },
                    activeSearch = activeSearch,
                    onClearSearch = { activeSearch = null },
                    feed = currentFeed,
                    loggedIn = account.loggedIn,
                    animatedVisibilityScope = this,
                    snackbar = snackbar,
                    updateInfo = if (updateDismissed) null else updateInfo,
                    installing = installing,
                    onInstallUpdate = { info ->
                        if (!installing) {
                            installing = true
                            scope.launch {
                                try {
                                    Updater.downloadAndInstall(context, info)
                                } catch (e: Exception) {
                                    snackbar.showSnackbar(e.message ?: "更新失败")
                                } finally {
                                    installing = false
                                }
                            }
                        }
                    },
                    onDismissUpdate = { updateDismissed = true },
                    onSearchClick = { searchOpen = true },
                    onSettingsClick = { settingsOpen = true },
                    onRefresh = { loadFeed(currentFeed, refresh = true) },
                    onLoadMore = { loadFeed(currentFeed, refresh = false) },
                    onOpenPost = { index -> openViewer(currentFeed.posts, index) },
                )
            }
        }
    }

    if (searchOpen) {
        SearchScreen(
            onDismiss = { searchOpen = false },
            onSearch = { query -> startSearch(query) },
        )
    }

    if (settingsOpen) {
        SettingsScreen(
            account = account,
            scope = scope,
            snackbar = snackbar,
            onDismiss = { settingsOpen = false },
            onAccountChanged = {
                feeds.remove(Tab.Favorites.name)
                if (tab == Tab.Favorites) {
                    val state = feedFor(Tab.Favorites.name)
                    loadFeed(state, refresh = true)
                }
            },
            onUpdateFound = { info ->
                updateInfo = info
                updateDismissed = false
            },
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun SharedTransitionScope.MainScaffold(
    tab: Tab,
    onTabChange: (Tab) -> Unit,
    activeSearch: String?,
    onClearSearch: () -> Unit,
    feed: FeedState,
    loggedIn: Boolean,
    animatedVisibilityScope: AnimatedVisibilityScope,
    snackbar: SnackbarHostState,
    updateInfo: UpdateInfo?,
    installing: Boolean,
    onInstallUpdate: (UpdateInfo) -> Unit,
    onDismissUpdate: () -> Unit,
    onSearchClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenPost: (Int) -> Unit,
) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = activeSearch?.let { "搜索：$it" } ?: "nilbooru · ${tab.label}",
                        maxLines = 1,
                    )
                },
                navigationIcon = {
                    if (activeSearch != null) {
                        IconButton(onClick = onClearSearch) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onSearchClick) {
                        Icon(Icons.Filled.Search, contentDescription = "搜索")
                    }
                    IconButton(onClick = onSettingsClick) {
                        Icon(Icons.Filled.Settings, contentDescription = "设置")
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = activeSearch == null && tab == Tab.Latest,
                    onClick = { onTabChange(Tab.Latest) },
                    icon = { Icon(Icons.Filled.NewReleases, contentDescription = null) },
                    label = { Text(Tab.Latest.label) },
                )
                NavigationBarItem(
                    selected = activeSearch == null && tab == Tab.Hot,
                    onClick = { onTabChange(Tab.Hot) },
                    icon = { Icon(Icons.Filled.Whatshot, contentDescription = null) },
                    label = { Text(Tab.Hot.label) },
                )
                NavigationBarItem(
                    selected = activeSearch == null && tab == Tab.Favorites,
                    onClick = { onTabChange(Tab.Favorites) },
                    icon = { Icon(Icons.Filled.Favorite, contentDescription = null) },
                    label = { Text(Tab.Favorites.label) },
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (updateInfo != null) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "有新版本 ${updateInfo.versionName}",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                "当前 ${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        TextButton(onClick = onDismissUpdate) { Text("忽略") }
                        Button(
                            onClick = { onInstallUpdate(updateInfo) },
                            enabled = !installing,
                        ) {
                            Text(if (installing) "下载中…" else "更新")
                        }
                    }
                }
            }

            if (activeSearch == null && tab == Tab.Favorites && !loggedIn) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("登录后查看我的收藏", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onSettingsClick) { Text("去设置登录") }
                    }
                }
            } else {
                FeedGrid(
                    feed = feed,
                    animatedVisibilityScope = animatedVisibilityScope,
                    onRefresh = onRefresh,
                    onLoadMore = onLoadMore,
                    onOpenPost = onOpenPost,
                )
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun SharedTransitionScope.FeedGrid(
    feed: FeedState,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenPost: (Int) -> Unit,
) {
    LaunchedEffect(feed.gridState, feed.posts.size) {
        snapshotFlow {
            feed.gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        }.collect { lastVisible ->
            if (feed.posts.isNotEmpty() && lastVisible >= feed.posts.size - 10) {
                onLoadMore()
            }
        }
    }

    PullToRefreshBox(
        isRefreshing = feed.refreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        when {
            feed.posts.isEmpty() && feed.loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            feed.posts.isEmpty() && feed.error != null -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(feed.error ?: "加载失败")
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onRefresh) { Text("重试") }
                    }
                }
            }
            feed.posts.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("没有结果")
                }
            }
            else -> {
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Fixed(2),
                    state = feed.gridState,
                    contentPadding = PaddingValues(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalItemSpacing = 8.dp,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(feed.posts, key = { _, post -> post.id }) { index, post ->
                        PostCard(
                            post = post,
                            animatedVisibilityScope = animatedVisibilityScope,
                            onClick = { onOpenPost(index) },
                        )
                    }
                    if (feed.loading && !feed.refreshing) {
                        item {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun SharedTransitionScope.PostCard(
    post: Post,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(post.aspectRatio)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable { onClick() },
    ) {
        // The shared node contains only the image itself (badges stay outside
        // it), matching the viewer end. The request writes/reads the sample
        // under a stable memory-cache key so the viewer can use the already
        // decoded bitmap as its placeholder on the first transition frame,
        // and vice versa when returning.
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(post.sampleUrl)
                .memoryCacheKey(post.sampleCacheKey)
                .placeholderMemoryCacheKey(post.sampleCacheKey)
                .crossfade(200)
                .build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .sharedElement(
                    sharedContentState = rememberSharedContentState(key = "post-${post.id}"),
                    animatedVisibilityScope = animatedVisibilityScope,
                    boundsTransform = BoundsTransform { _, _ -> tween(300) },
                )
                .fillMaxSize(),
        )
        val badge = when {
            post.isVideo -> "视频"
            post.isGif -> "GIF"
            post.isUgoira -> "ugoira"
            else -> null
        }
        if (badge != null) {
            Surface(
                color = Color.Black.copy(alpha = 0.6f),
                contentColor = Color.White,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (post.isVideo) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    Text(badge, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        post.rating?.takeIf { it == "q" || it == "e" }?.let { rating ->
            Surface(
                color = Color.Black.copy(alpha = 0.6f),
                contentColor = Color.White,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp),
            ) {
                Text(
                    text = rating.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SearchScreen(
    onDismiss: () -> Unit,
    onSearch: (String) -> Unit,
) {
    var input by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<List<String>>(emptyList()) }
    var rating by remember { mutableStateOf<String?>(null) }
    var suggestions by remember { mutableStateOf<List<Suggestion>>(emptyList()) }
    var suggestionError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(input) {
        val query = input.trim()
        if (query.isEmpty()) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(300)
        try {
            suggestions = Danbooru.autocomplete(query)
            suggestionError = null
        } catch (e: Exception) {
            suggestionError = e.message ?: "补全失败"
        }
    }

    fun submit() {
        val tags = selected + listOfNotNull(input.trim().takeIf { it.isNotEmpty() })
        val query = Danbooru.buildTagQuery(tags, rating)
        if (query.isNotBlank()) onSearch(query)
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                }
                Text("搜索标签", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text("输入标签（英文）") },
                placeholder = { Text("例如 hatsune_miku") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
                trailingIcon = {
                    if (input.isNotEmpty()) {
                        IconButton(onClick = { input = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "清空")
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            if (selected.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    selected.forEach { tag ->
                        InputChip(
                            selected = true,
                            onClick = { selected = selected - tag },
                            label = { Text(tag) },
                            trailingIcon = {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = "移除",
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("分级", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val options = listOf(null to "全部", "g" to "g", "s" to "s", "q" to "q", "e" to "e")
                options.forEach { (value, label) ->
                    FilterChip(
                        selected = rating == value,
                        onClick = { rating = value },
                        label = { Text(label) },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { submit() },
                enabled = selected.isNotEmpty() || input.isNotBlank() || rating != null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.Search, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("搜索")
            }
            suggestionError?.let { error ->
                Spacer(Modifier.height(8.dp))
                Text(error, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(suggestions, key = { it.value }) { suggestion ->
                    ListItem(
                        headlineContent = { Text(suggestion.label) },
                        supportingContent = {
                            val parts = mutableListOf<String>()
                            suggestion.category?.let { parts += categoryName(it) }
                            suggestion.postCount?.let { parts += "$it 帖" }
                            if (parts.isNotEmpty()) Text(parts.joinToString(" · "))
                        },
                        modifier = Modifier.clickable {
                            if (suggestion.value !in selected) {
                                selected = selected + suggestion.value
                            }
                            input = ""
                        },
                    )
                }
            }
        }
    }
}

private fun categoryName(category: Int): String = when (category) {
    1 -> "画师"
    3 -> "版权"
    4 -> "角色"
    5 -> "元"
    else -> "通用"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(
    account: Account,
    scope: CoroutineScope,
    snackbar: SnackbarHostState,
    onDismiss: () -> Unit,
    onAccountChanged: () -> Unit,
    onUpdateFound: (UpdateInfo) -> Unit,
) {
    var username by remember { mutableStateOf(account.username ?: "") }
    var apiKey by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                }
                Text("设置", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(16.dp))
            Text("Danbooru 账号", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            if (account.loggedIn) {
                Text("已登录：${account.username}")
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        account.clear()
                        onAccountChanged()
                        scope.launch { snackbar.showSnackbar("已退出登录") }
                    },
                ) { Text("退出登录") }
            } else {
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("用户名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "在 danbooru.donmai.us 的个人资料页生成 API key 后填入。凭据只保存在本机。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        if (busy) return@Button
                        busy = true
                        scope.launch {
                            try {
                                val name = Danbooru.profileName(username.trim(), apiKey.trim())
                                account.save(name, apiKey.trim())
                                onAccountChanged()
                                snackbar.showSnackbar("登录成功：$name")
                            } catch (e: Exception) {
                                snackbar.showSnackbar(e.message ?: "登录失败")
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = !busy && username.isNotBlank() && apiKey.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (busy) "登录中…" else "登录")
                }
            }
            Spacer(Modifier.height(24.dp))
            Text("更新", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                "当前版本 ${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    if (checking) return@OutlinedButton
                    checking = true
                    scope.launch {
                        try {
                            val info = Updater.check()
                            if (info == null) {
                                snackbar.showSnackbar("已是最新版本")
                            } else {
                                onUpdateFound(info)
                                snackbar.showSnackbar("发现新版本 ${info.versionName}，回首页更新")
                            }
                        } catch (e: Exception) {
                            snackbar.showSnackbar(e.message ?: "检查更新失败")
                        } finally {
                            checking = false
                        }
                    }
                },
                enabled = !checking,
            ) {
                Text(if (checking) "检查中…" else "检查更新")
            }
            Spacer(Modifier.height(24.dp))
            Text(
                "nilbooru 是 danbooru.donmai.us 的第三方客户端，内容来自 Danbooru。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PostDetailSheet(
    post: Post,
    onDismiss: () -> Unit,
    onTagClick: (String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
        ) {
            Text("帖子 #${post.id}", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            val facts = mutableListOf<String>()
            post.rating?.let { facts += "分级 ${it.uppercase()}" }
            post.score?.let { facts += "评分 $it" }
            post.favCount?.let { facts += "收藏 $it" }
            if (post.width != null && post.height != null) {
                facts += "${post.width}×${post.height}"
            }
            post.fileSize?.let { facts += formatBytes(it) }
            post.fileExt?.let { facts += it.uppercase() }
            if (facts.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Hd,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        facts.joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            post.source?.takeIf { it.startsWith("http") }?.let { source ->
                Spacer(Modifier.height(8.dp))
                Text(
                    "来源：$source",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            post.tagGroups.forEach { group ->
                Spacer(Modifier.height(16.dp))
                Text(group.label, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    group.tags.forEach { tag ->
                        AssistChip(
                            onClick = { onTagClick(tag) },
                            label = { Text(tag) },
                        )
                    }
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> String.format("%.1f MB", bytes / 1024.0 / 1024.0)
    bytes >= 1024 -> String.format("%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}
