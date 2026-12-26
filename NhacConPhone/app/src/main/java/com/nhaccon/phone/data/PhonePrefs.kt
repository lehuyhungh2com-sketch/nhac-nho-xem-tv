package com.nhaccon.phone.data

import android.content.Context
import android.content.SharedPreferences

class PhonePrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var tvIp: String
        get() = prefs.getString(KEY_TV_IP, "") ?: ""
        set(value) = prefs.edit().putString(KEY_TV_IP, value.trim()).apply()

    var tvPort: Int
        get() = prefs.getInt(KEY_TV_PORT, DEFAULT_PORT)
        set(value) = prefs.edit().putInt(KEY_TV_PORT, value).apply()

    var authToken: String
        get() = prefs.getString(KEY_AUTH_TOKEN, "") ?: ""
        set(value) = prefs.edit().putString(KEY_AUTH_TOKEN, value).apply()

    var lastSchedule: String
        get() = prefs.getString(KEY_LAST_SCHEDULE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LAST_SCHEDULE, value).apply()

    var githubRepo: String
        get() = prefs.getString(KEY_GITHUB_REPO, "") ?: ""
        set(value) = prefs.edit().putString(KEY_GITHUB_REPO, value.trim()).apply()

    var sonyPsk: String
        get() = prefs.getString(KEY_SONY_PSK, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SONY_PSK, value.trim()).apply()

    val isPaired: Boolean
        get() = tvIp.isNotBlank() && authToken.isNotBlank()

    fun saveConnection(ip: String, port: Int, token: String) {
        prefs.edit()
            .putString(KEY_TV_IP, ip.trim())
            .putInt(KEY_TV_PORT, port)
            .putString(KEY_AUTH_TOKEN, token)
            .apply()
    }

    fun clearToken() {
        prefs.edit().remove(KEY_AUTH_TOKEN).apply()
    }

    companion object {
        private const val PREFS_NAME = "nhac_con_phone_prefs"
        private const val KEY_TV_IP = "tv_ip"
        private const val KEY_TV_PORT = "tv_port"
        private const val KEY_AUTH_TOKEN = "auth_token"
        private const val KEY_LAST_SCHEDULE = "last_schedule"
        private const val KEY_GITHUB_REPO = "github_repo"
        private const val KEY_SONY_PSK = "sony_psk"
        const val DEFAULT_PORT = 8686
    }
}
