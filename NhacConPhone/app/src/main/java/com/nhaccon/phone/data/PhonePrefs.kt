package com.nhaccon.phone.data

import android.content.Context
import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Calendar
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

    // --- Shared Weekday/Weekend & Bedtime Rules (mirrored for LG + Background Guard) ---
    var weekdayLimitMinutes: Int
        get() = prefs.getInt(KEY_WEEKDAY_LIMIT, 120)
        set(value) = prefs.edit().putInt(KEY_WEEKDAY_LIMIT, value.coerceIn(5, 720)).apply()

    var weekendLimitEnabled: Boolean
        get() = prefs.getBoolean(KEY_WEEKEND_LIMIT_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_WEEKEND_LIMIT_ENABLED, value).apply()

    var weekendLimitMinutes: Int
        get() = prefs.getInt(KEY_WEEKEND_LIMIT, 150)
        set(value) = prefs.edit().putInt(KEY_WEEKEND_LIMIT, value.coerceIn(5, 720)).apply()

    var bedtimeEnabled: Boolean
        get() = prefs.getBoolean(KEY_BEDTIME_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_BEDTIME_ENABLED, value).apply()

    var bedtimeStart: String
        get() = prefs.getString(KEY_BEDTIME_START, "21:30") ?: "21:30"
        set(value) = prefs.edit().putString(KEY_BEDTIME_START, value.trim()).apply()

    var bedtimeEnd: String
        get() = prefs.getString(KEY_BEDTIME_END, "06:00") ?: "06:00"
        set(value) = prefs.edit().putString(KEY_BEDTIME_END, value.trim()).apply()

    fun isTodayWeekend(): Boolean {
        val dow = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
        return dow == Calendar.SATURDAY || dow == Calendar.SUNDAY
    }

    val effectiveSharedDailyLimit: Int
        get() = if (weekendLimitEnabled && isTodayWeekend()) weekendLimitMinutes else weekdayLimitMinutes

    fun isCurrentlyBedtime(): Boolean {
        if (!bedtimeEnabled) return false
        val startMin = parseHhMm(bedtimeStart) ?: return false
        val endMin = parseHhMm(bedtimeEnd) ?: return false
        val cal = Calendar.getInstance()
        val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return if (startMin <= endMin) {
            nowMin in startMin until endMin
        } else {
            nowMin >= startMin || nowMin < endMin
        }
    }

    private fun parseHhMm(value: String): Int? {
        val parts = value.split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    // --- Last known Sony status cached for Background Service ---
    fun saveLastKnownSonyStatus(usedMinutes: Int, isLocked: Boolean, effectiveLimit: Int) {
        val today = todayKey()
        prefs.edit()
            .putString(KEY_SONY_CACHE_DATE, today)
            .putInt(KEY_SONY_CACHE_USED, usedMinutes.coerceAtLeast(0))
            .putBoolean(KEY_SONY_CACHE_LOCKED, isLocked)
            .putInt(KEY_SONY_CACHE_LIMIT, effectiveLimit.coerceAtLeast(5))
            .apply()
    }

    fun getCachedSonyUsedToday(): Int {
        return if (prefs.getString(KEY_SONY_CACHE_DATE, "") == todayKey()) {
            prefs.getInt(KEY_SONY_CACHE_USED, 0)
        } else {
            0
        }
    }

    fun getCachedSonyLockedToday(): Boolean {
        return if (prefs.getString(KEY_SONY_CACHE_DATE, "") == todayKey()) {
            prefs.getBoolean(KEY_SONY_CACHE_LOCKED, false)
        } else {
            false
        }
    }

    fun getCachedSonyLimitToday(): Int {
        return if (prefs.getString(KEY_SONY_CACHE_DATE, "") == todayKey()) {
            prefs.getInt(KEY_SONY_CACHE_LIMIT, effectiveSharedDailyLimit)
        } else {
            effectiveSharedDailyLimit
        }
    }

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

    var lgBedtimeEnabled: Boolean
        get() = prefs.getBoolean(KEY_LG_BEDTIME_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_LG_BEDTIME_ENABLED, value).apply()

    var lgBlockYoutube: Boolean
        get() = prefs.getBoolean(KEY_LG_BLOCK_YOUTUBE, false)
        set(value) = prefs.edit().putBoolean(KEY_LG_BLOCK_YOUTUBE, value).apply()

    var lgBackgroundGuardEnabled: Boolean
        get() = prefs.getBoolean(KEY_LG_BG_GUARD, false)
        set(value) = prefs.edit().putBoolean(KEY_LG_BG_GUARD, value).apply()

    var lgSleepTimerEndMs: Long
        get() = prefs.getLong(KEY_LG_SLEEP_END_MS, 0L)
        set(value) = prefs.edit().putLong(KEY_LG_SLEEP_END_MS, value.coerceAtLeast(0L)).apply()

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
        val today = todayKey()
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

    private fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    companion object {
        private const val PREFS_NAME = "nhac_con_phone_prefs"
        private const val KEY_TV_IP = "tv_ip"
        private const val KEY_TV_PORT = "tv_port"
        private const val KEY_AUTH_TOKEN = "auth_token"
        private const val KEY_LAST_SCHEDULE = "last_schedule"
        private const val KEY_GITHUB_REPO = "github_repo"
        private const val KEY_SONY_PSK = "sony_psk"

        private const val KEY_WEEKDAY_LIMIT = "weekday_limit_min"
        private const val KEY_WEEKEND_LIMIT_ENABLED = "weekend_limit_enabled"
        private const val KEY_WEEKEND_LIMIT = "weekend_limit_min"
        private const val KEY_BEDTIME_ENABLED = "bedtime_enabled"
        private const val KEY_BEDTIME_START = "bedtime_start"
        private const val KEY_BEDTIME_END = "bedtime_end"

        private const val KEY_SONY_CACHE_DATE = "sony_cache_date"
        private const val KEY_SONY_CACHE_USED = "sony_cache_used"
        private const val KEY_SONY_CACHE_LOCKED = "sony_cache_locked"
        private const val KEY_SONY_CACHE_LIMIT = "sony_cache_limit"

        private const val KEY_LG_IP = "lg_tv_ip"
        private const val KEY_LG_CLIENT_KEY = "lg_client_key"
        private const val KEY_LG_CERT_FP = "lg_cert_fingerprint"
        private const val KEY_LG_PORT_MODE = "lg_port_mode"
        private const val KEY_LG_LAST_PORT = "lg_last_working_port"
        private const val KEY_LG_AUTO_OFF = "lg_auto_off_enabled"
        private const val KEY_LG_BEDTIME_ENABLED = "lg_bedtime_enabled"
        private const val KEY_LG_BLOCK_YOUTUBE = "lg_block_youtube"
        private const val KEY_LG_BG_GUARD = "lg_background_guard_enabled"
        private const val KEY_LG_SLEEP_END_MS = "lg_sleep_timer_end_ms"
        private const val KEY_LG_DATE_KEY = "lg_date_key"
        private const val KEY_LG_USED_SECONDS = "lg_used_seconds"

        const val DEFAULT_PORT = 8686
        const val PORT_MODE_AUTO = "AUTO"
        const val PORT_MODE_3000 = "3000"
        const val PORT_MODE_3001 = "3001"
    }
}
