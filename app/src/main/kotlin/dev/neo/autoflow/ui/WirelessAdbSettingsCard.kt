package dev.neo.autoflow.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.neo.autoflow.runtime.WirelessAdbManager
import dev.neo.autoflow.runtime.WirelessAdbNotificationPairing
import dev.neo.autoflow.runtime.WirelessAdbSnapshot
import dev.neo.autoflow.runtime.WirelessAdbState
import kotlinx.coroutines.launch

internal fun WirelessAdbSnapshot.badgeLabel(): Pair<String, PillTone> = when (state) {
    WirelessAdbState.CONNECTED -> "已连接" to PillTone.POSITIVE
    WirelessAdbState.CONNECTING -> "连接中…" to PillTone.ACCENT
    WirelessAdbState.PAIRING -> "配对中…" to PillTone.ACCENT
    WirelessAdbState.DISCONNECTED -> "已配对 · 未连接" to PillTone.ACCENT
    WirelessAdbState.ERROR -> "连接异常" to PillTone.ERROR
    WirelessAdbState.UNPAIRED -> "未配对" to PillTone.NEUTRAL
}

@Composable
internal fun WirelessAdbSettingsCard(
    busy: Boolean,
    openSettings: (Intent) -> Unit,
    onError: (String) -> Unit,
    onRequestNotifications: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by WirelessAdbManager.status.collectAsStateWithLifecycle()
    var manualSheetOpen by rememberSaveable { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var resetConfirmOpen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(context) {
        WirelessAdbManager.refreshStatus(context)
    }

    val (pillLabel, pillTone) = status.badgeLabel()
    val controlsEnabled = !busy && !working &&
        status.state != WirelessAdbState.PAIRING &&
        status.state != WirelessAdbState.CONNECTING

    AutoFlowCard(contentPadding = 16.dp, verticalSpacing = 12.dp) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconBadge(
                icon = Icons.Default.Terminal,
                containerColor = if (status.state == WirelessAdbState.CONNECTED) {
                    MaterialTheme.colorScheme.tertiaryContainer
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
                contentColor = if (status.state == WirelessAdbState.CONNECTED) {
                    MaterialTheme.colorScheme.onTertiaryContainer
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                },
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("无线调试 ADB", style = MaterialTheme.typography.titleSmall)
                ChipFlowRow(horizontalSpacing = 6.dp, verticalSpacing = 4.dp) {
                    StatusPill(pillLabel, pillTone, showDot = true)
                    status.endpoint?.let { endpoint ->
                        StatusPill(endpoint, PillTone.NEUTRAL)
                    }
                }
            }
        }
        Text(
            if (WirelessAdbManager.isNativePairingSupported()) {
                "无需 Root，通过本机「无线调试」执行真正的 am force-stop 强停应用。推荐使用通知栏输入 6 位配对码（不会打断系统配对弹窗）；断开 Wi-Fi 或重启后请重新开启无线调试。"
            } else {
                "Android 8–10 无原生配对码：请先用电脑执行 adb tcpip 5555，再通过下方“手动配对 / 连接”直连 127.0.0.1:5555。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        status.lastMessage?.let { msg ->
            Surface(
                shape = MaterialTheme.shapes.small,
                color = if (status.state == WirelessAdbState.ERROR) {
                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                border = BorderStroke(
                    1.dp,
                    if (status.state == WirelessAdbState.ERROR) {
                        MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    },
                ),
            ) {
                Text(
                    msg,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (status.state == WirelessAdbState.ERROR) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
        ActionFlowRow {
            if (WirelessAdbManager.isNativePairingSupported()) {
                OutlinedButton(
                    onClick = {
                        if (!WirelessAdbNotificationPairing.canPostNotification(context)) {
                            onRequestNotifications()
                            onError("请先允许通知权限，再使用通知栏输入配对码（或点“手动配对 / 连接”）")
                        } else {
                            val posted = WirelessAdbNotificationPairing.showInputNotification(context)
                            if (posted) {
                                openSettings(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                            } else {
                                onError("无法发送配对通知，请检查通知权限后重试")
                            }
                        }
                    },
                    enabled = controlsEnabled,
                    modifier = Modifier.sizeIn(minHeight = 48.dp),
                ) {
                    Icon(Icons.Default.NotificationsActive, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("通知栏配对（推荐）")
                }
            }
            OutlinedButton(
                onClick = { manualSheetOpen = true },
                enabled = controlsEnabled,
                modifier = Modifier.sizeIn(minHeight = 48.dp),
            ) {
                Icon(Icons.Default.Terminal, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("手动配对 / 连接")
            }
            if (status.paired) {
                if (status.state == WirelessAdbState.CONNECTED) {
                    OutlinedButton(
                        onClick = {
                            working = true
                            scope.launch {
                                try {
                                    WirelessAdbManager.verifyIdentity(context)
                                        .onFailure { onError(it.message ?: "权限测试失败") }
                                } finally {
                                    working = false
                                }
                            }
                        },
                        enabled = controlsEnabled,
                        modifier = Modifier.sizeIn(minHeight = 48.dp),
                    ) {
                        Icon(Icons.Default.VerifiedUser, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("测试权限")
                    }
                    OutlinedButton(
                        onClick = {
                            working = true
                            scope.launch {
                                try {
                                    WirelessAdbManager.disconnect(context)
                                } finally {
                                    working = false
                                }
                            }
                        },
                        enabled = controlsEnabled,
                        modifier = Modifier.sizeIn(minHeight = 48.dp),
                    ) {
                        Icon(Icons.Default.LinkOff, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("断开连接")
                    }
                } else {
                    OutlinedButton(
                        onClick = {
                            working = true
                            scope.launch {
                                try {
                                    WirelessAdbManager.connect(context)
                                        .onFailure { onError(it.message ?: "连接失败") }
                                } finally {
                                    working = false
                                }
                            }
                        },
                        enabled = controlsEnabled,
                        modifier = Modifier.sizeIn(minHeight = 48.dp),
                    ) {
                        Icon(Icons.Default.Link, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("立即连接")
                    }
                }
                TextButton(
                    onClick = { resetConfirmOpen = true },
                    enabled = controlsEnabled,
                    modifier = Modifier.sizeIn(minHeight = 48.dp),
                ) {
                    Icon(Icons.Default.RestartAlt, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(4.dp))
                    Text("重置配对", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (manualSheetOpen) {
        WirelessAdbManualSheet(
            initialEndpoint = status.endpoint,
            onDismiss = { manualSheetOpen = false },
            onError = onError,
        )
    }
    if (resetConfirmOpen) {
        ConfirmationDialog(
            title = "重置无线调试配对凭据？",
            body = "会删除本机保存的 ADB 配对密钥并断开连接。之后需要重新通过配对码配对。",
            confirm = "确认重置",
            onConfirm = {
                resetConfirmOpen = false
                scope.launch { WirelessAdbManager.resetPairing(context) }
            },
            onDismiss = { resetConfirmOpen = false },
        )
    }
}

private enum class ManualAdbTab(val label: String) {
    PAIR("配对码配对（Android 11+）"),
    TCP("直连 TCP 端口"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WirelessAdbManualSheet(
    initialEndpoint: String?,
    onDismiss: () -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var modeName by rememberSaveable {
        mutableStateOf(if (WirelessAdbManager.isNativePairingSupported()) ManualAdbTab.PAIR.name else ManualAdbTab.TCP.name)
    }
    val mode = ManualAdbTab.valueOf(modeName)
    var host by rememberSaveable { mutableStateOf("127.0.0.1") }
    var portText by rememberSaveable {
        mutableStateOf(
            if (mode == ManualAdbTab.TCP) {
                initialEndpoint?.substringAfter(':', "")?.takeIf { it.toIntOrNull() in 1..65535 } ?: "5555"
            } else "",
        )
    }
    var pairingCode by rememberSaveable { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = { if (!submitting) onDismiss() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("手动配对 / 连接无线调试", style = MaterialTheme.typography.titleLarge)
                    Text("凭据仅保存在本机应用沙箱中，不会导出到备份或日志", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onDismiss, enabled = !submitting, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                    Icon(Icons.Default.Close, "关闭无线调试面板")
                }
            }
            ChipFlowRow {
                ManualAdbTab.entries.forEach { tab ->
                    AutoFlowChoiceChip(
                        selected = mode == tab,
                        onClick = {
                            modeName = tab.name
                            localError = null
                            if (tab == ManualAdbTab.TCP && portText.isBlank()) portText = "5555"
                            if (tab == ManualAdbTab.PAIR && portText == "5555") portText = ""
                        },
                        label = tab.label,
                        enabled = !submitting,
                    )
                }
            }
            OutlinedTextField(
                value = host,
                onValueChange = { host = it.trim() },
                label = { Text("主机地址（本机填 127.0.0.1）") },
                singleLine = true,
                enabled = !submitting,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth().bringIntoViewOnIme(),
            )
            OutlinedTextField(
                value = portText,
                onValueChange = { if (it.length <= 5) portText = it.filter(Char::isDigit) },
                label = {
                    Text(
                        if (mode == ManualAdbTab.PAIR) "配对端口（留空则自动发现 mDNS）" else "连接端口（如 5555 或无线调试端口）",
                    )
                },
                singleLine = true,
                enabled = !submitting,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth().bringIntoViewOnIme(),
            )
            if (mode == ManualAdbTab.PAIR) {
                OutlinedTextField(
                    value = pairingCode,
                    onValueChange = { if (it.length <= 6) pairingCode = it.filter(Char::isDigit) },
                    label = { Text("6 位配对码") },
                    singleLine = true,
                    enabled = !submitting,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    textStyle = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth().bringIntoViewOnIme(),
                )
                FieldHint("提示：在「无线调试 → 使用配对码配对设备」中查看配对端口和 6 位数字。推荐使用分屏或“通知栏配对”，避免切回 App 时弹窗关闭导致配对码失效。")
            } else {
                FieldHint("提示：Android 11+ 可填写「无线调试」主界面显示的连接端口；Android 8–10 请先连接电脑执行 adb tcpip 5555 后直连 127.0.0.1:5555。")
            }
            localError?.let { err ->
                Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Button(
                onClick = {
                    localError = null
                    val parsedPort = portText.toIntOrNull()
                    if (portText.isNotEmpty() && (parsedPort == null || parsedPort !in 1..65535)) {
                        localError = "端口须为 1–65535 之间的整数"
                        return@Button
                    }
                    if (mode == ManualAdbTab.PAIR && pairingCode.length != 6) {
                        localError = "请输入 6 位数字配对码"
                        return@Button
                    }
                    if (mode == ManualAdbTab.TCP && parsedPort == null) {
                        localError = "请输入有效的连接端口"
                        return@Button
                    }
                    submitting = true
                    scope.launch {
                        try {
                            val result = if (mode == ManualAdbTab.PAIR) {
                                WirelessAdbManager.pair(
                                    context = context,
                                    rawCode = pairingCode,
                                    manualHost = host,
                                    manualPort = parsedPort,
                                )
                            } else {
                                WirelessAdbManager.connect(
                                    context = context,
                                    manualHost = host,
                                    manualPort = parsedPort,
                                )
                            }
                            if (result.isSuccess) {
                                onDismiss()
                            } else {
                                val msg = result.exceptionOrNull()?.message ?: "操作失败"
                                localError = msg
                                onError(msg)
                            }
                        } finally {
                            submitting = false
                        }
                    }
                },
                enabled = !submitting,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp),
            ) {
                Text(
                    when {
                        submitting && mode == ManualAdbTab.PAIR -> "正在配对并连接…"
                        submitting -> "正在连接…"
                        mode == ManualAdbTab.PAIR -> "开始配对并连接"
                        else -> "立即连接"
                    },
                )
            }
        }
    }
}
