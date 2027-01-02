package com.nlhaiuy.nilbooru

import android.app.Activity
import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.saveable
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil3.SingletonImageLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * 全局状态层（官方 Jetpack ViewModel + StateFlow + SavedStateHandle）：
 * 界面状态单向流——Compose 读 [uiState]，事件调 ViewModel 方法改状态；
 * 配置变更（深色/字号/语言/旋转）ViewModel 不重建，状态与
 * viewModelScope 里的 FeedPager 分页流、同步、标签数据任务都不丢。
 *
 * 导航目的地不在这里：Navigation 3 回退栈（rememberNavBackStack）
 * 是唯一真相，进程回收由它恢复；旧版 tab/设置/搜索面板/查看器
 * 布尔只作首次升级时播种回退栈的遗留快照（见 initialNavigation），
 * 之后不再同步。进 SavedStateHandle 的是：搜索输入与已选标签、
 * 筛选/排序、每 tab feed 身份、查看器当前页下标/帖 id。保存走官方 saveable 委托
 * （每字段一个委托、只写变化字段），不再在 StateFlow 的 CAS
 * transform 里同步写二十来个 key（重跑 transform 会重复副作用）。
 * 网格滚动位置不进这里：只靠界面 SaveableStateHolder 按 feed key
 * 保存/恢复（官方接法），进程回收同样恢复，不再每帧再写一份。
 *
 * 不进 SavedState（声明）：登录名/API key（Prefs Keystore 加密存储，凭据不进
 * Bundle）、黑名单/保存的搜索（Room 单一数据源）、分页数据（Room）、
 * toast/筛选 sheet 开合/共享转场标志/待滚动目标/可见范围（瞬态）、
 * 搜索框光标选区（由输入文本重建）、更新/标签数据进度（控制器内存态，
 * 下载本体在 WorkManager）。
 */
data class AppUiState(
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
    /** 收藏页当前分段（收藏图片/收藏分组/保存的搜索），左右滑与分段同步。 */
    val favSection: FavSection = FavSection.POSTS,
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
    val viewerIndex: Int = 0,
    val viewerPostId: Long? = null,
    val sharedEnabled: Boolean = true,
    val pendingGridScroll: Int? = null,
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
    // ---- 业务操作状态：事件进 ViewModel 在 viewModelScope 执行，
    // 结果进状态，关查看器/切页不取消在途请求、提示不丢 ----
    /** 当前账号各帖收藏状态缓存（换账号清空）。 */
    val favStates: Map<Long, Boolean> = emptyMap(),
    val favBusy: Boolean = false,
    /** 收藏操作触感待消费信号（根层常驻组合消费，关查看器也给）。 */
    val favHaptic: FavHaptic? = null,
    val loginVerifying: Boolean = false,
    val loginError: String? = null,
    /** 评论发送成功待消费信号（帖 id）：界面清草稿并刷新列表后消费。 */
    val commentSentPostId: Long? = null,
    /** 分组新建成功待消费信号（帖 id）：界面清输入框后消费。 */
    val groupCreatedPostId: Long? = null,
    /** 分组改名成功待消费信号（分组 id）：界面退出改名态后消费。 */
    val groupRenamedId: Long? = null,
    val similarResults: Map<Long, List<Pair<Long, Double>>> = emptyMap(),
    val similarLoadingPostId: Long? = null,
)

/**
 * 旧版（compare-203 及以前）导航布尔的恢复快照：只在首次升级、
 * Navigation 3 回退栈尚无保存值时播种初始栈（rememberNavBackStack
 * 有保存值时忽略种子）。播种后导航真相只在回退栈，这里不再更新。
 */
data class LegacyNavigationSnapshot(
    val tab: HomeTab,
    val settingsOpen: Boolean,
    val searchPanelOpen: Boolean,
    val viewerOpen: Boolean,
    val galleryFeedIsSearch: Boolean,
    val favFeedIsSearch: Boolean,
)

/** 收藏操作触感种类（界面映射到 AppHaptics）。 */
enum class FavHaptic { CONFIRM, TICK, REJECT }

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

    /** 查看器是否在栈顶（界面按回退栈同步）：只作自动安装时机门，不是导航状态。 */
    @Volatile var viewerActive: Boolean = false

    /**
     * 网格当前可见范围（活动页滚动时写、关查看器时读一次判落点）：
     * 非快照普通 holder，不进 UiState——滚动每帧变化若走 StateFlow
     * 会让根组合整树重组（性能审计高优先1）。不参与组合读取，
     * 无需 snapshot/Flow。
     */
    @Volatile var lastVisibleRange: IntRange = 0..0

    val tagData = TagDataController(appContext, viewModelScope)
    val updater = UpdateController(
        appContext,
        viewModelScope,
        canInstallNow = { !viewerActive },
        requestNotificationPermission = { requestNotificationPermission() },
    )

    /**
     * 通知权限 launcher 的请求动作：由根组合
     * rememberLauncherForActivityResult 注册后经
     * [setNotificationPermissionRequester] 交给这里，组合离开
     * 时注销。旧版静态 var 持 Activity 的 launcher，Activity
     * 重建（旋转/深色切换）后指向已销毁实例、launch 可能失效
     * 或泄漏；现在回调生命周期与组合一致，未注册时静默跳过
     * （下载照常、只是通知不显示）。
     */
    private var notificationPermissionRequester: (() -> Unit)? = null

    fun setNotificationPermissionRequester(requester: (() -> Unit)?) {
        notificationPermissionRequester = requester
    }

    /** 开始下载时请求通知权限（已授权/低版本不打扰）。 */
    fun requestNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT < 33) return
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                appContext,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return
        notificationPermissionRequester?.invoke()
    }

    override fun onCleared() {
        updater.close()
        super.onCleared()
    }

    /**
     * 持久字段的官方保存接法：每字段一个 SavedStateHandle.saveable
     * 委托（lifecycle-viewmodel-compose），赋值即登记保存、进程回收
     * 后自动恢复。key 用 ui_ 新命名空间：旧版同名 key 存的是 raw
     * 值、saveable 存 saver 的 Bundle，同 key 恢复会类型冲突；旧值
     * 由 [computeSavedDefaults] 迁移读作初始值，之后只用新 key。
     * 已有保存值时委托直接用保存值。
     * StateFlow 仍是界面读模型；[update] 只把变化字段同步进委托，
     * 不再每次全量写二十来个 key。
     */
    // 旧导航布尔的迁移初值（computeSavedDefaults 读旧 raw key 时填）
    private var legacyTabName: String = HomeTab.GALLERY.name
    private var legacySettingsOpen: Boolean = false
    private var legacySearchPanelOpen: Boolean = false
    private var legacyViewerOpen: Boolean = false
    private val savedDefaults: AppUiState = computeSavedDefaults()
    private var savedTab by savedStateHandle.saveable("ui_tab") {
        mutableStateOf(legacyTabName)
    }
    private var savedSettingsOpen by savedStateHandle.saveable("ui_settings_open") {
        mutableStateOf(legacySettingsOpen)
    }
    private var savedSearchPanelOpen by savedStateHandle.saveable("ui_search_panel_open") {
        mutableStateOf(legacySearchPanelOpen)
    }
    private var savedSearchInput by savedStateHandle.saveable("ui_search_input") {
        mutableStateOf(savedDefaults.searchInput)
    }
    private var savedSearchTags by savedStateHandle.saveable("ui_search_tags") {
        mutableStateOf(ArrayList(savedDefaults.searchTags))
    }
    private var savedFilter by savedStateHandle.saveable("ui_filter") {
        mutableStateOf(savedDefaults.filter.encode())
    }
    private var savedSort by savedStateHandle.saveable("ui_sort") {
        mutableStateOf(savedDefaults.sort.name)
    }
    private var savedFavSection by savedStateHandle.saveable("ui_fav_section") {
        mutableStateOf(savedDefaults.favSection.name)
    }
    private var savedGallerySearchTags by savedStateHandle.saveable("ui_gallery_search_tags") {
        mutableStateOf(savedDefaults.gallerySearchTags?.let { ArrayList(it) })
    }
    private var savedFavSearchTags by savedStateHandle.saveable("ui_fav_search_tags") {
        mutableStateOf(savedDefaults.favSearchTags?.let { ArrayList(it) })
    }
    private var savedGalleryFeedQuery by savedStateHandle.saveable("ui_gallery_feed_query") {
        mutableStateOf(savedDefaults.galleryFeedTagsQuery)
    }
    private var savedGalleryFeedTitle by savedStateHandle.saveable("ui_gallery_feed_title") {
        mutableStateOf(savedDefaults.galleryFeedTitle)
    }
    private var savedGalleryFeedIsSearch by savedStateHandle.saveable("ui_gallery_feed_is_search") {
        mutableStateOf(savedDefaults.galleryFeedIsSearch)
    }
    private var savedFavFeedQuery by savedStateHandle.saveable("ui_fav_feed_query") {
        mutableStateOf(savedDefaults.favFeedTagsQuery)
    }
    private var savedFavFeedTitle by savedStateHandle.saveable("ui_fav_feed_title") {
        mutableStateOf(savedDefaults.favFeedTitle)
    }
    private var savedFavFeedIsSearch by savedStateHandle.saveable("ui_fav_feed_is_search") {
        mutableStateOf(savedDefaults.favFeedIsSearch)
    }
    private var savedViewerOpen by savedStateHandle.saveable("ui_viewer_open") {
        mutableStateOf(legacyViewerOpen)
    }
    private var savedViewerIndex by savedStateHandle.saveable("ui_viewer_index") {
        mutableStateOf(savedDefaults.viewerIndex)
    }
    private var savedViewerPostId by savedStateHandle.saveable("ui_viewer_post_id") {
        mutableStateOf(savedDefaults.viewerPostId)
    }

    /** 旧导航布尔快照，restoreState 时赋值，界面播种回退栈用。 */
    lateinit var initialNavigation: LegacyNavigationSnapshot
        private set

    private val _uiState: MutableStateFlow<AppUiState>
    val uiState: StateFlow<AppUiState> get() = _uiState.asStateFlow()

    /**
     * 回顶请求：网格滚动状态对象按官方接法只能在组合里创建
     * （rememberLazyStaggeredGridState + SaveableStateHolder 按 feed key
     * 保存/恢复，见 MainActivity，进程回收也靠它），ViewModel 只发出
     * 回顶请求由界面执行，不再另存一份滚动位置。
     */
    data class ScrollTopRequest(val key: String, val animate: Boolean, val nonce: Long)

    private val _scrollTopRequest = MutableStateFlow<ScrollTopRequest?>(null)
    val scrollTopRequest: StateFlow<ScrollTopRequest?> = _scrollTopRequest.asStateFlow()
    private var scrollTopNonce = 0L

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
            repository.importLegacy(appContext)
            launch { repository.observeBlacklist().collect { tags -> update { it.copy(blacklistTags = tags) } } }
            launch {
                repository.observeSavedSearches().collect { entities ->
                    update { it.copy(savedEntities = entities) }
                    refreshSavedTagInfos()
                }
            }
            // 标签数据就绪/更新后重查保存的搜索中文名（预载保留）
            launch {
                tagData.state
                    .map { it.readyVersion }
                    .distinctUntilChanged()
                    .collect { refreshSavedTagInfos() }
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

    /**
     * saveable 委托的初始值：无新 key 保存值时用。读旧版 raw key
     * （compare-187 及以前 persist 直写）迁移，缺失字段用 Prefs
     * 默认/根 feed；读完删掉旧 key 与旧滚动 key，不再进 Bundle。
     */
    private fun computeSavedDefaults(): AppUiState {
        val handle = savedStateHandle
        // 筛选/排序真相在 DataStore 类型化 key（旧串迁移在 Prefs 首次加载完成）
        val filter = handle.get<String>(KEY_FILTER)?.let { FeedFilter.decode(it) }
            ?: prefs.feedFilter
        val sort = handle.get<String>(KEY_SORT)?.let { GallerySort.fromName(it) }
            ?: prefs.gallerySort
            ?: GallerySort.LATEST
        val tab = handle.get<String>(KEY_TAB)
            ?.let { name -> HomeTab.entries.firstOrNull { it.name == name } }
            ?: HomeTab.GALLERY
        val loginName = prefs.loginName
        val effectiveTab = if (tab == HomeTab.FAV && loginName == null) HomeTab.GALLERY else tab
        // 每 tab feed 身份：旧 per-tab key 优先；更旧的单 feed key
        // 归当时 tab，另一 tab 根 feed
        fun legacyQuery(prefix: String, owner: HomeTab, root: FeedQuery): FeedQuery {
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
            legacyQuery("gallery_feed", HomeTab.GALLERY, galleryQuery(sort, filter))
        }
        val favInitial = if (loginName == null) {
            favQuery("")
        } else {
            legacyQuery("fav_feed", HomeTab.FAV, favQuery(loginName))
        }
        legacyTabName = effectiveTab.name
        legacySettingsOpen = handle.get<Boolean>(KEY_SETTINGS_OPEN) ?: false
        legacySearchPanelOpen = handle.get<Boolean>(KEY_SEARCH_PANEL_OPEN) ?: false
        legacyViewerOpen = handle.get<Boolean>(KEY_VIEWER_OPEN) ?: false
        val defaults = AppUiState(
            searchInput = handle.get<String>(KEY_SEARCH_INPUT) ?: "",
            searchTags = handle.get<ArrayList<String>>(KEY_SEARCH_TAGS)?.toList() ?: emptyList(),
            filter = filter,
            sort = sort,
            gallerySearchTags = handle.get<ArrayList<String>>(KEY_GALLERY_SEARCH_TAGS)?.toList(),
            favSearchTags = handle.get<ArrayList<String>>(KEY_FAV_SEARCH_TAGS)?.toList(),
            galleryFeedTagsQuery = galleryInitial.tagsQuery,
            galleryFeedTitle = galleryInitial.title,
            galleryFeedIsSearch = galleryInitial.isSearch,
            favFeedTagsQuery = favInitial.tagsQuery,
            favFeedTitle = favInitial.title,
            favFeedIsSearch = favInitial.isSearch,
            viewerIndex = handle.get<Int>(KEY_VIEWER_INDEX) ?: 0,
            viewerPostId = handle.get<Long>(KEY_VIEWER_POST_ID),
            loginName = loginName,
            autoUpdate = prefs.autoUpdate,
            // 黑名单真相在 Room，init 里 observe 填充（首帧为空，声明）
            blacklistTags = emptySet(),
        )
        // 旧 raw key 与旧每 feed 滚动 key 迁移后删除，不再随 Bundle 保存
        for (key in handle.keys().toList()) {
            if (key.startsWith("scroll:") || key in LEGACY_KEYS) {
                handle.remove<Any>(key)
            }
        }
        return defaults
    }

    /** 从 saveable 委托组装初始状态，并做账号一致性修正后回写委托。 */
    private fun restoreState(): AppUiState {
        val filter = FeedFilter.decode(savedFilter)
        val sort = GallerySort.fromName(savedSort) ?: GallerySort.LATEST
        val tab = HomeTab.entries.firstOrNull { it.name == savedTab } ?: HomeTab.GALLERY
        val loginName = prefs.loginName
        // 收藏页恢复但已退出登录：回图库根，不停在无账号的收藏流
        val effectiveTab = if (tab == HomeTab.FAV && loginName == null) HomeTab.GALLERY else tab
        val galleryInitial = if (effectiveTab != tab) {
            galleryQuery(sort, filter)
        } else {
            FeedQuery(savedGalleryFeedQuery, savedGalleryFeedTitle, savedGalleryFeedIsSearch)
        }
        val favInitial = if (loginName == null) {
            favQuery("")
        } else {
            FeedQuery(savedFavFeedQuery, savedFavFeedTitle, savedFavFeedIsSearch)
        }
        val restored = AppUiState(
            favSection = FavSection.entries.firstOrNull { it.name == savedFavSection }
                ?: FavSection.POSTS,
            searchInput = savedSearchInput,
            searchField = TextFieldValue(savedSearchInput),
            searchTags = savedSearchTags.toList(),
            filter = filter,
            sort = sort,
            gallerySearchTags = savedGallerySearchTags?.toList(),
            favSearchTags = savedFavSearchTags?.toList(),
            galleryFeedTagsQuery = galleryInitial.tagsQuery,
            galleryFeedTitle = galleryInitial.title,
            galleryFeedIsSearch = galleryInitial.isSearch,
            favFeedTagsQuery = favInitial.tagsQuery,
            favFeedTitle = favInitial.title,
            favFeedIsSearch = favInitial.isSearch,
            viewerIndex = savedViewerIndex,
            viewerPostId = savedViewerPostId,
            loginName = loginName,
            autoUpdate = prefs.autoUpdate,
            blacklistTags = emptySet(),
        )
        // 修正（feed 身份）同步回委托，下次恢复直接是修正后值
        syncSaved(restored)
        initialNavigation = LegacyNavigationSnapshot(
            tab = effectiveTab,
            settingsOpen = savedSettingsOpen,
            searchPanelOpen = savedSearchPanelOpen,
            viewerOpen = savedViewerOpen,
            galleryFeedIsSearch = galleryInitial.isSearch,
            favFeedIsSearch = favInitial.isSearch,
        )
        return restored
    }

    private val stateLock = Any()

    /**
     * 单向状态更新：transform 只执行一次（锁内读-改-写，不走
     * StateFlow.update 的 CAS 重跑），变化字段同步进 saveable 委托。
     * 调用方 transform 必须是纯函数（现状全部是 copy）。
     */
    fun update(transform: (AppUiState) -> AppUiState) {
        synchronized(stateLock) {
            val current = _uiState.value
            val next = transform(current)
            if (next != current) {
                _uiState.value = next
                syncSaved(next)
            }
        }
    }

    /** 只把与委托现值不同的持久字段赋值进委托（赋值即登记保存）。 */
    private fun syncSaved(state: AppUiState) {
        if (savedSearchInput != state.searchInput) savedSearchInput = state.searchInput
        if (savedSearchTags != state.searchTags) savedSearchTags = ArrayList(state.searchTags)
        val filterEncoded = state.filter.encode()
        if (savedFilter != filterEncoded) savedFilter = filterEncoded
        if (savedSort != state.sort.name) savedSort = state.sort.name
        if (savedFavSection != state.favSection.name) savedFavSection = state.favSection.name
        if (savedGallerySearchTags != state.gallerySearchTags) {
            savedGallerySearchTags = state.gallerySearchTags?.let { ArrayList(it) }
        }
        if (savedFavSearchTags != state.favSearchTags) {
            savedFavSearchTags = state.favSearchTags?.let { ArrayList(it) }
        }
        if (savedGalleryFeedQuery != state.galleryFeedTagsQuery) {
            savedGalleryFeedQuery = state.galleryFeedTagsQuery
        }
        if (savedGalleryFeedTitle != state.galleryFeedTitle) {
            savedGalleryFeedTitle = state.galleryFeedTitle
        }
        if (savedGalleryFeedIsSearch != state.galleryFeedIsSearch) {
            savedGalleryFeedIsSearch = state.galleryFeedIsSearch
        }
        if (savedFavFeedQuery != state.favFeedTagsQuery) savedFavFeedQuery = state.favFeedTagsQuery
        if (savedFavFeedTitle != state.favFeedTitle) savedFavFeedTitle = state.favFeedTitle
        if (savedFavFeedIsSearch != state.favFeedIsSearch) {
            savedFavFeedIsSearch = state.favFeedIsSearch
        }
        if (savedViewerIndex != state.viewerIndex) savedViewerIndex = state.viewerIndex
        if (savedViewerPostId != state.viewerPostId) savedViewerPostId = state.viewerPostId
    }

    /**
     * 切某 tab 的 feed（搜索/分组/排序/筛选）：只换该 tab 当前场景，
     * 另一 tab 与图库各排序场景原样保留；滚动位置按 feed key 独立
     * 保存/恢复。目标场景流 load 同一查询时 FeedPager 去重不重发，
     * 已加载页原样保留（切回排序/退出搜索回根都是这条路径）；
     * 查询变化（改筛选/新搜索/账号变化）才换内层流。
     */
    fun loadFeed(query: FeedQuery, owner: HomeTab) {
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

    /**
     * 图库左右滑时预载目标排序流（当前筛选条件）：只 load 该排序
     * 的保留流，不改当前 feed 身份——滑到一半退回不算切排序，
     * 身份/排序状态等停稳后 applySort 才切。同一查询 FeedPager
     * 去重不重发；筛选变了查询串变化，滑到时换新条件流。
     */
    fun ensureGallerySortLoaded(sortEntry: GallerySort) {
        gallerySortFeeds.getValue(sortEntry)
            .load(galleryQuery(sortEntry, _uiState.value.filter))
    }

    fun feedScrollKey(tab: HomeTab, state: AppUiState = _uiState.value): String =
        feedScrollKey(tab, state.feedQueryFor(tab))

    fun scrollFeedToTop(key: String, animate: Boolean = false) {
        FlickerProbe.retap("回顶请求发出 key=$key animate=$animate")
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

    suspend fun onLogin(name: String, key: String) {
        prefs.setLogin(name, key)
        // 收藏场景重置到新账号根并预载；图库场景保留、换账号 cacheKey 重拉
        val favRoot = favQuery(name)
        update {
            it.copy(
                loginName = name,
                syncFailed = false,
                favStates = emptyMap(),
                loginVerifying = false,
                loginError = null,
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
            repository.importLegacy(appContext)
            syncNow()
        }
    }

    fun onLogout() {
        viewModelScope.launch { onLogoutInternal() }
    }

    private suspend fun onLogoutInternal() {
        prefs.clearLogin()
        val favRoot = favQuery("")
        update {
            it.copy(
                loginName = null,
                syncFailed = false,
                favStates = emptyMap(),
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

    // ---- 业务操作：事件进、状态出，全部在 viewModelScope 执行，
    // 关查看器/切页/关设置都不取消在途请求，结果提示不丢 ----

    /** 查当前帖收藏状态（登录后查一次缓存进状态；已有值不重查）。 */
    fun loadFavoriteState(postId: Long) {
        if (_uiState.value.loginName == null) return
        if (_uiState.value.favStates.containsKey(postId)) return
        viewModelScope.launch {
            val fav = try {
                repository.isFavorited(postId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            // 完成时若收藏切换已写入更新值，不用旧查询结果覆盖
            if (fav != null && !_uiState.value.favStates.containsKey(postId)) {
                update { it.copy(favStates = it.favStates + (postId to fav)) }
            }
        }
    }

    /** 收藏/取消收藏当前帖（未登录由界面先拦去登录页）。 */
    fun toggleFavorite(postId: Long) {
        if (_uiState.value.loginName == null || _uiState.value.favBusy) return
        val current = _uiState.value.favStates[postId] ?: false
        update { it.copy(favBusy = true) }
        viewModelScope.launch {
            try {
                repository.setFavorite(postId, favorite = !current)
                update {
                    it.copy(
                        favStates = it.favStates + (postId to !current),
                        favHaptic = if (!current) FavHaptic.CONFIRM else FavHaptic.TICK,
                    )
                }
                showToast(if (!current) "已收藏" else "已取消收藏")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                update { it.copy(favHaptic = FavHaptic.REJECT) }
                showToast("收藏操作失败：${e.message ?: e.javaClass.simpleName}")
            } finally {
                update { it.copy(favBusy = false) }
            }
        }
    }

    fun consumeFavHaptic() {
        if (_uiState.value.favHaptic != null) update { it.copy(favHaptic = null) }
    }

    /** 下载原图：WorkManager unique work 本体 + 等本次结果提示，关查看器不丢提示。 */
    fun downloadOriginal(post: Post) {
        viewModelScope.launch {
            try {
                val id = DownloadWork.startOriginal(appContext, post)
                showToast(DownloadWork.awaitResult(appContext, id).message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showToast(e.message ?: "下载失败")
            }
        }
    }

    /** 登录：验证在 viewModelScope，关设置页不取消；成功走 onLogin。 */
    fun login(name: String, key: String) {
        if (_uiState.value.loginVerifying) return
        val trimmedName = name.trim()
        val trimmedKey = key.trim()
        if (trimmedName.isEmpty() || trimmedKey.isEmpty()) {
            update { it.copy(loginError = "用户名和 API key 都要填") }
            return
        }
        update { it.copy(loginVerifying = true, loginError = null) }
        viewModelScope.launch {
            try {
                val verifiedName = repository.verifyLogin(trimmedName, trimmedKey)
                onLogin(verifiedName, trimmedKey)
                showToast("已登录：$verifiedName")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                update { it.copy(loginError = e.message ?: e.javaClass.simpleName) }
            } finally {
                update { it.copy(loginVerifying = false) }
            }
        }
    }

    /** 清图片缓存（内存+磁盘+占位登记表），关设置页不取消。 */
    fun clearImageCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val loader = SingletonImageLoader.get(appContext)
                loader.memoryCache?.clear()
                loader.diskCache?.clear()
                // 登记表指向已清的内存条目，同步清掉，不留陈旧占位键
                GridImageCacheKeys.clear()
            }
            showToast("图片缓存已清除")
        }
    }

    /** 详情里把帖加入/移出收藏分组。 */
    fun toggleGroupPost(group: FavoriteGroup, postId: Long, joined: Boolean) {
        val owner = _uiState.value.loginName ?: return
        viewModelScope.launch {
            repository.toggleGroupPost(owner, group.id, postId, joined)
                .onSuccess {
                    showToast(
                        if (joined) "已移出分组「${group.name}」"
                        else "已加入分组「${group.name}」",
                    )
                }
                .onFailure {
                    showToast("操作失败：${it.message ?: it.javaClass.simpleName}")
                }
        }
    }

    /** 详情里新建分组并加入当前帖；成功信号供界面清输入框。 */
    fun createGroupAndAdd(name: String, postId: Long) {
        val owner = _uiState.value.loginName ?: return
        viewModelScope.launch {
            repository.createGroupAndAdd(owner, name, postId)
                .onSuccess {
                    update { it.copy(groupCreatedPostId = postId) }
                    showToast("已新建分组「$name」并加入")
                }
                .onFailure {
                    showToast("新建失败：${it.message ?: it.javaClass.simpleName}")
                }
        }
    }

    fun consumeGroupCreated(postId: Long) {
        if (_uiState.value.groupCreatedPostId == postId) {
            update { it.copy(groupCreatedPostId = null) }
        }
    }

    /** 收藏页分组改名；成功信号供界面退出改名态。 */
    fun renameGroup(groupId: Long, name: String) {
        val owner = _uiState.value.loginName ?: return
        viewModelScope.launch {
            repository.renameGroup(owner, groupId, name)
                .onSuccess {
                    update { it.copy(groupRenamedId = groupId) }
                    showToast("已改名")
                }
                .onFailure {
                    showToast("改名失败：${it.message ?: it.javaClass.simpleName}")
                }
        }
    }

    fun consumeGroupRenamed(groupId: Long) {
        if (_uiState.value.groupRenamedId == groupId) {
            update { it.copy(groupRenamedId = null) }
        }
    }

    /** 收藏页删除分组。 */
    fun deleteGroup(group: FavoriteGroup) {
        val owner = _uiState.value.loginName ?: return
        viewModelScope.launch {
            repository.deleteGroup(owner, group.id)
                .onSuccess { showToast("已删除分组「${group.name}」") }
                .onFailure {
                    showToast("删除失败：${it.message ?: it.javaClass.simpleName}")
                }
        }
    }

    /** 发评论；成功信号供界面清草稿并刷新列表。 */
    fun postComment(postId: Long, text: String) {
        viewModelScope.launch {
            try {
                repository.postComment(postId, text)
                update { it.copy(commentSentPostId = postId) }
                showToast("评论已发送")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showToast("发送失败：${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    fun consumeCommentSent(postId: Long) {
        if (_uiState.value.commentSentPostId == postId) {
            update { it.copy(commentSentPostId = null) }
        }
    }

    /** 以图搜图：结果进状态，关详情再开还在。 */
    fun loadSimilar(postId: Long) {
        if (_uiState.value.loginName == null) {
            showToast("登录后可使用以图搜图")
            return
        }
        if (_uiState.value.similarLoadingPostId == postId) return
        update { it.copy(similarLoadingPostId = postId) }
        viewModelScope.launch {
            try {
                val results = repository.similarPosts(postId)
                update { it.copy(similarResults = it.similarResults + (postId to results)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showToast("查询失败：${e.message ?: e.javaClass.simpleName}")
            } finally {
                if (_uiState.value.similarLoadingPostId == postId) {
                    update { it.copy(similarLoadingPostId = null) }
                }
            }
        }
    }

    companion object {
        // 旧版 raw 保存 key（compare-187 及以前）：只在
        // computeSavedDefaults 迁移读，读完删除；新保存走 ui_ 委托 key
        private const val KEY_TAB = "tab"
        private const val KEY_SETTINGS_OPEN = "settings_open"
        private const val KEY_SEARCH_PANEL_OPEN = "search_panel_open"
        private const val KEY_SEARCH_INPUT = "search_input"
        private const val KEY_SEARCH_TAGS = "search_tags"
        private const val KEY_FILTER = "filter"
        private const val KEY_SORT = "sort"
        private const val KEY_GALLERY_SEARCH_TAGS = "gallery_search_tags"
        private const val KEY_FAV_SEARCH_TAGS = "fav_search_tags"
        private const val KEY_GALLERY_FEED_QUERY = "gallery_feed_query"
        private const val KEY_GALLERY_FEED_TITLE = "gallery_feed_title"
        private const val KEY_GALLERY_FEED_IS_SEARCH = "gallery_feed_is_search"
        private const val KEY_FAV_FEED_QUERY = "fav_feed_query"
        private const val KEY_FAV_FEED_TITLE = "fav_feed_title"
        private const val KEY_FAV_FEED_IS_SEARCH = "fav_feed_is_search"
        private const val KEY_FEED_QUERY = "feed_query"
        private const val KEY_FEED_TITLE = "feed_title"
        private const val KEY_FEED_IS_SEARCH = "feed_is_search"
        private const val KEY_VIEWER_OPEN = "viewer_open"
        private const val KEY_VIEWER_INDEX = "viewer_index"
        private const val KEY_VIEWER_POST_ID = "viewer_post_id"
        private val LEGACY_KEYS = setOf(
            KEY_TAB, KEY_SETTINGS_OPEN, KEY_SEARCH_PANEL_OPEN, KEY_SEARCH_INPUT,
            KEY_SEARCH_TAGS, KEY_FILTER, KEY_SORT, KEY_GALLERY_SEARCH_TAGS,
            KEY_FAV_SEARCH_TAGS, KEY_GALLERY_FEED_QUERY, KEY_GALLERY_FEED_TITLE,
            KEY_GALLERY_FEED_IS_SEARCH, KEY_FAV_FEED_QUERY, KEY_FAV_FEED_TITLE,
            KEY_FAV_FEED_IS_SEARCH, KEY_FEED_QUERY, KEY_FEED_TITLE,
            KEY_FEED_IS_SEARCH, KEY_VIEWER_OPEN, KEY_VIEWER_INDEX,
            KEY_VIEWER_POST_ID,
        )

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

fun AppUiState.feedQueryFor(tab: HomeTab): FeedQuery =
    if (tab == HomeTab.FAV) favFeedQuery() else galleryFeedQuery()

/**
 * 滚动状态 key 带页面身份：根页与搜索页是同栈两个 NavEntry，
 * 转场期间同屏组合，同一查询（如根页筛选 rating:g 与搜索
 * rating:g）若共用「tab+查询串」key，两个 SaveableStateProvider
 * 同 key 同屏直接崩溃。根/搜索分开后同查询各记各的位置。
 */
fun feedScrollKey(tab: HomeTab, query: FeedQuery): String =
    "${if (query.isSearch) "SEARCH" else "ROOT"}\n${tab.name}\n${query.tagsQuery}"
