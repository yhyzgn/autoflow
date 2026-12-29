package dev.neo.autoflow.ui

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenLockPortrait
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.neo.autoflow.BuildConfig
import dev.neo.autoflow.core.Workspace
import dev.neo.autoflow.runtime.PowerMonitorService
import dev.neo.autoflow.runtime.PowerMonitorStatus

private data class PermissionSnapshot(
    val notificationPermission: Boolean,
    val notificationsEnabled: Boolean,
    val channelBlocked: Boolean,
    val exactAllowed: Boolean,
    val batteryUnrestricted: Boolean,
    val doNotDisturb: Boolean,
    val writeSettings: Boolean,
    val overlayAllowed: Boolean,
)

private fun permissionSnapshot(context: Context): PermissionSnapshot {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    return PermissionSnapshot(
        notificationPermission = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
        notificationsEnabled = manager.areNotificationsEnabled(),
        channelBlocked = manager.getNotificationChannel("autoflow_actions")?.importance == NotificationManager.IMPORTANCE_NONE,
        exactAllowed = Build.VERSION.SDK_INT < 31 || (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms(),
        batteryUnrestricted = (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(context.packageName),
        doNotDisturb = Build.VERSION.SDK_INT < 24 || manager.isNotificationPolicyAccessGranted,
        writeSettings = Build.VERSION.SDK_INT < 23 || Settings.System.canWrite(context),
        overlayAllowed = Build.VERSION.SDK_INT < 29 || Settings.canDrawOverlays(context),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsScreen(
    workspace: Workspace,
    appearance: AppearanceSettings,
    busy: Boolean,
    revision: Int,
    onThemeModeChange: (ThemeMode) -> Unit,
    onThemePaletteChange: (ThemePalette) -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit,
    onOpenGlobals: () -> Unit,
    onOpenNotes: () -> Unit,
    onPause: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onError: (String) -> Unit,
    onRequestNotifications: () -> Unit,
    modifier: Modifier,
    powerStatus: PowerMonitorStatus,
    onRestartMonitor: () -> Unit,
    onKeepScreenOn: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val permissions = remember(context, revision) { permissionSnapshot(context) }
    val notificationsReady = permissions.notificationPermission && permissions.notificationsEnabled && !permissions.channelBlocked
    val readyChecks = listOf(notificationsReady, permissions.exactAllowed, permissions.overlayAllowed, permissions.doNotDisturb, permissions.writeSettings, permissions.batteryUnrestricted)
    val readyCount = readyChecks.count { it }
    val openSettings: (Intent) -> Unit = { intent ->
        try { context.startActivity(intent) }
        catch (_: ActivityNotFoundException) { onError("此设备没有提供对应设置页，请从系统应用信息中调整权限。") }
        catch (_: SecurityException) { onError("系统不允许打开该设置页，请从系统应用信息中调整。") }
    }
    LazyColumn(
        modifier,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "heading") { ScreenHeading("设置", "运行控制、系统权限与本机数据") }
        item(key = "readiness") {
            AutoFlowCard(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                contentPadding = 16.dp,
                verticalSpacing = 10.dp,
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("系统能力就绪度", style = MaterialTheme.typography.titleSmall)
                    StatusPill(
                        text = "$readyCount / ${readyChecks.size} 项已就绪",
                        tone = if (readyCount == readyChecks.size) PillTone.POSITIVE else PillTone.ACCENT,
                    )
                }
                val readinessProgress by animateFloatAsState(
                    targetValue = readyCount.toFloat() / readyChecks.size.toFloat(),
                    animationSpec = AutoFlowMotion.SnappySpring,
                    label = "readiness-progress",
                )
                LinearProgressIndicator(
                    progress = { readinessProgress },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
                Text(
                    if (readyCount == readyChecks.size) "全部常用系统权限与后台能力均已就绪。" else "按需开启下方未授权项目；未开启的动作会明确报告失败，不会假成功。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item(key = "group-appearance") { SectionGroupLabel("外观与主题") }
        item(key = "appearance-card") {
            AutoFlowCard(contentPadding = 16.dp, verticalSpacing = 14.dp) {
                SettingsRowItem(Icons.Default.Palette, "明暗模式", appearance.mode.label, PillTone.ACCENT) {
                    HorizontalFilterRail {
                        ThemeMode.entries.forEach { mode ->
                            val modeIcon = when (mode) {
                                ThemeMode.FOLLOW_SYSTEM -> Icons.Default.BrightnessAuto
                                ThemeMode.LIGHT -> Icons.Default.LightMode
                                ThemeMode.DARK -> Icons.Default.DarkMode
                            }
                            AutoFlowChoiceChip(
                                selected = appearance.mode == mode,
                                onClick = { onThemeModeChange(mode) },
                                label = mode.label,
                                leadingIcon = { Icon(modeIcon, null, Modifier.size(16.dp)) },
                            )
                        }
                    }
                }
                AutoFlowDivider()
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("主题色调", style = MaterialTheme.typography.titleSmall)
                        StatusPill(appearance.palette.label, PillTone.NEUTRAL)
                    }
                    ThemePalette.entries.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { palette ->
                                val selected = appearance.palette == palette
                                val interactionSource = remember(palette) { MutableInteractionSource() }
                                val bgColor by animateColorAsState(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surfaceContainerLow,
                                    AutoFlowMotion.ColorSpring,
                                    label = "palette-bg-${palette.name}",
                                )
                                val borderColor by animateColorAsState(
                                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                    AutoFlowMotion.ColorSpring,
                                    label = "palette-border-${palette.name}",
                                )
                                val borderWidth by animateDpAsState(
                                    if (selected) 1.5.dp else 1.dp,
                                    AutoFlowMotion.DpSpring,
                                    label = "palette-width-${palette.name}",
                                )
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = bgColor,
                                    border = BorderStroke(borderWidth, borderColor),
                                    modifier = Modifier
                                        .weight(1f)
                                        .sizeIn(minHeight = 60.dp)
                                        .springPressScale(interactionSource, pressedScale = 0.95f)
                                        .clickable(
                                            interactionSource = interactionSource,
                                            indication = null,
                                            onClick = { onThemePaletteChange(palette) },
                                        ),
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        val checkScale by animateFloatAsState(
                                            targetValue = if (selected) 1f else 0f,
                                            animationSpec = AutoFlowMotion.PlayfulSpring,
                                            label = "palette-check-${palette.name}",
                                        )
                                        Box(
                                            Modifier.size(30.dp).clip(CircleShape).background(palette.previewContainer),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Box(Modifier.size(16.dp).clip(CircleShape).background(palette.previewPrimary))
                                            if (checkScale > 0.01f) {
                                                Icon(
                                                    Icons.Default.Check,
                                                    null,
                                                    tint = androidx.compose.ui.graphics.Color.White,
                                                    modifier = Modifier.size(12.dp).graphicsLayer {
                                                        scaleX = checkScale
                                                        scaleY = checkScale
                                                        alpha = checkScale.coerceIn(0f, 1f)
                                                    },
                                                )
                                            }
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                            Text(palette.label, style = MaterialTheme.typography.labelLarge)
                                            Text(palette.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        item(key = "group-runtime") { SectionGroupLabel("运行控制") }
        item(key = "runtime-card") {
            AutoFlowCard(contentPadding = 16.dp, verticalSpacing = 14.dp) {
                SettingsRowItem(
                    icon = Icons.Default.PauseCircleOutline,
                    title = "全局暂停",
                    status = if (workspace.paused) "已暂停" else "运行开放",
                    tone = if (workspace.paused) PillTone.ERROR else PillTone.POSITIVE,
                ) {
                    Row(
                        Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp)
                            .toggleable(value = workspace.paused, enabled = !busy, role = Role.Switch, onValueChange = onPause)
                            .semantics { contentDescription = "全局暂停" },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("暂停所有自动化", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Switch(workspace.paused, onCheckedChange = null, enabled = !busy)
                    }
                    Text(
                        "暂停会取消当前工作，已发出的通知和请求无法撤销；恢复时未认领票据至多补执行一次。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AutoFlowDivider()
                SettingsRowItem(
                    icon = Icons.Default.ScreenLockPortrait,
                    title = "屏幕",
                    status = if (workspace.keepScreenOn) "前台常亮" else "跟随系统",
                    tone = if (workspace.keepScreenOn) PillTone.ACCENT else PillTone.NEUTRAL,
                ) {
                    Row(
                        Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp)
                            .toggleable(value = workspace.keepScreenOn, enabled = !busy, role = Role.Switch, onValueChange = onKeepScreenOn),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("保持屏幕常亮", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Switch(workspace.keepScreenOn, onCheckedChange = null, enabled = !busy)
                    }
                    Text("仅在默行前台生效，不修改系统息屏超时。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                AutoFlowDivider()
                var residentEnabled by remember(context, revision) {
                    mutableStateOf(PowerMonitorService.isResidentEnabled(context))
                }
                SettingsRowItem(
                    icon = Icons.Default.Notifications,
                    title = "常驻通知",
                    status = when {
                        !notificationsReady -> "需通知权限"
                        residentEnabled -> "常驻显示"
                        else -> "仅监听时"
                    },
                    tone = when {
                        !notificationsReady -> PillTone.ERROR
                        residentEnabled -> PillTone.POSITIVE
                        else -> PillTone.NEUTRAL
                    },
                ) {
                    Row(
                        Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp)
                            .toggleable(
                                value = residentEnabled,
                                enabled = !busy,
                                role = Role.Switch,
                                onValueChange = { enabled ->
                                    residentEnabled = enabled
                                    PowerMonitorService.setResidentEnabled(context, enabled)
                                    if (enabled && !notificationsReady && Build.VERSION.SDK_INT >= 33 && !permissions.notificationPermission) {
                                        onRequestNotifications()
                                    }
                                    onRefresh()
                                },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("常驻通知栏", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Switch(residentEnabled, onCheckedChange = null, enabled = !busy)
                    }
                    Text(
                        "在通知栏持续显示运行与无线调试状态，并降低系统后台清理与无线调试断连概率（可点按通知内“暂停/恢复”）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item(key = "group-wireless-adb") { SectionGroupLabel("无线调试 ADB（免 Root 强停）") }
        item(key = "wireless-adb-card") {
            WirelessAdbSettingsCard(
                busy = busy,
                openSettings = openSettings,
                onError = onError,
                onRequestNotifications = onRequestNotifications,
            )
        }
        item(key = "group-permissions") { SectionGroupLabel("系统权限与设备监听") }
        item(key = "permissions-card") {
            val notifyStatus = when {
                !permissions.notificationPermission -> "未授权"
                !permissions.notificationsEnabled -> "系统已关闭"
                permissions.channelBlocked -> "通道已关闭"
                else -> "已允许"
            }
            AutoFlowCard(contentPadding = 16.dp, verticalSpacing = 14.dp) {
                SettingsRowItem(Icons.Default.Notifications, "通知", notifyStatus, if (notificationsReady) PillTone.POSITIVE else PillTone.ERROR) {
                    Text("通知动作与设备事件前台监听需要通知权限；拒绝授权不会被记为成功。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ActionFlowRow {
                        if (Build.VERSION.SDK_INT >= 33 && !permissions.notificationPermission) {
                            OutlinedButton(onClick = onRequestNotifications, enabled = !busy, modifier = Modifier.sizeIn(minHeight = 48.dp)) { Text("请求通知权限") }
                        }
                        OutlinedButton(onClick = { openSettings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }, enabled = !busy, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
                            Text("通知系统设置")
                        }
                    }
                }
                AutoFlowDivider()
                SettingsRowItem(
                    Icons.Default.Alarm,
                    "精确闹钟",
                    if (Build.VERSION.SDK_INT < 31) "无需单独授权" else if (permissions.exactAllowed) "已允许" else "未允许",
                    if (permissions.exactAllowed) PillTone.POSITIVE else PillTone.ERROR,
                ) {
                    Text("精确只约束闹钟触发，权限不足时会阻塞，不会静默降级为弹性计划。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (Build.VERSION.SDK_INT >= 31) {
                        OutlinedButton(onClick = { openSettings(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))) }, enabled = !busy, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
                            Text("精确闹钟设置")
                        }
                    }
                }
                AutoFlowDivider()
                SettingsRowItem(
                    Icons.AutoMirrored.Filled.OpenInNew,
                    "后台弹出 / 悬浮窗权限",
                    if (Build.VERSION.SDK_INT < 29) "无需单独授权" else if (permissions.overlayAllowed) "已允许" else "未允许",
                    if (permissions.overlayAllowed) PillTone.POSITIVE else PillTone.ERROR,
                ) {
                    Text(
                        "Android 10+ 定时或后台启动应用、打开网页需要“显示在其他应用的上层”权限；小米/OPPO/vivo/华为还需在应用系统信息中允许“后台弹出界面”。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ActionFlowRow {
                        if (Build.VERSION.SDK_INT >= 29) {
                            OutlinedButton(
                                onClick = { openSettings(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))) },
                                enabled = !busy,
                                modifier = Modifier.sizeIn(minHeight = 48.dp),
                            ) { Text("悬浮窗权限设置") }
                        }
                        OutlinedButton(
                            onClick = { openSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) },
                            enabled = !busy,
                            modifier = Modifier.sizeIn(minHeight = 48.dp),
                        ) { Text("后台弹出设置") }
                    }
                }
                AutoFlowDivider()
                SettingsRowItem(
                    Icons.Default.DoNotDisturbOn,
                    "勿扰权限",
                    if (Build.VERSION.SDK_INT < 24) "系统不适用" else if (permissions.doNotDisturb) "已允许" else "未允许",
                    if (permissions.doNotDisturb) PillTone.POSITIVE else PillTone.NEUTRAL,
                ) {
                    Text("铃声模式、勿扰模式与将铃声/通知静音动作需要此权限；未允许时失败并停止。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (Build.VERSION.SDK_INT >= 24) {
                        OutlinedButton(onClick = { openSettings(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }, enabled = !busy, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
                            Text("勿扰权限设置")
                        }
                    }
                }
                AutoFlowDivider()
                SettingsRowItem(
                    Icons.Default.SettingsBrightness,
                    "修改系统设置",
                    if (Build.VERSION.SDK_INT < 23) "系统不适用" else if (permissions.writeSettings) "已允许" else "未允许",
                    if (permissions.writeSettings) PillTone.POSITIVE else PillTone.NEUTRAL,
                ) {
                    Text("屏幕亮度、自动亮度与息屏时间动作需要此权限；媒体音量无需特殊权限。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (Build.VERSION.SDK_INT >= 23) {
                        OutlinedButton(onClick = { openSettings(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))) }, enabled = !busy, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
                            Text("修改系统设置权限")
                        }
                    }
                }
                AutoFlowDivider()
                SettingsRowItem(
                    Icons.Default.Sensors,
                    "设备事件监听",
                    when (powerStatus) {
                        PowerMonitorStatus.NOT_REQUIRED -> "无需监听"
                        PowerMonitorStatus.STARTING -> "正在启动"
                        PowerMonitorStatus.ACTIVE -> "监听中"
                        PowerMonitorStatus.BLOCKED -> "未运行"
                    },
                    when (powerStatus) {
                        PowerMonitorStatus.ACTIVE -> PillTone.POSITIVE
                        PowerMonitorStatus.STARTING -> PillTone.ACCENT
                        PowerMonitorStatus.BLOCKED -> PillTone.ERROR
                        PowerMonitorStatus.NOT_REQUIRED -> PillTone.NEUTRAL
                    },
                ) {
                    Text("屏幕、电源、Wi-Fi、耳机、飞行模式与低电量事件需要前台监听与持续通知；强停后需重新打开应用恢复。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (powerStatus == PowerMonitorStatus.BLOCKED) {
                        OutlinedButton(onClick = onRestartMonitor, enabled = !busy, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
                            Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("重启设备事件监听")
                        }
                    }
                }
                AutoFlowDivider()
                SettingsRowItem(
                    Icons.Default.BatteryChargingFull,
                    "电池与后台",
                    if (permissions.batteryUnrestricted) "不受限制" else "已开启优化",
                    if (permissions.batteryUnrestricted) PillTone.POSITIVE else PillTone.NEUTRAL,
                ) {
                    Text("Doze、厂商省电策略和强停仍会影响后台触发；忽略电池优化有助于降低延迟。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ActionFlowRow {
                        OutlinedButton(onClick = { openSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }, enabled = !busy, modifier = Modifier.sizeIn(minHeight = 48.dp)) { Text("电池优化设置") }
                        OutlinedButton(onClick = { openSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) }, enabled = !busy, modifier = Modifier.sizeIn(minHeight = 48.dp)) { Text("应用系统信息") }
                    }
                }
            }
        }
        item(key = "group-data") { SectionGroupLabel("数据与本机存储") }
        item(key = "data-card") {
            AutoFlowCard(contentPadding = 16.dp, verticalSpacing = 14.dp) {
                SettingsRowItem(Icons.Default.DataObject, "全局变量", "${workspace.globalVariables.size} / 200", PillTone.NEUTRAL) {
                    Text("在多条自动化之间共享持久化状态，模板中用 \${变量名} 引用，值不写入运行日志。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = onOpenGlobals, enabled = !busy, modifier = Modifier.sizeIn(minHeight = 48.dp)) { Text("管理全局变量") }
                }
                AutoFlowDivider()
                SettingsRowItem(Icons.Default.Description, "私有笔记文件", "应用沙箱 · ≤64 KiB", PillTone.NEUTRAL) {
                    Text("查看、复制或删除由“写入私有文件”动作保存的文本文件。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = onOpenNotes, enabled = !busy, modifier = Modifier.sizeIn(minHeight = 48.dp)) { Text("管理私有文件") }
                }
                AutoFlowDivider()
                SettingsRowItem(Icons.Default.SwapVert, "备份与恢复", "V3 JSON / 工作流 XML", PillTone.NEUTRAL) {
                    Text("导入自动生成停用副本，不覆盖现有配置；导出支持完整备份或脱敏审阅快照（上限 1 MiB）。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ActionFlowRow {
                        OutlinedButton(onClick = onImport, enabled = !busy, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
                            Icon(Icons.Default.FileUpload, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("导入配置")
                        }
                        OutlinedButton(onClick = onExport, enabled = !busy, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
                            Icon(Icons.Default.FileDownload, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("导出备份")
                        }
                    }
                }
            }
        }
        item(key = "group-update") { SectionGroupLabel("更新与关于") }
        item(key = "update-card") {
            UpdateSettingsCard(
                busy = busy,
                permissionRevision = revision,
                openSettings = openSettings,
                onMessage = onError,
            )
        }
        item(key = "about-card") {
            AboutSettingsCard(
                busy = busy,
                permissionReadyCount = readyCount,
                permissionTotalCount = readyChecks.size,
                automationCount = workspace.automations.size,
                enabledCount = workspace.automations.count { it.enabled },
                openSettings = openSettings,
                onMessage = onError,
            )
        }
        item(key = "refresh") {
            OutlinedButton(onClick = onRefresh, enabled = !busy, modifier = Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp)) {
                Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("重新检查调度")
            }
        }
        item(key = "footer") {
            Text(
                "默行 v${BuildConfig.VERSION_NAME} · 66 类动作 · ${builtInTemplates.size} 套模板 · 14 种设备事件 · Android 8.0+。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun SettingsRowItem(
    icon: ImageVector,
    title: String,
    status: String,
    tone: PillTone,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconBadge(
                icon = icon,
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = MaterialTheme.colorScheme.primary,
                size = 34.dp,
                iconSize = 18.dp,
            )
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            StatusPill(status, tone)
        }
        content()
    }
}
