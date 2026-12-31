package com.nlhaiuy.nilbooru

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import kotlinx.coroutines.CancellationException
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 账号数据离线优先：收藏分组/保存的搜索/黑名单进 Room，
 * 界面读本地 Flow，账号同步写库。操作先改本地再推服务器：
 * - 保存搜索新增/删除推失败留 pending 标记，WorkManager 联网补推，
 *   界面不回滚，待补推数在界面横幅可见；
 * - 黑名单推失败留 dirty 标记，同步时本地为准推服务器（不并集复活已删）；
 * - 分组改名/删除/加入移出推失败回滚本地并提示（分组是服务器实体）。
 * 全部账号写操作经进程级 Mutex 串行（见 DataRepository.accountMutex），
 * 连点/并发不互相回滚；远程列表分页拉全（limit 只是单页上限）。
 * 角标检查限频 5 分钟，seen 记录在 Room；检查失败不记已检查。
 */

const val BADGE_CHECK_INTERVAL_MS = 5 * 60 * 1000L
const val GROUPS_TTL_MS = 10 * 60 * 1000L
private const val META_LEGACY_IMPORTED = "legacy_imported"
private const val META_BLACKLIST_DIRTY = "blacklist_dirty"

private fun FavGroupEntity.toGroup(): FavoriteGroup {
    val ids = postIdsJson.split(',').mapNotNull { it.toLongOrNull() }
    return FavoriteGroup(id = id, name = name, postCount = ids.size, postIds = ids)
}

private fun FavoriteGroup.toEntity(owner: String, sortIndex: Int, fetchedAt: Long) =
    FavGroupEntity(
        owner = owner,
        id = id,
        name = name,
        postIdsJson = postIds.joinToString(","),
        sortIndex = sortIndex,
        fetchedAt = fetchedAt,
    )

// ---- 读本地 ----

fun DataRepository.observeGroups(owner: String): Flow<List<FavoriteGroup>> =
    dao.observeGroups(owner).map { list -> list.map { it.toGroup() } }

fun DataRepository.observeSavedSearches(): Flow<List<SavedSearchEntity>> =
    dao.observeSavedSearches().map { list -> list.filter { !it.pendingDelete } }

fun DataRepository.observeBlacklist(): Flow<Set<String>> =
    dao.observeBlacklist().map { list -> list.map { it.tag }.toSet() }

/** 待补推项数：保存搜索 pending 条数 + 黑名单 dirty（算 1 项）。 */
fun DataRepository.observeSyncPendingCount(): Flow<Int> =
    combine(
        dao.observePendingSavedCount(),
        dao.observeMeta(META_BLACKLIST_DIRTY),
    ) { savedPending, blacklistDirty ->
        savedPending + if (blacklistDirty == "1") 1 else 0
    }

// ---- 旧 Prefs 数据一次性导入 Room ----

suspend fun DataRepository.importLegacy(
    blacklist: Set<String>,
    savedSearches: List<String>,
    seen: Map<String, Long>,
) = withContext(Dispatchers.IO) {
    if (dao.meta(META_LEGACY_IMPORTED) == "1") return@withContext
    db.useWriterConnection { connection ->
        connection.immediateTransaction {
            if (dao.blacklist().isEmpty() && blacklist.isNotEmpty()) {
                dao.upsertBlacklist(blacklist.map { BlacklistEntity(it, dirty = false) })
            }
            if (dao.savedSearches().isEmpty() && savedSearches.isNotEmpty()) {
                savedSearches.forEachIndexed { index, query ->
                    dao.upsertSavedSearch(
                        SavedSearchEntity(
                            query = query,
                            remoteId = null,
                            seenLatestId = seen[query],
                            latestId = null,
                            newCount = 0,
                            badgeCheckedAt = 0L,
                            sortIndex = index,
                            pendingCreate = false,
                            pendingDelete = false,
                        ),
                    )
                }
            }
            dao.putMeta(DataMetaEntity(META_LEGACY_IMPORTED, "1"))
        }
    }
}

// ---- 收藏分组 ----

/** 分组过期（10 分钟）或强制时拉取写库；失败保留本地返回 false。 */
suspend fun DataRepository.refreshGroups(owner: String, force: Boolean = false): Boolean =
    accountMutex.withLock { refreshGroupsLocked(owner, force) }

private suspend fun DataRepository.refreshGroupsLocked(
    owner: String,
    force: Boolean,
): Boolean = withContext(Dispatchers.IO) {
    // 换账号后旧界面的刷新不写：owner 必须与当前凭据一致
    if (credentials()?.first != owner) return@withContext false
    val local = dao.groups(owner)
    val fetchedAt = local.maxOfOrNull { it.fetchedAt } ?: 0L
    if (!force && local.isNotEmpty() &&
        System.currentTimeMillis() - fetchedAt < GROUPS_TTL_MS
    ) {
        return@withContext true
    }
    try {
        val remote = api.fetchFavoriteGroups(owner)
        val now = System.currentTimeMillis()
        db.useWriterConnection { connection ->
            connection.immediateTransaction {
                dao.deleteGroups(owner)
                dao.upsertGroups(
                    remote.mapIndexed { index, group ->
                        group.toEntity(owner, index, now)
                    },
                )
            }
        }
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }
}

suspend fun DataRepository.renameGroup(
    owner: String,
    groupId: Long,
    name: String,
): Result<Unit> = accountMutex.withLock {
    withContext(Dispatchers.IO) {
        val auth = credentials()?.takeIf { it.first == owner }
            ?: return@withContext Result.failure(Exception("未登录或账号已切换"))
        val groups = dao.groups(owner)
        val before = groups.firstOrNull { it.id == groupId }
            ?: return@withContext Result.failure(Exception("分组不存在"))
        // 同名不建重名：与其它分组重名直接拒绝，不乐观更新
        if (groups.any { it.id != groupId && it.name.equals(name, ignoreCase = true) }) {
            return@withContext Result.failure(Exception("已有同名分组「$name」"))
        }
        dao.upsertGroups(listOf(before.copy(name = name)))
        try {
            api.renameFavoriteGroup(groupId, name, auth)
            Result.success(Unit)
        } catch (e: CancellationException) {
            dao.upsertGroups(listOf(before))
            throw e
        } catch (e: Exception) {
            dao.upsertGroups(listOf(before))
            Result.failure(e)
        }
    }
}

suspend fun DataRepository.deleteGroup(owner: String, groupId: Long): Result<Unit> =
    accountMutex.withLock {
        withContext(Dispatchers.IO) {
            val auth = credentials()?.takeIf { it.first == owner }
            ?: return@withContext Result.failure(Exception("未登录或账号已切换"))
            val before = dao.groups(owner).firstOrNull { it.id == groupId }
                ?: return@withContext Result.failure(Exception("分组不存在"))
            dao.deleteGroup(owner, groupId)
            try {
                api.deleteFavoriteGroup(groupId, auth)
                invalidateFeed("favgroup:$groupId")
                Result.success(Unit)
            } catch (e: CancellationException) {
                dao.upsertGroups(listOf(before))
                throw e
            } catch (e: Exception) {
                dao.upsertGroups(listOf(before))
                Result.failure(e)
            }
        }
    }

/** 加入/移出分组：先本地改 postIds，推失败回滚。Mutex 串行，连点不互相回滚。 */
suspend fun DataRepository.toggleGroupPost(
    owner: String,
    groupId: Long,
    postId: Long,
    joined: Boolean,
): Result<Unit> = accountMutex.withLock {
    withContext(Dispatchers.IO) {
        val auth = credentials()?.takeIf { it.first == owner }
            ?: return@withContext Result.failure(Exception("未登录或账号已切换"))
        val before = dao.groups(owner).firstOrNull { it.id == groupId }
            ?: return@withContext Result.failure(Exception("分组不存在"))
        val ids = before.postIdsJson.split(',').mapNotNull { it.toLongOrNull() }
        val updatedIds = if (joined) ids - postId else (ids + postId).distinct()
        dao.upsertGroups(listOf(before.copy(postIdsJson = updatedIds.joinToString(","))))
        try {
            if (joined) {
                api.removePostFromFavoriteGroup(groupId, postId, auth)
            } else {
                api.addPostToFavoriteGroup(groupId, postId, auth)
            }
            invalidateFeed("favgroup:$groupId")
            Result.success(Unit)
        } catch (e: CancellationException) {
            dao.upsertGroups(listOf(before))
            throw e
        } catch (e: Exception) {
            dao.upsertGroups(listOf(before))
            Result.failure(e)
        }
    }
}

/**
 * 新建分组并加入，原子语义：
 * 1. 先强制刷新远程分组（分页拉全），同名已存在则复用加入，不建重名；
 * 2. 新建时同一请求带 post_ids，建组+加帖一个请求完成；
 * 3. 若服务端忽略 post_ids（返回空组），补 add_post，仍失败则删掉
 *    刚建的空组补偿回滚，不留孤儿；
 * 4. 创建请求本身失败（如同名冲突）时再拉远程确认同名组，存在则复用。
 * 全程 Mutex 串行，连点新建不会建出两个同名组。
 */
suspend fun DataRepository.createGroupAndAdd(
    owner: String,
    name: String,
    postId: Long,
): Result<Unit> = accountMutex.withLock {
    withContext(Dispatchers.IO) {
        val auth = credentials()?.takeIf { it.first == owner }
            ?: return@withContext Result.failure(Exception("未登录或账号已切换"))
        try {
            refreshGroupsLocked(owner, force = true)
            val local = dao.groups(owner)
            val existing = local.firstOrNull { it.name.equals(name, ignoreCase = true) }
            if (existing != null) {
                val ids = existing.postIdsJson.split(',').mapNotNull { it.toLongOrNull() }
                if (postId !in ids) {
                    api.addPostToFavoriteGroup(existing.id, postId, auth)
                    dao.upsertGroups(
                        listOf(
                            existing.copy(
                                postIdsJson = (ids + postId).joinToString(","),
                            ),
                        ),
                    )
                    invalidateFeed("favgroup:${existing.id}")
                }
                return@withContext Result.success(Unit)
            }
            val created = try {
                api.createFavoriteGroup(name, auth, postId = postId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 可能与远程同名冲突（刷新后又被别处建了）：拉远程确认后复用
                val remoteSameName = runCatchingCancellable {
                    api.fetchFavoriteGroups(owner)
                        .firstOrNull { it.name.equals(name, ignoreCase = true) }
                }.getOrNull() ?: throw e
                if (postId !in remoteSameName.postIds) {
                    api.addPostToFavoriteGroup(remoteSameName.id, postId, auth)
                }
                dao.upsertGroups(
                    listOf(
                        remoteSameName.copy(
                            postIds = (remoteSameName.postIds + postId).distinct(),
                            postCount = (remoteSameName.postIds + postId).distinct().size,
                        ).toEntity(owner, local.size, System.currentTimeMillis()),
                    ),
                )
                invalidateFeed("favgroup:${remoteSameName.id}")
                return@withContext Result.success(Unit)
            }
            if (postId in created.postIds) {
                dao.upsertGroups(
                    listOf(created.toEntity(owner, local.size, System.currentTimeMillis())),
                )
            } else {
                // 服务端没带上 post_ids：补加帖，失败删空组补偿，不留孤儿
                try {
                    api.addPostToFavoriteGroup(created.id, postId, auth)
                } catch (e: CancellationException) {
                    // 补偿删除在取消后也要真发出去：NonCancellable 包住，
                    // 否则 suspend 调用在已取消协程里立即抛、空组留孤儿
                    withContext(NonCancellable) {
                        runCatchingCancellable {
                            api.deleteFavoriteGroup(created.id, auth)
                        }
                    }
                    throw e
                } catch (e: Exception) {
                    runCatchingCancellable {
                        api.deleteFavoriteGroup(created.id, auth)
                    }
                    throw e
                }
                dao.upsertGroups(
                    listOf(
                        created.copy(postIds = listOf(postId), postCount = 1)
                            .toEntity(owner, local.size, System.currentTimeMillis()),
                    ),
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

// ---- 保存的搜索 ----

/** 新增保存搜索；返回 true = 尚未推到账号（pending，待补推）。 */
suspend fun DataRepository.addSavedSearch(query: String): Boolean =
    accountMutex.withLock {
        withContext(Dispatchers.IO) {
            val local = dao.savedSearches()
            if (local.any { it.query == query && !it.pendingDelete }) {
                return@withContext local.first { it.query == query }.pendingCreate
            }
            val auth = credentials()
            val entity = SavedSearchEntity(
                query = query,
                remoteId = null,
                seenLatestId = null,
                latestId = null,
                newCount = 0,
                badgeCheckedAt = 0L,
                sortIndex = (local.maxOfOrNull { it.sortIndex } ?: -1) + 1,
                pendingCreate = auth != null,
                pendingDelete = false,
            )
            dao.upsertSavedSearch(entity)
            if (auth == null) return@withContext false
            val pushed = runCatchingCancellable {
                api.createSavedSearch(query, auth)
            }.isSuccess
            // 推完发现已换账号：不标已推，留 pending 给新账号同步判定
            if (pushed && credentials() == auth) {
                dao.upsertSavedSearch(entity.copy(pendingCreate = false))
            }
            !pushed
        }
    }

/** 删除保存搜索；返回 true = 尚未推到账号（pendingDelete，待补推）。 */
suspend fun DataRepository.deleteSavedSearch(query: String): Boolean =
    accountMutex.withLock {
        withContext(Dispatchers.IO) {
            val entity = dao.savedSearches().firstOrNull { it.query == query }
                ?: return@withContext false
            val auth = credentials()
            if (auth == null) {
                dao.deleteSavedSearch(query)
                return@withContext false
            }
            dao.upsertSavedSearch(entity.copy(pendingDelete = true))
            val deleted = runCatchingCancellable {
                api.fetchSavedSearches(auth)
                    .filter { it.query == query }
                    .forEach { api.deleteSavedSearch(it.id, auth) }
            }.isSuccess
            if (deleted && credentials() == auth) dao.deleteSavedSearch(query)
            !deleted || credentials() != auth
        }
    }

suspend fun DataRepository.markSavedSeen(query: String, latestId: Long) =
    withContext(Dispatchers.IO) {
        val entity = dao.savedSearches().firstOrNull { it.query == query }
            ?: return@withContext
        if ((entity.seenLatestId ?: 0L) < latestId || entity.newCount != 0) {
            dao.upsertSavedSearch(
                entity.copy(
                    seenLatestId = maxOf(entity.seenLatestId ?: 0L, latestId),
                    newCount = 0,
                    newCountLowerBound = false,
                ),
            )
        }
    }

/**
 * 角标结果合并（纯逻辑，可单测）：检查期间用户可能已点开标记已看，
 * 写回时以本地最新 seen 为准重算，不把已清的角标复活。
 * exactCount 非 null 是计数接口的真实新帖数；null 时按已抓页内
 * 计数，抓满一页且全是新帖则只是下限（lowerBound=true，显示「N+」）。
 */
internal fun badgeResult(
    current: SavedSearchEntity,
    latestId: Long,
    pageNewCount: Int,
    pageFull: Boolean,
    exactCount: Long?,
    now: Long,
): SavedSearchEntity {
    val seen = current.seenLatestId
    return when {
        seen == null -> current.copy(
            seenLatestId = latestId,
            latestId = latestId,
            newCount = 0,
            newCountLowerBound = false,
            badgeCheckedAt = now,
        )
        latestId <= seen -> current.copy(
            latestId = maxOf(current.latestId ?: latestId, latestId),
            newCount = 0,
            newCountLowerBound = false,
            badgeCheckedAt = now,
        )
        exactCount != null -> current.copy(
            latestId = latestId,
            newCount = exactCount.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
            newCountLowerBound = false,
            badgeCheckedAt = now,
        )
        else -> current.copy(
            latestId = latestId,
            newCount = pageNewCount,
            newCountLowerBound = pageFull && pageNewCount >= BADGE_PAGE_SIZE,
            badgeCheckedAt = now,
        )
    }
}

const val BADGE_PAGE_SIZE = 20

/**
 * 角标检查：每条 5 分钟内不重查。失败不记已检查（badgeCheckedAt
 * 不动，下次进收藏页立即重试，不被限频吞掉）；成功但无帖记已检查。
 * 新帖数优先计数接口（query + id:>seen 的真实 count），计数失败
 * 才按已抓 20 条计并标下限，界面显示「20+」如实声明是下限。
 */
suspend fun DataRepository.checkSavedBadges() = withContext(Dispatchers.IO) {
    val auth = credentials()
    val now = System.currentTimeMillis()
    for (entity in dao.savedSearches()) {
        if (entity.pendingDelete) continue
        if (now - entity.badgeCheckedAt < BADGE_CHECK_INTERVAL_MS) continue
        val posts = try {
            api.fetchPosts(entity.query, page = 1, limit = BADGE_PAGE_SIZE, auth = auth)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null // 失败：不写 badgeCheckedAt，下次可立即重试
        } ?: continue
        val latest = posts.maxOfOrNull { it.id }
        // 写回前重读本地最新行，合并期间的已看标记
        val current = dao.savedSearches().firstOrNull { it.query == entity.query }
            ?: continue
        if (current.pendingDelete) continue
        if (latest == null) {
            dao.upsertSavedSearch(current.copy(badgeCheckedAt = now))
            continue
        }
        val seen = current.seenLatestId
        val exactCount = if (seen != null && latest > seen) {
            runCatchingCancellable {
                api.fetchPostCount("${entity.query} id:>$seen", auth = auth)
            }.getOrNull()
        } else {
            null
        }
        dao.upsertSavedSearch(
            badgeResult(
                current = current,
                latestId = latest,
                pageNewCount = if (seen == null) 0 else posts.count { it.id > seen },
                pageFull = posts.size >= BADGE_PAGE_SIZE,
                exactCount = exactCount,
                now = now,
            ),
        )
    }
}

// ---- 黑名单 ----

/** 设置黑名单；返回 true = 已推到账号（或未登录只存本地）。 */
suspend fun DataRepository.setBlacklist(tags: Set<String>): Boolean =
    accountMutex.withLock {
        withContext(Dispatchers.IO) {
            db.useWriterConnection { connection ->
                connection.immediateTransaction {
                    dao.deleteAllBlacklist()
                    dao.upsertBlacklist(tags.map { BlacklistEntity(it, dirty = true) })
                    dao.putMeta(DataMetaEntity(META_BLACKLIST_DIRTY, "1"))
                }
            }
            if (credentials() == null) {
                // 未登录只存本地，清 dirty 不算待补推；登录同步时并集推上
                db.useWriterConnection { connection ->
                    connection.immediateTransaction {
                        dao.deleteAllBlacklist()
                        dao.upsertBlacklist(tags.map { BlacklistEntity(it, dirty = false) })
                        dao.putMeta(DataMetaEntity(META_BLACKLIST_DIRTY, "0"))
                    }
                }
                true
            } else {
                pushBlacklistLocked() == null
            }
        }
    }

/**
 * 推黑名单到账号；成功清 dirty 返回 null，失败留标记待补推并返回
 * 错误（供同步分类可重试/不可重试）。调用方须持 accountMutex。
 */
private suspend fun DataRepository.pushBlacklistLocked(): Throwable? {
    val auth = credentials() ?: return DanbooruException("未登录")
    return try {
        val tags = dao.blacklist().map { it.tag }.toSet()
        val profile = api.fetchProfile(auth)
        api.updateUser(
            profile.id,
            mapOf("blacklisted_tags" to tags.sorted().joinToString("\n")),
            auth,
        )
        if (credentials() != auth) return DanbooruException("账号已切换")
        db.useWriterConnection { connection ->
            connection.immediateTransaction {
                dao.deleteAllBlacklist()
                dao.upsertBlacklist(tags.map { BlacklistEntity(it, dirty = false) })
                dao.putMeta(DataMetaEntity(META_BLACKLIST_DIRTY, "0"))
            }
        }
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        e
    }
}

// ---- 账号同步 ----

/**
 * 账号同步结果分类（WorkManager 官方语义）：成功 / 可重试失败
 * （网络 IO、HTTP 429/408/5xx，退避后重试有意义）/ 不可重试失败
 * （401/403 等其余 4xx、未登录、账号切换，重试不会变好，Worker
 * 直接 failure() 不无限重试；pending 留本地，界面横幅可见，
 * 重新登录/手动同步再推）。
 */
sealed interface SyncOutcome {
    data object Success : SyncOutcome
    data class Retryable(val error: Throwable) : SyncOutcome
    data class Permanent(val error: Throwable) : SyncOutcome
}

/** 同步错误是否可重试。纯逻辑，可单测。 */
internal fun syncErrorIsRetryable(error: Throwable): Boolean = when (error) {
    is IOException -> true
    is DanbooruException -> error.httpCode?.let { code ->
        code == 429 || code == 408 || code in 500..599
    } ?: false
    else -> false
}

private fun syncOutcomeOf(errors: List<Throwable>): SyncOutcome = when {
    errors.isEmpty() -> SyncOutcome.Success
    else -> errors.firstOrNull { syncErrorIsRetryable(it) }
        ?.let { SyncOutcome.Retryable(it) }
        ?: SyncOutcome.Permanent(errors.first())
}

/**
 * 登录后同步：黑名单（本地 dirty 时本地为准，否则并集）、
 * 保存搜索（pending 补推 + 并集）。结果写 Room，界面读本地。
 * 任一步失败/仍有 pending 返回分类失败（界面可见；可重试才排
 * WorkManager 退避补推），不静默报成功。远程列表分页拉全，
 * 截断不参与判定。取消直达重抛，不转失败继续写库。
 */
suspend fun DataRepository.syncAccount(): SyncOutcome = accountMutex.withLock {
    withContext(Dispatchers.IO) {
        val auth = credentials()
            ?: return@withContext SyncOutcome.Permanent(DanbooruException("未登录"))
        val errors = mutableListOf<Throwable>()
        try {
            val profile = api.fetchProfile(auth)
            // 同步中途换账号：旧账号数据不串写，整轮中止等新账号同步
            if (credentials() != auth) {
                return@withContext SyncOutcome.Permanent(
                    DanbooruException("账号已切换"),
                )
            }
            // 黑名单
            if (dao.meta(META_BLACKLIST_DIRTY) == "1") {
                pushBlacklistLocked()?.let { errors += it }
            } else {
                val local = dao.blacklist().map { it.tag }.toSet()
                val remoteTags = profile.blacklistedTags.toSet()
                val merged = local + remoteTags
                // 先推后写、只写一次：黑名单表在 feed 分页查询里，
                // 任何写入都使 PagingSource 失效重建，滑动中跳位；
                // 无变化（本地=合并=远程）不写表
                var pushed = merged == remoteTags
                if (!pushed) {
                    val result = runCatchingCancellable {
                        api.updateUser(
                            profile.id,
                            mapOf(
                                "blacklisted_tags" to merged.sorted().joinToString("\n"),
                            ),
                            auth,
                        )
                    }
                    pushed = result.isSuccess
                    result.exceptionOrNull()?.let { errors += it }
                }
                if (merged != local || !pushed) {
                    db.useWriterConnection { connection ->
                        connection.immediateTransaction {
                            dao.deleteAllBlacklist()
                            dao.upsertBlacklist(
                                merged.map { BlacklistEntity(it, dirty = !pushed) },
                            )
                            // 推失败 dirty=1 留待补推，不会因本地已合并
                            // 就误判已同步
                            dao.putMeta(
                                DataMetaEntity(
                                    META_BLACKLIST_DIRTY,
                                    if (pushed) "0" else "1",
                                ),
                            )
                        }
                    }
                }
            }
            if (credentials() != auth) {
                return@withContext SyncOutcome.Permanent(
                    DanbooruException("账号已切换"),
                )
            }
            // 保存的搜索（远程分页拉全）
            val remote = api.fetchSavedSearches(auth)
            if (credentials() != auth) {
                return@withContext SyncOutcome.Permanent(
                    DanbooruException("账号已切换"),
                )
            }
            val remoteByQuery = remote.associateBy { it.query }
            var nextIndex = (dao.savedSearches().maxOfOrNull { it.sortIndex } ?: -1) + 1
            for (entity in dao.savedSearches()) {
                when {
                    entity.pendingDelete -> {
                        val result = runCatchingCancellable {
                            remote.filter { it.query == entity.query }.forEach {
                                api.deleteSavedSearch(it.id, auth)
                            }
                        }
                        if (result.isSuccess) {
                            dao.deleteSavedSearch(entity.query)
                        } else {
                            result.exceptionOrNull()?.let { errors += it }
                        }
                    }
                    entity.query in remoteByQuery -> {
                        dao.upsertSavedSearch(
                            entity.copy(
                                remoteId = remoteByQuery.getValue(entity.query).id,
                                pendingCreate = false,
                            ),
                        )
                    }
                    else -> {
                        // 本地独有（pending 或旧并集语义）：推到账号
                        val result = runCatchingCancellable {
                            api.createSavedSearch(entity.query, auth)
                        }
                        if (result.isSuccess) {
                            dao.upsertSavedSearch(entity.copy(pendingCreate = false))
                        } else {
                            result.exceptionOrNull()?.let { errors += it }
                        }
                    }
                }
            }
            val localQueries = dao.savedSearches().map { it.query }.toSet()
            for (item in remote) {
                if (item.query !in localQueries) {
                    dao.upsertSavedSearch(
                        SavedSearchEntity(
                            query = item.query,
                            remoteId = item.id,
                            seenLatestId = null,
                            latestId = null,
                            newCount = 0,
                            badgeCheckedAt = 0L,
                            sortIndex = nextIndex++,
                            pendingCreate = false,
                            pendingDelete = false,
                        ),
                    )
                }
            }
            syncOutcomeOf(errors)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            syncOutcomeOf(errors + e)
        }
    }
}
