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
import androidx.room3.ColumnTypeConverter
import androidx.room3.ColumnTypeConverters
import androidx.room3.Dao
import androidx.room3.DaoReturnTypeConverters
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.Upsert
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

/**
 * 取消安全的 runCatching：标准 runCatching 会把 CancellationException
 * 也包成 Result.failure，协程被取消后代码继续跑、继续写库。
 * 数据层包 suspend 调用的地方一律用这个：取消直达调用方重抛，
 * 其余异常才转 Result。纯逻辑，可单测。
 */
internal suspend inline fun <T> runCatchingCancellable(
    block: suspend () -> T,
): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    Result.failure(e)
}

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
 * 黑名单过滤在查询层：feed_post_tags 关系表存每帖标签，分页查询
 * NOT EXISTS 关系表 JOIN 黑名单表（索引命中，不再 instr 全表扫
 * 描），改黑名单 Room 自动失效分页源重查，不发网络请求。
 */

// ---- Room 实体（批2 的分组/保存搜索/黑名单表一并建好，避免二次迁移） ----

/**
 * 帖子分页表：一行一帖、字段结构化成列（不再整帖 JSON blob
 * 手写编解码），cacheKey = 账号 + 查询串隔离，position 是该
 * 条件下的顺序；(cacheKey, postId) 唯一去重（热门排序翻页时
 * 同一帖可能重复出现）。标签五列 List<String>、poolIds
 * List<Long>，经 [StorageConverters] 落 TEXT 列（Danbooru 标签
 * 本身无空格，空格/逗号分隔无歧义，存储格式与旧版一致故迁移
 * 不动这两类列）；图片 variant 只存用到的五档 URL 列（variant
 * 宽高全应用未用，不存，声明如此）。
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
    val sampleUrl: String?,
    val url720: String?,
    val url360: String?,
    val url180: String?,
    val originalVariantUrl: String?,
    val poolIds: List<Long>,
)

/**
 * 每帖标签关系表（黑名单查询层过滤）：一行一标签，FK 指向
 * feed_posts 唯一索引 (cacheKey, postId)，帖子删除级联删标签行；
 * tag 索引供黑名单 JOIN 命中。写入与 feed_posts 同事务
 * （FeedRemoteMediator），不留只有帖没有标签的中间态。
 */
@Entity(
    tableName = "feed_post_tags",
    primaryKeys = ["cacheKey", "postId", "tag"],
    indices = [
        Index(value = ["cacheKey", "postId"]),
        Index(value = ["tag"]),
    ],
    foreignKeys = [
        ForeignKey(
            entity = FeedPostEntity::class,
            parentColumns = ["cacheKey", "postId"],
            childColumns = ["cacheKey", "postId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class FeedPostTagEntity(
    val cacheKey: String,
    val postId: Long,
    val tag: String,
)

/**
 * List 列类型转换（官方 @ColumnTypeConverter）：标签空格分隔、
 * id 逗号分隔，与旧手写拼接存储格式逐字一致，v4→v5 迁移不动
 * 这些列、旧数据直接可读。空串读回空表，不造空标签。
 */
object StorageConverters {
    @ColumnTypeConverter
    fun tagsToString(tags: List<String>): String = tags.joinToString(" ")

    @ColumnTypeConverter
    fun stringToTags(raw: String): List<String> =
        raw.split(' ').filter { it.isNotBlank() }

    @ColumnTypeConverter
    fun idsToString(ids: List<Long>): String = ids.joinToString(",")

    @ColumnTypeConverter
    fun stringToIds(raw: String): List<Long> =
        raw.split(',').mapNotNull { it.toLongOrNull() }
}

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
    val postIds: List<Long>,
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

/**
 * 应用数据单行状态表（替代旧 data_meta key/value 串表）：字段
 * 类型化，id 恒 1。legacyImported = 旧 Prefs 黑名单/保存搜索已
 * 导入 Room；blacklistDirty = 黑名单本地改动未推到账号。
 */
@Entity(tableName = "data_state")
data class DataStateEntity(
    @PrimaryKey val id: Int = 1,
    val legacyImported: Boolean = false,
    val blacklistDirty: Boolean = false,
)

@Dao
@DaoReturnTypeConverters(PagingSourceDaoReturnTypeConverter::class)
interface DataDao {
    // feed 分页（Room 生成 PagingSource；黑名单在查询层过滤）
    // 结构损坏行（id/尺寸非法）查询层过滤不显示，清理时删行，不造假帖
    @Query(
        "SELECT * FROM feed_posts WHERE cacheKey = :key " +
            "AND postId > 0 AND width > 0 AND height > 0 AND NOT EXISTS (" +
            "SELECT 1 FROM feed_post_tags JOIN blacklist " +
            "ON blacklist.tag = feed_post_tags.tag " +
            "WHERE feed_post_tags.cacheKey = feed_posts.cacheKey " +
            "AND feed_post_tags.postId = feed_posts.postId" +
            ") ORDER BY position",
    )
    fun feedPagingSource(key: String): PagingSource<Int, FeedPostEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFeedPosts(posts: List<FeedPostEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFeedPostTags(tags: List<FeedPostTagEntity>)

    @Query("DELETE FROM feed_post_tags WHERE cacheKey = :key")
    suspend fun deleteFeedPostTags(key: String)

    // 孤儿标签行清理（FK 级联的兜底：外键未启用时也不留残行）
    @Query(
        "DELETE FROM feed_post_tags WHERE NOT EXISTS (" +
            "SELECT 1 FROM feed_posts " +
            "WHERE feed_posts.cacheKey = feed_post_tags.cacheKey " +
            "AND feed_posts.postId = feed_post_tags.postId)",
    )
    suspend fun deleteOrphanFeedPostTags()

    @Query("SELECT postId FROM feed_posts WHERE cacheKey = :key")
    suspend fun feedPostIds(key: String): List<Long>

    @Query("SELECT MAX(position) FROM feed_posts WHERE cacheKey = :key")
    suspend fun feedMaxPosition(key: String): Int?

    @Query("DELETE FROM feed_posts WHERE cacheKey = :key")
    suspend fun deleteFeedPosts(key: String)

    @Query("SELECT * FROM feed_remote_keys WHERE cacheKey = :key")
    suspend fun feedRemoteKey(key: String): FeedRemoteKeyEntity?

    @Upsert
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

    @Upsert
    suspend fun upsertGroups(groups: List<FavGroupEntity>)

    @Query("DELETE FROM fav_groups WHERE owner = :owner")
    suspend fun deleteGroups(owner: String)

    @Query("DELETE FROM fav_groups WHERE owner = :owner AND id = :id")
    suspend fun deleteGroup(owner: String, id: Long)

    @Query("DELETE FROM fav_groups WHERE owner != :owner")
    suspend fun deleteGroupsOfOtherAccounts(owner: String)

    // feed 缓存清理：过期 key 的帖子与远程键、超容量时最旧 key
    @Query(
        "DELETE FROM feed_posts WHERE cacheKey IN " +
            "(SELECT cacheKey FROM feed_remote_keys WHERE fetchedAt < :cutoff)",
    )
    suspend fun deleteStaleFeedPosts(cutoff: Long)

    @Query("DELETE FROM feed_remote_keys WHERE fetchedAt < :cutoff")
    suspend fun deleteStaleFeedRemoteKeys(cutoff: Long)

    @Query(
        "DELETE FROM feed_posts WHERE cacheKey IN " +
            "(SELECT cacheKey FROM feed_remote_keys ORDER BY fetchedAt DESC LIMIT -1 OFFSET :keep)",
    )
    suspend fun deleteOverflowFeedPosts(keep: Int)

    @Query(
        "DELETE FROM feed_remote_keys WHERE cacheKey IN " +
            "(SELECT cacheKey FROM feed_remote_keys ORDER BY fetchedAt DESC LIMIT -1 OFFSET :keep)",
    )
    suspend fun deleteOverflowFeedRemoteKeys(keep: Int)

    // 结构损坏行清理（id/尺寸非法），与读侧跳过同一判定
    @Query("DELETE FROM feed_posts WHERE postId <= 0 OR width <= 0 OR height <= 0")
    suspend fun deleteInvalidFeedPosts()

    // 保存的搜索
    @Query("SELECT * FROM saved_searches ORDER BY sortIndex")
    fun observeSavedSearches(): Flow<List<SavedSearchEntity>>

    @Query("SELECT * FROM saved_searches ORDER BY sortIndex")
    suspend fun savedSearches(): List<SavedSearchEntity>

    @Upsert
    suspend fun upsertSavedSearch(entity: SavedSearchEntity)

    @Query("DELETE FROM saved_searches WHERE query = :query")
    suspend fun deleteSavedSearch(query: String)

    // 黑名单
    @Query("SELECT * FROM blacklist ORDER BY tag")
    fun observeBlacklist(): Flow<List<BlacklistEntity>>

    @Query("SELECT * FROM blacklist ORDER BY tag")
    suspend fun blacklist(): List<BlacklistEntity>

    @Upsert
    suspend fun upsertBlacklist(entries: List<BlacklistEntity>)

    @Query("DELETE FROM blacklist WHERE tag = :tag")
    suspend fun deleteBlacklistTag(tag: String)

    @Query("DELETE FROM blacklist")
    suspend fun deleteAllBlacklist()

    // 单行状态（旧导入标记/黑名单 dirty，类型化字段）
    @Query("SELECT * FROM data_state WHERE id = 1")
    suspend fun dataState(): DataStateEntity?

    @Query("SELECT * FROM data_state WHERE id = 1")
    fun observeDataState(): Flow<DataStateEntity?>

    @Query(
        "SELECT COUNT(*) FROM saved_searches WHERE pendingCreate = 1 OR pendingDelete = 1",
    )
    fun observePendingSavedCount(): Flow<Int>

    @Upsert
    suspend fun upsertDataState(entity: DataStateEntity)
}

@Database(
    entities = [
        FeedPostEntity::class,
        FeedPostTagEntity::class,
        FeedRemoteKeyEntity::class,
        FavGroupEntity::class,
        SavedSearchEntity::class,
        BlacklistEntity::class,
        DataStateEntity::class,
    ],
    version = 5,
    exportSchema = true,
)
@ColumnTypeConverters(StorageConverters::class)
abstract class DataDatabase : RoomDatabase() {
    abstract fun dataDao(): DataDao
}

// ---- Post <-> 结构化实体 ----

internal fun Post.toFeedEntity(cacheKey: String, position: Int) = FeedPostEntity(
    cacheKey = cacheKey,
    position = position,
    postId = id,
    rating = rating,
    score = score,
    favCount = favCount,
    width = width,
    height = height,
    fileExt = fileExt,
    fileSize = fileSize,
    previewUrl = previewUrl,
    largeUrl = largeUrl,
    fileUrl = fileUrl,
    source = source,
    createdAt = createdAt,
    parentId = parentId,
    hasChildren = hasChildren,
    isDeleted = isDeleted,
    isBanned = isBanned,
    artistTags = artistTags,
    copyrightTags = copyrightTags,
    characterTags = characterTags,
    generalTags = generalTags,
    metaTags = metaTags,
    sampleUrl = variantUrl("sample"),
    url720 = variantUrl("720x720"),
    url360 = variantUrl("360x360"),
    url180 = variantUrl("180x180"),
    originalVariantUrl = variantUrl("original"),
    poolIds = poolIds,
)

/** 本帖全部标签的关系表行（五分类合并去重，黑名单过滤用）。 */
internal fun Post.toFeedTagEntities(cacheKey: String): List<FeedPostTagEntity> =
    (artistTags + copyrightTags + characterTags + generalTags + metaTags)
        .distinct()
        .map { tag -> FeedPostTagEntity(cacheKey = cacheKey, postId = id, tag = tag) }

/** 结构完整性判定：查询层过滤与清理删行共用同一条件。 */
internal fun FeedPostEntity.isValid(): Boolean =
    postId > 0 && width > 0 && height > 0

/**
 * 实体 -> Post。调用方（分页查询）已过滤损坏行；这里 require
 * 兜底，损坏行绝不造假帖占位显示。
 */
internal fun FeedPostEntity.toPost(): Post {
    require(isValid()) { "损坏的 feed 行 postId=$postId ${width}x$height" }
    fun variant(type: String, url: String?): Variant? =
        url?.takeIf { it.isNotBlank() }?.let { Variant(type, it, 0, 0) }
    return Post(
        id = postId,
        rating = rating,
        score = score,
        favCount = favCount,
        width = width,
        height = height,
        fileExt = fileExt,
        fileSize = fileSize,
        previewUrl = previewUrl,
        largeUrl = largeUrl,
        fileUrl = fileUrl,
        source = source,
        createdAt = createdAt,
        parentId = parentId,
        hasChildren = hasChildren,
        isDeleted = isDeleted,
        isBanned = isBanned,
        artistTags = artistTags,
        copyrightTags = copyrightTags,
        characterTags = characterTags,
        generalTags = generalTags,
        metaTags = metaTags,
        variants = listOfNotNull(
            variant("sample", sampleUrl),
            variant("720x720", url720),
            variant("360x360", url360),
            variant("180x180", url180),
            variant("original", originalVariantUrl),
        ),
        poolIds = poolIds,
    )
}

// ---- Feed Paging（Room + RemoteMediator）----

/** feed 缓存键：账号 + 查询串。换账号/退出不串收藏等私有结果。 */
data class FeedKey(val authName: String, val tagsQuery: String) {
    val cacheKey: String get() = "$authName\n$tagsQuery"
}

const val FEED_TTL_MS = 10 * 60 * 1000L
const val FEED_PAGE_SIZE = 40
/** feed 缓存最长保留 7 天（自上次 REFRESH 起），超期整条清理。 */
const val FEED_CACHE_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
/** feed 缓存最多保留 30 条条件（图库/搜索/分组），超限删最旧。 */
const val FEED_CACHE_MAX_KEYS = 30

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
                        dao.deleteFeedPostTags(key.cacheKey)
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
                    val inserted = posts.filter { it.id in positionById }
                    dao.insertFeedPosts(
                        inserted.map { post ->
                            post.toFeedEntity(
                                key.cacheKey,
                                positionById.getValue(post.id),
                            )
                        },
                    )
                    // 标签关系行与帖子同事务写入，黑名单过滤恒有据
                    dao.insertFeedPostTags(
                        inserted.flatMap { it.toFeedTagEntities(key.cacheKey) },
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

/** v3→v4：feed_posts 整帖 JSON blob 换结构化列。feed 是缓存，旧缓存清掉重拉（声明），分组/保存搜索/黑名单表不动。 */
private val MIGRATION_3_4 = Migration(3, 4) { connection ->
    fun exec(sql: String) {
        val statement = connection.prepare(sql)
        try {
            statement.step()
        } finally {
            statement.close()
        }
    }
    exec("DROP TABLE IF EXISTS feed_posts")
    exec("DROP TABLE IF EXISTS feed_remote_keys")
    exec(
        "CREATE TABLE IF NOT EXISTS feed_posts (" +
            "cacheKey TEXT NOT NULL, position INTEGER NOT NULL, " +
            "postId INTEGER NOT NULL, rating TEXT NOT NULL, score INTEGER NOT NULL, " +
            "favCount INTEGER NOT NULL, width INTEGER NOT NULL, height INTEGER NOT NULL, " +
            "fileExt TEXT NOT NULL, fileSize INTEGER NOT NULL, previewUrl TEXT, " +
            "largeUrl TEXT, fileUrl TEXT, source TEXT, createdAt TEXT NOT NULL, " +
            "parentId INTEGER, hasChildren INTEGER NOT NULL, isDeleted INTEGER NOT NULL, " +
            "isBanned INTEGER NOT NULL, artistTags TEXT NOT NULL, copyrightTags TEXT NOT NULL, " +
            "characterTags TEXT NOT NULL, generalTags TEXT NOT NULL, metaTags TEXT NOT NULL, " +
            "sampleUrl TEXT, url720 TEXT, url360 TEXT, url180 TEXT, originalVariantUrl TEXT, " +
            "poolIds TEXT NOT NULL, allTags TEXT NOT NULL, " +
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


/**
 * v4→v5 迁移语句（数据变形，官方指南此类用手动 Migration 不用
 * AutoMigration；语句抽常量表，JVM 单测用 sqlite-jdbc 真跑同一份）：
 * ① feed_posts 重建去 allTags 列（不用 DROP COLUMN，兼容旧 SQLite；
 *    标签/poolIds 列存储格式不变，List converter 直接读旧值）；
 * ② feed_post_tags 关系表由五列标签递归拆分填充（去重）；
 * ③ fav_groups.postIdsJson 改名 postIds（List<Long> converter）；
 * ④ data_meta 串表搬进 data_state 类型化单行表后删旧表。
 * 分组/保存搜索/黑名单数据原样保留。
 */
internal val MIGRATION_4_5_STATEMENTS = listOf(
    "CREATE TABLE IF NOT EXISTS feed_posts_new (" +
        "cacheKey TEXT NOT NULL, position INTEGER NOT NULL, " +
        "postId INTEGER NOT NULL, rating TEXT NOT NULL, score INTEGER NOT NULL, " +
        "favCount INTEGER NOT NULL, width INTEGER NOT NULL, height INTEGER NOT NULL, " +
        "fileExt TEXT NOT NULL, fileSize INTEGER NOT NULL, previewUrl TEXT, " +
        "largeUrl TEXT, fileUrl TEXT, source TEXT, createdAt TEXT NOT NULL, " +
        "parentId INTEGER, hasChildren INTEGER NOT NULL, isDeleted INTEGER NOT NULL, " +
        "isBanned INTEGER NOT NULL, artistTags TEXT NOT NULL, copyrightTags TEXT NOT NULL, " +
        "characterTags TEXT NOT NULL, generalTags TEXT NOT NULL, metaTags TEXT NOT NULL, " +
        "sampleUrl TEXT, url720 TEXT, url360 TEXT, url180 TEXT, originalVariantUrl TEXT, " +
        "poolIds TEXT NOT NULL, " +
        "PRIMARY KEY(cacheKey, position))",
    "INSERT INTO feed_posts_new (cacheKey, position, postId, rating, score, favCount, " +
        "width, height, fileExt, fileSize, previewUrl, largeUrl, fileUrl, source, " +
        "createdAt, parentId, hasChildren, isDeleted, isBanned, artistTags, " +
        "copyrightTags, characterTags, generalTags, metaTags, sampleUrl, url720, " +
        "url360, url180, originalVariantUrl, poolIds) " +
        "SELECT cacheKey, position, postId, rating, score, favCount, width, height, " +
        "fileExt, fileSize, previewUrl, largeUrl, fileUrl, source, createdAt, " +
        "parentId, hasChildren, isDeleted, isBanned, artistTags, copyrightTags, " +
        "characterTags, generalTags, metaTags, sampleUrl, url720, url360, url180, " +
        "originalVariantUrl, poolIds FROM feed_posts",
    "DROP TABLE feed_posts",
    "ALTER TABLE feed_posts_new RENAME TO feed_posts",
    "CREATE UNIQUE INDEX IF NOT EXISTS index_feed_posts_cacheKey_postId " +
        "ON feed_posts (cacheKey, postId)",
    "CREATE INDEX IF NOT EXISTS index_feed_posts_cacheKey ON feed_posts (cacheKey)",
    "CREATE TABLE IF NOT EXISTS feed_post_tags (" +
        "cacheKey TEXT NOT NULL, postId INTEGER NOT NULL, tag TEXT NOT NULL, " +
        "PRIMARY KEY(cacheKey, postId, tag), " +
        "FOREIGN KEY(cacheKey, postId) REFERENCES feed_posts(cacheKey, postId) " +
        "ON DELETE CASCADE)",
    "CREATE INDEX IF NOT EXISTS index_feed_post_tags_cacheKey_postId " +
        "ON feed_post_tags (cacheKey, postId)",
    "CREATE INDEX IF NOT EXISTS index_feed_post_tags_tag ON feed_post_tags (tag)",
    "WITH RECURSIVE parts(cacheKey, postId, tag, rest) AS (" +
        "SELECT cacheKey, postId, '', trim(artistTags || ' ' || copyrightTags || ' ' || " +
        "characterTags || ' ' || generalTags || ' ' || metaTags) || ' ' FROM feed_posts " +
        "UNION ALL " +
        "SELECT cacheKey, postId, substr(rest, 1, instr(rest, ' ') - 1), " +
        "ltrim(substr(rest, instr(rest, ' ') + 1)) FROM parts WHERE rest <> '') " +
        "INSERT OR IGNORE INTO feed_post_tags (cacheKey, postId, tag) " +
        "SELECT cacheKey, postId, tag FROM parts WHERE tag <> ''",
    "ALTER TABLE fav_groups RENAME COLUMN postIdsJson TO postIds",
    "CREATE TABLE IF NOT EXISTS data_state (" +
        "id INTEGER NOT NULL, legacyImported INTEGER NOT NULL, " +
        "blacklistDirty INTEGER NOT NULL, PRIMARY KEY(id))",
    "INSERT INTO data_state (id, legacyImported, blacklistDirty) SELECT 1, " +
        "COALESCE((SELECT value = '1' FROM data_meta WHERE key = 'legacy_imported'), 0), " +
        "COALESCE((SELECT value = '1' FROM data_meta WHERE key = 'blacklist_dirty'), 0)",
    "DROP TABLE data_meta",
)

private val MIGRATION_4_5 = Migration(4, 5) { connection ->
    for (sql in MIGRATION_4_5_STATEMENTS) {
        val statement = connection.prepare(sql)
        try {
            statement.step()
        } finally {
            statement.close()
        }
    }
}

class DataRepository(
    context: Context,
    private val scope: CoroutineScope,
    internal val credentials: () -> Pair<String, String>?,
) {
    // 每进程单例共用（官方接法）：ViewModel 与 WorkManager 各建
    // DataRepository 时拿到同一个 Room 实例，失效通知/写连接只有
    // 一份，不再靠 enableMultiInstanceInvalidation 跨实例同步
    val db: DataDatabase = database(context)
    val dao: DataDao = db.dataDao()

    /**
     * Danbooru API 唯一入口：Repository 持有，界面只调 Repository
     * 方法，不直连 Api。凭据在此统一注入，界面不经手 api_key。
     */
    val api = DanbooruApi()

    // ---- 界面用的一次性查询/操作（凭据内部注入，协程取消直达 OkHttp）----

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

    suspend fun ugoiraFrameDelays(postId: Long): List<Int> =
        api.fetchUgoiraFrameDelays(postId, credentials())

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

        @Volatile
        private var sharedDatabase: DataDatabase? = null

        private fun database(context: Context): DataDatabase =
            sharedDatabase ?: synchronized(this) {
                sharedDatabase ?: Room.databaseBuilder(
                    context.applicationContext,
                    DataDatabase::class.java,
                    "nilbooru-data.db",
                )
                    .setDriver(AndroidSQLiteDriver())
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .build()
                    .also { sharedDatabase = it }
            }
    }

    fun feedKey(tagsQuery: String): FeedKey =
        FeedKey(authName = credentials()?.first ?: "", tagsQuery = tagsQuery)

    /**
     * 一条 feed 的分页流：Room PagingSource 读本地，RemoteMediator 写库。
     * 切排序/筛选/搜索 = 换一条流，旧流由调用方 cachedIn 作用域作废，
     * 不存在手写守卫丢数据。
     */
    @OptIn(ExperimentalPagingApi::class)
    fun feedFlow(key: FeedKey): Flow<PagingData<Post>> {
        pruneFeedCache()
        return Pager(
            config = PagingConfig(
                // pageSize = Danbooru 单页条数，RemoteMediator 一页
                // 网络请求正好填一页（官方：pageSize 是单次加载量）
                pageSize = FEED_PAGE_SIZE,
                // initialLoadSize 用官方默认 3*pageSize：Room 写库
                // （APPEND/黑名单变化）使 PagingSource 失效重建时，
                // 新一代以锚点为中心一次载入 3 页，条目数不回落
                // 到 1 页、滚动位置不跳（探针 2026-12-31：曾设
                // =pageSize，滑动中条目数 120->40、index 51->12）
                // prefetchDistance 官方默认 = pageSize；网格 2 列，
                // 距尾 20 条（约 10 行）开始 APPEND，网络一页 40 条
                // 到达前不触底，又不像 40 那样过早请求（自估，声明）
                prefetchDistance = FEED_PAGE_SIZE / 2,
                // maxSize 限内存中保留页数（官方推荐设上限防无限
                // 增长）：10 页 = 400 帖，超出页从内存丢弃、回滚时
                // 从 Room 重读；须 >= pageSize + 2*prefetchDistance
                maxSize = FEED_PAGE_SIZE * 10,
                enablePlaceholders = false,
            ),
            remoteMediator = FeedRemoteMediator(key, db, api, credentials),
            pagingSourceFactory = { dao.feedPagingSource(key.cacheKey) },
        ).flow.map { pagingData ->
            pagingData.map { entity -> entity.toPost() }
        }
    }

    /**
     * feed 缓存清理策略：远程键 fetchedAt 超 7 天的 feed 整条删；
     * feed key 总数超 30 时按 fetchedAt 删最旧（LRU）；结构损坏
     * 行删。建 feed 流时后台跑，不阻塞界面。当前正在看的 feed
     * fetchedAt 最新，不会被清。invalidateFeed 只删远程键的帖子
     * 无远程键、不参与过期判定，靠账号清理/容量上限回收（声明）。
     */
    private fun pruneFeedCache() {
        scope.launch(Dispatchers.IO) {
            runCatchingCancellable {
                val cutoff = System.currentTimeMillis() - FEED_CACHE_MAX_AGE_MS
                db.useWriterConnection { connection ->
                    connection.immediateTransaction {
                        dao.deleteInvalidFeedPosts()
                        dao.deleteStaleFeedPosts(cutoff)
                        dao.deleteStaleFeedRemoteKeys(cutoff)
                        dao.deleteOverflowFeedPosts(FEED_CACHE_MAX_KEYS)
                        dao.deleteOverflowFeedRemoteKeys(FEED_CACHE_MAX_KEYS)
                        dao.deleteOrphanFeedPostTags()
                    }
                }
            }
        }
    }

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
                        dao.deleteOrphanFeedPostTags()
                    }
                }
            }
        }
    }

    fun invalidateFeed(tagsQuery: String) {
        val key = feedKey(tagsQuery)
        scope.launch(Dispatchers.IO) {
            runCatchingCancellable {
                dao.deleteFeedRemoteKey(key.cacheKey)
            }
        }
    }
}
