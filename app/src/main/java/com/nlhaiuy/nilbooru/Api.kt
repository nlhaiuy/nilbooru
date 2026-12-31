package com.nlhaiuy.nilbooru

import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.decodeFromString
import okhttp3.Credentials
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.FieldMap
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.HTTP
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.QueryMap

const val DANBOORU_BASE = "https://danbooru.donmai.us"
const val USER_AGENT = "nilbooru/0.2 (Android; Danbooru client)"

data class Variant(val type: String, val url: String, val width: Int, val height: Int, val fileExt: String = "")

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
    // sample 对动图（ugoira/GIF/视频）是 webm，不是图片，不能喂 Coil；
    // 网格/海报只取图片档。Danbooru 源码：sample 动图 file_ext=webm，
    // 宽上限 850；original 是原文件（ugoira 为 zip），无原尺寸 webm 档。
    private val sampleImageUrl: String?
        get() = variants.firstOrNull { it.type == "sample" }
            ?.takeIf { it.fileExt !in setOf("webm", "mp4", "zip") && !it.url.endsWith(".webm") && !it.url.endsWith(".mp4") }
            ?.url?.takeIf { it.isNotBlank() }

    val gridUrl: String?
        get() = sampleImageUrl ?: variantUrl("720x720") ?: variantUrl("360x360")
            ?: variantUrl("180x180") ?: previewUrl

    /** ugoira 的 webm 样本（sample variant / large_file_url），Media3 播放。 */
    val ugoiraWebmUrl: String?
        get() = variants.firstOrNull { it.type == "sample" }
            ?.takeIf { it.fileExt == "webm" || it.url.endsWith(".webm") }
            ?.url?.takeIf { it.isNotBlank() }
            ?: largeUrl?.takeIf { it.endsWith(".webm") }

    /**
     * 查看器静态图默认档：sample；无 sample 退 original（小图本身即原图）。
     */
    val viewerUrl: String?
        get() = sampleImageUrl ?: originalUrl

    val originalUrl: String? get() = variantUrl("original") ?: fileUrl
}

private fun splitTags(value: String?): List<String> =
    value?.split(' ')?.filter { it.isNotBlank() } ?: emptyList()

/**
 * Danbooru 响应 DTO（kotlinx.serialization 类型化反序列化）。
 * 字段依据 = 旧 org.json 解析逐字段对照 + 真实响应样本单测，
 * 不猜字段。严格性：服务端恒发的字段无默认值，缺失/类型不符
 * 直接抛 SerializationException 显式失败，不再 opt* 静默给
 * 0/""/false；仅已知可空/可缺的字段（封禁帖的 URL、parent_id、
 * media_asset、pool_string、variant.file_ext）声明可空，
 * 映射时按语义处理。未知字段由 AppJson.ignoreUnknownKeys 忽略
 * （服务端加字段不打挂旧客户端）。
 */
@Serializable
internal data class VariantDto(
    val type: String,
    val url: String,
    val width: Int,
    val height: Int,
    @SerialName("file_ext") val fileExt: String? = null,
)

@Serializable
internal data class MediaAssetDto(val variants: List<VariantDto>)

@Serializable
internal data class PostDto(
    val id: Long,
    @SerialName("created_at") val createdAt: String,
    val rating: String,
    val score: Int,
    @SerialName("fav_count") val favCount: Int,
    @SerialName("image_width") val imageWidth: Int,
    @SerialName("image_height") val imageHeight: Int,
    @SerialName("file_ext") val fileExt: String,
    @SerialName("file_size") val fileSize: Long,
    @SerialName("preview_file_url") val previewFileUrl: String? = null,
    @SerialName("large_file_url") val largeFileUrl: String? = null,
    @SerialName("file_url") val fileUrl: String? = null,
    val source: String? = null,
    @SerialName("parent_id") val parentId: Long? = null,
    @SerialName("has_children") val hasChildren: Boolean,
    @SerialName("is_deleted") val isDeleted: Boolean,
    @SerialName("is_banned") val isBanned: Boolean,
    @SerialName("tag_string_artist") val tagStringArtist: String,
    @SerialName("tag_string_copyright") val tagStringCopyright: String,
    @SerialName("tag_string_character") val tagStringCharacter: String,
    @SerialName("tag_string_general") val tagStringGeneral: String,
    @SerialName("tag_string_meta") val tagStringMeta: String,
    @SerialName("pool_string") val poolString: String? = null,
    @SerialName("media_asset") val mediaAsset: MediaAssetDto? = null,
) {
    fun toPost(): Post = Post(
        id = id,
        rating = rating,
        score = score,
        favCount = favCount,
        width = imageWidth,
        height = imageHeight,
        fileExt = fileExt.lowercase(),
        fileSize = fileSize,
        previewUrl = previewFileUrl?.takeIf { it.isNotBlank() },
        largeUrl = largeFileUrl?.takeIf { it.isNotBlank() },
        fileUrl = fileUrl?.takeIf { it.isNotBlank() },
        source = source?.takeIf { it.isNotBlank() },
        createdAt = createdAt,
        parentId = parentId,
        hasChildren = hasChildren,
        isDeleted = isDeleted,
        isBanned = isBanned,
        artistTags = splitTags(tagStringArtist),
        copyrightTags = splitTags(tagStringCopyright),
        characterTags = splitTags(tagStringCharacter),
        generalTags = splitTags(tagStringGeneral),
        metaTags = splitTags(tagStringMeta),
        variants = mediaAsset?.variants?.map { v ->
            Variant(
                type = v.type,
                url = v.url,
                width = v.width,
                height = v.height,
                fileExt = v.fileExt?.lowercase() ?: "",
            )
        } ?: emptyList(),
        // pool_string 形如 "pool:123 pool:456"，取其中的图集 id
        poolIds = Regex("\\d+").findAll(poolString ?: "")
            .map { it.value.toLong() }.distinct().toList(),
    )
}

internal fun parsePost(body: String): Post =
    AppJson.decodeFromString<PostDto>(body).toPost()

internal fun parsePosts(body: String): List<Post> =
    AppJson.decodeFromString<List<PostDto>>(body).map { it.toPost() }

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

@Serializable
internal data class AutocompleteDto(
    val value: String,
    val label: String,
    val category: Int,
    @SerialName("post_count") val postCount: Int,
)

internal fun parseAutocomplete(body: String): List<TagSuggestion> =
    AppJson.decodeFromString<List<AutocompleteDto>>(body).map { item ->
        TagSuggestion(
            value = escapeMetatagValue(item.value),
            label = item.label,
            category = item.category,
            postCount = item.postCount,
        )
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
@Serializable
internal data class PostCountDto(val counts: CountsDto) {
    @Serializable
    data class CountsDto(val posts: Long?)
}

internal fun parsePostCount(body: String): Long? =
    AppJson.decodeFromString<PostCountDto>(body).counts.posts

data class RelatedTag(val name: String, val category: Int, val postCount: Int)

/**
 * /related_tag.json 响应。超时时 related_tags 为空数组且被服务端缓存，
 * 空 = 「未知」，不是「没有相关标签」。条目形态按 danbooru 源码
 * RelatedTagQuery#serializable_hash：{tag:{id,name,post_count,
 * category,...}, cosine_similarity, frequency}。旧 org.json 版的
 * [对象,分数] 对/字符串化 JSON 等猜测变体已删——字段不猜，
 * 形态不符显式失败。
 */
@Serializable
internal data class RelatedTagsDto(
    @SerialName("related_tags") val relatedTags: List<RelatedEntryDto>,
) {
    @Serializable
    data class RelatedEntryDto(val tag: TagDto)

    @Serializable
    data class TagDto(
        val name: String,
        val category: Int,
        @SerialName("post_count") val postCount: Int,
    )
}

internal fun parseRelatedTags(body: String): List<RelatedTag> =
    AppJson.decodeFromString<RelatedTagsDto>(body).relatedTags
        .map { RelatedTag(it.tag.name, it.tag.category, it.tag.postCount) }
        .distinctBy { it.name }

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
internal suspend fun <T> paginateAll(
    pageSize: Int,
    fetchPage: suspend (page: Int) -> List<T>,
): List<T> {
    val all = mutableListOf<T>()
    var page = 1
    while (true) {
        val items = fetchPage(page)
        all += items
        if (items.size < pageSize) return all
        page++
    }
}

/**
 * Danbooru API 失败。HTTP 失败保留状态码与 Retry-After（秒），
 * 调用方据此分类可重试/不可重试（429/408/5xx 与网络 IO 可重试，
 * 其余 4xx 不可重试），不靠解析 message 文案。本地校验失败
 * （未登录/账号切换等）httpCode 为 null。
 */
class DanbooruException(
    message: String,
    val httpCode: Int? = null,
    val retryAfterSeconds: Long? = null,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * profile.json DTO：匿名响应形态与登录响应不同（name=Anonymous、
 * 可能无 id），故字段全可空，登录判定在映射层显式做；
 * 其余接口 DTO 严格必填（见 PostDto 注释）。
 */
@Serializable
internal data class ProfileDto(
    val id: Long? = null,
    val name: String? = null,
    @SerialName("blacklisted_tags") val blacklistedTags: String? = null,
    @SerialName("favorite_tags") val favoriteTags: String? = null,
    @SerialName("default_image_size") val defaultImageSize: String? = null,
    @SerialName("comment_threshold") val commentThreshold: Int? = null,
)

@Serializable
internal data class SavedSearchDto(val id: Long, val query: String)

@Serializable
internal data class FavoriteGroupDto(
    val id: Long,
    val name: String,
    // Danbooru 分组 JSON 没有 post_count 字段，只有 post_ids 数组，张数数它
    @SerialName("post_ids") val postIds: List<Long>,
) {
    fun toGroup(): FavoriteGroup =
        FavoriteGroup(id = id, name = name, postCount = postIds.size, postIds = postIds)
}

@Serializable
internal data class PoolDto(
    val id: Long,
    val name: String,
    @SerialName("post_count") val postCount: Int,
)

@Serializable
internal data class CommentDto(
    val id: Long,
    // 创作者已删号时可为 null，显示层语义为「匿名」
    @SerialName("creator_name") val creatorName: String? = null,
    val body: String,
    val score: Int,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
internal data class SimilarPostDto(val post: PostRefDto, val score: Double) {
    @Serializable
    data class PostRefDto(val id: Long)
}

/**
 * ugoira 帧时序响应：media_metadata.metadata 是异构键值表
 * （字符串/数字/数组混杂），只取 "Ugoira:FrameDelays" 一项
 * 类型化解码，其余键以 JsonElement 原样跳过。media_metadata
 * 可缺/可空 = 接口没给，调用方退 zip 内 animation.json。
 */
@Serializable
internal data class UgoiraMetadataDto(
    @SerialName("media_metadata") val mediaMetadata: MediaMetadataDto? = null,
) {
    @Serializable
    data class MediaMetadataDto(
        val metadata: Map<String, JsonElement>? = null,
    )
}

internal fun parseUgoiraFrameDelays(body: String): List<Int> {
    val element = AppJson.decodeFromString<UgoiraMetadataDto>(body)
        .mediaMetadata?.metadata?.get("Ugoira:FrameDelays") ?: return emptyList()
    // 帧时序校验：非正数/非整数数组视为接口没给可用时序，
    // 退 animation.json/webm，不猜帧率（语义校验，非静默默认值）
    val delays = runCatching {
        AppJson.decodeFromJsonElement<List<Int>>(element)
    }.getOrNull() ?: return emptyList()
    return delays.takeIf { it.isNotEmpty() && it.all { d -> d > 0 } } ?: emptyList()
}

/** Danbooru 错误体：{"message":...} 或 {"errors":[...]}。 */
@Serializable
internal data class DanbooruErrorDto(
    val message: String? = null,
    val errors: List<String>? = null,
)

/**
 * Danbooru 声明式接口（Retrofit）：路径/方法/参数全在注解里，
 * 不再手写 method 字符串分发 + 路径拼接。写操作参数与旧实现
 * 一致走 query + 空表单 body（Rails 同样解析，线上形态不变）。
 * 鉴权走 HTTP Basic Authorization header（Danbooru 官方
 * help:api 支持：用户名 + API key 作密码），api_key 不进 URL——
 * URL 会进代理/服务端日志与异常信息，header 不会。auth 为
 * null 时 Retrofit 省略该 header（匿名请求）。
 * 返回 Response<T> 而非裸 T：错误模型需要状态码/Retry-After/
 * 错误体（第 1 批），由 DanbooruApi.unwrap 统一转 DanbooruException。
 */
internal interface DanbooruService {
    @Headers("Accept: application/json")
    @GET("posts.json")
    suspend fun posts(
        @Query("limit") limit: Int,
        @Query("page") page: Int,
        @Query("tags") tags: String,
        @Header("Authorization") auth: String?,
    ): Response<List<PostDto>>

    @Headers("Accept: application/json")
    @GET("counts/posts.json")
    suspend fun postCount(
        @Query("tags") tags: String,
        @Header("Authorization") auth: String?,
    ): Response<PostCountDto>

    @Headers("Accept: application/json")
    @GET("posts/{id}.json")
    suspend fun postMetadata(
        @Path("id") id: Long,
        @Query("only") only: String,
        @Header("Authorization") auth: String?,
    ): Response<UgoiraMetadataDto>

    @Headers("Accept: application/json")
    @GET("related_tag.json")
    suspend fun relatedTags(
        @Query("query") query: String,
    ): Response<RelatedTagsDto>

    @Headers("Accept: application/json")
    @GET("autocomplete.json")
    suspend fun autocomplete(
        @Query("search[query]") query: String,
        @Query("search[type]") type: String,
    ): Response<List<AutocompleteDto>>

    @Headers("Accept: application/json")
    @GET("profile.json")
    suspend fun profile(
        @Header("Authorization") auth: String?,
    ): Response<ProfileDto>

    @Headers("Accept: application/json")
    @FormUrlEncoded
    @POST("favorites.json")
    suspend fun addFavorite(
        @Query("post_id") postId: Long,
        @Header("Authorization") auth: String?,
        @FieldMap fields: Map<String, String>,
    ): Response<ResponseBody>

    @Headers("Accept: application/json")
    @FormUrlEncoded
    @HTTP(method = "DELETE", path = "favorites/{id}.json", hasBody = true)
    suspend fun removeFavorite(
        @Path("id") postId: Long,
        @Header("Authorization") auth: String?,
        @FieldMap fields: Map<String, String>,
    ): Response<ResponseBody>

    @Headers("Accept: application/json")
    @FormUrlEncoded
    @PUT("users/{id}.json")
    suspend fun updateUser(
        @Path("id") userId: Long,
        @QueryMap fields: Map<String, String>,
        @Header("Authorization") auth: String?,
        @FieldMap body: Map<String, String>,
    ): Response<ResponseBody>

    @Headers("Accept: application/json")
    @GET("saved_searches.json")
    suspend fun savedSearches(
        @Query("limit") limit: Int,
        @Query("page") page: Int,
        @Header("Authorization") auth: String?,
    ): Response<List<SavedSearchDto>>

    @Headers("Accept: application/json")
    @FormUrlEncoded
    @POST("saved_searches.json")
    suspend fun createSavedSearch(
        @Query("saved_search[query]") query: String,
        @Header("Authorization") auth: String?,
        @FieldMap fields: Map<String, String>,
    ): Response<ResponseBody>

    @Headers("Accept: application/json")
    @FormUrlEncoded
    @HTTP(method = "DELETE", path = "saved_searches/{id}.json", hasBody = true)
    suspend fun deleteSavedSearch(
        @Path("id") id: Long,
        @Header("Authorization") auth: String?,
        @FieldMap fields: Map<String, String>,
    ): Response<ResponseBody>

    @Headers("Accept: application/json")
    @GET("favorite_groups.json")
    suspend fun favoriteGroups(
        @Query("search[creator_name]") creatorName: String,
        @Query("limit") limit: Int,
        @Query("page") page: Int,
    ): Response<List<FavoriteGroupDto>>

    @Headers("Accept: application/json")
    @FormUrlEncoded
    @POST("favorite_groups.json")
    suspend fun createFavoriteGroup(
        @QueryMap params: Map<String, String>,
        @Header("Authorization") auth: String?,
        @FieldMap fields: Map<String, String>,
    ): Response<FavoriteGroupDto>

    @Headers("Accept: application/json")
    @FormUrlEncoded
    @PUT("favorite_groups/{id}.json")
    suspend fun renameFavoriteGroup(
        @Path("id") groupId: Long,
        @Query("favorite_group[name]") name: String,
        @Header("Authorization") auth: String?,
        @FieldMap fields: Map<String, String>,
    ): Response<ResponseBody>

    @Headers("Accept: application/json")
    @FormUrlEncoded
    @HTTP(method = "DELETE", path = "favorite_groups/{id}.json", hasBody = true)
    suspend fun deleteFavoriteGroup(
        @Path("id") groupId: Long,
        @Header("Authorization") auth: String?,
        @FieldMap fields: Map<String, String>,
    ): Response<ResponseBody>

    @Headers("Accept: application/json")
    @FormUrlEncoded
    @PUT("favorite_groups/{id}/add_post.json")
    suspend fun addPostToFavoriteGroup(
        @Path("id") groupId: Long,
        @Query("post_id") postId: Long,
        @Header("Authorization") auth: String?,
        @FieldMap fields: Map<String, String>,
    ): Response<ResponseBody>

    @Headers("Accept: application/json")
    @FormUrlEncoded
    @PUT("favorite_groups/{id}/remove_post.json")
    suspend fun removePostFromFavoriteGroup(
        @Path("id") groupId: Long,
        @Query("post_id") postId: Long,
        @Header("Authorization") auth: String?,
        @FieldMap fields: Map<String, String>,
    ): Response<ResponseBody>

    @Headers("Accept: application/json")
    @GET("pools.json")
    suspend fun pools(
        @Query("search[id]") ids: String,
        @Query("limit") limit: Int,
    ): Response<List<PoolDto>>

    @Headers("Accept: application/json")
    @GET("comments.json")
    suspend fun comments(
        @Query("search[post_id]") postId: Long,
        @Query("limit") limit: Int,
        @Query("page") page: Int,
    ): Response<List<CommentDto>>

    @Headers("Accept: application/json")
    @FormUrlEncoded
    @POST("comments.json")
    suspend fun postComment(
        @Query("comment[post_id]") postId: Long,
        @Query("comment[body]") body: String,
        @Header("Authorization") auth: String?,
        @FieldMap fields: Map<String, String>,
    ): Response<ResponseBody>

    @Headers("Accept: application/json")
    @GET("iqdb_queries.json")
    suspend fun similarPosts(
        @Query("post_id") postId: Long,
        @Header("Authorization") auth: String?,
    ): Response<List<SimilarPostDto>>
}

/**
 * Danbooru API 门面（Retrofit + kotlinx.serialization），由
 * DataRepository 唯一持有，界面不直连。全部 suspend：协程取消
 * 传播到 OkHttp Call.cancel()（Retrofit suspend 官方语义），
 * 改输入/切页/离开组合时旧请求真取消，不等读超时。
 * main-safe：Retrofit 在 OkHttp 分发器线程执行请求与 converter
 * 反序列化，DTO→领域映射在内部切 IO，调用方调度器不承担解析。
 * 异常信息只带状态码与服务端 message，绝不带完整 URL 与凭据。
 */
class DanbooruApi {
    private val service: DanbooruService =
        retrofit("$DANBOORU_BASE/").create(DanbooruService::class.java)

    private fun authHeader(auth: Pair<String, String>?): String? =
        auth?.let { Credentials.basic(it.first, it.second) }

    /**
     * 统一解包 Response<T>（第 1 批错误模型保留）：非 2xx 转
     * DanbooruException 带 httpCode + Retry-After + 服务端
     * message/errors；2xx 无 body 是显式失败，不给空默认值。
     * 反序列化失败（字段缺失/类型不符）转 DanbooruException
     * 带 cause，显式失败不静默。网络 IOException 与取消原样传播。
     */
    private suspend fun <T> unwrap(call: suspend () -> Response<T>): T {
        val response = try {
            call()
        } catch (e: CancellationException) {
            throw e
        } catch (e: SerializationException) {
            throw DanbooruException("服务器响应格式异常", cause = e)
        }
        if (response.isSuccessful) {
            return response.body()
                ?: throw DanbooruException("服务器响应为空", httpCode = response.code())
        }
        // 错误体读取+解析切 IO，不跑调用方调度器
        val serverMessage = withContext(Dispatchers.IO) {
            runCatching {
                val body = response.errorBody()?.string() ?: return@runCatching null
                val error = AppJson.decodeFromString<DanbooruErrorDto>(body)
                error.message?.takeIf { it.isNotBlank() }
                    ?: error.errors?.joinToString("；")?.takeIf { it.isNotBlank() }
            }.getOrNull()
        }
        val message = when {
            response.code() == 429 -> "请求太频繁（HTTP 429），稍后再试"
            serverMessage != null -> serverMessage
            else -> "请求失败（HTTP ${response.code()}）"
        }
        throw DanbooruException(
            message,
            httpCode = response.code(),
            retryAfterSeconds = parseRetryAfterSeconds(
                response.headers()["Retry-After"],
                System.currentTimeMillis(),
            ),
        )
    }

    /** 无响应体语义的写操作：成功即关 body，非 2xx 同 unwrap 抛错。 */
    private suspend fun unwrapUnit(call: suspend () -> Response<ResponseBody>) {
        unwrap(call).close()
    }

    suspend fun fetchPosts(
        tagsQuery: String,
        page: Int,
        limit: Int = 40,
        auth: Pair<String, String>? = null,
    ): List<Post> {
        // favgroup:<名字> 按当前登录用户解析分组，私有分组/收藏也要求
        // 请求带 current user；匿名请求查不到，表现为分组里没图
        val dtos = unwrap { service.posts(limit, page, tagsQuery, authHeader(auth)) }
        return withContext(Dispatchers.IO) { dtos.map { it.toPost() } }
    }

    /** 结果数预估。null = 未知（计数超时），不是 0。 */
    suspend fun fetchPostCount(
        tagsQuery: String,
        auth: Pair<String, String>? = null,
    ): Long? = unwrap { service.postCount(tagsQuery, authHeader(auth)) }.counts.posts

    /**
     * ugoira 帧时序（毫秒数组）：/posts/<id>.json?only=media_metadata
     * 的 media_metadata.metadata["Ugoira:FrameDelays"]（Danbooru 源码
     * VideoComponent#frame_delays 同源）。空 = 接口没给，调用方退
     * zip 内 animation.json，都没有则回退 webm，不猜帧率。
     */
    suspend fun fetchUgoiraFrameDelays(
        postId: Long,
        auth: Pair<String, String>? = null,
    ): List<Int> {
        val dto = unwrap { service.postMetadata(postId, "media_metadata", authHeader(auth)) }
        val element = dto.mediaMetadata?.metadata?.get("Ugoira:FrameDelays")
            ?: return emptyList()
        val delays = runCatching {
            AppJson.decodeFromJsonElement<List<Int>>(element)
        }.getOrNull() ?: return emptyList()
        return delays.takeIf { it.isNotEmpty() && it.all { d -> d > 0 } } ?: emptyList()
    }

    /** 相关标签。空列表 = 未知（超时空结果被服务端缓存），不是没有。 */
    suspend fun fetchRelatedTags(queryTag: String): List<RelatedTag> {
        val dto = unwrap { service.relatedTags(queryTag) }
        return dto.relatedTags
            .map { RelatedTag(it.tag.name, it.tag.category, it.tag.postCount) }
            .distinctBy { it.name }
    }

    suspend fun autocomplete(query: String): List<TagSuggestion> {
        val dtos = unwrap { service.autocomplete(query, "tag_query") }
        return dtos.map { item ->
            TagSuggestion(
                value = escapeMetatagValue(item.value),
                label = item.label,
                category = item.category,
                postCount = item.postCount,
            )
        }
    }

    /**
     * 用 profile.json 验证登录。成功返回站点确认的用户名；
     * 匿名响应（name=Anonymous / 无 id）视为验证失败。
     */
    suspend fun verifyLogin(login: String, apiKey: String): String {
        val dto = unwrap { service.profile(authHeader(login to apiKey)) }
        val name = dto.name?.takeIf { it.isNotBlank() }
        if (name == null || name == "Anonymous" || dto.id == null) {
            throw DanbooruException("登录验证失败：用户名或 API key 不正确")
        }
        return name
    }

    suspend fun addFavorite(postId: Long, auth: Pair<String, String>) {
        unwrapUnit { service.addFavorite(postId, authHeader(auth), emptyMap()) }
    }

    suspend fun removeFavorite(postId: Long, auth: Pair<String, String>) {
        unwrapUnit { service.removeFavorite(postId, authHeader(auth), emptyMap()) }
    }

    suspend fun fetchProfile(auth: Pair<String, String>): UserProfile {
        val dto = unwrap { service.profile(authHeader(auth)) }
        // 已登录请求拿到匿名形态 = 凭据失效，显式失败不给 id=0 假资料
        val id = dto.id ?: throw DanbooruException("登录验证失败：用户名或 API key 不正确")
        val name = dto.name?.takeIf { it.isNotBlank() }
            ?: throw DanbooruException("登录验证失败：用户名或 API key 不正确")
        return UserProfile(
            id = id,
            name = name,
            blacklistedTags = dto.blacklistedTags?.lines()
                ?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList(),
            favoriteTags = dto.favoriteTags ?: "",
            defaultImageSize = dto.defaultImageSize ?: "",
            commentThreshold = dto.commentThreshold ?: 0,
        )
    }

    suspend fun updateUser(
        userId: Long,
        fields: Map<String, String>,
        auth: Pair<String, String>,
    ) {
        unwrapUnit {
            service.updateUser(
                userId,
                fields.mapKeys { "user[${it.key}]" },
                authHeader(auth),
                emptyMap(),
            )
        }
    }

    suspend fun fetchSavedSearches(auth: Pair<String, String>): List<SavedSearch> =
        paginateAll(pageSize = 100) { page ->
            unwrap { service.savedSearches(100, page, authHeader(auth)) }
                .map { SavedSearch(it.id, it.query) }
        }

    suspend fun createSavedSearch(query: String, auth: Pair<String, String>) {
        unwrapUnit { service.createSavedSearch(query, authHeader(auth), emptyMap()) }
    }

    suspend fun deleteSavedSearch(id: Long, auth: Pair<String, String>) {
        unwrapUnit { service.deleteSavedSearch(id, authHeader(auth), emptyMap()) }
    }

    suspend fun fetchFavoriteGroups(username: String): List<FavoriteGroup> =
        paginateAll(pageSize = 100) { page ->
            unwrap { service.favoriteGroups(username, 100, page) }
                .map { it.toGroup() }
        }

    /**
     * 新建分组；带 postId 时同一请求带 favorite_group[post_ids]，
     * 建组与加帖一个请求原子完成，不留建了组没加进帖的孤儿空组。
     */
    suspend fun createFavoriteGroup(
        name: String,
        auth: Pair<String, String>,
        postId: Long? = null,
    ): FavoriteGroup {
        val params = mutableMapOf("favorite_group[name]" to name)
        if (postId != null) params["favorite_group[post_ids]"] = postId.toString()
        return unwrap {
            service.createFavoriteGroup(params, authHeader(auth), emptyMap())
        }.toGroup()
    }

    suspend fun renameFavoriteGroup(
        groupId: Long,
        name: String,
        auth: Pair<String, String>,
    ) {
        unwrapUnit { service.renameFavoriteGroup(groupId, name, authHeader(auth), emptyMap()) }
    }

    suspend fun deleteFavoriteGroup(groupId: Long, auth: Pair<String, String>) {
        unwrapUnit { service.deleteFavoriteGroup(groupId, authHeader(auth), emptyMap()) }
    }

    suspend fun addPostToFavoriteGroup(
        groupId: Long,
        postId: Long,
        auth: Pair<String, String>,
    ) {
        unwrapUnit {
            service.addPostToFavoriteGroup(groupId, postId, authHeader(auth), emptyMap())
        }
    }

    suspend fun removePostFromFavoriteGroup(
        groupId: Long,
        postId: Long,
        auth: Pair<String, String>,
    ) {
        unwrapUnit {
            service.removePostFromFavoriteGroup(groupId, postId, authHeader(auth), emptyMap())
        }
    }

    suspend fun fetchPools(poolIds: List<Long>): List<Pool> {
        if (poolIds.isEmpty()) return emptyList()
        // limit=20 是单页上限：id 超过 20 个时分批查，不静默截断
        val pools = poolIds.chunked(20).flatMap { chunk ->
            unwrap { service.pools(chunk.joinToString(","), 20) }
                .map { Pool(it.id, it.name, it.postCount) }
        }
        // 只保留帖子 pool_string 里声明的图集，防查询参数被忽略时返回无关图集
        return pools.filter { it.id in poolIds }
    }

    suspend fun fetchComments(postId: Long): List<PostComment> =
        // limit=50 是单页上限：评论超过 50 条分页拉全，不静默截断
        paginateAll(pageSize = 50) { page ->
            unwrap { service.comments(postId, 50, page) }.map { dto ->
                PostComment(
                    id = dto.id,
                    creatorName = dto.creatorName?.takeIf { it.isNotBlank() } ?: "匿名",
                    body = dto.body,
                    score = dto.score,
                    createdAt = dto.createdAt,
                )
            }
        }

    suspend fun postComment(postId: Long, text: String, auth: Pair<String, String>) {
        unwrapUnit { service.postComment(postId, text, authHeader(auth), emptyMap()) }
    }

    suspend fun fetchSimilarPosts(
        postId: Long,
        auth: Pair<String, String>,
    ): List<Pair<Long, Double>> {
        return unwrap { service.similarPosts(postId, authHeader(auth)) }
            .mapNotNull { dto ->
                if (dto.post.id == postId) null else dto.post.id to dto.score
            }
    }

    /** fav:用户 + id:帖子 能查到即已收藏（带鉴权，私有收藏也查得到）。 */
    suspend fun isFavorited(
        postId: Long,
        username: String,
        auth: Pair<String, String>? = null,
    ): Boolean {
        val posts = fetchPosts("fav:$username id:$postId", page = 1, limit = 1, auth = auth)
        return posts.any { it.id == postId }
    }
}
