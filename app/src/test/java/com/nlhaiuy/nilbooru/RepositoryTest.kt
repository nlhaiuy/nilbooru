package com.nlhaiuy.nilbooru

import org.junit.Assert.assertEquals
import org.junit.Test

class RepositoryTest {

    @Test
    fun postCodecRoundTrip() {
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
        assertEquals(listOf(post), decodePosts(encodePosts(listOf(post))))
        assertEquals(emptyList<Post>(), decodePosts("not json"))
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
    fun singlePostCodecRoundTrip() {
        val post = Post(
            id = 9L, rating = "s", score = 1, favCount = 2, width = 10, height = 20,
            fileExt = "png", fileSize = 3L, previewUrl = null, largeUrl = null,
            fileUrl = null, source = null, createdAt = "", parentId = null,
            hasChildren = false, isDeleted = false, isBanned = false,
            artistTags = emptyList(), copyrightTags = emptyList(),
            characterTags = emptyList(), generalTags = listOf("solo"),
            metaTags = emptyList(), variants = emptyList(),
        )
        assertEquals(post, decodePost(encodePost(post)))
        assertEquals(null, decodePost("not json"))
    }
}
