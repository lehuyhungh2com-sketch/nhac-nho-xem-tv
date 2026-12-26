package com.nhaccon.phone.data

import com.google.gson.annotations.SerializedName

data class PairRequest(
    @SerializedName("code") val code: String
)

data class PairResponse(
    @SerializedName("token") val token: String?,
    @SerializedName("error") val error: String? = null
)

data class TvStatusResponse(
    @SerializedName("usedMinutes") val usedMinutes: Int = 0,
    @SerializedName("limitMinutes") val limitMinutes: Int = 120,
    @SerializedName("remainingMinutes") val remainingMinutes: Int = 120,
    @SerializedName("isLocked") val isLocked: Boolean = false,
    @SerializedName("currentApp") val currentApp: String = ""
)

data class MessageRequest(
    @SerializedName("message") val message: String,
    @SerializedName("schedule") val schedule: String? = null
)

data class LimitRequest(
    @SerializedName("limitMinutes") val limitMinutes: Int? = null,
    @SerializedName("addMinutes") val addMinutes: Int? = null
)

data class SimpleResponse(
    @SerializedName("ok") val ok: Boolean = true,
    @SerializedName("message") val message: String? = null,
    @SerializedName("error") val error: String? = null
)
