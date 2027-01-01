package com.nlhaiuy.nilbooru

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/**
 * 应用私有存储（Preferences DataStore 1.3.0，官方 SharedPreferences
 * 迁移接法）：旧 SharedPreferences「nilbooru」中类型化 key 由
 * [SharedPreferencesMigration] 在首次读取前搬入 DataStore 并删旧 key；
 * 黑名单/保存的搜索/seen 不进 DataStore——它们真相在 Room，由
 * importLegacy 读旧 SP 导入后删 key（双真相消除）；旧明文凭据与
 * 已删设置残留 key 在首次加载时清理（见 [load]）。
 *
 * 登录凭据是唯一真相源：用户名与 API key 用 Android Keystore 里的
 * AES-256-GCM 密钥加密后存 DataStore（密钥不出 Keystore、不可导出；
 * EncryptedSharedPreferences 已被 Jetpack 弃用，官方现行做法即
 * Keystore 直管）。界面状态只镜像用户名做显示，api_key 不进
 * UiState/Bundle/日志，Repository 每次现读本存储。解密失败（密钥被
 * 系统失效等）视为未登录并清掉密文，不崩不造假。
 *
 * 读 API 同步读进程内快照（凭据 lambda 与 ViewModel 初始状态
 * 同步依赖登录态/筛选/排序；纯异步 Flow 首帧为空再跳变体验更差）。
 * 快照冷启动由 MainActivity 在 IO 线程 [preload] 后才 setContent
 * （系统 splash 覆盖等待，主线程不阻塞）；未预载时首次创建仍
 * 同步兜底加载（Worker 等后台线程）。登录/退出写是 suspend：
 * 先更新快照再 IO await 落盘后返回，不因进程被杀丢登录态。
 * 解密在加载期（IO）一次完成并缓存明文于快照，读凭据不再
 * 每次走 Keystore 解密（明文只在进程内存，不落盘/不进状态）。
 */
private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "nilbooru",
    produceMigrations = { context ->
        listOf(
            SharedPreferencesMigration(
                context,
                "nilbooru",
                setOf(
                    Prefs.KEY_LOGIN_ENC,
                    Prefs.KEY_API_KEY_ENC,
                    Prefs.KEY_AUTO_UPDATE,
                    Prefs.KEY_VIDEO_MUTED,
                    Prefs.KEY_FLICKER_PROBE,
                    Prefs.KEY_FEED_FILTER,
                    Prefs.KEY_GALLERY_SORT,
                ),
            ),
        )
    },
)

/** 类型化筛选的存储映射（纯逻辑，可单测）：枚举存名、数值存 Int，非法值回默认档。 */
internal fun feedFilterFromStored(
    rating: String?,
    type: String?,
    minScore: Int?,
    minFav: Int?,
    date: String?,
    resolution: String?,
): FeedFilter {
    fun <T : Enum<T>> pick(values: Array<T>, name: String?, fallback: T): T =
        values.firstOrNull { it.name == name } ?: fallback
    return FeedFilter(
        rating = pick(RatingFilter.entries.toTypedArray(), rating, RatingFilter.ALL),
        type = pick(TypeFilter.entries.toTypedArray(), type, TypeFilter.ALL),
        minScore = minScore?.takeIf { it in MIN_COUNT_PRESETS } ?: 0,
        minFav = minFav?.takeIf { it in MIN_COUNT_PRESETS } ?: 0,
        date = pick(DateFilter.entries.toTypedArray(), date, DateFilter.ALL),
        resolution = pick(
            ResolutionFilter.entries.toTypedArray(),
            resolution,
            ResolutionFilter.ALL,
        ),
    )
}

class Prefs(context: Context) {
    private val appContext = context.applicationContext

    init {
        ensureLoaded(appContext)
    }

    val loginName: String?
        get() = snapshot.loginName

    val apiKey: String?
        get() = snapshot.apiKey

    /** 登录写入：两份密文一次 edit 原子落盘并 await，不留半套凭据。 */
    suspend fun setLogin(name: String, key: String) {
        val nameEnc = withContext(Dispatchers.IO) { encrypt(name) }
        val keyEnc = withContext(Dispatchers.IO) { encrypt(key) }
        updateSnapshot {
            it.copy(
                loginNameEnc = nameEnc, apiKeyEnc = keyEnc,
                loginName = name, apiKey = key,
            )
        }
        withContext(Dispatchers.IO) {
            appContext.settingsDataStore.edit { prefs ->
                prefs[KEY_LOGIN_ENC_PREF] = nameEnc
                prefs[KEY_API_KEY_ENC_PREF] = keyEnc
            }
        }
    }

    suspend fun clearLogin() {
        updateSnapshot {
            it.copy(
                loginNameEnc = null, apiKeyEnc = null,
                loginName = null, apiKey = null,
            )
        }
        withContext(Dispatchers.IO) {
            appContext.settingsDataStore.edit { prefs ->
                prefs.remove(KEY_LOGIN_ENC_PREF)
                prefs.remove(KEY_API_KEY_ENC_PREF)
            }
        }
        // 旧明文残留一并清（正常路径首次加载已清，这里兜底）
        val sp = appContext.getSharedPreferences("nilbooru", Context.MODE_PRIVATE)
        if (sp.contains(KEY_LOGIN) || sp.contains(KEY_API_KEY)) {
            sp.edit().remove(KEY_LOGIN).remove(KEY_API_KEY).apply()
        }
    }

    /** 启动时自动检查更新（默认开，设置页开关）。 */
    var autoUpdate: Boolean
        get() = snapshot.autoUpdate
        set(value) {
            updateSnapshot { it.copy(autoUpdate = value) }
            editAsync { it[KEY_AUTO_UPDATE_PREF] = value }
        }

    /** 闪烁探针开关（默认开，设置页可关，关时零记录）。 */
    var flickerProbeEnabled: Boolean
        get() = snapshot.flickerProbeEnabled
        set(value) {
            updateSnapshot { it.copy(flickerProbeEnabled = value) }
            editAsync { it[KEY_FLICKER_PROBE_PREF] = value }
        }

    /** 消融开关位掩码（测试版跳列排查，重启保留）。 */
    var ablationMask: Int
        get() = snapshot.ablationMask
        set(value) {
            updateSnapshot { it.copy(ablationMask = value) }
            editAsync { it[KEY_ABLATION_PREF] = value }
        }

    /** 视频静音偏好（默认静音，跨视频记住）。 */
    var videoMuted: Boolean
        get() = snapshot.videoMuted
        set(value) {
            updateSnapshot { it.copy(videoMuted = value) }
            editAsync { it[KEY_VIDEO_MUTED_PREF] = value }
        }

    /** 图库/搜索筛选状态（类型化 key 存储，重启保留）。 */
    var feedFilter: FeedFilter
        get() = snapshot.feedFilter
        set(value) {
            updateSnapshot { it.copy(feedFilter = value) }
            editAsync { prefs ->
                prefs[KEY_FILTER_RATING] = value.rating.name
                prefs[KEY_FILTER_TYPE] = value.type.name
                prefs[KEY_FILTER_MIN_SCORE] = value.minScore
                prefs[KEY_FILTER_MIN_FAV] = value.minFav
                prefs[KEY_FILTER_DATE] = value.date.name
                prefs[KEY_FILTER_RESOLUTION] = value.resolution.name
            }
        }

    /** 顶栏排序（重启保留）；从未设置过为 null，调用方回默认档。 */
    var gallerySort: GallerySort?
        get() = snapshot.gallerySort
        set(value) {
            updateSnapshot { it.copy(gallerySort = value) }
            editAsync { prefs ->
                if (value == null) {
                    prefs.remove(KEY_GALLERY_SORT_PREF)
                } else {
                    prefs[KEY_GALLERY_SORT_PREF] = value.name
                }
            }
        }

    private fun editAsync(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        NilbooruApp.applicationScope.launch { appContext.settingsDataStore.edit(block) }
    }

    private data class Snapshot(
        val loginNameEnc: String? = null,
        val apiKeyEnc: String? = null,
        val loginName: String? = null,
        val apiKey: String? = null,
        val autoUpdate: Boolean = true,
        val videoMuted: Boolean = true,
        val flickerProbeEnabled: Boolean = true,
        val ablationMask: Int = 0,
        val feedFilter: FeedFilter = FeedFilter(),
        val gallerySort: GallerySort? = null,
    )

    companion object {
        // 旧 SP / DataStore 共用 key 名（迁移按名搬运，改名即丢数据）
        const val KEY_LOGIN_ENC = "login_name_enc"
        const val KEY_API_KEY_ENC = "api_key_enc"
        const val KEY_AUTO_UPDATE = "auto_update"
        const val KEY_VIDEO_MUTED = "video_muted"
        const val KEY_FLICKER_PROBE = "flicker_probe_enabled"
        const val KEY_FEED_FILTER = "feed_filter"
        const val KEY_GALLERY_SORT = "gallery_sort"

        private const val KEY_LOGIN = "login_name"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_ALIAS = "nilbooru_credentials"
        private const val KEY_QUALITY_SAMPLE = "viewer_quality_sample"

        private val KEY_LOGIN_ENC_PREF = stringPreferencesKey(KEY_LOGIN_ENC)
        private val KEY_API_KEY_ENC_PREF = stringPreferencesKey(KEY_API_KEY_ENC)
        private val KEY_AUTO_UPDATE_PREF = booleanPreferencesKey(KEY_AUTO_UPDATE)
        private val KEY_VIDEO_MUTED_PREF = booleanPreferencesKey(KEY_VIDEO_MUTED)
        private val KEY_FLICKER_PROBE_PREF = booleanPreferencesKey(KEY_FLICKER_PROBE)
        private val KEY_ABLATION_PREF = intPreferencesKey("ablation_mask")
        private val KEY_FEED_FILTER_PREF = stringPreferencesKey(KEY_FEED_FILTER)
        private val KEY_GALLERY_SORT_PREF = stringPreferencesKey(KEY_GALLERY_SORT)
        private val KEY_FILTER_RATING = stringPreferencesKey("filter_rating")
        private val KEY_FILTER_TYPE = stringPreferencesKey("filter_type")
        private val KEY_FILTER_MIN_SCORE = intPreferencesKey("filter_min_score")
        private val KEY_FILTER_MIN_FAV = intPreferencesKey("filter_min_fav")
        private val KEY_FILTER_DATE = stringPreferencesKey("filter_date")
        private val KEY_FILTER_RESOLUTION = stringPreferencesKey("filter_resolution")

        private fun secretKey(): SecretKey {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let {
                return it.secretKey
            }
            val generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES,
                "AndroidKeyStore",
            )
            generator.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            return generator.generateKey()
        }

        /** 密文格式：Base64(IV) + ":" + Base64(ciphertext)，GCM 随机 IV 每次不同。 */
        private fun encrypt(plain: String): String {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            val body = Base64.encodeToString(
                cipher.doFinal(plain.toByteArray(Charsets.UTF_8)),
                Base64.NO_WRAP,
            )
            return "$iv:$body"
        }

        private fun decrypt(stored: String): String? = runCatching {
            val parts = stored.split(":", limit = 2)
            require(parts.size == 2)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                secretKey(),
                GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)),
            )
            String(
                cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)),
                Charsets.UTF_8,
            )
        }.getOrNull()

        @Volatile
        private var snapshotRef: Snapshot? = null

        private val snapshot: Snapshot
            get() = checkNotNull(snapshotRef) { "Prefs 未加载" }

        @Synchronized
        private fun updateSnapshot(transform: (Snapshot) -> Snapshot) {
            snapshotRef = transform(snapshot)
        }

        /**
         * 进程内首次创建时同步加载一次：DataStore 首次读触发
         * SharedPreferencesMigration；随后处理不进 DataStore 的旧
         * 数据——明文凭据加密迁入/删除、旧 feed_filter 串解析为
         * 类型化 key 后删除、已删设置残留 key 删除。黑名单/保存
         * 搜索旧 key 不在此删（importLegacy 导入 Room 后删）。
         */
        /** 冷启动预载：IO 线程完成首次加载，之后同步读快照零阻塞。 */
        suspend fun preload(context: Context) {
            if (snapshotRef != null) return
            withContext(Dispatchers.IO) { ensureLoaded(context.applicationContext) }
        }

        @Synchronized
        private fun ensureLoaded(context: Context) {
            if (snapshotRef != null) return
            val appContext = context.applicationContext
            var prefs = runBlocking(Dispatchers.IO) {
                appContext.settingsDataStore.data.first()
            }
            val sp = appContext.getSharedPreferences("nilbooru", Context.MODE_PRIVATE)

            // 旧明文凭据：无密文时加密迁入 DataStore，有密文时直接删明文
            val legacyName = sp.getString(KEY_LOGIN, null)
            val legacyKey = sp.getString(KEY_API_KEY, null)
            var loginNameEnc = prefs[KEY_LOGIN_ENC_PREF]
            var apiKeyEnc = prefs[KEY_API_KEY_ENC_PREF]
            if (legacyName != null || legacyKey != null) {
                if (loginNameEnc == null && legacyName != null) {
                    loginNameEnc = encrypt(legacyName)
                }
                if (apiKeyEnc == null && legacyKey != null) {
                    apiKeyEnc = encrypt(legacyKey)
                }
                val nameEnc = loginNameEnc
                val keyEnc = apiKeyEnc
                prefs = runBlocking(Dispatchers.IO) {
                    appContext.settingsDataStore.edit { store ->
                        if (nameEnc != null) store[KEY_LOGIN_ENC_PREF] = nameEnc
                        if (keyEnc != null) store[KEY_API_KEY_ENC_PREF] = keyEnc
                    }
                }
                sp.edit().remove(KEY_LOGIN).remove(KEY_API_KEY).commit()
            }
            // 旧「查看器画质」设置残留 key 清掉
            if (sp.contains(KEY_QUALITY_SAMPLE)) {
                sp.edit().remove(KEY_QUALITY_SAMPLE).commit()
            }

            // 旧 feed_filter 逗号串 -> 类型化 key；旧 7 段 sort 段在
            // gallery_sort 缺失时迁为顶栏排序，之后删旧串不留双真相
            var gallerySort = prefs[KEY_GALLERY_SORT_PREF]
                ?.let { name -> GallerySort.entries.firstOrNull { it.name == name } }
            val legacyFilter = prefs[KEY_FEED_FILTER_PREF]
            val feedFilter: FeedFilter
            if (legacyFilter != null) {
                feedFilter = FeedFilter.decode(legacyFilter)
                if (gallerySort == null) gallerySort = FeedFilter.legacySort(legacyFilter)
                val sortToStore = gallerySort
                runBlocking(Dispatchers.IO) {
                    appContext.settingsDataStore.edit { store ->
                        store[KEY_FILTER_RATING] = feedFilter.rating.name
                        store[KEY_FILTER_TYPE] = feedFilter.type.name
                        store[KEY_FILTER_MIN_SCORE] = feedFilter.minScore
                        store[KEY_FILTER_MIN_FAV] = feedFilter.minFav
                        store[KEY_FILTER_DATE] = feedFilter.date.name
                        store[KEY_FILTER_RESOLUTION] = feedFilter.resolution.name
                        if (sortToStore != null) {
                            store[KEY_GALLERY_SORT_PREF] = sortToStore.name
                        }
                        store.remove(KEY_FEED_FILTER_PREF)
                    }
                }
            } else {
                feedFilter = feedFilterFromStored(
                    rating = prefs[KEY_FILTER_RATING],
                    type = prefs[KEY_FILTER_TYPE],
                    minScore = prefs[KEY_FILTER_MIN_SCORE],
                    minFav = prefs[KEY_FILTER_MIN_FAV],
                    date = prefs[KEY_FILTER_DATE],
                    resolution = prefs[KEY_FILTER_RESOLUTION],
                )
            }

            // 解密在加载期一次完成（调用方应在 IO 线程，见 preload）；
            // 解不开（Keystore 密钥失效）清密文、按未登录处理
            val loginName = loginNameEnc?.let { decrypt(it) }
            val apiKey = apiKeyEnc?.let { decrypt(it) }
            if ((loginNameEnc != null && loginName == null) ||
                (apiKeyEnc != null && apiKey == null)
            ) {
                runBlocking(Dispatchers.IO) {
                    appContext.settingsDataStore.edit { store ->
                        if (loginName == null) store.remove(KEY_LOGIN_ENC_PREF)
                        if (apiKey == null) store.remove(KEY_API_KEY_ENC_PREF)
                    }
                }
                if (loginName == null) loginNameEnc = null
                if (apiKey == null) apiKeyEnc = null
            }
            snapshotRef = Snapshot(
                loginNameEnc = loginNameEnc,
                apiKeyEnc = apiKeyEnc,
                loginName = loginName,
                apiKey = apiKey,
                autoUpdate = prefs[KEY_AUTO_UPDATE_PREF] ?: true,
                videoMuted = prefs[KEY_VIDEO_MUTED_PREF] ?: true,
                flickerProbeEnabled = prefs[KEY_FLICKER_PROBE_PREF] ?: true,
                ablationMask = prefs[KEY_ABLATION_PREF] ?: 0,
                feedFilter = feedFilter,
                gallerySort = gallerySort,
            )
        }
    }
}
