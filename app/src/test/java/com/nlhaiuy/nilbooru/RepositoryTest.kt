package com.nlhaiuy.nilbooru

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class RepositoryTest {

    @Test
    fun feedEntityRoundTrip() {
        val post = Post(
            id = 123L,
            rating = "g",
            score = 10,
            favCount = 20,
            width = 1000,
            height = 1500,
            fileExt = "jpg",
            fileSize = 999L,
            previewUrl = "https://example.com/p.jpg",
            largeUrl = null,
            fileUrl = "https://example.com/f.jpg",
            source = null,
            createdAt = "2026-12-30T00:00:00+09:00",
            parentId = 42L,
            hasChildren = true,
            isDeleted = false,
            isBanned = false,
            artistTags = listOf("some_artist"),
            copyrightTags = listOf("vocaloid"),
            characterTags = listOf("hatsune_miku"),
            generalTags = listOf("1girl", "solo"),
            metaTags = listOf("highres"),
            variants = listOf(Variant("sample", "https://example.com/s.jpg", 850, 1275)),
            poolIds = listOf(7L, 8L),
        )
        // 结构化实体往返：variant 只保留五档 URL（宽高不存，声明），
        // 其余字段一一对应
        val restored = post.toFeedEntity("key", 0).toPost()
        assertEquals(post.copy(variants = listOf(Variant("sample", "https://example.com/s.jpg", 0, 0))), restored)
    }

    @Test
    fun feedKeySeparatesAccounts() {
        val anon = FeedKey("", "fav:someone")
        val user = FeedKey("someone", "fav:someone")
        assertEquals(false, anon.cacheKey == user.cacheKey)
    }

    @Test
    fun feedPositionsSkipDuplicatesWithoutGaps() {
        // 热门翻页重复：第二页含第一页已有的 3、4，第三页含第二页的 6；
        // 只给新帖分配连续 position，offset（行数）永不与已用位置重叠，
        // 新帖不被主键冲突静默丢掉。
        val page1 = assignFeedPositions(emptySet(), listOf(1L, 2L, 3L, 4L), offset = 0)
        assertEquals(listOf(1L to 0, 2L to 1, 3L to 2, 4L to 3), page1)

        val existing1 = page1.map { it.first }.toSet()
        val page2 = assignFeedPositions(existing1, listOf(3L, 4L, 5L, 6L), offset = existing1.size)
        assertEquals(listOf(5L to 4, 6L to 5), page2)

        val existing2 = existing1 + page2.map { it.first }
        val page3 = assignFeedPositions(existing2, listOf(6L, 7L, 8L), offset = existing2.size)
        assertEquals(listOf(7L to 6, 8L to 7), page3)

        // 页内重复同样只分配一次；全重复页不分配、不留空洞
        val existing3 = existing2 + page3.map { it.first }
        assertEquals(
            listOf(9L to 8),
            assignFeedPositions(existing3, listOf(9L, 9L, 7L), offset = 8),
        )
        assertEquals(
            emptyList<Pair<Long, Int>>(),
            assignFeedPositions(existing3, listOf(1L, 2L), offset = existing3.size),
        )
    }

    @Test
    fun invalidFeedEntityIsSkippedNotFaked() {
        // 结构损坏行返回 null 被跳过，不造假帖占位
        val post = Post(
            id = 9L, rating = "s", score = 1, favCount = 2, width = 10, height = 20,
            fileExt = "png", fileSize = 3L, previewUrl = null, largeUrl = null,
            fileUrl = null, source = null, createdAt = "", parentId = null,
            hasChildren = false, isDeleted = false, isBanned = false,
            artistTags = emptyList(), copyrightTags = emptyList(),
            characterTags = emptyList(), generalTags = listOf("solo"),
            metaTags = emptyList(), variants = emptyList(),
        )
        assertEquals(post, post.toFeedEntity("key", 0).toPost())
        // 损坏行判定与查询层过滤/清理删行同一条件
        assertEquals(false, post.copy(id = 0).toFeedEntity("key", 0).isValid())
        assertEquals(false, post.copy(width = 0).toFeedEntity("key", 0).isValid())
        assertEquals(false, post.copy(height = -1).toFeedEntity("key", 0).isValid())
    }

    @Test
    fun paginateAllFetchesBeyondFirstPage() = runBlocking {
        // limit=100 是单页上限：250 条要拉 3 页全量，同步判定不被截断
        val all = (1..250).toList()
        val pages = mutableListOf<Int>()
        val result = paginateAll(pageSize = 100) { page ->
            pages += page
            all.drop((page - 1) * 100).take(100)
        }
        assertEquals(all, result)
        assertEquals(listOf(1, 2, 3), pages)
        // 恰好整页时多拉一页确认到底，不漏不重
        val exact = paginateAll(pageSize = 2) { page ->
            listOf(1, 2, 3, 4).drop((page - 1) * 2).take(2)
        }
        assertEquals(listOf(1, 2, 3, 4), exact)
        assertEquals(emptyList<Int>(), paginateAll<Int>(pageSize = 100) { emptyList() })
    }

    private fun savedEntity(seen: Long?, newCount: Int = 0) = SavedSearchEntity(
        query = "1girl",
        remoteId = 1L,
        seenLatestId = seen,
        latestId = seen,
        newCount = newCount,
        badgeCheckedAt = 0L,
        sortIndex = 0,
        pendingCreate = false,
        pendingDelete = false,
    )

    @Test
    fun badgeExactCountAndLowerBoundSemantics() {
        // 计数接口给真实数：显示确切值，不是下限
        val exact = badgeResult(
            current = savedEntity(seen = 100L),
            latestId = 200L,
            pageNewCount = 20,
            pageFull = true,
            exactCount = 57L,
            now = 1000L,
        )
        assertEquals(57, exact.newCount)
        assertEquals(false, exact.newCountLowerBound)
        assertEquals(1000L, exact.badgeCheckedAt)
        // 计数失败且抓满一页全是新帖：只是下限，标 lowerBound 显示「20+」
        val lower = badgeResult(
            current = savedEntity(seen = 100L),
            latestId = 200L,
            pageNewCount = 20,
            pageFull = true,
            exactCount = null,
            now = 1000L,
        )
        assertEquals(20, lower.newCount)
        assertEquals(true, lower.newCountLowerBound)
        // 没抓满：页内计数即确切数
        val small = badgeResult(
            current = savedEntity(seen = 100L),
            latestId = 105L,
            pageNewCount = 3,
            pageFull = false,
            exactCount = null,
            now = 1000L,
        )
        assertEquals(3, small.newCount)
        assertEquals(false, small.newCountLowerBound)
    }

    @Test
    fun badgeDoesNotResurrectAfterSeenDuringCheck() {
        // 检查期间用户已点开标记已看（seen 推进到 latest）：写回不复活角标
        val result = badgeResult(
            current = savedEntity(seen = 200L, newCount = 0),
            latestId = 200L,
            pageNewCount = 20,
            pageFull = true,
            exactCount = 57L,
            now = 1000L,
        )
        assertEquals(0, result.newCount)
        assertEquals(200L, result.seenLatestId)
        // 首次检查只建基线，不报新帖
        val baseline = badgeResult(
            current = savedEntity(seen = null),
            latestId = 200L,
            pageNewCount = 0,
            pageFull = true,
            exactCount = null,
            now = 1000L,
        )
        assertEquals(0, baseline.newCount)
        assertEquals(200L, baseline.seenLatestId)
    }
}
