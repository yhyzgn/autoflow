package dev.neo.autoflow.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.neo.autoflow.core.Automation
import dev.neo.autoflow.core.RunRecord
import dev.neo.autoflow.core.RunStatus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val logDateFormatter = DateTimeFormatter.ofPattern("M月d日 HH:mm:ss")
internal fun timestamp(epoch: Long): String = logDateFormatter.withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(epoch))

private enum class LogFilter(val label: String) {
    ALL("全部"),
    SUCCEEDED("成功"),
    FAILED("失败"),
    SKIPPED("跳过"),
    STOPPED("取消与中断"),
}

private fun formatDuration(startedAt: Long, finishedAt: Long): String {
    val millis = (finishedAt - startedAt).coerceAtLeast(0L)
    return when {
        millis < 1000L -> "<1 秒"
        millis < 60_000L -> "${millis / 1000} 秒"
        else -> "${millis / 60_000} 分 ${(millis % 60_000) / 1000} 秒"
    }
}

@Composable
internal fun LogsScreen(
    runs: List<RunRecord>,
    automations: List<Automation>,
    paused: Boolean,
    importHoldIds: Set<String>,
    filterAutomationId: String?,
    onClearAutomationFilter: () -> Unit,
    busy: Boolean,
    onRunAgain: (String) -> Unit,
    onEditAutomation: (Automation) -> Unit,
    onCancelRun: (String) -> Unit,
    onClearCompletedRuns: () -> Unit,
    modifier: Modifier,
) {
    var filterName by rememberSaveable { mutableStateOf(LogFilter.ALL.name) }
    var search by rememberSaveable { mutableStateOf("") }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val filter = LogFilter.valueOf(filterName)
    val automationsById = remember(automations) { automations.associateBy { it.id } }
    val runningIds = remember(runs) { runs.filter { it.status == RunStatus.RUNNING }.mapTo(mutableSetOf()) { it.automationId } }
    val sorted = remember(runs) { runs.sortedByDescending { it.startedAt } }
    val hasCompleted = remember(sorted) { sorted.any { it.status != RunStatus.RUNNING } }
    val filtered = remember(sorted, filter, filterAutomationId, search) {
        val needle = search.trim()
        sorted.filter { run ->
            val matchesRule = filterAutomationId == null || run.automationId == filterAutomationId
            val matchesStatus = when (filter) {
                LogFilter.ALL -> true
                LogFilter.SUCCEEDED -> run.status == RunStatus.SUCCEEDED
                LogFilter.FAILED -> run.status == RunStatus.FAILED
                LogFilter.SKIPPED -> run.status == RunStatus.SKIPPED
                LogFilter.STOPPED -> run.status == RunStatus.CANCELLED || run.status == RunStatus.INTERRUPTED
            }
            val matchesQuery = needle.isEmpty() ||
                run.automationName.contains(needle, true) ||
                run.source.contains(needle, true) ||
                run.message.contains(needle, true)
            matchesRule && matchesStatus && matchesQuery
        }
    }
    LazyColumn(
        modifier,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "heading") { ScreenHeading("运行记录", "最近 200 次执行，保留真实步骤与中断原因。") }
        if (filterAutomationId != null) {
            item(key = "rule-filter") {
                val ruleName = automationsById[filterAutomationId]?.name
                    ?: sorted.firstOrNull { it.automationId == filterAutomationId }?.automationName
                    ?: "指定规则"
                InputChip(
                    selected = true,
                    onClick = onClearAutomationFilter,
                    label = { Text("仅看规则：$ruleName") },
                    trailingIcon = { Icon(Icons.Default.Close, "清除规则筛选") },
                )
            }
        }
        if (sorted.size >= 3) {
            item(key = "search") {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                ) {
                    TextField(
                        value = search,
                        onValueChange = { if (it.length <= 200) search = it },
                        modifier = Modifier.fillMaxWidth().bringIntoViewOnIme(),
                        label = { Text("搜索规则名、触发来源或结果") },
                        singleLine = true,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                        leadingIcon = { Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                        trailingIcon = { if (search.isNotEmpty()) IconButton(onClick = { search = "" }) { Icon(Icons.Default.Close, "清除搜索") } },
                    )
                }
            }
        }
        if (sorted.isNotEmpty()) item(key = "filters") {
            HorizontalFilterRail {
                LogFilter.entries.forEach { option ->
                    AutoFlowChoiceChip(
                        selected = filter == option,
                        onClick = { filterName = option.name },
                        label = option.label,
                    )
                }
            }
        }
        if (filtered.isEmpty()) item(key = "empty") {
            AutoFlowCard(contentPadding = 24.dp, verticalSpacing = 10.dp) {
                IconBadge(
                    icon = Icons.Default.History,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    size = 46.dp,
                )
                Text(if (sorted.isEmpty()) "还没有执行记录" else "该筛选下暂无记录", style = MaterialTheme.typography.titleLarge)
                Text(
                    if (sorted.isEmpty()) "手动运行一个自动化，或等待已启用的规则触发。" else "切换筛选条件或清除搜索以查看其他执行记录。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(filtered, key = { it.id }) { run ->
            val targetAutomation = automationsById[run.automationId]
            Column(
                Modifier.animateItem(
                    fadeInSpec = AutoFlowMotion.ListFadeSpring,
                    placementSpec = AutoFlowMotion.ListPlacementSpring,
                    fadeOutSpec = AutoFlowMotion.ListFadeSpring,
                ),
            ) {
                RunCard(
                    run = run,
                    targetAutomation = targetAutomation,
                    canRunAgain = targetAutomation != null && !paused && run.automationId !in runningIds && run.automationId !in importHoldIds,
                    busy = busy,
                    onRunAgain = onRunAgain,
                    onEditAutomation = onEditAutomation,
                    onCancelRun = onCancelRun,
                )
            }
        }
        if (hasCompleted && sorted.size >= 2) {
            item(key = "clear-completed") {
                OutlinedButton(
                    onClick = { confirmClear = true },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).sizeIn(minHeight = 48.dp),
                ) {
                    Icon(Icons.Default.DeleteSweep, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("清空已结束的历史记录")
                }
            }
        }
    }
    if (confirmClear) {
        ConfirmationDialog(
            title = "清空已结束的运行记录？",
            body = "正在运行中的记录会被保留，已保存的自动化规则不受影响。",
            confirm = "清空记录",
            onConfirm = { confirmClear = false; onClearCompletedRuns() },
            onDismiss = { confirmClear = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RunCard(
    run: RunRecord,
    targetAutomation: Automation?,
    canRunAgain: Boolean,
    busy: Boolean,
    onRunAgain: (String) -> Unit,
    onEditAutomation: (Automation) -> Unit,
    onCancelRun: (String) -> Unit,
) {
    var expanded by rememberSaveable(run.id) { mutableStateOf(false) }
    val statusIcon = when (run.status) {
        RunStatus.SUCCEEDED -> Icons.Default.CheckCircle
        RunStatus.FAILED -> Icons.Default.ErrorOutline
        RunStatus.SKIPPED -> Icons.Default.RemoveCircleOutline
        RunStatus.CANCELLED -> Icons.Default.Cancel
        RunStatus.INTERRUPTED -> Icons.Default.WarningAmber
        RunStatus.RUNNING -> Icons.Default.PlayCircleOutline
    }
    val (badgeBg, badgeFg, pillTone) = when (run.status) {
        RunStatus.SUCCEEDED -> Triple(MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer, PillTone.POSITIVE)
        RunStatus.RUNNING -> Triple(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, PillTone.ACCENT)
        RunStatus.FAILED, RunStatus.CANCELLED, RunStatus.INTERRUPTED -> Triple(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, PillTone.ERROR)
        RunStatus.SKIPPED -> Triple(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.colorScheme.onSurfaceVariant, PillTone.NEUTRAL)
    }
    AutoFlowCard(
        modifier = Modifier.testTag(run.id),
        contentPadding = 16.dp,
        verticalSpacing = 10.dp,
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBadge(icon = statusIcon, containerColor = badgeBg, contentColor = badgeFg, size = 38.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(run.automationName, style = MaterialTheme.typography.titleMedium)
                ChipFlowRow(horizontalSpacing = 6.dp, verticalSpacing = 4.dp) {
                    StatusPill(statusLabel(run.status), pillTone)
                    Text(
                        timestamp(run.startedAt),
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
            }
        }
        ChipFlowRow(horizontalSpacing = 6.dp, verticalSpacing = 6.dp) {
            RuleChip("来源：${run.source}")
            run.finishedAt?.let { RuleChip("耗时 ${formatDuration(run.startedAt, it)}") }
            if (run.steps.isNotEmpty()) RuleChip("${run.steps.size} 步")
        }
        if (run.message.isNotBlank()) {
            Text(run.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AutoFlowDivider()
        Column(Modifier.fillMaxWidth()) {
            ActionFlowRow(horizontalSpacing = 8.dp, verticalSpacing = 6.dp) {
                TextButton(onClick = { expanded = !expanded }, modifier = Modifier.sizeIn(minHeight = 44.dp).semantics { stateDescription = if (expanded) "已展开" else "已收起" }) {
                    Text(if (expanded) "收起步骤" else "查看步骤")
                    ExpandChevron(expanded = expanded)
                }
                if (run.status == RunStatus.RUNNING) {
                    OutlinedButton(onClick = { onCancelRun(run.automationId) }, enabled = !busy, modifier = Modifier.sizeIn(minHeight = 44.dp)) {
                        Icon(Icons.Default.Stop, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("停止本次运行")
                    }
                }
            }
            AnimatedVisibility(expanded, enter = AutoFlowMotion.expandEnter, exit = AutoFlowMotion.expandExit) {
                Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                run.finishedAt?.let {
                    Text("结束时间 ${timestamp(it)}", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (run.steps.isEmpty()) {
                    Text(if (run.status == RunStatus.RUNNING) "尚无已完成步骤" else "本次未记录动作步骤", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            run.steps.forEachIndexed { idx, step ->
                                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(
                                            if (step.skipped) Icons.Default.RemoveCircleOutline else if (step.success) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                            if (step.skipped) "步骤跳过" else if (step.success) "步骤成功" else "步骤失败",
                                            tint = if (step.skipped) MaterialTheme.colorScheme.onSurfaceVariant else if (step.success) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        if (idx < run.steps.lastIndex) {
                                            Box(Modifier.padding(vertical = 3.dp).width(1.5.dp).height(18.dp).background(MaterialTheme.colorScheme.outlineVariant))
                                        }
                                    }
                                    Column(Modifier.weight(1f).padding(bottom = if (idx < run.steps.lastIndex) 6.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        val primaryColor = MaterialTheme.colorScheme.primary
                                        Text(
                                            text = buildAnnotatedString {
                                                withStyle(SpanStyle(color = primaryColor, fontFamily = FontFamily.Monospace)) {
                                                    append(step.path)
                                                }
                                                append("  ")
                                                append(step.label)
                                            },
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        if (step.skipped) Text("已跳过", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        if (step.message.isNotBlank()) Text(step.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
                if (targetAutomation != null) {
                    ActionFlowRow {
                        if (canRunAgain) {
                            OutlinedButton(onClick = { onRunAgain(targetAutomation.id) }, enabled = !busy, modifier = Modifier.sizeIn(minHeight = 44.dp)) {
                                Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("再次运行")
                            }
                        }
                        TextButton(onClick = { onEditAutomation(targetAutomation) }, enabled = !busy, modifier = Modifier.sizeIn(minHeight = 44.dp)) {
                            Icon(Icons.Default.Edit, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("编辑规则")
                        }
                    }
                }
            }
        }
        }
    }
}

private fun statusLabel(status: RunStatus): String = when (status) {
    RunStatus.RUNNING -> "运行中"
    RunStatus.SUCCEEDED -> "成功"
    RunStatus.FAILED -> "失败 · 后续动作已停止"
    RunStatus.SKIPPED -> "条件不满足 · 已跳过"
    RunStatus.CANCELLED -> "已取消"
    RunStatus.INTERRUPTED -> "执行中断 · 未重放动作"
}
