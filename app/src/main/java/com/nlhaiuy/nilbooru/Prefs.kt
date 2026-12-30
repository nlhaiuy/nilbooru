package com.nlhaiuy.nilbooru

import android.content.Context

/** 应用私有存储：登录信息。API key 只存本机，不进日志。 */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("nilbooru", Context.MODE_PRIVATE)

    var loginName: String?
        get() = sp.getString(KEY_LOGIN, null)
        set(value) {
            sp.edit().putString(KEY_LOGIN, value).apply()
        }

    var apiKey: String?
        get() = sp.getString(KEY_API_KEY, null)
        set(value) {
            sp.edit().putString(KEY_API_KEY, value).apply()
        }


    /** 启动时自动检查更新（默认开，设置页开关）。 */
    var autoUpdate: Boolean
        get() = sp.getBoolean(KEY_AUTO_UPDATE, true)
        set(value) {
            sp.edit().putBoolean(KEY_AUTO_UPDATE, value).apply()
        }

    /** 视频静音偏好（默认静音，跨视频记住）。 */
    var videoMuted: Boolean
        get() = sp.getBoolean(KEY_VIDEO_MUTED, true)
        set(value) {
            sp.edit().putBoolean(KEY_VIDEO_MUTED, value).apply()
        }

    /** 本机黑名单标签（列表过滤，不依赖账号）。 */
    var blacklistTags: Set<String>
        get() = sp.getString(KEY_BLACKLIST, "")!!.split("\n").filter { it.isNotBlank() }.toSet()
        set(value) { sp.edit().putString(KEY_BLACKLIST, value.joinToString("\n")).apply() }

    /** 本机保存的搜索（每条为标签串）。 */
    var savedSearches: List<String>
        get() = sp.getString(KEY_SAVED_SEARCHES, "")!!.split("\n").filter { it.isNotBlank() }
        set(value) { sp.edit().putString(KEY_SAVED_SEARCHES, value.joinToString("\n")).apply() }

    /** 保存的搜索上次看到的最新帖 id（看更新用）。 */
    var savedSearchSeen: Map<String, Long>
        get() = sp.getString(KEY_SAVED_SEEN, "")!!.split("\n")
            .mapNotNull { line ->
                val parts = line.split("\t")
                if (parts.size == 2) parts[0] to (parts[1].toLongOrNull() ?: return@mapNotNull null)
                else null
            }.toMap()
        set(value) {
            sp.edit().putString(
                KEY_SAVED_SEEN,
                value.entries.joinToString("\n") { "${it.key}\t${it.value}" },
            ).apply()
        }

    /** 图库/搜索筛选状态（FeedFilter.encode 串，重启保留）。 */
    var feedFilter: String?
        get() = sp.getString(KEY_FEED_FILTER, null)
        set(value) { sp.edit().putString(KEY_FEED_FILTER, value).apply() }

    /** 顶栏排序（GallerySort 名，重启保留）。 */
    var gallerySort: String?
        get() = sp.getString(KEY_GALLERY_SORT, null)
        set(value) { sp.edit().putString(KEY_GALLERY_SORT, value).apply() }

    fun clearLogin() {
        sp.edit().remove(KEY_LOGIN).remove(KEY_API_KEY).apply()
    }

    init {
        // 旧「查看器画质」设置已删除（清晰度改为固定分工），清掉残留键
        if (sp.contains(KEY_QUALITY_SAMPLE)) {
            sp.edit().remove(KEY_QUALITY_SAMPLE).apply()
        }
    }

    private companion object {
        const val KEY_LOGIN = "login_name"
        const val KEY_API_KEY = "api_key"
        const val KEY_QUALITY_SAMPLE = "viewer_quality_sample"
        const val KEY_AUTO_UPDATE = "auto_update"
        const val KEY_VIDEO_MUTED = "video_muted"
        const val KEY_BLACKLIST = "blacklist_tags"
        const val KEY_SAVED_SEARCHES = "saved_searches"
        const val KEY_SAVED_SEEN = "saved_search_seen"
        const val KEY_FEED_FILTER = "feed_filter"
        const val KEY_GALLERY_SORT = "gallery_sort"
    }
}
