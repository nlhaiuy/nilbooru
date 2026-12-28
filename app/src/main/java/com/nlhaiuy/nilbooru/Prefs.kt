package com.nlhaiuy.nilbooru

import android.content.Context

/** 应用私有存储：登录信息。API key 只存本机，不进日志。 */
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


    /** 启动时自动检查更新（默认开，设置页开关）。 */
    var autoUpdate: Boolean
        get() = sp.getBoolean(KEY_AUTO_UPDATE, true)
        set(value) {
            sp.edit().putBoolean(KEY_AUTO_UPDATE, value).apply()
        }

    fun clearLogin() {
        sp.edit().remove(KEY_LOGIN).remove(KEY_API_KEY).apply()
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
        const val KEY_QUALITY_SAMPLE = "viewer_quality_sample"
        const val KEY_AUTO_UPDATE = "auto_update"
    }
}
