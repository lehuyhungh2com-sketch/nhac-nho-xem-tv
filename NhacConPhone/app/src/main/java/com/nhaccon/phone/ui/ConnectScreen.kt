package com.nhaccon.phone.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nhaccon.phone.R
import com.nhaccon.phone.data.DiscoveredTv

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConnectScreen(
    uiState: PhoneUiState,
    onIpChanged: (String) -> Unit,
    onPortChanged: (String) -> Unit,
    onPairMethodChanged: (PairMethod) -> Unit,
    onPairCodeChanged: (String) -> Unit,
    onPairPinChanged: (String) -> Unit,
    onScanSonyClick: () -> Unit,
    onSelectDiscoveredSony: (DiscoveredTv) -> Unit,
    onConnectClick: () -> Unit,
    onGithubRepoChanged: (String) -> Unit,
    onCheckUpdateClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(top = 12.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.size(52.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Tv,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = stringResource(R.string.connect_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.connect_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Wifi,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Kết nối Wi-Fi nội bộ",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }

                        FilledTonalButton(
                            onClick = onScanSonyClick,
                            enabled = !uiState.isScanningSony && !uiState.isPairing,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("scan_sony_tv_button")
                        ) {
                            if (uiState.isScanningSony) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Đang quét tìm TV Sony trên Wi-Fi…")
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Radar,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Tự động quét tìm TV Sony trên Wi-Fi")
                            }
                        }

                        AnimatedVisibility(visible = uiState.discoveredSonyTvs.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Đã tìm thấy TV Sony (bấm để chọn):",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    uiState.discoveredSonyTvs.forEach { tv ->
                                        SuggestionChip(
                                            onClick = { onSelectDiscoveredSony(tv) },
                                            label = { Text("${tv.label} • ${tv.ip}") },
                                            modifier = Modifier.testTag("discovered_sony_${tv.ip}")
                                        )
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = uiState.tvIp,
                            onValueChange = onIpChanged,
                            label = { Text(stringResource(R.string.label_tv_ip)) },
                            placeholder = { Text(stringResource(R.string.placeholder_tv_ip)) },
                            leadingIcon = { Icon(Icons.Rounded.Router, contentDescription = null) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                fontFamily = FontFamily.Monospace
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tv_ip_input")
                        )

                        OutlinedTextField(
                            value = uiState.tvPort,
                            onValueChange = onPortChanged,
                            label = { Text(stringResource(R.string.label_tv_port)) },
                            placeholder = { Text(stringResource(R.string.placeholder_tv_port)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                fontFamily = FontFamily.Monospace
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tv_port_input")
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FilterChip(
                                selected = uiState.pairMethod == PairMethod.CODE_6,
                                onClick = { onPairMethodChanged(PairMethod.CODE_6) },
                                label = { Text("Mã ghép nối (6 số)") },
                                modifier = Modifier.testTag("pair_method_code6")
                            )
                            FilterChip(
                                selected = uiState.pairMethod == PairMethod.PIN_4,
                                onClick = { onPairMethodChanged(PairMethod.PIN_4) },
                                label = { Text("Mã PIN bố mẹ (4 số)") },
                                modifier = Modifier.testTag("pair_method_pin4")
                            )
                        }

                        if (uiState.pairMethod == PairMethod.CODE_6) {
                            OutlinedTextField(
                                value = uiState.pairCode,
                                onValueChange = onPairCodeChanged,
                                label = { Text(stringResource(R.string.label_pair_code)) },
                                placeholder = { Text(stringResource(R.string.placeholder_pair_code)) },
                                leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                textStyle = MaterialTheme.typography.titleLarge.copy(
                                    fontFamily = FontFamily.Monospace,
                                    letterSpacing = 4.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("pair_code_input")
                            )
                        } else {
                            OutlinedTextField(
                                value = uiState.pairPin,
                                onValueChange = onPairPinChanged,
                                label = { Text("Mã PIN bố mẹ trên TV (4 số)") },
                                placeholder = { Text("••••") },
                                supportingText = {
                                    Text("Dùng để ghép nối lại nhanh ngay cả khi TV đang bị khóa đỏ (cần Nhắc Con TV v2.0.0).")
                                },
                                leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                textStyle = MaterialTheme.typography.titleLarge.copy(
                                    fontFamily = FontFamily.Monospace,
                                    letterSpacing = 6.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("pair_pin_input")
                            )
                        }

                        AnimatedVisibility(visible = uiState.connectError != null) {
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
                                        tint = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Text(
                                        text = uiState.connectError.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = onConnectClick,
                            enabled = !uiState.isPairing,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 54.dp)
                                .testTag("connect_tv_button")
                        ) {
                            if (uiState.isPairing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(stringResource(R.string.action_connecting))
                            } else {
                                Icon(Icons.Rounded.CastConnected, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.action_connect))
                            }
                        }
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.hint_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "1. Bấm \"Tự động quét tìm TV Sony trên Wi-Fi\" để tự điền IP.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "2. Nhập mã 6 số trên màn hình TV, hoặc chọn \"Mã PIN bố mẹ (4 số)\" nếu TV đang khóa.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "3. Đảm bảo điện thoại và TV đang dùng chung một mạng Wi-Fi.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                UpdateCheckerCard(
                    currentVersion = uiState.currentVersion,
                    githubRepo = uiState.githubRepo,
                    updateState = uiState.updateState,
                    onGithubRepoChanged = onGithubRepoChanged,
                    onCheckUpdateClick = onCheckUpdateClick
                )

                CopyrightFooter()
            }
        }
    }
}
