package com.nhaccon.tv.service

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.nhaccon.tv.R
import com.nhaccon.tv.data.PrefsManager
import com.nhaccon.tv.overlay.OverlayController
import com.nhaccon.tv.server.LocalServer
import com.nhaccon.tv.ui.MainActivity
import com.nhaccon.tv.util.UsageStatsHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class MonitorSnapshot(
    val usedMinutes: Int = 0,
    val limitMinutes: Int = PrefsManager.DEFAULT_LIMIT_MINUTES,
    val baseLimitMinutes: Int = PrefsManager.DEFAULT_LIMIT_MINUTES,
    val bonusMinutes: Int = 0,
    val remainingMinutes: Int = PrefsManager.DEFAULT_LIMIT_MINUTES,
    val isLocked: Boolean = false,
    val currentApp: String = "Nhắc Con TV",
    val scheduleText: String = "",
    val pairCode: String = "------",
    val pairRemainingSeconds: Long = 300L,
    val reminderIntervalMinutes: Int = PrefsManager.DEFAULT_REMINDER_INTERVAL,
    val bedtimeEnabled: Boolean = false,
    val bedtimeStart: String = PrefsManager.DEFAULT_BEDTIME_START,
    val bedtimeEnd: String = PrefsManager.DEFAULT_BEDTIME_END,
    val timerRemainingSeconds: Long = 0L
)

class MonitorService : Service() {
    private lateinit var prefs: PrefsManager
    private lateinit var overlayController: OverlayController
    private lateinit var powerManager: PowerManager
    private lateinit var keyguardManager: KeyguardManager
    private var localServer: LocalServer? = null

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tickJob: Job? = null
    private var isDreaming: Boolean = false
    private var bedtimeUnlockedTodayKey: Boolean = false
    private var appBlockCooldownUntilMs: Long = 0L

    private val dreamReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_DREAMING_STARTED -> isDreaming = true
                Intent.ACTION_DREAMING_STOPPED -> isDreaming = false
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = PrefsManager(this)
        prefs.resetIfNewDay()
        powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager

        overlayController = OverlayController(
            context = this,
            prefs = prefs,
            onUnlocked = {
                if (prefs.isCurrentlyBedtime()) {
                    bedtimeUnlockedTodayKey = true
                }
                if (prefs.usedMinutes >= prefs.limitMinutes) {
                    prefs.bonusMinutes = prefs.bonusMinutes + 15
                }
                pushSnapshot()
                updateNotification()
            }
        )

        val dreamFilter = IntentFilter().apply {
            addAction(Intent.ACTION_DREAMING_STARTED)
            addAction(Intent.ACTION_DREAMING_STOPPED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(dreamReceiver, dreamFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(dreamReceiver, dreamFilter)
        }

        createNotificationChannel()
        startInForeground()
        startHttpServer()
        startCountingLoop()
        pushSnapshot()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (localServer == null || localServer?.isAlive != true) {
            startHttpServer()
        }
        when (intent?.action) {
            ACTION_REFRESH_PAIR -> {
                prefs.generateNewPairingCode()
                pushSnapshot()
            }
            ACTION_UPDATE_SCHEDULE -> pushSnapshot()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        tickJob?.cancel()
        localServer?.stop()
        overlayController.dismissAll()
        try {
            unregisterReceiver(dreamReceiver)
        } catch (_: Exception) {
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startInForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startHttpServer() {
        try {
            localServer?.stop()
            localServer = LocalServer(
                port = LocalServer.DEFAULT_PORT,
                prefs = prefs,
                currentAppProvider = { UsageStatsHelper.getCurrentForegroundAppLabel(this) },
                onShowMessage = { message, schedule ->
                    overlayController.showReminder(
                        message = message,
                        usedMinutes = prefs.usedMinutes,
                        limitMinutes = prefs.limitMinutes,
                        scheduleText = schedule
                    )
                    pushSnapshot()
                },
                onTriggerAlert = { reason ->
                    sendTvToHomeScreen()
                    overlayController.showRedAlert(reason)
                    pushSnapshot()
                    updateNotification()
                },
                onLimitUpdated = {
                    if (!prefs.isLocked) {
                        overlayController.dismissRedAlert()
                    }
                    pushSnapshot()
                    updateNotification()
                },
                onSettingsUpdated = {
                    if (!prefs.isCurrentlyBedtime()) {
                        bedtimeUnlockedTodayKey = false
                    }
                    if (!prefs.isLocked) {
                        overlayController.dismissRedAlert()
                    }
                    pushSnapshot()
                    updateNotification()
                }
            ).also { it.start() }
        } catch (_: Exception) {
        }
    }

    private fun sendTvToHomeScreen() {
        try {
            val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            startActivity(homeIntent)
        } catch (_: Exception) {
        }
    }

    private fun startCountingLoop() {
        tickJob?.cancel()
        tickJob = serviceScope.launch {
            var secondsSinceNotify = 0
            while (isActive) {
                delay(1_000L)

                if (prefs.resetIfNewDay()) {
                    bedtimeUnlockedTodayKey = false
                    overlayController.dismissRedAlert()
                }

                // Reset bedtime manual unlock flag once outside bedtime window
                if (!prefs.isCurrentlyBedtime()) {
                    bedtimeUnlockedTodayKey = false
                }

                val isScreenOn = powerManager.isInteractive
                val isKeyguardLocked = keyguardManager.isKeyguardLocked

                // Check countdown sleep timer expiration
                val timerEnd = prefs.timerEndEpochMs
                if (timerEnd > 0L && System.currentTimeMillis() >= timerEnd) {
                    prefs.timerEndEpochMs = 0L
                    if (!prefs.isLocked) {
                        prefs.isLocked = true
                        sendTvToHomeScreen()
                        overlayController.showRedAlert(getString(R.string.red_alert_timer))
                    }
                }

                // Check bedtime window auto-lock
                if (isScreenOn && prefs.isCurrentlyBedtime() && !prefs.isLocked && !bedtimeUnlockedTodayKey) {
                    prefs.isLocked = true
                    sendTvToHomeScreen()
                    overlayController.showRedAlert(getString(R.string.red_alert_bedtime))
                }

                val shouldCount = isScreenOn && !isKeyguardLocked && !isDreaming && !prefs.isLocked
                if (shouldCount) {
                    prefs.usedSeconds = prefs.usedSeconds + 1
                    val fg = UsageStatsHelper.getCurrentForegroundApp(this@MonitorService)
                    val isYoutube = UsageStatsHelper.isYouTubePackage(fg.packageName)
                    if (isYoutube) {
                        prefs.youtubeUsedSeconds = prefs.youtubeUsedSeconds + 1
                    }

                    val nowMs = System.currentTimeMillis()
                    val blockedName = UsageStatsHelper.matchesBlockedAppKey(fg.packageName, prefs.blockedApps)
                    if (blockedName != null && nowMs >= appBlockCooldownUntilMs) {
                        appBlockCooldownUntilMs = nowMs + 16_000L
                        sendTvToHomeScreen()
                        overlayController.showReminder(
                            message = "Bố mẹ đang khóa ứng dụng $blockedName trên TV. Hãy chọn chương trình khác nhé!",
                            usedMinutes = prefs.usedMinutes,
                            limitMinutes = prefs.limitMinutes,
                            scheduleText = prefs.scheduleText.takeIf { it.isNotBlank() }
                        )
                    } else if (isYoutube &&
                        prefs.youtubeLimitMinutes > 0 &&
                        prefs.youtubeUsedMinutes >= prefs.youtubeLimitMinutes &&
                        nowMs >= appBlockCooldownUntilMs
                    ) {
                        appBlockCooldownUntilMs = nowMs + 16_000L
                        sendTvToHomeScreen()
                        overlayController.showReminder(
                            message = "Con đã xem hết ${prefs.youtubeLimitMinutes} phút YouTube hôm nay! Chuyển sang kênh khác hoặc nghỉ mắt nhé!",
                            usedMinutes = prefs.usedMinutes,
                            limitMinutes = prefs.limitMinutes,
                            scheduleText = prefs.scheduleText.takeIf { it.isNotBlank() }
                        )
                    }

                    val usedMin = prefs.usedMinutes
                    val limitMin = prefs.limitMinutes
                    val interval = prefs.reminderIntervalMinutes.coerceAtLeast(5)

                    if (usedMin > 0 && usedMin < limitMin && usedMin % interval == 0) {
                        val lastMilestone = prefs.lastReminderMilestone
                        if (usedMin > lastMilestone) {
                            prefs.lastReminderMilestone = usedMin
                            overlayController.showReminder(
                                message = "Con đã xem TV được $usedMin phút rồi. Nghỉ mắt một chút nhé!",
                                usedMinutes = usedMin,
                                limitMinutes = limitMin,
                                scheduleText = prefs.scheduleText.takeIf { it.isNotBlank() }
                            )
                        }
                    }

                    if (usedMin >= limitMin && !prefs.isLocked) {
                        prefs.isLocked = true
                        sendTvToHomeScreen()
                        overlayController.showRedAlert()
                    }
                }

                secondsSinceNotify++
                if (secondsSinceNotify >= 15) {
                    secondsSinceNotify = 0
                    updateNotification()
                }
                pushSnapshot()
            }
        }
    }

    private fun pushSnapshot() {
        val currentApp = UsageStatsHelper.getCurrentForegroundAppLabel(this)
        _snapshot.value = MonitorSnapshot(
            usedMinutes = prefs.usedMinutes,
            limitMinutes = prefs.limitMinutes,
            baseLimitMinutes = prefs.baseLimitMinutes,
            bonusMinutes = prefs.bonusMinutes,
            remainingMinutes = prefs.remainingMinutes,
            isLocked = prefs.isLocked,
            currentApp = currentApp,
            scheduleText = prefs.scheduleText,
            pairCode = prefs.getCurrentPairingCode(),
            pairRemainingSeconds = prefs.getPairingRemainingSeconds(),
            reminderIntervalMinutes = prefs.reminderIntervalMinutes,
            bedtimeEnabled = prefs.bedtimeEnabled,
            bedtimeStart = prefs.bedtimeStart,
            bedtimeEnd = prefs.bedtimeEnd,
            timerRemainingSeconds = prefs.getTimerRemainingSeconds()
        )
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notif_channel_desc)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tv_notify)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(getString(R.string.notif_text, prefs.usedMinutes, prefs.limitMinutes))
            .setOngoing(true)
            .setContentIntent(openIntent)
            .build()
    }

    private fun updateNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    companion object {
        private const val CHANNEL_ID = "nhac_con_tv_monitor"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_REFRESH_PAIR = "com.nhaccon.tv.ACTION_REFRESH_PAIR"
        const val ACTION_UPDATE_SCHEDULE = "com.nhaccon.tv.ACTION_UPDATE_SCHEDULE"

        private val _snapshot = MutableStateFlow(MonitorSnapshot())
        val snapshot: StateFlow<MonitorSnapshot> = _snapshot.asStateFlow()

        fun start(context: Context, action: String? = null) {
            val intent = Intent(context, MonitorService::class.java).apply {
                this.action = action
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
