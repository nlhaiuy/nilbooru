package com.nlhaiuy.nilbooru

import android.app.Activity
import android.app.Application
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 全局状态层（官方 Jetpack ViewModel + StateFlow + SavedStateHandle）：
 * 界面状态单向流——Compose 读 [uiState]，事件调 ViewModel 方法改状态；
 * 配置变更（深色/字号/语言/旋转）ViewModel 不重建，状态与
 * viewModelScope 里的 FeedPager 分页流、同步、标签数据任务都不丢。
 *
 * 进 SavedStateHandle（进程回收后恢复，官方 saved state 机制）：
 * tab、设置/搜索面板开合、搜索输入与已选标签、筛选/排序、
 * 当前 feed 身份（查询串/标题/是否搜索/标签搜索标签）、
 * 查看器开合与当前页下标/帖 id、每 feed 网格滚动位置（index+offset）。
 *
 * 不进 SavedState（声明）：登录名/API key（Prefs Keystore 加密存储，凭据不进
 * Bundle）、黑名单/保存的搜索（Room 单一数据源）、分页数据（Room）、
 * toast/筛选 sheet 开合/共享转场标志/待滚动目标/可见范围（瞬态）、
 * 搜索框光标选区（由输入文本重建）、更新/标签数据进度（控制器内存态，
 * 下载本体在前台服务）。
 */
data class AppUiState(
    val tab: HomeTab = HomeTab.GALLERY,
    val settingsOpen: Boolean = false,
    val searchPanelOpen: Boolean = false,
    val searchInput: String = "",
    val searchField: TextFieldValue = TextFieldValue(),
    val searchTags: List<String> = emptyList(),
    val filter: FeedFilter = FeedFilter(),
    val sort: GallerySort = GallerySort.LATEST,
    /** 当前 feed 若是标签搜索的标签串；分组/保存的搜索/收藏流为 null。 */
    val gallerySearchTags: List<String>? = null,
    val favSearchTags: List<String>? = null,
    // 每 tab 独立 feed 身份（多栈保留）：切 tab 不换流、不丢各自
    // 搜索/分组场景，回来首帧即原列表（探针实测单流切 tab 首帧
    // 是上一 tab 的条目数、收藏未就绪、回图库 n=1 持续约 80ms）
    val galleryFeedTagsQuery: String = "",
    val galleryFeedTitle: String = "",
    val galleryFeedIsSearch: Boolean = false,
    val favFeedTagsQuery: String = "",
    val favFeedTitle: String = "",
    val favFeedIsSearch: Boolean = false,
    /** 收藏分组预载（Room 观察），切收藏页首帧即有。 */
    val favGroups: List<FavoriteGroup> = emptyList(),
    val favGroupsLoaded: Boolean = false,
    val favGroupsLoadFailed: Boolean = false,
    /** 保存的搜索中文名预载，切收藏页不闪原名。 */
    val savedTagInfos: Map<String, TagInfo> = emptyMap(),
    val viewerOpen: Boolean = false,
    val viewerIndex: Int = 0,
    val viewerPostId: Long? = null,
    val sharedEnabled: Boolean = true,
    val pendingGridScroll: Int? = null,
    val lastVisibleRange: IntRange = 0..0,
    val filterSheetOpen: Boolean = false,
    val toastMessage: String? = null,
    /** 仅显示用镜像；凭据唯一真相在 Prefs 加密存储，api_key 不进状态。 */
    val loginName: String? = null,
    val autoUpdate: Boolean = true,
    val blacklistTags: Set<String> = emptySet(),
    val savedEntities: List<SavedSearchEntity> = emptyList(),
    /** 待补推项数（保存搜索 pending + 黑名单 dirty），Room 派生，重启可见。 */
    val syncPendingCount: Int = 0,
    /** 最近一次账号同步失败（界面横幅可见，点按重试）。 */
    val syncFailed: Boolean = false,
)

class AppViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val appContext = application.applicationContext
    val prefs = Prefs(appContext)

    // 凭据现读 Prefs（唯一真相）：换账号/退出后旧同步的守卫靠它
    // 发现凭据已变，不把旧账号数据串写到新账号。
    val repository = DataRepository(appContext, viewModelScope) {
        val name = prefs.loginName
        val key = prefs.apiKey
        if (name != null && key != null) name to key else null
    }

    /**
     * 每保留场景一条分页流挂 viewModelScope：图库四排序各一条、
     * 图库标签搜索一条、收藏一条。配置变更不取消、不重建；切排序/
     * 切 tab/进出搜索只换界面读哪条流，各流与各自 LazyPagingItems
     * 都保留，切回恢复已加载页，不重新请求、不回顶（官方多栈保留
     * 状态接法的数据层等价物；网格场景只组合当前场景，共享转场
     * key 不重复，查看器读当前场景的同一份 items）。
     * 排序流首次切到才 load（不预加载四份请求），之后保留；
     * 改筛选后各排序流持旧条件查询，切到时 load 新条件才换流
     * （新条件新 feed，滚动 key 随查询串变化从顶部开始）。
     * 收藏流启动即预载（登录时），切过去首帧即有数据。
     */
    val gallerySortFeeds: Map<GallerySort, FeedPager> =
        GallerySort.entries.associateWith { FeedPager(viewModelScope, repository) }
    val gallerySearchFeed = FeedPager(viewModelScope, repository)
    val favFeed = FeedPager(viewModelScope, repository)

    /** 图库当前场景的流：标签搜索一条，根 feed 按当前排序取对应保留流。 */
    fun galleryFeedFor(state: AppUiState): FeedPager =
        if (state.galleryFeedIsSearch) {
            gallerySearchFeed
        } else {
            gallerySortFeeds.getValue(state.sort)
        }

    fun feedFor(tab: HomeTab, state: AppUiState = _uiState.value): FeedPager =
        if (tab == HomeTab.FAV) favFeed else galleryFeedFor(state)

    fun activeFeed(state: AppUiState = _uiState.value): FeedPager =
        feedFor(state.tab, state)
    val tagData = TagDataController(appContext, viewModelScope)
    val updater = UpdateController(appContext, viewModelScope) { !_uiState.value.viewerOpen }

    private val _uiState: MutableStateFlow<AppUiState>
    val uiState: StateFlow<AppUiState> get() = _uiState.asStateFlow()

    /**
     * 回顶请求：网格滚动状态对象按官方接法只能在组合里创建
     * （rememberLazyStaggeredGridState + SaveableStateHolder 按 feed key
     * 保存/恢复，见 MainActivity），ViewModel 只保存每 feed 滚动位置
     * （SavedState，进程回收恢复）并发出回顶请求由界面执行。
     */
    data class ScrollTopRequest(val key: String, val animate: Boolean, val nonce: Long)

    private val _scrollTopRequest = MutableStateFlow<ScrollTopRequest?>(null)
    val scrollTopRequest: StateFlow<ScrollTopRequest?> = _scrollTopRequest.asStateFlow()
    private var scrollTopNonce = 0L

    /** 设置页滚动状态（重按设置 tab 回顶用），配置变更保留。 */
    val settingsScrollState = ScrollState(0)

    private var toastJob: Job? = null
    private var syncJob: Job? = null
    private var groupsJob: Job? = null
    private var savedTagInfosJob: Job? = null

    init {
        val restored = restoreState()
        _uiState = MutableStateFlow(restored)
        // 当前图库场景恢复、收藏流预载：收藏不等切过去才拉；
        // 其余排序流首次切到才 load，之后保留
        galleryFeedFor(restored).load(restored.galleryFeedQuery())
        if (restored.loginName != null) {
            favFeed.load(restored.favFeedQuery())
            startGroupsObservation(restored.loginName)
        }
        viewModelScope.launch {
            repository.importLegacy(prefs.blacklistTags, prefs.savedSearches, prefs.savedSearchSeen)
            launch { repository.observeBlacklist().collect { tags -> update { it.copy(blacklistTags = tags) } } }
            launch {
                repository.observeSavedSearches().collect { entities ->
                    update { it.copy(savedEntities = entities) }
                    refreshSavedTagInfos()
                }
            }
            // 标签数据就绪/更新后重查保存的搜索中文名（预载保留）
            launch {
                snapshotFlow { tagData.readyVersion }.collect { refreshSavedTagInfos() }
            }
            // 角标预检（repository 内 5 分钟限频），进收藏页不现查
            launch { repository.checkSavedBadges() }
            launch {
                var startupPendingChecked = false
                repository.observeSyncPendingCount().collect { count ->
                    update { it.copy(syncPendingCount = count) }
                    // 只在启动首次发现待补推（上次断网操作）时排一次；
                    // 之后新 pending 由产生它的操作各自排。每次计数变化
                    // 都排会让 APPEND_OR_REPLACE 链越排越长、重复全量同步
                    if (!startupPendingChecked) {
                        startupPendingChecked = true
                        if (count > 0) SyncWork.enqueue(appContext)
                    }
                }
            }
            if (restored.loginName != null) syncNow()
        }
        if (prefs.autoUpdate) updater.autoCheck()
        tagData.checkAndUpdate()
    }

    private fun restoreState(): AppUiState {
        val handle = savedStateHandle
        val filter = handle.get<String>(KEY_FILTER)?.let { FeedFilter.decode(it) }
            ?: FeedFilter.decode(prefs.feedFilter)
        val sort = handle.get<String>(KEY_SORT)?.let { GallerySort.fromName(it) }
            ?: prefs.gallerySort?.let { GallerySort.fromName(it) }
            ?: FeedFilter.legacySort(prefs.feedFilter)
            ?: GallerySort.LATEST
        val tab = handle.get<String>(KEY_TAB)
            ?.let { name -> HomeTab.entries.firstOrNull { it.name == name } }
            ?: HomeTab.GALLERY
        val loginName = prefs.loginName
        // 收藏页恢复但已退出登录：回图库根，不停在无账号的收藏流
        val effectiveTab = if (tab == HomeTab.FAV && loginName == null) HomeTab.GALLERY else tab
        // 每 tab feed 身份：新 key 优先；旧单 feed key 归当时 tab，另一 tab 根 feed
        fun restoredQuery(prefix: String, owner: HomeTab, root: FeedQuery): FeedQuery {
            handle.get<String>("${prefix}_query")?.let { q ->
                return FeedQuery(
                    tagsQuery = q,
                    title = handle.get<String>("${prefix}_title") ?: "",
                    isSearch = handle.get<Boolean>("${prefix}_is_search") ?: false,
                )
            }
            if (owner == effectiveTab) {
                handle.get<String>(KEY_FEED_QUERY)?.let { q ->
                    return FeedQuery(
                        tagsQuery = q,
                        title = handle.get<String>(KEY_FEED_TITLE) ?: "",
                        isSearch = handle.get<Boolean>(KEY_FEED_IS_SEARCH) ?: false,
                    )
                }
            }
            return root
        }
        val galleryInitial = if (effectiveTab != tab) {
            galleryQuery(sort, filter)
        } else {
            restoredQuery("gallery_feed", HomeTab.GALLERY, galleryQuery(sort, filter))
        }
        val favInitial = if (loginName == null) {
            favQuery("")
        } else {
            restoredQuery("fav_feed", HomeTab.FAV, favQuery(loginName))
        }
        val searchInput = handle.get<String>(KEY_SEARCH_INPUT) ?: ""
        return AppUiState(
            tab = effectiveTab,
            settingsOpen = handle.get<Boolean>(KEY_SETTINGS_OPEN) ?: false,
            searchPanelOpen = handle.get<Boolean>(KEY_SEARCH_PANEL_OPEN) ?: false,
            searchInput = searchInput,
            searchField = TextFieldValue(searchInput),
            searchTags = handle.get<ArrayList<String>>(KEY_SEARCH_TAGS)?.toList() ?: emptyList(),
            filter = filter,
            sort = sort,
            gallerySearchTags = handle.get<ArrayList<String>>(KEY_GALLERY_SEARCH_TAGS)?.toList(),
            favSearchTags = handle.get<ArrayList<String>>("fav_search_tags")?.toList(),
            galleryFeedTagsQuery = galleryInitial.tagsQuery,
            galleryFeedTitle = galleryInitial.title,
            galleryFeedIsSearch = galleryInitial.isSearch,
            favFeedTagsQuery = favInitial.tagsQuery,
            favFeedTitle = favInitial.title,
            favFeedIsSearch = favInitial.isSearch,
            viewerOpen = handle.get<Boolean>(KEY_VIEWER_OPEN) ?: false,
            viewerIndex = handle.get<Int>(KEY_VIEWER_INDEX) ?: 0,
            viewerPostId = handle.get<Long>(KEY_VIEWER_POST_ID),
            loginName = loginName,
            autoUpdate = prefs.autoUpdate,
            blacklistTags = prefs.blacklistTags,
        )
    }

    /** 单向状态更新：改 StateFlow 并把关键状态同步写 SavedStateHandle。 */
    fun update(transform: (AppUiState) -> AppUiState) {
        _uiState.update { current ->
            val next = transform(current)
            persist(next)
            next
        }
    }

    private fun persist(state: AppUiState) {
        val handle = savedStateHandle
        handle[KEY_TAB] = state.tab.name
        handle[KEY_SETTINGS_OPEN] = state.settingsOpen
        handle[KEY_SEARCH_PANEL_OPEN] = state.searchPanelOpen
        handle[KEY_SEARCH_INPUT] = state.searchInput
        handle[KEY_SEARCH_TAGS] = ArrayList(state.searchTags)
        handle[KEY_FILTER] = state.filter.encode()
        handle[KEY_SORT] = state.sort.name
        handle[KEY_GALLERY_SEARCH_TAGS] = state.gallerySearchTags?.let { ArrayList(it) }
        handle["fav_search_tags"] = state.favSearchTags?.let { ArrayList(it) }
        handle["gallery_feed_query"] = state.galleryFeedTagsQuery
        handle["gallery_feed_title"] = state.galleryFeedTitle
        handle["gallery_feed_is_search"] = state.galleryFeedIsSearch
        handle["fav_feed_query"] = state.favFeedTagsQuery
        handle["fav_feed_title"] = state.favFeedTitle
        handle["fav_feed_is_search"] = state.favFeedIsSearch
        // 旧单 feed key 同步写当前 tab（降级兼容）
        val active = state.activeFeedQuery()
        handle[KEY_FEED_QUERY] = active.tagsQuery
        handle[KEY_FEED_TITLE] = active.title
        handle[KEY_FEED_IS_SEARCH] = active.isSearch
        handle[KEY_VIEWER_OPEN] = state.viewerOpen
        handle[KEY_VIEWER_INDEX] = state.viewerIndex
        handle[KEY_VIEWER_POST_ID] = state.viewerPostId
    }

    /**
     * 切某 tab 的 feed（搜索/分组/排序/筛选）：只换该 tab 当前场景，
     * 另一 tab 与图库各排序场景原样保留；滚动位置按 feed key 独立
     * 保存/恢复。目标场景流 load 同一查询时 FeedPager 去重不重发，
     * 已加载页原样保留（切回排序/退出搜索回根都是这条路径）；
     * 查询变化（改筛选/新搜索/账号变化）才换内层流。
     */
    fun loadFeed(query: FeedQuery, owner: HomeTab = _uiState.value.tab) {
        update {
            if (owner == HomeTab.FAV) {
                it.copy(
                    favFeedTagsQuery = query.tagsQuery,
                    favFeedTitle = query.title,
                    favFeedIsSearch = query.isSearch,
                )
            } else {
                it.copy(
                    galleryFeedTagsQuery = query.tagsQuery,
                    galleryFeedTitle = query.title,
                    galleryFeedIsSearch = query.isSearch,
                )
            }
        }
        val pager = when {
            owner == HomeTab.FAV -> favFeed
            query.isSearch -> gallerySearchFeed
            else -> gallerySortFeeds.getValue(_uiState.value.sort)
        }
        pager.load(query)
    }

    fun feedScrollKey(state: AppUiState = _uiState.value): String =
        "${state.tab.name}\n${state.activeFeedQuery().tagsQuery}"

    /** 该 feed 上次滚动位置（index to offset），界面创建滚动状态时作初始值。 */
    fun savedGridScroll(key: String): Pair<Int, Int> {
        val saved = savedStateHandle.get<IntArray>("scroll:$key")
        return (saved?.getOrNull(0) ?: 0) to (saved?.getOrNull(1) ?: 0)
    }

    /** 网格滚动位置写 SavedState：进程回收后恢复到原位置。 */
    fun saveGridScroll(key: String, index: Int, offset: Int) {
        savedStateHandle["scroll:$key"] = intArrayOf(index, offset)
    }

    fun scrollFeedToTop(key: String = feedScrollKey(), animate: Boolean = false) {
        FlickerProbe.retap("回顶请求发出 key=$key animate=$animate")
        saveGridScroll(key, 0, 0)
        _scrollTopRequest.value = ScrollTopRequest(key, animate, ++scrollTopNonce)
    }

    fun consumeScrollTopRequest(request: ScrollTopRequest) {
        if (_scrollTopRequest.value == request) _scrollTopRequest.value = null
    }

    fun showToast(message: String) {
        update { it.copy(toastMessage = message) }
        toastJob?.cancel()
        toastJob = viewModelScope.launch {
            delay(2600)
            if (_uiState.value.toastMessage == message) {
                update { it.copy(toastMessage = null) }
            }
        }
    }

    fun attachActivity(activity: Activity) {
        updater.attachActivity(activity)
    }

    /** 前台恢复：更新/标签数据检查（与旧行为一致，每次都查）。 */
    fun onResume() {
        if (prefs.autoUpdate) updater.autoCheck()
        tagData.checkAndUpdate()
    }

    // ---- 账号同步：失败可见 + WorkManager 补推 ----

    fun syncNow() {
        if (syncJob?.isActive == true) return
        if (_uiState.value.loginName == null) return
        syncJob = viewModelScope.launch {
            val outcome = repository.syncAccount()
            update { it.copy(syncFailed = outcome != SyncOutcome.Success) }
            if (outcome is SyncOutcome.Retryable) {
                // 界面横幅提示 + 排后台补推（联网约束 + 指数退避）；
                // 不可重试失败（如 401）不排，横幅提示后等重新登录/手动重试
                SyncWork.enqueue(appContext)
            }
        }
    }

    fun onLogin(name: String, key: String) {
        prefs.loginName = name
        prefs.apiKey = key
        // 收藏场景重置到新账号根并预载；图库场景保留、换账号 cacheKey 重拉
        val favRoot = favQuery(name)
        update {
            it.copy(
                loginName = name,
                syncFailed = false,
                favFeedTagsQuery = favRoot.tagsQuery,
                favFeedTitle = favRoot.title,
                favFeedIsSearch = false,
                favSearchTags = null,
                favGroups = emptyList(),
                favGroupsLoaded = false,
                favGroupsLoadFailed = false,
            )
        }
        favFeed.load(favRoot)
        galleryFeedFor(_uiState.value).load(_uiState.value.galleryFeedQuery())
        startGroupsObservation(name)
        viewModelScope.launch {
            repository.clearPrivateCache(keepAuth = name)
            repository.importLegacy(prefs.blacklistTags, prefs.savedSearches, prefs.savedSearchSeen)
            syncNow()
        }
    }

    fun onLogout() {
        prefs.clearLogin()
        val favRoot = favQuery("")
        update {
            it.copy(
                loginName = null,
                syncFailed = false,
                favFeedTagsQuery = favRoot.tagsQuery,
                favFeedTitle = favRoot.title,
                favFeedIsSearch = false,
                favSearchTags = null,
                favGroups = emptyList(),
                favGroupsLoaded = false,
                favGroupsLoadFailed = false,
            )
        }
        // 收藏流清内存不留旧账号列表；图库换匿名 cacheKey 重拉
        favFeed.clear()
        groupsJob?.cancel()
        galleryFeedFor(_uiState.value).load(_uiState.value.galleryFeedQuery())
        viewModelScope.launch {
            // 退出清私有缓存（登录态 feed + 分组），匿名缓存保留；
            // 黑名单/保存的搜索是本地数据（并集同步语义）保留，声明如此
            repository.clearPrivateCache(keepAuth = "")
        }
    }

    /** 收藏分组观察+刷新（预载保留）：登录时启动，退出取消。 */
    private fun startGroupsObservation(owner: String) {
        groupsJob?.cancel()
        groupsJob = viewModelScope.launch {
            launch {
                repository.observeGroups(owner).collect { groups ->
                    if (_uiState.value.loginName == owner) {
                        update {
                            it.copy(
                                favGroups = groups,
                                favGroupsLoaded = it.favGroupsLoaded || groups.isNotEmpty(),
                            )
                        }
                    }
                }
            }
            refreshFavGroups()
        }
    }

    fun refreshFavGroups(force: Boolean = false) {
        val owner = _uiState.value.loginName ?: return
        viewModelScope.launch {
            val ok = repository.refreshGroups(owner, force = force)
            if (_uiState.value.loginName == owner) {
                update {
                    it.copy(
                        favGroupsLoaded = true,
                        favGroupsLoadFailed = !ok && it.favGroups.isEmpty(),
                    )
                }
            }
        }
    }

    /** 保存的搜索中文名预载：entities/标签数据变化时后台重查，界面只读。 */
    private fun refreshSavedTagInfos() {
        savedTagInfosJob?.cancel()
        savedTagInfosJob = viewModelScope.launch {
            val names = _uiState.value.savedEntities
                .flatMap { queryTagNames(it.query) }.distinct()
            val infos = if (names.isEmpty()) {
                emptyMap()
            } else {
                try {
                    withContext(Dispatchers.IO) { tagData.lookup(names) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyMap()
                }
            }
            update { it.copy(savedTagInfos = infos) }
        }
    }

    fun addSavedSearch(query: String) {
        viewModelScope.launch {
            val pending = repository.addSavedSearch(query)
            if (pending) {
                SyncWork.enqueue(appContext)
                showToast("已保存搜索，联网后同步到账号")
            } else {
                showToast("已保存搜索")
            }
        }
    }

    fun deleteSavedSearch(query: String) {
        viewModelScope.launch {
            val pending = repository.deleteSavedSearch(query)
            if (pending) {
                SyncWork.enqueue(appContext)
                showToast("已删除，联网后同步到账号")
            }
        }
    }

    fun setBlacklist(tags: Set<String>) {
        update { it.copy(blacklistTags = tags) }
        viewModelScope.launch {
            val pushed = repository.setBlacklist(tags)
            if (!pushed && _uiState.value.loginName != null) {
                SyncWork.enqueue(appContext)
                showToast("黑名单已保存，联网后同步到账号")
            }
        }
    }

    fun checkBadges() {
        viewModelScope.launch { repository.checkSavedBadges() }
    }

    fun markSavedSeen(query: String, latestId: Long) {
        viewModelScope.launch { repository.markSavedSeen(query, latestId) }
    }

    companion object {
        private const val KEY_TAB = "tab"
        private const val KEY_SETTINGS_OPEN = "settings_open"
        private const val KEY_SEARCH_PANEL_OPEN = "search_panel_open"
        private const val KEY_SEARCH_INPUT = "search_input"
        private const val KEY_SEARCH_TAGS = "search_tags"
        private const val KEY_FILTER = "filter"
        private const val KEY_SORT = "sort"
        private const val KEY_GALLERY_SEARCH_TAGS = "gallery_search_tags"
        private const val KEY_FEED_QUERY = "feed_query"
        private const val KEY_FEED_TITLE = "feed_title"
        private const val KEY_FEED_IS_SEARCH = "feed_is_search"
        private const val KEY_VIEWER_OPEN = "viewer_open"
        private const val KEY_VIEWER_INDEX = "viewer_index"
        private const val KEY_VIEWER_POST_ID = "viewer_post_id"

        /** 官方 CreationExtras 接法：Application + SavedStateHandle 注入。 */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]
                    ?: error("Application missing in CreationExtras")
                AppViewModel(application, createSavedStateHandle())
            }
        }
    }
}


/** 每 tab feed 身份 -> FeedQuery（状态层单一读法）。 */
fun AppUiState.galleryFeedQuery(): FeedQuery =
    FeedQuery(galleryFeedTagsQuery, galleryFeedTitle, galleryFeedIsSearch)

fun AppUiState.favFeedQuery(): FeedQuery =
    FeedQuery(favFeedTagsQuery, favFeedTitle, favFeedIsSearch)

fun AppUiState.activeFeedQuery(): FeedQuery =
    if (tab == HomeTab.FAV) favFeedQuery() else galleryFeedQuery()
