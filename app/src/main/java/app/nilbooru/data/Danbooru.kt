package app.nilbooru.data

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Variant(
    val type: String,
    val url: String,
    val width: Int?,
    val height: Int?,
    val fileExt: String?,
)

data class TagGroup(val label: String, val tags: List<String>)

data class Post(
    val id: Long,
    val rating: String?,
    val score: Int?,
    val favCount: Int?,
    val width: Int?,
    val height: Int?,
    val fileExt: String?,
    val fileSize: Long?,
    val source: String?,
    val createdAt: String?,
    val fileUrl: String?,
    val largeFileUrl: String?,
    val previewFileUrl: String?,
    val variants: Map<String, Variant>,
    val tagGroups: List<TagGroup>,
) {
    val ext: String get() = (fileExt ?: "").lowercase()
    val isVideo: Boolean get() = ext == "mp4" || ext == "webm"
    val isGif: Boolean get() = ext == "gif"
    val isUgoira: Boolean get() = ext == "zip"

    /** Grid / viewer default image: sample first, then the documented size variants. */
    val sampleUrl: String?
        get() = variants["sample"]?.url
            ?: variants["720x720"]?.url
            ?: variants["360x360"]?.url
            ?: variants["180x180"]?.url
            ?: largeFileUrl
            ?: previewFileUrl
            ?: fileUrl

    val originalUrl: String?
        get() = variants["original"]?.url ?: fileUrl

    /**
     * Memory-cache keys shared by the grid and viewer ends of the shared-element
     * transition. The grid writes its decoded sample under [sampleCacheKey]; the
     * viewer uses it as placeholderMemoryCacheKey so the flying node renders the
     * already-decoded bitmap on the first frame instead of an empty box.
     */
    val sampleCacheKey: String get() = "post-$id-sample"
    val originalCacheKey: String get() = "post-$id-original"

    val aspectRatio: Float
        get() {
            val w = width ?: variants["sample"]?.width
            val h = height ?: variants["sample"]?.height
            if (w == null || h == null || w <= 0 || h <= 0) return 1f
            return (w.toFloat() / h.toFloat()).coerceIn(0.45f, 2.2f)
        }

    val pageUrl: String get() = "https://danbooru.donmai.us/posts/$id"
}

data class Suggestion(
    val value: String,
    val label: String,
    val category: Int?,
    val postCount: Long?,
)

class DanbooruException(message: String) : IOException(message)

object Danbooru {
    private const val BASE = "https://danbooru.donmai.us"
    private const val USER_AGENT = "nilbooru/1.0 (Android; danbooru client)"

    suspend fun posts(
        tags: String,
        page: Int,
        limit: Int = 40,
        username: String? = null,
        apiKey: String? = null,
    ): List<Post> {
        val query = buildString {
            append("limit=").append(limit)
            append("&page=").append(page)
            if (tags.isNotBlank()) append("&tags=").append(enc(tags))
        }
        val body = request("GET", "$BASE/posts.json?$query", username, apiKey)
        return parsePosts(body)
    }

    suspend fun autocomplete(query: String): List<Suggestion> {
        if (query.isBlank()) return emptyList()
        val url = "$BASE/autocomplete.json?search%5Bquery%5D=${enc(query)}" +
            "&search%5Btype%5D=tag_query&limit=15"
        val body = request("GET", url, null, null)
        return parseSuggestions(body)
    }

    /** Returns the account name when the credentials are valid. */
    suspend fun profileName(username: String, apiKey: String): String {
        val body = request("GET", "$BASE/profile.json", username, apiKey)
        val json = JSONObject(body)
        return json.optString("name").ifBlank { username }
    }

    suspend fun addFavorite(postId: Long, username: String, apiKey: String) {
        request(
            "POST", "$BASE/favorites.json", username, apiKey,
            formBody = "post_id=$postId",
        )
    }

    suspend fun removeFavorite(postId: Long, username: String, apiKey: String) {
        request("DELETE", "$BASE/favorites/$postId.json", username, apiKey)
    }

    fun buildTagQuery(tags: List<String>, rating: String?): String {
        val parts = tags.map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
        if (!rating.isNullOrBlank()) parts += "rating:$rating"
        return parts.joinToString(" ")
    }

    fun parsePosts(body: String): List<Post> {
        val array = JSONArray(body)
        val result = ArrayList<Post>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            runCatching { parsePost(obj) }.getOrNull()?.let { result += it }
        }
        return result
    }

    fun parsePost(obj: JSONObject): Post? {
        val id = obj.optLong("id", -1L)
        if (id <= 0) return null

        val variants = LinkedHashMap<String, Variant>()
        val mediaAsset = obj.optJSONObject("media_asset")
        val variantArray = mediaAsset?.optJSONArray("variants")
        if (variantArray != null) {
            for (i in 0 until variantArray.length()) {
                val v = variantArray.optJSONObject(i) ?: continue
                val type = v.optString("type").takeIf { it.isNotBlank() } ?: continue
                val url = v.optString("url").takeIf { it.isNotBlank() } ?: continue
                variants[type] = Variant(
                    type = type,
                    url = url,
                    width = v.optIntOrNull("width"),
                    height = v.optIntOrNull("height"),
                    fileExt = v.optString("file_ext").takeIf { it.isNotBlank() },
                )
            }
        }

        val fileUrl = obj.optString("file_url").takeIf { it.isNotBlank() }
        val largeFileUrl = obj.optString("large_file_url").takeIf { it.isNotBlank() }
        val previewFileUrl = obj.optString("preview_file_url").takeIf { it.isNotBlank() }
        if (fileUrl == null && variants.isEmpty() && previewFileUrl == null) return null

        fun tagsOf(key: String): List<String> =
            obj.optString(key).split(' ').map { it.trim() }.filter { it.isNotEmpty() }

        val groups = listOf(
            TagGroup("画师", tagsOf("tag_string_artist")),
            TagGroup("角色", tagsOf("tag_string_character")),
            TagGroup("版权", tagsOf("tag_string_copyright")),
            TagGroup("通用", tagsOf("tag_string_general")),
            TagGroup("元", tagsOf("tag_string_meta")),
        ).filter { it.tags.isNotEmpty() }

        return Post(
            id = id,
            rating = obj.optString("rating").takeIf { it.isNotBlank() },
            score = obj.optIntOrNull("score"),
            favCount = obj.optIntOrNull("fav_count"),
            width = obj.optIntOrNull("image_width"),
            height = obj.optIntOrNull("image_height"),
            fileExt = obj.optString("file_ext").takeIf { it.isNotBlank() }
                ?: mediaAsset?.optString("file_ext")?.takeIf { it.isNotBlank() },
            fileSize = obj.optLongOrNull("file_size"),
            source = obj.optString("source").takeIf { it.isNotBlank() },
            createdAt = obj.optString("created_at").takeIf { it.isNotBlank() },
            fileUrl = fileUrl,
            largeFileUrl = largeFileUrl,
            previewFileUrl = previewFileUrl,
            variants = variants,
            tagGroups = groups,
        )
    }

    fun parseSuggestions(body: String): List<Suggestion> {
        val array = JSONArray(body)
        val result = ArrayList<Suggestion>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val value = obj.optString("value").ifBlank { obj.optString("name") }
            if (value.isBlank()) continue
            result += Suggestion(
                value = value,
                label = obj.optString("label").ifBlank { value },
                category = obj.optIntOrNull("category"),
                postCount = obj.optLongOrNull("post_count"),
            )
        }
        return result
    }

    private fun JSONObject.optIntOrNull(key: String): Int? =
        if (has(key) && !isNull(key)) runCatching { getInt(key) }.getOrNull() else null

    private fun JSONObject.optLongOrNull(key: String): Long? =
        if (has(key) && !isNull(key)) runCatching { getLong(key) }.getOrNull() else null

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private suspend fun request(
        method: String,
        url: String,
        username: String?,
        apiKey: String?,
        formBody: String? = null,
    ): String = withContext(Dispatchers.IO) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json")
            if (!username.isNullOrBlank() && !apiKey.isNullOrBlank()) {
                val credentials = Base64.encodeToString(
                    "$username:$apiKey".toByteArray(Charsets.UTF_8),
                    Base64.NO_WRAP,
                )
                setRequestProperty("Authorization", "Basic $credentials")
            }
            if (formBody != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            }
        }
        try {
            if (formBody != null) {
                connection.outputStream.use { it.write(formBody.toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val detail = runCatching {
                    JSONObject(text).optString("message")
                }.getOrNull()?.takeIf { it.isNotBlank() }
                throw DanbooruException(detail ?: "请求失败（HTTP $code）")
            }
            text
        } finally {
            connection.disconnect()
        }
    }
}
