package com.nlhaiuy.nilbooru

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * 账号数据离线优先（批2）：收藏分组/保存的搜索/黑名单进 Room，
 * 界面读本地 Flow，账号同步写库。操作先改本地再推服务器：
 * - 保存搜索新增/删除推失败留 pending 标记，下次同步补推，界面不回滚；
 * - 黑名单推失败留 dirty 标记，同步时本地为准推服务器（不并集复活已删）；
 * - 分组改名/删除/加入移出推失败回滚本地并提示（分组是服务器实体）。
 * 角标检查限频 5 分钟，seen 记录在 Room。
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
    withContext(Dispatchers.IO) {
        val local = dao.groups(owner)
        val fetchedAt = local.maxOfOrNull { it.fetchedAt } ?: 0L
        if (!force && local.isNotEmpty() &&
            System.currentTimeMillis() - fetchedAt < GROUPS_TTL_MS
        ) {
            return@withContext true
        }
        try {
            val remote = DanbooruApi.fetchFavoriteGroups(owner)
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
): Result<Unit> = withContext(Dispatchers.IO) {
    val auth = credentials() ?: return@withContext Result.failure(Exception("未登录"))
    val before = dao.groups(owner).firstOrNull { it.id == groupId }
        ?: return@withContext Result.failure(Exception("分组不存在"))
    dao.upsertGroups(listOf(before.copy(name = name)))
    try {
        DanbooruApi.renameFavoriteGroup(groupId, name, auth.first, auth.second)
        Result.success(Unit)
    } catch (e: CancellationException) {
        dao.upsertGroups(listOf(before))
        throw e
    } catch (e: Exception) {
        dao.upsertGroups(listOf(before))
        Result.failure(e)
    }
}

suspend fun DataRepository.deleteGroup(owner: String, groupId: Long): Result<Unit> =
    withContext(Dispatchers.IO) {
        val auth = credentials() ?: return@withContext Result.failure(Exception("未登录"))
        val before = dao.groups(owner).firstOrNull { it.id == groupId }
            ?: return@withContext Result.failure(Exception("分组不存在"))
        dao.deleteGroup(owner, groupId)
        try {
            DanbooruApi.deleteFavoriteGroup(groupId, auth.first, auth.second)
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

/** 加入/移出分组：先本地改 postIds，推失败回滚。 */
suspend fun DataRepository.toggleGroupPost(
    owner: String,
    groupId: Long,
    postId: Long,
    joined: Boolean,
): Result<Unit> = withContext(Dispatchers.IO) {
    val auth = credentials() ?: return@withContext Result.failure(Exception("未登录"))
    val before = dao.groups(owner).firstOrNull { it.id == groupId }
        ?: return@withContext Result.failure(Exception("分组不存在"))
    val ids = before.postIdsJson.split(',').mapNotNull { it.toLongOrNull() }
    val updatedIds = if (joined) ids - postId else (ids + postId).distinct()
    dao.upsertGroups(listOf(before.copy(postIdsJson = updatedIds.joinToString(","))))
    try {
        if (joined) {
            DanbooruApi.removePostFromFavoriteGroup(groupId, postId, auth.first, auth.second)
        } else {
            DanbooruApi.addPostToFavoriteGroup(groupId, postId, auth.first, auth.second)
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

/** 新建分组并加入（同名复用现有，与原行为一致）。 */
suspend fun DataRepository.createGroupAndAdd(
    owner: String,
    name: String,
    postId: Long,
): Result<Unit> = withContext(Dispatchers.IO) {
    val auth = credentials() ?: return@withContext Result.failure(Exception("未登录"))
    try {
        val local = dao.groups(owner)
        val existing = local.firstOrNull { it.name.equals(name, ignoreCase = true) }
        if (existing != null) {
            val ids = existing.postIdsJson.split(',').mapNotNull { it.toLongOrNull() }
            if (postId !in ids) {
                DanbooruApi.addPostToFavoriteGroup(existing.id, postId, auth.first, auth.second)
                dao.upsertGroups(
                    listOf(
                        existing.copy(
                            postIdsJson = (ids + postId).joinToString(","),
                        ),
                    ),
                )
                invalidateFeed("favgroup:${existing.id}")
            }
        } else {
            val created = DanbooruApi.createFavoriteGroup(name, auth.first, auth.second)
            DanbooruApi.addPostToFavoriteGroup(created.id, postId, auth.first, auth.second)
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

// ---- 保存的搜索 ----

suspend fun DataRepository.addSavedSearch(query: String) = withContext(Dispatchers.IO) {
    val local = dao.savedSearches()
    if (local.any { it.query == query && !it.pendingDelete }) return@withContext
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
    if (auth != null) {
        runCatching { DanbooruApi.createSavedSearch(query, auth.first, auth.second) }
            .onSuccess { dao.upsertSavedSearch(entity.copy(pendingCreate = false)) }
    }
}

suspend fun DataRepository.deleteSavedSearch(query: String) = withContext(Dispatchers.IO) {
    val entity = dao.savedSearches().firstOrNull { it.query == query } ?: return@withContext
    val auth = credentials()
    if (auth == null) {
        dao.deleteSavedSearch(query)
        return@withContext
    }
    dao.upsertSavedSearch(entity.copy(pendingDelete = true))
    val deleted = runCatching {
        DanbooruApi.fetchSavedSearches(auth.first, auth.second)
            .filter { it.query == query }
            .forEach { DanbooruApi.deleteSavedSearch(it.id, auth.first, auth.second) }
    }.isSuccess
    if (deleted) dao.deleteSavedSearch(query)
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
                ),
            )
        }
    }

/** 角标检查：每条 5 分钟内不重查；失败也记检查时间，避免反复请求。 */
suspend fun DataRepository.checkSavedBadges() = withContext(Dispatchers.IO) {
    val auth = credentials()
    val now = System.currentTimeMillis()
    for (entity in dao.savedSearches()) {
        if (entity.pendingDelete) continue
        if (now - entity.badgeCheckedAt < BADGE_CHECK_INTERVAL_MS) continue
        val posts = runCatching {
            DanbooruApi.fetchPosts(
                entity.query,
                page = 1,
                limit = 20,
                login = auth?.first,
                apiKey = auth?.second,
            )
        }.getOrNull()
        val latest = posts?.maxOfOrNull { it.id }
        dao.upsertSavedSearch(
            when {
                latest == null -> entity.copy(badgeCheckedAt = now)
                entity.seenLatestId == null -> entity.copy(
                    seenLatestId = latest,
                    latestId = latest,
                    newCount = 0,
                    badgeCheckedAt = now,
                )
                else -> entity.copy(
                    latestId = latest,
                    newCount = posts.count { it.id > entity.seenLatestId },
                    badgeCheckedAt = now,
                )
            },
        )
    }
}

// ---- 黑名单 ----

suspend fun DataRepository.setBlacklist(tags: Set<String>) = withContext(Dispatchers.IO) {
    db.useWriterConnection { connection ->
        connection.immediateTransaction {
            dao.deleteAllBlacklist()
            dao.upsertBlacklist(tags.map { BlacklistEntity(it, dirty = true) })
            dao.putMeta(DataMetaEntity(META_BLACKLIST_DIRTY, "1"))
        }
    }
    pushBlacklist()
}

/** 推黑名单到账号；成功清 dirty，失败留标记下次同步补推。 */
private suspend fun DataRepository.pushBlacklist(): Boolean {
    val auth = credentials() ?: return false
    return try {
        val tags = dao.blacklist().map { it.tag }.toSet()
        val profile = DanbooruApi.fetchProfile(auth.first, auth.second)
        DanbooruApi.updateUser(
            profile.id,
            mapOf("blacklisted_tags" to tags.sorted().joinToString("\n")),
            auth.first,
            auth.second,
        )
        db.useWriterConnection { connection ->
            connection.immediateTransaction {
                dao.deleteAllBlacklist()
                dao.upsertBlacklist(tags.map { BlacklistEntity(it, dirty = false) })
                dao.putMeta(DataMetaEntity(META_BLACKLIST_DIRTY, "0"))
            }
        }
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }
}

// ---- 账号同步 ----

/**
 * 登录后同步：黑名单（本地 dirty 时本地为准，否则并集）、
 * 保存搜索（pending 补推 + 并集）。结果写 Room，界面读本地。
 */
suspend fun DataRepository.syncAccount(): Boolean = withContext(Dispatchers.IO) {
    val auth = credentials() ?: return@withContext false
    try {
        val profile = DanbooruApi.fetchProfile(auth.first, auth.second)
        // 黑名单
        if (dao.meta(META_BLACKLIST_DIRTY) == "1") {
            pushBlacklist()
        } else {
            val local = dao.blacklist().map { it.tag }.toSet()
            val merged = local + profile.blacklistedTags.toSet()
            db.useWriterConnection { connection ->
                connection.immediateTransaction {
                    dao.deleteAllBlacklist()
                    dao.upsertBlacklist(merged.map { BlacklistEntity(it, dirty = false) })
                }
            }
            if (merged != profile.blacklistedTags.toSet()) {
                DanbooruApi.updateUser(
                    profile.id,
                    mapOf("blacklisted_tags" to merged.sorted().joinToString("\n")),
                    auth.first,
                    auth.second,
                )
            }
        }
        // 保存的搜索
        val remote = DanbooruApi.fetchSavedSearches(auth.first, auth.second)
        val remoteByQuery = remote.associateBy { it.query }
        var nextIndex = (dao.savedSearches().maxOfOrNull { it.sortIndex } ?: -1) + 1
        for (entity in dao.savedSearches()) {
            when {
                entity.pendingDelete -> {
                    val ok = runCatching {
                        remote.filter { it.query == entity.query }.forEach {
                            DanbooruApi.deleteSavedSearch(it.id, auth.first, auth.second)
                        }
                    }.isSuccess
                    if (ok) dao.deleteSavedSearch(entity.query)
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
                    val ok = runCatching {
                        DanbooruApi.createSavedSearch(entity.query, auth.first, auth.second)
                    }.isSuccess
                    if (ok) dao.upsertSavedSearch(entity.copy(pendingCreate = false))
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
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }
}
