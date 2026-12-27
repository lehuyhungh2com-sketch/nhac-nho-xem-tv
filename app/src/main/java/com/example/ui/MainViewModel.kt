package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.DailyWatchRecord
import com.example.data.DiscoveredTv
import com.example.data.LanTvScanner
import com.example.data.LgClientCallbacks
import com.example.data.LgConnectionStatus
import com.example.data.LgWebOsClient
import com.example.data.LimitRequest
import com.example.data.MessageRequest
import com.example.data.PairPinRequest
import com.example.data.PairRequest
import com.example.data.PhonePrefs
import com.example.data.SettingsRequest
import com.example.data.SonyPowerParam
import com.example.data.SonyPowerRequest
import com.example.data.TimerRequest
import com.example.data.TvApiClient
import com.example.data.TvApiService
import com.example.data.TvBrand
import com.example.data.TvStatusResponse
import com.example.data.WatchHistoryStore
import com.example.service.LgMonitorService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.Calendar
import java.util.Locale

enum class AppScreen {
    CONNECT,
    DASHBOARD
}

data class UpdateCheckState(
    val isChecking: Boolean = false,
    val statusMessage: String? = null,
    val latestVersion: String? = null,
    val releaseNotes: String? = null,
    val downloadPageUrl: String? = null,
    val hasNewerVersion: Boolean = false,
    val isError: Boolean = false
)

data class PhoneUiState(
    val selectedTab: TvTab = TvTab.SONY,
    val screen: AppScreen = AppScreen.CONNECT,
    val tvIp: String = "",
    val tvPort: String = PhonePrefs.DEFAULT_PORT.toString(),
    val pairMethod: PairMethod = PairMethod.CODE_6,
    val pairCode: String = "",
    val pairPin: String = "",
    val isPairing: Boolean = false,
    val isScanningSony: Boolean = false,
    val discoveredSonyTvs: List<DiscoveredTv> = emptyList(),
    val connectError: String? = null,
    val status: TvStatusResponse? = null,
    val isConnected: Boolean = false,
    val isActionLoading: Boolean = false,
    val lastUpdatedLabel: String = "",
    val connectionWarning: String? = null,
    val messageInput: String = "",
    val scheduleInput: String = "",
    val dailyLimitInput: String = "120",
    val weekendLimitEnabledDraft: Boolean = false,
    val weekendLimitInput: String = "150",
    val youtubeLimitDraft: Int = 0,
    val blockedAppsDraft: Set<String> = emptySet(),
    val reminderIntervalDraft: Int = 30,
    val bedtimeEnabledDraft: Boolean = false,
    val bedtimeStartDraft: String = "21:30",
    val bedtimeEndDraft: String = "06:00",
    val rulesInitializedFromTv: Boolean = false,
    val githubRepo: String = "",
    val sonyPsk: String = "",
    val isPowerLoading: Boolean = false,
    val currentVersion: String = BuildConfig.VERSION_NAME,
    val updateState: UpdateCheckState = UpdateCheckState(),
    val feedbackBanner: String? = null,
    val isFeedbackError: Boolean = false,
    val lg: LgTvUiState = LgTvUiState(),
    val history7Days: List<DailyWatchRecord> = emptyList(),
    val topApps7Days: List<Pair<String, Int>> = emptyList()
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val prefs = PhonePrefs(application)
    private val historyStore = WatchHistoryStore(application)
    private var apiService: TvApiService? = null
    private var pollingJob: Job? = null
    private var lgPollingJob: Job? = null
    private var lgTimerJob: Job? = null
    private var lgAutoOffJob: Job? = null
    private var lgAutoOffCooldownUntilMs: Long = 0L
    private var lgYoutubeCooldownUntilMs: Long = 0L
    private var lastObservedServiceCmdSeq: Long = 0L

    private val lgClient: LgWebOsClient = LgWebOsClient(
        LgClientCallbacks(
            onStatusChanged = { status, port, errorMsg ->
                _uiState.update { state ->
                    state.copy(
                        lg = state.lg.copy(
                            connectionStatus = status,
                            activePort = port ?: state.lg.activePort,
                            errorMessage = errorMsg,
                            lastUpdatedLabel = if (status == LgConnectionStatus.CONNECTED) {
                                currentTimeLabel()
                            } else {
                                state.lg.lastUpdatedLabel
                            }
                        )
                    )
                }
                if (status == LgConnectionStatus.CONNECTED) {
                    startLgPolling()
                } else if (status == LgConnectionStatus.DISCONNECTED) {
                    stopLgPolling()
                    cancelLgAutoOffCountdown()
                }
            },
            onPaired = { clientKey, port, certFingerprint ->
                if (clientKey.isNotBlank()) {
                    prefs.lgClientKey = clientKey
                }
                prefs.lgLastWorkingPort = port
                if (!certFingerprint.isNullOrBlank()) {
                    prefs.lgCertFingerprint = certFingerprint
                }
                _uiState.update { state ->
                    state.copy(
                        lg = state.lg.copy(
                            hasSavedKey = prefs.lgClientKey.isNotBlank(),
                            activePort = port,
                            errorMessage = null
                        ),
                        feedbackBanner = "Kết nối TV LG thành công (cổng $port)!",
                        isFeedbackError = false
                    )
                }
            },
            onForegroundApp = { appId, friendlyName ->
                _uiState.update { state ->
                    state.copy(
                        lg = state.lg.copy(
                            currentAppId = appId,
                            currentAppName = friendlyName,
                            lastUpdatedLabel = currentTimeLabel()
                        )
                    )
                }
                enforceLgYoutubeBlockInForeground(appId)
            },
            onCommandResult = { ok, message ->
                _uiState.update {
                    it.copy(feedbackBanner = message, isFeedbackError = !ok)
                }
            }
        )
    )

    private val _uiState = MutableStateFlow(
        PhoneUiState(
            screen = if (prefs.isPaired) AppScreen.DASHBOARD else AppScreen.CONNECT,
            tvIp = prefs.tvIp,
            tvPort = prefs.tvPort.toString(),
            scheduleInput = prefs.lastSchedule,
            dailyLimitInput = prefs.weekdayLimitMinutes.toString(),
            weekendLimitEnabledDraft = prefs.weekendLimitEnabled,
            weekendLimitInput = prefs.weekendLimitMinutes.toString(),
            bedtimeEnabledDraft = prefs.bedtimeEnabled,
            bedtimeStartDraft = prefs.bedtimeStart,
            bedtimeEndDraft = prefs.bedtimeEnd,
            githubRepo = prefs.githubRepo,
            sonyPsk = prefs.sonyPsk,
            lg = LgTvUiState(
                ip = prefs.lgTvIp,
                portMode = prefs.lgPortMode,
                hasSavedKey = prefs.lgClientKey.isNotBlank(),
                usedMinutesToday = prefs.lgUsedMinutesToday,
                autoOffEnabled = prefs.lgAutoOffEnabled,
                bedtimeEnabled = prefs.lgBedtimeEnabled,
                blockYoutube = prefs.lgBlockYoutube,
                backgroundGuardEnabled = prefs.lgBackgroundGuardEnabled,
                isBackgroundServiceRunning = LgMonitorService.snapshot.value.isRunning
            ),
            history7Days = historyStore.getLast7Days(),
            topApps7Days = historyStore.getTopAppsLast7Days()
        )
    )
    val uiState: StateFlow<PhoneUiState> = _uiState.asStateFlow()

    init {
        observeBackgroundService()
        if (prefs.isPaired) {
            apiService = createApiOrNull(prefs.tvIp, prefs.tvPort)
            startPolling()
        }
        if (prefs.lgBackgroundGuardEnabled && prefs.lgTvIp.isNotBlank()) {
            LgMonitorService.start(appContext)
        } else if (prefs.lgTvIp.isNotBlank() && prefs.lgClientKey.isNotBlank()) {
            connectLgTv(silent = true)
        }
    }

    private fun observeBackgroundService() {
        viewModelScope.launch {
            LgMonitorService.snapshot.collect { snap ->
                if (!snap.isRunning) {
                    _uiState.update { state ->
                        state.copy(
                            lg = state.lg.copy(
                                isBackgroundServiceRunning = false,
                                backgroundGuardEnabled = prefs.lgBackgroundGuardEnabled
                            )
                        )
                    }
                    return@collect
                }
                val newBanner = if (snap.lastCommandSeq > lastObservedServiceCmdSeq) {
                    lastObservedServiceCmdSeq = snap.lastCommandSeq
                    snap.lastCommandMessage
                } else {
                    null
                }
                _uiState.update { state ->
                    state.copy(
                        lg = state.lg.copy(
                            isBackgroundServiceRunning = true,
                            backgroundGuardEnabled = prefs.lgBackgroundGuardEnabled,
                            hasSavedKey = prefs.lgClientKey.isNotBlank(),
                            connectionStatus = snap.connectionStatus,
                            activePort = snap.activePort ?: state.lg.activePort,
                            currentAppId = snap.currentAppId,
                            currentAppName = snap.currentAppName,
                            usedMinutesToday = snap.usedMinutesToday,
                            sleepTimerRemainingSeconds = snap.sleepTimerRemainingSeconds,
                            autoOffCountdownSeconds = snap.autoOffCountdownSeconds,
                            errorMessage = snap.errorMessage,
                            lastUpdatedLabel = if (snap.connectionStatus == LgConnectionStatus.CONNECTED) {
                                currentTimeLabel()
                            } else {
                                state.lg.lastUpdatedLabel
                            }
                        ),
                        feedbackBanner = newBanner ?: state.feedbackBanner,
                        isFeedbackError = if (newBanner != null) snap.lastCommandIsError else state.isFeedbackError
                    )
                }
            }
        }
    }

    fun selectTab(tab: TvTab) {
        if (tab == TvTab.STATS) {
            refreshStats()
        }
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun refreshStats() {
        _uiState.update {
            it.copy(
                history7Days = historyStore.getLast7Days(),
                topApps7Days = historyStore.getTopAppsLast7Days()
            )
        }
    }

    fun clearWatchHistory() {
        historyStore.clearAll()
        refreshStats()
        _uiState.update {
            it.copy(
                feedbackBanner = "Đã xóa lịch sử thống kê xem TV 7 ngày.",
                isFeedbackError = false
            )
        }
    }

    fun onAppResumed() {
        if (_uiState.value.screen == AppScreen.DASHBOARD) {
            startPolling()
        }
        if (!isBgServiceActive()) {
            if (lgClient.isConnected()) {
                startLgPolling()
            } else if (prefs.lgTvIp.isNotBlank() && prefs.lgClientKey.isNotBlank()) {
                connectLgTv(silent = true)
            }
        }
        refreshStats()
    }

    fun onAppPaused() {
        stopPolling()
        stopLgPolling()
    }

    // ======================== LAN Discovery ========================

    fun scanSonyTvs() {
        if (_uiState.value.isScanningSony) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(isScanningSony = true, discoveredSonyTvs = emptyList(), connectError = null)
            }
            val found = LanTvScanner.scanForTvs(TvBrand.SONY)
            _uiState.update { state ->
                val autoIp = if (found.size == 1) found.first().ip else state.tvIp
                val autoPort = if (found.size == 1) found.first().port.toString() else state.tvPort
                state.copy(
                    isScanningSony = false,
                    discoveredSonyTvs = found,
                    tvIp = autoIp,
                    tvPort = autoPort,
                    connectError = if (found.isEmpty()) {
                        "Không tìm thấy TV Sony chạy Nhắc Con TV trên Wi-Fi. Hãy kiểm tra TV đang bật và cùng mạng."
                    } else {
                        null
                    }
                )
            }
        }
    }

    fun selectDiscoveredSonyTv(tv: DiscoveredTv) {
        _uiState.update {
            it.copy(tvIp = tv.ip, tvPort = tv.port.toString(), connectError = null)
        }
    }

    fun scanLgTvs() {
        if (_uiState.value.lg.isScanningLg) return
        viewModelScope.launch {
            _uiState.update { state ->
                state.copy(lg = state.lg.copy(isScanningLg = true, discoveredLgTvs = emptyList(), errorMessage = null))
            }
            val found = LanTvScanner.scanForTvs(TvBrand.LG)
            _uiState.update { state ->
                val updatedIp = if (found.size == 1 && state.lg.ip.isBlank()) {
                    prefs.lgTvIp = found.first().ip
                    found.first().ip
                } else {
                    state.lg.ip
                }
                state.copy(
                    lg = state.lg.copy(
                        isScanningLg = false,
                        discoveredLgTvs = found,
                        ip = updatedIp,
                        errorMessage = if (found.isEmpty()) {
                            "Không tìm thấy TV LG đang bật trên Wi-Fi. Hãy bật màn hình TV LG rồi thử lại."
                        } else {
                            null
                        }
                    )
                )
            }
        }
    }

    fun selectDiscoveredLgTv(tv: DiscoveredTv) {
        onLgIpChanged(tv.ip)
        _uiState.update {
            it.copy(
                feedbackBanner = "Đã chọn ${tv.label} (${tv.ip}). Bấm Kết nối TV LG để ghép nối.",
                isFeedbackError = false
            )
        }
    }

    // ======================== Sony Pairing & Controls ========================

    fun onIpChanged(value: String) {
        _uiState.update { it.copy(tvIp = value, connectError = null) }
    }

    fun onPortChanged(value: String) {
        if (value.length <= 5 && value.all { it.isDigit() }) {
            _uiState.update { it.copy(tvPort = value, connectError = null) }
        }
    }

    fun onPairMethodChanged(method: PairMethod) {
        _uiState.update { it.copy(pairMethod = method, connectError = null) }
    }

    fun onPairCodeChanged(value: String) {
        if (value.length <= 6 && value.all { it.isDigit() }) {
            _uiState.update { it.copy(pairCode = value, connectError = null) }
        }
    }

    fun onPairPinChanged(value: String) {
        if (value.length <= 4 && value.all { it.isDigit() }) {
            _uiState.update { it.copy(pairPin = value, connectError = null) }
        }
    }

    fun onMessageChanged(value: String) {
        _uiState.update { it.copy(messageInput = value) }
    }

    fun onScheduleChanged(value: String) {
        _uiState.update { it.copy(scheduleInput = value) }
        prefs.lastSchedule = value
    }

    fun onDailyLimitInputChanged(value: String) {
        if (value.length <= 3 && value.all { it.isDigit() }) {
            _uiState.update { it.copy(dailyLimitInput = value) }
        }
    }

    fun onWeekendLimitEnabledChanged(enabled: Boolean) {
        _uiState.update { it.copy(weekendLimitEnabledDraft = enabled) }
    }

    fun onWeekendLimitInputChanged(value: String) {
        if (value.length <= 3 && value.all { it.isDigit() }) {
            _uiState.update { it.copy(weekendLimitInput = value) }
        }
    }

    fun onYoutubeLimitChanged(minutes: Int) {
        _uiState.update { it.copy(youtubeLimitDraft = minutes) }
    }

    fun onToggleBlockedApp(appKey: String) {
        _uiState.update { state ->
            val next = state.blockedAppsDraft.toMutableSet()
            if (next.contains(appKey)) next.remove(appKey) else next.add(appKey)
            state.copy(blockedAppsDraft = next)
        }
    }

    fun onReminderIntervalChanged(minutes: Int) {
        _uiState.update { it.copy(reminderIntervalDraft = minutes) }
    }

    fun onBedtimeEnabledChanged(enabled: Boolean) {
        _uiState.update { it.copy(bedtimeEnabledDraft = enabled) }
    }

    fun onBedtimeStartChanged(value: String) {
        if (value.length <= 5) {
            _uiState.update { it.copy(bedtimeStartDraft = value) }
        }
    }

    fun onBedtimeEndChanged(value: String) {
        if (value.length <= 5) {
            _uiState.update { it.copy(bedtimeEndDraft = value) }
        }
    }

    fun onGithubRepoChanged(value: String) {
        _uiState.update { it.copy(githubRepo = value) }
        prefs.githubRepo = value
    }

    fun onSonyPskChanged(value: String) {
        _uiState.update { it.copy(sonyPsk = value) }
        prefs.sonyPsk = value
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackBanner = null, isFeedbackError = false) }
    }

    fun pairWithTv() {
        val current = _uiState.value
        val ip = current.tvIp.trim()
        val port = current.tvPort.toIntOrNull()

        if (ip.isEmpty()) {
            _uiState.update { it.copy(connectError = "Vui lòng nhập địa chỉ IP của TV.") }
            return
        }
        if (port == null || port !in 1..65535) {
            _uiState.update { it.copy(connectError = "Cổng không hợp lệ (1–65535).") }
            return
        }

        val usePin = current.pairMethod == PairMethod.PIN_4
        val code = current.pairCode.trim()
        val pin = current.pairPin.trim()

        if (usePin) {
            if (pin.length != 4 || !pin.all { it.isDigit() }) {
                _uiState.update { it.copy(connectError = "Mã PIN bố mẹ phải gồm đúng 4 chữ số.") }
                return
            }
        } else {
            if (code.length != 6 || !code.all { it.isDigit() }) {
                _uiState.update { it.copy(connectError = "Mã ghép nối phải gồm đúng 6 chữ số.") }
                return
            }
        }

        val service = createApiOrNull(ip, port) ?: run {
            _uiState.update { it.copy(connectError = "Địa chỉ IP hoặc cổng không đúng định dạng.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isPairing = true, connectError = null) }
            try {
                val response = if (usePin) {
                    service.pairWithPin(PairPinRequest(pin = pin))
                } else {
                    service.pair(PairRequest(code = code))
                }
                if (response.isSuccessful) {
                    val token = response.body()?.token
                    if (!token.isNullOrBlank()) {
                        prefs.saveConnection(ip, port, token)
                        apiService = service
                        _uiState.update {
                            it.copy(
                                isPairing = false,
                                pairCode = "",
                                pairPin = "",
                                screen = AppScreen.DASHBOARD,
                                connectError = null,
                                rulesInitializedFromTv = false,
                                feedbackBanner = if (usePin) {
                                    "Kết nối TV Sony bằng mã PIN bố mẹ thành công!"
                                } else {
                                    "Ghép nối TV Sony thành công!"
                                },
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
                        401 -> if (usePin) {
                            "Mã PIN bố mẹ không đúng hoặc TV chưa thiết lập mã PIN."
                        } else {
                            "Mã ghép nối sai hoặc đã hết hạn."
                        }
                        404 -> "TV đang dùng bản cũ chưa hỗ trợ ghép bằng PIN 4 số. Hãy cập nhật Nhắc Con TV v2.0.0 hoặc dùng mã 6 số."
                        429 -> if (usePin) {
                            "Nhập sai PIN quá 5 lần. Vui lòng thử lại sau 5 phút."
                        } else {
                            "Nhập sai quá 5 lần. Vui lòng tạo mã mới trên TV."
                        }
                        else -> "Không thể ghép nối (HTTP ${response.code()})."
                    }
                    _uiState.update { it.copy(isPairing = false, connectError = errorText) }
                }
            } catch (_: IOException) {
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
        viewModelScope.launch { fetchStatusInternal() }
    }

    private suspend fun fetchStatusInternal() {
        val token = prefs.authToken
        val service = apiService ?: createApiOrNull(prefs.tvIp, prefs.tvPort)?.also { apiService = it }
        if (token.isBlank() || service == null) return

        try {
            val response = service.getStatus("Bearer $token")
            if (response.isSuccessful && response.body() != null) {
                val body = response.body()!!
                prefs.saveLastKnownSonyStatus(body.usedMinutes, body.isLocked, body.limitMinutes)
                historyStore.recordSonyUsage(
                    usedMinutesToday = body.usedMinutes,
                    currentAppName = body.currentApp,
                    deltaSeconds = if (!body.isLocked) (POLL_INTERVAL_MS / 1000L).toInt() else 0
                )
                _uiState.update { state ->
                    if (!state.rulesInitializedFromTv) {
                        prefs.weekdayLimitMinutes = body.baseLimitMinutes
                        prefs.weekendLimitEnabled = body.weekendLimitEnabled
                        prefs.weekendLimitMinutes = body.weekendLimitMinutes
                        prefs.bedtimeEnabled = body.bedtimeEnabled
                        prefs.bedtimeStart = body.bedtimeStart
                        prefs.bedtimeEnd = body.bedtimeEnd
                        state.copy(
                            status = body,
                            isConnected = true,
                            connectionWarning = null,
                            lastUpdatedLabel = currentTimeLabel(),
                            dailyLimitInput = body.baseLimitMinutes.toString(),
                            weekendLimitEnabledDraft = body.weekendLimitEnabled,
                            weekendLimitInput = body.weekendLimitMinutes.toString(),
                            youtubeLimitDraft = body.youtubeLimitMinutes,
                            blockedAppsDraft = body.blockedApps.toSet(),
                            reminderIntervalDraft = body.reminderIntervalMinutes,
                            bedtimeEnabledDraft = body.bedtimeEnabled,
                            bedtimeStartDraft = body.bedtimeStart,
                            bedtimeEndDraft = body.bedtimeEnd,
                            rulesInitializedFromTv = true
                        )
                    } else {
                        state.copy(
                            status = body,
                            isConnected = true,
                            connectionWarning = null,
                            lastUpdatedLabel = currentTimeLabel()
                        )
                    }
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
                    val updated = response.body()
                    if (updated != null) {
                        prefs.saveLastKnownSonyStatus(updated.usedMinutes, updated.isLocked, updated.limitMinutes)
                    }
                    _uiState.update {
                        it.copy(
                            isActionLoading = false,
                            status = updated ?: it.status,
                            dailyLimitInput = updated?.baseLimitMinutes?.toString() ?: it.dailyLimitInput,
                            isConnected = true,
                            connectionWarning = null,
                            feedbackBanner = "Đã thưởng thêm $minutes phút riêng cho hôm nay (tự reset về hạn mức cố định lúc 00:00).",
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

    fun setSleepTimer(minutes: Int) {
        val token = prefs.authToken
        val service = apiService ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isActionLoading = true) }
            try {
                val response = service.setTimer(
                    authHeader = "Bearer $token",
                    request = TimerRequest(minutes = minutes)
                )
                if (response.isSuccessful) {
                    val msg = if (minutes > 0) {
                        "Đã hẹn giờ khóa TV sau $minutes phút."
                    } else {
                        "Đã hủy hẹn giờ khóa TV."
                    }
                    _uiState.update {
                        it.copy(
                            isActionLoading = false,
                            status = response.body() ?: it.status,
                            feedbackBanner = msg,
                            isFeedbackError = false
                        )
                    }
                } else {
                    showError("Không thể đặt hẹn giờ (TV cần bản v1.1.0 trở lên).")
                }
            } catch (_: IOException) {
                showError("Không thể gửi hẹn giờ tới TV.")
            }
        }
    }

    fun saveRulesToTv() {
        val state = _uiState.value
        val start = state.bedtimeStartDraft.trim()
        val end = state.bedtimeEndDraft.trim()
        if (state.bedtimeEnabledDraft && (!isValidHhMm(start) || !isValidHhMm(end))) {
            showError("Giờ đi ngủ phải theo định dạng HH:mm (ví dụ 21:30 và 06:00).")
            return
        }
        val limitVal = state.dailyLimitInput.toIntOrNull()?.coerceIn(5, 720)
        val weekendVal = state.weekendLimitInput.toIntOrNull()?.coerceIn(5, 720) ?: 150

        // Always persist locally so TV LG & Background Guard use the exact same rules
        if (limitVal != null) prefs.weekdayLimitMinutes = limitVal
        prefs.weekendLimitEnabled = state.weekendLimitEnabledDraft
        prefs.weekendLimitMinutes = weekendVal
        prefs.bedtimeEnabled = state.bedtimeEnabledDraft
        if (isValidHhMm(start)) prefs.bedtimeStart = start
        if (isValidHhMm(end)) prefs.bedtimeEnd = end

        val token = prefs.authToken
        val service = apiService
        if (token.isBlank() || service == null) {
            _uiState.update {
                it.copy(
                    feedbackBanner = "Đã lưu hạn mức chung & giờ đi ngủ trên điện thoại (áp dụng cho TV LG).",
                    isFeedbackError = false
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isActionLoading = true) }
            try {
                if (limitVal != null) {
                    service.updateLimit("Bearer $token", LimitRequest(limitMinutes = limitVal))
                }
                val response = service.updateSettings(
                    authHeader = "Bearer $token",
                    request = SettingsRequest(
                        reminderIntervalMinutes = state.reminderIntervalDraft,
                        bedtimeEnabled = state.bedtimeEnabledDraft,
                        bedtimeStart = start,
                        bedtimeEnd = end,
                        weekendLimitEnabled = state.weekendLimitEnabledDraft,
                        weekendLimitMinutes = weekendVal,
                        youtubeLimitMinutes = state.youtubeLimitDraft,
                        blockedApps = state.blockedAppsDraft.sorted()
                    )
                )
                if (response.isSuccessful) {
                    val body = response.body()
                    if (body != null) {
                        prefs.saveLastKnownSonyStatus(body.usedMinutes, body.isLocked, body.limitMinutes)
                    }
                    _uiState.update {
                        it.copy(
                            isActionLoading = false,
                            status = body ?: it.status,
                            feedbackBanner = "Đã lưu hạn mức ngày học/cuối tuần, giờ ngủ & chặn ứng dụng cho cả 2 TV!",
                            isFeedbackError = false
                        )
                    }
                } else {
                    showError("Không thể lưu cài đặt lên TV Sony (HTTP ${response.code()}).")
                }
            } catch (_: IOException) {
                showError("Không thể kết nối tới TV Sony (đã lưu quy tắc cục bộ cho TV LG).")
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

    fun setSonyTvPower(turnOn: Boolean) {
        val ip = prefs.tvIp.ifBlank { _uiState.value.tvIp }.trim()
        val psk = _uiState.value.sonyPsk.trim()
        if (ip.isEmpty()) {
            showError("Chưa có địa chỉ IP TV Sony.")
            return
        }
        if (psk.isEmpty()) {
            showError("Vui lòng nhập mã PSK (Pre-Shared Key) đã cài trong Điều khiển IP của TV Sony.")
            return
        }
        val sonyApi = try {
            TvApiClient.createSonyApi(ip)
        } catch (_: IllegalArgumentException) {
            showError("Địa chỉ IP TV không hợp lệ.")
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isPowerLoading = true) }
            try {
                val response = sonyApi.setPowerStatus(
                    psk = psk,
                    request = SonyPowerRequest(params = listOf(SonyPowerParam(status = turnOn)))
                )
                if (response.isSuccessful) {
                    val apiError = response.body()?.error
                    if (apiError.isNullOrEmpty()) {
                        _uiState.update {
                            it.copy(
                                isPowerLoading = false,
                                feedbackBanner = if (turnOn) {
                                    "Đã gửi lệnh bật nguồn TV Sony."
                                } else {
                                    "Đã gửi lệnh tắt nguồn (standby) TV Sony."
                                },
                                isFeedbackError = false
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isPowerLoading = false,
                                feedbackBanner = "TV Sony từ chối lệnh nguồn. Hãy kiểm tra lại cài đặt Điều khiển IP.",
                                isFeedbackError = true
                            )
                        }
                    }
                } else {
                    val errMsg = when (response.code()) {
                        403 -> "Sai mã PSK hoặc TV chưa chọn xác thực \"Pre-Shared Key\"."
                        404 -> "TV không hỗ trợ Sony Bravia IP Control (/sony/system)."
                        else -> "TV Sony trả về lỗi HTTP ${response.code()}."
                    }
                    _uiState.update {
                        it.copy(isPowerLoading = false, feedbackBanner = errMsg, isFeedbackError = true)
                    }
                }
            } catch (_: IOException) {
                _uiState.update {
                    it.copy(
                        isPowerLoading = false,
                        feedbackBanner = "Không kết nối được Điều khiển IP tại $ip. Hãy bật IP Control trên TV Sony và kiểm tra Wi-Fi.",
                        isFeedbackError = true
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isPowerLoading = false,
                        feedbackBanner = e.localizedMessage ?: "Không thể gửi lệnh nguồn tới TV Sony.",
                        isFeedbackError = true
                    )
                }
            }
        }
    }

    fun checkForUpdates() {
        val slug = _uiState.value.githubRepo.trim().trim('/')
        val parts = slug.split("/")
        if (parts.size != 2 || parts[0].isBlank() || parts[1].isBlank()) {
            _uiState.update {
                it.copy(
                    updateState = UpdateCheckState(
                        statusMessage = "Vui lòng nhập đúng định dạng chủ/tên-repo (VD: lehuyhung/nhac-con).",
                        isError = true
                    )
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(updateState = UpdateCheckState(isChecking = true, statusMessage = "Đang kiểm tra bản mới trên GitHub…"))
            }
            try {
                val response = TvApiClient.githubUpdateApi.getLatestRelease(parts[0], parts[1])
                if (response.isSuccessful && response.body() != null) {
                    val release = response.body()!!
                    val latestTag = release.tagName.trim().removePrefix("v").removePrefix("V")
                    val current = _uiState.value.currentVersion.removePrefix("v").removePrefix("V")
                    val isNewer = compareVersions(latestTag, current) > 0
                    val url = release.htmlUrl.ifBlank { "https://github.com/$slug/releases" }

                    _uiState.update {
                        it.copy(
                            updateState = UpdateCheckState(
                                isChecking = false,
                                latestVersion = latestTag,
                                releaseNotes = release.body?.take(240)?.trim(),
                                downloadPageUrl = url,
                                hasNewerVersion = isNewer,
                                statusMessage = if (isNewer) {
                                    "Có bản mới v$latestTag! Bấm nút bên dưới để mở trang tải."
                                } else {
                                    "Bạn đang dùng phiên bản mới nhất (v$current)."
                                },
                                isError = false
                            )
                        )
                    }
                } else {
                    val fallbackUrl = "https://github.com/$slug/actions"
                    _uiState.update {
                        it.copy(
                            updateState = UpdateCheckState(
                                isChecking = false,
                                downloadPageUrl = fallbackUrl,
                                statusMessage = if (response.code() == 404) {
                                    "Chưa có Release gắn tag. Bạn có thể mở tab Actions để tải bản mới nhất."
                                } else {
                                    "Không thể kiểm tra cập nhật (HTTP ${response.code()})."
                                },
                                isError = response.code() != 404
                            )
                        )
                    }
                }
            } catch (_: IOException) {
                _uiState.update {
                    it.copy(
                        updateState = UpdateCheckState(
                            isChecking = false,
                            statusMessage = "Không có kết nối Internet để kiểm tra bản cập nhật.",
                            isError = true
                        )
                    )
                }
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
                pairPin = "",
                rulesInitializedFromTv = false,
                feedbackBanner = null,
                isFeedbackError = false
            )
        }
    }

    // ======================== LG webOS TV Controls ========================

    private fun isBgServiceActive(): Boolean = LgMonitorService.snapshot.value.isRunning

    fun onLgIpChanged(value: String) {
        val trimmed = value.trim()
        val ipChanged = trimmed != prefs.lgTvIp
        prefs.lgTvIp = trimmed
        if (ipChanged) {
            prefs.lgCertFingerprint = ""
        }
        _uiState.update { state ->
            state.copy(lg = state.lg.copy(ip = value, errorMessage = null))
        }
    }

    fun onLgPortModeChanged(mode: String) {
        prefs.lgPortMode = mode
        _uiState.update { state ->
            state.copy(lg = state.lg.copy(portMode = mode, errorMessage = null))
        }
    }

    fun onLgMessageChanged(value: String) {
        _uiState.update { state ->
            state.copy(lg = state.lg.copy(messageInput = value))
        }
    }

    fun onLgAutoOffChanged(enabled: Boolean) {
        prefs.lgAutoOffEnabled = enabled
        if (!enabled) {
            cancelLgAutoOffCountdown()
        }
        _uiState.update { state ->
            state.copy(lg = state.lg.copy(autoOffEnabled = enabled))
        }
    }

    fun onLgBedtimeChanged(enabled: Boolean) {
        prefs.lgBedtimeEnabled = enabled
        if (!enabled) {
            cancelLgAutoOffCountdown()
        }
        _uiState.update { state ->
            state.copy(lg = state.lg.copy(bedtimeEnabled = enabled))
        }
    }

    fun onLgBlockYoutubeChanged(enabled: Boolean) {
        prefs.lgBlockYoutube = enabled
        _uiState.update { state ->
            state.copy(
                lg = state.lg.copy(blockYoutube = enabled),
                feedbackBanner = if (enabled) {
                    "Đã bật khóa YouTube trên TV LG (tự chuyển về Truyền hình nếu cháu mở YouTube)."
                } else {
                    "Đã tắt khóa YouTube trên TV LG."
                },
                isFeedbackError = false
            )
        }
        if (enabled && _uiState.value.lg.currentAppId.isNotBlank()) {
            enforceLgYoutubeBlockInForeground(_uiState.value.lg.currentAppId)
        }
    }

    fun onLgBackgroundGuardChanged(enabled: Boolean) {
        val ip = _uiState.value.lg.ip.trim().ifBlank { prefs.lgTvIp }
        if (enabled && ip.isBlank()) {
            showError("Vui lòng nhập hoặc quét địa chỉ IP của TV LG trước khi bật chạy nền.")
            return
        }
        prefs.lgBackgroundGuardEnabled = enabled
        _uiState.update { state ->
            state.copy(lg = state.lg.copy(backgroundGuardEnabled = enabled))
        }
        if (enabled) {
            stopLgPolling()
            lgTimerJob?.cancel()
            lgAutoOffJob?.cancel()
            lgClient.disconnect()
            LgMonitorService.start(appContext)
            _uiState.update {
                it.copy(
                    feedbackBanner = "Đã bật giám sát TV LG chạy nền! Điện thoại sẽ tự đếm phút & tắt TV LG kể cả khi tắt màn hình.",
                    isFeedbackError = false
                )
            }
        } else {
            LgMonitorService.stop(appContext)
            _uiState.update {
                it.copy(
                    feedbackBanner = "Đã tắt chế độ giám sát chạy nền TV LG.",
                    isFeedbackError = false
                )
            }
            if (prefs.lgTvIp.isNotBlank() && prefs.lgClientKey.isNotBlank()) {
                connectLgTv(silent = true)
            }
        }
    }

    fun connectLgTv(silent: Boolean = false) {
        val ip = _uiState.value.lg.ip.trim().ifBlank { prefs.lgTvIp }
        if (ip.isBlank()) {
            if (!silent) {
                _uiState.update { state ->
                    state.copy(lg = state.lg.copy(errorMessage = "Vui lòng nhập địa chỉ IP của TV LG."))
                }
            }
            return
        }
        prefs.lgTvIp = ip
        if (isBgServiceActive()) {
            LgMonitorService.activeInstance?.connectLgNow()
                ?: LgMonitorService.start(appContext, LgMonitorService.ACTION_RECONNECT)
            return
        }
        lgClient.connect(
            rawIp = ip,
            savedClientKey = prefs.lgClientKey,
            portMode = prefs.lgPortMode,
            preferredPort = prefs.lgLastWorkingPort,
            savedCertFingerprint = prefs.lgCertFingerprint
        )
    }

    fun disconnectLgTv() {
        if (isBgServiceActive()) {
            LgMonitorService.activeInstance?.disconnectLgNow()
            return
        }
        stopLgPolling()
        cancelLgAutoOffCountdown()
        lgClient.disconnect()
    }

    fun forgetLgTv() {
        stopLgPolling()
        cancelLgAutoOffCountdown()
        setLgSleepTimer(0)
        if (isBgServiceActive()) {
            prefs.lgBackgroundGuardEnabled = false
            LgMonitorService.stop(appContext)
        }
        lgClient.disconnect()
        prefs.clearLgPairing()
        _uiState.update { state ->
            state.copy(
                lg = state.lg.copy(
                    hasSavedKey = false,
                    activePort = null,
                    backgroundGuardEnabled = false,
                    isBackgroundServiceRunning = false,
                    connectionStatus = LgConnectionStatus.DISCONNECTED,
                    currentAppId = "",
                    currentAppName = "Chưa có dữ liệu",
                    errorMessage = null
                ),
                feedbackBanner = "Đã xóa khóa ghép nối TV LG. Bạn có thể ghép nối lại bất cứ lúc nào.",
                isFeedbackError = false
            )
        }
    }

    fun refreshLgStatusNow() {
        val bg = LgMonitorService.activeInstance
        if (bg != null) {
            if (bg.isLgConnected()) bg.requestForegroundApp() else bg.connectLgNow()
            return
        }
        if (lgClient.isConnected()) {
            lgClient.requestForegroundApp()
        } else {
            connectLgTv(silent = false)
        }
    }

    fun resetLgMinutesToday() {
        prefs.lgUsedSecondsToday = 0
        historyStore.resetTodayLgMinutes()
        lgAutoOffCooldownUntilMs = 0L
        _uiState.update { state ->
            state.copy(
                lg = state.lg.copy(usedMinutesToday = 0),
                feedbackBanner = "Đã đặt lại số phút xem TV LG hôm nay về 0.",
                isFeedbackError = false
            )
        }
        refreshStats()
    }

    fun sendLgMessage() {
        val msg = _uiState.value.lg.messageInput.trim()
        if (msg.isEmpty()) {
            showError("Vui lòng nhập nội dung lời nhắn gửi lên TV LG.")
            return
        }
        val sent = LgMonitorService.activeInstance?.sendToast(msg)
            ?: if (lgClient.isConnected()) lgClient.sendToast(msg) else false
        if (sent) {
            _uiState.update { state ->
                state.copy(lg = state.lg.copy(messageInput = ""))
            }
        } else {
            showError("Chưa kết nối tới TV LG. Hãy bấm Kết nối trước.")
        }
    }

    fun switchLgToLiveTv() {
        val sent = LgMonitorService.activeInstance?.launchApp(LgWebOsClient.APP_LIVE_TV)
            ?: if (lgClient.isConnected()) lgClient.launchApp(LgWebOsClient.APP_LIVE_TV) else false
        if (!sent) {
            showError("Chưa kết nối tới TV LG để chuyển sang Truyền hình.")
        }
    }

    fun closeLgCurrentOrYoutubeApp() {
        val currentId = _uiState.value.lg.currentAppId.ifBlank { LgWebOsClient.APP_YOUTUBE }
        val bg = LgMonitorService.activeInstance
        val sent = if (bg != null) {
            bg.sendToast("Bố mẹ đang đóng ứng dụng hiện tại trên TV LG.")
            bg.closeApp(currentId)
        } else if (lgClient.isConnected()) {
            lgClient.sendToast("Bố mẹ đang đóng ứng dụng hiện tại trên TV LG.")
            lgClient.closeApp(currentId)
        } else {
            false
        }
        if (!sent) {
            showError("Chưa kết nối tới TV LG để đóng ứng dụng.")
        }
    }

    fun turnOffLgTv() {
        val bg = LgMonitorService.activeInstance
        if (bg != null) {
            if (!bg.isLgConnected()) {
                showError("Chưa kết nối tới TV LG. Hãy kiểm tra TV LG đang bật và cùng Wi-Fi.")
                return
            }
            bg.sendToast("Bố mẹ đang tắt TV từ xa. Nghỉ mắt thôi con!")
            viewModelScope.launch {
                delay(800L)
                if (!bg.turnOffLg()) {
                    showError("Không gửi được lệnh tắt TV LG.")
                }
            }
            return
        }
        if (!lgClient.isConnected()) {
            showError("Chưa kết nối tới TV LG. Hãy kiểm tra TV LG đang bật và cùng Wi-Fi.")
            return
        }
        cancelLgAutoOffCountdown()
        setLgSleepTimer(0)
        lgClient.sendToast("Bố mẹ đang tắt TV từ xa. Nghỉ mắt thôi con!")
        viewModelScope.launch {
            delay(800L)
            val sent = lgClient.turnOff()
            if (!sent) {
                showError("Không gửi được lệnh tắt TV LG.")
            }
        }
    }

    fun turnOffBothTvs() {
        val lgOnline = LgMonitorService.activeInstance?.isLgConnected() ?: lgClient.isConnected()
        val sonyPaired = prefs.isPaired && apiService != null
        val sonyHasPsk = _uiState.value.sonyPsk.isNotBlank() && prefs.tvIp.isNotBlank()

        if (!lgOnline && !sonyPaired && !sonyHasPsk) {
            showError("Chưa kết nối TV Sony hoặc TV LG nào.")
            return
        }
        if (lgOnline) {
            turnOffLgTv()
        }
        if (sonyHasPsk) {
            setSonyTvPower(false)
        } else if (sonyPaired) {
            triggerRedAlert()
        }
        _uiState.update {
            it.copy(
                feedbackBanner = "Đã gửi lệnh tắt / khóa cho cả 2 TV (Sony & LG)!",
                isFeedbackError = false
            )
        }
    }

    fun setLgSleepTimer(minutes: Int) {
        lgTimerJob?.cancel()
        lgTimerJob = null
        if (minutes <= 0) {
            prefs.lgSleepTimerEndMs = 0L
            _uiState.update { state ->
                state.copy(lg = state.lg.copy(sleepTimerRemainingSeconds = 0L))
            }
            return
        }
        val lgConnected = LgMonitorService.activeInstance?.isLgConnected() ?: lgClient.isConnected()
        if (!lgConnected) {
            showError("Hãy kết nối TV LG trước khi đặt hẹn giờ tắt.")
            return
        }
        val totalSec = minutes * 60L
        prefs.lgSleepTimerEndMs = System.currentTimeMillis() + totalSec * 1_000L
        _uiState.update { state ->
            state.copy(
                lg = state.lg.copy(sleepTimerRemainingSeconds = totalSec),
                feedbackBanner = "Đã hẹn giờ tự tắt TV LG sau $minutes phút.",
                isFeedbackError = false
            )
        }
        if (isBgServiceActive()) {
            // Background service ticks prefs.lgSleepTimerEndMs every second
            return
        }
        lgTimerJob = viewModelScope.launch {
            var remaining = totalSec
            while (isActive && remaining > 0L) {
                delay(1_000L)
                remaining--
                _uiState.update { state ->
                    state.copy(lg = state.lg.copy(sleepTimerRemainingSeconds = remaining))
                }
                if (remaining == 10L && lgClient.isConnected()) {
                    lgClient.sendToast("Hẹn giờ sắp hết! TV LG sẽ tự tắt sau 10 giây.")
                }
            }
            if (isActive && remaining == 0L) {
                prefs.lgSleepTimerEndMs = 0L
                if (lgClient.isConnected()) {
                    lgClient.turnOff()
                    _uiState.update {
                        it.copy(
                            feedbackBanner = "Hết hẹn giờ: đã gửi lệnh tắt TV LG.",
                            isFeedbackError = false
                        )
                    }
                }
            }
        }
    }

    fun cancelLgAutoOffCountdown() {
        LgMonitorService.activeInstance?.cancelAutoOffInternal()
        lgAutoOffJob?.cancel()
        lgAutoOffJob = null
        lgAutoOffCooldownUntilMs = System.currentTimeMillis() + 60_000L
        _uiState.update { state ->
            state.copy(lg = state.lg.copy(autoOffCountdownSeconds = 0))
        }
    }

    private fun enforceLgYoutubeBlockInForeground(appId: String) {
        if (isBgServiceActive()) return
        if (!prefs.lgBlockYoutube || !lgClient.isConnected()) return
        if (!appId.lowercase(Locale.US).contains("youtube")) return
        val now = System.currentTimeMillis()
        if (now < lgYoutubeCooldownUntilMs) return
        lgYoutubeCooldownUntilMs = now + 15_000L
        lgClient.sendToast("Bố mẹ đang khóa YouTube trên TV LG! Đang chuyển về Truyền hình.")
        viewModelScope.launch {
            delay(900L)
            if (lgClient.isConnected()) {
                lgClient.closeApp(appId)
                delay(300L)
                lgClient.launchApp(LgWebOsClient.APP_LIVE_TV)
            }
        }
    }

    private fun startLgPolling() {
        if (isBgServiceActive()) return
        lgPollingJob?.cancel()
        lgPollingJob = viewModelScope.launch {
            while (isActive && lgClient.isConnected()) {
                if (prefs.resetLgDayIfNeeded()) {
                    _uiState.update { it.copy(lg = it.lg.copy(usedMinutesToday = 0)) }
                }
                lgClient.requestForegroundApp()
                delay(POLL_INTERVAL_MS)
                if (!lgClient.isConnected()) break

                prefs.lgUsedSecondsToday = prefs.lgUsedSecondsToday + (POLL_INTERVAL_MS / 1000L).toInt()
                val lgMin = prefs.lgUsedMinutesToday
                historyStore.recordLgUsage(
                    lgMinutesToday = lgMin,
                    currentAppName = _uiState.value.lg.currentAppName,
                    deltaSeconds = (POLL_INTERVAL_MS / 1000L).toInt()
                )
                _uiState.update { state ->
                    state.copy(lg = state.lg.copy(usedMinutesToday = lgMin))
                }
                evaluateSharedQuotaGuard(lgMin)
            }
        }
    }

    private fun stopLgPolling() {
        lgPollingJob?.cancel()
        lgPollingJob = null
    }

    private fun evaluateSharedQuotaGuard(lgMinutesToday: Int) {
        val state = _uiState.value
        if (!lgClient.isConnected()) return
        if (lgAutoOffJob?.isActive == true) return
        if (System.currentTimeMillis() < lgAutoOffCooldownUntilMs) return

        val sonyUsed = state.status?.usedMinutes ?: prefs.getCachedSonyUsedToday()
        val sonyLocked = state.status?.isLocked ?: prefs.getCachedSonyLockedToday()
        val sharedLimit = state.status?.limitMinutes ?: prefs.effectiveSharedDailyLimit
        val combinedUsed = sonyUsed + lgMinutesToday

        val bedtimeHit = state.lg.bedtimeEnabled && prefs.isCurrentlyBedtime()
        val quotaHit = state.lg.autoOffEnabled && (sonyLocked || combinedUsed >= sharedLimit)
        if (!bedtimeHit && !quotaHit) return

        val toastText = when {
            bedtimeHit ->
                "Đã đến giờ đi ngủ (${prefs.bedtimeStart}–${prefs.bedtimeEnd})! TV LG sẽ tự tắt sau 10 giây."
            sonyLocked ->
                "TV Sony đang khóa giờ xem! TV LG sẽ tự tắt sau 10 giây. Nghỉ mắt thôi con!"
            else ->
                "Tổng thời gian xem 2 TV đã đạt $combinedUsed/$sharedLimit phút hôm nay! TV LG sẽ tự tắt sau 10 giây."
        }
        lgClient.sendToast(toastText)
        lgAutoOffJob = viewModelScope.launch {
            for (sec in 10 downTo 1) {
                _uiState.update { it.copy(lg = it.lg.copy(autoOffCountdownSeconds = sec)) }
                delay(1_000L)
            }
            _uiState.update { it.copy(lg = it.lg.copy(autoOffCountdownSeconds = 0)) }
            if (isActive && lgClient.isConnected()) {
                lgAutoOffCooldownUntilMs = System.currentTimeMillis() + 30_000L
                lgClient.turnOff()
                _uiState.update {
                    it.copy(
                        feedbackBanner = if (bedtimeHit) {
                            "Đã tự động tắt TV LG vì đã đến giờ đi ngủ."
                        } else {
                            "Đã tự động tắt TV LG vì vượt hạn mức chung / TV Sony đang khóa."
                        },
                        isFeedbackError = false
                    )
                }
            }
        }
    }

    private fun isValidHhMm(value: String): Boolean {
        val parts = value.split(":")
        if (parts.size != 2) return false
        val h = parts[0].toIntOrNull() ?: return false
        val m = parts[1].toIntOrNull() ?: return false
        return h in 0..23 && m in 0..59
    }

    private fun compareVersions(a: String, b: String): Int {
        val pa = a.split(".").map { it.toIntOrNull() ?: 0 }
        val pb = b.split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(pa.size, pb.size)
        for (i in 0 until maxLen) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    private fun showError(message: String) {
        _uiState.update {
            it.copy(isActionLoading = false, feedbackBanner = message, isFeedbackError = true)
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
        val cal = Calendar.getInstance()
        return String.format(
            Locale.US,
            "%02d:%02d:%02d",
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE),
            cal.get(Calendar.SECOND)
        )
    }

    override fun onCleared() {
        stopPolling()
        stopLgPolling()
        lgTimerJob?.cancel()
        lgAutoOffJob?.cancel()
        if (!isBgServiceActive()) {
            lgClient.disconnect()
        }
        super.onCleared()
    }

    companion object {
        private const val POLL_INTERVAL_MS = 5_000L
    }
}
