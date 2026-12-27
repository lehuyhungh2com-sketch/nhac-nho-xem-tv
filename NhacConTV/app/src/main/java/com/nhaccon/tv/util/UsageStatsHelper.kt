package com.nhaccon.tv.util

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import java.util.Locale

data class ForegroundAppInfo(
    val packageName: String,
    val label: String
)

object UsageStatsHelper {
    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun getCurrentForegroundAppLabel(context: Context): String {
        return getCurrentForegroundApp(context).label
    }

    fun getCurrentForegroundApp(context: Context): ForegroundAppInfo {
        if (!hasUsageStatsPermission(context)) {
            return ForegroundAppInfo("", "Chưa cấp quyền Usage Stats")
        }
        val usageStatsManager =
            context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return ForegroundAppInfo("", "Không xác định")

        val endTime = System.currentTimeMillis()
        val startTime = endTime - 5 * 60 * 1000L
        var latestPackage: String? = null
        var latestTime = 0L

        val events = usageStatsManager.queryEvents(startTime, endTime)
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED &&
                event.timeStamp >= latestTime
            ) {
                latestTime = event.timeStamp
                latestPackage = event.packageName
            }
        }

        if (latestPackage == null) {
            val stats = usageStatsManager.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY,
                endTime - 60 * 60 * 1000L,
                endTime
            )
            latestPackage = stats?.maxByOrNull { it.lastTimeUsed }?.packageName
        }

        val pkg = latestPackage.orEmpty()
        val label = if (pkg.isNotEmpty()) resolveAppName(context, pkg) else "Màn hình chính"
        return ForegroundAppInfo(pkg, label)
    }

    fun isYouTubePackage(packageName: String): Boolean {
        val lower = packageName.lowercase(Locale.US)
        return lower.contains("youtube")
    }

    fun matchesBlockedAppKey(packageName: String, blockedKeys: Set<String>): String? {
        if (packageName.isBlank() || blockedKeys.isEmpty()) return null
        val lower = packageName.lowercase(Locale.US)
        if (lower == "com.nhaccon.tv" || lower.contains("launcher") || lower.contains("tvlauncher")) {
            return null
        }
        for (key in blockedKeys) {
            val matched = when (key) {
                "youtube" -> lower.contains("youtube")
                "tiktok" -> lower.contains("tiktok") || lower.contains("musically") || lower.contains("trill")
                "netflix" -> lower.contains("netflix")
                "browser" -> lower.contains("browser") || lower.contains("chrome") || lower.contains("firefox") || lower.contains("tvbro")
                "fptplay" -> lower.contains("fptplay")
                "vieon" -> lower.contains("vieon")
                else -> lower.contains(key)
            }
            if (matched) return friendlyBlockedName(key)
        }
        return null
    }

    private fun friendlyBlockedName(key: String): String = when (key) {
        "youtube" -> "YouTube"
        "tiktok" -> "TikTok"
        "netflix" -> "Netflix"
        "browser" -> "Trình duyệt Web"
        "fptplay" -> "FPT Play"
        "vieon" -> "VieON"
        else -> key
    }

    private fun resolveAppName(context: Context, packageName: String): String {
        val known = mapOf(
            "com.google.android.youtube.tv" to "YouTube TV",
            "com.google.android.youtube" to "YouTube",
            "com.netflix.ninja" to "Netflix",
            "com.netflix.mediaclient" to "Netflix",
            "com.disney.disneyplus" to "Disney+",
            "com.amazon.avod.thirdpartyclient" to "Prime Video",
            "com.fptplay.tv" to "FPT Play",
            "vn.vtv.vtvgo" to "VTV Go",
            "com.viettel.tv360" to "TV360",
            "com.nhaccon.tv" to "Nhắc Con TV"
        )
        known[packageName]?.let { return it }

        return try {
            val pm = context.packageManager
            val info = pm.getApplicationInfo(packageName, PackageManager.GET_META_DATA)
            pm.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            packageName.substringAfterLast('.')
        }
    }
}
