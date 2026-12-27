package com.nhaccon.phone.ui

import com.nhaccon.phone.data.DiscoveredTv
import com.nhaccon.phone.data.LgConnectionStatus
import com.nhaccon.phone.data.PhonePrefs

enum class TvTab {
    SONY,
    LG,
    STATS
}

enum class PairMethod {
    CODE_6,
    PIN_4
}

data class LgTvUiState(
    val ip: String = "",
    val portMode: String = PhonePrefs.PORT_MODE_AUTO,
    val activePort: Int? = null,
    val hasSavedKey: Boolean = false,
    val connectionStatus: LgConnectionStatus = LgConnectionStatus.DISCONNECTED,
    val errorMessage: String? = null,
    val currentAppId: String = "",
    val currentAppName: String = "Chưa có dữ liệu",
    val usedMinutesToday: Int = 0,
    val autoOffEnabled: Boolean = true,
    val bedtimeEnabled: Boolean = true,
    val blockYoutube: Boolean = false,
    val backgroundGuardEnabled: Boolean = false,
    val isBackgroundServiceRunning: Boolean = false,
    val autoOffCountdownSeconds: Int = 0,
    val messageInput: String = "",
    val sleepTimerRemainingSeconds: Long = 0L,
    val lastUpdatedLabel: String = "",
    val isScanningLg: Boolean = false,
    val discoveredLgTvs: List<DiscoveredTv> = emptyList()
) {
    val isConnected: Boolean
        get() = connectionStatus == LgConnectionStatus.CONNECTED
}
