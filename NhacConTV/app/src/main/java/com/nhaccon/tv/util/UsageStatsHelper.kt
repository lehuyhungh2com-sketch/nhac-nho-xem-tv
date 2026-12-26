package com.nhaccon.tv.util

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process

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
        if (!hasUsageStatsPermission(context)) {
            return "Chưa cấp quyền Usage Stats"
        }
        val usageStatsManager =
            context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return "Không xác định"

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

        return latestPackage?.let { resolveAppName(context, it) } ?: "Màn hình chính"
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
