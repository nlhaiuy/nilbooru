package app.nilbooru

import app.nilbooru.data.Danbooru
import app.nilbooru.update.Updater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DanbooruTest {
    @Test
    fun parsePostsVariantsAndTags() {
        val body = """
            [
              {
                "id": 123,
                "rating": "g",
                "score": 42,
                "fav_count": 7,
                "image_width": 1200,
                "image_height": 1600,
                "file_ext": "jpg",
                "file_size": 204800,
                "source": "https://example.com/art",
                "file_url": "https://cdn.example/original.jpg",
                "large_file_url": "https://cdn.example/large.jpg",
                "preview_file_url": "https://cdn.example/preview.jpg",
                "tag_string_artist": "some_artist",
                "tag_string_character": "hatsune_miku",
                "tag_string_copyright": "vocaloid",
                "tag_string_general": "1girl solo",
                "tag_string_meta": "highres",
                "media_asset": {
                  "file_ext": "jpg",
                  "variants": [
                    {"type": "180x180", "url": "https://cdn.example/180.jpg", "width": 180, "height": 240, "file_ext": "jpg"},
                    {"type": "sample", "url": "https://cdn.example/sample.jpg", "width": 850, "height": 1133, "file_ext": "jpg"},
                    {"type": "original", "url": "https://cdn.example/original.jpg", "width": 1200, "height": 1600, "file_ext": "jpg"}
                  ]
                }
              },
              {"id": -1},
              {"id": 124, "file_ext": "mp4", "file_url": "https://cdn.example/movie.mp4",
               "image_width": 1920, "image_height": 1080}
            ]
        """.trimIndent()

        val posts = Danbooru.parsePosts(body)
        assertEquals(2, posts.size)
        val post = posts[0]
        assertEquals("https://cdn.example/sample.jpg", post.sampleUrl)
        assertEquals("https://cdn.example/original.jpg", post.originalUrl)
        assertEquals(0.75f, post.aspectRatio, 0.001f)
        assertEquals(
            listOf("画师", "角色", "版权", "通用", "元"),
            post.tagGroups.map { it.label },
        )
        assertTrue(posts[1].isVideo)
        // Grid and viewer share these memory-cache keys across the transition.
        assertEquals("post-123-sample", post.sampleCacheKey)
        assertEquals("post-123-original", post.originalCacheKey)
    }

    @Test
    fun sampleFallsBackThroughVariants() {
        val body = """
            [{"id": 9, "file_ext": "png",
              "preview_file_url": "https://cdn.example/preview.jpg",
              "media_asset": {"variants": [
                {"type": "360x360", "url": "https://cdn.example/360.jpg"}
              ]}}]
        """.trimIndent()
        val post = Danbooru.parsePosts(body).single()
        assertEquals("https://cdn.example/360.jpg", post.sampleUrl)
        assertNull(post.originalUrl)
    }

    @Test
    fun parseSuggestionsAndQuery() {
        val suggestions = Danbooru.parseSuggestions(
            """[{"label":"hatsune_miku","value":"hatsune_miku","category":4,"post_count":1000},
                {"label":"","value":""}]""",
        )
        assertEquals(1, suggestions.size)
        assertEquals(4, suggestions[0].category)
        assertEquals(
            "hatsune_miku solo rating:g",
            Danbooru.buildTagQuery(listOf("hatsune_miku", "solo"), "g"),
        )
        assertEquals("solo", Danbooru.buildTagQuery(listOf("solo"), null))
    }

    @Test
    fun parseUpdateRelease() {
        assertEquals(12, Updater.parseRunNumber("v1.0.12"))
        assertNull(Updater.parseRunNumber("compare-12"))
        val info = Updater.parseLatestRelease(
            """
            {"tag_name":"v1.0.12","assets":[
              {"name":"other.txt","browser_download_url":"https://example.com/a","size":1},
              {"name":"nilbooru.apk","browser_download_url":"https://example.com/nilbooru.apk","size":12345}
            ]}
            """.trimIndent(),
        )
        assertEquals(12, info?.runNumber)
        assertEquals("1.0.12", info?.versionName)
        assertEquals(12345L, info?.apkSize)
    }
}
