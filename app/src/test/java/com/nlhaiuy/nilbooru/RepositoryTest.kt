package com.nlhaiuy.nilbooru

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    fun acceptFeedAcrossKeysEvenWhenOlder() {
        val latest = FeedKey("", "order:id")
        val hot = FeedKey("", "order:rank")
        val current = CachedFeed(emptyList(), 1, false, fetchedAt = 2000L)
        val olderOtherKey = CachedFeed(emptyList(), 1, false, fetchedAt = 1000L)
        // 切排序：新条件缓存更早也必须接受（compare-139 bug）
        assertTrue(shouldAcceptFeed(latest, current, hot, olderOtherKey))
        // 同 key 迟到旧值仍丢弃
        assertFalse(shouldAcceptFeed(latest, current, latest, olderOtherKey))
        assertTrue(shouldAcceptFeed(latest, current, latest, current))
        assertTrue(shouldAcceptFeed(null, null, hot, olderOtherKey))
    }
}
