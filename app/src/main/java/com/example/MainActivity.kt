package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.ConnectedTv
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.AppScreen
import com.example.ui.ConnectScreen
import com.example.ui.DashboardScreen
import com.example.ui.LgTvScreen
import com.example.ui.MainViewModel
import com.example.ui.StatsScreen
import com.example.ui.TvTab
import com.example.ui.theme.NhacConTheme
import com.example.ui.theme.SafeGreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NhacConTheme {
                val viewModel: MainViewModel = viewModel()
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val lifecycleOwner = LocalLifecycleOwner.current

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> viewModel.onAppResumed()
                            Lifecycle.Event.ON_PAUSE -> viewModel.onAppPaused()
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    bottomBar = {
                        NavigationBar {
                            NavigationBarItem(
                                selected = uiState.selectedTab == TvTab.SONY,
                                onClick = { viewModel.selectTab(TvTab.SONY) },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (uiState.isConnected) {
                                                Badge(containerColor = SafeGreen)
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Tv,
                                            contentDescription = stringResource(R.string.tab_sony_tv)
                                        )
                                    }
                                },
                                label = { Text(stringResource(R.string.tab_sony_tv)) },
                                modifier = Modifier.testTag("nav_tab_sony")
                            )
                            NavigationBarItem(
                                selected = uiState.selectedTab == TvTab.LG,
                                onClick = { viewModel.selectTab(TvTab.LG) },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (uiState.lg.isConnected || uiState.lg.isBackgroundServiceRunning) {
                                                Badge(containerColor = SafeGreen)
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ConnectedTv,
                                            contentDescription = stringResource(R.string.tab_lg_tv)
                                        )
                                    }
                                },
                                label = { Text(stringResource(R.string.tab_lg_tv)) },
                                modifier = Modifier.testTag("nav_tab_lg")
                            )
                            NavigationBarItem(
                                selected = uiState.selectedTab == TvTab.STATS,
                                onClick = { viewModel.selectTab(TvTab.STATS) },
                                icon = {
                                    Icon(
                                        imageVector = Icons.Rounded.BarChart,
                                        contentDescription = stringResource(R.string.tab_stats)
                                    )
                                },
                                label = { Text(stringResource(R.string.tab_stats)) },
                                modifier = Modifier.testTag("nav_tab_stats")
                            )
                        }
                    }
                ) { innerPadding ->
                    Box(modifier = Modifier.padding(innerPadding)) {
                        Crossfade(
                            targetState = uiState.selectedTab,
                            label = "tv_tab_switch"
                        ) { tab ->
                            when (tab) {
                                TvTab.SONY -> {
                                    Crossfade(
                                        targetState = uiState.screen,
                                        label = "screen_switch"
                                    ) { screen ->
                                        when (screen) {
                                            AppScreen.CONNECT -> {
                                                ConnectScreen(
                                                    uiState = uiState,
                                                    onIpChanged = viewModel::onIpChanged,
                                                    onPortChanged = viewModel::onPortChanged,
                                                    onPairMethodChanged = viewModel::onPairMethodChanged,
                                                    onPairCodeChanged = viewModel::onPairCodeChanged,
                                                    onPairPinChanged = viewModel::onPairPinChanged,
                                                    onScanSonyClick = viewModel::scanSonyTvs,
                                                    onSelectDiscoveredSony = viewModel::selectDiscoveredSonyTv,
                                                    onConnectClick = viewModel::pairWithTv,
                                                    onGithubRepoChanged = viewModel::onGithubRepoChanged,
                                                    onCheckUpdateClick = viewModel::checkForUpdates
                                                )
                                            }

                                            AppScreen.DASHBOARD -> {
                                                BackHandler {
                                                    viewModel.disconnectTv()
                                                }
                                                DashboardScreen(
                                                    uiState = uiState,
                                                    onRefreshClick = viewModel::refreshStatusNow,
                                                    onDisconnectClick = viewModel::disconnectTv,
                                                    onAddMinutes = viewModel::addMinutes,
                                                    onSetTimer = viewModel::setSleepTimer,
                                                    onDailyLimitChanged = viewModel::onDailyLimitInputChanged,
                                                    onWeekendLimitEnabledChanged = viewModel::onWeekendLimitEnabledChanged,
                                                    onWeekendLimitChanged = viewModel::onWeekendLimitInputChanged,
                                                    onYoutubeLimitChanged = viewModel::onYoutubeLimitChanged,
                                                    onToggleBlockedApp = viewModel::onToggleBlockedApp,
                                                    onReminderIntervalChanged = viewModel::onReminderIntervalChanged,
                                                    onBedtimeEnabledChanged = viewModel::onBedtimeEnabledChanged,
                                                    onBedtimeStartChanged = viewModel::onBedtimeStartChanged,
                                                    onBedtimeEndChanged = viewModel::onBedtimeEndChanged,
                                                    onSaveRulesClick = viewModel::saveRulesToTv,
                                                    onMessageChanged = viewModel::onMessageChanged,
                                                    onScheduleChanged = viewModel::onScheduleChanged,
                                                    onSendMessageClick = viewModel::sendMessage,
                                                    onTriggerAlertConfirm = viewModel::triggerRedAlert,
                                                    onSonyPskChanged = viewModel::onSonyPskChanged,
                                                    onSetSonyPower = viewModel::setSonyTvPower,
                                                    onGithubRepoChanged = viewModel::onGithubRepoChanged,
                                                    onCheckUpdateClick = viewModel::checkForUpdates,
                                                    onDismissFeedback = viewModel::clearFeedback
                                                )
                                            }
                                        }
                                    }
                                }

                                TvTab.LG -> {
                                    BackHandler {
                                        viewModel.selectTab(TvTab.SONY)
                                    }
                                    LgTvScreen(
                                        uiState = uiState,
                                        onIpChanged = viewModel::onLgIpChanged,
                                        onPortModeChanged = viewModel::onLgPortModeChanged,
                                        onScanLgClick = viewModel::scanLgTvs,
                                        onSelectDiscoveredLg = viewModel::selectDiscoveredLgTv,
                                        onConnectClick = { viewModel.connectLgTv(silent = false) },
                                        onDisconnectClick = viewModel::disconnectLgTv,
                                        onForgetClick = viewModel::forgetLgTv,
                                        onRefreshClick = viewModel::refreshLgStatusNow,
                                        onResetMinutesClick = viewModel::resetLgMinutesToday,
                                        onAutoOffChanged = viewModel::onLgAutoOffChanged,
                                        onBedtimeChanged = viewModel::onLgBedtimeChanged,
                                        onBlockYoutubeChanged = viewModel::onLgBlockYoutubeChanged,
                                        onBackgroundGuardChanged = viewModel::onLgBackgroundGuardChanged,
                                        onCancelAutoOffClick = viewModel::cancelLgAutoOffCountdown,
                                        onSwitchToLiveTvClick = viewModel::switchLgToLiveTv,
                                        onCloseCurrentAppClick = viewModel::closeLgCurrentOrYoutubeApp,
                                        onMessageChanged = viewModel::onLgMessageChanged,
                                        onSendMessageClick = viewModel::sendLgMessage,
                                        onTurnOffLgClick = viewModel::turnOffLgTv,
                                        onTurnOffBothClick = viewModel::turnOffBothTvs,
                                        onSetSleepTimer = viewModel::setLgSleepTimer,
                                        onDismissFeedback = viewModel::clearFeedback
                                    )
                                }

                                TvTab.STATS -> {
                                    BackHandler {
                                        viewModel.selectTab(TvTab.SONY)
                                    }
                                    StatsScreen(
                                        uiState = uiState,
                                        onRefreshClick = viewModel::refreshStats,
                                        onClearHistoryClick = viewModel::clearWatchHistory
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
