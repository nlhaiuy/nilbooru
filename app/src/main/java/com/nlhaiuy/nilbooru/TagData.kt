package com.nlhaiuy.nilbooru

import android.content.Context
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.Upsert
import androidx.room3.immediateTransaction
import androidx.room3.migration.Migration
import androidx.room3.useWriterConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import java.io.File
import java.util.concurrent.TimeUnit
import okhttp3.Request
import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 标签中文数据（amenorira/danbooru-tags-data-zh，MITNC-1.0）：
 * 运行时下载全量 CSV（译名/别名/注释全保留）进 Room 3 本地库，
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

@Entity(tableName = "tags", indices = [Index(value = ["category"])])
data class TagEntity(
    @PrimaryKey val tag: String,
    val category: Int,
    val zh: String,
    val count: Int,
    val notes: String,
)

@Entity(
    tableName = "aliases",
    primaryKeys = ["alias_norm", "tag"],
    indices = [Index(value = ["alias_norm"])],
)
data class AliasEntity(
    val alias_norm: String,
    val alias: String,
    val tag: String,
)

/** 每分类 CSV 的 ETag（替代旧 meta key/value 串表，类型化）。 */
@Entity(tableName = "category_etags")
data class CategoryEtagEntity(
    @PrimaryKey val category: String,
    val etag: String,
)

/** 标签数据单行状态：上次成功更新时间（毫秒，null = 未下载）。 */
@Entity(tableName = "tag_data_state")
data class TagDataStateEntity(
    @PrimaryKey val id: Int = 1,
    val updatedAt: Long? = null,
)

data class TagSearchRow(
    val tag: String,
    val zh: String,
    val category: Int,
    val count: Int,
    val match_rank: Int,
)

@Dao
interface TagDao {
    @Query("SELECT COUNT(*) FROM tags")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM tags WHERE category = :category")
    suspend fun countCategory(category: Int): Int

    @Query("DELETE FROM category_etags WHERE category = :category")
    suspend fun deleteEtag(category: String)

    @Query("SELECT etag FROM category_etags WHERE category = :category")
    suspend fun etag(category: String): String?

    @Upsert
    suspend fun putEtag(entity: CategoryEtagEntity)

    @Query("SELECT * FROM tag_data_state WHERE id = 1")
    suspend fun tagDataState(): TagDataStateEntity?

    @Upsert
    suspend fun putTagDataState(entity: TagDataStateEntity)

    @Query("DELETE FROM aliases WHERE tag IN (SELECT tag FROM tags WHERE category = :category)")
    suspend fun deleteAliasesOfCategory(category: Int)

    @Query("DELETE FROM tags WHERE category = :category")
    suspend fun deleteCategory(category: Int)

    @Upsert
    suspend fun insertTags(tags: List<TagEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAliases(aliases: List<AliasEntity>)

    @Query("SELECT * FROM tags WHERE tag IN (:tags)")
    suspend fun lookup(tags: List<String>): List<TagEntity>

    @Query("SELECT alias FROM aliases WHERE tag = :tag ORDER BY alias")
    suspend fun aliasesOf(tag: String): List<String>

    @Query(
        """
        SELECT t.tag AS tag, t.zh AS zh, t.category AS category, t.count AS count,
          MIN(CASE WHEN a.alias_norm = :exact THEN 0
                   WHEN a.alias_norm LIKE :prefix ESCAPE '\' THEN 1
                   ELSE 2 END) AS match_rank
        FROM aliases a JOIN tags t ON t.tag = a.tag
        WHERE a.alias_norm LIKE :contains ESCAPE '\'
        GROUP BY t.tag
        ORDER BY match_rank, t.count DESC
        LIMIT :limit
        """,
    )
    suspend fun search(
        exact: String,
        prefix: String,
        contains: String,
        limit: Int,
    ): List<TagSearchRow>
}

@Database(
    entities = [
        TagEntity::class,
        AliasEntity::class,
        CategoryEtagEntity::class,
        TagDataStateEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class TagDatabase : RoomDatabase() {
    abstract fun tagDao(): TagDao
}


/**
 * v1→v2 迁移语句（语句抽常量表，JVM 单测真跑同一份）：
 * meta 串表拆成 category_etags（etag_<分类>）与 tag_data_state
 * （updated_at 转 Long，非纯数字置 null 与旧 toLongOrNull 一致），
 * 搬完删旧表。标签/别名数据原样保留。
 */
internal val MIGRATION_TAG_1_2_STATEMENTS = listOf(
    "CREATE TABLE IF NOT EXISTS category_etags (" +
        "category TEXT NOT NULL, etag TEXT NOT NULL, PRIMARY KEY(category))",
    "INSERT OR IGNORE INTO category_etags (category, etag) " +
        "SELECT substr(key, 6), value FROM meta WHERE substr(key, 1, 5) = 'etag_'",
    "CREATE TABLE IF NOT EXISTS tag_data_state (" +
        "id INTEGER NOT NULL, updatedAt INTEGER, PRIMARY KEY(id))",
    "INSERT INTO tag_data_state (id, updatedAt) SELECT 1, " +
        "CASE WHEN value <> '' AND value NOT GLOB '*[^0-9]*' " +
        "THEN CAST(value AS INTEGER) ELSE NULL END " +
        "FROM meta WHERE key = 'updated_at'",
    "DROP TABLE meta",
)

private val MIGRATION_TAG_1_2 = Migration(1, 2) { connection ->
    for (sql in MIGRATION_TAG_1_2_STATEMENTS) {
        val statement = connection.prepare(sql)
        try {
            statement.step()
        } finally {
            statement.close()
        }
    }
}

/** 标签数据界面状态（数据层 StateFlow，界面 collectAsStateWithLifecycle）。 */
data class TagDataState(
    val status: String = "尚未检查标签数据",
    val progress: Float? = null,
    val busy: Boolean = false,
    /** 数据更新后自增，详情/搜索据此刷新。 */
    val readyVersion: Int = 0,
    val entryCount: Int = 0,
    val updatedAtText: String = "未下载",
)

/** 文件名 -> Danbooru 分类编号，固定映射，不从数据内容推断。 */
private val TAG_FILES = linkedMapOf(
    "artist" to 1,
    "character" to 4,
    "copyright" to 3,
    "general" to 0,
    "meta" to 5,
)
private val TAG_CSV_HEADER = listOf("tag", "category", "aliases", "zh", "count", "notes")
private const val RAW_BASE =
    "https://raw.githubusercontent.com/amenorira/danbooru-tags-data-zh/main/tags"
private const val HF_BASE =
    "https://huggingface.co/datasets/ame-la/danbooru-tags-data-zh/resolve/main/tags"
private const val DB_NAME = "tags-zh-room.db"

/** 归一化：NFKC + 小写 + 下划线/空白统一，译名/别名/原名同一套匹配。 */
fun normalizeTagKey(raw: String): String =
    Normalizer.normalize(raw, Normalizer.Form.NFKC)
        .lowercase(Locale.ROOT)
        .replace('_', ' ')
        .replace(Regex("\\s+"), " ")
        .trim()

class TagDataController(context: Context, private val scope: CoroutineScope) {
    private val appContext = context.applicationContext
    // 每进程单例共用（同 DataRepository）：控制器重建不产生第二个
    // Room 实例，失效通知只有一份
    private val db: TagDatabase = database(appContext)
    private val dao: TagDao = db.tagDao()

    private val _state = MutableStateFlow(TagDataState())
    val state: StateFlow<TagDataState> = _state.asStateFlow()

    private fun updateState(transform: (TagDataState) -> TagDataState) {
        _state.update(transform)
    }

    init {
        // 旧原生 SQLite 库（compare-24 一版）数据可重下，直接清掉不留双份
        appContext.deleteDatabase("tags-zh.db")
        scope.launch { refreshMeta() }
    }

    fun checkAndUpdate(manual: Boolean = false) {
        if (_state.value.busy) return
        updateState { it.copy(busy = true) }
        scope.launch {
            var changed = false
            var downloadedAny = false
            // 单分类失败不阻塞其余分类：逐个隔离，失败分类与原因汇总可见
            val failures = mutableListOf<String>()
            try {
                updateState { it.copy(status = "正在检查标签中文数据…") }
                for ((index, name) in TAG_FILES.keys.withIndex()) {
                    try {
                        val result = updateCategory(name) { fraction ->
                            updateState {
                                it.copy(progress = (index + fraction) / TAG_FILES.size)
                            }
                        }
                        if (result) {
                            changed = true
                            downloadedAny = true
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        val reason = e.message ?: e.javaClass.simpleName
                        android.util.Log.w("TagData", "分类 $name 更新失败：$reason", e)
                        failures += "$name（$reason）"
                    }
                }
                refreshMeta()
                if (changed) {
                    updateState { it.copy(readyVersion = it.readyVersion + 1) }
                }
                val entryCount = _state.value.entryCount
                val status = when {
                    failures.isEmpty() && changed ->
                        "标签中文数据已更新（$entryCount 条）"
                    failures.isEmpty() -> if (entryCount > 0) {
                        "标签中文数据已是最新（$entryCount 条）"
                    } else {
                        "标签中文数据未下载"
                    }
                    changed ->
                        "标签中文数据部分更新（$entryCount 条），" +
                            "失败分类：${failures.joinToString("、")}"
                    else ->
                        "标签数据更新失败，失败分类：${failures.joinToString("、")}"
                }
                updateState { it.copy(status = status) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 循环外异常（refreshMeta 等）：已入库部分也要刷新界面
                if (changed) {
                    updateState { it.copy(readyVersion = it.readyVersion + 1) }
                }
                updateState {
                    it.copy(
                        status = "标签数据更新失败：${e.message ?: e.javaClass.simpleName}",
                    )
                }
            } finally {
                updateState { it.copy(busy = false) }
                try {
                    if (downloadedAny || manual) {
                        if (_state.value.progress == null) {
                            updateState { it.copy(progress = 1f) }
                        }
                        delay(3_000)
                    }
                } finally {
                    updateState { it.copy(progress = null) }
                }
            }
        }
    }

    /**
     * 返回该分类是否有更新。ETag 未变 304 跳过；raw 失败走 HF 镜像。
     *
     * 整段在 IO：调用方的 scope 是主线程，`responseCode` 触发连接、读 body、
     * CSV 解析（约 10 万行）与入库都不能留在主线程——compare-25 只把读 body
     * 切了 IO，连接那步在主线程直接抛 NetworkOnMainThreadException。
     * onProgress 写 StateFlow，跨线程写安全。
     */
    private suspend fun updateCategory(name: String, onProgress: (Float) -> Unit): Boolean =
        withContext(Dispatchers.IO) {
            val etag = dao.etag(name)
            val rawError = try {
                val request = request("$RAW_BASE/$name.csv", etag)
                val file = File(appContext.cacheDir, "tagdata-$name.csv.tmp")
                try {
                    val result = file.outputStream().use { sink ->
                        Http.download(request, sink, tagClient) { done, total ->
                            if (total > 0) {
                                onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                            }
                        }
                    }
                    when (result.code) {
                        304 -> return@withContext false
                        200 -> {
                            checkComplete(name, result)
                            try {
                                replaceCategory(name, file)
                            } finally {
                                file.delete()
                            }
                            if (result.etag != null) {
                                dao.putEtag(CategoryEtagEntity(name, result.etag))
                            }
                            refreshMeta()
                            return@withContext true
                        }
                        else -> throw IllegalStateException("GitHub HTTP ${result.code}")
                    }
                } catch (e: Exception) {
                    file.delete()
                    throw e
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e
            }
            // raw 不可达时走官方 HF 镜像全量拉该分类；两边都失败时两个原因都报
            try {
                val file = File(appContext.cacheDir, "tagdata-$name.csv.tmp")
                try {
                    val result = file.outputStream().use { sink ->
                        Http.download(request("$HF_BASE/$name.csv", null), sink, tagClient) { done, total ->
                            if (total > 0) {
                                onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                            }
                        }
                    }
                    if (result.code != 200) {
                        throw IllegalStateException("HF HTTP ${result.code}")
                    }
                    checkComplete(name, result)
                    try {
                        replaceCategory(name, file)
                    } finally {
                        file.delete()
                    }
                } catch (e: Exception) {
                    file.delete()
                    throw e
                }
                // HF 版本与 raw ETag 不对应，清掉旧 ETag，下次 raw 全量对齐
                dao.deleteEtag(name)
                refreshMeta()
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                throw IllegalStateException(
                    "GitHub raw 失败（${rawError.message ?: rawError.javaClass.simpleName}），" +
                        "HF 镜像也失败（${e.message ?: e.javaClass.simpleName}）",
                    e,
                )
            }
        }

    /** 标签 CSV 下载客户端：共享连接池，读超时放宽到 60 秒（大文件）。 */
    private val tagClient = Http.client.newBuilder()
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun request(url: String, etag: String?): Request =
        Request.Builder()
            .url(url)
            .header("User-Agent", "nilbooru-tagdata")
            // identity 编码使 Content-Length 与实际字节数可比对（完整性校验）
            .header("Accept-Encoding", "identity")
            .apply { if (etag != null) header("If-None-Match", etag) }
            .build()

    /** 完整性校验：Content-Length 与实际字节数不一致即丢弃报错。 */
    private fun checkComplete(name: String, result: Http.DownloadResult) {
        require(result.totalBytes < 0 || result.doneBytes == result.totalBytes) {
            "标签数据下载不完整（${result.doneBytes}/${result.totalBytes} 字节）"
        }
    }

    /**
     * 两遍流式处理临时文件，内存只驻留一批行：
     * 第一遍校验表头整行、统计有效行数并与旧数据量级比对（残缺数据拒绝入库）；
     * 第二遍在单个事务里删旧插新，失败回滚旧数据完好。
     */
    private suspend fun replaceCategory(name: String, file: File) {
        val category = TAG_FILES.getValue(name)
        var newCount = 0
        var skipped = 0
        file.bufferedReader(Charsets.UTF_8).use { reader ->
            val csv = CsvReader(reader)
            val header = csv.nextRow()?.map { it.trimStart('\uFEFF') }
            require(header == TAG_CSV_HEADER) { "标签数据表头异常：$header" }
            while (true) {
                val row = csv.nextRow() ?: break
                if (isValidTagRow(row, category)) newCount++ else skipped++
            }
        }
        val oldCount = dao.countCategory(category)
        require(oldCount == 0 || newCount * 2 >= oldCount) {
            "标签数据行数异常（新 $newCount / 旧 $oldCount），拒绝覆盖"
        }
        require(newCount > 0) { "标签数据为空" }
        db.useWriterConnection { connection ->
            connection.immediateTransaction {
                dao.deleteAliasesOfCategory(category)
                dao.deleteCategory(category)
                file.bufferedReader(Charsets.UTF_8).use { reader ->
                    val csv = CsvReader(reader)
                    csv.nextRow() // 表头，第一遍已校验
                    val tags = mutableListOf<TagEntity>()
                    val aliases = mutableListOf<AliasEntity>()
                    suspend fun flush() {
                        if (tags.isNotEmpty()) dao.insertTags(tags.toList())
                        if (aliases.isNotEmpty()) dao.insertAliases(aliases.toList())
                        tags.clear()
                        aliases.clear()
                    }
                    while (true) {
                        val row = csv.nextRow() ?: break
                        if (!isValidTagRow(row, category)) continue
                        val tag = row[0]
                        val zh = row[3]
                        tags.add(
                            TagEntity(
                                tag = tag,
                                category = category,
                                zh = zh,
                                count = row[4].toIntOrNull() ?: 0,
                                notes = row[5],
                            ),
                        )
                        // 原名、译名、别名全部进索引，中文/英文/昵称都能搜
                        val names = (listOf(tag, zh) +
                            row[2].split('|').map { it.trim() }.filter { it.isNotEmpty() })
                            .distinct()
                        for (alias in names) {
                            val norm = normalizeTagKey(alias)
                            if (norm.isNotEmpty()) aliases.add(AliasEntity(norm, alias, tag))
                        }
                        if (tags.size >= 500) flush()
                    }
                    flush()
                }
                dao.putTagDataState(
                    TagDataStateEntity(updatedAt = System.currentTimeMillis()),
                )
            }
        }
        if (skipped > 0) {
            android.util.Log.w("TagData", "$name 跳过 $skipped 行（字段不足/分类不符/空标签）")
        }
    }

    /** 有效行：字段齐、标签非空、行内分类与文件分类一致（不一致跳过，不串分类）。 */
    private fun isValidTagRow(row: List<String>, category: Int): Boolean =
        row.size >= 6 && row[0].isNotBlank() && row[1].toIntOrNull() == category

    private suspend fun refreshMeta() {
        val count = dao.count()
        val updatedAt = dao.tagDataState()?.updatedAt
        updateState {
            it.copy(
                entryCount = count,
                updatedAtText = if (updatedAt == null) {
                    "未下载"
                } else {
                    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)
                        .withZone(ZoneId.systemDefault())
                        .format(Instant.ofEpochMilli(updatedAt))
                },
            )
        }
    }

    fun databaseSizeText(): String {
        val file: File = appContext.getDatabasePath(DB_NAME)
        return if (file.exists()) formatBytes(file.length()) else "0 B"
    }

    /** 批量查译名（详情页用）。 */
    suspend fun lookup(tags: List<String>): Map<String, TagInfo> {
        if (tags.isEmpty()) return emptyMap()
        return dao.lookup(tags).associate { entity ->
            entity.tag to TagInfo(
                tag = entity.tag,
                category = entity.category,
                zh = entity.zh,
                count = entity.count,
                notes = entity.notes,
                aliases = emptyList(),
            )
        }
    }

    /** 单标签完整信息（含别名，信息页用）。 */
    suspend fun info(tag: String): TagInfo? {
        val base = lookup(listOf(tag))[tag] ?: return null
        val aliases = dao.aliasesOf(tag).filter { it != tag && it != base.zh }
        return base.copy(aliases = aliases)
    }

    /** 中文/别名/原名本地搜索：精确 > 前缀 > 包含，同级按图数。 */
    suspend fun search(query: String, limit: Int = 20): List<TagSearchHit> {
        val q = normalizeTagKey(query)
        if (q.isEmpty()) return emptyList()
        val escaped = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        return dao.search(q, "$escaped%", "%$escaped%", limit).map { row ->
            TagSearchHit(tag = row.tag, zh = row.zh, category = row.category, count = row.count)
        }
    }

    companion object {
        @Volatile
        private var sharedDatabase: TagDatabase? = null

        private fun database(context: Context): TagDatabase =
            sharedDatabase ?: synchronized(this) {
                sharedDatabase ?: Room.databaseBuilder(
                    context.applicationContext,
                    TagDatabase::class.java,
                    DB_NAME,
                )
                    // Room 3 官方接法：显式给 SQLiteDriver，AndroidSQLiteDriver 走系统 SQLite。
                    .setDriver(AndroidSQLiteDriver())
                    .addMigrations(MIGRATION_TAG_1_2)
                    // 标签数据可全量重下：无迁移路径的版本（未来跳版/
                    // 降级）破坏性重建，不因缺迁移崩溃；有路径仍走迁移
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { sharedDatabase = it }
            }
    }
}

/**
 * RFC4180 流式 CSV 解析：引号仅在字段开头有效，字段内 "" 转义为一个引号，
 * 引号字段可含逗号/换行；字段中间的引号按普通字符处理（注释里常见）；
 * 引号未闭合、闭合引号后跟非法字符均报错，不静默吞数据。
 */
class CsvReader(private val reader: java.io.Reader) {
    private var pushback: Int = EMPTY

    private fun read(): Int {
        if (pushback != EMPTY) {
            val c = pushback
            pushback = EMPTY
            return c
        }
        return reader.read()
    }

    private fun unread(c: Int) {
        pushback = c
    }

    /** 下一行字段；文件结束返回 null。空行跳过。 */
    fun nextRow(): List<String>? {
        while (true) {
            val row = readRow() ?: return null
            if (row.any { it.isNotEmpty() }) return row
        }
    }

    private fun readRow(): List<String>? {
        val fields = mutableListOf<String>()
        val field = StringBuilder()
        var atFieldStart = true
        var inQuotes = false
        var afterQuote = false
        var sawAny = false
        while (true) {
            val c = read()
            if (c < 0) {
                require(!inQuotes) { "CSV 引号未闭合" }
                if (!sawAny && fields.isEmpty() && field.isEmpty()) return null
                fields.add(field.toString())
                return fields
            }
            sawAny = true
            val ch = c.toChar()
            when {
                inQuotes -> when (ch) {
                    '"' -> {
                        val next = read()
                        if (next == '"'.code) {
                            field.append('"')
                        } else {
                            inQuotes = false
                            afterQuote = true
                            if (next >= 0) unread(next)
                        }
                    }
                    else -> field.append(ch)
                }
                afterQuote -> when (ch) {
                    ',' -> {
                        fields.add(field.toString())
                        field.setLength(0)
                        atFieldStart = true
                        afterQuote = false
                    }
                    '\n', '\r' -> {
                        if (ch == '\r') {
                            val next = read()
                            if (next >= 0 && next != '\n'.code) unread(next)
                        }
                        fields.add(field.toString())
                        return fields
                    }
                    else -> throw IllegalStateException("CSV 闭合引号后非法字符：$ch")
                }
                atFieldStart && ch == '"' -> {
                    inQuotes = true
                    atFieldStart = false
                }
                ch == ',' -> {
                    fields.add(field.toString())
                    field.setLength(0)
                    atFieldStart = true
                }
                ch == '\n' || ch == '\r' -> {
                    if (ch == '\r') {
                        val next = read()
                        if (next >= 0 && next != '\n'.code) unread(next)
                    }
                    fields.add(field.toString())
                    return fields
                }
                else -> {
                    field.append(ch)
                    atFieldStart = false
                }
            }
        }
    }

    private companion object {
        const val EMPTY = -2
    }
}

/** 全量解析（测试/小数据用）；大文件走 CsvReader 流式。 */
fun parseCsv(text: String): List<List<String>> {
    val csv = CsvReader(text.reader())
    val rows = mutableListOf<List<String>>()
    while (true) rows.add(csv.nextRow() ?: break)
    return rows
}
