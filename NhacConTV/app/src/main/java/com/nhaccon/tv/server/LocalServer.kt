package com.nhaccon.tv.server

import com.google.gson.Gson
import com.nhaccon.tv.data.PrefsManager
import fi.iki.elonen.NanoHTTPD

data class PairRequestBody(val code: String? = null)
data class PairPinRequestBody(val pin: String? = null)
data class MessageRequestBody(val message: String? = null, val schedule: String? = null)
data class LimitRequestBody(val limitMinutes: Int? = null, val addMinutes: Int? = null)
data class SettingsRequestBody(
    val reminderIntervalMinutes: Int? = null,
    val bedtimeEnabled: Boolean? = null,
    val bedtimeStart: String? = null,
    val bedtimeEnd: String? = null,
    val weekendLimitEnabled: Boolean? = null,
    val weekendLimitMinutes: Int? = null,
    val youtubeLimitMinutes: Int? = null,
    val blockedApps: List<String>? = null
)
data class TimerRequestBody(val minutes: Int? = null)

data class StatusJson(
    val usedMinutes: Int,
    val limitMinutes: Int,
    val baseLimitMinutes: Int,
    val bonusMinutes: Int,
    val remainingMinutes: Int,
    val isLocked: Boolean,
    val currentApp: String,
    val reminderIntervalMinutes: Int,
    val bedtimeEnabled: Boolean,
    val bedtimeStart: String,
    val bedtimeEnd: String,
    val timerRemainingSeconds: Long,
    val isWeekend: Boolean,
    val weekendLimitEnabled: Boolean,
    val weekendLimitMinutes: Int,
    val youtubeUsedMinutes: Int,
    val youtubeLimitMinutes: Int,
    val blockedApps: List<String>,
    val appVersion: String = LocalServer.APP_VERSION
)

class LocalServer(
    port: Int = DEFAULT_PORT,
    private val prefs: PrefsManager,
    private val currentAppProvider: () -> String,
    private val onShowMessage: (message: String, schedule: String?) -> Unit,
    private val onTriggerAlert: (reason: String?) -> Unit,
    private val onLimitUpdated: () -> Unit,
    private val onSettingsUpdated: () -> Unit
) : NanoHTTPD("0.0.0.0", port) {

    private val gson = Gson()

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri.trimEnd('/').ifEmpty { "/" }
        val method = session.method

        return try {
            when {
                method == Method.GET && uri == "/ping" -> handlePing()
                method == Method.POST && uri == "/pair" -> handlePair(session)
                method == Method.POST && uri == "/pair-pin" -> handlePairWithPin(session)
                method == Method.GET && uri == "/status" -> {
                    requireAuth(session) ?: handleStatus()
                }
                method == Method.POST && uri == "/message" -> {
                    requireAuth(session) ?: handleMessage(session)
                }
                method == Method.POST && uri == "/alert" -> {
                    requireAuth(session) ?: handleAlert()
                }
                method == Method.POST && uri == "/limit" -> {
                    requireAuth(session) ?: handleLimit(session)
                }
                method == Method.POST && uri == "/settings" -> {
                    requireAuth(session) ?: handleSettings(session)
                }
                method == Method.POST && uri == "/timer" -> {
                    requireAuth(session) ?: handleTimer(session)
                }
                else -> jsonResponse(Response.Status.NOT_FOUND, mapOf("error" to "Không tìm thấy endpoint"))
            }
        } catch (e: Exception) {
            jsonResponse(
                Response.Status.INTERNAL_ERROR,
                mapOf("error" to (e.message ?: "Lỗi máy chủ nội bộ"))
            )
        }
    }

    private fun handlePing(): Response {
        return jsonResponse(
            Response.Status.OK,
            mapOf("app" to "NhacConTV", "version" to APP_VERSION)
        )
    }

    private fun handlePair(session: IHTTPSession): Response {
        val bodyStr = readBody(session)
        val req = gson.fromJson(bodyStr, PairRequestBody::class.java)
        val code = req?.code?.trim().orEmpty()
        if (code.length != 6 || !code.all { it.isDigit() }) {
            return jsonResponse(Response.Status.BAD_REQUEST, mapOf("error" to "Mã ghép nối phải gồm 6 chữ số"))
        }

        return when (val result = prefs.validatePairingAndIssueToken(code)) {
            is PrefsManager.PairCheckResult.Success -> {
                jsonResponse(Response.Status.OK, mapOf("token" to result.token))
            }
            PrefsManager.PairCheckResult.TooManyAttempts -> {
                jsonResponse(
                    status429(),
                    mapOf("error" to "Nhập sai quá 5 lần. Vui lòng tạo mã mới trên TV.")
                )
            }
            PrefsManager.PairCheckResult.InvalidOrExpired -> {
                jsonResponse(
                    Response.Status.UNAUTHORIZED,
                    mapOf("error" to "Mã ghép nối không đúng hoặc đã hết hạn.")
                )
            }
        }
    }

    private fun handlePairWithPin(session: IHTTPSession): Response {
        val bodyStr = readBody(session)
        val req = gson.fromJson(bodyStr, PairPinRequestBody::class.java)
        val pin = req?.pin?.trim().orEmpty()
        if (pin.length != 4 || !pin.all { it.isDigit() }) {
            return jsonResponse(Response.Status.BAD_REQUEST, mapOf("error" to "Mã PIN bố mẹ phải gồm đúng 4 chữ số"))
        }
        return when (val result = prefs.validatePinAndIssueToken(pin)) {
            is PrefsManager.PairCheckResult.Success -> {
                jsonResponse(Response.Status.OK, mapOf("token" to result.token))
            }
            PrefsManager.PairCheckResult.TooManyAttempts -> {
                jsonResponse(
                    status429(),
                    mapOf("error" to "Nhập sai mã PIN quá 5 lần. Vui lòng thử lại sau 5 phút.")
                )
            }
            PrefsManager.PairCheckResult.InvalidOrExpired -> {
                jsonResponse(
                    Response.Status.UNAUTHORIZED,
                    mapOf("error" to "Mã PIN bố mẹ không đúng hoặc TV chưa thiết lập mã PIN.")
                )
            }
        }
    }

    private fun handleStatus(): Response {
        val payload = StatusJson(
            usedMinutes = prefs.usedMinutes,
            limitMinutes = prefs.limitMinutes,
            baseLimitMinutes = prefs.baseLimitMinutes,
            bonusMinutes = prefs.bonusMinutes,
            remainingMinutes = prefs.remainingMinutes,
            isLocked = prefs.isLocked,
            currentApp = currentAppProvider(),
            reminderIntervalMinutes = prefs.reminderIntervalMinutes,
            bedtimeEnabled = prefs.bedtimeEnabled,
            bedtimeStart = prefs.bedtimeStart,
            bedtimeEnd = prefs.bedtimeEnd,
            timerRemainingSeconds = prefs.getTimerRemainingSeconds(),
            isWeekend = prefs.isTodayWeekend(),
            weekendLimitEnabled = prefs.weekendLimitEnabled,
            weekendLimitMinutes = prefs.weekendLimitMinutes,
            youtubeUsedMinutes = prefs.youtubeUsedMinutes,
            youtubeLimitMinutes = prefs.youtubeLimitMinutes,
            blockedApps = prefs.blockedApps.sorted(),
            appVersion = APP_VERSION
        )
        return jsonResponse(Response.Status.OK, payload)
    }

    private fun handleMessage(session: IHTTPSession): Response {
        val bodyStr = readBody(session)
        val req = gson.fromJson(bodyStr, MessageRequestBody::class.java)
        val message = req?.message?.trim().orEmpty()
        if (message.isEmpty()) {
            return jsonResponse(Response.Status.BAD_REQUEST, mapOf("error" to "Nội dung lời nhắn trống"))
        }
        val schedule = req?.schedule?.trim()?.takeIf { it.isNotEmpty() }
        if (schedule != null) {
            prefs.scheduleText = schedule
        }
        onShowMessage(message, schedule ?: prefs.scheduleText.takeIf { it.isNotBlank() })
        return jsonResponse(Response.Status.OK, mapOf("ok" to true, "message" to "Đã hiển thị nhắc nhở"))
    }

    private fun handleAlert(): Response {
        prefs.isLocked = true
        onTriggerAlert(null)
        return jsonResponse(Response.Status.OK, mapOf("ok" to true, "message" to "Đã bật Cảnh báo đỏ"))
    }

    private fun handleLimit(session: IHTTPSession): Response {
        val bodyStr = readBody(session)
        val req = gson.fromJson(bodyStr, LimitRequestBody::class.java)
        when {
            req?.addMinutes != null && req.addMinutes > 0 -> {
                prefs.bonusMinutes = prefs.bonusMinutes + req.addMinutes
            }
            req?.limitMinutes != null && req.limitMinutes > 0 -> {
                prefs.baseLimitMinutes = req.limitMinutes
                if (req.addMinutes == null) {
                    prefs.bonusMinutes = 0
                }
            }
            else -> return jsonResponse(
                Response.Status.BAD_REQUEST,
                mapOf("error" to "Cần truyền limitMinutes hoặc addMinutes hợp lệ")
            )
        }
        if (prefs.limitMinutes > prefs.usedMinutes && prefs.isLocked && !prefs.isCurrentlyBedtime()) {
            prefs.isLocked = false
        }
        onLimitUpdated()
        return handleStatus()
    }

    private fun handleSettings(session: IHTTPSession): Response {
        val bodyStr = readBody(session)
        val req = gson.fromJson(bodyStr, SettingsRequestBody::class.java)
        req?.reminderIntervalMinutes?.let {
            if (it in 5..120) prefs.reminderIntervalMinutes = it
        }
        req?.bedtimeEnabled?.let { prefs.bedtimeEnabled = it }
        req?.bedtimeStart?.takeIf { isValidHhMm(it) }?.let { prefs.bedtimeStart = it }
        req?.bedtimeEnd?.takeIf { isValidHhMm(it) }?.let { prefs.bedtimeEnd = it }
        req?.weekendLimitEnabled?.let { prefs.weekendLimitEnabled = it }
        req?.weekendLimitMinutes?.let {
            if (it in 5..720) prefs.weekendLimitMinutes = it
        }
        req?.youtubeLimitMinutes?.let {
            if (it in 0..360) prefs.youtubeLimitMinutes = it
        }
        req?.blockedApps?.let { list ->
            prefs.blockedApps = list.toSet()
        }

        if (prefs.limitMinutes > prefs.usedMinutes && prefs.isLocked && !prefs.isCurrentlyBedtime() && prefs.getTimerRemainingSeconds() == 0L) {
            prefs.isLocked = false
        }
        onSettingsUpdated()
        return handleStatus()
    }

    private fun handleTimer(session: IHTTPSession): Response {
        val bodyStr = readBody(session)
        val req = gson.fromJson(bodyStr, TimerRequestBody::class.java)
        val minutes = req?.minutes ?: return jsonResponse(
            Response.Status.BAD_REQUEST,
            mapOf("error" to "Thiếu trường minutes")
        )
        if (minutes <= 0) {
            prefs.timerEndEpochMs = 0L
        } else {
            prefs.timerEndEpochMs = System.currentTimeMillis() + minutes.coerceAtMost(240) * 60_000L
        }
        onSettingsUpdated()
        return handleStatus()
    }

    private fun isValidHhMm(value: String): Boolean {
        val parts = value.trim().split(":")
        if (parts.size != 2) return false
        val h = parts[0].toIntOrNull() ?: return false
        val m = parts[1].toIntOrNull() ?: return false
        return h in 0..23 && m in 0..59
    }

    private fun status429(): Response.IStatus = object : Response.IStatus {
        override fun getRequestStatus(): Int = 429
        override fun getDescription(): String = "429 Too Many Requests"
    }

    private fun requireAuth(session: IHTTPSession): Response? {
        val authHeader = session.headers["authorization"] ?: session.headers["Authorization"]
        val token = authHeader?.removePrefix("Bearer ")?.removePrefix("bearer ")?.trim()
        if (!prefs.isValidToken(token)) {
            return jsonResponse(Response.Status.UNAUTHORIZED, mapOf("error" to "Thiếu hoặc sai Bearer token"))
        }
        return null
    }

    private fun readBody(session: IHTTPSession): String {
        val map = mutableMapOf<String, String>()
        session.parseBody(map)
        return map["postData"] ?: "{}"
    }

    private fun jsonResponse(status: Response.IStatus, body: Any): Response {
        return newFixedLengthResponse(status, "application/json; charset=utf-8", gson.toJson(body))
    }

    companion object {
        const val DEFAULT_PORT = 8686
        const val APP_VERSION = "2.0.0"
    }
}
