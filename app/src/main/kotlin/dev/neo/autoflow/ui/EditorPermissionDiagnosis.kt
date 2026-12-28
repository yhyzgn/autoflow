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
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.AudioStream
import dev.neo.autoflow.core.Automation
import dev.neo.autoflow.core.CloseAppMethod
import dev.neo.autoflow.core.EventKind
import dev.neo.autoflow.core.Trigger
import dev.neo.autoflow.runtime.WirelessAdbManager

internal data class MissingPermissionHint(
    val key: String,
    val title: String,
    val reason: String,
    val actionLabel: String,
    val intent: Intent,
)

private fun collectAllActions(actions: List<Action>): List<Action> = buildList {
    actions.forEach { action ->
        add(action)
        when (action) {
            is Action.Branch -> {
                addAll(collectAllActions(action.ifTrue))
                addAll(collectAllActions(action.ifFalse))
            }
            is Action.Loop -> addAll(collectAllActions(action.body))
            else -> Unit
        }
    }
}

internal fun missingPermissionsFor(automation: Automation, context: Context): List<MissingPermissionHint> {
    val allActions = collectAllActions(automation.actions)
    val nm = context.getSystemService(NotificationManager::class.java)
    val alarms = context.getSystemService(AlarmManager::class.java)
    val missing = mutableListOf<MissingPermissionHint>()

    val needsNotifications = allActions.any { it is Action.Notify } ||
        (automation.trigger is Trigger.DeviceEvent && (automation.trigger as Trigger.DeviceEvent).event != EventKind.BOOT_COMPLETED)
    if (needsNotifications) {
        val granted = (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            nm.areNotificationsEnabled()
        if (!granted) {
            missing += MissingPermissionHint(
                key = "notifications",
                title = "需要通知权限",
                reason = "当前草稿包含通知动作或设备事件监听，未授权时无法正常执行。",
                actionLabel = "前往通知设置",
                intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
            )
        }
    }

    val isTimeTrigger = automation.trigger is Trigger.Once || automation.trigger is Trigger.Daily || automation.trigger is Trigger.Interval
    if (automation.exact && isTimeTrigger && Build.VERSION.SDK_INT >= 31 && !alarms.canScheduleExactAlarms()) {
        missing += MissingPermissionHint(
            key = "exact",
            title = "需要精确闹钟权限",
            reason = "已开启精确触发，未授予“闹钟和提醒”权限时计划会被阻塞。",
            actionLabel = "前往闹钟设置",
            intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")),
        )
    }

    val adbReady = WirelessAdbManager.isPairedOrConnected(context)

    val needsPrivilegedShell = allActions.any {
        it is Action.ToggleWifi ||
            it is Action.ToggleBluetooth ||
            it is Action.ToggleMobileData ||
            it is Action.ToggleAirplaneMode ||
            it is Action.ToggleLocation ||
            it is Action.ToggleDarkMode ||
            it is Action.TogglePowerSaver ||
            it is Action.ToggleNfc ||
            it is Action.GlobalKeyEvent ||
            it is Action.AppEnableState ||
            it is Action.SystemSettingWrite ||
            (it is Action.CloseApp && it.method == CloseAppMethod.WIRELESS_ADB)
    }
    if (needsPrivilegedShell && !adbReady) {
        missing += MissingPermissionHint(
            key = "wireless_adb",
            title = "需要无线调试 ADB 配对（或 Root）",
            reason = "当前草稿包含系统开关、全局按键、冻结应用或无线调试强停动作，请在「设置 → 无线调试 ADB」完成一次配对。",
            actionLabel = "打开开发者选项",
            intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
        )
    }

    val needsDnd = allActions.any {
        it is Action.RingerMode ||
            it is Action.DndMode ||
            (it is Action.StreamVolume && it.percent == 0 && it.stream in setOf(AudioStream.RING, AudioStream.NOTIFICATION))
    }
    if (needsDnd && Build.VERSION.SDK_INT >= 24 && !nm.isNotificationPolicyAccessGranted && !adbReady) {
        missing += MissingPermissionHint(
            key = "dnd",
            title = "需要勿扰权限",
            reason = "铃声模式、勿扰模式与静音动作需要勿扰访问权限（配对无线调试 ADB 后也可尝试自动代执行）。",
            actionLabel = "前往勿扰设置",
            intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS),
        )
    }

    val needsWriteSettings = allActions.any {
        it is Action.ScreenBrightness || it is Action.AutoBrightness || it is Action.ScreenTimeout || it is Action.ScreenRotation
    }
    if (needsWriteSettings && Build.VERSION.SDK_INT >= 23 && !Settings.System.canWrite(context) && !adbReady) {
        missing += MissingPermissionHint(
            key = "write_settings",
            title = "需要修改系统设置权限",
            reason = "屏幕亮度、自动亮度、息屏时间与自动旋转动作需要修改系统设置权限（配对无线调试 ADB 后也可免授权自动执行）。",
            actionLabel = "前往系统设置",
            intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")),
        )
    }

    val needsBackgroundActivity = automation.trigger != Trigger.Manual && allActions.any {
        it is Action.LaunchApp ||
            it is Action.OpenUrl ||
            it is Action.ShareText ||
            it is Action.GoHome ||
            it is Action.OpenSystemSettings ||
            it is Action.SetAlarm ||
            it is Action.SetTimer ||
            it is Action.DialNumber ||
            it is Action.OpenDeepLink ||
            (it is Action.CloseApp && it.method == CloseAppMethod.OPEN_APP_INFO)
    }
    if (needsBackgroundActivity && Build.VERSION.SDK_INT >= 29 && !Settings.canDrawOverlays(context) && !adbReady) {
        missing += MissingPermissionHint(
            key = "overlay",
            title = "需要后台弹出 / 悬浮窗权限",
            reason = "定时或设备事件在后台启动应用/打开网页需授予“显示在其他应用上层”权限（配对无线调试 ADB 后可免悬浮窗直接拉起）。",
            actionLabel = "前往悬浮窗设置",
            intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
        )
    }
    return missing
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EditorPermissionDiagnosisBanner(
    automation: Automation,
    permissionRevision: Int,
    onOpenSettingsError: (String) -> Unit,
) {
    val context = LocalContext.current
    val missing = remember(automation, context, permissionRevision) { missingPermissionsFor(automation, context) }
    if (missing.isEmpty()) return
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.WarningAmber, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                Text("运行前权限提醒（${missing.size} 项未就绪）", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            missing.forEach { hint ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${hint.title}：${hint.reason}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    ActionFlowRow {
                        OutlinedButton(
                            onClick = {
                                try {
                                    context.startActivity(hint.intent)
                                } catch (_: ActivityNotFoundException) {
                                    onOpenSettingsError("此设备未提供该系统设置页，请在应用信息中手动授权。")
                                } catch (_: SecurityException) {
                                    onOpenSettingsError("系统不允许打开该设置页，请在应用信息中手动授权。")
                                }
                            },
                            enabled = LocalEditorEnabled.current,
                            modifier = Modifier.sizeIn(minHeight = 44.dp),
                        ) {
                            Text(hint.actionLabel)
                        }
                    }
                }
            }
        }
    }
}
