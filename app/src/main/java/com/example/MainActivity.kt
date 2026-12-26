package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.AppScreen
import com.example.ui.ConnectScreen
import com.example.ui.DashboardScreen
import com.example.ui.MainViewModel
import com.example.ui.theme.NhacConTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NhacConTheme {
                val viewModel: MainViewModel = viewModel()
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val lifecycleOwner = LocalLifecycleOwner.current

                DisposableEffect(lifecycleOwner, uiState.screen) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (uiState.screen == AppScreen.DASHBOARD) {
                            when (event) {
                                Lifecycle.Event.ON_RESUME -> viewModel.startPolling()
                                Lifecycle.Event.ON_PAUSE -> viewModel.stopPolling()
                                else -> Unit
                            }
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    Crossfade(
                        targetState = uiState.screen,
                        modifier = Modifier.padding(innerPadding),
                        label = "screen_switch"
                    ) { screen ->
                        when (screen) {
                            AppScreen.CONNECT -> {
                                ConnectScreen(
                                    uiState = uiState,
                                    onIpChanged = viewModel::onIpChanged,
                                    onPortChanged = viewModel::onPortChanged,
                                    onPairCodeChanged = viewModel::onPairCodeChanged,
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
            }
        }
    }
}
