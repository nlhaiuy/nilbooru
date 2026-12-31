package com.nlhaiuy.nilbooru

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 应用私有存储。登录凭据是唯一真相源：用户名与 API key 用
 * Android Keystore 里的 AES-256-GCM 密钥加密后存 SharedPreferences
 * （密钥不出 Keystore、不可导出；EncryptedSharedPreferences 已被
 * Jetpack 弃用，官方现行做法即 Keystore 直管）。旧版明文凭据在
 * 首次读取时迁移为密文并删明文。界面状态只镜像用户名做显示，
 * api_key 不进 UiState/Bundle/日志，Repository 每次现读本存储。
 * 解密失败（密钥被系统失效等）视为未登录并清掉密文，不崩不造假。
 */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("nilbooru", Context.MODE_PRIVATE)

    var loginName: String?
        get() = readCredential(KEY_LOGIN_ENC, KEY_LOGIN)
        set(value) = writeCredential(KEY_LOGIN_ENC, KEY_LOGIN, value)

    var apiKey: String?
        get() = readCredential(KEY_API_KEY_ENC, KEY_API_KEY)
        set(value) = writeCredential(KEY_API_KEY_ENC, KEY_API_KEY, value)

    private fun readCredential(encKey: String, legacyKey: String): String? {
        val stored = sp.getString(encKey, null)
        if (stored != null) {
            val plain = decrypt(stored)
            if (plain == null) {
                // 密文解不开（Keystore 密钥失效）：清掉，按未登录处理
                sp.edit().remove(encKey).apply()
            }
            return plain
        }
        // 旧明文迁移：读到即加密落盘并删明文，之后只存密文
        val legacy = sp.getString(legacyKey, null) ?: return null
        writeCredential(encKey, legacyKey, legacy)
        return legacy
    }

    private fun writeCredential(encKey: String, legacyKey: String, value: String?) {
        val editor = sp.edit().remove(legacyKey)
        if (value == null) {
            editor.remove(encKey)
        } else {
            editor.putString(encKey, encrypt(value))
        }
        editor.apply()
    }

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


    /** 启动时自动检查更新（默认开，设置页开关）。 */
    var autoUpdate: Boolean
        get() = sp.getBoolean(KEY_AUTO_UPDATE, true)
        set(value) {
            sp.edit().putBoolean(KEY_AUTO_UPDATE, value).apply()
        }

    /** 闪烁探针开关（默认开，设置页可关，关时零记录）。 */
    var flickerProbeEnabled: Boolean
        get() = sp.getBoolean(KEY_FLICKER_PROBE, true)
        set(value) {
            sp.edit().putBoolean(KEY_FLICKER_PROBE, value).apply()
        }

    /** 视频静音偏好（默认静音，跨视频记住）。 */
    var videoMuted: Boolean
        get() = sp.getBoolean(KEY_VIDEO_MUTED, true)
        set(value) {
            sp.edit().putBoolean(KEY_VIDEO_MUTED, value).apply()
        }

    /** 本机黑名单标签（列表过滤，不依赖账号）。 */
    var blacklistTags: Set<String>
        get() = sp.getString(KEY_BLACKLIST, "")!!.split("\n").filter { it.isNotBlank() }.toSet()
        set(value) { sp.edit().putString(KEY_BLACKLIST, value.joinToString("\n")).apply() }

    /** 本机保存的搜索（每条为标签串）。 */
    var savedSearches: List<String>
        get() = sp.getString(KEY_SAVED_SEARCHES, "")!!.split("\n").filter { it.isNotBlank() }
        set(value) { sp.edit().putString(KEY_SAVED_SEARCHES, value.joinToString("\n")).apply() }

    /** 保存的搜索上次看到的最新帖 id（看更新用）。 */
    var savedSearchSeen: Map<String, Long>
        get() = sp.getString(KEY_SAVED_SEEN, "")!!.split("\n")
            .mapNotNull { line ->
                val parts = line.split("\t")
                if (parts.size == 2) parts[0] to (parts[1].toLongOrNull() ?: return@mapNotNull null)
                else null
            }.toMap()
        set(value) {
            sp.edit().putString(
                KEY_SAVED_SEEN,
                value.entries.joinToString("\n") { "${it.key}\t${it.value}" },
            ).apply()
        }

    /** 图库/搜索筛选状态（FeedFilter.encode 串，重启保留）。 */
    var feedFilter: String?
        get() = sp.getString(KEY_FEED_FILTER, null)
        set(value) { sp.edit().putString(KEY_FEED_FILTER, value).apply() }

    /** 顶栏排序（GallerySort 名，重启保留）。 */
    var gallerySort: String?
        get() = sp.getString(KEY_GALLERY_SORT, null)
        set(value) { sp.edit().putString(KEY_GALLERY_SORT, value).apply() }

    fun clearLogin() {
        sp.edit()
            .remove(KEY_LOGIN).remove(KEY_API_KEY)
            .remove(KEY_LOGIN_ENC).remove(KEY_API_KEY_ENC)
            .apply()
    }

    init {
        // 旧「查看器画质」设置已删除（清晰度改为固定分工），清掉残留键
        if (sp.contains(KEY_QUALITY_SAMPLE)) {
            sp.edit().remove(KEY_QUALITY_SAMPLE).apply()
        }
    }

    private companion object {
        const val KEY_LOGIN = "login_name"
        const val KEY_API_KEY = "api_key"
        const val KEY_LOGIN_ENC = "login_name_enc"
        const val KEY_API_KEY_ENC = "api_key_enc"
        const val KEY_ALIAS = "nilbooru_credentials"
        const val KEY_QUALITY_SAMPLE = "viewer_quality_sample"
        const val KEY_AUTO_UPDATE = "auto_update"
        const val KEY_VIDEO_MUTED = "video_muted"
        const val KEY_FLICKER_PROBE = "flicker_probe_enabled"
        const val KEY_BLACKLIST = "blacklist_tags"
        const val KEY_SAVED_SEARCHES = "saved_searches"
        const val KEY_SAVED_SEEN = "saved_search_seen"
        const val KEY_FEED_FILTER = "feed_filter"
        const val KEY_GALLERY_SORT = "gallery_sort"
    }
}
