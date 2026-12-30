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
