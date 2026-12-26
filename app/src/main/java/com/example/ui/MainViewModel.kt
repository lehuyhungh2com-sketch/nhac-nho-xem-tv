package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.LimitRequest
import com.example.data.MessageRequest
import com.example.data.PairRequest
import com.example.data.PhonePrefs
import com.example.data.TvApiClient
import com.example.data.TvApiService
import com.example.data.TvStatusResponse
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException

enum class AppScreen {
    CONNECT,
    DASHBOARD
}

data class PhoneUiState(
    val screen: AppScreen = AppScreen.CONNECT,
    val tvIp: String = "",
    val tvPort: String = PhonePrefs.DEFAULT_PORT.toString(),
    val pairCode: String = "",
    val isPairing: Boolean = false,
    val connectError: String? = null,
    val status: TvStatusResponse? = null,
    val isConnected: Boolean = false,
    val isActionLoading: Boolean = false,
    val lastUpdatedLabel: String = "",
    val connectionWarning: String? = null,
    val messageInput: String = "",
    val scheduleInput: String = "",
    val feedbackBanner: String? = null,
    val isFeedbackError: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = PhonePrefs(application)
    private var apiService: TvApiService? = null
    private var pollingJob: Job? = null

    private val _uiState = MutableStateFlow(
        PhoneUiState(
            screen = if (prefs.isPaired) AppScreen.DASHBOARD else AppScreen.CONNECT,
            tvIp = prefs.tvIp,
            tvPort = prefs.tvPort.toString(),
            scheduleInput = prefs.lastSchedule
        )
    )
    val uiState: StateFlow<PhoneUiState> = _uiState.asStateFlow()

    init {
        if (prefs.isPaired) {
            apiService = createApiOrNull(prefs.tvIp, prefs.tvPort)
            startPolling()
        }
    }

    fun onIpChanged(value: String) {
        _uiState.update { it.copy(tvIp = value, connectError = null) }
    }

    fun onPortChanged(value: String) {
        if (value.length <= 5 && value.all { it.isDigit() }) {
            _uiState.update { it.copy(tvPort = value, connectError = null) }
        }
    }

    fun onPairCodeChanged(value: String) {
        if (value.length <= 6 && value.all { it.isDigit() }) {
            _uiState.update { it.copy(pairCode = value, connectError = null) }
        }
    }

    fun onMessageChanged(value: String) {
        _uiState.update { it.copy(messageInput = value) }
    }

    fun onScheduleChanged(value: String) {
        _uiState.update { it.copy(scheduleInput = value) }
        prefs.lastSchedule = value
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackBanner = null, isFeedbackError = false) }
    }

    fun pairWithTv() {
        val current = _uiState.value
        val ip = current.tvIp.trim()
        val port = current.tvPort.toIntOrNull()
        val code = current.pairCode.trim()

        if (ip.isEmpty()) {
            _uiState.update { it.copy(connectError = "Vui lòng nhập địa chỉ IP của TV.") }
            return
        }
        if (port == null || port !in 1..65535) {
            _uiState.update { it.copy(connectError = "Cổng không hợp lệ (1–65535).") }
            return
        }
        if (code.length != 6 || !code.all { it.isDigit() }) {
            _uiState.update { it.copy(connectError = "Mã ghép nối phải gồm đúng 6 chữ số.") }
            return
        }

        val service = createApiOrNull(ip, port) ?: run {
            _uiState.update { it.copy(connectError = "Địa chỉ IP hoặc cổng không đúng định dạng.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isPairing = true, connectError = null) }
            try {
                val response = service.pair(PairRequest(code = code))
                if (response.isSuccessful) {
                    val token = response.body()?.token
                    if (!token.isNullOrBlank()) {
                        prefs.saveConnection(ip, port, token)
                        apiService = service
                        _uiState.update {
                            it.copy(
                                isPairing = false,
                                pairCode = "",
                                screen = AppScreen.DASHBOARD,
                                connectError = null,
                                feedbackBanner = "Ghép nối TV thành công!",
                                isFeedbackError = false
                            )
                        }
                        startPolling()
                    } else {
                        _uiState.update {
                            it.copy(isPairing = false, connectError = "TV không trả về mã xác thực.")
                        }
                    }
                } else {
                    val errorText = when (response.code()) {
                        401 -> "Mã ghép nối sai hoặc đã hết hạn."
                        429 -> "Nhập sai quá 5 lần. Vui lòng tạo mã mới trên TV."
                        else -> "Không thể ghép nối (HTTP ${response.code()})."
                    }
                    _uiState.update { it.copy(isPairing = false, connectError = errorText) }
                }
            } catch (e: IOException) {
                _uiState.update {
                    it.copy(
                        isPairing = false,
                        connectError = "Không tìm thấy TV tại $ip:$port. Kiểm tra cùng mạng Wi-Fi."
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isPairing = false,
                        connectError = e.localizedMessage ?: "Lỗi kết nối không xác định."
                    )
                }
            }
        }
    }

    fun startPolling() {
        pollingJob?.cancel()
        pollingJob = viewModelScope.launch {
            while (isActive && _uiState.value.screen == AppScreen.DASHBOARD) {
                fetchStatusInternal()
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
    }

    fun refreshStatusNow() {
        viewModelScope.launch {
            fetchStatusInternal()
        }
    }

    private suspend fun fetchStatusInternal() {
        val token = prefs.authToken
        val service = apiService ?: createApiOrNull(prefs.tvIp, prefs.tvPort)?.also { apiService = it }
        if (token.isBlank() || service == null) {
            return
        }
        try {
            val response = service.getStatus("Bearer $token")
            if (response.isSuccessful && response.body() != null) {
                _uiState.update {
                    it.copy(
                        status = response.body(),
                        isConnected = true,
                        connectionWarning = null,
                        lastUpdatedLabel = currentTimeLabel()
                    )
                }
            } else if (response.code() == 401) {
                stopPolling()
                prefs.clearToken()
                _uiState.update {
                    it.copy(
                        isConnected = false,
                        screen = AppScreen.CONNECT,
                        connectError = "Phiên kết nối đã hết hạn. Vui lòng ghép nối lại."
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isConnected = false,
                        connectionWarning = "TV phản hồi lỗi HTTP ${response.code()}"
                    )
                }
            }
        } catch (_: IOException) {
            _uiState.update {
                it.copy(
                    isConnected = false,
                    connectionWarning = "Không thể kết nối tới TV ${prefs.tvIp}:${prefs.tvPort}"
                )
            }
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    isConnected = false,
                    connectionWarning = e.localizedMessage ?: "Mất kết nối tới TV"
                )
            }
        }
    }

    fun addMinutes(minutes: Int) {
        val token = prefs.authToken
        val service = apiService ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isActionLoading = true) }
            try {
                val response = service.updateLimit(
                    authHeader = "Bearer $token",
                    request = LimitRequest(addMinutes = minutes)
                )
                if (response.isSuccessful) {
                    _uiState.update {
                        it.copy(
                            isActionLoading = false,
                            status = response.body() ?: it.status,
                            isConnected = true,
                            connectionWarning = null,
                            feedbackBanner = "Đã cộng thêm $minutes phút xem TV.",
                            isFeedbackError = false
                        )
                    }
                } else {
                    showError("Không thể cập nhật hạn mức (HTTP ${response.code()}).")
                }
            } catch (_: IOException) {
                showError("Không thể gửi lệnh tới TV. Vui lòng kiểm tra Wi-Fi.")
            }
        }
    }

    fun sendMessage() {
        val msg = _uiState.value.messageInput.trim()
        val schedule = _uiState.value.scheduleInput.trim().ifEmpty { null }
        if (msg.isEmpty()) {
            showError("Vui lòng nhập nội dung lời nhắn trước khi gửi.")
            return
        }
        val token = prefs.authToken
        val service = apiService ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isActionLoading = true) }
            try {
                val response = service.sendMessage(
                    authHeader = "Bearer $token",
                    request = MessageRequest(message = msg, schedule = schedule)
                )
                if (response.isSuccessful) {
                    _uiState.update {
                        it.copy(
                            isActionLoading = false,
                            messageInput = "",
                            isConnected = true,
                            connectionWarning = null,
                            feedbackBanner = "Đã gửi lời nhắn lên màn hình TV (hiển thị 15 giây).",
                            isFeedbackError = false
                        )
                    }
                } else {
                    showError("Gửi lời nhắn thất bại (HTTP ${response.code()}).")
                }
            } catch (_: IOException) {
                showError("Không thể gửi lời nhắn tới TV. Kiểm tra kết nối mạng.")
            }
        }
    }

    fun triggerRedAlert() {
        val token = prefs.authToken
        val service = apiService ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isActionLoading = true) }
            try {
                val response = service.triggerAlert("Bearer $token")
                if (response.isSuccessful) {
                    _uiState.update {
                        it.copy(
                            isActionLoading = false,
                            isConnected = true,
                            connectionWarning = null,
                            status = it.status?.copy(isLocked = true),
                            feedbackBanner = "Đã bật Cảnh báo đỏ trên TV!",
                            isFeedbackError = false
                        )
                    }
                    fetchStatusInternal()
                } else {
                    showError("Không thể bật Cảnh báo đỏ (HTTP ${response.code()}).")
                }
            } catch (_: IOException) {
                showError("Không thể gửi lệnh khóa tới TV. Vui lòng thử lại.")
            }
        }
    }

    fun disconnectTv() {
        stopPolling()
        prefs.clearToken()
        apiService = null
        _uiState.update {
            it.copy(
                screen = AppScreen.CONNECT,
                status = null,
                isConnected = false,
                connectionWarning = null,
                pairCode = "",
                feedbackBanner = null,
                isFeedbackError = false
            )
        }
    }

    private fun showError(message: String) {
        _uiState.update {
            it.copy(
                isActionLoading = false,
                feedbackBanner = message,
                isFeedbackError = true
            )
        }
    }

    private fun createApiOrNull(ip: String, port: Int): TvApiService? {
        return try {
            TvApiClient.create(ip, port)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun currentTimeLabel(): String {
        val cal = java.util.Calendar.getInstance()
        val h = cal.get(java.util.Calendar.HOUR_OF_DAY)
        val m = cal.get(java.util.Calendar.MINUTE)
        val s = cal.get(java.util.Calendar.SECOND)
        return String.format("%02d:%02d:%02d", h, m, s)
    }

    override fun onCleared() {
        stopPolling()
        super.onCleared()
    }

    companion object {
        private const val POLL_INTERVAL_MS = 5_000L
    }
}
