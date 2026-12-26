package com.example.ui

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.LgConnectionStatus
import com.example.data.PhonePrefs
import com.example.ui.theme.AlertRed
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.OnSafeGreenContainer
import com.example.ui.theme.SafeGreen
import com.example.ui.theme.SafeGreenContainer
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LgTvScreen(
    uiState: PhoneUiState,
    onIpChanged: (String) -> Unit,
    onPortModeChanged: (String) -> Unit,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onForgetClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onResetMinutesClick: () -> Unit,
    onAutoOffChanged: (Boolean) -> Unit,
    onCancelAutoOffClick: () -> Unit,
    onMessageChanged: (String) -> Unit,
    onSendMessageClick: () -> Unit,
    onTurnOffLgClick: () -> Unit,
    onTurnOffBothClick: () -> Unit,
    onSetSleepTimer: (Int) -> Unit,
    onDismissFeedback: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showTurnOffConfirm by remember { mutableStateOf(false) }
    var showTurnOffBothConfirm by remember { mutableStateOf(false) }
    var showForgetConfirm by remember { mutableStateOf(false) }
    var showResetMinutesConfirm by remember { mutableStateOf(false) }

    val lg = uiState.lg
    val sonyUsed = uiState.status?.usedMinutes ?: 0
    val sharedLimit = (uiState.status?.limitMinutes
        ?: uiState.dailyLimitInput.toIntOrNull()
        ?: 120).coerceAtLeast(1)
    val combinedUsed = sonyUsed + lg.usedMinutesToday
    val combinedRemaining = (sharedLimit - combinedUsed).coerceAtLeast(0)
    val rawProgress = (combinedUsed.toFloat() / sharedLimit.toFloat()).coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(durationMillis = 450),
        label = "combined_progress"
    )
    val progressColor by animateColorAsState(
        targetValue = when {
            rawProgress >= 1f || uiState.status?.isLocked == true -> MaterialTheme.colorScheme.error
            rawProgress >= 0.8f -> MaterialTheme.colorScheme.tertiary
            else -> MaterialTheme.colorScheme.primary
        },
        label = "combined_progress_color"
    )

    val statusDotColor = when (lg.connectionStatus) {
        LgConnectionStatus.CONNECTED -> SafeGreen
        LgConnectionStatus.CONNECTING, LgConnectionStatus.WAITING_ACCEPT -> MaterialTheme.colorScheme.tertiary
        LgConnectionStatus.DISCONNECTED -> AlertRed
    }
    val statusText = when (lg.connectionStatus) {
        LgConnectionStatus.CONNECTED ->
            "Đã kết nối${lg.activePort?.let { " (:$it)" } ?: ""}"
        LgConnectionStatus.CONNECTING -> "Đang kết nối…"
        LgConnectionStatus.WAITING_ACCEPT -> "Chờ bấm Chấp nhận trên TV LG…"
        LgConnectionStatus.DISCONNECTED -> "Chưa kết nối"
    }

    val quickMessages = listOf(
        "Ăn cơm thôi con!",
        "Đến giờ học bài rồi!",
        "Đã hết giờ xem TV, nghỉ mắt nhé!"
    )

    val hasSonyConfigured = uiState.isConnected || uiState.sonyPsk.isNotBlank()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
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
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.lg_screen_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(statusDotColor)
                            )
                            Text(
                                text = (lg.ip.ifBlank { "Chưa nhập IP" }) + " • $statusText",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = JetBrainsMonoFamily
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onRefreshClick,
                            modifier = Modifier.testTag("lg_refresh_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.action_refresh),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (lg.hasSavedKey) {
                            IconButton(
                                onClick = { showForgetConfirm = true },
                                modifier = Modifier.testTag("lg_forget_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.lg_action_forget),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Feedback Banner
                AnimatedVisibility(visible = uiState.feedbackBanner != null) {
                    val bg = if (uiState.isFeedbackError) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        SafeGreenContainer
                    }
                    val fg = if (uiState.isFeedbackError) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        OnSafeGreenContainer
                    }
                    Surface(
                        color = bg,
                        shape = RoundedCornerShape(16.dp),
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
                                    imageVector = if (uiState.isFeedbackError) {
                                        Icons.Rounded.ErrorOutline
                                    } else {
                                        Icons.Rounded.CheckCircle
                                    },
                                    contentDescription = null,
                                    tint = fg,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = uiState.feedbackBanner.orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = fg
                                )
                            }
                            TextButton(onClick = onDismissFeedback) {
                                Text("Đóng", color = fg)
                            }
                        }
                    }
                }

                // Active 10-second Auto-Off Countdown Banner
                AnimatedVisibility(visible = lg.autoOffCountdownSeconds > 0) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                                Text(
                                    text = "Đang tự tắt TV LG sau ${lg.autoOffCountdownSeconds} giây do hết hạn mức chung / TV Sony đang khóa!",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            TextButton(
                                onClick = onCancelAutoOffClick,
                                modifier = Modifier.testTag("lg_cancel_auto_off_button")
                            ) {
                                Text("Hủy", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }

                // COMBINED 2-TV QUOTA HERO CARD
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("lg_shared_quota_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                        MaterialTheme.colorScheme.surface
                                    )
                                )
                            )
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Security,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(R.string.lg_shared_quota_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "${(rawProgress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = JetBrainsMonoFamily
                                ),
                                color = progressColor,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        Text(
                            text = "Tổng 2 TV: $combinedUsed / $sharedLimit phút (còn $combinedRemaining phút)",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "TV Sony: $sonyUsed phút",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "TV LG: ${lg.usedMinutesToday} phút",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }

                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            color = progressColor,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(12.dp)
                                .clip(RoundedCornerShape(50))
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .padding(end = 8.dp)
                            ) {
                                Text(
                                    text = "LG đang mở: ${lg.currentAppName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(
                                onClick = { showResetMinutesConfirm = true },
                                modifier = Modifier.testTag("lg_reset_minutes_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.RestartAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Reset phút LG",
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.lg_auto_off_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = stringResource(R.string.lg_auto_off_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = lg.autoOffEnabled,
                                onCheckedChange = onAutoOffChanged,
                                modifier = Modifier.testTag("lg_auto_off_switch")
                            )
                        }
                    }
                }

                // CONNECTION & PAIRING CARD
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tv,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.lg_section_connect),
                                style = MaterialTheme.typography.titleMedium
                            )
                        }

                        Text(
                            text = stringResource(R.string.lg_connect_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = lg.ip,
                            onValueChange = onIpChanged,
                            label = { Text(stringResource(R.string.lg_label_ip)) },
                            placeholder = { Text("192.168.1.15") },
                            leadingIcon = { Icon(Icons.Rounded.Router, contentDescription = null) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                fontFamily = JetBrainsMonoFamily
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("lg_ip_input")
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(
                                PhonePrefs.PORT_MODE_AUTO to "Tự động (3001/3000)",
                                PhonePrefs.PORT_MODE_3001 to "3001 (TV mới)",
                                PhonePrefs.PORT_MODE_3000 to "3000 (TV cũ)"
                            ).forEach { (mode, label) ->
                                FilterChip(
                                    selected = lg.portMode == mode,
                                    onClick = { onPortModeChanged(mode) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("lg_port_chip_$mode")
                                )
                            }
                        }

                        AnimatedVisibility(visible = lg.connectionStatus == LgConnectionStatus.WAITING_ACCEPT) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Text(
                                        text = "TV LG đang hiện thông báo xin phép. Hãy cầm điều khiển TV LG bấm CHẤP NHẬN (chỉ cần 1 lần duy nhất).",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(visible = lg.errorMessage != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = lg.errorMessage.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onConnectClick,
                                enabled = lg.connectionStatus != LgConnectionStatus.CONNECTING,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("lg_connect_button")
                            ) {
                                if (lg.connectionStatus == LgConnectionStatus.CONNECTING) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Đang kết nối…")
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.CastConnected,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(if (lg.isConnected) "Kết nối lại" else "Kết nối TV LG")
                                }
                            }

                            if (lg.isConnected || lg.connectionStatus == LgConnectionStatus.WAITING_ACCEPT) {
                                OutlinedButton(
                                    onClick = onDisconnectClick,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .height(50.dp)
                                        .testTag("lg_disconnect_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.LinkOff,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Ngắt")
                                }
                            }
                        }
                    }
                }

                // SEND TOAST MESSAGE TO LG TV
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Message,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.lg_section_message),
                                style = MaterialTheme.typography.titleMedium
                            )
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            quickMessages.forEachIndexed { idx, suggestion ->
                                SuggestionChip(
                                    onClick = { onMessageChanged(suggestion) },
                                    label = { Text(suggestion, style = MaterialTheme.typography.labelMedium) },
                                    modifier = Modifier.testTag("lg_quick_chip_$idx")
                                )
                            }
                        }

                        OutlinedTextField(
                            value = lg.messageInput,
                            onValueChange = onMessageChanged,
                            label = { Text("Lời nhắn hiển thị trên góc màn hình TV LG") },
                            placeholder = { Text("Nhập lời nhắn nhắc nhở con…") },
                            minLines = 2,
                            maxLines = 3,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("lg_message_input")
                        )

                        Button(
                            onClick = onSendMessageClick,
                            enabled = lg.isConnected,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("lg_send_message_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Gửi lên TV LG")
                        }
                    }
                }

                // POWER OFF & SLEEP TIMER CARD
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PowerSettingsNew,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = stringResource(R.string.lg_section_power),
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            if (lg.sleepTimerRemainingSeconds > 0L) {
                                val m = lg.sleepTimerRemainingSeconds / 60L
                                val s = lg.sleepTimerRemainingSeconds % 60L
                                Surface(
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Text(
                                        text = String.format(Locale.US, "Tắt sau %02d:%02d", m, s),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFamily = JetBrainsMonoFamily
                                        ),
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = { showTurnOffConfirm = true },
                            enabled = lg.isConnected,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("lg_power_off_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PowerSettingsNew,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "TẮT TV LG NGAY",
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (hasSonyConfigured) {
                            OutlinedButton(
                                onClick = { showTurnOffBothConfirm = true },
                                enabled = lg.isConnected || uiState.isConnected || uiState.sonyPsk.isNotBlank(),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("power_off_both_tvs_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PowerSettingsNew,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Tắt / Khóa CẢ 2 TV (Sony + LG)",
                                    color = MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Timer,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Hẹn giờ tự tắt TV LG:",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(5, 15, 20, 30, 45).forEach { mins ->
                                FilledTonalButton(
                                    onClick = { onSetSleepTimer(mins) },
                                    enabled = lg.isConnected,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.testTag("lg_timer_${mins}_button")
                                ) {
                                    Text("$mins phút")
                                }
                            }
                            if (lg.sleepTimerRemainingSeconds > 0L) {
                                OutlinedButton(
                                    onClick = { onSetSleepTimer(0) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.testTag("lg_cancel_timer_button")
                                ) {
                                    Text("Hủy hẹn giờ")
                                }
                            }
                        }
                    }
                }

                CopyrightFooter()

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showTurnOffConfirm) {
        AlertDialog(
            onDismissRequest = { showTurnOffConfirm = false },
            icon = { Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Tắt TV LG ngay?") },
            text = { Text("TV LG sẽ hiện thông báo nhắc ngắn rồi tắt nguồn ngay lập tức qua Wi-Fi.") },
            confirmButton = {
                Button(
                    onClick = {
                        showTurnOffConfirm = false
                        onTurnOffLgClick()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_lg_power_off_button")
                ) { Text("Tắt TV LG") }
            },
            dismissButton = {
                TextButton(onClick = { showTurnOffConfirm = false }) { Text("Hủy") }
            }
        )
    }

    if (showTurnOffBothConfirm) {
        AlertDialog(
            onDismissRequest = { showTurnOffBothConfirm = false },
            icon = { Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Tắt / Khóa cả 2 TV?") },
            text = { Text("TV LG sẽ tắt nguồn và TV Sony sẽ tắt nguồn (nếu đã nhập PSK) hoặc khóa Cảnh báo đỏ ngay lập tức.") },
            confirmButton = {
                Button(
                    onClick = {
                        showTurnOffBothConfirm = false
                        onTurnOffBothClick()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_both_power_off_button")
                ) { Text("Thực hiện ngay") }
            },
            dismissButton = {
                TextButton(onClick = { showTurnOffBothConfirm = false }) { Text("Hủy") }
            }
        )
    }

    if (showForgetConfirm) {
        AlertDialog(
            onDismissRequest = { showForgetConfirm = false },
            icon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
            title = { Text("Quên khóa ghép nối TV LG?") },
            text = { Text("Lần kết nối tới, bạn sẽ cần bấm Chấp nhận lại trên màn hình TV LG.") },
            confirmButton = {
                Button(onClick = {
                    showForgetConfirm = false
                    onForgetClick()
                }) { Text("Xóa khóa") }
            },
            dismissButton = {
                TextButton(onClick = { showForgetConfirm = false }) { Text("Hủy") }
            }
        )
    }

    if (showResetMinutesConfirm) {
        AlertDialog(
            onDismissRequest = { showResetMinutesConfirm = false },
            icon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null) },
            title = { Text("Đặt lại số phút TV LG hôm nay?") },
            text = { Text("Hữu ích khi bố mẹ tự mở TV LG xem. Số phút xem TV LG hôm nay sẽ trở về 0.") },
            confirmButton = {
                Button(onClick = {
                    showResetMinutesConfirm = false
                    onResetMinutesClick()
                }) { Text("Đặt lại về 0") }
            },
            dismissButton = {
                TextButton(onClick = { showResetMinutesConfirm = false }) { Text("Hủy") }
            }
        )
    }
}
