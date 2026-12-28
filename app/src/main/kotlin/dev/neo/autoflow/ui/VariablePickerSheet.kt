package dev.neo.autoflow.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.validVariableName

internal enum class VariableScopeTag(val label: String) {
    BUILTIN("系统内置"),
    WORKFLOW("本流程"),
    GLOBAL("全局持久"),
}

internal data class VariableDescriptor(
    val name: String,
    val scope: VariableScopeTag,
    val title: String,
    val detail: String,
)

private val templateTokenRegex = Regex("\\$\\{([A-Za-z_][A-Za-z0-9_.]*)\\}")

internal fun collectVariableDescriptors(
    actions: List<Action>,
    globalVariableNames: Set<String> = emptySet(),
): List<VariableDescriptor> {
    val byName = linkedMapOf<String, VariableDescriptor>()
    fun putIfAbsent(desc: VariableDescriptor) {
        if (desc.name !in byName) byName[desc.name] = desc
    }

    // 1. Built-in runtime variables
    putIfAbsent(VariableDescriptor("time", VariableScopeTag.BUILTIN, "当前时间", "格式 HH:mm（例如 09:30）"))
    putIfAbsent(VariableDescriptor("time_sec", VariableScopeTag.BUILTIN, "当前时间（含秒）", "格式 HH:mm:ss（例如 09:30:15）"))
    putIfAbsent(VariableDescriptor("date", VariableScopeTag.BUILTIN, "今天日期", "格式 YYYY-MM-DD（例如 2026-12-25）"))
    putIfAbsent(VariableDescriptor("task", VariableScopeTag.BUILTIN, "当前规则名称", "正在运行的自动化标题"))
    putIfAbsent(VariableDescriptor("par1", VariableScopeTag.BUILTIN, "子任务参数 1", "被「调用子任务」时传入的参数 1"))
    putIfAbsent(VariableDescriptor("par2", VariableScopeTag.BUILTIN, "子任务参数 2", "被「调用子任务」时传入的参数 2"))
    putIfAbsent(VariableDescriptor("err", VariableScopeTag.BUILTIN, "上一步错误码", "开启「出错后继续」且前步失败时写入 1"))
    putIfAbsent(VariableDescriptor("errmsg", VariableScopeTag.BUILTIN, "上一步错误说明", "开启「出错后继续」且前步失败时的原因"))

    // 2. Workflow-local variables defined by actions
    fun walk(items: List<Action>) {
        items.forEach { action ->
            when (action) {
                is Action.SetVariable -> if (validVariableName(action.name)) {
                    putIfAbsent(VariableDescriptor(action.name, VariableScopeTag.WORKFLOW, "局部变量", "来自「设置变量」"))
                }
                is Action.SetGlobalVariable -> if (validVariableName(action.name)) {
                    putIfAbsent(VariableDescriptor(action.name, VariableScopeTag.GLOBAL, "全局变量", "由本流程「设置全局变量」写入"))
                }
                is Action.HttpRequest -> if (action.saveAs.isNotEmpty() && validVariableName(action.saveAs)) {
                    putIfAbsent(VariableDescriptor(action.saveAs, VariableScopeTag.WORKFLOW, "网络响应内容", "来自「HTTPS 请求」"))
                }
                is Action.Loop -> {
                    if (action.variable.isNotEmpty() && validVariableName(action.variable)) {
                        putIfAbsent(VariableDescriptor(action.variable, VariableScopeTag.WORKFLOW, "循环当前值", "来自「循环」每轮轮次或列表项"))
                    }
                    walk(action.body)
                }
                is Action.MathEval -> if (validVariableName(action.saveAs)) {
                    putIfAbsent(VariableDescriptor(action.saveAs, VariableScopeTag.WORKFLOW, "数学计算结果", "来自「数学计算」"))
                }
                is Action.JsonExtract -> if (validVariableName(action.saveAs)) {
                    putIfAbsent(VariableDescriptor(action.saveAs, VariableScopeTag.WORKFLOW, "JSON 字段值", "来自「解析 JSON」"))
                }
                is Action.TextTransform -> if (validVariableName(action.saveAs)) {
                    putIfAbsent(VariableDescriptor(action.saveAs, VariableScopeTag.WORKFLOW, "文本处理结果", "来自「文本处理」"))
                }
                is Action.RegexExtract -> if (validVariableName(action.saveAs)) {
                    putIfAbsent(VariableDescriptor(action.saveAs, VariableScopeTag.WORKFLOW, "正则捕获内容", "来自「正则提取」"))
                }
                is Action.ArrayOp -> {
                    if (validVariableName(action.arrayVar)) {
                        putIfAbsent(VariableDescriptor(action.arrayVar, VariableScopeTag.WORKFLOW, "数组变量", "来自「数组操作」"))
                    }
                    if (action.saveAs.isNotEmpty() && validVariableName(action.saveAs)) {
                        putIfAbsent(VariableDescriptor(action.saveAs, VariableScopeTag.WORKFLOW, "数组操作结果", "来自「数组操作」"))
                    }
                }
                is Action.PerformTask -> if (action.returnTo.isNotEmpty() && validVariableName(action.returnTo)) {
                    putIfAbsent(VariableDescriptor(action.returnTo, VariableScopeTag.WORKFLOW, "子任务返回值", "来自「调用子任务」"))
                }
                is Action.BatteryRead -> {
                    if (action.saveLevelAs.isNotEmpty() && validVariableName(action.saveLevelAs)) {
                        putIfAbsent(VariableDescriptor(action.saveLevelAs, VariableScopeTag.WORKFLOW, "实时电量百分比", "来自「读取电池状态」（0–100）"))
                    }
                    if (action.saveChargingAs.isNotEmpty() && validVariableName(action.saveChargingAs)) {
                        putIfAbsent(VariableDescriptor(action.saveChargingAs, VariableScopeTag.WORKFLOW, "实时充电状态", "来自「读取电池状态」（true/false）"))
                    }
                }
                is Action.WifiRead -> if (validVariableName(action.saveConnectedAs)) {
                    putIfAbsent(VariableDescriptor(action.saveConnectedAs, VariableScopeTag.WORKFLOW, "Wi-Fi 连接状态", "来自「读取 Wi-Fi 状态」（true/false）"))
                }
                is Action.ClipboardRead -> if (validVariableName(action.saveAs)) {
                    putIfAbsent(VariableDescriptor(action.saveAs, VariableScopeTag.WORKFLOW, "剪贴板文本", "来自「读取剪贴板」"))
                }
                is Action.FileRead -> if (validVariableName(action.saveAs)) {
                    putIfAbsent(VariableDescriptor(action.saveAs, VariableScopeTag.WORKFLOW, "私有文件内容", "来自「读取私有文件」"))
                }
                is Action.WaitRandom -> if (action.saveAs.isNotEmpty() && validVariableName(action.saveAs)) {
                    putIfAbsent(VariableDescriptor(action.saveAs, VariableScopeTag.WORKFLOW, "实际随机等待秒数", "来自「随机等待」"))
                }
                is Action.RandomNumber -> if (validVariableName(action.saveAs)) {
                    putIfAbsent(VariableDescriptor(action.saveAs, VariableScopeTag.WORKFLOW, "生成的随机数", "来自「生成随机数」"))
                }
                is Action.FormatDateTime -> if (validVariableName(action.saveAs)) {
                    putIfAbsent(VariableDescriptor(action.saveAs, VariableScopeTag.WORKFLOW, "格式化时间文本", "来自「格式化日期时间」"))
                }
                is Action.DeviceInfoRead -> {
                    if (action.saveModelAs.isNotEmpty() && validVariableName(action.saveModelAs)) {
                        putIfAbsent(VariableDescriptor(action.saveModelAs, VariableScopeTag.WORKFLOW, "设备型号", "来自「读取设备与网络信息」"))
                    }
                    if (action.saveAndroidVersionAs.isNotEmpty() && validVariableName(action.saveAndroidVersionAs)) {
                        putIfAbsent(VariableDescriptor(action.saveAndroidVersionAs, VariableScopeTag.WORKFLOW, "Android 版本", "来自「读取设备与网络信息」"))
                    }
                    if (action.saveNetworkTypeAs.isNotEmpty() && validVariableName(action.saveNetworkTypeAs)) {
                        putIfAbsent(VariableDescriptor(action.saveNetworkTypeAs, VariableScopeTag.WORKFLOW, "网络类型", "来自「读取设备与网络信息」"))
                    }
                    if (action.saveVolumeAs.isNotEmpty() && validVariableName(action.saveVolumeAs)) {
                        putIfAbsent(VariableDescriptor(action.saveVolumeAs, VariableScopeTag.WORKFLOW, "当前媒体音量", "来自「读取设备与网络信息」"))
                    }
                }
                is Action.Branch -> {
                    walk(action.ifTrue)
                    walk(action.ifFalse)
                }
                else -> Unit
            }
        }
    }
    walk(actions)

    // 3. Persistent global variables saved in workspace
    globalVariableNames.sorted().forEach { name ->
        putIfAbsent(VariableDescriptor(name, VariableScopeTag.GLOBAL, "全局变量", "跨规则持久保存"))
    }
    return byName.values.toList()
}

internal enum class VariablePickerMode { INSERT_TOKEN, PICK_NAME, BROWSE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VariablePickerSheet(
    variables: List<VariableDescriptor>,
    mode: VariablePickerMode,
    onlyWritable: Boolean = false,
    onSelect: (VariableDescriptor) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var scopeFilter by rememberSaveable { mutableStateOf("ALL") }
    var copiedToken by remember { mutableStateOf<String?>(null) }
    val candidates = remember(variables, onlyWritable) {
        if (onlyWritable) variables.filter { validVariableName(it.name) } else variables
    }
    val filtered = remember(candidates, query, scopeFilter) {
        val needle = query.trim()
        candidates.filter { item ->
            val scopeOk = scopeFilter == "ALL" || item.scope.name == scopeFilter
            val queryOk = needle.isEmpty() ||
                item.name.contains(needle, true) ||
                item.title.contains(needle, true) ||
                item.detail.contains(needle, true)
            scopeOk && queryOk
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.78f)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        when (mode) {
                            VariablePickerMode.INSERT_TOKEN -> "插入变量引用"
                            VariablePickerMode.PICK_NAME -> "选择变量"
                            VariablePickerMode.BROWSE -> "当前可用变量（${candidates.size}）"
                        },
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        when (mode) {
                            VariablePickerMode.INSERT_TOKEN -> "点选任意变量自动插入 \${变量名} 占位符"
                            VariablePickerMode.PICK_NAME -> "点选变量自动填入变量名，避免手打拼写错误"
                            VariablePickerMode.BROWSE -> "点选任意变量即可复制 \${变量名}；也可在输入框右侧图标直接插入"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (copiedToken != null) {
                        StatusPill("已复制 $copiedToken", PillTone.POSITIVE)
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                    Icon(Icons.Default.Close, "关闭变量面板")
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { if (it.length <= 64) query = it },
                modifier = Modifier.fillMaxWidth().bringIntoViewOnIme(),
                shape = MaterialTheme.shapes.small,
                label = { Text("搜索变量名或用途（如 时间 / 电量 / 响应）") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "清除搜索") }
                },
            )
            HorizontalFilterRail {
                AutoFlowChoiceChip(selected = scopeFilter == "ALL", onClick = { scopeFilter = "ALL" }, label = "全部 (${candidates.size})")
                VariableScopeTag.entries.forEach { tag ->
                    val count = candidates.count { it.scope == tag }
                    if (count > 0) {
                        AutoFlowChoiceChip(
                            selected = scopeFilter == tag.name,
                            onClick = { scopeFilter = tag.name },
                            label = "${tag.label} ($count)",
                        )
                    }
                }
            }
            if (filtered.isEmpty()) {
                Text("没有匹配的变量。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 24.dp))
            } else {
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filtered, key = { "${it.scope}:${it.name}" }) { item ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .animateItem(
                                    fadeInSpec = AutoFlowMotion.ListFadeSpring,
                                    placementSpec = AutoFlowMotion.ListPlacementSpring,
                                    fadeOutSpec = AutoFlowMotion.ListFadeSpring,
                                )
                                .fillMaxWidth()
                                .sizeIn(minHeight = 56.dp)
                                .clickable {
                                    if (mode == VariablePickerMode.BROWSE) {
                                        val token = "\${${item.name}}"
                                        runCatching {
                                            context.getSystemService(ClipboardManager::class.java)
                                                ?.setPrimaryClip(ClipData.newPlainText("AutoFlow variable", token))
                                        }
                                        copiedToken = token
                                    } else {
                                        onSelect(item)
                                        onDismiss()
                                    }
                                },
                        ) {
                            Row(
                                Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            if (mode == VariablePickerMode.PICK_NAME) item.name else "\${${item.name}}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        Text(item.title, style = MaterialTheme.typography.titleSmall)
                                    }
                                    Text(item.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                StatusPill(
                                    text = item.scope.label,
                                    tone = when (item.scope) {
                                        VariableScopeTag.BUILTIN -> PillTone.NEUTRAL
                                        VariableScopeTag.WORKFLOW -> PillTone.ACCENT
                                        VariableScopeTag.GLOBAL -> PillTone.POSITIVE
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TemplateTextField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    variables: List<VariableDescriptor>,
    singleLine: Boolean = false,
    error: String? = null,
) {
    val focusManager = LocalFocusManager.current
    var pickerOpen by remember { mutableStateOf(false) }
    val modifier = Modifier.fillMaxWidth().bringIntoViewOnIme().onPreviewKeyEvent { event ->
        if (event.key == Key.Tab && !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed) {
            if (event.type == KeyEventType.KeyDown) focusManager.moveFocus(if (event.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
            true
        } else false
    }
    val byName = remember(variables) { variables.associateBy { it.name } }
    val referenced = remember(value) { templateTokenRegex.findAll(value).map { it.groupValues[1] }.distinct().toList() }
    val unknown = remember(referenced, byName) {
        referenced.filter { ref ->
            val base = ref.substringBefore('.')
            ref !in byName && !(ref.contains('.') && base in byName)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            modifier = modifier,
            label = { Text(label) },
            singleLine = singleLine,
            maxLines = if (singleLine) 1 else 6,
            isError = error != null,
            shape = MaterialTheme.shapes.small,
            enabled = LocalEditorEnabled.current,
            trailingIcon = {
                IconButton(
                    onClick = { pickerOpen = true },
                    enabled = LocalEditorEnabled.current,
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(Icons.Default.DataObject, "插入变量", tint = MaterialTheme.colorScheme.primary)
                }
            },
            supportingText = if (error == null) null else { { Text(error) } },
        )
        if (referenced.isNotEmpty()) {
            ChipFlowRow(horizontalSpacing = 6.dp, verticalSpacing = 6.dp) {
                referenced.forEach { ref ->
                    val desc = byName[ref] ?: if (ref.contains('.')) byName[ref.substringBefore('.')] else null
                    if (desc != null) {
                        StatusPill("${desc.title} ($ref)", PillTone.ACCENT)
                    } else {
                        StatusPill("未定义：$ref", PillTone.ERROR)
                    }
                }
            }
        }
        if (unknown.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.WarningAmber, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                Text(
                    "变量 ${unknown.joinToString("、")} 尚未在当前流程或全局变量中定义，运行时可能失败。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
    if (pickerOpen) {
        VariablePickerSheet(
            variables = variables,
            mode = VariablePickerMode.INSERT_TOKEN,
            onSelect = { desc -> onChange(value + "\${${desc.name}}") },
            onDismiss = { pickerOpen = false },
        )
    }
}

@Composable
internal fun VariableNameField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    variables: List<VariableDescriptor>,
    onlyWritable: Boolean = true,
    error: String? = null,
) {
    val focusManager = LocalFocusManager.current
    var pickerOpen by remember { mutableStateOf(false) }
    val modifier = Modifier.fillMaxWidth().bringIntoViewOnIme().onPreviewKeyEvent { event ->
        if (event.key == Key.Tab && !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed) {
            if (event.type == KeyEventType.KeyDown) focusManager.moveFocus(if (event.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
            true
        } else false
    }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier,
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        shape = MaterialTheme.shapes.small,
        enabled = LocalEditorEnabled.current,
        trailingIcon = {
            IconButton(
                onClick = { pickerOpen = true },
                enabled = LocalEditorEnabled.current,
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Icon(Icons.Default.DataObject, "选择变量", tint = MaterialTheme.colorScheme.primary)
            }
        },
        supportingText = if (error == null) null else { { Text(error) } },
    )
    if (pickerOpen) {
        VariablePickerSheet(
            variables = variables,
            mode = VariablePickerMode.PICK_NAME,
            onlyWritable = onlyWritable,
            onSelect = { desc -> onChange(desc.name) },
            onDismiss = { pickerOpen = false },
        )
    }
}
