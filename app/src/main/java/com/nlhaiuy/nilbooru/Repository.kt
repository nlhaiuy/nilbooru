package com.nlhaiuy.nilbooru

import android.content.Context
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.AndroidSQLiteDriver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.mobilenativefoundation.store.store5.Fetcher
import org.mobilenativefoundation.store.store5.MemoryPolicy
import org.mobilenativefoundation.store.store5.SourceOfTruth
import org.mobilenativefoundation.store.store5.Store
import org.mobilenativefoundation.store.store5.StoreBuilder
import org.mobilenativefoundation.store.store5.StoreReadRequest
import org.mobilenativefoundation.store.store5.StoreReadResponse
import org.mobilenativefoundation.store.store5.Validator
import kotlin.time.Duration.Companion.minutes

/**
 * 离线优先数据层（Store5 + Room）：
 * 界面只读本地（Store 内存 / Room 磁盘），网络 Fetcher 写库后经
 * SourceOfTruth 读回。标签中文库是独立库（tags-zh-room.db），本库
 * nilbooru-data.db 只存应用数据，两者互不影响。
 *
 * 过期策略：feed 缓存 TTL 10 分钟（Validator + 内存策略同值）。
 * TTL 内切页/切回旧条件直接读缓存不请求；过期后读缓存并后台刷新
 * （stale-while-revalidate）；下拉刷新强制重拉；冷启动先缓存后刷新。
 */

// ---- Room 实体（批2 的分组/保存搜索/黑名单表一并建好，避免二次迁移） ----

@Entity(tableName = "feed_cache")
data class FeedCacheEntity(
    @PrimaryKey val cacheKey: String,
    val postsJson: String,
    val page: Int,
    val endReached: Boolean,
    val fetchedAt: Long,
)

@Entity(
    tableName = "fav_groups",
    primaryKeys = ["owner", "id"],
    indices = [Index(value = ["owner"])],
)
data class FavGroupEntity(
    val owner: String,
    val id: Long,
    val name: String,
    val postIdsJson: String,
    val sortIndex: Int,
    val fetchedAt: Long,
)

@Entity(tableName = "saved_searches")
data class SavedSearchEntity(
    @PrimaryKey val query: String,
    val remoteId: Long?,
    val seenLatestId: Long?,
    val latestId: Long?,
    val newCount: Int,
    val badgeCheckedAt: Long,
    val sortIndex: Int,
    // 本地新增/删除尚未推到账号（断网操作），下次同步补推
    val pendingCreate: Boolean,
    val pendingDelete: Boolean,
)

@Entity(tableName = "blacklist")
data class BlacklistEntity(
    @PrimaryKey val tag: String,
    // 本地改动尚未推到账号
    val dirty: Boolean,
)

@Entity(tableName = "data_meta")
data class DataMetaEntity(
    @PrimaryKey val key: String,
    val value: String,
)

@Dao
interface DataDao {
    // feed 缓存
    @Query("SELECT * FROM feed_cache WHERE cacheKey = :key")
    fun observeFeed(key: String): Flow<FeedCacheEntity?>

    @Query("SELECT * FROM feed_cache WHERE cacheKey = :key")
    suspend fun feed(key: String): FeedCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFeed(entity: FeedCacheEntity)

    @Query("DELETE FROM feed_cache WHERE cacheKey = :key")
    suspend fun deleteFeed(key: String)

    @Query("DELETE FROM feed_cache")
    suspend fun deleteAllFeeds()

    // 收藏分组
    @Query("SELECT * FROM fav_groups WHERE owner = :owner ORDER BY sortIndex")
    fun observeGroups(owner: String): Flow<List<FavGroupEntity>>

    @Query("SELECT * FROM fav_groups WHERE owner = :owner ORDER BY sortIndex")
    suspend fun groups(owner: String): List<FavGroupEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGroups(groups: List<FavGroupEntity>)

    @Query("DELETE FROM fav_groups WHERE owner = :owner")
    suspend fun deleteGroups(owner: String)

    @Query("DELETE FROM fav_groups WHERE owner = :owner AND id = :id")
    suspend fun deleteGroup(owner: String, id: Long)

    // 保存的搜索
    @Query("SELECT * FROM saved_searches ORDER BY sortIndex")
    fun observeSavedSearches(): Flow<List<SavedSearchEntity>>

    @Query("SELECT * FROM saved_searches ORDER BY sortIndex")
    suspend fun savedSearches(): List<SavedSearchEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSavedSearch(entity: SavedSearchEntity)

    @Query("DELETE FROM saved_searches WHERE query = :query")
    suspend fun deleteSavedSearch(query: String)

    // 黑名单
    @Query("SELECT * FROM blacklist ORDER BY tag")
    fun observeBlacklist(): Flow<List<BlacklistEntity>>

    @Query("SELECT * FROM blacklist ORDER BY tag")
    suspend fun blacklist(): List<BlacklistEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBlacklist(entries: List<BlacklistEntity>)

    @Query("DELETE FROM blacklist WHERE tag = :tag")
    suspend fun deleteBlacklistTag(tag: String)

    @Query("DELETE FROM blacklist")
    suspend fun deleteAllBlacklist()

    // 元数据（同步时间等）
    @Query("SELECT value FROM data_meta WHERE key = :key")
    suspend fun meta(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putMeta(entity: DataMetaEntity)
}

@Database(
    entities = [
        FeedCacheEntity::class,
        FavGroupEntity::class,
        SavedSearchEntity::class,
        BlacklistEntity::class,
        DataMetaEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class DataDatabase : RoomDatabase() {
    abstract fun dataDao(): DataDao
}

// ---- Post 序列化（Room 存 JSON 串，字段与 Post 一一对应） ----

fun encodePosts(posts: List<Post>): String {
    val array = JSONArray()
    for (post in posts) {
        val variants = JSONArray()
        for (variant in post.variants) {
            variants.put(
                JSONObject()
                    .put("type", variant.type)
                    .put("url", variant.url)
                    .put("width", variant.width)
                    .put("height", variant.height),
            )
        }
        array.put(
            JSONObject()
                .put("id", post.id)
                .put("rating", post.rating)
                .put("score", post.score)
                .put("favCount", post.favCount)
                .put("width", post.width)
                .put("height", post.height)
                .put("fileExt", post.fileExt)
                .put("fileSize", post.fileSize)
                .put("previewUrl", post.previewUrl ?: JSONObject.NULL)
                .put("largeUrl", post.largeUrl ?: JSONObject.NULL)
                .put("fileUrl", post.fileUrl ?: JSONObject.NULL)
                .put("source", post.source ?: JSONObject.NULL)
                .put("createdAt", post.createdAt)
                .put("parentId", post.parentId ?: JSONObject.NULL)
                .put("hasChildren", post.hasChildren)
                .put("isDeleted", post.isDeleted)
                .put("isBanned", post.isBanned)
                .put("artistTags", post.artistTags.joinToString(" "))
                .put("copyrightTags", post.copyrightTags.joinToString(" "))
                .put("characterTags", post.characterTags.joinToString(" "))
                .put("generalTags", post.generalTags.joinToString(" "))
                .put("metaTags", post.metaTags.joinToString(" "))
                .put("variants", variants)
                .put("poolIds", post.poolIds.joinToString(",")),
        )
    }
    return array.toString()
}

private fun JSONObject.optStringOrNullValue(key: String): String? =
    (opt(key) as? String)?.takeIf { it.isNotBlank() }

fun decodePosts(json: String): List<Post> {
    val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
    return (0 until array.length()).mapNotNull { i ->
        val item = array.optJSONObject(i) ?: return@mapNotNull null
        val variantArray = item.optJSONArray("variants")
        val variants = if (variantArray == null) {
            emptyList()
        } else {
            (0 until variantArray.length()).mapNotNull { j ->
                val v = variantArray.optJSONObject(j) ?: return@mapNotNull null
                Variant(
                    type = v.optString("type"),
                    url = v.optString("url"),
                    width = v.optInt("width"),
                    height = v.optInt("height"),
                )
            }
        }
        fun tags(key: String): List<String> =
            item.optString(key).split(' ').filter { it.isNotBlank() }
        Post(
            id = item.optLong("id"),
            rating = item.optString("rating"),
            score = item.optInt("score"),
            favCount = item.optInt("favCount"),
            width = item.optInt("width"),
            height = item.optInt("height"),
            fileExt = item.optString("fileExt"),
            fileSize = item.optLong("fileSize"),
            previewUrl = item.optStringOrNullValue("previewUrl"),
            largeUrl = item.optStringOrNullValue("largeUrl"),
            fileUrl = item.optStringOrNullValue("fileUrl"),
            source = item.optStringOrNullValue("source"),
            createdAt = item.optString("createdAt"),
            parentId = if (item.has("parentId") && !item.isNull("parentId")) {
                item.optLong("parentId")
            } else {
                null
            },
            hasChildren = item.optBoolean("hasChildren"),
            isDeleted = item.optBoolean("isDeleted"),
            isBanned = item.optBoolean("isBanned"),
            artistTags = tags("artistTags"),
            copyrightTags = tags("copyrightTags"),
            characterTags = tags("characterTags"),
            generalTags = tags("generalTags"),
            metaTags = tags("metaTags"),
            variants = variants,
            poolIds = item.optString("poolIds").split(',')
                .mapNotNull { it.toLongOrNull() },
        )
    }
}

// ---- Feed Store ----

/** feed 缓存键：账号 + 查询串。换账号/退出不串收藏等私有结果。 */
data class FeedKey(val authName: String, val tagsQuery: String) {
    val cacheKey: String get() = "$authName\n$tagsQuery"
}

data class CachedFeed(
    val posts: List<Post>,
    val page: Int,
    val endReached: Boolean,
    val fetchedAt: Long,
)

/**
 * 是否接受一份 feed 数据：分页写库后旧内存值可能迟到，同 key 内只接受不旧于
 * 当前的数据；跨 key（切排序/筛选/页）fetchedAt 不可比，新条件缓存更早也要接受。
 */
fun shouldAcceptFeed(cachedKey: FeedKey?, cached: CachedFeed?, key: FeedKey, feed: CachedFeed): Boolean =
    cached == null || cachedKey != key || feed.fetchedAt >= cached.fetchedAt

const val FEED_TTL_MS = 10 * 60 * 1000L
const val FEED_PAGE_SIZE = 40

class DataRepository(
    context: Context,
    private val scope: CoroutineScope,
    internal val credentials: () -> Pair<String, String>?,
) {
    val db: DataDatabase = Room.databaseBuilder(
        context.applicationContext,
        DataDatabase::class.java,
        "nilbooru-data.db",
    )
        .setDriver(AndroidSQLiteDriver())
        .build()
    val dao: DataDao = db.dataDao()

    private val feedStore: Store<FeedKey, CachedFeed> = StoreBuilder.from(
        fetcher = Fetcher.of { key: FeedKey ->
            val auth = credentials()
            val posts = withContext(Dispatchers.IO) {
                DanbooruApi.fetchPosts(
                    key.tagsQuery,
                    page = 1,
                    limit = FEED_PAGE_SIZE,
                    login = auth?.first,
                    apiKey = auth?.second,
                )
            }
            CachedFeed(
                posts = posts,
                page = 1,
                endReached = posts.isEmpty(),
                fetchedAt = System.currentTimeMillis(),
            )
        },
        sourceOfTruth = SourceOfTruth.of(
            reader = { key: FeedKey ->
                dao.observeFeed(key.cacheKey).map { entity ->
                    entity?.let {
                        CachedFeed(
                            posts = decodePosts(it.postsJson),
                            page = it.page,
                            endReached = it.endReached,
                            fetchedAt = it.fetchedAt,
                        )
                    }
                }
            },
            writer = { key: FeedKey, feed: CachedFeed ->
                dao.upsertFeed(
                    FeedCacheEntity(
                        cacheKey = key.cacheKey,
                        postsJson = encodePosts(feed.posts),
                        page = feed.page,
                        endReached = feed.endReached,
                        fetchedAt = feed.fetchedAt,
                    ),
                )
            },
            delete = { key: FeedKey -> dao.deleteFeed(key.cacheKey) },
            deleteAll = { dao.deleteAllFeeds() },
        ),
    )
        .validator(Validator.by { feed: CachedFeed ->
            System.currentTimeMillis() - feed.fetchedAt < FEED_TTL_MS
        })
        .cachePolicy(
            MemoryPolicy.builder<FeedKey, CachedFeed>()
                .setExpireAfterWrite(10.minutes)
                .setMaxSize(50)
                .build(),
        )
        .scope(scope)
        .build()

    fun feedKey(tagsQuery: String): FeedKey =
        FeedKey(authName = credentials()?.first ?: "", tagsQuery = tagsQuery)

    /**
     * 读 feed：先发缓存（内存/Room），refresh 或缓存过期时后台拉取写库再发。
     * 断网时缓存照常发出，错误随后到达，调用方保留缓存只提示。
     */
    fun streamFeed(
        key: FeedKey,
        refresh: Boolean,
    ): Flow<StoreReadResponse<CachedFeed>> =
        feedStore.stream(StoreReadRequest.cached(key, refresh = refresh))

    /**
     * 分页追加：拉下一页与缓存合并去重后整表写回 Room，
     * SourceOfTruth 读流随即发出新列表。返回合并结果。
     */
    suspend fun loadMoreFeed(key: FeedKey, current: CachedFeed): CachedFeed {
        val auth = credentials()
        val nextPage = current.page + 1
        val result = withContext(Dispatchers.IO) {
            DanbooruApi.fetchPosts(
                key.tagsQuery,
                page = nextPage,
                limit = FEED_PAGE_SIZE,
                login = auth?.first,
                apiKey = auth?.second,
            )
        }
        val knownIds = current.posts.map { it.id }.toHashSet()
        val merged = CachedFeed(
            posts = current.posts + result.filter { it.id !in knownIds },
            page = nextPage,
            endReached = result.isEmpty(),
            fetchedAt = System.currentTimeMillis(),
        )
        dao.upsertFeed(
            FeedCacheEntity(
                cacheKey = key.cacheKey,
                postsJson = encodePosts(merged.posts),
                page = merged.page,
                endReached = merged.endReached,
                fetchedAt = merged.fetchedAt,
            ),
        )
        return merged
    }

    /** 本地写操作后让某 feed 缓存失效（如下次进收藏重拉），不阻塞调用方。 */
    fun invalidateFeed(tagsQuery: String) {
        val key = feedKey(tagsQuery)
        scope.launch(Dispatchers.IO) {
            runCatching { feedStore.clear(key) }
        }
    }
}
