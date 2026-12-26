package com.nhaccon.tv.server

import com.google.gson.Gson
import com.nhaccon.tv.data.PrefsManager
import fi.iki.elonen.NanoHTTPD

data class PairRequestBody(val code: String? = null)
data class MessageRequestBody(val message: String? = null, val schedule: String? = null)
data class LimitRequestBody(val limitMinutes: Int? = null, val addMinutes: Int? = null)

data class StatusJson(
    val usedMinutes: Int,
    val limitMinutes: Int,
    val remainingMinutes: Int,
    val isLocked: Boolean,
    val currentApp: String
)

class LocalServer(
    port: Int = DEFAULT_PORT,
    private val prefs: PrefsManager,
    private val currentAppProvider: () -> String,
    private val onShowMessage: (message: String, schedule: String?) -> Unit,
    private val onTriggerAlert: () -> Unit,
    private val onLimitUpdated: () -> Unit
) : NanoHTTPD("0.0.0.0", port) {

    private val gson = Gson()

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri.trimEnd('/').ifEmpty { "/" }
        val method = session.method

        return try {
            when {
                method == Method.POST && uri == "/pair" -> handlePair(session)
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
                else -> jsonResponse(Response.Status.NOT_FOUND, mapOf("error" to "Không tìm thấy endpoint"))
            }
        } catch (e: Exception) {
            jsonResponse(
                Response.Status.INTERNAL_ERROR,
                mapOf("error" to (e.message ?: "Lỗi máy chủ nội bộ"))
            )
        }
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
                val status429 = object : Response.IStatus {
                    override fun getRequestStatus(): Int = 429
                    override fun getDescription(): String = "429 Too Many Requests"
                }
                jsonResponse(
                    status429,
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

    private fun handleStatus(): Response {
        val payload = StatusJson(
            usedMinutes = prefs.usedMinutes,
            limitMinutes = prefs.limitMinutes,
            remainingMinutes = prefs.remainingMinutes,
            isLocked = prefs.isLocked,
            currentApp = currentAppProvider()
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
        onTriggerAlert()
        return jsonResponse(Response.Status.OK, mapOf("ok" to true, "message" to "Đã bật Cảnh báo đỏ"))
    }

    private fun handleLimit(session: IHTTPSession): Response {
        val bodyStr = readBody(session)
        val req = gson.fromJson(bodyStr, LimitRequestBody::class.java)
        val currentLimit = prefs.limitMinutes
        val newLimit = when {
            req?.addMinutes != null && req.addMinutes > 0 -> currentLimit + req.addMinutes
            req?.limitMinutes != null && req.limitMinutes > 0 -> req.limitMinutes
            else -> return jsonResponse(
                Response.Status.BAD_REQUEST,
                mapOf("error" to "Cần truyền limitMinutes hoặc addMinutes hợp lệ")
            )
        }
        prefs.limitMinutes = newLimit
        if (prefs.limitMinutes > prefs.usedMinutes && prefs.isLocked) {
            prefs.isLocked = false
        }
        onLimitUpdated()
        return handleStatus()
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
    }
}
