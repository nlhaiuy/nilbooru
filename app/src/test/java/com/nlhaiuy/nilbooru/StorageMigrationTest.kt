package com.nlhaiuy.nilbooru

import java.sql.Connection
import java.sql.DriverManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第6批存储层迁移单测：用 JVM 内存 SQLite（sqlite-jdbc，仅测试
 * 依赖）真跑生产迁移语句表（MIGRATION_4_5_STATEMENTS /
 * MIGRATION_TAG_1_2_STATEMENTS，与 Room Migration 共用同一份），
 * 断言旧数据逐项保留。无模拟器环境下 MigrationTestHelper 仪器
 * 测试不在 CI 跑（声明），本测试覆盖 SQL 本体。
 */
class StorageMigrationTest {

    private fun openDb(): Connection =
        DriverManager.getConnection("jdbc:sqlite::memory:")

    private fun Connection.exec(sql: String) {
        createStatement().use { it.execute(sql) }
    }

    private fun Connection.queryStrings(sql: String): List<String> =
        createStatement().use { statement ->
            statement.executeQuery(sql).use { rs ->
                buildList { while (rs.next()) add(rs.getString(1)) }
            }
        }

    private fun Connection.queryLong(sql: String): Long =
        createStatement().use { statement ->
            statement.executeQuery(sql).use { rs ->
                assertTrue(rs.next())
                rs.getLong(1)
            }
        }

    /** v4 结构（与 MIGRATION_3_4 建表一致）+ 代表性旧数据。 */
    private fun createV4(db: Connection) {
        db.exec(
            "CREATE TABLE feed_posts (" +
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
        db.exec(
            "CREATE UNIQUE INDEX index_feed_posts_cacheKey_postId " +
                "ON feed_posts (cacheKey, postId)",
        )
        db.exec("CREATE INDEX index_feed_posts_cacheKey ON feed_posts (cacheKey)")
        db.exec(
            "CREATE TABLE fav_groups (" +
                "owner TEXT NOT NULL, id INTEGER NOT NULL, name TEXT NOT NULL, " +
                "postIdsJson TEXT NOT NULL, sortIndex INTEGER NOT NULL, " +
                "fetchedAt INTEGER NOT NULL, PRIMARY KEY(owner, id))",
        )
        db.exec(
            "CREATE INDEX index_fav_groups_owner ON fav_groups (owner)",
        )
        db.exec(
            "CREATE TABLE blacklist (tag TEXT NOT NULL, dirty INTEGER NOT NULL, " +
                "PRIMARY KEY(tag))",
        )
        db.exec(
            "CREATE TABLE data_meta (key TEXT NOT NULL, value TEXT NOT NULL, " +
                "PRIMARY KEY(key))",
        )
        // 帖1：五分类标签、跨分类重名标签 solo、poolIds 两项
        db.exec(
            "INSERT INTO feed_posts VALUES ('user\\nq', 0, 101, 'g', 10, 20, 1000, 1500, " +
                "'jpg', 999, 'p.jpg', NULL, 'f.jpg', NULL, '2026-12-30', NULL, 0, 0, 0, " +
                "'some_artist', 'vocaloid', 'hatsune_miku', '1girl solo', 'solo highres', " +
                "'s.jpg', NULL, NULL, NULL, NULL, '7,8', " +
                "' some_artist vocaloid hatsune_miku 1girl solo solo highres ')",
        )
        // 帖2：无标签、空 poolIds
        db.exec(
            "INSERT INTO feed_posts VALUES ('user\\nq', 1, 102, 's', 0, 0, 800, 600, " +
                "'png', 1, NULL, NULL, NULL, NULL, '2026-12-30', 101, 1, 0, 0, " +
                "'', '', '', '', '', NULL, NULL, NULL, NULL, NULL, '', '  ')",
        )
        db.exec(
            "INSERT INTO fav_groups VALUES ('user', 5, '组一', '101,102,103', 0, 123)",
        )
        db.exec("INSERT INTO blacklist VALUES ('solo', 0)")
        db.exec("INSERT INTO data_meta VALUES ('legacy_imported', '1')")
        db.exec("INSERT INTO data_meta VALUES ('blacklist_dirty', '1')")
    }

    @Test
    fun migration4to5PreservesData() {
        openDb().use { db ->
            createV4(db)
            MIGRATION_4_5_STATEMENTS.forEach { db.exec(it) }

            // feed_posts 行保留、allTags 列已去、标签/poolIds 存储原样
            assertEquals(2L, db.queryLong("SELECT COUNT(*) FROM feed_posts"))
            assertEquals(
                listOf("1girl solo"),
                db.queryStrings("SELECT generalTags FROM feed_posts WHERE postId = 101"),
            )
            assertEquals(
                listOf("7,8"),
                db.queryStrings("SELECT poolIds FROM feed_posts WHERE postId = 101"),
            )
            assertEquals(
                emptyList<String>(),
                db.queryStrings(
                    "SELECT name FROM pragma_table_info('feed_posts') " +
                        "WHERE name = 'allTags'",
                ),
            )

            // 关系表：帖1 六个去重标签（solo 跨分类只一行），帖2 无行
            assertEquals(
                listOf("1girl", "hatsune_miku", "highres", "solo", "some_artist", "vocaloid"),
                db.queryStrings(
                    "SELECT tag FROM feed_post_tags WHERE postId = 101 ORDER BY tag",
                ),
            )
            assertEquals(
                0L,
                db.queryLong("SELECT COUNT(*) FROM feed_post_tags WHERE postId = 102"),
            )

            // 黑名单过滤查询（与 DAO 同形）：solo 在黑名单，帖1 被滤、帖2 留
            assertEquals(
                listOf("102"),
                db.queryStrings(
                    "SELECT postId FROM feed_posts WHERE cacheKey = 'user\\nq' " +
                        "AND postId > 0 AND width > 0 AND height > 0 AND NOT EXISTS (" +
                        "SELECT 1 FROM feed_post_tags JOIN blacklist " +
                        "ON blacklist.tag = feed_post_tags.tag " +
                        "WHERE feed_post_tags.cacheKey = feed_posts.cacheKey " +
                        "AND feed_post_tags.postId = feed_posts.postId" +
                        ") ORDER BY position",
                ),
            )

            // 分组 postIds 改名后数据原样
            assertEquals(
                listOf("101,102,103"),
                db.queryStrings("SELECT postIds FROM fav_groups WHERE id = 5"),
            )

            // data_state 类型化单行承接旧 meta 值，旧表已删
            assertEquals(
                1L,
                db.queryLong("SELECT legacyImported FROM data_state WHERE id = 1"),
            )
            assertEquals(
                1L,
                db.queryLong("SELECT blacklistDirty FROM data_state WHERE id = 1"),
            )
            assertEquals(
                emptyList<String>(),
                db.queryStrings(
                    "SELECT name FROM sqlite_master WHERE type = 'table' " +
                        "AND name = 'data_meta'",
                ),
            )
        }
    }

    @Test
    fun migration4to5WithEmptyMetaDefaultsToZero() {
        openDb().use { db ->
            createV4(db)
            db.exec("DELETE FROM data_meta")
            MIGRATION_4_5_STATEMENTS.forEach { db.exec(it) }
            assertEquals(
                0L,
                db.queryLong("SELECT legacyImported FROM data_state WHERE id = 1"),
            )
            assertEquals(
                0L,
                db.queryLong("SELECT blacklistDirty FROM data_state WHERE id = 1"),
            )
        }
    }

    @Test
    fun tagMigration1to2PreservesEtagsAndUpdatedAt() {
        openDb().use { db ->
            db.exec(
                "CREATE TABLE meta (key TEXT NOT NULL, value TEXT NOT NULL, " +
                    "PRIMARY KEY(key))",
            )
            db.exec("INSERT INTO meta VALUES ('etag_artist', 'W/\"abc\"')")
            db.exec("INSERT INTO meta VALUES ('etag_general', 'W/\"def\"')")
            db.exec("INSERT INTO meta VALUES ('updated_at', '1767225600000')")
            MIGRATION_TAG_1_2_STATEMENTS.forEach { db.exec(it) }

            assertEquals(
                listOf("artist=W/\"abc\"", "general=W/\"def\""),
                db.queryStrings(
                    "SELECT category || '=' || etag FROM category_etags ORDER BY category",
                ),
            )
            assertEquals(
                1767225600000L,
                db.queryLong("SELECT updatedAt FROM tag_data_state WHERE id = 1"),
            )
            assertEquals(
                emptyList<String>(),
                db.queryStrings(
                    "SELECT name FROM sqlite_master WHERE type = 'table' " +
                        "AND name = 'meta'",
                ),
            )
        }
    }

    @Test
    fun tagMigration1to2BadUpdatedAtBecomesNull() {
        openDb().use { db ->
            db.exec(
                "CREATE TABLE meta (key TEXT NOT NULL, value TEXT NOT NULL, " +
                    "PRIMARY KEY(key))",
            )
            db.exec("INSERT INTO meta VALUES ('updated_at', 'not-a-number')")
            MIGRATION_TAG_1_2_STATEMENTS.forEach { db.exec(it) }
            assertEquals(
                1L,
                db.queryLong(
                    "SELECT COUNT(*) FROM tag_data_state " +
                        "WHERE id = 1 AND updatedAt IS NULL",
                ),
            )
        }
    }

    @Test
    fun storageConvertersRoundTrip() {
        assertEquals(
            "1girl solo",
            StorageConverters.tagsToString(listOf("1girl", "solo")),
        )
        assertEquals(
            listOf("1girl", "solo"),
            StorageConverters.stringToTags("1girl solo"),
        )
        assertEquals(emptyList<String>(), StorageConverters.stringToTags(""))
        assertEquals("7,8", StorageConverters.idsToString(listOf(7L, 8L)))
        assertEquals(listOf(7L, 8L), StorageConverters.stringToIds("7,8"))
        assertEquals(emptyList<Long>(), StorageConverters.stringToIds(""))
    }

    @Test
    fun legacyPrefsParsing() {
        assertEquals(
            setOf("a", "b"),
            parseLegacyBlacklist("a\nb\n\n"),
        )
        assertEquals(emptySet<String>(), parseLegacyBlacklist(null))
        assertEquals(
            listOf("1girl", "solo rating:g"),
            parseLegacySavedSearches("1girl\nsolo rating:g\n"),
        )
        assertEquals(
            mapOf("1girl" to 123L),
            parseLegacySavedSeen("1girl\t123\nbad-row\nsolo\tnotanumber"),
        )
        assertEquals(emptyMap<String, Long>(), parseLegacySavedSeen(null))
    }

    @Test
    fun feedFilterStoredMapping() {
        val filter = feedFilterFromStored(
            rating = "G",
            type = "IMAGE",
            minScore = 50,
            minFav = 10,
            date = "WEEK",
            resolution = "P1080",
        )
        assertEquals(RatingFilter.G, filter.rating)
        assertEquals(TypeFilter.IMAGE, filter.type)
        assertEquals(50, filter.minScore)
        assertEquals(10, filter.minFav)
        assertEquals(DateFilter.WEEK, filter.date)
        assertEquals(ResolutionFilter.P1080, filter.resolution)
        // 非法/缺失回默认档，不造假筛选
        assertEquals(
            FeedFilter(),
            feedFilterFromStored("NOPE", null, 999, -1, null, "P9999"),
        )
        assertEquals(
            FeedFilter(),
            feedFilterFromStored(null, null, null, null, null, null),
        )
    }
}
