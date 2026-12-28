package dev.neo.autoflow.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.DarkModeSetting
import dev.neo.autoflow.core.GlobalKeyAction
import dev.neo.autoflow.core.SettingNamespace
import dev.neo.autoflow.core.label
import dev.neo.autoflow.runtime.WirelessAdbManager

private val uiPkgRegex = Regex("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)+")
private val uiSettingKeyRegex = Regex("^[a-z][a-z0-9_]{0,63}$")
private val uiSettingValRegex = Regex("^[A-Za-z0-9_.:/\\-]{1,128}$")

@Composable
private fun WirelessAdbHintRow(note: String) {
    val context = LocalContext.current
    val adbStatus by WirelessAdbManager.status.collectAsStateWithLifecycle()
    LaunchedEffect(context) { WirelessAdbManager.refreshStatus(context) }
    val (label, tone) = adbStatus.badgeLabel()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("无线调试 ADB：", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            StatusPill(label, tone, showDot = true)
        }
        FieldHint(note)
    }
}

@Composable
private fun PrivilegedBooleanToggleFields(
    enabled: Boolean,
    titleOn: String,
    titleOff: String,
    hint: String,
    onToggle: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp)
            .toggleable(value = enabled, enabled = LocalEditorEnabled.current, role = Role.Switch, onValueChange = onToggle),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (enabled) titleOn else titleOff, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Switch(enabled, onCheckedChange = null, enabled = LocalEditorEnabled.current)
    }
    WirelessAdbHintRow(hint)
}

@Composable
internal fun PrivilegedActionSpecificFields(
    action: Action,
    variables: List<VariableDescriptor>,
    onChange: (Action) -> Unit,
) {
    when (action) {
        is Action.ToggleWifi -> PrivilegedBooleanToggleFields(
            action.enabled, "开启 Wi-Fi", "关闭 Wi-Fi",
            "通过无线调试 ADB / Root 执行 svc wifi enable/disable；免去 Android 10+ 普通应用无法开关 Wi-Fi 的限制。",
        ) { onChange(action.copy(enabled = it)) }
        is Action.ToggleBluetooth -> PrivilegedBooleanToggleFields(
            action.enabled, "开启蓝牙", "关闭蓝牙",
            "通过无线调试 ADB / Root 执行 svc bluetooth enable/disable（Android 13+ 免去系统弹窗确认）。",
        ) { onChange(action.copy(enabled = it)) }
        is Action.ToggleMobileData -> PrivilegedBooleanToggleFields(
            action.enabled, "开启移动数据", "关闭移动数据",
            "通过无线调试 ADB / Root 执行 svc data enable/disable。注意关闭移动数据且断开 Wi-Fi 时无线调试可能受影响。",
        ) { onChange(action.copy(enabled = it)) }
        is Action.ToggleAirplaneMode -> PrivilegedBooleanToggleFields(
            action.enabled, "开启飞行模式", "关闭飞行模式",
            "Android 11+ 使用 cmd connectivity airplane-mode，Android 8–10 自动兼容广播方案。注意开启飞行模式会断开 Wi-Fi。",
        ) { onChange(action.copy(enabled = it)) }
        is Action.ToggleLocation -> PrivilegedBooleanToggleFields(
            action.enabled, "开启定位服务", "关闭定位服务",
            "通过无线调试 ADB / Root 切换系统 location_mode（高精度 / 关闭）。",
        ) { onChange(action.copy(enabled = it)) }
        is Action.ToggleDarkMode -> {
            FieldLabel("深色模式设置")
            ChipFlowRow {
                DarkModeSetting.entries.forEach { setting ->
                    AutoFlowChoiceChip(
                        selected = action.mode == setting,
                        onClick = { onChange(action.copy(mode = setting)) },
                        label = setting.label(),
                        enabled = LocalEditorEnabled.current,
                    )
                }
            }
            WirelessAdbHintRow("通过无线调试 ADB / Root 执行 cmd uimode night，切换全系统深浅色外观。")
        }
        is Action.TogglePowerSaver -> PrivilegedBooleanToggleFields(
            action.enabled, "开启省电模式", "关闭省电模式",
            "通过无线调试 ADB / Root 设置系统 global/low_power 开关。",
        ) { onChange(action.copy(enabled = it)) }
        is Action.ToggleNfc -> PrivilegedBooleanToggleFields(
            action.enabled, "开启 NFC", "关闭 NFC",
            "通过无线调试 ADB / Root 执行 svc nfc enable/disable（需设备具备 NFC 硬件）。",
        ) { onChange(action.copy(enabled = it)) }
        is Action.GlobalKeyEvent -> {
            FieldLabel("系统按键 / 全局操作")
            FlowChoice("系统操作", action.key, GlobalKeyAction.entries.map { it to it.label() }) {
                onChange(action.copy(key = it))
            }
            WirelessAdbHintRow("通过无线调试 ADB / Root 执行 input keyevent 或 cmd statusbar（支持息屏、截图、下拉通知栏与快捷开关等）。")
        }
        is Action.AppEnableState -> AppEnableStateFields(action, onChange)
        is Action.SystemSettingWrite -> SystemSettingWriteFields(action, variables, onChange)
        else -> Unit
    }
}

@Composable
private fun AppEnableStateFields(action: Action.AppEnableState, onChange: (Action) -> Unit) {
    val context = LocalContext.current
    var pickerOpen by remember { mutableStateOf(false) }
    val resolvedLabel = remember(context, action.packageName) {
        if (action.packageName.isBlank()) null
        else runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(action.packageName, 0)).toString()
        }.getOrNull()
    }
    if (action.packageName.isNotBlank()) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AppIconAvatar(packageName = action.packageName, size = 40.dp, selected = !resolvedLabel.isNullOrBlank())
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        resolvedLabel ?: "未在当前设备找到此应用",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (resolvedLabel != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                    )
                    Text(
                        action.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    EditorTextField(
        value = action.packageName,
        onChange = { onChange(action.copy(packageName = it.trim())) },
        label = "目标应用包名",
        singleLine = true,
        error = if (!uiPkgRegex.matches(action.packageName) || action.packageName.length > 256) {
            "请选择有效的应用包名"
        } else null,
    )
    OutlinedButton(onClick = { pickerOpen = true }, enabled = LocalEditorEnabled.current, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
        Icon(Icons.Default.Apps, null)
        Spacer(Modifier.width(6.dp))
        Text("从已安装应用选择")
    }
    ChipFlowRow {
        AutoFlowChoiceChip(
            selected = !action.enabled,
            onClick = { onChange(action.copy(enabled = false)) },
            label = "冻结（停用应用）",
            enabled = LocalEditorEnabled.current,
        )
        AutoFlowChoiceChip(
            selected = action.enabled,
            onClick = { onChange(action.copy(enabled = true)) },
            label = "解冻（恢复启用）",
            enabled = LocalEditorEnabled.current,
        )
    }
    WirelessAdbHintRow("使用 pm disable-user / pm enable，安全可逆且不清除应用数据；已禁止冻结默行自身。")
    if (pickerOpen) {
        AppPickerDialog(
            selectedPackage = action.packageName,
            onSelect = { pkg -> onChange(action.copy(packageName = pkg)); pickerOpen = false },
            onDismiss = { pickerOpen = false },
        )
    }
}

@Composable
private fun SystemSettingWriteFields(
    action: Action.SystemSettingWrite,
    variables: List<VariableDescriptor>,
    onChange: (Action) -> Unit,
) {
    FieldLabel("命名空间")
    ChipFlowRow {
        SettingNamespace.entries.forEach { ns ->
            AutoFlowChoiceChip(
                selected = action.namespace == ns,
                onClick = { onChange(action.copy(namespace = ns)) },
                label = ns.label(),
                enabled = LocalEditorEnabled.current,
            )
        }
    }
    FieldLabel("常用预设（点击快速填入）")
    ChipFlowRow {
        listOf(
            Triple(SettingNamespace.GLOBAL, "animator_duration_scale", "0.5") to "动画 0.5x",
            Triple(SettingNamespace.GLOBAL, "animator_duration_scale", "1.0") to "动画 1.0x",
            Triple(SettingNamespace.GLOBAL, "animator_duration_scale", "0") to "关闭动画",
            Triple(SettingNamespace.GLOBAL, "window_animation_scale", "0.5") to "窗口动画 0.5x",
            Triple(SettingNamespace.GLOBAL, "heads_up_notifications_enabled", "0") to "关闭悬浮通知",
            Triple(SettingNamespace.GLOBAL, "heads_up_notifications_enabled", "1") to "开启悬浮通知",
        ).forEach { (preset, label) ->
            AutoFlowChoiceChip(
                selected = action.namespace == preset.first && action.key == preset.second && action.value == preset.third,
                onClick = { onChange(action.copy(namespace = preset.first, key = preset.second, value = preset.third)) },
                label = label,
                enabled = LocalEditorEnabled.current,
            )
        }
    }
    EditorTextField(
        value = action.key,
        onChange = { onChange(action.copy(key = it.trim().lowercase())) },
        label = "设置键名（如 animator_duration_scale）",
        singleLine = true,
        error = if (!uiSettingKeyRegex.matches(action.key)) "须为小写字母开头，仅含小写字母/数字/下划线" else null,
    )
    TemplateTextField(
        value = action.value,
        onChange = { onChange(action.copy(value = it.trim())) },
        label = "目标键值（支持变量，禁止空格与特殊符号）",
        variables = variables,
        singleLine = true,
        error = if (action.value.isEmpty() || (!action.value.contains("\${") && !uiSettingValRegex.matches(action.value))) {
            "仅支持 1–128 位字母、数字与 _ . : / -"
        } else null,
    )
    WirelessAdbHintRow("等价于 settings put <namespace> <key> <value>；严格校验键名与值防止命令注入，请仅修改你确认含义的系统项。")
}
