package com.nhaccon.phone.data

import com.google.gson.annotations.SerializedName

data class PairRequest(
    @SerializedName("code") val code: String
)

data class PairPinRequest(
    @SerializedName("pin") val pin: String
)

data class PairResponse(
    @SerializedName("token") val token: String?,
    @SerializedName("error") val error: String? = null
)

data class TvStatusResponse(
    @SerializedName("usedMinutes") val usedMinutes: Int = 0,
    @SerializedName("limitMinutes") val limitMinutes: Int = 120,
    @SerializedName("baseLimitMinutes") val baseLimitMinutes: Int = 120,
    @SerializedName("bonusMinutes") val bonusMinutes: Int = 0,
    @SerializedName("remainingMinutes") val remainingMinutes: Int = 120,
    @SerializedName("isLocked") val isLocked: Boolean = false,
    @SerializedName("currentApp") val currentApp: String = "",
    @SerializedName("reminderIntervalMinutes") val reminderIntervalMinutes: Int = 30,
    @SerializedName("bedtimeEnabled") val bedtimeEnabled: Boolean = false,
    @SerializedName("bedtimeStart") val bedtimeStart: String = "21:30",
    @SerializedName("bedtimeEnd") val bedtimeEnd: String = "06:00",
    @SerializedName("timerRemainingSeconds") val timerRemainingSeconds: Long = 0L,
    @SerializedName("isWeekend") val isWeekend: Boolean = false,
    @SerializedName("weekendLimitEnabled") val weekendLimitEnabled: Boolean = false,
    @SerializedName("weekendLimitMinutes") val weekendLimitMinutes: Int = 150,
    @SerializedName("youtubeUsedMinutes") val youtubeUsedMinutes: Int = 0,
    @SerializedName("youtubeLimitMinutes") val youtubeLimitMinutes: Int = 0,
    @SerializedName("blockedApps") val blockedApps: List<String> = emptyList(),
    @SerializedName("appVersion") val appVersion: String = "2.0.0"
)

data class MessageRequest(
    @SerializedName("message") val message: String,
    @SerializedName("schedule") val schedule: String? = null
)

data class LimitRequest(
    @SerializedName("limitMinutes") val limitMinutes: Int? = null,
    @SerializedName("addMinutes") val addMinutes: Int? = null
)

data class SettingsRequest(
    @SerializedName("reminderIntervalMinutes") val reminderIntervalMinutes: Int? = null,
    @SerializedName("bedtimeEnabled") val bedtimeEnabled: Boolean? = null,
    @SerializedName("bedtimeStart") val bedtimeStart: String? = null,
    @SerializedName("bedtimeEnd") val bedtimeEnd: String? = null,
    @SerializedName("weekendLimitEnabled") val weekendLimitEnabled: Boolean? = null,
    @SerializedName("weekendLimitMinutes") val weekendLimitMinutes: Int? = null,
    @SerializedName("youtubeLimitMinutes") val youtubeLimitMinutes: Int? = null,
    @SerializedName("blockedApps") val blockedApps: List<String>? = null
)

data class TimerRequest(
    @SerializedName("minutes") val minutes: Int
)

data class SimpleResponse(
    @SerializedName("ok") val ok: Boolean = true,
    @SerializedName("message") val message: String? = null,
    @SerializedName("error") val error: String? = null
)

data class GitHubReleaseResponse(
    @SerializedName("tag_name") val tagName: String = "",
    @SerializedName("name") val name: String? = null,
    @SerializedName("body") val body: String? = null,
    @SerializedName("html_url") val htmlUrl: String = ""
)

data class SonyPowerParam(
    @SerializedName("status") val status: Boolean
)

data class SonyPowerRequest(
    @SerializedName("method") val method: String = "setPowerStatus",
    @SerializedName("id") val id: Int = 55,
    @SerializedName("params") val params: List<SonyPowerParam>,
    @SerializedName("version") val version: String = "1.0"
)

data class SonyPowerResponse(
    @SerializedName("result") val result: List<Any>? = null,
    @SerializedName("error") val error: List<Any>? = null
)
