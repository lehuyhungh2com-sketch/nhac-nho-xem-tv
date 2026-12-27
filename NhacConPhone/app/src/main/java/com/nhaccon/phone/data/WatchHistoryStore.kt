package com.nhaccon.phone.data

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class DailyWatchRecord(
    val dateKey: String,
    val sonyMinutes: Int = 0,
    val lgMinutes: Int = 0,
    val appSeconds: Map<String, Int> = emptyMap()
) {
    val totalMinutes: Int
        get() = sonyMinutes + lgMinutes
}

class WatchHistoryStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val gson = Gson()
    private val mapType = object : TypeToken<MutableMap<String, DailyWatchRecord>>() {}.type

    @Synchronized
    fun recordSonyUsage(usedMinutesToday: Int, currentAppName: String, deltaSeconds: Int) {
        val today = todayKey()
        val map = loadMap()
        val existing = map[today] ?: DailyWatchRecord(dateKey = today)
        val updatedApps = existing.appSeconds.toMutableMap()
        val cleanApp = normalizeAppName(currentAppName)
        if (cleanApp != null && deltaSeconds > 0) {
            updatedApps[cleanApp] = (updatedApps[cleanApp] ?: 0) + deltaSeconds
        }
        map[today] = existing.copy(
            sonyMinutes = maxOf(existing.sonyMinutes, usedMinutesToday.coerceAtLeast(0)),
            appSeconds = updatedApps
        )
        pruneAndSave(map)
    }

    @Synchronized
    fun recordLgUsage(lgMinutesToday: Int, currentAppName: String, deltaSeconds: Int) {
        val today = todayKey()
        val map = loadMap()
        val existing = map[today] ?: DailyWatchRecord(dateKey = today)
        val updatedApps = existing.appSeconds.toMutableMap()
        val cleanApp = normalizeAppName(currentAppName)
        if (cleanApp != null && deltaSeconds > 0) {
            updatedApps[cleanApp] = (updatedApps[cleanApp] ?: 0) + deltaSeconds
        }
        map[today] = existing.copy(
            lgMinutes = maxOf(existing.lgMinutes, lgMinutesToday.coerceAtLeast(0)),
            appSeconds = updatedApps
        )
        pruneAndSave(map)
    }

    @Synchronized
    fun resetTodayLgMinutes() {
        val today = todayKey()
        val map = loadMap()
        val existing = map[today] ?: return
        map[today] = existing.copy(lgMinutes = 0)
        pruneAndSave(map)
    }

    @Synchronized
    fun getLast7Days(): List<DailyWatchRecord> {
        val map = loadMap()
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, -6)
        val result = mutableListOf<DailyWatchRecord>()
        for (i in 0 until 7) {
            val key = fmt.format(cal.time)
            result.add(map[key] ?: DailyWatchRecord(dateKey = key))
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return result
    }

    @Synchronized
    fun getTopAppsLast7Days(limit: Int = 6): List<Pair<String, Int>> {
        val records = getLast7Days()
        val totalsSec = mutableMapOf<String, Int>()
        records.forEach { rec ->
            rec.appSeconds.forEach { (app, secs) ->
                totalsSec[app] = (totalsSec[app] ?: 0) + secs
            }
        }
        return totalsSec.entries
            .map { it.key to ((it.value + 30) / 60).coerceAtLeast(1) }
            .sortedByDescending { it.second }
            .take(limit)
    }

    @Synchronized
    fun clearAll() {
        prefs.edit().remove(KEY_HISTORY_JSON).apply()
    }

    private fun loadMap(): MutableMap<String, DailyWatchRecord> {
        val raw = prefs.getString(KEY_HISTORY_JSON, null) ?: return mutableMapOf()
        return try {
            gson.fromJson<MutableMap<String, DailyWatchRecord>>(raw, mapType) ?: mutableMapOf()
        } catch (_: Exception) {
            mutableMapOf()
        }
    }

    private fun pruneAndSave(map: MutableMap<String, DailyWatchRecord>) {
        val sortedKeys = map.keys.sortedDescending()
        if (sortedKeys.size > MAX_DAYS_RETAINED) {
            sortedKeys.drop(MAX_DAYS_RETAINED).forEach { map.remove(it) }
        }
        prefs.edit().putString(KEY_HISTORY_JSON, gson.toJson(map)).apply()
    }

    private fun normalizeAppName(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase(Locale.US)
        if (lower.contains("chưa có") ||
            lower.contains("chưa cấp") ||
            lower.contains("không xác định") ||
            lower.contains("màn hình chính") ||
            lower.contains("màn hình chờ") ||
            lower.contains("nhắc con")
        ) {
            return null
        }
        return trimmed
    }

    private fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    companion object {
        private const val PREFS_NAME = "nhac_con_watch_history"
        private const val KEY_HISTORY_JSON = "history_json"
        private const val MAX_DAYS_RETAINED = 14
    }
}
