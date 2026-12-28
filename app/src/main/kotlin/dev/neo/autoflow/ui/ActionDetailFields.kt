package dev.neo.autoflow.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.ActionGuard
import dev.neo.autoflow.core.AppLaunchMode
import dev.neo.autoflow.core.AudioStream
import dev.neo.autoflow.core.BranchOperator
import dev.neo.autoflow.core.DeviceCondition
import dev.neo.autoflow.core.HttpMethod
import dev.neo.autoflow.core.LoopMode
import dev.neo.autoflow.core.MediaCommand
import dev.neo.autoflow.core.RingerMode
import dev.neo.autoflow.core.StopScope
import dev.neo.autoflow.core.TextOperation
import dev.neo.autoflow.core.TimeoutBehavior
import dev.neo.autoflow.core.TorchMode
import dev.neo.autoflow.core.label
import dev.neo.autoflow.core.listItems
import dev.neo.autoflow.core.validVariableName
import dev.neo.autoflow.core.validationErrors
import kotlin.math.roundToInt

private val packageRegex = Regex("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)+")
private val branchVariableRegex = Regex("[A-Za-z_][A-Za-z0-9_]{0,63}")
private val requestValidationBase = dev.neo.autoflow.core.Automation(id = "editor-validation")

internal fun Action.withGuard(guard: ActionGuard?): Action = when (this) {
    is Action.Notify -> copy(guard = guard)
    is Action.Wait -> copy(guard = guard)
    is Action.Vibrate -> copy(guard = guard)
    is Action.HttpRequest -> copy(guard = guard)
    is Action.SetVariable -> copy(guard = guard)
    is Action.Branch -> copy(guard = guard)
    is Action.Loop -> copy(guard = guard)
    is Action.WaitUntil -> copy(guard = guard)
    is Action.Stop -> copy(guard = guard)
    is Action.RingerMode -> copy(guard = guard)
    is Action.MediaVolume -> copy(guard = guard)
    is Action.ScreenBrightness -> copy(guard = guard)
    is Action.Toast -> copy(guard = guard)
    is Action.ClipboardCopy -> copy(guard = guard)
    is Action.LaunchApp -> copy(guard = guard)
    is Action.OpenUrl -> copy(guard = guard)
    is Action.Torch -> copy(guard = guard)
    is Action.MediaControl -> copy(guard = guard)
    is Action.MathEval -> copy(guard = guard)
    is Action.VariableClear -> copy(guard = guard)
    is Action.Goto -> copy(guard = guard)
    is Action.SetGlobalVariable -> copy(guard = guard)
    is Action.ClearGlobalVariable -> copy(guard = guard)
    is Action.PerformTask -> copy(guard = guard)
    is Action.Return -> copy(guard = guard)
    is Action.JsonExtract -> copy(guard = guard)
    is Action.TextTransform -> copy(guard = guard)
    is Action.StreamVolume -> copy(guard = guard)
    is Action.AutoBrightness -> copy(guard = guard)
    is Action.ScreenTimeout -> copy(guard = guard)
    is Action.ShareText -> copy(guard = guard)
    is Action.BatteryRead -> copy(guard = guard)
    is Action.WifiRead -> copy(guard = guard)
    is Action.ArrayOp -> copy(guard = guard)
    is Action.RegexExtract -> copy(guard = guard)
    is Action.Beep -> copy(guard = guard)
    is Action.Say -> copy(guard = guard)
    is Action.ClipboardRead -> copy(guard = guard)
    is Action.FileWrite -> copy(guard = guard)
    is Action.FileRead -> copy(guard = guard)
    is Action.DndMode -> copy(guard = guard)
    is Action.CloseApp -> copy(guard = guard)
    is Action.GoHome -> copy(guard = guard)
    is Action.OpenSystemSettings -> copy(guard = guard)
    is Action.CancelNotifications -> copy(guard = guard)
    is Action.SetAlarm -> copy(guard = guard)
    is Action.SetTimer -> copy(guard = guard)
    is Action.DialNumber -> copy(guard = guard)
    is Action.OpenDeepLink -> copy(guard = guard)
    is Action.WaitRandom -> copy(guard = guard)
    is Action.RandomNumber -> copy(guard = guard)
    is Action.FormatDateTime -> copy(guard = guard)
    is Action.DeviceInfoRead -> copy(guard = guard)
    is Action.FileDelete -> copy(guard = guard)
    is Action.ScreenRotation -> copy(guard = guard)
    is Action.ToggleWifi -> copy(guard = guard)
    is Action.ToggleBluetooth -> copy(guard = guard)
    is Action.ToggleMobileData -> copy(guard = guard)
    is Action.ToggleAirplaneMode -> copy(guard = guard)
    is Action.ToggleLocation -> copy(guard = guard)
    is Action.ToggleDarkMode -> copy(guard = guard)
    is Action.TogglePowerSaver -> copy(guard = guard)
    is Action.ToggleNfc -> copy(guard = guard)
    is Action.GlobalKeyEvent -> copy(guard = guard)
    is Action.AppEnableState -> copy(guard = guard)
    is Action.SystemSettingWrite -> copy(guard = guard)
}

internal fun Action.withCommon(stepLabel: String? = this.stepLabel, continueAfterError: Boolean = this.continueAfterError): Action = when (this) {
    is Action.Notify -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.Wait -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.Vibrate -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.HttpRequest -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.SetVariable -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.Branch -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.Loop -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.WaitUntil -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.Stop -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.RingerMode -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.MediaVolume -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.ScreenBrightness -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.Toast -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.ClipboardCopy -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.LaunchApp -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.OpenUrl -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.Torch -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.MediaControl -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.MathEval -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.VariableClear -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.Goto -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.SetGlobalVariable -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.ClearGlobalVariable -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.PerformTask -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.Return -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.JsonExtract -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.TextTransform -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.StreamVolume -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.AutoBrightness -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.ScreenTimeout -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.ShareText -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.BatteryRead -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.WifiRead -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.ArrayOp -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.RegexExtract -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.Beep -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.Say -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.ClipboardRead -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.FileWrite -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.FileRead -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.DndMode -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.CloseApp -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.GoHome -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.OpenSystemSettings -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.CancelNotifications -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.SetAlarm -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.SetTimer -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.DialNumber -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.OpenDeepLink -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.WaitRandom -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.RandomNumber -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.FormatDateTime -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.DeviceInfoRead -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.FileDelete -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.ScreenRotation -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.ToggleWifi -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.ToggleBluetooth -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.ToggleMobileData -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.ToggleAirplaneMode -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.ToggleLocation -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.ToggleDarkMode -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.TogglePowerSaver -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.ToggleNfc -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.GlobalKeyEvent -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.AppEnableState -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
    is Action.SystemSettingWrite -> copy(stepLabel = stepLabel, continueAfterError = continueAfterError)
}

internal fun actionPreviewSummary(action: Action): String = buildString {
    val body = when (action) {
        is Action.Notify -> action.title.ifBlank { "未填标题" }
        is Action.Wait -> "等待 ${action.seconds} 秒"
        is Action.Vibrate -> "振动 ${action.milliseconds} 毫秒"
        is Action.HttpRequest -> "${action.method.name} · ${if (action.url.isBlank()) "未填地址" else "HTTPS"}"
        is Action.SetVariable -> "${action.name} = ${action.value.take(24).ifBlank { "空文本" }}"
        is Action.Branch -> if (action.operator in setOf(BranchOperator.IS_SET, BranchOperator.IS_NOT_SET)) {
            "如果 ${action.variable} ${action.operator.label()}"
        } else {
            "如果 ${action.variable} ${action.operator.label()} ${action.equals.take(16)}"
        }
        is Action.Loop -> if (action.mode == LoopMode.COUNT) "重复 ${action.count} 次" else "遍历 ${action.listItems().size} 项"
        is Action.WaitUntil -> "最长等待 ${action.timeoutSeconds} 秒"
        is Action.Stop -> if (action.scope == StopScope.FLOW) "结束整个流程" else "结束本次循环"
        is Action.RingerMode -> "切换为${action.mode.label()}"
        is Action.MediaVolume -> "设为 ${action.percent}%"
        is Action.ScreenBrightness -> "设为 ${action.percent}%"
        is Action.Toast -> action.message.take(24).ifBlank { "未填内容" }
        is Action.ClipboardCopy -> if (action.text.isEmpty()) "空文本" else "共 ${action.text.length} 字符"
        is Action.LaunchApp -> if (action.packageName.isBlank()) "未选择应用" else "${action.packageName} · ${action.launchMode.label()}"
        is Action.OpenUrl -> if (action.url.isBlank() || action.url == "https://") "未填地址" else "HTTPS 网页"
        is Action.Torch -> "手电筒：${action.mode.label()}"
        is Action.MediaControl -> action.command.label()
        is Action.MathEval -> "${action.expression.take(20)} → ${action.saveAs}"
        is Action.VariableClear -> "清除 ${action.name}"
        is Action.Goto -> "跳转到「${action.targetLabel.ifBlank { "未选标签" }}」"
        is Action.SetGlobalVariable -> "全局 ${action.name} = ${action.value.take(18).ifBlank { "空文本" }}"
        is Action.ClearGlobalVariable -> "清除全局 ${action.name}"
        is Action.PerformTask -> "子任务 ${action.targetAutomationId.take(12).ifBlank { "未选择" }}"
        is Action.Return -> "返回 ${action.value.take(20).ifBlank { "空文本" }}"
        is Action.JsonExtract -> "${action.path.ifBlank { "未填路径" }} → ${action.saveAs}"
        is Action.TextTransform -> "${action.operation.label()} → ${action.saveAs}"
        is Action.StreamVolume -> "${action.stream.label()} ${action.percent}%"
        is Action.AutoBrightness -> if (action.enabled) "开启自动亮度" else "关闭自动亮度"
        is Action.ScreenTimeout -> "息屏时间 ${action.seconds} 秒"
        is Action.ShareText -> if (action.text.isBlank()) "未填分享内容" else "分享 ${action.text.length} 字"
        is Action.BatteryRead -> listOfNotNull(action.saveLevelAs.ifBlank { null }, action.saveChargingAs.ifBlank { null }).joinToString(" / ")
        is Action.WifiRead -> "保存到 ${action.saveConnectedAs}"
        is Action.ArrayOp -> "${action.arrayVar} · ${action.operation.label()}"
        is Action.RegexExtract -> "/${action.pattern.take(16)}/ → ${action.saveAs}"
        is Action.Beep -> "${action.tone.label()} · ${action.durationMillis}ms"
        is Action.Say -> action.text.take(20).ifBlank { "未填播报文本" }
        is Action.ClipboardRead -> "保存到 ${action.saveAs}"
        is Action.FileWrite -> "${if (action.append) "追加" else "写入"} ${action.fileName}"
        is Action.FileRead -> "${action.fileName} → ${action.saveAs}"
        is Action.DndMode -> action.filter.label()
        is Action.CloseApp -> if (action.packageName.isBlank()) "未选择应用" else "${action.packageName} · ${action.method.label()}"
        is Action.GoHome -> "返回系统桌面"
        is Action.OpenSystemSettings -> action.target.label()
        is Action.CancelNotifications -> "清除默行已发通知"
        is Action.SetAlarm -> "%02d:%02d".format(action.hour, action.minute) + if (action.message.isNotBlank()) " · ${action.message.take(16)}" else ""
        is Action.SetTimer -> "${action.seconds} 秒" + if (action.message.isNotBlank()) " · ${action.message.take(16)}" else ""
        is Action.DialNumber -> action.phoneNumber.ifBlank { "未填号码" }
        is Action.OpenDeepLink -> action.uri.take(28).ifBlank { "未填链接" }
        is Action.WaitRandom -> "${action.minSeconds}–${action.maxSeconds} 秒"
        is Action.RandomNumber -> "${action.min}–${action.max} → ${action.saveAs}"
        is Action.FormatDateTime -> "${action.format.take(20)} → ${action.saveAs}"
        is Action.DeviceInfoRead -> listOf(action.saveModelAs, action.saveAndroidVersionAs, action.saveNetworkTypeAs, action.saveVolumeAs).filter { it.isNotEmpty() }.joinToString(" / ")
        is Action.FileDelete -> "删除 ${action.fileName}"
        is Action.ScreenRotation -> if (action.enabled) "开启自动旋转" else "锁定屏幕方向"
        is Action.ToggleWifi -> if (action.enabled) "开启 Wi-Fi" else "关闭 Wi-Fi"
        is Action.ToggleBluetooth -> if (action.enabled) "开启蓝牙" else "关闭蓝牙"
        is Action.ToggleMobileData -> if (action.enabled) "开启移动数据" else "关闭移动数据"
        is Action.ToggleAirplaneMode -> if (action.enabled) "开启飞行模式" else "关闭飞行模式"
        is Action.ToggleLocation -> if (action.enabled) "开启定位" else "关闭定位"
        is Action.ToggleDarkMode -> action.mode.label()
        is Action.TogglePowerSaver -> if (action.enabled) "开启省电模式" else "关闭省电模式"
        is Action.ToggleNfc -> if (action.enabled) "开启 NFC" else "关闭 NFC"
        is Action.GlobalKeyEvent -> action.key.label()
        is Action.AppEnableState -> "${if (action.enabled) "启用" else "冻结"} ${action.packageName.ifBlank { "未选应用" }}"
        is Action.SystemSettingWrite -> "${action.namespace.label()}/${action.key.ifBlank { "未填键" }} = ${action.value}"
    }
    append(body)
    if (!action.stepLabel.isNullOrEmpty()) append(" · 标签:${action.stepLabel}")
    if (action.guard != null) append(" · 含条件")
    if (action.continueAfterError) append(" · 出错继续")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ActionSpecificFields(
    action: Action,
    inLoop: Boolean,
    variables: List<VariableDescriptor>,
    siblingLabels: List<String>,
    availableTasks: List<Pair<String, String>> = emptyList(),
    onChange: (Action) -> Unit,
) {
    when (action) {
        is Action.Notify -> {
            TemplateTextField(action.title, { onChange(action.copy(title = it)) }, "通知标题", variables, singleLine = true,
                error = if (action.title.isBlank() || action.title.length > 200) "标题须为 1–200 字" else null)
            TemplateTextField(action.body, { onChange(action.copy(body = it)) }, "通知正文", variables,
                error = if (action.body.length > 4000) "正文最多 4000 字" else null)
        }
        is Action.Wait -> {
            NumberEditor(action.seconds.toString(), "等待秒数（1–300）", 1L..300L) { onChange(action.copy(seconds = it.toLongOrNull() ?: -1)) }
            QuickPresetRow(listOf(5L to "5 秒", 15L to "15 秒", 30L to "30 秒", 60L to "1 分钟"), action.seconds) {
                onChange(action.copy(seconds = it))
            }
        }
        is Action.Vibrate -> {
            NumberEditor(action.milliseconds.toString(), "振动毫秒（1–5000）", 1L..5000L) { onChange(action.copy(milliseconds = it.toLongOrNull() ?: -1)) }
            QuickPresetRow(listOf(100L to "100ms", 300L to "300ms", 500L to "500ms", 1000L to "1 秒"), action.milliseconds) {
                onChange(action.copy(milliseconds = it))
            }
        }
        is Action.HttpRequest -> HttpFields(action, variables, onChange)
        is Action.SetVariable -> {
            StatusPill("局部变量 · 仅本次运行有效", PillTone.ACCENT)
            VariableNameField(
                value = action.name,
                onChange = { onChange(action.copy(name = it)) },
                label = "变量名",
                variables = variables,
                onlyWritable = true,
                error = if (!validVariableName(action.name)) "使用英文、数字或下划线，不能覆盖 task、time、date" else null,
            )
            QuickPresetRow(listOf("message" to "message", "status" to "status", "count" to "count", "note" to "note"), action.name) {
                onChange(action.copy(name = it))
            }
            TemplateTextField(action.value, { onChange(action.copy(value = it)) }, "变量值", variables,
                error = if (action.value.length > 65536) "变量值最多 65536 字符" else null)
            if (validVariableName(action.name)) {
                Text("后续在任意文本框点右侧变量图标即可引用：\${${action.name}}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
        is Action.Branch -> {
            val preview = if (action.operator in setOf(BranchOperator.IS_SET, BranchOperator.IS_NOT_SET)) {
                "如果 \${${action.variable.ifBlank { "?" }}} ${action.operator.label()}"
            } else {
                "如果 \${${action.variable.ifBlank { "?" }}} ${action.operator.label()} 「${action.equals.take(18)}」"
            }
            StatusPill(preview, PillTone.ACCENT)
            VariableNameField(
                value = action.variable,
                onChange = { onChange(action.copy(variable = it)) },
                label = "比较变量",
                variables = variables,
                onlyWritable = false,
                error = if (!branchVariableRegex.matches(action.variable)) "使用英文开头或下划线的变量名，最多 64 字符" else null,
            )
            FlowChoice("判断方式", action.operator, BranchOperator.entries.map { it to it.label() }) { onChange(action.copy(operator = it)) }
            if (action.operator !in setOf(BranchOperator.IS_SET, BranchOperator.IS_NOT_SET)) {
                val valueLabel = when (action.operator) {
                    BranchOperator.EQUALS -> "等于（完整字符串比较）"
                    BranchOperator.NOT_EQUALS -> "不等于（完整字符串比较）"
                    BranchOperator.CONTAINS -> "包含文本"
                    BranchOperator.NOT_CONTAINS -> "不包含文本"
                    BranchOperator.REGEX_MATCH -> "正则表达式（最多 256 字符）"
                    BranchOperator.LESS_THAN -> "小于（数值）"
                    BranchOperator.GREATER_THAN -> "大于（数值）"
                    else -> "比较值"
                }
                TemplateTextField(action.equals, { onChange(action.copy(equals = it)) }, valueLabel, variables,
                    error = if (action.equals.length > 65536) "比较值最多 65536 字符" else null)
            }
        }
        is Action.Loop -> {
            FlowChoice("如何重复", action.mode, listOf(LoopMode.COUNT to "按次数", LoopMode.LIST to "按列表")) { onChange(action.copy(mode = it)) }
            if (action.mode == LoopMode.COUNT) NumberEditor(action.count.toString(), "循环次数（1–100）", 1L..100L) { onChange(action.copy(count = it.toIntOrNull() ?: -1)) }
            else EditorTextField(action.items, { onChange(action.copy(items = it)) }, "循环列表（每行一项）",
                error = if (action.items.length > 65536) "列表最多 65536 字符" else if (action.listItems().size !in 1..100) "请输入 1–100 个非空项，每行一项" else null)
            VariableNameField(action.variable, { onChange(action.copy(variable = it)) }, "循环变量名（可选）", variables, onlyWritable = true,
                error = if (action.variable.isNotEmpty() && !validVariableName(action.variable)) "使用英文、数字或下划线，不能覆盖 task、time、date" else null)
            FieldHint("每轮把轮次（从 1 开始）或当前列表项写入变量；空白行不执行。循环内至少一个动作，与分支合计最多嵌套 8 层、全树 200 个动作；运行记录最多 200 步，预留最后一步报告超限。")
            if (action.body.isEmpty()) Text("循环内请至少添加一个动作", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        is Action.WaitUntil -> {
            FlowChoice("条件", action.condition, listOf(DeviceCondition.CHARGING to "正在充电", DeviceCondition.NOT_CHARGING to "未在充电", DeviceCondition.WIFI_CONNECTED to "Wi-Fi 已连接", DeviceCondition.WIFI_DISCONNECTED to "Wi-Fi 未连接", DeviceCondition.BATTERY_AT_LEAST to "电量至少 N%")) { onChange(action.copy(condition = it)) }
            if (action.condition == DeviceCondition.BATTERY_AT_LEAST) {
                NumberEditor(action.minimumBattery.toString(), "电量至少（0–100%）", 0L..100L) { onChange(action.copy(minimumBattery = it.toIntOrNull() ?: -1)) }
                PercentageSlider(action.minimumBattery, "等待条件电量滑块") { onChange(action.copy(minimumBattery = it)) }
            }
            NumberEditor(action.intervalSeconds.toString(), "检查间隔秒数（1–60）", 1L..60L) { onChange(action.copy(intervalSeconds = it.toLongOrNull() ?: -1)) }
            NumberEditor(action.timeoutSeconds.toString(), "最长等待秒数（1–300）", 1L..300L) { onChange(action.copy(timeoutSeconds = it.toLongOrNull() ?: -1)) }
            FlowChoice("超时后", action.onTimeout, listOf(TimeoutBehavior.END to "结束流程", TimeoutBehavior.CONTINUE to "继续下一步")) { onChange(action.copy(onTimeout = it)) }
            FieldHint("立即检查，未成立时按间隔重查。单次最多等待 300 秒，所有等待配置合计最多 420 秒，整次运行仍限 8 分钟；取消会立即停止等待。Wi-Fi 指当前网络，不保证可访问互联网。")
        }
        is Action.Stop -> {
            FlowChoice("范围", action.scope, listOf(StopScope.FLOW to "结束整个流程", StopScope.LOOP to "结束本次循环")) { onChange(action.copy(scope = it)) }
            if (action.scope == StopScope.LOOP && !inLoop) Text("结束本次循环只能放在循环内", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        is Action.RingerMode -> {
            Text("将切换为${action.mode.label()}", style = MaterialTheme.typography.titleSmall)
            FlowChoice("铃声模式", action.mode, RingerMode.entries.map { it to it.label() }) { onChange(action.copy(mode = it)) }
            FieldHint("需要勿扰权限；未允许时此步失败并停止。可到设置页授权。")
        }
        is Action.MediaVolume -> {
            Text("媒体音量 · ${action.percent}%", style = MaterialTheme.typography.titleSmall)
            NumberEditor(action.percent.toString(), "媒体音量（0–100%）", 0L..100L) { onChange(action.copy(percent = it.toIntOrNull() ?: -1)) }
            PercentageSlider(action.percent, "媒体音量滑块") { onChange(action.copy(percent = it)) }
            FieldHint("无需权限，按设备媒体音量档位取最近值；系统拒绝时失败并停止。")
        }
        is Action.ScreenBrightness -> {
            Text("屏幕亮度 · ${action.percent}%", style = MaterialTheme.typography.titleSmall)
            NumberEditor(action.percent.toString(), "屏幕亮度（0–100%）", 0L..100L) { onChange(action.copy(percent = it.toIntOrNull() ?: -1)) }
            PercentageSlider(action.percent, "屏幕亮度滑块") { onChange(action.copy(percent = it)) }
            FieldHint("需要修改系统设置的权限；切换为手动亮度后设置系统亮度，未允许时此步失败并停止。")
        }
        is Action.Toast -> {
            TemplateTextField(action.message, { onChange(action.copy(message = it)) }, "轻提示内容", variables, error = if (action.message.isBlank() || action.message.length > 500) "轻提示内容须为 1–500 字" else null)
            Row(
                Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp)
                    .toggleable(value = action.longDuration, enabled = LocalEditorEnabled.current, role = Role.Switch) {
                        onChange(action.copy(longDuration = it))
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("较长停留时间", Modifier.weight(1f))
                Switch(action.longDuration, onCheckedChange = null, enabled = LocalEditorEnabled.current)
            }
            Text("无需通知权限；以系统轻提示展示，内容不写入运行记录。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.ClipboardCopy -> {
            TemplateTextField(action.text, { onChange(action.copy(text = it)) }, "要复制的文本", variables, error = if (action.text.length > 65536) "剪贴板文本不能超过 65536 字符" else null)
            Text("写入系统剪贴板；复制的原文不会记录到运行日志。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.LaunchApp -> {
            var pickerOpen by rememberSaveable { mutableStateOf(false) }
            val context = LocalContext.current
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
            EditorTextField(action.packageName, { onChange(action.copy(packageName = it.trim())) }, "应用包名", singleLine = true,
                error = if (!packageRegex.matches(action.packageName) || action.packageName.length > 256) "请选择有效的应用包名（如 com.example.app）" else null)
            OutlinedButton(onClick = { pickerOpen = true }, enabled = LocalEditorEnabled.current, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
                Icon(Icons.Default.Apps, null)
                Spacer(Modifier.width(6.dp))
                Text("从已安装应用选择")
            }
            FieldLabel("启动任务栈模式")
            ChipFlowRow {
                AppLaunchMode.entries.forEach { mode ->
                    AutoFlowChoiceChip(
                        selected = action.launchMode == mode,
                        onClick = { onChange(action.copy(launchMode = mode)) },
                        label = mode.label(),
                        enabled = LocalEditorEnabled.current,
                    )
                }
            }
            FieldHint(
                when (action.launchMode) {
                    AppLaunchMode.NORMAL -> "默认复用栈：应用已在后台时直接切回原任务栈，否则新开。"
                    AppLaunchMode.NEW_TASK -> "独立新任务栈（MULTIPLE_TASK + NEW_DOCUMENT）：强制在独立任务栈中启动，与原实例分离。"
                    AppLaunchMode.CLEAR_TASK -> "重建并清空栈（CLEAR_TASK）：先清掉该应用旧页面栈，再从首页全新启动。"
                    AppLaunchMode.EXCLUDE_RECENTS -> "无痕独立栈（EXCLUDE_FROM_RECENTS）：独立启动且不保留在系统“最近任务”列表中。"
                },
            )
            FieldHint("定时或后台启动应用需要“悬浮窗（显示在其他应用上层）”权限；小米/OPPO/vivo/华为还需在应用系统信息中开启“后台弹出界面”。")
            if (pickerOpen) {
                AppPickerDialog(
                    selectedPackage = action.packageName,
                    onSelect = { pkg -> onChange(action.copy(packageName = pkg)); pickerOpen = false },
                    onDismiss = { pickerOpen = false },
                )
            }
        }
        is Action.OpenUrl -> {
            val openUrlErrors = remember(action) { requestValidationBase.copy(actions = listOf(action)).validationErrors() }
            TemplateTextField(action.url, { onChange(action.copy(url = it)) }, "HTTPS 网页地址", variables, singleLine = true, error = openUrlErrors.firstOrNull { it.contains("HTTPS") })
            Text("使用系统默认浏览器打开 HTTPS 链接；定时后台打开需授予悬浮窗权限，URL 不写入运行记录。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.Torch -> {
            Text("手电筒 · ${action.mode.label()}", style = MaterialTheme.typography.bodyMedium)
            FlowChoice("手电筒模式", action.mode, TorchMode.entries.map { it to it.label() }) { onChange(action.copy(mode = it)) }
            Text("无需相机权限；无闪光灯硬件或相机正被占用时此步失败。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.MediaControl -> {
            Text("媒体控制 · ${action.command.label()}", style = MaterialTheme.typography.bodyMedium)
            FlowChoice("媒体指令", action.command, MediaCommand.entries.map { it to it.label() }) { onChange(action.copy(command = it)) }
            Text("向当前系统活跃媒体会话发送按键事件；无需特殊权限。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.MathEval -> {
            TemplateTextField(action.expression, { onChange(action.copy(expression = it)) }, "数学表达式（支持变量）", variables, singleLine = true,
                error = if (action.expression.isBlank() || action.expression.length > 4096) "数学表达式须为 1–4096 字符" else null)
            VariableNameField(action.saveAs, { onChange(action.copy(saveAs = it)) }, "结果保存到变量", variables, onlyWritable = true,
                error = if (!validVariableName(action.saveAs)) "使用英文、数字或下划线，不能覆盖 task、time、date" else null)
            Text("支持 + - * / % ^、括号及常见函数；展开变量后按 10 位小数 HALF_UP 舍入写入变量。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.VariableClear -> {
            VariableNameField(action.name, { onChange(action.copy(name = it)) }, "要清除的变量名", variables, onlyWritable = true,
                error = if (!validVariableName(action.name)) "使用英文、数字或下划线，不能清除内置变量" else null)
            Text("从本次运行作用域移除该变量；之后引用将视为未定义。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.Goto -> {
            EditorTextField(action.targetLabel, { onChange(action.copy(targetLabel = it)) }, "目标步骤标签", singleLine = true,
                error = when {
                    action.targetLabel.isEmpty() || action.targetLabel.length > 120 -> "请填写要跳转的目标标签"
                    action.targetLabel !in siblingLabels -> "当前列表中找不到标签「${action.targetLabel}」"
                    else -> null
                })
            if (siblingLabels.isNotEmpty()) {
                ChipFlowRow {
                    siblingLabels.forEach { target ->
                        AutoFlowChoiceChip(
                            selected = action.targetLabel == target,
                            onClick = { onChange(action.copy(targetLabel = target)) },
                            label = target,
                            enabled = LocalEditorEnabled.current,
                        )
                    }
                }
            } else {
                FieldHint("请先在目标动作的“高级选项”中设置步骤标签。")
            }
            Text("在同一动作列表内跳转到对应标签；仍受单次运行 200 步记录上限保护，防止死循环。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.SetGlobalVariable -> {
            StatusPill("全局变量 · 跨自动化永久保存", PillTone.POSITIVE)
            VariableNameField(action.name, { onChange(action.copy(name = it)) }, "全局变量名", variables, onlyWritable = true,
                error = if (!validVariableName(action.name)) "使用英文、数字或下划线，不能覆盖 task、time、date" else null)
            TemplateTextField(action.value, { onChange(action.copy(value = it)) }, "全局变量值", variables, error = if (action.value.length > 65536) "变量值最多 65536 字符" else null)
            if (validVariableName(action.name)) {
                Text("后续在任意规则中可引用：\${${action.name}}（同名局部变量优先，值不写入运行日志）", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
        is Action.ClearGlobalVariable -> {
            VariableNameField(action.name, { onChange(action.copy(name = it)) }, "要清除的全局变量名", variables, onlyWritable = true,
                error = if (!validVariableName(action.name)) "使用英文、数字或下划线，不能清除内置变量" else null)
            Text("从持久化全局变量表中移除该变量。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.PerformTask -> {
            var open by remember { mutableStateOf(false) }
            val currentName = availableTasks.firstOrNull { it.first == action.targetAutomationId }?.second
                ?: if (action.targetAutomationId.isBlank()) "选择目标子任务" else "已选ID：${action.targetAutomationId.take(12)}…"
            OutlinedButton(onClick = { open = true }, enabled = LocalEditorEnabled.current && availableTasks.isNotEmpty(), modifier = Modifier.sizeIn(minHeight = 48.dp)) {
                Text("目标子任务：$currentName")
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp))
            }
            if (open) {
                SelectionBottomSheet(
                    title = "选择目标子任务",
                    subtitle = "子任务将在独立局部变量作用域运行，共享全局变量",
                    options = availableTasks.map { (taskId, taskName) -> SelectionOption(taskId, taskName, "ID: ${taskId.take(12)}") },
                    selected = action.targetAutomationId,
                    searchable = availableTasks.size > 6,
                    onSelect = { onChange(action.copy(targetAutomationId = it)) },
                    onDismiss = { open = false },
                )
            }
            if (availableTasks.isEmpty()) {
                Text("暂无可调用的其他已保存自动化；请先保存至少一条子任务。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            TemplateTextField(action.param1, { onChange(action.copy(param1 = it)) }, "参数 1（可选，子任务内为 \${par1}）", variables, error = if (action.param1.length > 65536) "参数最多 65536 字符" else null)
            TemplateTextField(action.param2, { onChange(action.copy(param2 = it)) }, "参数 2（可选，子任务内为 \${par2}）", variables, error = if (action.param2.length > 65536) "参数最多 65536 字符" else null)
            VariableNameField(action.returnTo, { onChange(action.copy(returnTo = it)) }, "返回值保存到变量（可选）", variables, onlyWritable = true,
                error = if (action.returnTo.isNotEmpty() && !validVariableName(action.returnTo)) "返回值变量名不合法" else null)
            Text("子任务在独立局部变量作用域运行，共享全局变量，最多嵌套 8 层。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.Return -> {
            TemplateTextField(action.value, { onChange(action.copy(value = it)) }, "返回给调用方的值", variables, error = if (action.value.length > 65536) "返回值最多 65536 字符" else null)
            Text("结束当前子任务并将展开后的值返回给调用方的返回变量；顶层任务中执行将直接正常结束流程。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.JsonExtract -> {
            TemplateTextField(action.source, { onChange(action.copy(source = it)) }, "JSON 来源文本（如 \${response}）", variables, error = if (action.source.length > 65536) "JSON 输入不能超过 65536 字符" else null)
            TemplateTextField(action.path, { onChange(action.copy(path = it)) }, "字段路径（如 data.items[0].title）", variables, singleLine = true,
                error = if (action.path.isBlank() || action.path.length > 512) "请填写有效的 JSON 路径" else null)
            VariableNameField(action.saveAs, { onChange(action.copy(saveAs = it)) }, "提取结果保存到变量", variables, onlyWritable = true,
                error = if (!validVariableName(action.saveAs)) "变量名不合法" else null)
            Text("按点号与数组下标提取 JSON 字段；对象或数组转为 JSON 文本，null 转为空文本，路径不存在时此步失败。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.TextTransform -> {
            FlowChoice("处理方式", action.operation, TextOperation.entries.map { it to it.label() }) { onChange(action.copy(operation = it)) }
            TemplateTextField(action.source, { onChange(action.copy(source = it)) }, "输入文本（支持变量）", variables, error = if (action.source.length > 65536) "输入文本最多 65536 字符" else null)
            when (action.operation) {
                TextOperation.REPLACE -> {
                    TemplateTextField(action.argument, { onChange(action.copy(argument = it)) }, "查找文本", variables, singleLine = true,
                        error = if (action.argument.isEmpty()) "查找文本不能为空" else null)
                    TemplateTextField(action.replacement, { onChange(action.copy(replacement = it)) }, "替换为", variables, singleLine = true)
                }
                TextOperation.SUBSTRING -> {
                    TemplateTextField(action.argument, { onChange(action.copy(argument = it)) }, "起止索引（如 0,10 或 2）", variables, singleLine = true)
                }
                TextOperation.SPLIT_PICK -> {
                    TemplateTextField(action.argument, { onChange(action.copy(argument = it)) }, "分隔符（如 ,）", variables, singleLine = true,
                        error = if (action.argument.isEmpty()) "分隔符不能为空" else null)
                    TemplateTextField(action.replacement, { onChange(action.copy(replacement = it)) }, "取第几项（从 1 开始）", variables, singleLine = true)
                }
                else -> Unit
            }
            VariableNameField(action.saveAs, { onChange(action.copy(saveAs = it)) }, "结果保存到变量", variables, onlyWritable = true,
                error = if (!validVariableName(action.saveAs)) "变量名不合法" else null)
        }
        is Action.StreamVolume -> {
            FlowChoice("音频通道", action.stream, AudioStream.entries.map { it to it.label() }) { onChange(action.copy(stream = it)) }
            NumberEditor(action.percent.toString(), "${action.stream.label()}（0–100%）", 0L..100L) { onChange(action.copy(percent = it.toIntOrNull() ?: -1)) }
            PercentageSlider(action.percent, "${action.stream.label()}滑块") { onChange(action.copy(percent = it)) }
            Text("将铃声或通知通道设为 0% 需要勿扰权限；其余通道通常无需额外权限。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.AutoBrightness -> {
            Row(
                Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp)
                    .toggleable(value = action.enabled, enabled = LocalEditorEnabled.current, role = Role.Switch) {
                        onChange(action.copy(enabled = it))
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("启用自动亮度", Modifier.weight(1f))
                Switch(action.enabled, onCheckedChange = null, enabled = LocalEditorEnabled.current)
            }
            Text("需要修改系统设置的权限；未允许时此步失败并停止。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.ScreenTimeout -> {
            NumberEditor(action.seconds.toString(), "息屏时间秒数（15–1800）", 15L..1800L) { onChange(action.copy(seconds = it.toIntOrNull() ?: -1)) }
            QuickPresetRow(listOf(15 to "15 秒", 30 to "30 秒", 60 to "1 分钟", 120 to "2 分钟", 300 to "5 分钟", 600 to "10 分钟"), action.seconds) {
                onChange(action.copy(seconds = it))
            }
            Text("需要修改系统设置的权限；修改系统无操作熄屏超时并在写入后读回校验。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.ShareText -> {
            TemplateTextField(action.subject, { onChange(action.copy(subject = it)) }, "分享主题（可选）", variables, singleLine = true,
                error = if (action.subject.length > 200) "主题最多 200 字" else null)
            TemplateTextField(action.text, { onChange(action.copy(text = it)) }, "要分享的文本", variables,
                error = if (action.text.isBlank() || action.text.length > 65536) "分享内容须为 1–65536 字符" else null)
            Text("调起系统分享面板，定时后台调起需授予悬浮窗权限；分享文本不写入运行日志。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.BatteryRead -> {
            VariableNameField(action.saveLevelAs, { onChange(action.copy(saveLevelAs = it)) }, "电量百分比变量（可选）", variables, onlyWritable = true,
                error = if (action.saveLevelAs.isNotEmpty() && !validVariableName(action.saveLevelAs)) "变量名不合法" else null)
            VariableNameField(action.saveChargingAs, { onChange(action.copy(saveChargingAs = it)) }, "是否充电变量（可选，true/false）", variables, onlyWritable = true,
                error = if (action.saveChargingAs.isNotEmpty() && !validVariableName(action.saveChargingAs)) "变量名不合法" else null)
            if (action.saveLevelAs.isEmpty() && action.saveChargingAs.isEmpty()) {
                Text("请至少填写一个保存结果的变量名", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Text("实时读取设备当前电量（0–100）和充电状态（true / false）供后续分支或通知使用。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.WifiRead -> {
            VariableNameField(action.saveConnectedAs, { onChange(action.copy(saveConnectedAs = it)) }, "Wi-Fi 连接状态变量（true/false）", variables, onlyWritable = true,
                error = if (!validVariableName(action.saveConnectedAs)) "变量名不合法" else null)
            Text("读取当前默认网络是否使用 Wi-Fi（true / false），不读取 SSID，无需位置权限。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.ArrayOp, is Action.RegexExtract, is Action.Beep, is Action.Say,
        is Action.ClipboardRead, is Action.FileWrite, is Action.FileRead, is Action.DndMode,
        is Action.CloseApp, is Action.GoHome, is Action.OpenSystemSettings, is Action.CancelNotifications,
        is Action.SetAlarm, is Action.SetTimer, is Action.DialNumber, is Action.OpenDeepLink,
        is Action.WaitRandom, is Action.RandomNumber, is Action.FormatDateTime, is Action.DeviceInfoRead,
        is Action.FileDelete, is Action.ScreenRotation,
        is Action.ToggleWifi, is Action.ToggleBluetooth, is Action.ToggleMobileData,
        is Action.ToggleAirplaneMode, is Action.ToggleLocation, is Action.ToggleDarkMode,
        is Action.TogglePowerSaver, is Action.ToggleNfc, is Action.GlobalKeyEvent,
        is Action.AppEnableState, is Action.SystemSettingWrite -> {
            ExtendedActionSpecificFields(action, variables, onChange)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ActionCommonOptions(action: Action, identity: String, onChange: (Action) -> Unit) {
    var expanded by rememberSaveable(identity) {
        mutableStateOf(!action.stepLabel.isNullOrEmpty() || action.continueAfterError)
    }
    Column {
        TextButton(
            onClick = { expanded = !expanded },
            enabled = LocalEditorEnabled.current,
            modifier = Modifier.sizeIn(minHeight = 48.dp).semantics { stateDescription = if (expanded) "已展开" else "已收起" },
        ) {
            val badge = buildList {
                if (!action.stepLabel.isNullOrEmpty()) add("标签：${action.stepLabel}")
                if (action.continueAfterError) add("出错继续")
            }.joinToString(" · ")
            Text(if (badge.isEmpty()) "高级选项（标签 / 出错继续）" else "高级选项 · $badge")
            ExpandChevron(expanded = expanded)
        }
        AnimatedVisibility(expanded, enter = AutoFlowMotion.expandEnter, exit = AutoFlowMotion.expandExit) {
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                EditorTextField(
                    value = action.stepLabel.orEmpty(),
                    onChange = { next -> onChange(action.withCommon(stepLabel = next.ifEmpty { null })) },
                    label = "步骤标签（可选，供跳转定位）",
                    singleLine = true,
                    error = if ((action.stepLabel?.length ?: 0) > 120) "步骤标签不能超过 120 字符" else null,
                )
                Row(
                    Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp)
                        .toggleable(value = action.continueAfterError, enabled = LocalEditorEnabled.current, role = Role.Switch) {
                            onChange(action.withCommon(continueAfterError = it))
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("出错后继续执行", style = MaterialTheme.typography.titleSmall)
                        Text("此步失败仍记录为失败，同时写入 \${err} / \${errmsg} 并继续后续动作。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(action.continueAfterError, onCheckedChange = null, enabled = LocalEditorEnabled.current)
                }
            }
        }
    }
}

@Composable
private fun HttpFields(action: Action.HttpRequest, variables: List<VariableDescriptor>, onChange: (Action) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, enabled = LocalEditorEnabled.current, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
        Text(action.method.name)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp))
    }
    if (open) {
        SelectionBottomSheet(
            title = "选择请求方法",
            options = HttpMethod.entries.map { method ->
                val hint = when (method) {
                    HttpMethod.GET -> "读取数据（不发送请求正文）"
                    HttpMethod.POST -> "提交或触发远端操作"
                    HttpMethod.PUT -> "全量更新资源"
                    HttpMethod.DELETE -> "删除远端资源"
                }
                SelectionOption(method, method.name, hint)
            },
            selected = action.method,
            searchable = false,
            onSelect = { onChange(action.copy(method = it)) },
            onDismiss = { open = false },
        )
    }
    val requestErrors = remember(action) { requestValidationBase.copy(actions = listOf(action)).validationErrors() }
    TemplateTextField(action.url, { onChange(action.copy(url = it)) }, "HTTPS 地址", variables, singleLine = true, error = requestErrors.firstOrNull { it.contains("HTTPS") })
    TemplateTextField(action.body, { onChange(action.copy(body = it)) }, "请求正文（GET 不发送）", variables, error = if (action.body.length > 65536) "正文最多 65536 字符" else null)
    VariableNameField(action.saveAs, { onChange(action.copy(saveAs = it)) }, "响应保存到变量（留空丢弃响应）", variables, onlyWritable = true,
        error = if (action.saveAs.isNotEmpty() && !validVariableName(action.saveAs)) "响应变量名不合法" else null)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> QuickPresetRow(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    ChipFlowRow {
        options.forEach { (value, label) ->
            AutoFlowChoiceChip(
                selected = selected == value,
                onClick = { onSelect(value) },
                label = label,
                enabled = LocalEditorEnabled.current,
            )
        }
    }
}

@Composable
internal fun PercentageSlider(value: Int, description: String, onChange: (Int) -> Unit) {
    val clamped = value.coerceIn(0, 100)
    Slider(
        value = clamped.toFloat(),
        onValueChange = { onChange(it.roundToInt().coerceIn(0, 100)) },
        valueRange = 0f..100f,
        enabled = LocalEditorEnabled.current,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "$description：$clamped%" },
    )
}

@Composable
internal fun <T> FlowChoice(label: String, value: T, options: List<Pair<T, String>>, onChange: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val selectedTitle = options.first { it.first == value }.second
    OutlinedButton(
        onClick = { open = true },
        enabled = LocalEditorEnabled.current,
        modifier = Modifier.sizeIn(minHeight = 48.dp).semantics { contentDescription = "$label：$selectedTitle" },
    ) {
        Text("$label：$selectedTitle")
        Spacer(Modifier.width(4.dp))
        Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp))
    }
    if (open) {
        SelectionBottomSheet(
            title = "选择$label",
            options = options.map { (option, title) -> SelectionOption(option, title) },
            selected = value,
            searchable = options.size > 10,
            onSelect = onChange,
            onDismiss = { open = false },
        )
    }
}
