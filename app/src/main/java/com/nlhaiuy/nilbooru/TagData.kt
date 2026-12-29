package com.nlhaiuy.nilbooru

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 标签中文数据（amenorira/danbooru-tags-data-zh，MITNC-1.0）：
 * 运行时下载全量 CSV（译名/别名/注释全保留）进本地 SQLite，
 * 回前台 ETag 条件检查、按分类增量更新；GitHub raw 为主、HuggingFace 镜像兜底。
 */
data class TagInfo(
    val tag: String,
    val category: Int,
    val zh: String,
    val count: Int,
    val notes: String,
    val aliases: List<String>,
)

data class TagSearchHit(
    val tag: String,
    val zh: String,
    val category: Int,
    val count: Int,
)

private val TAG_FILES = listOf("artist", "character", "copyright", "general", "meta")
private const val RAW_BASE =
    "https://raw.githubusercontent.com/amenorira/danbooru-tags-data-zh/main/tags"
private const val HF_BASE =
    "https://huggingface.co/datasets/ame-la/danbooru-tags-data-zh/resolve/main/tags"

/** 归一化：NFKC + 小写 + 下划线/空白统一，译名/别名/原名同一套匹配。 */
fun normalizeTagKey(raw: String): String =
    Normalizer.normalize(raw, Normalizer.Form.NFKC)
        .lowercase(Locale.ROOT)
        .replace('_', ' ')
        .replace(Regex("\\s+"), " ")
        .trim()

class TagDataController(context: Context, private val scope: CoroutineScope) {
    private val appContext = context.applicationContext
    private val helper = object : SQLiteOpenHelper(appContext, "tags-zh.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE tags(tag TEXT PRIMARY KEY, category INTEGER, zh TEXT, " +
                    "count INTEGER, notes TEXT)",
            )
            db.execSQL("CREATE INDEX idx_tags_category ON tags(category)")
            db.execSQL(
                "CREATE TABLE aliases(alias_norm TEXT, alias TEXT, tag TEXT, " +
                    "PRIMARY KEY(alias_norm, tag))",
            )
            db.execSQL("CREATE INDEX idx_aliases_norm ON aliases(alias_norm)")
            db.execSQL("CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    var status by mutableStateOf("尚未检查标签数据")
        private set
    var progress by mutableStateOf<Float?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    /** 数据更新后自增，详情/搜索据此刷新。 */
    var readyVersion by mutableIntStateOf(0)
        private set
    var entryCount by mutableIntStateOf(0)
        private set
    var updatedAtText by mutableStateOf("未下载")
        private set

    init {
        scope.launch(Dispatchers.IO) { refreshMeta() }
    }

    fun checkAndUpdate(manual: Boolean = false) {
        if (busy) return
        busy = true
        scope.launch {
            var changed = false
            var downloadedAny = false
            try {
                status = "正在检查标签中文数据…"
                withContext(Dispatchers.IO) {
                    for ((index, name) in TAG_FILES.withIndex()) {
                        val result = updateCategory(name) { fraction ->
                            progress = (index + fraction) / TAG_FILES.size
                        }
                        if (result) {
                            changed = true
                            downloadedAny = true
                        }
                    }
                }
                if (changed) {
                    readyVersion++
                    status = "标签中文数据已更新（$entryCount 条）"
                } else {
                    status = if (entryCount > 0) {
                        "标签中文数据已是最新（$entryCount 条）"
                    } else {
                        "标签中文数据未下载"
                    }
                }
            } catch (e: Exception) {
                status = "标签数据更新失败：${e.message ?: e.javaClass.simpleName}"
            } finally {
                busy = false
                if (downloadedAny || manual) {
                    if (progress == null) progress = 1f
                    delay(3_000)
                }
                progress = null
            }
        }
    }

    /** 返回该分类是否有更新。ETag 未变 304 跳过；raw 失败走 HF 镜像。 */
    private fun updateCategory(name: String, onProgress: (Float) -> Unit): Boolean {
        val db = helper.writableDatabase
        val etag = meta(db, "etag_$name")
        try {
            val conn = open("$RAW_BASE/$name.csv")
            if (etag != null) conn.setRequestProperty("If-None-Match", etag)
            when (conn.responseCode) {
                304 -> return false
                200 -> {
                    val bytes = readBytes(conn, onProgress)
                    val newEtag = conn.getHeaderField("ETag")
                    replaceCategory(db, bytes)
                    if (newEtag != null) putMeta(db, "etag_$name", newEtag)
                    refreshMeta()
                    return true
                }
                else -> throw IllegalStateException("GitHub HTTP ${conn.responseCode}")
            }
        } catch (e: Exception) {
            // raw 不可达时走官方 HF 镜像全量拉该分类
            val conn = open("$HF_BASE/$name.csv")
            if (conn.responseCode != 200) throw e
            val bytes = readBytes(conn, onProgress)
            replaceCategory(db, bytes)
            refreshMeta()
            return true
        }
    }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            setRequestProperty("User-Agent", "nilbooru-tagdata")
            connectTimeout = 15_000
            readTimeout = 60_000
            instanceFollowRedirects = true
        }

    private fun readBytes(conn: HttpURLConnection, onProgress: (Float) -> Unit): ByteArray {
        val total = conn.contentLengthLong
        val out = java.io.ByteArrayOutputStream()
        conn.inputStream.use { input ->
            val buffer = ByteArray(64 * 1024)
            var done = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                out.write(buffer, 0, read)
                done += read
                if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
            }
        }
        return out.toByteArray()
    }

    private fun replaceCategory(db: SQLiteDatabase, csvBytes: ByteArray) {
        val text = csvBytes.toString(Charsets.UTF_8).trimStart('﻿')
        val rows = parseCsv(text)
        require(rows.size > 1 && rows[0].firstOrNull() == "tag") { "标签数据格式异常" }
        val category = rows[1].getOrNull(1)?.toIntOrNull()
            ?: throw IllegalStateException("标签数据分类异常")
        db.beginTransaction()
        try {
            db.execSQL(
                "DELETE FROM aliases WHERE tag IN (SELECT tag FROM tags WHERE category = ?)",
                arrayOf(category),
            )
            db.delete("tags", "category = ?", arrayOf(category.toString()))
            val tagStmt = db.compileStatement(
                "INSERT OR REPLACE INTO tags(tag, category, zh, count, notes) VALUES(?,?,?,?,?)",
            )
            val aliasStmt = db.compileStatement(
                "INSERT OR IGNORE INTO aliases(alias_norm, alias, tag) VALUES(?,?,?)",
            )
            for (row in rows.drop(1)) {
                if (row.size < 6) continue
                val tag = row[0]
                if (tag.isBlank()) continue
                val aliases = row[2].split('|').map { it.trim() }.filter { it.isNotEmpty() }
                val zh = row[3]
                tagStmt.bindString(1, tag)
                tagStmt.bindLong(2, row[1].toLongOrNull() ?: category.toLong())
                tagStmt.bindString(3, zh)
                tagStmt.bindLong(4, row[4].toLongOrNull() ?: 0L)
                tagStmt.bindString(5, row[5])
                tagStmt.executeInsert()
                // 原名、译名、别名全部进索引，中文/英文/昵称都能搜
                for (alias in (listOf(tag, zh) + aliases).distinct()) {
                    val norm = normalizeTagKey(alias)
                    if (norm.isEmpty()) continue
                    aliasStmt.bindString(1, norm)
                    aliasStmt.bindString(2, alias)
                    aliasStmt.bindString(3, tag)
                    aliasStmt.executeInsert()
                }
            }
            putMeta(db, "updated_at", System.currentTimeMillis().toString())
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun refreshMeta() {
        val db = helper.readableDatabase
        db.rawQuery("SELECT COUNT(*) FROM tags", null).use { cursor ->
            if (cursor.moveToFirst()) entryCount = cursor.getInt(0)
        }
        val updatedAt = meta(db, "updated_at")?.toLongOrNull()
        updatedAtText = if (updatedAt == null) {
            "未下载"
        } else {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(Date(updatedAt))
        }
    }

    fun databaseSizeText(): String {
        val file: File = appContext.getDatabasePath("tags-zh.db")
        return if (file.exists()) formatBytes(file.length()) else "0 B"
    }

    /** 批量查译名（详情页用）。 */
    fun lookup(tags: List<String>): Map<String, TagInfo> {
        if (tags.isEmpty()) return emptyMap()
        val db = helper.readableDatabase
        val placeholders = tags.joinToString(",") { "?" }
        val result = mutableMapOf<String, TagInfo>()
        db.rawQuery(
            "SELECT tag, category, zh, count, notes FROM tags WHERE tag IN ($placeholders)",
            tags.toTypedArray(),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result[cursor.getString(0)] = TagInfo(
                    tag = cursor.getString(0),
                    category = cursor.getInt(1),
                    zh = cursor.getString(2) ?: "",
                    count = cursor.getInt(3),
                    notes = cursor.getString(4) ?: "",
                    aliases = emptyList(),
                )
            }
        }
        return result
    }

    /** 单标签完整信息（含别名，信息页用）。 */
    fun info(tag: String): TagInfo? {
        val base = lookup(listOf(tag))[tag] ?: return null
        val db = helper.readableDatabase
        val aliases = mutableListOf<String>()
        db.rawQuery(
            "SELECT alias FROM aliases WHERE tag = ? ORDER BY alias",
            arrayOf(tag),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val alias = cursor.getString(0)
                if (alias != tag && alias != base.zh) aliases.add(alias)
            }
        }
        return base.copy(aliases = aliases)
    }

    /** 中文/别名/原名本地搜索：精确 > 前缀 > 包含，同级按图数。 */
    fun search(query: String, limit: Int = 20): List<TagSearchHit> {
        val q = normalizeTagKey(query)
        if (q.isEmpty()) return emptyList()
        val escaped = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        val db = helper.readableDatabase
        val result = mutableListOf<TagSearchHit>()
        db.rawQuery(
            """
            SELECT t.tag, t.zh, t.category, t.count,
              MIN(CASE WHEN a.alias_norm = ? THEN 0
                       WHEN a.alias_norm LIKE ? ESCAPE '\' THEN 1
                       ELSE 2 END) AS rank
            FROM aliases a JOIN tags t ON t.tag = a.tag
            WHERE a.alias_norm LIKE ? ESCAPE '\'
            GROUP BY t.tag
            ORDER BY rank, t.count DESC
            LIMIT ?
            """.trimIndent(),
            arrayOf(q, "$escaped%", "%$escaped%", limit.toString()),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    TagSearchHit(
                        tag = cursor.getString(0),
                        zh = cursor.getString(1) ?: "",
                        category = cursor.getInt(2),
                        count = cursor.getInt(3),
                    ),
                )
            }
        }
        return result
    }

    private fun meta(db: SQLiteDatabase, key: String): String? =
        db.rawQuery("SELECT value FROM meta WHERE key = ?", arrayOf(key)).use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    private fun putMeta(db: SQLiteDatabase, key: String, value: String) {
        db.insertWithOnConflict(
            "meta",
            null,
            ContentValues().apply {
                put("key", key)
                put("value", value)
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }
}

/** RFC4180 CSV 解析（引号、转义、字段内换行）。 */
fun parseCsv(text: String): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val field = StringBuilder()
    var inQuotes = false
    var i = 0
    while (i < text.length) {
        val c = text[i]
        when {
            inQuotes -> when {
                c == '"' && i + 1 < text.length && text[i + 1] == '"' -> {
                    field.append('"')
                    i++
                }
                c == '"' -> inQuotes = false
                else -> field.append(c)
            }
            c == '"' -> inQuotes = true
            c == ',' -> {
                row.add(field.toString())
                field.setLength(0)
            }
            c == '\n' || c == '\r' -> {
                if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                row.add(field.toString())
                field.setLength(0)
                if (row.any { it.isNotEmpty() }) rows.add(row)
                row = mutableListOf()
            }
            else -> field.append(c)
        }
        i++
    }
    if (field.isNotEmpty() || row.isNotEmpty()) {
        row.add(field.toString())
        if (row.any { it.isNotEmpty() }) rows.add(row)
    }
    return rows
}
