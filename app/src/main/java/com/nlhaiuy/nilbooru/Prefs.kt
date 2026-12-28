package com.nlhaiuy.nilbooru

import android.content.Context

/** 应用私有存储：登录信息与查看器画质。API key 只存本机，不进日志。 */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("nilbooru", Context.MODE_PRIVATE)

    var loginName: String?
        get() = sp.getString(KEY_LOGIN, null)
        set(value) {
            sp.edit().putString(KEY_LOGIN, value).apply()
        }

    var apiKey: String?
        get() = sp.getString(KEY_API_KEY, null)
        set(value) {
            sp.edit().putString(KEY_API_KEY, value).apply()
        }

    /** true = 查看器加载样本图；false（默认）= 原图。 */
    var viewerQualitySample: Boolean
        get() = sp.getBoolean(KEY_QUALITY_SAMPLE, false)
        set(value) {
            sp.edit().putBoolean(KEY_QUALITY_SAMPLE, value).apply()
        }

    fun clearLogin() {
        sp.edit().remove(KEY_LOGIN).remove(KEY_API_KEY).apply()
    }

    private companion object {
        const val KEY_LOGIN = "login_name"
        const val KEY_API_KEY = "api_key"
        const val KEY_QUALITY_SAMPLE = "viewer_quality_sample"
    }
}
