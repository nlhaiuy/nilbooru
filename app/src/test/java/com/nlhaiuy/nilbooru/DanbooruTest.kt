package com.nlhaiuy.nilbooru

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DanbooruTest {

    // 与 danbooru.donmai.us /posts.json 实测字段结构一致的 fixture
    private val postJson = """
        {
          "id": 9123456,
          "created_at": "2026-12-28T12:34:56.789+09:00",
          "rating": "s",
          "score": 128,
          "fav_count": 456,
          "image_width": 2000,
          "image_height": 3000,
          "file_ext": "jpg",
          "file_size": 3456789,
          "preview_file_url": "https://cdn.donmai.us/180x180/aa/bb/aabb.jpg",
          "large_file_url": "https://cdn.donmai.us/sample/aa/bb/sample-aabb.jpg",
          "file_url": "https://cdn.donmai.us/original/aa/bb/aabb.jpg",
          "source": "https://example.com/art/1",
          "parent_id": null,
          "has_children": true,
          "is_deleted": false,
          "is_banned": false,
          "tag_string_artist": "some_artist",
          "tag_string_copyright": "vocaloid",
          "tag_string_character": "hatsune_miku",
          "tag_string_general": "1girl solo long_hair",
          "tag_string_meta": "highres",
          "media_asset": {
            "variants": [
              {"type": "180x180", "url": "https://cdn.donmai.us/180x180/aa/bb/aabb.jpg", "width": 120, "height": 180},
              {"type": "360x360", "url": "https://cdn.donmai.us/360x360/aa/bb/aabb.jpg", "width": 240, "height": 360},
              {"type": "720x720", "url": "https://cdn.donmai.us/720x720/aa/bb/aabb.webp", "width": 480, "height": 720},
              {"type": "sample", "url": "https://cdn.donmai.us/sample/aa/bb/sample-aabb.jpg", "width": 850, "height": 1275},
              {"type": "original", "url": "https://cdn.donmai.us/original/aa/bb/aabb.jpg", "width": 2000, "height": 3000}
            ]
          }
        }
    """.trimIndent()

    @Test
    fun parsePostFields() {
        val post = parsePost(JSONObject(postJson))
        assertEquals(9123456L, post.id)
        assertEquals("s", post.rating)
        assertEquals(128, post.score)
        assertEquals(456, post.favCount)
        assertEquals(2000, post.width)
        assertEquals(3000, post.height)
        assertEquals("jpg", post.fileExt)
        assertEquals(3456789L, post.fileSize)
        assertEquals("https://example.com/art/1", post.source)
        assertNull(post.parentId)
        assertTrue(post.hasChildren)
        assertFalse(post.isDeleted)
        assertEquals(listOf("some_artist"), post.artistTags)
        assertEquals(listOf("vocaloid"), post.copyrightTags)
        assertEquals(listOf("hatsune_miku"), post.characterTags)
        assertEquals(listOf("1girl", "solo", "long_hair"), post.generalTags)
        assertEquals(listOf("highres"), post.metaTags)
        assertEquals("https://danbooru.donmai.us/posts/9123456", post.pageUrl)
    }

    private fun postWithVariants(vararg types: String): Post {
        val variants = types.joinToString(",") { type ->
            """{"type":"$type","url":"https://cdn.donmai.us/$type/aabb.jpg","width":100,"height":100}"""
        }
        return parsePost(
            JSONObject(
                """{"id":1,"file_ext":"jpg","preview_file_url":"https://cdn.donmai.us/preview.jpg",
                    "large_file_url":"https://cdn.donmai.us/large.jpg",
                    "file_url":"https://cdn.donmai.us/file.jpg",
                    "media_asset":{"variants":[$variants]}}""",
            ),
        )
    }

    @Test
    fun variantSelection() {
        val post = parsePost(JSONObject(postJson))
        // 瀑布流与查看器都 sample；占位与网格同图
        assertEquals("https://cdn.donmai.us/sample/aa/bb/sample-aabb.jpg", post.gridUrl)
        assertEquals("https://cdn.donmai.us/sample/aa/bb/sample-aabb.jpg", post.viewerUrl)
        assertEquals("https://cdn.donmai.us/original/aa/bb/aabb.jpg", post.originalUrl)
    }

    @Test
    fun gridFallbackChain() {
        // 无 sample 依次退 720/360/180/preview
        assertEquals(
            "https://cdn.donmai.us/720x720/aabb.jpg",
            postWithVariants("720x720", "360x360", "original").gridUrl,
        )
        assertEquals(
            "https://cdn.donmai.us/360x360/aabb.jpg",
            postWithVariants("360x360", "180x180", "original").gridUrl,
        )
        assertEquals(
            "https://cdn.donmai.us/180x180/aabb.jpg",
            postWithVariants("180x180", "original").gridUrl,
        )
        assertEquals("https://cdn.donmai.us/preview.jpg", postWithVariants("original").gridUrl)
    }

    @Test
    fun viewerFallbackChain() {
        // 查看器 sample（有 full 也不用），无 sample 退 original
        assertEquals(
            "https://cdn.donmai.us/sample/aabb.jpg",
            postWithVariants("sample", "full", "original").viewerUrl,
        )
        assertEquals(
            "https://cdn.donmai.us/sample/aabb.jpg",
            postWithVariants("720x720", "sample", "original").viewerUrl,
        )
        assertEquals(
            "https://cdn.donmai.us/original/aabb.jpg",
            postWithVariants("720x720", "original").viewerUrl,
        )
    }

    @Test
    fun variantFallbackWithoutMediaAsset() {
        val json = JSONObject(postJson)
        json.remove("media_asset")
        val post = parsePost(json)
        assertEquals("https://cdn.donmai.us/180x180/aa/bb/aabb.jpg", post.gridUrl)
        // 无 variant 时查看器直接 original（file_url）
        assertEquals("https://cdn.donmai.us/original/aa/bb/aabb.jpg", post.viewerUrl)
        assertEquals("https://cdn.donmai.us/original/aa/bb/aabb.jpg", post.originalUrl)
    }

    @Test
    fun deletedPostWithoutUrls() {
        val post = parsePost(
            JSONObject(
                """{"id":1,"rating":"e","file_ext":"png","is_deleted":true,
                    "preview_file_url":null,"large_file_url":null,"file_url":null}""",
            ),
        )
        assertTrue(post.isDeleted)
        assertNull(post.gridUrl)
        assertNull(post.originalUrl)
        assertEquals(1f, post.aspect)
    }

    @Test
    fun mediaTypeDetection() {
        fun extPost(ext: String) = parsePost(JSONObject("""{"id":1,"file_ext":"$ext"}"""))
        assertTrue(extPost("mp4").isVideo)
        assertTrue(extPost("webm").isVideo)
        assertTrue(extPost("gif").isGif)
        assertTrue(extPost("zip").isUgoira)
        assertFalse(extPost("jpg").isVideo)
    }

    @Test
    fun searchQueryBuilding() {
        assertEquals("", buildSearchTags(emptyList(), FeedFilter()))
        assertEquals("hatsune_miku", buildSearchTags(listOf("hatsune_miku"), FeedFilter()))
        assertEquals(
            "hatsune_miku 1girl rating:s",
            buildSearchTags(
                listOf("hatsune_miku", "1girl"),
                FeedFilter(rating = RatingFilter.S),
            ),
        )
        assertEquals(
            "rating:e",
            buildSearchTags(emptyList(), FeedFilter(rating = RatingFilter.E)),
        )
        assertEquals("order:rank", galleryQuery(GallerySort.HOT).tagsQuery)
        assertEquals("", galleryQuery().tagsQuery)
        assertEquals("order:score", galleryQuery(GallerySort.SCORE).tagsQuery)
        assertEquals("order:favcount", galleryQuery(GallerySort.FAVCOUNT).tagsQuery)
        assertEquals("fav:some_user", favQuery("some_user").tagsQuery)
        assertTrue(searchQuery(listOf("a"), FeedFilter(rating = RatingFilter.G)).isSearch)
        assertFalse(galleryQuery(GallerySort.HOT).isSearch)
        // 搜索同样受顶栏排序影响，手写 order: 以顶栏为准剔除
        assertEquals(
            "1girl order:score",
            searchQuery(listOf("1girl", "order:rank"), FeedFilter(), GallerySort.SCORE).tagsQuery,
        )
        assertEquals(
            "1girl",
            searchQuery(listOf("1girl", "order:rank"), FeedFilter(), GallerySort.LATEST).tagsQuery,
        )
    }

    @Test
    fun feedFilterMetatags() {
        val filter = FeedFilter(
            rating = RatingFilter.G,
            type = TypeFilter.VIDEO,
            minScore = 50,
            minFav = 100,
            date = DateFilter.WEEK,
            resolution = ResolutionFilter.P1080,
        )
        assertEquals(6, filter.activeCount)
        assertEquals(
            listOf(
                "rating:g", "filetype:mp4,webm",
                "score:>=50", "favcount:>=100",
                "date:2026-12-24..2026-12-30",
                "mpixels:>=2.1",
            ),
            filter.metatags(java.time.LocalDate.of(2026, 12, 30)),
        )
        // 顶栏排序与筛选拼一起，只拼一个 order:
        assertEquals(
            "rating:g order:rank",
            galleryQuery(GallerySort.HOT, FeedFilter(rating = RatingFilter.G)).tagsQuery,
        )
        // 手写 metatag 与筛选/顶栏排序冲突时剔除手写的
        assertEquals(
            "1girl rating:g order:score",
            buildSearchTags(
                listOf("1girl", "rating:e", "order:rank"),
                FeedFilter(rating = RatingFilter.G),
                GallerySort.SCORE,
            ),
        )
        // 分辨率按总像素，手写 mpixels:/width:/height: 与筛选冲突时剔除
        assertEquals(
            "1girl mpixels:>=2.1",
            buildSearchTags(
                listOf("1girl", "mpixels:>=1", "width:>=1000", "height:>=1000"),
                FeedFilter(resolution = ResolutionFilter.P1080),
            ),
        )
        // 图片类型排除视频/GIF/ugoira
        assertEquals(
            "-filetype:mp4 -filetype:webm -filetype:gif -filetype:zip",
            buildSearchTags(emptyList(), FeedFilter(type = TypeFilter.IMAGE)),
        )
        // 持久化往返与坏数据回默认
        assertEquals(filter, FeedFilter.decode(filter.encode()))
        // 旧版 7 段串（含 sort）：筛选照常读，排序段迁移到顶栏
        assertEquals(
            FeedFilter(rating = RatingFilter.G, type = TypeFilter.VIDEO),
            FeedFilter.decode("G,SCORE,VIDEO,0,0,ALL,ALL"),
        )
        assertEquals(GallerySort.SCORE, FeedFilter.legacySort("G,SCORE,VIDEO,0,0,ALL,ALL"))
        assertEquals(GallerySort.FAVCOUNT, FeedFilter.legacySort("ALL,FAVCOUNT,ALL,0,0,ALL,ALL"))
        assertEquals(null, FeedFilter.legacySort(filter.encode()))
        assertEquals(FeedFilter(), FeedFilter.decode("garbage"))
        assertEquals(FeedFilter(), FeedFilter.decode(null))
        // 搜索标题不带筛选 metatag
        assertEquals(
            "1girl",
            searchQuery(listOf("1girl"), FeedFilter(rating = RatingFilter.G)).title,
        )
    }

    @Test
    fun tagInputNormalization() {
        assertEquals("hatsune_miku", normalizeTagInput("  hatsune miku "))
        assertEquals("rating:s", normalizeTagInput("rating:s"))
        assertEquals("", normalizeTagInput("   "))
    }

    @Test
    fun autocompleteParsing() {
        val body = """
            [
              {"label":"hatsune miku","value":"hatsune_miku","category":4,"post_count":123456},
              {"label":"hatsune miku (append)","value":"hatsune_miku_(append)","category":4,"post_count":789}
            ]
        """.trimIndent()
        val suggestions = parseAutocomplete(body)
        assertEquals(2, suggestions.size)
        assertEquals("hatsune_miku", suggestions[0].value)
        assertEquals(4, suggestions[0].category)
        assertEquals(123456, suggestions[0].postCount)
    }

    @Test
    fun releaseTagParsing() {
        assertEquals(8, parseReleaseNumber("compare-8"))
        assertEquals(9, parseReleaseNumber("compare-9"))
        assertEquals(12, parseReleaseNumber("v0.3.12"))
        assertNull(parseReleaseNumber("nightly"))
        assertNull(parseReleaseNumber("compare-"))
    }

    @Test
    fun relatedTagsParsing() {
        // 样本按 danbooru/danbooru 源码结构构造（RelatedTagQuery#serializable_hash
        // + RelatedTagCalculator::RelatedTag#attributes）：related_tags 条目是
        // {tag:{id,name,post_count,category}, cosine_similarity, frequency}
        val body = """
            {"query":"yuri","post_count":353827,
             "tag":{"id":261,"name":"yuri","post_count":353827,"category":0},
             "related_tags":[
               {"tag":{"id":261,"name":"yuri","post_count":353827,"category":0},
                "cosine_similarity":1.0,"jaccard_similarity":1.0,
                "overlap_coefficient":1.0,"frequency":1.0},
               {"tag":{"id":566835,"name":"multiple_girls","post_count":900000,"category":0},
                "cosine_similarity":0.5,"frequency":0.8}
             ],
             "wiki_page_tags":[]}
        """.trimIndent()
        val related = parseRelatedTags(body)
        assertEquals(listOf("yuri", "multiple_girls"), related.map { it.name })
        assertEquals(353827, related[0].postCount)
        assertEquals(0, related[0].category)

        // 变体：[标签对象, 分数] 对与字符串化的 JSON 对象
        val variant = """
            {"related_tags":[
              [{"id":1821,"name":"2girls","post_count":1521629,"category":0},0.9],
              ["{\"id\":13197,\"name\":\"long_hair\",\"post_count\":650000,\"category\":0}",0.7]
            ]}
        """.trimIndent()
        assertEquals(
            listOf("2girls", "long_hair"),
            parseRelatedTags(variant).map { it.name },
        )
    }

    @Test
    fun ugoiraFrameDelaysParsing() {
        val body = """{"media_metadata":{"metadata":{"Ugoira:FrameDelays":[60,60,30]}}}"""
        assertEquals(listOf(60, 60, 30), parseUgoiraFrameDelays(body))
        assertEquals(emptyList<Int>(), parseUgoiraFrameDelays("{}"))
        assertEquals(
            listOf(125, 125),
            parseAnimationJsonDelays(
                """{"frames":[{"file":"000000.png","delay":125},{"file":"000001.png","delay":125}]}""",
            ),
        )
        assertNull(parseAnimationJsonDelays("{}"))
    }
}
