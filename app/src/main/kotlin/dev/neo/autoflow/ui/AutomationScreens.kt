package dev.neo.autoflow.ui

import android.app.AlarmManager
import android.content.Context
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.ScreenLockPortrait
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.neo.autoflow.core.Automation
import dev.neo.autoflow.core.CollisionPolicy
import dev.neo.autoflow.core.RunRecord
import dev.neo.autoflow.core.RunStatus
import dev.neo.autoflow.core.ScreenCondition
import dev.neo.autoflow.core.Trigger
import dev.neo.autoflow.core.Workspace
import dev.neo.autoflow.core.label
import dev.neo.autoflow.core.nextAfter
import dev.neo.autoflow.core.summary
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun ScreenHeading(title: String, subtitle: String) {
    Column(Modifier.padding(top = 4.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private enum class DashboardFilter(val label: String) {
    ALL("全部"),
    ENABLED("已启用"),
    DISABLED("已停用"),
    TIMED("定时"),
    EVENTS("设备事件"),
    IMPORT_HOLD("待审阅"),
}

private val shortTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

internal fun triggerIcon(trigger: Trigger): ImageVector = when (trigger) {
    Trigger.Manual -> Icons.Default.TouchApp
    is Trigger.Once, is Trigger.Daily, is Trigger.Interval -> Icons.Default.Schedule
    is Trigger.DeviceEvent -> Icons.Default.Bolt
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DashboardScreen(
    workspace: Workspace,
    query: String,
    onQuery: (String) -> Unit,
    busy: Boolean,
    permissionRevision: Int,
    importHoldIds: Set<String>,
    onCreate: () -> Unit,
    onTemplates: () -> Unit,
    onEdit: (Automation) -> Unit,
    onDuplicate: (Automation) -> Unit,
    onEnable: (String, Boolean) -> Unit,
    onRun: (String) -> Unit,
    onCancelRun: (String) -> Unit,
    onInspectRuns: (String) -> Unit,
    onDelete: (String) -> Unit,
    onPause: (Boolean) -> Unit,
    onKeepScreenOn: (Boolean) -> Unit,
    modifier: Modifier,
) {
    var filterName by rememberSaveable { mutableStateOf(DashboardFilter.ALL.name) }
    val activeFilter = DashboardFilter.valueOf(filterName).let {
        if (it == DashboardFilter.IMPORT_HOLD && importHoldIds.isEmpty()) DashboardFilter.ALL else it
    }
    val latestRuns = remember(workspace.runs) {
        workspace.runs.groupBy { it.automationId }.mapValues { (_, list) -> list.maxBy { it.startedAt } }
    }
    val filtered = remember(workspace.automations, query, activeFilter, importHoldIds) {
        val needle = query.trim()
        workspace.automations.filter { automation ->
            val matchesFilter = when (activeFilter) {
                DashboardFilter.ALL -> true
                DashboardFilter.ENABLED -> automation.enabled
                DashboardFilter.DISABLED -> !automation.enabled
                DashboardFilter.TIMED -> automation.trigger is Trigger.Once || automation.trigger is Trigger.Daily || automation.trigger is Trigger.Interval
                DashboardFilter.EVENTS -> automation.trigger is Trigger.DeviceEvent
                DashboardFilter.IMPORT_HOLD -> automation.id in importHoldIds
            }
            val matchesQuery = needle.isEmpty() ||
                automation.name.contains(needle, true) ||
                automation.description.contains(needle, true) ||
                automation.trigger.summary().contains(needle, true) ||
                automation.actions.any { it.label().contains(needle, true) }
            matchesFilter && matchesQuery
        }
    }
    val context = LocalContext.current
    val exactAllowed = remember(context, permissionRevision) {
        Build.VERSION.SDK_INT < 31 || (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
    }
    LazyColumn(
        modifier,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "heading") {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.weight(1f)) {
                    ScreenHeading("自动化", "${workspace.automations.size} 条规则 · ${workspace.automations.count { it.enabled }} 条启用")
                }
                AutoFlowChoiceChip(
                    selected = workspace.keepScreenOn,
                    onClick = { onKeepScreenOn(!workspace.keepScreenOn) },
                    label = if (workspace.keepScreenOn) "屏幕常亮" else "常亮已关",
                    enabled = !busy,
                    leadingIcon = { Icon(Icons.Default.ScreenLockPortrait, null, Modifier.size(16.dp)) },
                )
            }
        }
        item(key = "pause") {
            val paused = workspace.paused
            val bannerBg by animateColorAsState(
                if (paused) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                AutoFlowMotion.ColorSpring,
                label = "pause-banner-bg",
            )
            val bannerFg by animateColorAsState(
                if (paused) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                AutoFlowMotion.ColorSpring,
                label = "pause-banner-fg",
            )
            val bannerBorder by animateColorAsState(
                if (paused) MaterialTheme.colorScheme.error.copy(alpha = 0.25f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                AutoFlowMotion.ColorSpring,
                label = "pause-banner-border",
            )
            Surface(
                color = bannerBg,
                contentColor = bannerFg,
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, bannerBorder),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    IconBadge(
                        icon = if (paused) Icons.Default.PauseCircleOutline else Icons.Default.Bolt,
                        containerColor = if (paused) MaterialTheme.colorScheme.error.copy(alpha = 0.14f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        contentColor = bannerFg,
                        size = 38.dp,
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(if (paused) "全局已暂停" else "自动化已开放", style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (paused) "计划与手动运行均已停止" else "按已启用规则与权限条件执行",
                            style = MaterialTheme.typography.bodySmall,
                            color = bannerFg.copy(alpha = 0.85f),
                        )
                    }
                    Surface(
                        onClick = { onPause(!paused) },
                        enabled = !busy,
                        shape = MaterialTheme.shapes.small,
                        color = if (paused) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        contentColor = if (paused) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.sizeIn(minHeight = 40.dp),
                    ) {
                        Box(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                            Text(if (paused) "恢复自动化" else "全局暂停", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
        item(key = "search") {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            ) {
                TextField(
                    value = query,
                    onValueChange = onQuery,
                    modifier = Modifier.fillMaxWidth().bringIntoViewOnIme(),
                    label = { Text("搜索名称或描述") },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    leadingIcon = { Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Default.Close, "清除搜索") } },
                )
            }
        }
        if (workspace.automations.size > 1) {
            item(key = "filters") {
                val options = DashboardFilter.entries.filter { it != DashboardFilter.IMPORT_HOLD || importHoldIds.isNotEmpty() }
                HorizontalFilterRail {
                    options.forEach { option ->
                        AutoFlowChoiceChip(
                            selected = activeFilter == option,
                            onClick = { filterName = option.name },
                            label = option.label,
                        )
                    }
                }
            }
        }
        if (filtered.isEmpty()) item(key = "empty") {
            AutoFlowCard(contentPadding = 24.dp, verticalSpacing = 14.dp) {
                IconBadge(
                    icon = if (workspace.automations.isEmpty()) Icons.Default.AutoAwesome else Icons.Default.Search,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    size = 48.dp,
                    iconSize = 24.dp,
                )
                Text(if (workspace.automations.isEmpty()) "还没有自动化" else "没有匹配的自动化", style = MaterialTheme.typography.titleLarge)
                Text(
                    if (workspace.automations.isEmpty()) "新建一条规则，或从通知、充电、静音等内置模板直接起步。" else "换个关键词或筛选条件，查看全部已保存的配置。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ActionFlowRow {
                    if (workspace.automations.isEmpty()) {
                        Button(onClick = onCreate, enabled = !busy, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
                            Icon(Icons.Default.Add, null)
                            Spacer(Modifier.width(6.dp))
                            Text("新建自动化")
                        }
                        OutlinedButton(onClick = onTemplates, enabled = !busy, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
                            Text("查看模板")
                        }
                    } else {
                        OutlinedButton(onClick = { onQuery(""); filterName = DashboardFilter.ALL.name }, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
                            Text(if (query.isNotEmpty()) "清除搜索" else "显示全部规则")
                        }
                    }
                }
            }
        }
        items(filtered, key = { it.id }) { automation ->
            AutomationCard(
                automation = automation,
                paused = workspace.paused,
                busy = busy,
                exactAllowed = exactAllowed,
                running = workspace.runs.any { it.automationId == automation.id && it.status == RunStatus.RUNNING },
                lastRun = latestRuns[automation.id],
                importHeld = automation.id in importHoldIds,
                onEdit = onEdit,
                onDuplicate = onDuplicate,
                onEnable = onEnable,
                onRun = onRun,
                onCancelRun = onCancelRun,
                onInspectRuns = onInspectRuns,
                onDelete = onDelete,
                modifier = Modifier.animateItem(
                    fadeInSpec = AutoFlowMotion.ListFadeSpring,
                    placementSpec = AutoFlowMotion.ListPlacementSpring,
                    fadeOutSpec = AutoFlowMotion.ListFadeSpring,
                ),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutomationCard(
    automation: Automation, paused: Boolean, busy: Boolean, exactAllowed: Boolean, running: Boolean, lastRun: RunRecord?, importHeld: Boolean,
    onEdit: (Automation) -> Unit, onDuplicate: (Automation) -> Unit, onEnable: (String, Boolean) -> Unit,
    onRun: (String) -> Unit, onCancelRun: (String) -> Unit, onInspectRuns: (String) -> Unit, onDelete: (String) -> Unit, modifier: Modifier,
) {
    var expanded by rememberSaveable(automation.id) { mutableStateOf(false) }
    val activeHighlight = automation.enabled && !paused && !importHeld
    AutoFlowCard(
        modifier = modifier,
        borderColor = if (running) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        contentPadding = 16.dp,
        verticalSpacing = 10.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBadge(
                icon = triggerIcon(automation.trigger),
                containerColor = if (activeHighlight) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                contentColor = if (activeHighlight) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(automation.name, style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(
                        text = if (importHeld) "待审阅导入" else if (running) "运行中" else if (automation.enabled) "已启用" else "已停用",
                        tone = when {
                            running || importHeld -> PillTone.ACCENT
                            automation.enabled -> PillTone.POSITIVE
                            else -> PillTone.NEUTRAL
                        },
                        showDot = true,
                    )
                    Text("${actionCount(automation.actions)} 步", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Switch(
                checked = automation.enabled,
                onCheckedChange = { onEnable(automation.id, it) },
                enabled = !busy,
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics {
                    contentDescription = "启用 ${automation.name}"
                    stateDescription = if (automation.enabled) "已启用" else "已停用"
                },
            )
        }
        ChipFlowRow(horizontalSpacing = 6.dp, verticalSpacing = 6.dp) {
            RuleChip(automation.trigger.summary())
            if (automation.conditions.charging) RuleChip("充电中")
            if (automation.conditions.notCharging) RuleChip("未充电")
            if (automation.conditions.wifi) RuleChip("Wi-Fi")
            if (automation.conditions.notWifi) RuleChip("无 Wi-Fi")
            if (automation.conditions.minimumBattery > 0) RuleChip("电量 ≥ ${automation.conditions.minimumBattery}%")
            if (automation.conditions.maximumBattery < 100) RuleChip("电量 ≤ ${automation.conditions.maximumBattery}%")
            if (automation.conditions.screenState != ScreenCondition.ANY) RuleChip(automation.conditions.screenState.label())
            if (!automation.conditions.timeWindowStart.isNullOrEmpty() && !automation.conditions.timeWindowEnd.isNullOrEmpty()) {
                RuleChip("${automation.conditions.timeWindowStart}–${automation.conditions.timeWindowEnd}")
            }
            if (automation.cooldownSeconds > 0) RuleChip("冷却 ${automation.cooldownSeconds}s")
            if (automation.collisionPolicy == CollisionPolicy.ABORT_EXISTING) RuleChip("重入覆盖")
        }
        if (running) {
            Text("正在运行 · 请在记录中查看真实结果", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        } else if (lastRun != null) {
            val timeText = shortTimeFormatter.withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(lastRun.startedAt))
            val runSummary = when (lastRun.status) {
                RunStatus.SUCCEEDED -> "上次成功 · $timeText"
                RunStatus.FAILED -> "上次失败 · $timeText"
                RunStatus.SKIPPED -> "上次跳过 · $timeText"
                RunStatus.CANCELLED -> "上次已取消 · $timeText"
                RunStatus.INTERRUPTED -> "上次中断 · $timeText"
                RunStatus.RUNNING -> "运行中 · $timeText"
            }
            val isError = lastRun.status in setOf(RunStatus.FAILED, RunStatus.INTERRUPTED)
            Surface(
                onClick = { onInspectRuns(automation.id) },
                enabled = !busy,
                shape = MaterialTheme.shapes.small,
                color = if (isError) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Row(
                    Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Default.History, null, Modifier.size(16.dp), tint = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "$runSummary · 查看记录",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Text(
            if (importHeld) "此配置来自导入；请先点击编辑检查参数并保存，或显式启用后再运行。" else scheduleNote(automation, paused, exactAllowed),
            style = MaterialTheme.typography.bodySmall,
            color = if (paused || (automation.exact && !exactAllowed && automation.enabled)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AutoFlowDivider()
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilledTonalButton(
                    onClick = { onRun(automation.id) },
                    enabled = !paused && !busy && !running && !importHeld,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                    modifier = Modifier.sizeIn(minHeight = 44.dp).semantics { contentDescription = if (running) "运行中 ${automation.name}" else "立即运行 ${automation.name}" },
                ) {
                    Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (running) "运行中" else "运行")
                }
                if (running) {
                    OutlinedButton(onClick = { onCancelRun(automation.id) }, enabled = !busy, modifier = Modifier.sizeIn(minHeight = 44.dp)) {
                        Icon(Icons.Default.Stop, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("停止")
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { onEdit(automation) }, enabled = !busy, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                    Icon(Icons.Default.Edit, "编辑 ${automation.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { expanded = !expanded }, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics { stateDescription = if (expanded) "已展开" else "已收起" }) {
                    ExpandChevron(
                        expanded = expanded,
                        contentDescription = "${if (expanded) "收起" else "展开"} ${automation.name} 的配置摘要",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            AnimatedVisibility(expanded, enter = AutoFlowMotion.expandEnter, exit = AutoFlowMotion.expandExit) {
                Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (automation.description.isNotBlank()) Text(automation.description, style = MaterialTheme.typography.bodyMedium)
                    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            automation.actions.forEachIndexed { index, action ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("%02d".format(index + 1), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
                                    Text(action.label(), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    ActionFlowRow {
                        TextButton(onClick = { onDuplicate(automation) }, enabled = !busy, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
                            Icon(Icons.Default.ContentCopy, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("复制副本")
                        }
                        TextButton(onClick = { onDelete(automation.id) }, enabled = !busy, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
                            Icon(Icons.Default.Delete, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.width(4.dp))
                            Text("删除自动化", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

private fun scheduleNote(automation: Automation, paused: Boolean, exactAllowed: Boolean): String {
    if (paused) return "全局已暂停 · 不会自动执行"
    if (!automation.enabled) return "配置已停用 · 仍可手动试运行"
    if (automation.trigger == Trigger.Manual) return "仅在你手动运行时执行"
    if (automation.trigger is Trigger.DeviceEvent) return "等待设备事件 · 请在设置中检查监听状态"
    if (automation.exact && !exactAllowed) return "调度受阻 · 请在设置中允许精确闹钟"
    val next = automation.trigger.nextAfter(Instant.now()) ?: return "没有未来计划 · 未登记票据的过期配置不补跑；仍有效且未认领的票据至多补执行一次"
    val nextLocal = next.atZone(ZoneId.systemDefault())
    val pattern = if (nextLocal.second == 0) "M月d日 HH:mm" else "M月d日 HH:mm:ss"
    val formatted = DateTimeFormatter.ofPattern(pattern).format(nextLocal)
    return "下一计划 $formatted · ${if (automation.exact) "精确闹钟，动作仍可能延后" else "弹性触发，可能延后"}"
}

@Composable
internal fun RuleChip(text: String) {
    StatusPill(text, PillTone.NEUTRAL)
}
