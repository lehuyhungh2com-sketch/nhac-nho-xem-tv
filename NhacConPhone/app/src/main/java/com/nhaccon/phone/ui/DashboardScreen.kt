package com.nhaccon.phone.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Message
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nhaccon.phone.R
import com.nhaccon.phone.ui.theme.AlertRed
import com.nhaccon.phone.ui.theme.OnSafeGreenContainer
import com.nhaccon.phone.ui.theme.SafeGreen
import com.nhaccon.phone.ui.theme.SafeGreenContainer

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    uiState: PhoneUiState,
    onRefreshClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onAddMinutes: (Int) -> Unit,
    onSetTimer: (Int) -> Unit,
    onDailyLimitChanged: (String) -> Unit,
    onReminderIntervalChanged: (Int) -> Unit,
    onBedtimeEnabledChanged: (Boolean) -> Unit,
    onBedtimeStartChanged: (String) -> Unit,
    onBedtimeEndChanged: (String) -> Unit,
    onSaveRulesClick: () -> Unit,
    onMessageChanged: (String) -> Unit,
    onScheduleChanged: (String) -> Unit,
    onSendMessageClick: () -> Unit,
    onTriggerAlertConfirm: () -> Unit,
    onSonyPskChanged: (String) -> Unit,
    onSetSonyPower: (Boolean) -> Unit,
    onGithubRepoChanged: (String) -> Unit,
    onCheckUpdateClick: () -> Unit,
    onDismissFeedback: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showAlertConfirm by remember { mutableStateOf(false) }
    var showDisconnectConfirm by remember { mutableStateOf(false) }

    val status = uiState.status
    val usedMinutes = status?.usedMinutes ?: 0
    val limitMinutes = (status?.limitMinutes ?: 120).coerceAtLeast(1)
    val remainingMinutes = status?.remainingMinutes ?: (limitMinutes - usedMinutes).coerceAtLeast(0)
    val isLocked = status?.isLocked == true
    val rawProgress = (usedMinutes.toFloat() / limitMinutes.toFloat()).coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(durationMillis = 450),
        label = "progress"
    )
    val progressColor by animateColorAsState(
        targetValue = when {
            isLocked || rawProgress >= 1f -> MaterialTheme.colorScheme.error
            rawProgress >= 0.8f -> MaterialTheme.colorScheme.tertiary
            else -> MaterialTheme.colorScheme.primary
        },
        label = "progressColor"
    )

    val quickMessages = listOf(
        stringResource(R.string.chip_msg_1),
        stringResource(R.string.chip_msg_2),
        stringResource(R.string.chip_msg_3)
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (uiState.isConnected) SafeGreen else AlertRed)
                        )
                        Text(
                            text = "${uiState.tvIp}:${uiState.tvPort} • " +
                                if (uiState.isConnected) stringResource(R.string.status_connected)
                                else stringResource(R.string.status_offline),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onRefreshClick) {
                        Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.action_refresh))
                    }
                    TextButton(onClick = { showDisconnectConfirm = true }) {
                        Icon(
                            imageVector = Icons.Rounded.LinkOff,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.action_disconnect))
                    }
                }
            }

            AnimatedVisibility(visible = uiState.connectionWarning != null) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(20.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = uiState.connectionWarning.orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Text(
                                    text = "Kiểm tra lại IP trên TV (có thể đổi sau khi bật lại) hoặc bấm nút bên dưới để nhập mã ghép nối 6 số mới.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.9f)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = onRefreshClick,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Thử lại")
                            }
                            Button(
                                onClick = onDisconnectClick,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1.3f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LinkOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Ghép nối lại")
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = uiState.feedbackBanner != null) {
                val bg = if (uiState.isFeedbackError) MaterialTheme.colorScheme.errorContainer else SafeGreenContainer
                val fg = if (uiState.isFeedbackError) MaterialTheme.colorScheme.onErrorContainer else OnSafeGreenContainer
                Surface(
                    color = bg,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (uiState.isFeedbackError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = fg
                            )
                            Text(text = uiState.feedbackBanner.orEmpty(), color = fg, style = MaterialTheme.typography.bodyMedium)
                        }
                        TextButton(onClick = onDismissFeedback) {
                            Text("Đóng", color = fg)
                        }
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = if (isLocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            shape = RoundedCornerShape(50)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (isLocked) Icons.Rounded.Lock else Icons.Rounded.Tv,
                                    contentDescription = null,
                                    tint = if (isLocked) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (isLocked) stringResource(R.string.status_locked) else stringResource(R.string.status_active),
                                    color = if (isLocked) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.label_usage_percent, (rawProgress * 100).toInt()),
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            color = progressColor
                        )
                    }

                    if (status == null) {
                        Text(
                            text = stringResource(R.string.status_waiting_first),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            text = stringResource(
                                R.string.status_summary,
                                usedMinutes,
                                formatLimitHours(limitMinutes),
                                remainingMinutes
                            ),
                            style = MaterialTheme.typography.headlineSmall
                        )
                        if (status.bonusMinutes > 0) {
                            Surface(
                                color = SafeGreenContainer,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.status_bonus_breakdown,
                                        status.baseLimitMinutes,
                                        status.bonusMinutes
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = OnSafeGreenContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    LinearProgressIndicator(
                        progress = { animatedProgress },
                        color = progressColor,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .clip(RoundedCornerShape(50))
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val currentApp = status?.currentApp?.takeIf { it.isNotBlank() } ?: "Màn hình chính"
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .padding(end = 8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.status_watching_app, currentApp),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = if (uiState.lastUpdatedLabel.isNotBlank()) "Lúc ${uiState.lastUpdatedLabel}" else stringResource(R.string.label_last_update),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(stringResource(R.string.section_quick_extend), style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = stringResource(R.string.quick_extend_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExtendButton(stringResource(R.string.ext_15), !uiState.isActionLoading, { onAddMinutes(15) }, Modifier.weight(1f))
                        ExtendButton(stringResource(R.string.ext_30), !uiState.isActionLoading, { onAddMinutes(30) }, Modifier.weight(1f))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExtendButton(stringResource(R.string.ext_45), !uiState.isActionLoading, { onAddMinutes(45) }, Modifier.weight(1f))
                        ExtendButton(stringResource(R.string.ext_60), !uiState.isActionLoading, { onAddMinutes(60) }, Modifier.weight(1f))
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Message, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Text(stringResource(R.string.section_message), style = MaterialTheme.typography.titleMedium)
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        quickMessages.forEach { text ->
                            SuggestionChip(
                                onClick = { onMessageChanged(text) },
                                label = { Text(text) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = uiState.messageInput,
                        onValueChange = onMessageChanged,
                        label = { Text(stringResource(R.string.label_message)) },
                        placeholder = { Text(stringResource(R.string.placeholder_message)) },
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = uiState.scheduleInput,
                        onValueChange = onScheduleChanged,
                        label = { Text(stringResource(R.string.label_schedule)) },
                        placeholder = { Text(stringResource(R.string.placeholder_schedule)) },
                        leadingIcon = { Icon(Icons.Rounded.CalendarMonth, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = onSendMessageClick,
                        enabled = !uiState.isActionLoading,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.action_send_message))
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.section_emergency),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = stringResource(R.string.red_alert_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Button(
                        onClick = { showAlertConfirm = true },
                        enabled = !uiState.isActionLoading,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                    ) {
                        Icon(Icons.Rounded.Warning, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_red_alert),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            SleepTimerCard(
                timerRemainingSeconds = status?.timerRemainingSeconds ?: 0L,
                isLoading = uiState.isActionLoading,
                onSetTimer = onSetTimer
            )

            SonyPowerControlCard(
                sonyPsk = uiState.sonyPsk,
                isLoading = uiState.isPowerLoading,
                onSonyPskChanged = onSonyPskChanged,
                onSetPower = onSetSonyPower
            )

            RulesSettingsCard(
                dailyLimitInput = uiState.dailyLimitInput,
                reminderInterval = uiState.reminderIntervalDraft,
                bedtimeEnabled = uiState.bedtimeEnabledDraft,
                bedtimeStart = uiState.bedtimeStartDraft,
                bedtimeEnd = uiState.bedtimeEndDraft,
                isLoading = uiState.isActionLoading,
                onDailyLimitChanged = onDailyLimitChanged,
                onReminderIntervalChanged = onReminderIntervalChanged,
                onBedtimeEnabledChanged = onBedtimeEnabledChanged,
                onBedtimeStartChanged = onBedtimeStartChanged,
                onBedtimeEndChanged = onBedtimeEndChanged,
                onSaveClick = onSaveRulesClick
            )

            UpdateCheckerCard(
                currentVersion = uiState.currentVersion,
                githubRepo = uiState.githubRepo,
                updateState = uiState.updateState,
                onGithubRepoChanged = onGithubRepoChanged,
                onCheckUpdateClick = onCheckUpdateClick
            )

            CopyrightFooter()

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showAlertConfirm) {
        AlertDialog(
            onDismissRequest = { showAlertConfirm = false },
            icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(stringResource(R.string.dialog_alert_title)) },
            text = { Text(stringResource(R.string.dialog_alert_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        showAlertConfirm = false
                        onTriggerAlertConfirm()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.dialog_alert_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAlertConfirm = false }) {
                    Text(stringResource(R.string.dialog_alert_cancel))
                }
            }
        )
    }

    if (showDisconnectConfirm) {
        AlertDialog(
            onDismissRequest = { showDisconnectConfirm = false },
            icon = { Icon(Icons.Rounded.LinkOff, contentDescription = null) },
            title = { Text(stringResource(R.string.dialog_disconnect_title)) },
            text = { Text(stringResource(R.string.dialog_disconnect_body)) },
            confirmButton = {
                Button(onClick = {
                    showDisconnectConfirm = false
                    onDisconnectClick()
                }) {
                    Text(stringResource(R.string.dialog_disconnect_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisconnectConfirm = false }) {
                    Text(stringResource(R.string.dialog_alert_cancel))
                }
            }
        )
    }
}

@Composable
private fun ExtendButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.height(50.dp)
    ) {
        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(label)
    }
}

private fun formatLimitHours(limitMinutes: Int): String {
    val h = limitMinutes / 60
    val m = limitMinutes % 60
    return when {
        h == 0 -> "$m phút"
        m == 0 -> "$h giờ"
        else -> "$h giờ $m phút"
    }
}
