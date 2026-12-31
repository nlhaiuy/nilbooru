package com.nlhaiuy.nilbooru

import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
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
        val post = parsePost(postJson)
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
            """{"type":"$type","url":"https://cdn.donmai.us/$type/aabb.jpg","width":100,"height":100,"file_ext":"jpg"}"""
        }
        return parsePost(
            """{"id":1,"created_at":"2026-12-28T12:34:56.789+09:00","rating":"s",
                "score":0,"fav_count":0,"image_width":100,"image_height":100,
                "file_ext":"jpg","file_size":1000,
                "preview_file_url":"https://cdn.donmai.us/preview.jpg",
                "large_file_url":"https://cdn.donmai.us/large.jpg",
                "file_url":"https://cdn.donmai.us/file.jpg","parent_id":null,
                "has_children":false,"is_deleted":false,"is_banned":false,
                "tag_string_artist":"","tag_string_copyright":"",
                "tag_string_character":"","tag_string_general":"1girl",
                "tag_string_meta":"","pool_string":"",
                "media_asset":{"variants":[$variants]}}""",
        )
    }

    @Test
    fun variantSelection() {
        val post = parsePost(postJson)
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
        val json = postJson.substringBefore("\"media_asset\"").trimEnd().removeSuffix(",") + "}"
        val post = parsePost(json)
        assertEquals("https://cdn.donmai.us/180x180/aa/bb/aabb.jpg", post.gridUrl)
        // 无 variant 时查看器直接 original（file_url）
        assertEquals("https://cdn.donmai.us/original/aa/bb/aabb.jpg", post.viewerUrl)
        assertEquals("https://cdn.donmai.us/original/aa/bb/aabb.jpg", post.originalUrl)
    }

    @Test
    fun deletedPostWithoutUrls() {
        val post = parsePost(
            """{"id":1,"created_at":"2026-12-28T12:34:56.789+09:00","rating":"e",
                "score":0,"fav_count":0,"image_width":0,"image_height":0,
                "file_ext":"png","file_size":0,
                "preview_file_url":null,"large_file_url":null,"file_url":null,
                "parent_id":null,"has_children":false,"is_deleted":true,
                "is_banned":false,"tag_string_artist":"","tag_string_copyright":"",
                "tag_string_character":"","tag_string_general":"",
                "tag_string_meta":"","media_asset":null}""",
        )
        assertTrue(post.isDeleted)
        assertNull(post.gridUrl)
        assertNull(post.originalUrl)
        assertEquals(1f, post.aspect)
    }

    @Test
    fun mediaTypeDetection() {
        fun extPost(ext: String) = parsePost(
            """{"id":1,"created_at":"2026-12-28T12:34:56.789+09:00","rating":"s",
                "score":0,"fav_count":0,"image_width":100,"image_height":100,
                "file_ext":"$ext","file_size":1000,"parent_id":null,
                "has_children":false,"is_deleted":false,"is_banned":false,
                "tag_string_artist":"","tag_string_copyright":"",
                "tag_string_character":"","tag_string_general":"",
                "tag_string_meta":""}""",
        )
        assertTrue(extPost("mp4").isVideo)
        assertTrue(extPost("webm").isVideo)
        assertTrue(extPost("gif").isGif)
        assertTrue(extPost("zip").isUgoira)
        assertFalse(extPost("jpg").isVideo)
    }

    @Test
    fun strictDtoFailure() {
        // 缺必填字段/类型不符显式失败，不再 opt* 静默给 0/""
        assertThrows(SerializationException::class.java) {
            parsePost(postJson.replace("\"score\": 128,", ""))
        }
        assertThrows(SerializationException::class.java) {
            parsePost(postJson.replace("\"score\": 128", "\"score\": \"high\""))
        }
        assertThrows(SerializationException::class.java) {
            parseAutocomplete("""[{"value":"yuri"}]""")
        }
        // 未知字段忽略（服务端加字段不打挂旧客户端）
        val post = parsePost(postJson.replace("\"id\": 9123456,", "\"id\": 9123456,\"new_field\":123,"))
        assertEquals(9123456L, post.id)
    }

    @Test
    fun postCountParsing() {
        assertEquals(12345L, parsePostCount("""{"counts":{"posts":12345}}"""))
        // 计数超时 posts=null 是「未知」，不是 0
        assertNull(parsePostCount("""{"counts":{"posts":null}}"""))
    }

    @Test
    fun accountDtoParsing() {
        val profile = AppJson.decodeFromString<ProfileDto>(
            """{"id":42,"name":"some_user","blacklisted_tags":"tag_a\ntag_b",
                "favorite_tags":"yuri","default_image_size":"sample",
                "comment_threshold":-1,"level":20}""",
        )
        assertEquals(42L, profile.id)
        assertEquals("some_user", profile.name)
        val group = AppJson.decodeFromString<FavoriteGroupDto>(
            """{"id":7,"name":"my_group","post_ids":[1,2,3],"creator_id":42}""",
        ).toGroup()
        assertEquals(3, group.postCount)
        assertEquals(listOf(1L, 2L, 3L), group.postIds)
        val saved = AppJson.decodeFromString<List<SavedSearchDto>>(
            """[{"id":1,"query":"yuri rating:g"}]""",
        )
        assertEquals("yuri rating:g", saved[0].query)
        val pool = AppJson.decodeFromString<List<PoolDto>>(
            """[{"id":9,"name":"pool_name","post_count":12}]""",
        )
        assertEquals(12, pool[0].postCount)
        val comment = AppJson.decodeFromString<List<CommentDto>>(
            """[{"id":5,"creator_name":null,"body":"hi","score":3,
                "created_at":"2026-12-28T12:34:56.789+09:00"}]""",
        )
        assertNull(comment[0].creatorName)
        val similar = AppJson.decodeFromString<List<SimilarPostDto>>(
            """[{"post":{"id":99},"score":87.5}]""",
        )
        assertEquals(99L, similar[0].post.id)
        assertEquals(87.5, similar[0].score, 0.001)
        val error = AppJson.decodeFromString<DanbooruErrorDto>(
            """{"success":false,"error":"ActiveRecord::RecordNotFound",
                "message":"That record was not found."}""",
        )
        assertEquals("That record was not found.", error.message)
        val release = AppJson.decodeFromString<GithubReleaseDto>(
            """{"tag_name":"compare-195","assets":[
                {"name":"nilbooru.apk","size":8000000,
                 "browser_download_url":"https://example.com/nilbooru.apk"}]}""",
        )
        assertEquals("compare-195", release.tagName)
        assertEquals(8000000L, release.assets[0].size)
    }

    @Test
    fun createdAtLocalTimezone() {
        val original = java.util.TimeZone.getDefault()
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Shanghai"))
            // +09:00 01:23 转本地 +08:00 为 00:23（12 小时制 12:23 AM），
            // 不是截字符串的 01:23；显示走本地化格式（MEDIUM+SHORT），
            // 具体连接词/空格随 JDK/ICU 版本变，只断言日期与时刻本体
            val formatted = formatCreatedAt(
                "2026-12-29T01:23:45.678+09:00",
                java.util.Locale.US,
            )
            assertTrue(formatted, formatted.contains("Dec 29, 2026"))
            assertTrue(formatted, formatted.contains("12:23"))
            assertFalse(formatted, formatted.contains("1:23"))
        } finally {
            java.util.TimeZone.setDefault(original)
        }
        assertEquals("garbage", formatCreatedAt("garbage"))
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

        // 旧猜测变体（[对象,分数] 对/字符串化 JSON）已删：形态不符显式失败
        val variant = """
            {"related_tags":[
              [{"id":1821,"name":"2girls","post_count":1521629,"category":0},0.9]
            ]}
        """.trimIndent()
        assertThrows(SerializationException::class.java) { parseRelatedTags(variant) }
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
        assertEquals(
            listOf(100, 200),
            parseAnimationJsonDelays(
                """{"ugokuIllustData":{"frames":[{"delay":100},{"delay":200}]}}""",
            ),
        )
        assertEquals(
            listOf(50),
            parseAnimationJsonDelays("""[{"file":"000000.png","delay":50}]"""),
        )
    }
}
