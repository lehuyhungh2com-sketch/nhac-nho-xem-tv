package com.nhaccon.phone.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.nhaccon.phone.MainActivity
import com.nhaccon.phone.R
import com.nhaccon.phone.data.LgClientCallbacks
import com.nhaccon.phone.data.LgConnectionStatus
import com.nhaccon.phone.data.LgWebOsClient
import com.nhaccon.phone.data.PhonePrefs
import com.nhaccon.phone.data.TvApiClient
import com.nhaccon.phone.data.WatchHistoryStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

data class LgBgMonitorSnapshot(
    val isRunning: Boolean = false,
    val connectionStatus: LgConnectionStatus = LgConnectionStatus.DISCONNECTED,
    val activePort: Int? = null,
    val currentAppId: String = "",
    val currentAppName: String = "Chưa có dữ liệu",
    val usedMinutesToday: Int = 0,
    val sleepTimerRemainingSeconds: Long = 0L,
    val autoOffCountdownSeconds: Int = 0,
    val errorMessage: String? = null,
    val lastCommandMessage: String? = null,
    val lastCommandIsError: Boolean = false,
    val lastCommandSeq: Long = 0L
)

class LgMonitorService : Service() {
    private lateinit var prefs: PhonePrefs
    private lateinit var historyStore: WatchHistoryStore
    private lateinit var lgClient: LgWebOsClient

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null
    private var autoOffJob: Job? = null
    private var autoOffCooldownUntilMs: Long = 0L
    private var youtubeBlockCooldownUntilMs: Long = 0L
    private var lastReconnectAttemptMs: Long = 0L

    override fun onCreate() {
        super.onCreate()
        prefs = PhonePrefs(this)
        historyStore = WatchHistoryStore(this)
        activeInstance = this

        lgClient = LgWebOsClient(
            LgClientCallbacks(
                onStatusChanged = { status, port, errorMsg ->
                    _snapshot.update { state ->
                        state.copy(
                            connectionStatus = status,
                            activePort = port ?: state.activePort,
                            errorMessage = errorMsg
                        )
                    }
                    if (status == LgConnectionStatus.DISCONNECTED) {
                        cancelAutoOffInternal()
                    }
                    updateNotification()
                },
                onPaired = { clientKey, port, certFp ->
                    if (clientKey.isNotBlank()) prefs.lgClientKey = clientKey
                    prefs.lgLastWorkingPort = port
                    if (!certFp.isNullOrBlank()) prefs.lgCertFingerprint = certFp
                    _snapshot.update {
                        it.copy(
                            activePort = port,
                            errorMessage = null,
                            lastCommandMessage = "Kết nối TV LG thành công (cổng $port)!",
                            lastCommandIsError = false,
                            lastCommandSeq = it.lastCommandSeq + 1
                        )
                    }
                    updateNotification()
                },
                onForegroundApp = { appId, friendlyName ->
                    _snapshot.update {
                        it.copy(currentAppId = appId, currentAppName = friendlyName)
                    }
                    enforceYoutubeBlockIfNeeded(appId)
                    updateNotification()
                },
                onCommandResult = { ok, message ->
                    _snapshot.update {
                        it.copy(
                            lastCommandMessage = message,
                            lastCommandIsError = !ok,
                            lastCommandSeq = it.lastCommandSeq + 1
                        )
                    }
                }
            )
        )

        createNotificationChannel()
        startInForeground()
        _snapshot.update {
            it.copy(
                isRunning = true,
                usedMinutesToday = prefs.lgUsedMinutesToday,
                sleepTimerRemainingSeconds = computeSleepRemainingSec()
            )
        }
        connectLgNow()
        startMonitorLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                prefs.lgBackgroundGuardEnabled = false
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RECONNECT -> {
                connectLgNow()
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        activeInstance = null
        monitorJob?.cancel()
        autoOffJob?.cancel()
        lgClient.disconnect()
        _snapshot.update {
            it.copy(
                isRunning = false,
                connectionStatus = LgConnectionStatus.DISCONNECTED,
                autoOffCountdownSeconds = 0
            )
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startInForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    fun connectLgNow() {
        val ip = prefs.lgTvIp.trim()
        if (ip.isBlank()) return
        lastReconnectAttemptMs = System.currentTimeMillis()
        lgClient.connect(
            rawIp = ip,
            savedClientKey = prefs.lgClientKey,
            portMode = prefs.lgPortMode,
            preferredPort = prefs.lgLastWorkingPort,
            savedCertFingerprint = prefs.lgCertFingerprint
        )
    }

    fun disconnectLgNow() {
        cancelAutoOffInternal()
        lgClient.disconnect()
    }

    fun isLgConnected(): Boolean = lgClient.isConnected()

    fun requestForegroundApp() {
        lgClient.requestForegroundApp()
    }

    fun sendToast(message: String): Boolean = lgClient.sendToast(message)

    fun turnOffLg(): Boolean {
        cancelAutoOffInternal()
        prefs.lgSleepTimerEndMs = 0L
        _snapshot.update { it.copy(sleepTimerRemainingSeconds = 0L) }
        return lgClient.turnOff()
    }

    fun launchApp(appId: String): Boolean = lgClient.launchApp(appId)

    fun closeApp(appId: String): Boolean = lgClient.closeApp(appId)

    fun cancelAutoOffInternal() {
        autoOffJob?.cancel()
        autoOffJob = null
        autoOffCooldownUntilMs = System.currentTimeMillis() + 60_000L
        _snapshot.update { it.copy(autoOffCountdownSeconds = 0) }
    }

    private fun startMonitorLoop() {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            var tickSec = 0
            while (isActive) {
                delay(1_000L)
                tickSec++

                if (prefs.resetLgDayIfNeeded()) {
                    _snapshot.update { it.copy(usedMinutesToday = 0) }
                }

                // 1) Sleep timer tick (every second)
                val sleepRem = computeSleepRemainingSec()
                if (sleepRem != _snapshot.value.sleepTimerRemainingSeconds) {
                    _snapshot.update { it.copy(sleepTimerRemainingSeconds = sleepRem) }
                }
                if (prefs.lgSleepTimerEndMs > 0L) {
                    if (sleepRem == 10L && lgClient.isConnected()) {
                        lgClient.sendToast("Hẹn giờ sắp hết! TV LG sẽ tự tắt sau 10 giây.")
                    } else if (sleepRem == 0L) {
                        prefs.lgSleepTimerEndMs = 0L
                        if (lgClient.isConnected()) {
                            lgClient.turnOff()
                        }
                    }
                }

                // 2) Every 5s poll LG + accumulate minutes + check rules
                if (tickSec % 5 == 0) {
                    if (lgClient.isConnected()) {
                        lgClient.requestForegroundApp()
                        prefs.lgUsedSecondsToday = prefs.lgUsedSecondsToday + 5
                        val lgMin = prefs.lgUsedMinutesToday
                        historyStore.recordLgUsage(lgMin, _snapshot.value.currentAppName, 5)
                        _snapshot.update { it.copy(usedMinutesToday = lgMin) }
                        evaluateBackgroundGuards(lgMin)
                    } else {
                        val now = System.currentTimeMillis()
                        if (prefs.lgTvIp.isNotBlank() &&
                            prefs.lgClientKey.isNotBlank() &&
                            _snapshot.value.connectionStatus == LgConnectionStatus.DISCONNECTED &&
                            now - lastReconnectAttemptMs >= 15_000L
                        ) {
                            connectLgNow()
                        }
                    }
                }

                // 3) Every 15s refresh Sony TV status in background for accurate shared quota
                if (tickSec % 15 == 0) {
                    pollSonyStatusInBackground()
                    updateNotification()
                }
            }
        }
    }

    private suspend fun pollSonyStatusInBackground() {
        if (!prefs.isPaired) return
        try {
            val api = TvApiClient.create(prefs.tvIp, prefs.tvPort)
            val resp = api.getStatus("Bearer ${prefs.authToken}")
            if (resp.isSuccessful) {
                val body = resp.body() ?: return
                prefs.saveLastKnownSonyStatus(
                    usedMinutes = body.usedMinutes,
                    isLocked = body.isLocked,
                    effectiveLimit = body.limitMinutes
                )
                historyStore.recordSonyUsage(body.usedMinutes, body.currentApp, 0)
            }
        } catch (_: Exception) {
        }
    }

    private fun enforceYoutubeBlockIfNeeded(appId: String) {
        if (!prefs.lgBlockYoutube || !lgClient.isConnected()) return
        val lower = appId.lowercase(Locale.US)
        if (!lower.contains("youtube")) return
        val now = System.currentTimeMillis()
        if (now < youtubeBlockCooldownUntilMs) return
        youtubeBlockCooldownUntilMs = now + 15_000L
        lgClient.sendToast("Bố mẹ đang khóa YouTube trên TV LG! Đang chuyển về Truyền hình.")
        serviceScope.launch {
            delay(900L)
            if (lgClient.isConnected()) {
                lgClient.closeApp(appId)
                delay(300L)
                lgClient.launchApp(LgWebOsClient.APP_LIVE_TV)
            }
        }
    }

    private fun evaluateBackgroundGuards(lgMinutesToday: Int) {
        if (!lgClient.isConnected()) return
        if (autoOffJob?.isActive == true) return
        if (System.currentTimeMillis() < autoOffCooldownUntilMs) return

        val sonyUsed = prefs.getCachedSonyUsedToday()
        val sonyLocked = prefs.getCachedSonyLockedToday()
        val sharedLimit = prefs.getCachedSonyLimitToday().coerceAtLeast(5)
        val combinedUsed = sonyUsed + lgMinutesToday

        val bedtimeHit = prefs.lgBedtimeEnabled && prefs.isCurrentlyBedtime()
        val quotaHit = prefs.lgAutoOffEnabled && (sonyLocked || combinedUsed >= sharedLimit)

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

        autoOffJob = serviceScope.launch {
            for (sec in 10 downTo 1) {
                _snapshot.update { it.copy(autoOffCountdownSeconds = sec) }
                delay(1_000L)
            }
            _snapshot.update { it.copy(autoOffCountdownSeconds = 0) }
            if (isActive && lgClient.isConnected()) {
                autoOffCooldownUntilMs = System.currentTimeMillis() + 30_000L
                lgClient.turnOff()
                _snapshot.update {
                    it.copy(
                        lastCommandMessage = if (bedtimeHit) {
                            "Đã tự tắt TV LG do đã đến giờ đi ngủ."
                        } else {
                            "Đã tự tắt TV LG do hết hạn mức chung 2 TV."
                        },
                        lastCommandIsError = false,
                        lastCommandSeq = it.lastCommandSeq + 1
                    )
                }
            }
        }
    }

    private fun computeSleepRemainingSec(): Long {
        val end = prefs.lgSleepTimerEndMs
        if (end <= 0L) return 0L
        return ((end - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Giám sát TV LG chạy nền",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Giữ kết nối Wi-Fi để đếm phút và tự tắt TV LG khi hết hạn mức hoặc giờ đi ngủ"
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, LgMonitorService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val snap = _snapshot.value
        val sonyUsed = prefs.getCachedSonyUsedToday()
        val limit = prefs.getCachedSonyLimitToday()
        val combined = sonyUsed + snap.usedMinutesToday
        val statusLine = when (snap.connectionStatus) {
            LgConnectionStatus.CONNECTED ->
                "Tổng 2 TV: $combined/$limit phút • LG: ${snap.currentAppName}"
            LgConnectionStatus.WAITING_ACCEPT ->
                "Đang chờ bấm Chấp nhận trên TV LG…"
            LgConnectionStatus.CONNECTING ->
                "Đang kết nối tới TV LG (${prefs.lgTvIp})…"
            LgConnectionStatus.DISCONNECTED ->
                "Đang chờ TV LG bật • Tổng 2 TV: $combined/$limit phút"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notify_tv)
            .setContentTitle("Nhắc Con đang bảo vệ TV LG")
            .setContentText(statusLine)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(0, "Dừng", stopIntent)
            .build()
    }

    private fun updateNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    companion object {
        private const val CHANNEL_ID = "nhac_con_lg_guard"
        private const val NOTIFICATION_ID = 2002
        const val ACTION_STOP = "com.nhaccon.phone.service.ACTION_STOP_LG_GUARD"
        const val ACTION_RECONNECT = "com.nhaccon.phone.service.ACTION_RECONNECT_LG"

        @Volatile
        var activeInstance: LgMonitorService? = null
            private set

        private val _snapshot = MutableStateFlow(LgBgMonitorSnapshot())
        val snapshot: StateFlow<LgBgMonitorSnapshot> = _snapshot.asStateFlow()

        fun start(context: Context, action: String? = null) {
            val intent = Intent(context, LgMonitorService::class.java).apply {
                this.action = action
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, LgMonitorService::class.java))
        }
    }
}
