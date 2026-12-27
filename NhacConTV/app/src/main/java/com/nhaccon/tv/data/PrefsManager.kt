package com.nhaccon.tv.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class PrefsManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val secureRandom = SecureRandom()

    fun hasPin(): Boolean = !prefs.getString(KEY_PIN_HASH, null).isNullOrBlank()

    fun setPin(pin: String) {
        val saltBytes = ByteArray(16)
        secureRandom.nextBytes(saltBytes)
        val saltB64 = Base64.encodeToString(saltBytes, Base64.NO_WRAP)
        val hash = sha256Hex(saltB64, pin)
        prefs.edit()
            .putString(KEY_PIN_SALT, saltB64)
            .putString(KEY_PIN_HASH, hash)
            .putInt(KEY_PIN_PAIR_FAILED_ATTEMPTS, 0)
            .putLong(KEY_PIN_PAIR_LOCK_UNTIL, 0L)
            .apply()
    }

    fun verifyPin(pin: String): Boolean {
        val salt = prefs.getString(KEY_PIN_SALT, null) ?: return false
        val expectedHash = prefs.getString(KEY_PIN_HASH, null) ?: return false
        val actualHash = sha256Hex(salt, pin)
        return MessageDigest.isEqual(
            expectedHash.toByteArray(Charsets.UTF_8),
            actualHash.toByteArray(Charsets.UTF_8)
        )
    }

    private fun sha256Hex(salt: String, pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest("$salt:$pin".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun resetIfNewDay(): Boolean {
        val today = currentDateKey()
        val savedDate = prefs.getString(KEY_DATE_KEY, "")
        if (savedDate != today) {
            prefs.edit()
                .putString(KEY_DATE_KEY, today)
                .putInt(KEY_USED_SECONDS, 0)
                .putInt(KEY_YOUTUBE_USED_SECONDS, 0)
                .putInt(KEY_BONUS_MINUTES, 0)
                .putInt(KEY_LAST_REMINDER_MIN, 0)
                .putBoolean(KEY_IS_LOCKED, false)
                .apply()
            return true
        }
        return false
    }

    var usedSeconds: Int
        get() = prefs.getInt(KEY_USED_SECONDS, 0)
        set(value) = prefs.edit().putInt(KEY_USED_SECONDS, value.coerceAtLeast(0)).apply()

    val usedMinutes: Int
        get() = usedSeconds / 60

    var youtubeUsedSeconds: Int
        get() = prefs.getInt(KEY_YOUTUBE_USED_SECONDS, 0)
        set(value) = prefs.edit().putInt(KEY_YOUTUBE_USED_SECONDS, value.coerceAtLeast(0)).apply()

    val youtubeUsedMinutes: Int
        get() = youtubeUsedSeconds / 60

    /** Fixed weekday default limit (preserved across midnight resets). */
    var baseLimitMinutes: Int
        get() = prefs.getInt(KEY_LIMIT_MINUTES, DEFAULT_LIMIT_MINUTES)
        set(value) = prefs.edit().putInt(KEY_LIMIT_MINUTES, value.coerceIn(5, 720)).apply()

    /** Optional separate weekend limit (Saturday & Sunday). */
    var weekendLimitEnabled: Boolean
        get() = prefs.getBoolean(KEY_WEEKEND_LIMIT_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_WEEKEND_LIMIT_ENABLED, value).apply()

    var weekendLimitMinutes: Int
        get() = prefs.getInt(KEY_WEEKEND_LIMIT_MINUTES, DEFAULT_WEEKEND_LIMIT_MINUTES)
        set(value) = prefs.edit().putInt(KEY_WEEKEND_LIMIT_MINUTES, value.coerceIn(5, 720)).apply()

    fun isTodayWeekend(): Boolean {
        val dow = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
        return dow == Calendar.SATURDAY || dow == Calendar.SUNDAY
    }

    val effectiveBaseLimitMinutes: Int
        get() = if (weekendLimitEnabled && isTodayWeekend()) weekendLimitMinutes else baseLimitMinutes

    /** Temporary extra minutes granted today only (resets to 0 at 00:00). */
    var bonusMinutes: Int
        get() = prefs.getInt(KEY_BONUS_MINUTES, 0)
        set(value) = prefs.edit().putInt(KEY_BONUS_MINUTES, value.coerceIn(0, 720)).apply()

    /** Effective limit for today = effectiveBaseLimitMinutes + bonusMinutes. */
    val limitMinutes: Int
        get() = (effectiveBaseLimitMinutes + bonusMinutes).coerceAtLeast(5)

    val remainingMinutes: Int
        get() = (limitMinutes - usedMinutes).coerceAtLeast(0)

    /** Separate daily YouTube limit (0 = unlimited). */
    var youtubeLimitMinutes: Int
        get() = prefs.getInt(KEY_YOUTUBE_LIMIT_MINUTES, 0)
        set(value) = prefs.edit().putInt(KEY_YOUTUBE_LIMIT_MINUTES, value.coerceIn(0, 360)).apply()

    /** App keys blocked by parents: e.g. youtube, tiktok, netflix, browser. */
    var blockedApps: Set<String>
        get() {
            val raw = prefs.getString(KEY_BLOCKED_APPS, "") ?: ""
            if (raw.isBlank()) return emptySet()
            return raw.split(",").map { it.trim().lowercase(Locale.US) }.filter { it.isNotEmpty() }.toSet()
        }
        set(value) {
            val cleaned = value.map { it.trim().lowercase(Locale.US) }.filter { it.isNotEmpty() }.sorted().joinToString(",")
            prefs.edit().putString(KEY_BLOCKED_APPS, cleaned).apply()
        }

    var lastReminderMilestone: Int
        get() = prefs.getInt(KEY_LAST_REMINDER_MIN, 0)
        set(value) = prefs.edit().putInt(KEY_LAST_REMINDER_MIN, value).apply()

    var isLocked: Boolean
        get() = prefs.getBoolean(KEY_IS_LOCKED, false)
        set(value) = prefs.edit().putBoolean(KEY_IS_LOCKED, value).apply()

    var scheduleText: String
        get() = prefs.getString(KEY_SCHEDULE_TEXT, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SCHEDULE_TEXT, value.trim()).apply()

    var reminderIntervalMinutes: Int
        get() = prefs.getInt(KEY_REMINDER_INTERVAL, DEFAULT_REMINDER_INTERVAL)
        set(value) = prefs.edit().putInt(KEY_REMINDER_INTERVAL, value.coerceIn(5, 120)).apply()

    var bedtimeEnabled: Boolean
        get() = prefs.getBoolean(KEY_BEDTIME_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_BEDTIME_ENABLED, value).apply()

    var bedtimeStart: String
        get() = prefs.getString(KEY_BEDTIME_START, DEFAULT_BEDTIME_START) ?: DEFAULT_BEDTIME_START
        set(value) = prefs.edit().putString(KEY_BEDTIME_START, value.trim()).apply()

    var bedtimeEnd: String
        get() = prefs.getString(KEY_BEDTIME_END, DEFAULT_BEDTIME_END) ?: DEFAULT_BEDTIME_END
        set(value) = prefs.edit().putString(KEY_BEDTIME_END, value.trim()).apply()

    var timerEndEpochMs: Long
        get() = prefs.getLong(KEY_TIMER_END_MS, 0L)
        set(value) = prefs.edit().putLong(KEY_TIMER_END_MS, value.coerceAtLeast(0L)).apply()

    fun getTimerRemainingSeconds(): Long {
        val end = timerEndEpochMs
        if (end <= 0L) return 0L
        return ((end - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
    }

    fun isCurrentlyBedtime(): Boolean {
        if (!bedtimeEnabled) return false
        val startMin = parseHhMmToMinutes(bedtimeStart) ?: return false
        val endMin = parseHhMmToMinutes(bedtimeEnd) ?: return false
        val cal = Calendar.getInstance()
        val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return if (startMin <= endMin) {
            nowMin in startMin until endMin
        } else {
            nowMin >= startMin || nowMin < endMin
        }
    }

    private fun parseHhMmToMinutes(value: String): Int? {
        val parts = value.split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    @Synchronized
    fun generateNewPairingCode(): Pair<String, Long> {
        val codeInt = secureRandom.nextInt(1_000_000)
        val code = String.format(Locale.US, "%06d", codeInt)
        val expiresAt = System.currentTimeMillis() + PAIRING_TTL_MS
        prefs.edit()
            .putString(KEY_PAIR_CODE, code)
            .putLong(KEY_PAIR_EXPIRES_AT, expiresAt)
            .putInt(KEY_PAIR_FAILED_ATTEMPTS, 0)
            .apply()
        return code to expiresAt
    }

    fun getCurrentPairingCode(): String {
        val code = prefs.getString(KEY_PAIR_CODE, "") ?: ""
        val expiresAt = prefs.getLong(KEY_PAIR_EXPIRES_AT, 0L)
        return if (code.length == 6 && System.currentTimeMillis() < expiresAt) {
            code
        } else {
            generateNewPairingCode().first
        }
    }

    fun getPairingExpiresAt(): Long = prefs.getLong(KEY_PAIR_EXPIRES_AT, 0L)

    fun getPairingRemainingSeconds(): Long {
        val diff = prefs.getLong(KEY_PAIR_EXPIRES_AT, 0L) - System.currentTimeMillis()
        return (diff / 1000L).coerceAtLeast(0L)
    }

    sealed class PairCheckResult {
        data class Success(val token: String) : PairCheckResult()
        data object TooManyAttempts : PairCheckResult()
        data object InvalidOrExpired : PairCheckResult()
    }

    @Synchronized
    fun validatePairingAndIssueToken(inputCode: String): PairCheckResult {
        val attempts = prefs.getInt(KEY_PAIR_FAILED_ATTEMPTS, 0)
        if (attempts >= MAX_PAIR_ATTEMPTS) {
            return PairCheckResult.TooManyAttempts
        }
        val savedCode = prefs.getString(KEY_PAIR_CODE, "") ?: ""
        val expiresAt = prefs.getLong(KEY_PAIR_EXPIRES_AT, 0L)
        val isExpired = System.currentTimeMillis() >= expiresAt
        val matches = savedCode.length == 6 &&
            inputCode.trim() == savedCode &&
            !isExpired

        if (!matches) {
            prefs.edit().putInt(KEY_PAIR_FAILED_ATTEMPTS, attempts + 1).apply()
            return PairCheckResult.InvalidOrExpired
        }

        val token = issueAuthToken()
        prefs.edit().putInt(KEY_PAIR_FAILED_ATTEMPTS, 0).apply()
        generateNewPairingCode()
        return PairCheckResult.Success(token)
    }

    /**
     * Allows parents to re-pair from a phone using their 4-digit parent PIN even if
     * the TV screen is currently covered by the red alert overlay.
     */
    @Synchronized
    fun validatePinAndIssueToken(inputPin: String): PairCheckResult {
        if (!hasPin()) {
            return PairCheckResult.InvalidOrExpired
        }
        val now = System.currentTimeMillis()
        val lockUntil = prefs.getLong(KEY_PIN_PAIR_LOCK_UNTIL, 0L)
        if (now < lockUntil) {
            return PairCheckResult.TooManyAttempts
        }
        val attempts = prefs.getInt(KEY_PIN_PAIR_FAILED_ATTEMPTS, 0)
        if (inputPin.length != 4 || !inputPin.all { it.isDigit() } || !verifyPin(inputPin)) {
            val nextAttempts = attempts + 1
            val editor = prefs.edit().putInt(KEY_PIN_PAIR_FAILED_ATTEMPTS, nextAttempts)
            if (nextAttempts >= MAX_PAIR_ATTEMPTS) {
                editor.putLong(KEY_PIN_PAIR_LOCK_UNTIL, now + PAIRING_TTL_MS)
                editor.putInt(KEY_PIN_PAIR_FAILED_ATTEMPTS, 0)
            }
            editor.apply()
            return if (nextAttempts >= MAX_PAIR_ATTEMPTS) {
                PairCheckResult.TooManyAttempts
            } else {
                PairCheckResult.InvalidOrExpired
            }
        }

        val token = issueAuthToken()
        prefs.edit()
            .putInt(KEY_PIN_PAIR_FAILED_ATTEMPTS, 0)
            .putLong(KEY_PIN_PAIR_LOCK_UNTIL, 0L)
            .apply()
        return PairCheckResult.Success(token)
    }

    private fun issueAuthToken(): String {
        val tokenBytes = ByteArray(32)
        secureRandom.nextBytes(tokenBytes)
        val token = tokenBytes.joinToString("") { "%02x".format(it) }
        val updatedTokens = getAuthTokens().toMutableSet().apply { add(token) }
        prefs.edit().putStringSet(KEY_AUTH_TOKENS, updatedTokens).apply()
        return token
    }

    fun isValidToken(token: String?): Boolean {
        if (token.isNullOrBlank()) return false
        return getAuthTokens().contains(token)
    }

    private fun getAuthTokens(): Set<String> {
        return prefs.getStringSet(KEY_AUTH_TOKENS, emptySet()) ?: emptySet()
    }

    private fun currentDateKey(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    companion object {
        private const val PREFS_NAME = "nhac_con_tv_prefs"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_DATE_KEY = "date_key"
        private const val KEY_USED_SECONDS = "used_seconds"
        private const val KEY_YOUTUBE_USED_SECONDS = "youtube_used_seconds"
        private const val KEY_LIMIT_MINUTES = "limit_minutes"
        private const val KEY_WEEKEND_LIMIT_ENABLED = "weekend_limit_enabled"
        private const val KEY_WEEKEND_LIMIT_MINUTES = "weekend_limit_minutes"
        private const val KEY_YOUTUBE_LIMIT_MINUTES = "youtube_limit_minutes"
        private const val KEY_BLOCKED_APPS = "blocked_apps"
        private const val KEY_BONUS_MINUTES = "bonus_minutes"
        private const val KEY_LAST_REMINDER_MIN = "last_reminder_min"
        private const val KEY_IS_LOCKED = "is_locked"
        private const val KEY_SCHEDULE_TEXT = "schedule_text"
        private const val KEY_PAIR_CODE = "pair_code"
        private const val KEY_PAIR_EXPIRES_AT = "pair_expires_at"
        private const val KEY_PAIR_FAILED_ATTEMPTS = "pair_failed_attempts"
        private const val KEY_PIN_PAIR_FAILED_ATTEMPTS = "pin_pair_failed_attempts"
        private const val KEY_PIN_PAIR_LOCK_UNTIL = "pin_pair_lock_until"
        private const val KEY_AUTH_TOKENS = "auth_tokens"
        private const val KEY_REMINDER_INTERVAL = "reminder_interval_min"
        private const val KEY_BEDTIME_ENABLED = "bedtime_enabled"
        private const val KEY_BEDTIME_START = "bedtime_start"
        private const val KEY_BEDTIME_END = "bedtime_end"
        private const val KEY_TIMER_END_MS = "timer_end_ms"

        const val DEFAULT_LIMIT_MINUTES = 120
        const val DEFAULT_WEEKEND_LIMIT_MINUTES = 150
        const val DEFAULT_REMINDER_INTERVAL = 30
        const val DEFAULT_BEDTIME_START = "21:30"
        const val DEFAULT_BEDTIME_END = "06:00"
        const val PAIRING_TTL_MS = 5 * 60 * 1000L
        const val MAX_PAIR_ATTEMPTS = 5
    }
}
