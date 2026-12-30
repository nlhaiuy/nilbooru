package com.nlhaiuy.nilbooru

import java.io.IOException
import java.time.LocalDate
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject

const val DANBOORU_BASE = "https://danbooru.donmai.us"
const val USER_AGENT = "nilbooru/0.2 (Android; Danbooru client)"

data class Variant(val type: String, val url: String, val width: Int, val height: Int)

data class Post(
    val id: Long,
    val rating: String,
    val score: Int,
    val favCount: Int,
    val width: Int,
    val height: Int,
    val fileExt: String,
    val fileSize: Long,
    val previewUrl: String?,
    val largeUrl: String?,
    val fileUrl: String?,
    val source: String?,
    val createdAt: String,
    val parentId: Long?,
    val hasChildren: Boolean,
    val isDeleted: Boolean,
    val isBanned: Boolean,
    val artistTags: List<String>,
    val copyrightTags: List<String>,
    val characterTags: List<String>,
    val generalTags: List<String>,
    val metaTags: List<String>,
    val variants: List<Variant>,
    val poolIds: List<Long> = emptyList(),
) {
    val aspect: Float get() = if (width > 0 && height > 0) width.toFloat() / height else 1f
    val isVideo: Boolean get() = fileExt == "mp4" || fileExt == "webm"
    val isGif: Boolean get() = fileExt == "gif"
    val isUgoira: Boolean get() = fileExt == "zip"
    val pageUrl: String get() = "$DANBOORU_BASE/posts/$id"

    fun variantUrl(type: String): String? =
        variants.firstOrNull { it.type == type }?.url?.takeIf { it.isNotBlank() }

    /**
     * 瀑布流：sample 优先（林原分工）。无 sample（原图宽≤850 或视频）依次退
     * 720/360/180/preview。视频/GIF/ugoira 网格静态图同此链。
     * Coil 按格子布局尺寸下采样解码，不按 sample 原尺寸吃内存。
     */
    val gridUrl: String?
        get() = variantUrl("sample") ?: variantUrl("720x720") ?: variantUrl("360x360")
            ?: variantUrl("180x180") ?: previewUrl

    /** 查看器占位与网格同一张图（sample，同缓存键），共享转场不断。 */
    val placeholderUrl: String? get() = gridUrl

    /**
     * 查看器静态图默认档：sample；无 sample 退 original（小图本身即原图）。
     */
    val viewerUrl: String?
        get() = variantUrl("sample") ?: originalUrl

    val originalUrl: String? get() = variantUrl("original") ?: fileUrl
}

private fun JSONObject.optStringOrNull(key: String): String? {
    // 只接受真正的字符串：嵌套对象/数组用 optString 会被转成 JSON 文本冒充名字
    return (opt(key) as? String)?.takeIf { it.isNotBlank() }
}

private fun splitTags(value: String?): List<String> =
    value?.split(' ')?.filter { it.isNotBlank() } ?: emptyList()

fun parsePost(json: JSONObject): Post {
    val variants = mutableListOf<Variant>()
    val mediaAsset = if (json.has("media_asset") && !json.isNull("media_asset")) {
        json.optJSONObject("media_asset")
    } else {
        null
    }
    val variantArray = mediaAsset?.optJSONArray("variants")
    if (variantArray != null) {
        for (i in 0 until variantArray.length()) {
            val v = variantArray.optJSONObject(i) ?: continue
            val url = v.optStringOrNull("url") ?: continue
            variants.add(
                Variant(
                    type = v.optString("type"),
                    url = url,
                    width = v.optInt("width"),
                    height = v.optInt("height"),
                ),
            )
        }
    }
    return Post(
        id = json.optLong("id"),
        rating = json.optString("rating"),
        score = json.optInt("score"),
        favCount = json.optInt("fav_count"),
        width = json.optInt("image_width"),
        height = json.optInt("image_height"),
        fileExt = json.optString("file_ext").lowercase(),
        fileSize = json.optLong("file_size"),
        previewUrl = json.optStringOrNull("preview_file_url"),
        largeUrl = json.optStringOrNull("large_file_url"),
        fileUrl = json.optStringOrNull("file_url"),
        source = json.optStringOrNull("source"),
        createdAt = json.optString("created_at"),
        parentId = if (json.has("parent_id") && !json.isNull("parent_id")) {
            json.optLong("parent_id")
        } else {
            null
        },
        hasChildren = json.optBoolean("has_children"),
        isDeleted = json.optBoolean("is_deleted"),
        isBanned = json.optBoolean("is_banned"),
        artistTags = splitTags(json.optStringOrNull("tag_string_artist")),
        copyrightTags = splitTags(json.optStringOrNull("tag_string_copyright")),
        characterTags = splitTags(json.optStringOrNull("tag_string_character")),
        generalTags = splitTags(json.optStringOrNull("tag_string_general")),
        metaTags = splitTags(json.optStringOrNull("tag_string_meta")),
        variants = variants,
        // pool_string 形如 "pool:123 pool:456"，取其中的图集 id
        poolIds = Regex("\\d+").findAll(json.optString("pool_string"))
            .map { it.value.toLong() }.distinct().toList(),
    )
}

fun parsePosts(body: String): List<Post> {
    val array = JSONArray(body)
    return (0 until array.length()).mapNotNull { i ->
        array.optJSONObject(i)?.let { parsePost(it) }
    }
}

data class TagSuggestion(
    val value: String,
    val label: String,
    val category: Int,
    val postCount: Int,
    val zh: String? = null,
)

/**
 * 补全插入转义：Danbooru 自动补全不会给引号开头的名称加引号，
 * pool:"foo"_bar 会被查询解析拆成 pool foo 和标签 _bar。
 * pool:/favgroup:/search: 的名称含引号或空白时整体加引号并转义，
 * 写成 pool:"\"foo\"_bar"。已正确加引号的不动。
 */
fun escapeMetatagValue(value: String): String {
    val match = Regex("^(-)?(pool|favgroup|search):(.+)$").matchEntire(value) ?: return value
    val name = match.groupValues[3]
    if (!name.contains('"') && !name.contains(' ')) return value
    val properlyQuoted = name.length >= 2 && name.first() == '"' && name.last() == '"' &&
        !Regex("(?<!\\\\)\"").containsMatchIn(name.substring(1, name.length - 1))
    if (properlyQuoted) return value
    val escaped = name.replace("\\", "\\\\").replace("\"", "\\\"")
    return "${match.groupValues[1]}${match.groupValues[2]}:\"$escaped\""
}

/** 按空白拆搜索串，引号内的空白不拆（pool:"foo bar" 是一个词）。 */
fun splitSearchQuery(query: String): List<String> {
    val parts = mutableListOf<String>()
    val current = StringBuilder()
    var inQuote = false
    var i = 0
    while (i < query.length) {
        val c = query[i]
        when {
            c == '\\' && i + 1 < query.length -> {
                current.append(c).append(query[i + 1]); i += 2
            }
            c == '"' -> {
                inQuote = !inQuote; current.append(c); i++
            }
            c.isWhitespace() && !inQuote -> {
                if (current.isNotEmpty()) { parts.add(current.toString()); current.clear() }
                i++
            }
            else -> { current.append(c); i++ }
        }
    }
    if (current.isNotEmpty()) parts.add(current.toString())
    return parts
}

fun parseAutocomplete(body: String): List<TagSuggestion> {
    val array = JSONArray(body)
    return (0 until array.length()).mapNotNull { i ->
        val item = array.optJSONObject(i) ?: return@mapNotNull null
        val value = item.optStringOrNull("value")?.let { escapeMetatagValue(it) }
            ?: return@mapNotNull null
        TagSuggestion(
            value = value,
            label = item.optString("label", value),
            category = item.optInt("category"),
            postCount = item.optInt("post_count"),
        )
    }
}

/** Danbooru 标签分类：0 general / 1 artist / 3 copyright / 4 character / 5 meta。 */
fun tagCategoryName(category: Int): String = when (category) {
    1 -> "画师"
    3 -> "作品"
    4 -> "角色"
    5 -> "元标签"
    else -> "普通"
}

enum class RatingFilter(val label: String, val tag: String?) {
    ALL("全部", null),
    G("一般", "rating:g"),
    S("敏感", "rating:s"),
    Q("可疑", "rating:q"),
    E("露骨", "rating:e"),
}

/** 顶栏排序（图库与标签搜索共用，收藏页不生效）：最新为默认序，不拼 order:。 */
enum class GallerySort(val label: String, val tag: String?) {
    LATEST("最新", null),
    HOT("热门", "order:rank"),
    SCORE("高分", "order:score"),
    FAVCOUNT("收藏", "order:favcount");

    companion object {
        fun fromName(name: String?): GallerySort =
            entries.firstOrNull { it.name == name } ?: LATEST
    }
}

enum class TypeFilter(val label: String, val tags: List<String>) {
    ALL("全部", emptyList()),
    IMAGE("图片", listOf("-filetype:mp4", "-filetype:webm", "-filetype:gif", "-filetype:zip")),
    VIDEO("视频", listOf("filetype:mp4,webm")),
    GIF("GIF", listOf("filetype:gif")),
}

enum class DateFilter(val label: String, val days: Int?) {
    ALL("不限", null),
    TODAY("今天", 1),
    WEEK("本周", 7),
    MONTH("本月", 30),
}

/** 分辨率下限按总像素（mpixels）算，横竖图一视同仁，不滤掉竖图。 */
enum class ResolutionFilter(val label: String, val mpixels: String?) {
    ALL("不限", null),
    P720("720p", "0.9"),
    P1080("1080p", "2.1"),
    P1440("2K", "3.7"),
    P2160("4K", "8.3"),
}

/** 分数/收藏数下限档位（0 = 不限）。 */
val MIN_COUNT_PRESETS = listOf(0, 10, 50, 100, 500)

/**
 * 图库/搜索共用的一份筛选状态（收藏页不生效）。
 * 全部拼成 Danbooru metatag 进查询串；与用户手写 metatag 冲突时筛选为准，
 * 被覆盖的手写项在 buildSearchTags 里剔除，不拼出两个 order:/rating:。
 */
data class FeedFilter(
    val rating: RatingFilter = RatingFilter.ALL,
    val type: TypeFilter = TypeFilter.ALL,
    val minScore: Int = 0,
    val minFav: Int = 0,
    val date: DateFilter = DateFilter.ALL,
    val resolution: ResolutionFilter = ResolutionFilter.ALL,
) {
    val isDefault: Boolean get() = this == FeedFilter()

    /** 非默认项数，顶栏筛选按钮角标用。 */
    val activeCount: Int
        get() = listOf(
            rating != RatingFilter.ALL,
            type != TypeFilter.ALL,
            minScore > 0,
            minFav > 0,
            date != DateFilter.ALL,
            resolution != ResolutionFilter.ALL,
        ).count { it }

    fun metatags(today: LocalDate = LocalDate.now()): List<String> = buildList {
        rating.tag?.let { add(it) }
        addAll(type.tags)
        if (minScore > 0) add("score:>=$minScore")
        if (minFav > 0) add("favcount:>=$minFav")
        date.days?.let { days ->
            add("date:${today.minusDays(days - 1L)}..$today")
        }
        resolution.mpixels?.let { add("mpixels:>=$it") }
    }

    /** 本筛选覆盖哪些手写 metatag 前缀（冲突时剔除手写的）。 */
    fun overriddenPrefixes(): List<String> = buildList {
        if (rating != RatingFilter.ALL) add("rating:")
        if (type != TypeFilter.ALL) add("filetype:")
        if (minScore > 0) add("score:")
        if (minFav > 0) add("favcount:")
        if (date != DateFilter.ALL) add("date:")
        if (resolution != ResolutionFilter.ALL) {
            add("mpixels:")
            add("width:")
            add("height:")
        }
    }

    fun encode(): String =
        listOf(rating.name, type.name, minScore, minFav, date.name, resolution.name)
            .joinToString(",")

    companion object {
        fun decode(raw: String?): FeedFilter {
            val parts = raw?.split(",") ?: return FeedFilter()
            // 旧版 7 段含 sort（已移到顶栏），跳过该段其余照常读，不崩不丢筛选
            val fields = when (parts.size) {
                6 -> parts
                7 -> listOf(parts[0]) + parts.drop(2)
                else -> return FeedFilter()
            }
            fun <T : Enum<T>> pick(values: Array<T>, name: String, fallback: T): T =
                values.firstOrNull { it.name == name } ?: fallback
            return FeedFilter(
                rating = pick(RatingFilter.entries.toTypedArray(), fields[0], RatingFilter.ALL),
                type = pick(TypeFilter.entries.toTypedArray(), fields[1], TypeFilter.ALL),
                minScore = fields[2].toIntOrNull()?.takeIf { it in MIN_COUNT_PRESETS } ?: 0,
                minFav = fields[3].toIntOrNull()?.takeIf { it in MIN_COUNT_PRESETS } ?: 0,
                date = pick(DateFilter.entries.toTypedArray(), fields[4], DateFilter.ALL),
                resolution = pick(
                    ResolutionFilter.entries.toTypedArray(), fields[5], ResolutionFilter.ALL,
                ),
            )
        }

        /** 旧版筛选串里的排序段，迁移到顶栏排序用；无旧值返回 null。 */
        fun legacySort(raw: String?): GallerySort? {
            val parts = raw?.split(",") ?: return null
            if (parts.size != 7) return null
            return when (parts[1]) {
                "SCORE" -> GallerySort.SCORE
                "FAVCOUNT" -> GallerySort.FAVCOUNT
                else -> null
            }
        }
    }
}

/** 用户手输的单个标签：空白转下划线（Danbooru 标签用下划线连词）。 */
fun normalizeTagInput(raw: String): String =
    escapeMetatagValue(raw.trim().replace(Regex("\\s+"), "_"))

fun buildSearchTags(
    tags: List<String>,
    filter: FeedFilter,
    sort: GallerySort = GallerySort.LATEST,
): String {
    // 排序以顶栏为准：手写 order: 一律剔除（最新=默认序），不拼两个 order:
    val overridden = filter.overriddenPrefixes() + "order:"
    val kept = tags.filter { tag ->
        tag.isNotBlank() && overridden.none { prefix ->
            tag.removePrefix("-").startsWith(prefix)
        }
    }
    return (kept + filter.metatags() + listOfNotNull(sort.tag)).joinToString(" ")
}

/**
 * /counts/posts.json 响应 {"counts":{"posts":N}}。
 * 计数超时（>1s）时 posts 为 null 且服务端缓存该结果 5 分钟——
 * null 是「未知」，绝不能当 0 张显示或缓存为确定结果。
 */
fun parsePostCount(body: String): Long? {
    val counts = JSONObject(body).optJSONObject("counts") ?: return null
    if (!counts.has("posts") || counts.isNull("posts")) return null
    return counts.optLong("posts")
}

data class RelatedTag(val name: String, val category: Int, val postCount: Int)

/**
 * /related_tag.json 响应。超时时 related_tags 为空数组且被服务端缓存，
 * 空 = 「未知」，不是「没有相关标签」。实际条目形态是
 * [{id, name, post_count, category, ...}, score] 对（真机截图证实）；
 * 兼容 [name, score] 与裸对象 {name, category, post_count}。
 */
fun parseRelatedTags(body: String): List<RelatedTag> {
    // 真实结构（danbooru/danbooru 源码 RelatedTagQuery#serializable_hash +
    // RelatedTagCalculator::RelatedTag#attributes）：
    // {"query":..., "related_tags":[{"tag":{"id":261,"name":"yuri",
    //   "post_count":353827,"category":0,...},"cosine_similarity":...,
    //   "frequency":...}, ...], "wiki_page_tags":[...]}
    val root = runCatching { JSONObject(body) }.getOrNull()
    val array = root?.optJSONArray("related_tags")
        ?: runCatching { JSONArray(body) }.getOrNull()
        ?: return emptyList()

    fun fromTagObject(item: JSONObject): RelatedTag? {
        val name = item.optStringOrNull("name") ?: return null
        return RelatedTag(
            name = name,
            category = item.optInt("category"),
            postCount = item.optInt("post_count"),
        )
    }

    // 对结构变体鲁棒：嵌套 tag 对象、[对象,分数] 对、字符串化的 JSON 对象、裸名字
    fun fromAny(value: Any?): RelatedTag? = when (value) {
        is JSONObject -> value.optJSONObject("tag")?.let { fromTagObject(it) }
            ?: fromTagObject(value)
            ?: fromAny(value.opt("tag"))
        is JSONArray -> (0 until value.length())
            .firstNotNullOfOrNull { fromAny(value.opt(it)) }
        is String -> {
            val trimmed = value.trim()
            when {
                trimmed.isBlank() -> null
                trimmed.startsWith("{") ->
                    runCatching { JSONObject(trimmed) }.getOrNull()?.let { fromAny(it) }
                else -> RelatedTag(trimmed, 0, 0)
            }
        }
        else -> null
    }

    return (0 until array.length())
        .mapNotNull { fromAny(array.opt(it)) }
        .distinctBy { it.name }
}

data class UserProfile(
    val id: Long,
    val name: String,
    val blacklistedTags: List<String>,
    val favoriteTags: String,
    val defaultImageSize: String,
    val commentThreshold: Int,
)
data class SavedSearch(val id: Long, val query: String)

data class Pool(val id: Long, val name: String, val postCount: Int)
data class PostComment(val id: Long, val creatorName: String, val body: String, val score: Int, val createdAt: String)

data class FavoriteGroup(val id: Long, val name: String, val postCount: Int, val postIds: List<Long> = emptyList())

data class FeedQuery(val tagsQuery: String, val title: String, val isSearch: Boolean)

fun galleryQuery(
    sort: GallerySort = GallerySort.LATEST,
    filter: FeedFilter = FeedFilter(),
) = FeedQuery(
    tagsQuery = buildSearchTags(emptyList(), filter, sort),
    title = sort.label,
    isSearch = false,
)
fun favQuery(username: String) =
    FeedQuery(tagsQuery = "fav:$username", title = "我的收藏", isSearch = false)

fun searchQuery(
    tags: List<String>,
    filter: FeedFilter,
    sort: GallerySort = GallerySort.LATEST,
): FeedQuery {
    // 标题只显示用户标签，筛选 metatag 不进标题
    val title = tags.filter { it.isNotBlank() }.joinToString(" ")
    return FeedQuery(
        tagsQuery = buildSearchTags(tags, filter, sort),
        title = title.ifBlank { "搜索" },
        isSearch = true,
    )
}

/**
 * 分页拉全：limit 是单页上限不是总量上限。按 page 逐页拉到不满一页
 * 为止，同步判定（并集/删除/同名复用）永远基于完整远程列表，
 * 不因截断把第 101 条误判为不存在而重复创建/误删。
 */
internal fun <T> paginateAll(pageSize: Int, fetchPage: (page: Int) -> List<T>): List<T> {
    val all = mutableListOf<T>()
    var page = 1
    while (true) {
        val items = fetchPage(page)
        all += items
        if (items.size < pageSize) return all
        page++
    }
}

class DanbooruException(message: String) : Exception(message)

/**
 * Danbooru API（HttpURLConnection + org.json）。
 * 异常信息只带状态码与服务端 message，绝不带完整 URL（登录请求 URL 里有 API key）。
 */
object DanbooruApi {
    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun request(
        method: String,
        path: String,
        params: Map<String, String> = emptyMap(),
    ): String {
        val query = params.entries.joinToString("&") { "${encode(it.key)}=${encode(it.value)}" }
        val url = DANBOORU_BASE + path + if (query.isEmpty()) "" else "?$query"
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.setRequestProperty("Accept", "application/json")
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            if (method == "POST" || method == "PUT" || method == "DELETE") {
                conn.doOutput = true
                conn.setRequestProperty("Content-Length", "0")
                conn.outputStream.use { }
            }
            val code = conn.responseCode
            val body = try {
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                stream?.bufferedReader()?.readText() ?: ""
            } catch (e: IOException) {
                ""
            }
            if (code == 429) {
                throw DanbooruException("请求太频繁（HTTP 429），稍后再试")
            }
            if (code !in 200..299) {
                val serverMessage = runCatching {
                    val json = JSONObject(body)
                    json.optString("message").takeIf { it.isNotBlank() }
                        ?: json.optJSONArray("errors")?.let { arr ->
                            (0 until arr.length()).joinToString("；") { arr.optString(it) }
                        }?.takeIf { it.isNotBlank() }
                }.getOrNull()
                throw DanbooruException(serverMessage ?: "请求失败（HTTP $code）")
            }
            return body
        } finally {
            conn.disconnect()
        }
    }

    fun fetchPosts(
        tagsQuery: String,
        page: Int,
        limit: Int = 40,
        login: String? = null,
        apiKey: String? = null,
    ): List<Post> {
        val params = mutableMapOf(
            "limit" to limit.toString(),
            "page" to page.toString(),
            "tags" to tagsQuery,
        )
        // favgroup:<名字> 按当前登录用户解析分组，私有分组/收藏也要求
        // 请求带 current user；匿名请求查不到，表现为分组里没图
        if (login != null && apiKey != null) {
            params["login"] = login
            params["api_key"] = apiKey
        }
        val body = request("GET", "/posts.json", params)
        return parsePosts(body)
    }

    /** 结果数预估。null = 未知（计数超时），不是 0。 */
    fun fetchPostCount(tagsQuery: String, login: String? = null, apiKey: String? = null): Long? {
        val params = mutableMapOf("tags" to tagsQuery)
        if (login != null && apiKey != null) {
            params["login"] = login
            params["api_key"] = apiKey
        }
        return parsePostCount(request("GET", "/counts/posts.json", params))
    }

    /** 相关标签。空列表 = 未知（超时空结果被服务端缓存），不是没有。 */
    fun fetchRelatedTags(queryTag: String): List<RelatedTag> {
        val body = request("GET", "/related_tag.json", mapOf("query" to queryTag))
        return parseRelatedTags(body)
    }

    fun autocomplete(query: String): List<TagSuggestion> {
        val body = request(
            "GET",
            "/autocomplete.json",
            mapOf(
                "search[query]" to query,
                "search[type]" to "tag_query",
            ),
        )
        return parseAutocomplete(body)
    }

    /**
     * 用 profile.json 验证登录。成功返回站点确认的用户名；
     * 匿名响应（name=Anonymous / 无 id）视为验证失败。
     */
    fun verifyLogin(login: String, apiKey: String): String {
        val body = request(
            "GET",
            "/profile.json",
            mapOf("login" to login, "api_key" to apiKey),
        )
        val json = JSONObject(body)
        val name = json.optStringOrNull("name")
        val hasId = json.has("id") && !json.isNull("id")
        if (name == null || name == "Anonymous" || !hasId) {
            throw DanbooruException("登录验证失败：用户名或 API key 不正确")
        }
        return name
    }

    fun addFavorite(postId: Long, login: String, apiKey: String) {
        request(
            "POST",
            "/favorites.json",
            mapOf(
                "post_id" to postId.toString(),
                "login" to login,
                "api_key" to apiKey,
            ),
        )
    }

    fun removeFavorite(postId: Long, login: String, apiKey: String) {
        request(
            "DELETE",
            "/favorites/$postId.json",
            mapOf("login" to login, "api_key" to apiKey),
        )
    }

    fun fetchProfile(login: String, apiKey: String): UserProfile {
        val body = request("GET", "/profile.json", mapOf("login" to login, "api_key" to apiKey))
        val json = JSONObject(body)
        return UserProfile(
            id = json.optLong("id"),
            name = json.optString("name"),
            blacklistedTags = json.optString("blacklisted_tags").lines()
                .map { it.trim() }.filter { it.isNotEmpty() },
            favoriteTags = json.optString("favorite_tags"),
            defaultImageSize = json.optString("default_image_size"),
            commentThreshold = json.optInt("comment_threshold"),
        )
    }

    fun updateUser(userId: Long, fields: Map<String, String>, login: String, apiKey: String) {
        request(
            "PUT",
            "/users/$userId.json",
            fields.mapKeys { "user[${it.key}]" } + mapOf("login" to login, "api_key" to apiKey),
        )
    }


    fun fetchSavedSearches(login: String, apiKey: String): List<SavedSearch> =
        paginateAll(pageSize = 100) { page ->
            val body = request(
                "GET",
                "/saved_searches.json",
                mapOf(
                    "login" to login,
                    "api_key" to apiKey,
                    "limit" to "100",
                    "page" to page.toString(),
                ),
            )
            val array = org.json.JSONArray(body)
            (0 until array.length()).map { i ->
                val json = array.getJSONObject(i)
                SavedSearch(json.optLong("id"), json.optString("query"))
            }
        }

    fun createSavedSearch(query: String, login: String, apiKey: String) {
        request(
            "POST",
            "/saved_searches.json",
            mapOf("saved_search[query]" to query, "login" to login, "api_key" to apiKey),
        )
    }

    fun deleteSavedSearch(id: Long, login: String, apiKey: String) {
        request(
            "DELETE",
            "/saved_searches/$id.json",
            mapOf("login" to login, "api_key" to apiKey),
        )
    }

    fun votePost(postId: Long, score: Int, login: String, apiKey: String) {
        request(
            "POST",
            "/posts/$postId/votes.json",
            mapOf("score" to score.toString(), "login" to login, "api_key" to apiKey),
        )
    }

    fun fetchFavoriteGroups(username: String): List<FavoriteGroup> =
        paginateAll(pageSize = 100) { page ->
            val body = request(
                "GET",
                "/favorite_groups.json",
                mapOf(
                    "search[creator_name]" to username,
                    "limit" to "100",
                    "page" to page.toString(),
                ),
            )
            val array = org.json.JSONArray(body)
            (0 until array.length()).map { i ->
                val json = array.getJSONObject(i)
                val ids = json.optJSONArray("post_ids")
                val postIds = if (ids == null) emptyList()
                    else (0 until ids.length()).map { ids.optLong(it) }
                FavoriteGroup(
                    id = json.optLong("id"),
                    name = json.optString("name"),
                    // Danbooru 分组 JSON 没有 post_count 字段，只有 post_ids 数组，张数数它
                    postCount = postIds.size,
                    postIds = postIds,
                )
            }
        }

    /**
     * 新建分组；带 postId 时同一请求带 favorite_group[post_ids]，
     * 建组与加帖一个请求原子完成，不留建了组没加进帖的孤儿空组。
     */
    fun createFavoriteGroup(
        name: String,
        login: String,
        apiKey: String,
        postId: Long? = null,
    ): FavoriteGroup {
        val params = mutableMapOf(
            "favorite_group[name]" to name,
            "login" to login,
            "api_key" to apiKey,
        )
        if (postId != null) params["favorite_group[post_ids]"] = postId.toString()
        val body = request("POST", "/favorite_groups.json", params)
        val json = JSONObject(body)
        val ids = json.optJSONArray("post_ids")
        val postIds = if (ids == null) emptyList()
            else (0 until ids.length()).map { ids.optLong(it) }
        return FavoriteGroup(json.optLong("id"), json.optString("name"), postIds.size, postIds)
    }

    fun renameFavoriteGroup(groupId: Long, name: String, login: String, apiKey: String) {
        request(
            "PUT",
            "/favorite_groups/$groupId.json",
            mapOf("favorite_group[name]" to name, "login" to login, "api_key" to apiKey),
        )
    }

    fun deleteFavoriteGroup(groupId: Long, login: String, apiKey: String) {
        request(
            "DELETE",
            "/favorite_groups/$groupId.json",
            mapOf("login" to login, "api_key" to apiKey),
        )
    }

    fun addPostToFavoriteGroup(groupId: Long, postId: Long, login: String, apiKey: String) {
        request(
            "PUT",
            "/favorite_groups/$groupId/add_post.json",
            mapOf("post_id" to postId.toString(), "login" to login, "api_key" to apiKey),
        )
    }

    fun removePostFromFavoriteGroup(groupId: Long, postId: Long, login: String, apiKey: String) {
        request(
            "PUT",
            "/favorite_groups/$groupId/remove_post.json",
            mapOf("post_id" to postId.toString(), "login" to login, "api_key" to apiKey),
        )
    }

    fun fetchPools(poolIds: List<Long>): List<Pool> {
        if (poolIds.isEmpty()) return emptyList()
        // limit=20 是单页上限：id 超过 20 个时分批查，不静默截断
        val pools = poolIds.chunked(20).flatMap { chunk ->
            val body = request(
                "GET",
                "/pools.json",
                mapOf("search[id]" to chunk.joinToString(","), "limit" to "20"),
            )
            val array = org.json.JSONArray(body)
            (0 until array.length()).map { i ->
                val json = array.getJSONObject(i)
                Pool(json.optLong("id"), json.optString("name"), json.optInt("post_count"))
            }
        }
        // 只保留帖子 pool_string 里声明的图集，防查询参数被忽略时返回无关图集
        return pools.filter { it.id in poolIds }
    }

    fun fetchComments(postId: Long): List<PostComment> =
        // limit=50 是单页上限：评论超过 50 条分页拉全，不静默截断
        paginateAll(pageSize = 50) { page ->
            val body = request(
                "GET",
                "/comments.json",
                mapOf(
                    "search[post_id]" to postId.toString(),
                    "limit" to "50",
                    "page" to page.toString(),
                ),
            )
            val array = org.json.JSONArray(body)
            (0 until array.length()).map { i ->
                val json = array.getJSONObject(i)
                PostComment(
                    id = json.optLong("id"),
                    creatorName = json.optString("creator_name", "匿名"),
                    body = json.optString("body"),
                    score = json.optInt("score"),
                    createdAt = json.optString("created_at"),
                )
            }
        }

    fun postComment(postId: Long, text: String, login: String, apiKey: String) {
        request(
            "POST",
            "/comments.json",
            mapOf(
                "comment[post_id]" to postId.toString(),
                "comment[body]" to text,
                "login" to login,
                "api_key" to apiKey,
            ),
        )
    }

    fun fetchSimilarPosts(postId: Long, login: String, apiKey: String): List<Pair<Long, Double>> {
        val body = request(
            "GET",
            "/iqdb_queries.json",
            mapOf("post_id" to postId.toString(), "login" to login, "api_key" to apiKey),
        )
        val array = org.json.JSONArray(body)
        return (0 until array.length()).mapNotNull { i ->
            val json = array.optJSONObject(i) ?: return@mapNotNull null
            val post = json.optJSONObject("post") ?: return@mapNotNull null
            val id = post.optLong("id")
            if (id == 0L || id == postId) null else id to json.optDouble("score")
        }
    }

    /** fav:用户 + id:帖子 能查到即已收藏（带 key，私有收藏也查得到）。 */
    fun isFavorited(postId: Long, username: String, apiKey: String? = null): Boolean {
        val posts = fetchPosts(
            "fav:$username id:$postId",
            page = 1,
            limit = 1,
            login = username,
            apiKey = apiKey,
        )
        return posts.any { it.id == postId }
    }
}
