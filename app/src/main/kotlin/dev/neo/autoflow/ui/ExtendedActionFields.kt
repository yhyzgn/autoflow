package dev.neo.autoflow.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.ArrayOperation
import dev.neo.autoflow.core.Automation
import dev.neo.autoflow.core.BeepTone
import dev.neo.autoflow.core.CollisionPolicy
import dev.neo.autoflow.core.DndFilter
import dev.neo.autoflow.core.label
import dev.neo.autoflow.core.validSafeFileName
import dev.neo.autoflow.core.validVariableName

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ExtendedActionSpecificFields(
    action: Action,
    variables: List<VariableDescriptor>,
    onChange: (Action) -> Unit,
) {
    when (action) {
        is Action.ArrayOp -> {
            VariableNameField(
                value = action.arrayVar,
                onChange = { onChange(action.copy(arrayVar = it)) },
                label = "数组变量名",
                variables = variables,
                onlyWritable = true,
                error = if (!validVariableName(action.arrayVar)) "数组变量名不合法" else null,
            )
            FlowChoice("数组操作", action.operation, ArrayOperation.entries.map { it to it.label() }) {
                onChange(action.copy(operation = it))
            }
            if (action.operation in setOf(ArrayOperation.PUSH, ArrayOperation.CONTAINS)) {
                TemplateTextField(
                    action.value,
                    { onChange(action.copy(value = it)) },
                    if (action.operation == ArrayOperation.PUSH) "要追加的元素值" else "要查找的元素值",
                    variables,
                    error = if (action.value.length > 65536) "元素值最多 65536 字符" else null,
                )
            }
            if (action.operation == ArrayOperation.GET) {
                TemplateTextField(
                    action.index,
                    { onChange(action.copy(index = it)) },
                    "元素序号（从 1 开始，支持 \${变量}）",
                    variables,
                    singleLine = true,
                    error = if (action.index.length > 64) "序号表达式最多 64 字符" else null,
                )
            }
            if (action.operation == ArrayOperation.JOIN) {
                TemplateTextField(
                    action.delimiter,
                    { onChange(action.copy(delimiter = it)) },
                    "拼接分隔符（例如 , 或 、）",
                    variables,
                    singleLine = true,
                    error = if (action.delimiter.length > 64) "分隔符最多 64 字符" else null,
                )
            }
            val needsSaveAs = action.operation in setOf(
                ArrayOperation.GET,
                ArrayOperation.LENGTH,
                ArrayOperation.JOIN,
                ArrayOperation.CONTAINS,
            )
            VariableNameField(
                action.saveAs,
                { onChange(action.copy(saveAs = it)) },
                if (needsSaveAs) "结果保存到变量（必填）" else "结果保存到变量（可选）",
                variables,
                onlyWritable = true,
                error = when {
                    needsSaveAs && action.saveAs.isEmpty() -> "该操作需要指定保存结果的变量名"
                    action.saveAs.isNotEmpty() && !validVariableName(action.saveAs) -> "变量名不合法"
                    else -> null
                },
            )
            Text("数组以 JSON 字符串列表保存在变量中，支持在后续循环、分支或通知中继续处理。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.RegexExtract -> {
            TemplateTextField(
                action.source,
                { onChange(action.copy(source = it)) },
                "源文本（支持 \${变量}）",
                variables,
                error = if (action.source.length > 65536) "源文本最多 65536 字符" else null,
            )
            TemplateTextField(
                action.pattern,
                { onChange(action.copy(pattern = it)) },
                "正则表达式（如 验证码[:：]?(\\d{4,6})）",
                variables,
                singleLine = true,
                error = if (action.pattern.isEmpty() || action.pattern.length > 256) "正则表达式须为 1–256 字符" else null,
            )
            NumberEditor(action.groupIndex.toString(), "捕获组序号（0 表示整段匹配，1–9 表示括号分组）", 0L..9L) {
                onChange(action.copy(groupIndex = it.toIntOrNull() ?: -1))
            }
            VariableNameField(
                action.saveAs,
                { onChange(action.copy(saveAs = it)) },
                "提取结果保存到变量",
                variables,
                onlyWritable = true,
                error = if (!validVariableName(action.saveAs)) "变量名不合法" else null,
            )
            Text("若未匹配或分组不存在将记录为步骤失败；可在高级选项中开启“出错后继续执行”。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.Beep -> {
            FlowChoice("提示音类型", action.tone, BeepTone.entries.map { it to it.label() }) {
                onChange(action.copy(tone = it))
            }
            NumberEditor(action.durationMillis.toString(), "时长（50–2000 毫秒）", 50L..2000L) {
                onChange(action.copy(durationMillis = it.toIntOrNull() ?: -1))
            }
            QuickPresetRow(listOf(150 to "150ms", 250 to "250ms", 500 to "500ms", 1000 to "1 秒"), action.durationMillis) {
                onChange(action.copy(durationMillis = it))
            }
            NumberEditor(action.volumePercent.toString(), "音量强度（1–100%）", 1L..100L) {
                onChange(action.copy(volumePercent = it.toIntOrNull() ?: -1))
            }
            PercentageSlider(action.volumePercent, "提示音音量滑块") {
                onChange(action.copy(volumePercent = it.coerceAtLeast(1)))
            }
        }
        is Action.Say -> {
            TemplateTextField(
                action.text,
                { onChange(action.copy(text = it)) },
                "要朗读的文本（支持 \${变量}）",
                variables,
                error = if (action.text.isBlank() || action.text.length > 2000) "播报文本须为 1–2000 字符" else null,
            )
            NumberEditor(action.speechRate.toString(), "语速（50–200%，100 为正常）", 50L..200L) {
                onChange(action.copy(speechRate = it.toIntOrNull() ?: -1))
            }
            QuickPresetRow(listOf(80 to "偏慢", 100 to "正常", 125 to "稍快", 150 to "快速"), action.speechRate) {
                onChange(action.copy(speechRate = it))
            }
            NumberEditor(action.pitch.toString(), "音调（50–200%，100 为正常）", 50L..200L) {
                onChange(action.copy(pitch = it.toIntOrNull() ?: -1))
            }
            Text("调用系统文字转语音（TTS）引擎朗读；若设备未安装 TTS 语音包，此步会明确报告失败。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.ClipboardRead -> {
            VariableNameField(
                action.saveAs,
                { onChange(action.copy(saveAs = it)) },
                "剪贴板文本保存到变量",
                variables,
                onlyWritable = true,
                error = if (!validVariableName(action.saveAs)) "变量名不合法" else null,
            )
            Text("注意：Android 10+ 限制后台应用读取剪贴板，仅在应用处于前台焦点时可读取；读取受限时此步明确报错。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.FileWrite -> {
            EditorTextField(
                action.fileName,
                { onChange(action.copy(fileName = it)) },
                "文件名（保存在应用私有笔记目录）",
                singleLine = true,
                error = if (!validSafeFileName(action.fileName)) "请输入合法文件名（不含路径分隔符或 ..）" else null,
            )
            TemplateTextField(
                action.content,
                { onChange(action.copy(content = it)) },
                "写入内容（支持 \${变量}）",
                variables,
                error = if (action.content.length > 65536) "文件内容最多 65536 字符" else null,
            )
            Row(
                Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp)
                    .toggleable(value = action.append, enabled = LocalEditorEnabled.current, role = Role.Switch) {
                        onChange(action.copy(append = it))
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("追加到文件末尾（关闭则覆盖原文件）", Modifier.weight(1f))
                Switch(action.append, onCheckedChange = null, enabled = LocalEditorEnabled.current)
            }
            Text("安全沙箱：仅读写默行私有目录内的文本文件，无需存储权限，单文件上限 64 KiB。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.FileRead -> {
            EditorTextField(
                action.fileName,
                { onChange(action.copy(fileName = it)) },
                "文件名（应用私有笔记目录）",
                singleLine = true,
                error = if (!validSafeFileName(action.fileName)) "请输入合法文件名（不含路径分隔符或 ..）" else null,
            )
            VariableNameField(
                action.saveAs,
                { onChange(action.copy(saveAs = it)) },
                "读取结果保存到变量",
                variables,
                onlyWritable = true,
                error = if (!validVariableName(action.saveAs)) "变量名不合法" else null,
            )
            Text("读取由“写入文件”动作保存的私有文本内容（上限 64 KiB），文件不存在时失败。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Action.DndMode -> {
            Text("勿扰模式将切换为：${action.filter.label()}", style = MaterialTheme.typography.bodyMedium)
            FlowChoice("勿扰过滤级别", action.filter, DndFilter.entries.map { it to it.label() }) {
                onChange(action.copy(filter = it))
            }
            Text("需要勿扰权限（可在设置页开启）；未授权时此步失败并停止。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        else -> EnhancedActionSpecificFields(action, variables, onChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ExecutionPolicyFields(automation: Automation, onChange: (Automation) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowChoice("重复触发冲突策略", automation.collisionPolicy, CollisionPolicy.entries.map { it to it.label() }) {
            onChange(automation.copy(collisionPolicy = it))
        }
        Text(
            if (automation.collisionPolicy == CollisionPolicy.IGNORE_NEW) {
                "已有运行未结束时，忽略新的触发请求（默认安全策略）。"
            } else {
                "已有运行未结束时，立即取消旧运行并重新启动本次运行。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        NumberEditor(automation.cooldownSeconds.toString(), "自动触发冷却秒数（0–86400，0 表示无冷却）", 0L..86400L) {
            onChange(automation.copy(cooldownSeconds = it.toIntOrNull() ?: -1))
        }
        QuickPresetRow(listOf(0 to "无冷却", 10 to "10 秒", 60 to "1 分钟", 300 to "5 分钟", 1800 to "30 分钟"), automation.cooldownSeconds) {
            onChange(automation.copy(cooldownSeconds = it))
        }
        Text("仅限制定时与设备事件自动触发；手动运行不受冷却限制。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FieldLabel("执行优先级（0–10，同事件命中多条规则时高优先级先入队）")
        ChipFlowRow {
            listOf(0 to "默认 (0)", 3 to "较低 (3)", 5 to "中等 (5)", 8 to "高 (8)", 10 to "最高 (10)").forEach { (level, title) ->
                AutoFlowChoiceChip(
                    selected = automation.priority == level,
                    onClick = { onChange(automation.copy(priority = level)) },
                    label = title,
                    enabled = LocalEditorEnabled.current,
                )
            }
        }
    }
}
