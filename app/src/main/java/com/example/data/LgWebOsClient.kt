package com.example.data

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

enum class LgConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    WAITING_ACCEPT,
    CONNECTED
}

data class LgClientCallbacks(
    val onStatusChanged: (status: LgConnectionStatus, activePort: Int?, errorMessage: String?) -> Unit,
    val onPaired: (clientKey: String, port: Int, certFingerprint: String?) -> Unit,
    val onForegroundApp: (appId: String, friendlyName: String) -> Unit,
    val onCommandResult: (success: Boolean, message: String) -> Unit
)

class LgWebOsClient(
    private val callbacks: LgClientCallbacks
) {
    private val requestCounter = AtomicInteger(1)
    private val activeSocket = AtomicReference<WebSocket?>(null)
    private val activeSessionId = AtomicInteger(0)

    @Volatile
    private var currentPort: Int = 0

    @Volatile
    private var observedCertFingerprint: String? = null

    @Volatile
    private var isRegistered: Boolean = false

    fun connect(
        rawIp: String,
        savedClientKey: String,
        portMode: String,
        preferredPort: Int,
        savedCertFingerprint: String
    ) {
        val host = normalizeHost(rawIp)
        if (host.isEmpty()) {
            callbacks.onStatusChanged(
                LgConnectionStatus.DISCONNECTED,
                null,
                "Vui lòng nhập địa chỉ IP của TV LG."
            )
            return
        }
        if (!isPrivateLanHost(host)) {
            callbacks.onStatusChanged(
                LgConnectionStatus.DISCONNECTED,
                null,
                "Chỉ hỗ trợ IP mạng nội bộ (192.168.x.x, 10.x.x.x hoặc Tailscale 100.x.x.x)."
            )
            return
        }

        val portQueue = buildPortQueue(portMode, preferredPort)
        disconnectInternal(notify = false)
        val sessionId = activeSessionId.incrementAndGet()
        callbacks.onStatusChanged(LgConnectionStatus.CONNECTING, portQueue.first(), null)
        connectAttempt(
            sessionId = sessionId,
            host = host,
            savedClientKey = savedClientKey.trim(),
            savedCertFingerprint = savedCertFingerprint.trim(),
            ports = portQueue,
            index = 0
        )
    }

    fun disconnect() {
        disconnectInternal(notify = true)
    }

    fun isConnected(): Boolean = isRegistered && activeSocket.get() != null

    fun requestForegroundApp() {
        val socket = activeSocket.get() ?: return
        if (!isRegistered) return
        val reqId = "fg_${requestCounter.getAndIncrement()}"
        val json = JsonObject().apply {
            addProperty("id", reqId)
            addProperty("type", "request")
            addProperty("uri", "ssap://com.webos.applicationManager/getForegroundAppInfo")
        }
        socket.send(json.toString())
    }

    fun sendToast(message: String): Boolean {
        val socket = activeSocket.get() ?: return false
        if (!isRegistered) return false
        val reqId = "toast_${requestCounter.getAndIncrement()}"
        val payload = JsonObject().apply {
            addProperty("message", message)
        }
        val json = JsonObject().apply {
            addProperty("id", reqId)
            addProperty("type", "request")
            addProperty("uri", "ssap://system.notifications/createToast")
            add("payload", payload)
        }
        return socket.send(json.toString())
    }

    fun turnOff(): Boolean {
        val socket = activeSocket.get() ?: return false
        if (!isRegistered) return false
        val reqId = "off_${requestCounter.getAndIncrement()}"
        val json = JsonObject().apply {
            addProperty("id", reqId)
            addProperty("type", "request")
            addProperty("uri", "ssap://system/turnOff")
        }
        return socket.send(json.toString())
    }

    fun launchApp(appId: String): Boolean {
        val socket = activeSocket.get() ?: return false
        if (!isRegistered) return false
        val reqId = "launch_${requestCounter.getAndIncrement()}"
        val payload = JsonObject().apply {
            addProperty("id", appId)
        }
        val json = JsonObject().apply {
            addProperty("id", reqId)
            addProperty("type", "request")
            addProperty("uri", "ssap://system.launcher/launch")
            add("payload", payload)
        }
        return socket.send(json.toString())
    }

    fun closeApp(appId: String): Boolean {
        val socket = activeSocket.get() ?: return false
        if (!isRegistered || appId.isBlank()) return false
        val reqId = "close_${requestCounter.getAndIncrement()}"
        val payload = JsonObject().apply {
            addProperty("id", appId)
        }
        val json = JsonObject().apply {
            addProperty("id", reqId)
            addProperty("type", "request")
            addProperty("uri", "ssap://system.launcher/close")
            add("payload", payload)
        }
        return socket.send(json.toString())
    }

    private fun connectAttempt(
        sessionId: Int,
        host: String,
        savedClientKey: String,
        savedCertFingerprint: String,
        ports: List<Int>,
        index: Int
    ) {
        if (sessionId != activeSessionId.get()) return
        val port = ports[index]
        val isTls = port == PORT_WSS
        currentPort = port
        observedCertFingerprint = null
        isRegistered = false

        val client = try {
            if (isTls) {
                buildLanPinnedTlsClient(host, savedCertFingerprint) { fp ->
                    observedCertFingerprint = fp
                }
            } else {
                buildPlainClient()
            }
        } catch (e: Exception) {
            if (index + 1 < ports.size) {
                connectAttempt(sessionId, host, savedClientKey, savedCertFingerprint, ports, index + 1)
            } else {
                callbacks.onStatusChanged(
                    LgConnectionStatus.DISCONNECTED,
                    null,
                    e.localizedMessage ?: "Không thể khởi tạo kết nối TV LG."
                )
            }
            return
        }

        val scheme = if (isTls) "wss" else "ws"
        val request = Request.Builder()
            .url("$scheme://$host:$port/")
            .build()

        val ws = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (sessionId != activeSessionId.get()) {
                    webSocket.close(1000, "Superseded")
                    return
                }
                val registerJson = buildRegisterPayload(savedClientKey)
                webSocket.send(registerJson)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (sessionId != activeSessionId.get()) return
                handleMessage(text, port)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (sessionId != activeSessionId.get()) return
                val wasRegistered = isRegistered
                isRegistered = false
                activeSocket.compareAndSet(webSocket, null)
                val msg = if (wasRegistered) {
                    "TV LG đã ngắt kết nối (có thể TV vừa tắt)."
                } else {
                    null
                }
                callbacks.onStatusChanged(LgConnectionStatus.DISCONNECTED, null, msg)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (sessionId != activeSessionId.get()) return
                val hadRegistered = isRegistered
                isRegistered = false
                activeSocket.compareAndSet(webSocket, null)

                if (!hadRegistered && index + 1 < ports.size) {
                    connectAttempt(
                        sessionId = sessionId,
                        host = host,
                        savedClientKey = savedClientKey,
                        savedCertFingerprint = savedCertFingerprint,
                        ports = ports,
                        index = index + 1
                    )
                } else {
                    val friendly = when {
                        t is CertificateException ->
                            "Chứng chỉ TV LG thay đổi. Hãy bấm \"Quên TV LG\" rồi ghép nối lại."
                        hadRegistered ->
                            "Mất kết nối tới TV LG (TV có thể đã tắt nguồn)."
                        else ->
                            "Không kết nối được TV LG tại $host (cổng ${ports.joinToString("/")}). Hãy kiểm tra TV đang bật, cùng Wi-Fi và đã bật \"LG Connect Apps\"."
                    }
                    callbacks.onStatusChanged(LgConnectionStatus.DISCONNECTED, null, friendly)
                }
            }
        })
        activeSocket.set(ws)
    }

    private fun handleMessage(text: String, port: Int) {
        val root = try {
            JsonParser.parseString(text).asJsonObject
        } catch (_: Exception) {
            return
        }
        val type = root.get("type")?.asString.orEmpty()
        val id = root.get("id")?.asString.orEmpty()
        val payload = root.getAsJsonObject("payload")

        when (type) {
            "response" -> {
                val pairingType = payload?.get("pairingType")?.asString
                if (id == REGISTER_ID && pairingType != null) {
                    callbacks.onStatusChanged(LgConnectionStatus.WAITING_ACCEPT, port, null)
                    return
                }
                if (id.startsWith("fg_") && payload != null) {
                    val appId = payload.get("appId")?.asString.orEmpty()
                    callbacks.onForegroundApp(appId, mapLgAppName(appId))
                } else if (id.startsWith("toast_")) {
                    val ok = payload?.get("returnValue")?.asBoolean ?: true
                    callbacks.onCommandResult(
                        ok,
                        if (ok) "Đã gửi lời nhắn lên màn hình TV LG." else "TV LG từ chối hiển thị lời nhắn."
                    )
                } else if (id.startsWith("off_")) {
                    val ok = payload?.get("returnValue")?.asBoolean ?: true
                    callbacks.onCommandResult(
                        ok,
                        if (ok) "Đã gửi lệnh tắt TV LG!" else "TV LG từ chối lệnh tắt nguồn."
                    )
                } else if (id.startsWith("launch_")) {
                    val ok = payload?.get("returnValue")?.asBoolean ?: true
                    callbacks.onCommandResult(
                        ok,
                        if (ok) "Đã chuyển ứng dụng trên TV LG." else "TV LG không chuyển được ứng dụng."
                    )
                    if (ok) requestForegroundApp()
                } else if (id.startsWith("close_")) {
                    val ok = payload?.get("returnValue")?.asBoolean ?: true
                    callbacks.onCommandResult(
                        ok,
                        if (ok) "Đã đóng ứng dụng trên TV LG." else "TV LG từ chối lệnh đóng ứng dụng."
                    )
                    if (ok) requestForegroundApp()
                }
            }

            "registered" -> {
                val newKey = payload?.get("client-key")?.asString.orEmpty()
                isRegistered = true
                callbacks.onPaired(newKey, port, observedCertFingerprint)
                callbacks.onStatusChanged(LgConnectionStatus.CONNECTED, port, null)
                requestForegroundApp()
            }

            "error" -> {
                val errorText = root.get("error")?.asString.orEmpty()
                if (id == REGISTER_ID) {
                    isRegistered = false
                    val friendly = if (errorText.contains("403")) {
                        "Bạn đã bấm Từ chối trên TV LG hoặc khóa cũ hết hiệu lực. Hãy thử lại và bấm Chấp nhận trên TV."
                    } else {
                        "TV LG từ chối ghép nối ($errorText)."
                    }
                    callbacks.onStatusChanged(LgConnectionStatus.DISCONNECTED, null, friendly)
                    disconnectInternal(notify = false)
                } else {
                    callbacks.onCommandResult(false, "TV LG báo lỗi: $errorText")
                }
            }
        }
    }

    private fun buildRegisterPayload(savedClientKey: String): String {
        val permissions = JsonArray().apply {
            add("CONTROL_POWER")
            add("READ_RUNNING_APPS")
            add("WRITE_NOTIFICATION_TOAST")
            add("LAUNCH")
            add("CONTROL_AUDIO")
            add("READ_CURRENT_CHANNEL")
        }
        val manifest = JsonObject().apply {
            addProperty("manifestVersion", 1)
            addProperty("appVersion", "1.3.0")
            add("permissions", permissions)
        }
        val payload = JsonObject().apply {
            addProperty("forcePairing", false)
            addProperty("pairingType", "PROMPT")
            add("manifest", manifest)
            if (savedClientKey.isNotBlank()) {
                addProperty("client-key", savedClientKey)
            }
        }
        val root = JsonObject().apply {
            addProperty("id", REGISTER_ID)
            addProperty("type", "register")
            add("payload", payload)
        }
        return root.toString()
    }

    private fun disconnectInternal(notify: Boolean) {
        activeSessionId.incrementAndGet()
        isRegistered = false
        val ws = activeSocket.getAndSet(null)
        try {
            ws?.close(1000, "Client disconnected")
        } catch (_: Exception) {
        }
        if (notify) {
            callbacks.onStatusChanged(LgConnectionStatus.DISCONNECTED, null, null)
        }
    }

    private fun buildPortQueue(portMode: String, preferredPort: Int): List<Int> {
        return when (portMode) {
            PhonePrefs.PORT_MODE_3000 -> listOf(PORT_WS)
            PhonePrefs.PORT_MODE_3001 -> listOf(PORT_WSS)
            else -> when (preferredPort) {
                PORT_WS -> listOf(PORT_WS, PORT_WSS)
                PORT_WSS -> listOf(PORT_WSS, PORT_WS)
                else -> listOf(PORT_WSS, PORT_WS)
            }
        }
    }

    private fun buildPlainClient(): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Private-LAN Trust-On-First-Use (TOFU) SHA-256 certificate pinning for LG webOS 22/23/24+
     * on port 3001 (self-signed local TV certificate). Strictly rejects non-LAN hosts and
     * certificate changes after pairing.
     */
    private fun buildLanPinnedTlsClient(
        expectedHost: String,
        savedFingerprint: String,
        onFingerprintObserved: (String) -> Unit
    ): OkHttpClient {
        val trustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>?, authType: String?) {
                throw CertificateException("Client certificates are not supported")
            }

            override fun checkServerTrusted(chain: Array<X509Certificate>?, authType: String?) {
                if (!isPrivateLanHost(expectedHost)) {
                    throw CertificateException("TOFU pinning is restricted to private LAN hosts")
                }
                val leaf = chain?.firstOrNull()
                    ?: throw CertificateException("Empty server certificate chain")
                val digest = MessageDigest.getInstance("SHA-256").digest(leaf.encoded)
                val fingerprint = digest.joinToString("") { "%02x".format(it) }
                if (savedFingerprint.isNotBlank() &&
                    !MessageDigest.isEqual(
                        savedFingerprint.lowercase().toByteArray(Charsets.UTF_8),
                        fingerprint.toByteArray(Charsets.UTF_8)
                    )
                ) {
                    throw CertificateException("LG TV certificate fingerprint mismatch")
                }
                onFingerprintObserved(fingerprint)
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }

        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(trustManager), SecureRandom())
        }
        val hostnameVerifier = HostnameVerifier { hostname, _ ->
            hostname.equals(expectedHost, ignoreCase = true) && isPrivateLanHost(hostname)
        }

        return OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .sslSocketFactory(sslContext.socketFactory, trustManager)
            .hostnameVerifier(hostnameVerifier)
            .build()
    }

    companion object {
        const val PORT_WS = 3000
        const val PORT_WSS = 3001
        const val APP_LIVE_TV = "com.webos.app.livetv"
        const val APP_HOME = "com.webos.app.home"
        const val APP_YOUTUBE = "youtube.leanback.v4"
        private const val REGISTER_ID = "register_0"

        fun normalizeHost(raw: String): String {
            return raw.trim()
                .removePrefix("ws://")
                .removePrefix("wss://")
                .removePrefix("http://")
                .removePrefix("https://")
                .substringBefore('/')
                .substringBefore(':')
                .trim()
        }

        fun isPrivateLanHost(host: String): Boolean {
            if (host.endsWith(".local", ignoreCase = true)) return true
            val parts = host.split(".")
            if (parts.size != 4) return false
            val nums = parts.map { it.toIntOrNull() ?: return false }
            if (nums.any { it !in 0..255 }) return false
            val a = nums[0]
            val b = nums[1]
            return a == 10 ||
                (a == 192 && b == 168) ||
                (a == 172 && b in 16..31) ||
                (a == 100 && b in 64..127)
        }

        fun mapLgAppName(appId: String): String {
            val id = appId.trim()
            if (id.isEmpty()) return "Màn hình chờ"
            val lower = id.lowercase()
            return when {
                lower.contains("youtube") -> "YouTube"
                lower.contains("netflix") -> "Netflix"
                lower.contains("livetv") -> "Truyền hình trực tiếp"
                lower.contains("home") || lower.contains("launcher") -> "Màn hình chính LG"
                lower.contains("browser") -> "Trình duyệt Web"
                lower.contains("fptplay") || lower.contains("fpt") -> "FPT Play"
                lower.contains("vieon") -> "VieON"
                lower.contains("tv360") -> "TV360"
                lower.contains("mytv") -> "MyTV"
                lower.contains("kplus") -> "K+"
                lower.contains("tiktok") -> "TikTok"
                lower.contains("disney") -> "Disney+"
                lower.contains("spotify") -> "Spotify"
                lower.contains("hdmi1") -> "Cổng HDMI 1"
                lower.contains("hdmi2") -> "Cổng HDMI 2"
                lower.contains("hdmi3") -> "Cổng HDMI 3"
                lower.contains("hdmi4") -> "Cổng HDMI 4"
                else -> id
            }
        }
    }
}
