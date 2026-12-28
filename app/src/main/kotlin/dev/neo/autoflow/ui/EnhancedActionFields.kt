package dev.neo.autoflow.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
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
import dev.neo.autoflow.core.CloseAppMethod
import dev.neo.autoflow.core.SystemSettingsTarget
import dev.neo.autoflow.core.label
import dev.neo.autoflow.core.validSafeFileName
import dev.neo.autoflow.core.validVariableName
import dev.neo.autoflow.runtime.WirelessAdbManager

private val enhancedPackageRegex = Regex("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)+")

@Composable
internal fun EnhancedActionSpecificFields(
    action: Action,
    variables: List<VariableDescriptor>,
    onChange: (Action) -> Unit,
) {
    when (action) {
        is Action.CloseApp -> CloseAppFields(action, onChange)
        is Action.GoHome -> {
            FieldHint("发送返回主屏幕指令，回到系统默认桌面。定时或后台触发时需授予悬浮窗权限。")
        }
        is Action.OpenSystemSettings -> OpenSystemSettingsFields(action, onChange)
        is Action.CancelNotifications -> {
            FieldHint("清除简流此前发送的所有通知（不影响其他应用的通知）。")
        }
        is Action.SetAlarm -> SetAlarmFields(action, variables, onChange)
        is Action.SetTimer -> SetTimerFields(action, variables, onChange)
        is Action.DialNumber -> {
            TemplateTextField(
                value = action.phoneNumber,
                onChange = { onChange(action.copy(phoneNumber = it)) },
                label = "电话号码（支持变量）",
                variables = variables,
                singleLine = true,
                error = if (action.phoneNumber.isBlank() || action.phoneNumber.length > 64) "请填写有效电话号码" else null,
            )
            FieldHint("仅打开系统拨号盘并预填号码，不直接拨出，无需通话危险权限；后台拉起需悬浮窗权限。")
        }
        is Action.OpenDeepLink -> OpenDeepLinkFields(action, variables, onChange)
        is Action.WaitRandom -> {
            NumberEditor(action.minSeconds.toString(), "最短等待秒数（1–300）", 1L..300L) {
                onChange(action.copy(minSeconds = it.toLongOrNull() ?: -1))
            }
            NumberEditor(action.maxSeconds.toString(), "最长等待秒数（1–300）", 1L..300L) {
                onChange(action.copy(maxSeconds = it.toLongOrNull() ?: -1))
            }
            if (action.minSeconds in 1..300 && action.maxSeconds in 1..300 && action.minSeconds > action.maxSeconds) {
                Text("最短等待秒数不能大于最长等待秒数", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            ChipFlowRow {
                listOf(
                    (1L to 5L) to "1–5 秒",
                    (3L to 10L) to "3–10 秒",
                    (5L to 30L) to "5–30 秒",
                    (15L to 60L) to "15–60 秒",
                ).forEach { (pair, title) ->
                    AutoFlowChoiceChip(
                        selected = action.minSeconds == pair.first && action.maxSeconds == pair.second,
                        onClick = { onChange(action.copy(minSeconds = pair.first, maxSeconds = pair.second)) },
                        label = title,
                        enabled = LocalEditorEnabled.current,
                    )
                }
            }
            VariableNameField(
                value = action.saveAs,
                onChange = { onChange(action.copy(saveAs = it.trim())) },
                label = "保存实际等待秒数到变量（可选）",
                variables = variables,
                onlyWritable = true,
                error = if (action.saveAs.isNotEmpty() && !validVariableName(action.saveAs)) "变量名不合法" else null,
            )
            FieldHint("在给定区间内随机等待整数秒，可避免固定节奏触发。")
        }
        is Action.RandomNumber -> {
            NumberEditor(action.min.toString(), "最小值", -1_000_000_000L..1_000_000_000L) {
                onChange(action.copy(min = it.toLongOrNull() ?: action.min))
            }
            NumberEditor(action.max.toString(), "最大值", -1_000_000_000L..1_000_000_000L) {
                onChange(action.copy(max = it.toLongOrNull() ?: action.max))
            }
            if (action.min > action.max) {
                Text("最小值不能大于最大值", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            ChipFlowRow {
                listOf(
                    (1L to 6L) to "1–6 骰子",
                    (1L to 10L) to "1–10",
                    (1L to 100L) to "1–100",
                    (1000L to 9999L) to "4 位随机数",
                ).forEach { (pair, title) ->
                    AutoFlowChoiceChip(
                        selected = action.min == pair.first && action.max == pair.second,
                        onClick = { onChange(action.copy(min = pair.first, max = pair.second)) },
                        label = title,
                        enabled = LocalEditorEnabled.current,
                    )
                }
            }
            VariableNameField(
                value = action.saveAs,
                onChange = { onChange(action.copy(saveAs = it.trim())) },
                label = "随机数保存到变量",
                variables = variables,
                onlyWritable = true,
                error = if (!validVariableName(action.saveAs)) "变量名不合法" else null,
            )
        }
        is Action.FormatDateTime -> {
            TemplateTextField(
                value = action.format,
                onChange = { onChange(action.copy(format = it)) },
                label = "格式模板（如 yyyy-MM-dd HH:mm:ss 或 EPOCH_S）",
                variables = variables,
                singleLine = true,
                error = if (action.format.isBlank() || action.format.length > 120) "请填写有效格式模板" else null,
            )
            ChipFlowRow {
                listOf(
                    "yyyy-MM-dd HH:mm:ss" to "完整时间",
                    "yyyy-MM-dd" to "日期",
                    "HH:mm:ss" to "时:分:秒",
                    "E" to "星期",
                    "EPOCH_S" to "秒级时间戳",
                    "EPOCH_MS" to "毫秒时间戳",
                ).forEach { (pattern, title) ->
                    AutoFlowChoiceChip(
                        selected = action.format == pattern,
                        onClick = { onChange(action.copy(format = pattern)) },
                        label = title,
                        enabled = LocalEditorEnabled.current,
                    )
                }
            }
            NumberEditor(action.offsetSeconds.toString(), "时间偏移秒数（正数未来 / 负数过去，0 为当前）", -315_360_000L..315_360_000L) {
                onChange(action.copy(offsetSeconds = it.toLongOrNull() ?: 0L))
            }
            ChipFlowRow {
                listOf(
                    -86400L to "昨天 (-1天)",
                    0L to "当前",
                    1800L to "+30 分钟",
                    3600L to "+1 小时",
                    86400L to "明天 (+1天)",
                ).forEach { (offset, title) ->
                    AutoFlowChoiceChip(
                        selected = action.offsetSeconds == offset,
                        onClick = { onChange(action.copy(offsetSeconds = offset)) },
                        label = title,
                        enabled = LocalEditorEnabled.current,
                    )
                }
            }
            VariableNameField(
                value = action.saveAs,
                onChange = { onChange(action.copy(saveAs = it.trim())) },
                label = "结果保存到变量",
                variables = variables,
                onlyWritable = true,
                error = if (!validVariableName(action.saveAs)) "变量名不合法" else null,
            )
        }
        is Action.DeviceInfoRead -> {
            VariableNameField(
                value = action.saveModelAs,
                onChange = { onChange(action.copy(saveModelAs = it.trim())) },
                label = "设备型号变量（可选）",
                variables = variables,
                onlyWritable = true,
                error = if (action.saveModelAs.isNotEmpty() && !validVariableName(action.saveModelAs)) "变量名不合法" else null,
            )
            VariableNameField(
                value = action.saveAndroidVersionAs,
                onChange = { onChange(action.copy(saveAndroidVersionAs = it.trim())) },
                label = "Android 版本变量（可选）",
                variables = variables,
                onlyWritable = true,
                error = if (action.saveAndroidVersionAs.isNotEmpty() && !validVariableName(action.saveAndroidVersionAs)) "变量名不合法" else null,
            )
            VariableNameField(
                value = action.saveNetworkTypeAs,
                onChange = { onChange(action.copy(saveNetworkTypeAs = it.trim())) },
                label = "网络类型变量（可选：wifi/cellular/none）",
                variables = variables,
                onlyWritable = true,
                error = if (action.saveNetworkTypeAs.isNotEmpty() && !validVariableName(action.saveNetworkTypeAs)) "变量名不合法" else null,
            )
            VariableNameField(
                value = action.saveVolumeAs,
                onChange = { onChange(action.copy(saveVolumeAs = it.trim())) },
                label = "当前媒体音量百分比变量（可选，0–100）",
                variables = variables,
                onlyWritable = true,
                error = if (action.saveVolumeAs.isNotEmpty() && !validVariableName(action.saveVolumeAs)) "变量名不合法" else null,
            )
            FieldHint("至少填写一个变量名；无需额外敏感权限。")
        }
        is Action.FileDelete -> {
            EditorTextField(
                value = action.fileName,
                onChange = { onChange(action.copy(fileName = it)) },
                label = "要删除的私有文件名（如 note.txt）",
                singleLine = true,
                error = if (!validSafeFileName(action.fileName)) "文件名格式不合法或包含非法路径字符" else null,
            )
            FieldHint("仅删除简流应用私有笔记目录中的文件；若文件本就不存在则直接通过。")
        }
        is Action.ScreenRotation -> {
            Row(
                Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp)
                    .toggleable(value = action.enabled, enabled = LocalEditorEnabled.current, role = Role.Switch) {
                        onChange(action.copy(enabled = it))
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(if (action.enabled) "开启屏幕自动旋转" else "锁定当前屏幕方向", style = MaterialTheme.typography.titleSmall)
                    FieldHint("需要“修改系统设置”权限；未授权时此步失败并停止。")
                }
                Switch(action.enabled, onCheckedChange = null, enabled = LocalEditorEnabled.current)
            }
        }
        else -> PrivilegedActionSpecificFields(action, variables, onChange)
    }
}

@Composable
private fun CloseAppFields(action: Action.CloseApp, onChange: (Action) -> Unit) {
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
        error = if (!enhancedPackageRegex.matches(action.packageName) || action.packageName.length > 256) {
            "请选择有效的应用包名（如 com.example.app）"
        } else null,
    )
    OutlinedButton(onClick = { pickerOpen = true }, enabled = LocalEditorEnabled.current, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
        Icon(Icons.Default.Apps, null)
        Spacer(Modifier.width(6.dp))
        Text("从已安装应用选择")
    }
    FieldLabel("关闭方式")
    ChipFlowRow {
        CloseAppMethod.entries.forEach { method ->
            AutoFlowChoiceChip(
                selected = action.method == method,
                onClick = { onChange(action.copy(method = method)) },
                label = method.label(),
                enabled = LocalEditorEnabled.current,
            )
        }
    }
    if (action.method == CloseAppMethod.WIRELESS_ADB || action.method == CloseAppMethod.AUTO) {
        val adbStatus by WirelessAdbManager.status.collectAsStateWithLifecycle()
        LaunchedEffect(context) { WirelessAdbManager.refreshStatus(context) }
        val (adbLabel, adbTone) = adbStatus.badgeLabel()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("无线调试状态：", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            StatusPill(adbLabel, adbTone, showDot = true)
        }
    }
    FieldHint(
        when (action.method) {
            CloseAppMethod.AUTO -> "优先通过已配对的无线调试 ADB 执行真强杀（am force-stop），其次尝试 Root；均不可用时仅清理后台缓存并如实记录。"
            CloseAppMethod.WIRELESS_ADB -> "严格通过本机无线调试 ADB 执行 am force-stop（与电脑端 adb 强停完全一致）；未配对或未开启无线调试时请先到「设置 → 无线调试 ADB」完成配对。"
            CloseAppMethod.ROOT_FORCE_STOP -> "严格通过 su 执行系统级 am force-stop 彻底强杀前后台进程与服务；无 Root 时明确报错。"
            CloseAppMethod.BACKGROUND_KILL -> "调用系统 killBackgroundProcesses 清理后台缓存进程（非强杀，Android 不允许关闭前台或受保护应用）。"
            CloseAppMethod.OPEN_APP_INFO -> "直接跳转到该应用的系统详情页，方便免 Root / 免调试设备一键点击“强行停止”。"
        },
    )
    if (pickerOpen) {
        AppPickerDialog(
            selectedPackage = action.packageName,
            onSelect = { pkg -> onChange(action.copy(packageName = pkg)); pickerOpen = false },
            onDismiss = { pickerOpen = false },
        )
    }
}

@Composable
private fun OpenSystemSettingsFields(action: Action.OpenSystemSettings, onChange: (Action) -> Unit) {
    var pickerOpen by remember { mutableStateOf(false) }
    FieldLabel("目标系统设置页")
    FlowChoice("系统设置页", action.target, SystemSettingsTarget.entries.map { it to it.label() }) {
        onChange(action.copy(target = it))
    }
    if (action.target == SystemSettingsTarget.APPLICATION_DETAILS) {
        EditorTextField(
            value = action.packageName,
            onChange = { onChange(action.copy(packageName = it.trim())) },
            label = "目标应用包名（留空默认打开简流自身）",
            singleLine = true,
            error = if (action.packageName.isNotEmpty() && !enhancedPackageRegex.matches(action.packageName)) "包名格式无效" else null,
        )
        OutlinedButton(onClick = { pickerOpen = true }, enabled = LocalEditorEnabled.current, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
            Icon(Icons.Default.Apps, null)
            Spacer(Modifier.width(6.dp))
            Text("从已安装应用选择")
        }
        if (pickerOpen) {
            AppPickerDialog(
                selectedPackage = action.packageName,
                onSelect = { pkg -> onChange(action.copy(packageName = pkg)); pickerOpen = false },
                onDismiss = { pickerOpen = false },
            )
        }
    }
    FieldHint("一键跳转到指定系统设置页；后台自动触发需悬浮窗权限。")
}

@Composable
private fun SetAlarmFields(action: Action.SetAlarm, variables: List<VariableDescriptor>, onChange: (Action) -> Unit) {
    var timePickerOpen by remember { mutableStateOf(false) }
    OutlinedButton(
        onClick = { timePickerOpen = true },
        enabled = LocalEditorEnabled.current,
        modifier = Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp),
    ) {
        Icon(Icons.Default.Alarm, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("闹钟时间：%02d:%02d（点击选择）".format(action.hour, action.minute))
    }
    TemplateTextField(
        value = action.message,
        onChange = { onChange(action.copy(message = it)) },
        label = "闹钟备注（可选，支持变量）",
        variables = variables,
        singleLine = true,
        error = if (action.message.length > 200) "闹钟备注最多 200 字" else null,
    )
    Row(
        Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp)
            .toggleable(value = action.skipUi, enabled = LocalEditorEnabled.current, role = Role.Switch) {
                onChange(action.copy(skipUi = it))
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("静默创建（尽量跳过时钟确认界面）", style = MaterialTheme.typography.titleSmall)
            FieldHint("是否静默取决于系统时钟应用支持情况。")
        }
        Switch(action.skipUi, onCheckedChange = null, enabled = LocalEditorEnabled.current)
    }
    if (timePickerOpen) {
        TimeWheelPickerSheet(
            title = "选择系统闹钟时间",
            subtitle = "选择闹钟触发的时与分（24 小时制）",
            initialHour = action.hour.coerceIn(0, 23),
            initialMinute = action.minute.coerceIn(0, 59),
            initialSecond = 0,
            onConfirm = { h, m, _ ->
                onChange(action.copy(hour = h, minute = m))
                timePickerOpen = false
            },
            onDismiss = { timePickerOpen = false },
        )
    }
}

@Composable
private fun SetTimerFields(action: Action.SetTimer, variables: List<VariableDescriptor>, onChange: (Action) -> Unit) {
    NumberEditor(action.seconds.toString(), "倒计时秒数（1–86400）", 1L..86400L) {
        onChange(action.copy(seconds = it.toIntOrNull() ?: -1))
    }
    QuickPresetRow(listOf(60 to "1 分钟", 300 to "5 分钟", 900 to "15 分钟", 1500 to "25 分钟番茄钟", 3600 to "1 小时"), action.seconds) {
        onChange(action.copy(seconds = it))
    }
    TemplateTextField(
        value = action.message,
        onChange = { onChange(action.copy(message = it)) },
        label = "倒计时标签（可选，支持变量）",
        variables = variables,
        singleLine = true,
        error = if (action.message.length > 200) "倒计时标签最多 200 字" else null,
    )
    Row(
        Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp)
            .toggleable(value = action.skipUi, enabled = LocalEditorEnabled.current, role = Role.Switch) {
                onChange(action.copy(skipUi = it))
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("直接启动（尽量跳过确认界面）", style = MaterialTheme.typography.titleSmall)
            FieldHint("调用系统时钟创建并开始倒计时。")
        }
        Switch(action.skipUi, onCheckedChange = null, enabled = LocalEditorEnabled.current)
    }
}

@Composable
private fun OpenDeepLinkFields(action: Action.OpenDeepLink, variables: List<VariableDescriptor>, onChange: (Action) -> Unit) {
    var pickerOpen by remember { mutableStateOf(false) }
    TemplateTextField(
        value = action.uri,
        onChange = { onChange(action.copy(uri = it)) },
        label = "深度链接 URI（如 weixin://、alipays://、amapuri://）",
        variables = variables,
        singleLine = true,
        error = if (action.uri.isBlank()) "请填写深度链接 URI" else null,
    )
    EditorTextField(
        value = action.packageName,
        onChange = { onChange(action.copy(packageName = it.trim())) },
        label = "限定目标应用包名（可选，留空由系统匹配）",
        singleLine = true,
        error = if (action.packageName.isNotEmpty() && !enhancedPackageRegex.matches(action.packageName)) "包名格式无效" else null,
    )
    OutlinedButton(onClick = { pickerOpen = true }, enabled = LocalEditorEnabled.current, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
        Icon(Icons.Default.Apps, null)
        Spacer(Modifier.width(6.dp))
        Text("选择指定应用（可选）")
    }
    FieldHint("支持任意合法自定义协议（禁止 file://），可用于直达应用内指定页面；后台触发需悬浮窗权限。")
    if (pickerOpen) {
        AppPickerDialog(
            selectedPackage = action.packageName,
            onSelect = { pkg -> onChange(action.copy(packageName = pkg)); pickerOpen = false },
            onDismiss = { pickerOpen = false },
        )
    }
}
