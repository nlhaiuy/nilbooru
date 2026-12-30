package com.nlhaiuy.nilbooru

import android.content.Context
import androidx.paging.ExperimentalPagingApi
import androidx.paging.LoadType
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.paging.RemoteMediator
import androidx.paging.map
import androidx.room3.Dao
import androidx.room3.DaoReturnTypeConverters
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.immediateTransaction
import androidx.room3.migration.Migration
import androidx.room3.paging.PagingSourceDaoReturnTypeConverter
import androidx.room3.useWriterConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * 离线优先数据层（官方整套：Room + Paging 3 + RemoteMediator，
 * Now in Android 模式）：界面只读 Room，RemoteMediator 拉网络写库，
 * PagingSource 从 Room 分页读，loadState 管加载/错误/到底。
 * 标签中文库是独立库（tags-zh-room.db），本库 nilbooru-data.db
 * 只存应用数据，两者互不影响。
 *
 * 过期策略：feed 缓存 TTL 10 分钟，RemoteMediator.initialize 决定：
 * 无缓存或过期才首拉（LAUNCH_INITIAL_REFRESH），TTL 内切页/切回
 * 旧条件直接读 Room 不请求；下拉刷新走 REFRESH 强制重拉；
 * 冷启动先显示 Room 缓存，过期才后台刷新。断网保留缓存，错误进
 * loadState，界面有缓存时只提示不清空。
 *
 * 黑名单过滤在查询层：feed_posts.allTags 存空格包围的标签串，
 * 分页查询 NOT EXISTS 黑名单表，改黑名单 Room 自动失效分页源
 * 重查，不发网络请求。
 */

// ---- Room 实体（批2 的分组/保存搜索/黑名单表一并建好，避免二次迁移） ----

/**
 * 帖子分页表：一行一帖，cacheKey = 账号 + 查询串隔离，
 * position 是该条件下的顺序；(cacheKey, postId) 唯一去重
 * （热门排序翻页时同一帖可能重复出现）。
 */
@Entity(
    tableName = "feed_posts",
    primaryKeys = ["cacheKey", "position"],
    indices = [
        Index(value = ["cacheKey", "postId"], unique = true),
        Index(value = ["cacheKey"]),
    ],
)
data class FeedPostEntity(
    val cacheKey: String,
    val position: Int,
    val postId: Long,
    val postJson: String,
    /** 空格包围的全部标签串，黑名单查询层过滤用 instr 精确匹配。 */
    val allTags: String,
)

/** 每条 feed 的远程分页键：下一页页码（null=到底）与上次刷新时间。 */
@Entity(tableName = "feed_remote_keys")
data class FeedRemoteKeyEntity(
    @PrimaryKey val cacheKey: String,
    val nextPage: Int?,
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
    // true = newCount 只是下限（真实计数接口失败时按已抓页数计），界面显示「N+」
    val newCountLowerBound: Boolean = false,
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
@DaoReturnTypeConverters(PagingSourceDaoReturnTypeConverter::class)
interface DataDao {
    // feed 分页（Room 生成 PagingSource；黑名单在查询层过滤）
    @Query(
        "SELECT * FROM feed_posts WHERE cacheKey = :key AND NOT EXISTS (" +
            "SELECT 1 FROM blacklist WHERE instr(feed_posts.allTags, ' ' || blacklist.tag || ' ') > 0" +
            ") ORDER BY position",
    )
    fun feedPagingSource(key: String): PagingSource<Int, FeedPostEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFeedPosts(posts: List<FeedPostEntity>)

    @Query("SELECT postId FROM feed_posts WHERE cacheKey = :key")
    suspend fun feedPostIds(key: String): List<Long>

    @Query("SELECT MAX(position) FROM feed_posts WHERE cacheKey = :key")
    suspend fun feedMaxPosition(key: String): Int?

    @Query("DELETE FROM feed_posts WHERE cacheKey = :key")
    suspend fun deleteFeedPosts(key: String)

    @Query("SELECT * FROM feed_remote_keys WHERE cacheKey = :key")
    suspend fun feedRemoteKey(key: String): FeedRemoteKeyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFeedRemoteKey(entity: FeedRemoteKeyEntity)

    @Query("DELETE FROM feed_remote_keys WHERE cacheKey = :key")
    suspend fun deleteFeedRemoteKey(key: String)

    // cacheKey 形如 "账号\n查询"：取换行前段判账号归属（不用 LIKE，
    // 用户名含 _ 会被当通配符）
    @Query(
        "DELETE FROM feed_posts WHERE " +
            "substr(cacheKey, 1, instr(cacheKey, char(10)) - 1) != :auth",
    )
    suspend fun deleteFeedPostsOfOtherAccounts(auth: String)

    @Query(
        "DELETE FROM feed_remote_keys WHERE " +
            "substr(cacheKey, 1, instr(cacheKey, char(10)) - 1) != :auth",
    )
    suspend fun deleteFeedRemoteKeysOfOtherAccounts(auth: String)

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

    @Query("DELETE FROM fav_groups WHERE owner != :owner")
    suspend fun deleteGroupsOfOtherAccounts(owner: String)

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

    @Query("SELECT value FROM data_meta WHERE key = :key")
    fun observeMeta(key: String): Flow<String?>

    @Query(
        "SELECT COUNT(*) FROM saved_searches WHERE pendingCreate = 1 OR pendingDelete = 1",
    )
    fun observePendingSavedCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putMeta(entity: DataMetaEntity)
}

@Database(
    entities = [
        FeedPostEntity::class,
        FeedRemoteKeyEntity::class,
        FavGroupEntity::class,
        SavedSearchEntity::class,
        BlacklistEntity::class,
        DataMetaEntity::class,
    ],
    version = 3,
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

fun encodePost(post: Post): String = encodePosts(listOf(post))

fun decodePost(json: String): Post? = decodePosts(json).firstOrNull()

private fun Post.toEntity(cacheKey: String, position: Int) = FeedPostEntity(
    cacheKey = cacheKey,
    position = position,
    postId = id,
    postJson = encodePost(this),
    allTags = " " + (artistTags + copyrightTags + characterTags + generalTags + metaTags)
        .joinToString(" ") + " ",
)

// ---- Feed Paging（Room + RemoteMediator）----

/** feed 缓存键：账号 + 查询串。换账号/退出不串收藏等私有结果。 */
data class FeedKey(val authName: String, val tagsQuery: String) {
    val cacheKey: String get() = "$authName\n$tagsQuery"
}

const val FEED_TTL_MS = 10 * 60 * 1000L
const val FEED_PAGE_SIZE = 40

/**
 * 给一页新帖分配 position：先剔除已入库与页内重复的帖子，只给真正
 * 新帖按顺序分配连续 position（offset 起）。
 *
 * 根源问题：热门排序翻页时同一帖会在相邻页重复出现。旧接法按页内
 * 下标分配 position，重复帖被唯一索引 IGNORE 却占了位置留下空洞；
 * 下一页 offset=行数 < 已用最大 position+1，位置重叠，新帖被主键
 * 冲突 IGNORE 静默丢掉。只给新帖分配连续位置、offset 取现有
 * 最大 position+1（旧数据已有空洞也不重叠），新帖永不被丢。
 */
internal fun assignFeedPositions(
    existingIds: Set<Long>,
    incomingIds: List<Long>,
    offset: Int,
): List<Pair<Long, Int>> {
    val seen = existingIds.toMutableSet()
    val result = mutableListOf<Pair<Long, Int>>()
    for (id in incomingIds) {
        if (seen.add(id)) result += id to (offset + result.size)
    }
    return result
}

/**
 * feed 远程中介：只负责拉网络写 Room，不直接给界面数据。
 * REFRESH 拉第 1 页并整表替换该条件；APPEND 按远程键拉下一页追加；
 * PREPEND 无（只向下翻）。写库在 immediateTransaction 内，
 * 刷新失败不清空已有缓存。
 */
@OptIn(ExperimentalPagingApi::class)
class FeedRemoteMediator(
    private val key: FeedKey,
    private val db: DataDatabase,
    private val api: DanbooruApi,
    private val credentials: () -> Pair<String, String>?,
) : RemoteMediator<Int, FeedPostEntity>() {

    private val dao: DataDao get() = db.dataDao()

    override suspend fun initialize(): InitializeAction {
        val remoteKey = dao.feedRemoteKey(key.cacheKey)
        val fresh = remoteKey != null &&
            System.currentTimeMillis() - remoteKey.fetchedAt < FEED_TTL_MS
        return if (fresh) {
            InitializeAction.SKIP_INITIAL_REFRESH
        } else {
            InitializeAction.LAUNCH_INITIAL_REFRESH
        }
    }

    override suspend fun load(
        loadType: LoadType,
        state: PagingState<Int, FeedPostEntity>,
    ): MediatorResult {
        val page = when (loadType) {
            LoadType.REFRESH -> 1
            LoadType.PREPEND -> return MediatorResult.Success(endOfPaginationReached = true)
            LoadType.APPEND -> dao.feedRemoteKey(key.cacheKey)?.nextPage
                ?: return MediatorResult.Success(endOfPaginationReached = true)
        }
        return try {
            // 账号隔离：只用与本 feed cacheKey 同账号的凭据拉取。
            // 匿名 key 不带登录态（私有结果不进匿名缓存）；登录 key
            // 若账号已切换/退出则中止，不把旧账号结果写进旧 key，
            // 也不用新账号凭据冒充旧 key 拉取。
            val auth = credentials()?.takeIf { it.first == key.authName }
            if (key.authName.isNotEmpty() && auth == null) {
                return MediatorResult.Error(DanbooruException("账号已切换"))
            }
            val posts = api.fetchPosts(
                key.tagsQuery,
                page = page,
                limit = FEED_PAGE_SIZE,
                auth = auth,
            )
            val now = System.currentTimeMillis()
            db.useWriterConnection { connection ->
                connection.immediateTransaction {
                    val existingIds: Set<Long>
                    val offset: Int
                    if (loadType == LoadType.REFRESH) {
                        dao.deleteFeedPosts(key.cacheKey)
                        existingIds = emptySet()
                        offset = 0
                    } else {
                        existingIds = dao.feedPostIds(key.cacheKey).toSet()
                        offset = (dao.feedMaxPosition(key.cacheKey) ?: -1) + 1
                    }
                    val positionById = assignFeedPositions(
                        existingIds,
                        posts.map { it.id },
                        offset,
                    ).toMap()
                    dao.insertFeedPosts(
                        posts.mapNotNull { post ->
                            positionById[post.id]?.let { position ->
                                post.toEntity(key.cacheKey, position)
                            }
                        },
                    )
                    val previous = dao.feedRemoteKey(key.cacheKey)
                    dao.upsertFeedRemoteKey(
                        FeedRemoteKeyEntity(
                            cacheKey = key.cacheKey,
                            nextPage = if (posts.isEmpty()) null else page + 1,
                            // TTL 从上次 REFRESH 算，APPEND 不续期
                            fetchedAt = if (loadType == LoadType.REFRESH) {
                                now
                            } else {
                                previous?.fetchedAt ?: now
                            },
                        ),
                    )
                }
            }
            MediatorResult.Success(endOfPaginationReached = posts.isEmpty())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            MediatorResult.Error(e)
        }
    }
}

/** v1→v2：feed_cache 整表 JSON 换成 feed_posts 分页表 + 远程键表，其余表不动。 */
private val MIGRATION_1_2 = Migration(1, 2) { connection ->
    fun exec(sql: String) {
        val statement = connection.prepare(sql)
        try {
            statement.step()
        } finally {
            statement.close()
        }
    }
    exec("DROP TABLE IF EXISTS feed_cache")
    exec(
        "CREATE TABLE IF NOT EXISTS feed_posts (" +
            "cacheKey TEXT NOT NULL, position INTEGER NOT NULL, " +
            "postId INTEGER NOT NULL, postJson TEXT NOT NULL, allTags TEXT NOT NULL, " +
            "PRIMARY KEY(cacheKey, position))",
    )
    exec(
        "CREATE UNIQUE INDEX IF NOT EXISTS index_feed_posts_cacheKey_postId " +
            "ON feed_posts (cacheKey, postId)",
    )
    exec(
        "CREATE INDEX IF NOT EXISTS index_feed_posts_cacheKey " +
            "ON feed_posts (cacheKey)",
    )
    exec(
        "CREATE TABLE IF NOT EXISTS feed_remote_keys (" +
            "cacheKey TEXT NOT NULL, nextPage INTEGER, fetchedAt INTEGER NOT NULL, " +
            "PRIMARY KEY(cacheKey))",
    )
}

/** v2→v3：保存的搜索加角标下限标记列，其余表不动。 */
private val MIGRATION_2_3 = Migration(2, 3) { connection ->
    val statement = connection.prepare(
        "ALTER TABLE saved_searches ADD COLUMN newCountLowerBound INTEGER NOT NULL DEFAULT 0",
    )
    try {
        statement.step()
    } finally {
        statement.close()
    }
}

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
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
        .build()
    val dao: DataDao = db.dataDao()

    /**
     * Danbooru API 唯一入口：Repository 持有，界面只调 Repository
     * 方法，不直连 Api。凭据在此统一注入，界面不经手 api_key。
     */
    val api = DanbooruApi()

    // ---- 界面用的一次性查询/操作（凭据内部注入，协程取消直达 OkHttp）----

    suspend fun postCount(tagsQuery: String): Long? =
        api.fetchPostCount(tagsQuery, credentials())

    suspend fun relatedTags(seed: String): List<RelatedTag> = api.fetchRelatedTags(seed)

    suspend fun autocomplete(query: String): List<TagSuggestion> = api.autocomplete(query)

    suspend fun verifyLogin(name: String, key: String): String = api.verifyLogin(name, key)

    /** 当前账号是否已收藏；未登录返回 null。 */
    suspend fun isFavorited(postId: Long): Boolean? {
        val auth = credentials() ?: return null
        return api.isFavorited(postId, auth.first, auth)
    }

    /** 收藏/取消收藏并失效收藏流缓存。未登录抛 DanbooruException。 */
    suspend fun setFavorite(postId: Long, favorite: Boolean) {
        val auth = credentials() ?: throw DanbooruException("未登录")
        if (favorite) api.addFavorite(postId, auth) else api.removeFavorite(postId, auth)
        invalidateFeed("fav:${auth.first}")
    }

    suspend fun pools(poolIds: List<Long>): List<Pool> = api.fetchPools(poolIds)

    suspend fun comments(postId: Long): List<PostComment> = api.fetchComments(postId)

    suspend fun postComment(postId: Long, text: String) {
        val auth = credentials() ?: throw DanbooruException("未登录")
        api.postComment(postId, text, auth)
    }

    suspend fun similarPosts(postId: Long): List<Pair<Long, Double>> {
        val auth = credentials() ?: throw DanbooruException("未登录")
        return api.fetchSimilarPosts(postId, auth)
    }

    /**
     * 账号写操作互斥锁：分组改名/删除/加入移出/新建、保存搜索增删、
     * 黑名单推送、账号同步、分组刷新全部串行。连点/并发时后到操作
     * 等前一个完成再读本地最新状态，乐观更新的回滚不会互相覆盖。
     * 进程级共享：界面与 WorkManager 各建一个 DataRepository 实例，
     * 锁必须跨实例才真正串行。
     */
    internal val accountMutex: kotlinx.coroutines.sync.Mutex get() = sharedAccountMutex

    companion object {
        private val sharedAccountMutex = kotlinx.coroutines.sync.Mutex()
    }

    fun feedKey(tagsQuery: String): FeedKey =
        FeedKey(authName = credentials()?.first ?: "", tagsQuery = tagsQuery)

    /**
     * 一条 feed 的分页流：Room PagingSource 读本地，RemoteMediator 写库。
     * 切排序/筛选/搜索 = 换一条流，旧流由调用方 cachedIn 作用域作废，
     * 不存在手写守卫丢数据。
     */
    @OptIn(ExperimentalPagingApi::class)
    fun feedFlow(key: FeedKey): Flow<PagingData<Post>> = Pager(
        config = PagingConfig(
            pageSize = FEED_PAGE_SIZE,
            initialLoadSize = FEED_PAGE_SIZE,
            prefetchDistance = 12,
            enablePlaceholders = false,
        ),
        remoteMediator = FeedRemoteMediator(key, db, api, credentials),
        pagingSourceFactory = { dao.feedPagingSource(key.cacheKey) },
    ).flow.map { pagingData ->
        pagingData.map { entity ->
            // PagingData.map 不接受可空结果；解码失败（极少）用占位帖显示无预览
            decodePost(entity.postJson) ?: Post(
                id = entity.postId, rating = "", score = 0, favCount = 0,
                width = 1, height = 1, fileExt = "", fileSize = 0,
                previewUrl = null, largeUrl = null, fileUrl = null, source = null,
                createdAt = "", parentId = null, hasChildren = false,
                isDeleted = false, isBanned = false, artistTags = emptyList(),
                copyrightTags = emptyList(), characterTags = emptyList(),
                generalTags = emptyList(), metaTags = emptyList(),
                variants = emptyList(),
            )
        }
    }

    /**
     * 本地写操作后让某 feed 缓存失效（收藏切换/分组操作）：
     * 只删远程键不动帖子——当前显示的列表不被抽走（查看器翻页中
     * 收藏切换不跳位），下次切到该 feed 建新流时 initialize
     * 无远程键首拉 REFRESH 整表替换。不阻塞调用方。
     */
    /**
     * 账号隔离清理：退出/换账号时删其它账号的私有缓存——登录态
     * feed（收藏/分组等结果）与收藏分组表；保留 keepAuth 自己的
     * （退出时 keepAuth="" 只留匿名缓存）。黑名单/保存的搜索是
     * 本地数据（并集同步语义），不在此删，声明如此。
     * 与账号写操作同一把 Mutex 串行，不与在跑的同步交错。
     */
    suspend fun clearPrivateCache(keepAuth: String) {
        accountMutex.withLock {
            withContext(Dispatchers.IO) {
                db.useWriterConnection { connection ->
                    connection.immediateTransaction {
                        dao.deleteFeedPostsOfOtherAccounts(keepAuth)
                        dao.deleteFeedRemoteKeysOfOtherAccounts(keepAuth)
                        dao.deleteGroupsOfOtherAccounts(keepAuth)
                    }
                }
            }
        }
    }

    fun invalidateFeed(tagsQuery: String) {
        val key = feedKey(tagsQuery)
        scope.launch(Dispatchers.IO) {
            runCatching {
                dao.deleteFeedRemoteKey(key.cacheKey)
            }
        }
    }
}
