package com.nlhaiuy.nilbooru

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import kotlinx.serialization.Serializable

/**
 * Navigation 3 目的地 key（官方接法：@Serializable + NavKey，
 * rememberNavBackStack 靠它跨配置变更/进程回收保存回退栈）。
 * 界面不变、返回落点逐条对照旧布尔状态机：
 * - 图库/收藏/设置三条顶层栈各自保留（官方 multiple back stacks
 *   recipe 的 NavigationState 形态）；设置栈叠在当前内容 tab 栈
 *   之上显示，设置根返回落回原 tab（不是 recipe 的 exit-through-home，
 *   声明差异：旧行为设置返回落底层 tab，收藏根返回退出 app）。
 * - 标签搜索/分组/保存的搜索 = 内容栈上一个 FeedSearch entry，
 *   返回 pop 回根（收藏内落在原分段页）；新搜索覆盖同一 entry，
 *   不叠栈（旧行为返回不回上一搜索）。
 * - 查看器/搜索面板 = 内容栈 entry；黑名单/日志 = 设置栈 entry，
 *   切 tab 再回设置仍在子页（旧 rememberSaveable 恢复语义）。
 */
@Serializable
sealed interface AppNavKey : NavKey

@Serializable
data object GalleryRootKey : AppNavKey

@Serializable
data object FavoritesRootKey : AppNavKey

@Serializable
data object SettingsRootKey : AppNavKey

/** 标签搜索/分组/保存的搜索单 feed 页（feed 身份在 AppViewModel）。 */
@Serializable
data object FeedSearchKey : AppNavKey

@Serializable
data class ViewerKey(val initialIndex: Int, val postId: Long?) : AppNavKey

@Serializable
data object SearchPanelKey : AppNavKey

@Serializable
data object BlacklistKey : AppNavKey

@Serializable
data class LogKey(val kind: String) : AppNavKey

/** 顶层栈标识：图库/收藏是内容 tab，设置叠在其上。 */
enum class TopLevel { GALLERY, FAV, SETTINGS }

/**
 * 导航状态（官方 multiple back stacks recipe 的 NavigationState
 * 适配）：三条回退栈 + 当前顶层 + 当前内容 tab。
 * 本类不改自己的状态，修改走 MainActivity 的导航事件函数。
 */
class AppNavigationState(
    val galleryStack: NavBackStack<AppNavKey>,
    val favStack: NavBackStack<AppNavKey>,
    val settingsStack: NavBackStack<AppNavKey>,
    topLevelState: MutableState<TopLevel>,
    contentTabState: MutableState<HomeTab>,
) {
    var topLevel: TopLevel by topLevelState
    var contentTab: HomeTab by contentTabState

    fun stackFor(tab: HomeTab): NavBackStack<AppNavKey> =
        if (tab == HomeTab.FAV) favStack else galleryStack

    val contentStack: NavBackStack<AppNavKey> get() = stackFor(contentTab)

    val currentStack: NavBackStack<AppNavKey>
        get() = if (topLevel == TopLevel.SETTINGS) settingsStack else contentStack

    val currentKey: AppNavKey? get() = currentStack.lastOrNull()

    /**
     * 参与显示的栈：设置时内容栈在下、设置栈在上（返回预览落回
     * 原 tab 场景）；图库/收藏只显示当前栈（根返回退出 app，
     * 不做 exit-through-home，声明差异）。
     */
    val stacksInUse: List<NavBackStack<AppNavKey>>
        get() = if (topLevel == TopLevel.SETTINGS) {
            listOf(contentStack, settingsStack)
        } else {
            listOf(contentStack)
        }

    /**
     * 转成带 SaveableStateHolder 装饰的 entries（官方 recipe 的
     * toEntries）：每条栈一个 decorator，entry 的 rememberSaveable
     * 状态（设置输入、查看器详情/全屏、黑名单输入等）切 tab/
     * 配置变更/进程回收保留。
     */
    @Composable
    fun toEntries(
        entryProvider: (AppNavKey) -> NavEntry<AppNavKey>,
    ): List<NavEntry<AppNavKey>> {
        val galleryEntries = rememberDecoratedNavEntries(
            backStack = galleryStack,
            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
            entryProvider = entryProvider,
        )
        val favEntries = rememberDecoratedNavEntries(
            backStack = favStack,
            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
            entryProvider = entryProvider,
        )
        val settingsEntries = rememberDecoratedNavEntries(
            backStack = settingsStack,
            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
            entryProvider = entryProvider,
        )
        val byStack = mapOf(
            galleryStack to galleryEntries,
            favStack to favEntries,
            settingsStack to settingsEntries,
        )
        return stacksInUse.flatMap { byStack.getValue(it) }
    }
}

/**
 * 创建导航状态：三条栈 rememberNavBackStack 保存/恢复；
 * 首次升级无保存值时用旧布尔快照播种（有保存值时种子被忽略）。
 */
@Composable
fun rememberAppNavigationState(legacy: LegacyNavigationSnapshot): AppNavigationState {
    fun contentSeed(tab: HomeTab): Array<AppNavKey> {
        val keys = mutableListOf<AppNavKey>(
            if (tab == HomeTab.FAV) FavoritesRootKey else GalleryRootKey,
        )
        val feedIsSearch = if (tab == HomeTab.FAV) {
            legacy.favFeedIsSearch
        } else {
            legacy.galleryFeedIsSearch
        }
        if (feedIsSearch) keys += FeedSearchKey
        if (legacy.tab == tab && legacy.searchPanelOpen) keys += SearchPanelKey
        if (legacy.tab == tab && legacy.viewerOpen) {
            keys += ViewerKey(initialIndex = 0, postId = null)
        }
        return keys.toTypedArray()
    }
    val galleryStack = rememberNavBackStack(*contentSeed(HomeTab.GALLERY))
    val favStack = rememberNavBackStack(*contentSeed(HomeTab.FAV))
    val settingsStack = rememberNavBackStack<AppNavKey>(SettingsRootKey)
    val topLevelState = rememberSaveable {
        mutableStateOf(
            if (legacy.settingsOpen) {
                TopLevel.SETTINGS
            } else if (legacy.tab == HomeTab.FAV) {
                TopLevel.FAV
            } else {
                TopLevel.GALLERY
            },
        )
    }
    val contentTabState = rememberSaveable { mutableStateOf(legacy.tab) }
    return remember(galleryStack, favStack, settingsStack) {
        AppNavigationState(
            galleryStack = galleryStack,
            favStack = favStack,
            settingsStack = settingsStack,
            topLevelState = topLevelState,
            contentTabState = contentTabState,
        )
    }
}
