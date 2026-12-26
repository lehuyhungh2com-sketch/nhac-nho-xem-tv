package com.nhaccon.phone.data

import android.content.Context
import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

    // --- LG webOS TV Preferences ---
    var lgTvIp: String
        get() = prefs.getString(KEY_LG_IP, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LG_IP, value.trim()).apply()

    var lgClientKey: String
        get() = prefs.getString(KEY_LG_CLIENT_KEY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LG_CLIENT_KEY, value.trim()).apply()

    var lgCertFingerprint: String
        get() = prefs.getString(KEY_LG_CERT_FP, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LG_CERT_FP, value.trim()).apply()

    var lgPortMode: String
        get() = prefs.getString(KEY_LG_PORT_MODE, PORT_MODE_AUTO) ?: PORT_MODE_AUTO
        set(value) = prefs.edit().putString(KEY_LG_PORT_MODE, value).apply()

    var lgLastWorkingPort: Int
        get() = prefs.getInt(KEY_LG_LAST_PORT, 0)
        set(value) = prefs.edit().putInt(KEY_LG_LAST_PORT, value).apply()

    var lgAutoOffEnabled: Boolean
        get() = prefs.getBoolean(KEY_LG_AUTO_OFF, true)
        set(value) = prefs.edit().putBoolean(KEY_LG_AUTO_OFF, value).apply()

    var lgUsedSecondsToday: Int
        get() {
            resetLgDayIfNeeded()
            return prefs.getInt(KEY_LG_USED_SECONDS, 0)
        }
        set(value) {
            resetLgDayIfNeeded()
            prefs.edit().putInt(KEY_LG_USED_SECONDS, value.coerceAtLeast(0)).apply()
        }

    val lgUsedMinutesToday: Int
        get() = lgUsedSecondsToday / 60

    fun resetLgDayIfNeeded(): Boolean {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val savedDate = prefs.getString(KEY_LG_DATE_KEY, "")
        if (savedDate != today) {
            prefs.edit()
                .putString(KEY_LG_DATE_KEY, today)
                .putInt(KEY_LG_USED_SECONDS, 0)
                .apply()
            return true
        }
        return false
    }

    fun clearLgPairing() {
        prefs.edit()
            .remove(KEY_LG_CLIENT_KEY)
            .remove(KEY_LG_CERT_FP)
            .remove(KEY_LG_LAST_PORT)
            .apply()
    }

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

        private const val KEY_LG_IP = "lg_tv_ip"
        private const val KEY_LG_CLIENT_KEY = "lg_client_key"
        private const val KEY_LG_CERT_FP = "lg_cert_fingerprint"
        private const val KEY_LG_PORT_MODE = "lg_port_mode"
        private const val KEY_LG_LAST_PORT = "lg_last_working_port"
        private const val KEY_LG_AUTO_OFF = "lg_auto_off_enabled"
        private const val KEY_LG_DATE_KEY = "lg_date_key"
        private const val KEY_LG_USED_SECONDS = "lg_used_seconds"

        const val DEFAULT_PORT = 8686
        const val PORT_MODE_AUTO = "AUTO"
        const val PORT_MODE_3000 = "3000"
        const val PORT_MODE_3001 = "3001"
    }
}
