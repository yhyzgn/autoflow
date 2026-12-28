package dev.neo.autoflow.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.Automation
import dev.neo.autoflow.core.Conditions
import dev.neo.autoflow.core.EventKind
import dev.neo.autoflow.core.ScreenCondition
import dev.neo.autoflow.core.Trigger
import dev.neo.autoflow.core.formatClockTime
import dev.neo.autoflow.core.label
import dev.neo.autoflow.core.parseClockTimeParts
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

@Composable
internal fun EditorTextField(value: String, onChange: (String) -> Unit, label: String, singleLine: Boolean = false, error: String? = null) {
    val focusManager = LocalFocusManager.current
    // Tab navigates the form instead of inserting invisible tabs in multiline fields.
    val modifier = Modifier.fillMaxWidth().bringIntoViewOnIme().onPreviewKeyEvent { event ->
        if (event.key == Key.Tab && !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed) {
            if (event.type == KeyEventType.KeyDown) focusManager.moveFocus(if (event.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
            true
        } else false
    }
    OutlinedTextField(value, onChange, modifier, label = { Text(label) }, singleLine = singleLine, maxLines = if (singleLine) 1 else 6, isError = error != null,
        shape = MaterialTheme.shapes.small, enabled = LocalEditorEnabled.current, supportingText = if (error == null) null else { { Text(error) } })
}

internal fun Trigger.isTimeTrigger(): Boolean = this is Trigger.Once || this is Trigger.Daily || this is Trigger.Interval

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TriggerFields(trigger: Trigger, onChange: (Trigger) -> Unit) {
    val names = listOf("手动", "每天", "指定日期", "间隔", "设备事件")
    val selected = when (trigger) { Trigger.Manual -> 0; is Trigger.Daily -> 1; is Trigger.Once -> 2; is Trigger.Interval -> 3; is Trigger.DeviceEvent -> 4 }
    ChipFlowRow {
        names.forEachIndexed { index, name ->
            AutoFlowChoiceChip(
                selected = selected == index,
                onClick = { if (index != selected) onChange(newTrigger(index)) },
                label = name,
                enabled = LocalEditorEnabled.current,
            )
        }
    }
    AnimatedContent(
        targetState = trigger,
        contentKey = { it.javaClass.name },
        transitionSpec = {
            ((fadeIn(AutoFlowMotion.ListFadeSpring) + scaleIn(AutoFlowMotion.SnappySpring, initialScale = 0.97f)) togetherWith
                fadeOut(spring(stiffness = 650f)))
                .using(SizeTransform(clip = false) { _, _ -> AutoFlowMotion.ExpandSizeSpring })
        },
        label = "触发类型",
    ) { shown ->
        CompositionLocalProvider(LocalEditorEnabled provides (LocalEditorEnabled.current && shown.javaClass == trigger.javaClass)) {
            Column(verticalArrangement = Arrangement.spacedBy(AutoFlowSpace.CardGap)) {
                when (shown) {
                    Trigger.Manual -> FieldHint("仅点击“立即运行”时执行。")
                    is Trigger.Daily -> DailyFields(shown, onChange)
                    is Trigger.Once -> OnceFields(shown, onChange)
                    is Trigger.Interval -> {
                        NumberEditor(shown.minutes.toString(), "重复间隔（分钟，15–525600）", 15L..525600L) { onChange(shown.copy(minutes = it.toLongOrNull() ?: -1)) }
                        QuickPresetRow(listOf(15L to "15 分钟", 30L to "30 分钟", 60L to "1 小时", 1440L to "每天"), shown.minutes) {
                            onChange(shown.copy(minutes = it))
                        }
                        FieldHint("按锚点计算时间槽；仍有效且未认领的已登记票据至多补执行一次，不补齐所有错过的槽。")
                        DateTimeFields(shown.anchorEpochMillis) { onChange(shown.copy(anchorEpochMillis = it)) }
                    }
                    is Trigger.DeviceEvent -> {
                        ChipFlowRow {
                            EventKind.entries.forEach { event ->
                                AutoFlowChoiceChip(
                                    selected = shown.event == event,
                                    onClick = { onChange(shown.copy(event = event)) },
                                    label = eventTitle(event),
                                    enabled = LocalEditorEnabled.current,
                                )
                            }
                        }
                        val eventHelp = when (shown.event) {
                            EventKind.CHARGING_CONNECTED -> "开始充电或接入电源时触发。"
                            EventKind.CHARGING_DISCONNECTED -> "停止充电或断开电源时触发。"
                            EventKind.BOOT_COMPLETED -> "实际开机完成时触发，重新打开应用不会模拟开机。"
                            EventKind.SCREEN_OFF -> "屏幕熄灭时触发。"
                            EventKind.SCREEN_ON -> "屏幕点亮时触发。"
                            EventKind.WIFI_CONNECTED -> "设备连上 Wi-Fi 网络时触发，不是打开 Wi-Fi 开关时。"
                            EventKind.WIFI_DISCONNECTED -> "设备失去 Wi-Fi 网络连接时触发。"
                            EventKind.BATTERY_LOW -> "系统发出低电量警告时触发。"
                            EventKind.BATTERY_OKAY -> "设备从低电量恢复正常时触发。"
                            EventKind.HEADSET_PLUGGED -> "插入有线耳机时触发。"
                            EventKind.HEADSET_UNPLUGGED -> "拔出有线耳机时触发。"
                            EventKind.AIRPLANE_MODE_ON -> "开启飞行模式时触发。"
                            EventKind.AIRPLANE_MODE_OFF -> "关闭飞行模式时触发。"
                            EventKind.USER_PRESENT -> "用户解锁屏幕进入桌面时触发。"
                        }
                        val monitorHelp = if (shown.event == EventKind.BOOT_COMPLETED) "" else "需要前台设备事件监听和持续通知；屏幕与 Wi-Fi 事件只在监听服务运行时接收。"
                        FieldHint("$eventHelp $monitorHelp")
                    }
                }
            }
        }
    }
}

private fun newTrigger(index: Int): Trigger = when (index) {
    0 -> Trigger.Manual
    1 -> Trigger.Daily()
    2 -> Trigger.Once(System.currentTimeMillis() + 86_400_000)
    3 -> Trigger.Interval()
    else -> Trigger.DeviceEvent(EventKind.CHARGING_CONNECTED)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DailyFields(trigger: Trigger.Daily, onChange: (Trigger) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, enabled = LocalEditorEnabled.current, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
        Icon(Icons.Default.Schedule, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("时间  %02d:%02d:%02d".format(trigger.hour, trigger.minute, trigger.second), fontFamily = FontFamily.Monospace)
    }
    FieldLabel("快捷选择或自定义星期（至少一天）")
    ChipFlowRow {
        val presets = listOf("全部" to (1..7).toSet(), "工作日" to (1..5).toSet(), "周末" to setOf(6, 7))
        presets.forEach { (label, days) ->
            AutoFlowChoiceChip(
                selected = trigger.days == days,
                onClick = { onChange(trigger.copy(days = days)) },
                label = label,
                enabled = LocalEditorEnabled.current,
            )
        }
    }
    ChipFlowRow {
        (1..7).forEach { day ->
            AutoFlowChoiceChip(
                selected = day in trigger.days,
                onClick = { onChange(trigger.copy(days = if (day in trigger.days) trigger.days - day else trigger.days + day)) },
                label = "周${"一二三四五六日"[day - 1]}",
                enabled = LocalEditorEnabled.current,
            )
        }
    }
    if (open) {
        TimeWheelPickerSheet(
            initialHour = trigger.hour,
            initialMinute = trigger.minute,
            initialSecond = trigger.second,
            title = "选择每日执行时间",
            subtitle = "滑动或点选时、分、秒；开启“精确触发”可按秒级定时",
            onDismiss = { open = false },
            onConfirm = { hour, minute, second ->
                onChange(trigger.copy(hour = hour, minute = minute, second = second))
                open = false
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnceFields(trigger: Trigger.Once, onChange: (Trigger) -> Unit) {
    DateTimeFields(trigger.atEpochMillis) { onChange(trigger.copy(atEpochMillis = it)) }
    FieldLabel("快捷偏移")
    ChipFlowRow {
        listOf(
            30_000L to "30 秒后",
            60_000L to "1 分钟后",
            5 * 60_000L to "5 分钟后",
            60 * 60_000L to "1 小时后",
        ).forEach { (offsetMs, label) ->
            AutoFlowChoiceChip(
                selected = false,
                onClick = {
                    val target = ((System.currentTimeMillis() + offsetMs) / 1000L) * 1000L
                    onChange(trigger.copy(atEpochMillis = target))
                },
                label = label,
                enabled = LocalEditorEnabled.current,
            )
        }
    }
    if (trigger.atEpochMillis <= System.currentTimeMillis()) Text("此时间已过去。未登记票据的新配置不会自动执行；仍有效且未认领的已登记票据至多补执行一次。已经开始的执行不会重放。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
}

@Composable
private fun DateTimeFields(epoch: Long, onChange: (Long) -> Unit) {
    val local = remember(epoch) { Instant.ofEpochMilli(epoch).atZone(ZoneId.systemDefault()) }
    var dateOpen by rememberSaveable { mutableStateOf(false) }
    var timeOpen by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { dateOpen = true }, enabled = LocalEditorEnabled.current, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
            Icon(Icons.Default.CalendarMonth, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("日期  ${local.toLocalDate()}", fontFamily = FontFamily.Monospace)
        }
        OutlinedButton(onClick = { timeOpen = true }, enabled = LocalEditorEnabled.current, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
            Icon(Icons.Default.Schedule, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("时间  %02d:%02d:%02d".format(local.hour, local.minute, local.second), fontFamily = FontFamily.Monospace)
        }
    }
    if (dateOpen) {
        DatePickerSheet(
            initialEpochMillis = epoch,
            onDismiss = { dateOpen = false },
            onConfirm = { selectedUtcMillis ->
                onChange(withPickerDate(epoch, selectedUtcMillis))
                dateOpen = false
            },
        )
    }
    if (timeOpen) {
        TimeWheelPickerSheet(
            initialHour = local.hour,
            initialMinute = local.minute,
            initialSecond = local.second,
            title = "选择执行时间",
            subtitle = "滑动或点选时、分、秒（24 小时制）",
            onDismiss = { timeOpen = false },
            onConfirm = { hour, minute, second ->
                onChange(local.withHour(hour).withMinute(minute).withSecond(second).withNano(0).toInstant().toEpochMilli())
                timeOpen = false
            },
        )
    }
}

internal fun withPickerDate(epoch: Long, selectedDateMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
    // Picker millis label a UTC calendar day, not an instant in the device's zone.
    val date = Instant.ofEpochMilli(selectedDateMillis).atOffset(ZoneOffset.UTC).toLocalDate()
    val local = Instant.ofEpochMilli(epoch).atZone(zone)
    return local.with(date).withNano(0).toInstant().toEpochMilli()
}

@Composable
internal fun ExactField(automation: Automation, onChange: (Boolean) -> Unit) {
    val enabled = automation.trigger.isTimeTrigger()
    Row(Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("精确触发", style = MaterialTheme.typography.titleSmall)
            FieldHint(if (enabled) "精确权限不足时会阻塞，不会静默降级。" else "仅时间类触发器可用")
        }
        Switch(enabled && automation.exact, onChange, enabled = enabled && LocalEditorEnabled.current, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics { contentDescription = "精确触发" })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ConditionFields(value: Conditions, onChange: (Conditions) -> Unit) {
    Row(
        Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp).clickable(enabled = LocalEditorEnabled.current) {
            val next = !value.charging
            onChange(value.copy(charging = next, notCharging = if (next) false else value.notCharging))
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(value.charging, { onChange(value.copy(charging = it, notCharging = if (it) false else value.notCharging)) }, enabled = LocalEditorEnabled.current, modifier = Modifier.semantics { contentDescription = "需要充电" })
        Text("需要充电")
    }
    Row(
        Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp).clickable(enabled = LocalEditorEnabled.current) {
            val next = !value.notCharging
            onChange(value.copy(notCharging = next, charging = if (next) false else value.charging))
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(value.notCharging, { onChange(value.copy(notCharging = it, charging = if (it) false else value.charging)) }, enabled = LocalEditorEnabled.current, modifier = Modifier.semantics { contentDescription = "要求未充电" })
        Text("要求未充电")
    }
    Row(
        Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp).clickable(enabled = LocalEditorEnabled.current) {
            val next = !value.wifi
            onChange(value.copy(wifi = next, notWifi = if (next) false else value.notWifi))
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(value.wifi, { onChange(value.copy(wifi = it, notWifi = if (it) false else value.notWifi)) }, enabled = LocalEditorEnabled.current, modifier = Modifier.semantics { contentDescription = "需要 Wi-Fi" })
        Text("需要 Wi-Fi")
    }
    Row(
        Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp).clickable(enabled = LocalEditorEnabled.current) {
            val next = !value.notWifi
            onChange(value.copy(notWifi = next, wifi = if (next) false else value.wifi))
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(value.notWifi, { onChange(value.copy(notWifi = it, wifi = if (it) false else value.wifi)) }, enabled = LocalEditorEnabled.current, modifier = Modifier.semantics { contentDescription = "要求未连 Wi-Fi" })
        Text("要求未连 Wi-Fi")
    }
    NumberEditor(value.minimumBattery.toString(), "最低电量（0–100%，0 表示不限制）", 0L..100L) { onChange(value.copy(minimumBattery = it.toIntOrNull() ?: -1)) }
    PercentageSlider(value.minimumBattery, "最低电量滑块") { onChange(value.copy(minimumBattery = it)) }
    NumberEditor(value.maximumBattery.toString(), "最高电量（0–100%，100 表示不限制）", 0L..100L) { onChange(value.copy(maximumBattery = it.toIntOrNull() ?: -1)) }
    PercentageSlider(value.maximumBattery, "最高电量滑块") { onChange(value.copy(maximumBattery = it)) }
    FlowChoice("屏幕状态", value.screenState, ScreenCondition.entries.map { it to it.label() }) {
        onChange(value.copy(screenState = it))
    }
    FieldLabel("允许时间段（支持跨夜，例如 22:00 到 07:00）")
    ChipFlowRow {
        val windows = listOf(
            Triple("全天不限", null, null),
            Triple("白天 08:00–22:00", "08:00", "22:00"),
            Triple("夜间 22:00–07:00", "22:00", "07:00"),
        )
        windows.forEach { (label, start, end) ->
            AutoFlowChoiceChip(
                selected = value.timeWindowStart == start && value.timeWindowEnd == end,
                onClick = { onChange(value.copy(timeWindowStart = start, timeWindowEnd = end)) },
                label = label,
                enabled = LocalEditorEnabled.current,
            )
        }
    }
    val startVal = value.timeWindowStart
    val endVal = value.timeWindowEnd
    var windowPickerTarget by rememberSaveable { mutableStateOf<String?>(null) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { windowPickerTarget = "start" },
            enabled = LocalEditorEnabled.current,
            modifier = Modifier.weight(1f).sizeIn(minHeight = 48.dp),
        ) {
            Icon(Icons.Default.Schedule, null, Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (startVal.isNullOrEmpty()) "开始时间" else "始 $startVal", fontFamily = FontFamily.Monospace)
        }
        OutlinedButton(
            onClick = { windowPickerTarget = "end" },
            enabled = LocalEditorEnabled.current,
            modifier = Modifier.weight(1f).sizeIn(minHeight = 48.dp),
        ) {
            Icon(Icons.Default.Schedule, null, Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (endVal.isNullOrEmpty()) "结束时间" else "止 $endVal", fontFamily = FontFamily.Monospace)
        }
    }
    if (!startVal.isNullOrEmpty() || !endVal.isNullOrEmpty()) {
        TextButton(
            onClick = { onChange(value.copy(timeWindowStart = null, timeWindowEnd = null)) },
            enabled = LocalEditorEnabled.current,
            modifier = Modifier.sizeIn(minHeight = 44.dp),
        ) {
            Icon(Icons.Default.Close, null, Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("清除时间段限制")
        }
    }
    when (windowPickerTarget) {
        "start" -> {
            val (h, m, s) = startVal?.let(::parseClockTimeParts) ?: Triple(8, 0, 0)
            TimeWheelPickerSheet(
                initialHour = h,
                initialMinute = m,
                initialSecond = s,
                title = "选择允许开始时间",
                subtitle = "支持秒级精度，跨夜时间段会自动识别",
                onDismiss = { windowPickerTarget = null },
                onConfirm = { hour, minute, second ->
                    val formatted = formatClockTime(hour, minute, second)
                    val nextEnd = endVal ?: "22:00"
                    onChange(value.copy(timeWindowStart = formatted, timeWindowEnd = nextEnd))
                    windowPickerTarget = null
                },
            )
        }
        "end" -> {
            val (h, m, s) = endVal?.let(::parseClockTimeParts) ?: Triple(22, 0, 0)
            TimeWheelPickerSheet(
                initialHour = h,
                initialMinute = m,
                initialSecond = s,
                title = "选择允许结束时间",
                subtitle = "支持秒级精度，跨夜时间段会自动识别",
                onDismiss = { windowPickerTarget = null },
                onConfirm = { hour, minute, second ->
                    val formatted = formatClockTime(hour, minute, second)
                    val nextStart = startVal ?: "08:00"
                    onChange(value.copy(timeWindowStart = nextStart, timeWindowEnd = formatted))
                    windowPickerTarget = null
                },
            )
        }
    }
}

@Composable
internal fun NumberEditor(value: String, label: String, range: LongRange, onChange: (String) -> Unit) {
    var text by rememberSaveable(label) { mutableStateOf(value) }
    var oversized by remember { mutableStateOf(false) }
    LaunchedEffect(value) {
        if (text.toLongOrNull() != value.toLongOrNull() && !(text.toLongOrNull() == null && value == "-1")) text = value
    }
    val number = text.toLongOrNull()
    val invalid = number == null || number !in range
    OutlinedTextField(text, { next ->
        oversized = next.length > 500
        if (!oversized) { text = next; onChange(next) }
    }, Modifier.fillMaxWidth().bringIntoViewOnIme(), label = { Text(label) }, singleLine = true, shape = MaterialTheme.shapes.small, enabled = LocalEditorEnabled.current,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = invalid || oversized,
        supportingText = { if (oversized) Text("数字输入最多 500 字符，超长内容未被接受") else if (invalid) Text("请输入 ${range.first}–${range.last} 范围内的整数") })
}

private fun eventTitle(event: EventKind): String = when (event) {
    EventKind.CHARGING_CONNECTED -> "接入电源"
    EventKind.CHARGING_DISCONNECTED -> "断开电源"
    EventKind.BOOT_COMPLETED -> "设备重启"
    EventKind.SCREEN_OFF -> "屏幕关闭"
    EventKind.SCREEN_ON -> "屏幕点亮"
    EventKind.WIFI_CONNECTED -> "Wi-Fi 已连接"
    EventKind.WIFI_DISCONNECTED -> "Wi-Fi 已断开"
    EventKind.BATTERY_LOW -> "电量不足"
    EventKind.BATTERY_OKAY -> "电量恢复"
    EventKind.HEADSET_PLUGGED -> "插入耳机"
    EventKind.HEADSET_UNPLUGGED -> "拔出耳机"
    EventKind.AIRPLANE_MODE_ON -> "开启飞行模式"
    EventKind.AIRPLANE_MODE_OFF -> "关闭飞行模式"
    EventKind.USER_PRESENT -> "解锁屏幕"
}

internal fun actionCount(items: List<Action>): Int = items.sumOf { action -> when (action) {
    is Action.Branch -> 1 + actionCount(action.ifTrue) + actionCount(action.ifFalse)
    is Action.Loop -> 1 + actionCount(action.body)
    else -> 1
} }

internal fun LazyListScope.actionEditorItems(
    actions: List<Action>, identities: List<ActionEditorIdentity>, path: String, depth: Int, total: Int,
    listId: String = "root", loopDepth: Int = 0,
    variables: List<VariableDescriptor> = collectVariableDescriptors(emptyList()),
    availableTasks: List<Pair<String, String>> = emptyList(),
    collapseEpoch: Int = 0,
    cardsDefaultExpanded: Boolean = true,
    onChange: (List<Action>, List<ActionEditorIdentity>) -> Unit,
) {
    val siblingLabels = actions.mapNotNull { it.stepLabel?.takeIf { label -> label.isNotEmpty() } }.distinct()
    actions.forEachIndexed { index, action ->
        val identity = identities[index]
        fun replace(next: Action, nextIdentity: ActionEditorIdentity = identity) {
            onChange(actions.toMutableList().apply { set(index, next) }, identities.toMutableList().apply { set(index, nextIdentity) })
        }
        item(key = identity.id) {
            Column(
                Modifier
                    .animateItem(
                        fadeInSpec = AutoFlowMotion.ListFadeSpring,
                        placementSpec = AutoFlowMotion.ListPlacementSpring,
                        fadeOutSpec = AutoFlowMotion.ListFadeSpring,
                    )
                    .padding(start = minOf(depth, 2).times(8).dp),
            ) {
                ActionCard(
                    action = action,
                    identity = identity.id,
                    index = index,
                    count = actions.size,
                    path = path,
                    inLoop = loopDepth > 0,
                    canDuplicate = total + actionCount(listOf(action)) <= 200,
                    variables = variables,
                    siblingLabels = siblingLabels,
                    availableTasks = availableTasks,
                    collapseEpoch = collapseEpoch,
                    cardsDefaultExpanded = cardsDefaultExpanded,
                    onChange = { replace(it) },
                    onRemove = {
                        onChange(actions.toMutableList().apply { removeAt(index) }, identities.toMutableList().apply { removeAt(index) })
                    },
                    onDuplicate = {
                        val copy = action.withCommon(stepLabel = null)
                        val copyIdentity = actionEditorIdentities(listOf(copy)).single()
                        onChange(
                            actions.toMutableList().apply { add(index + 1, copy) },
                            identities.toMutableList().apply { add(index + 1, copyIdentity) },
                        )
                    },
                    onMove = { delta ->
                        val target = index + delta
                        if (target in actions.indices) {
                            val moved = actions.toMutableList().apply { add(target, removeAt(index)) }
                            val movedIdentities = identities.toMutableList().apply { add(target, removeAt(index)) }
                            onChange(moved, movedIdentities)
                        }
                    },
                )
            }
        }
        if (action is Action.Branch) {
            item(key = "${identity.id}:true-heading") { BranchHeading("$path${index + 1} · 满足条件时", depth) }
            actionEditorItems(action.ifTrue, identity.ifTrue, "$path${index + 1}.真 /", depth + 1, total, "${identity.id}:true", loopDepth, variables, availableTasks, collapseEpoch, cardsDefaultExpanded) { next, nextKeys ->
                replace(action.copy(ifTrue = next), identity.copy(ifTrue = nextKeys))
            }
            item(key = "${identity.id}:false-heading") { BranchHeading("$path${index + 1} · 不满足条件时", depth) }
            actionEditorItems(action.ifFalse, identity.ifFalse, "$path${index + 1}.假 /", depth + 1, total, "${identity.id}:false", loopDepth, variables, availableTasks, collapseEpoch, cardsDefaultExpanded) { next, nextKeys ->
                replace(action.copy(ifFalse = next), identity.copy(ifFalse = nextKeys))
            }
        }
        if (action is Action.Loop) {
            item(key = "${identity.id}:body-heading") { BranchHeading("$path${index + 1} · 每轮执行", depth) }
            actionEditorItems(action.body, identity.body, "$path${index + 1}.循环 /", depth + 1, total, "${identity.id}:body", loopDepth + 1, variables, availableTasks, collapseEpoch, cardsDefaultExpanded) { next, nextKeys ->
                replace(action.copy(body = next), identity.copy(body = nextKeys))
            }
        }
    }
    item(key = "$listId:add") {
        Column(
            Modifier
                .animateItem(
                    fadeInSpec = AutoFlowMotion.ListFadeSpring,
                    placementSpec = AutoFlowMotion.ListPlacementSpring,
                    fadeOutSpec = AutoFlowMotion.ListFadeSpring,
                )
                .padding(start = minOf(depth, 2).times(8).dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AddAction(depth, total) { added ->
                onChange(actions + added, identities + actionEditorIdentities(listOf(added)))
            }
            if (depth >= 8) Text("此处最多 8 层，仅能添加非分支、非循环动作。", style = MaterialTheme.typography.bodyMedium)
            if (total >= 200) Text("已达到 200 个动作上限，删除后可继续添加。", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun BranchHeading(title: String, depth: Int) {
    Text(title, Modifier.padding(start = minOf(depth + 1, 2).times(8).dp, top = 12.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun AddAction(depth: Int, total: Int, onAdd: (Action) -> Unit) {
    var libraryOpen by remember { mutableStateOf(false) }
    OutlinedButton(
        onClick = { libraryOpen = true },
        enabled = LocalEditorEnabled.current && total < 200,
        modifier = Modifier.sizeIn(minHeight = 48.dp),
    ) {
        Icon(Icons.Default.Add, null)
        Spacer(Modifier.width(6.dp))
        Text("添加动作")
    }
    if (libraryOpen) {
        ActionLibraryDialog(depth = depth, total = total, onSelect = onAdd, onDismiss = { libraryOpen = false })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionCard(
    action: Action,
    identity: String,
    index: Int,
    count: Int,
    path: String,
    inLoop: Boolean,
    canDuplicate: Boolean,
    variables: List<VariableDescriptor>,
    siblingLabels: List<String>,
    availableTasks: List<Pair<String, String>>,
    collapseEpoch: Int,
    cardsDefaultExpanded: Boolean,
    onChange: (Action) -> Unit,
    onRemove: () -> Unit,
    onDuplicate: () -> Unit,
    onMove: (Int) -> Unit,
) {
    var expanded by rememberSaveable(identity) { mutableStateOf(true) }
    LaunchedEffect(collapseEpoch) {
        if (collapseEpoch > 0) expanded = cardsDefaultExpanded
    }
    AutoFlowCard(
        modifier = Modifier.testTag("action:$identity"),
        contentPadding = 16.dp,
        verticalSpacing = 10.dp,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.extraSmall) {
                Text(
                    "%02d".format(index + 1),
                    Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${path.ifBlank { "动作" }} ${index + 1} · ${action.label()}", style = MaterialTheme.typography.titleMedium)
                if (!expanded) {
                    Text(actionPreviewSummary(action), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            IconButton(
                onClick = { expanded = !expanded },
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics {
                    contentDescription = "${if (expanded) "收起" else "展开"}动作 ${index + 1}：${action.label()}"
                    stateDescription = if (expanded) "已展开" else "已收起"
                },
            ) {
                ExpandChevron(expanded = expanded)
            }
        }
        Column(Modifier.fillMaxWidth()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.small,
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (action.guard != null) "已设动作条件" else "顺序与操作",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (action.guard != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    IconButton(onClick = { onMove(-1) }, enabled = index > 0 && LocalEditorEnabled.current, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics { contentDescription = "上移动作 ${index + 1}：${action.label()}" }) { Icon(Icons.Default.ArrowUpward, null) }
                    IconButton(onClick = { onMove(1) }, enabled = index < count - 1 && LocalEditorEnabled.current, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics { contentDescription = "下移动作 ${index + 1}：${action.label()}" }) { Icon(Icons.Default.ArrowDownward, null) }
                    IconButton(onClick = onDuplicate, enabled = canDuplicate && LocalEditorEnabled.current, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics { contentDescription = "复制动作 ${index + 1}：${action.label()}" }) { Icon(Icons.Default.ContentCopy, null) }
                    IconButton(onClick = onRemove, enabled = LocalEditorEnabled.current, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics { contentDescription = "删除动作 ${index + 1}：${action.label()}" }) { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) }
                }
            }
            AnimatedVisibility(expanded, enter = AutoFlowMotion.expandEnter, exit = AutoFlowMotion.expandExit) {
                Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionGuardFields(action, identity, index, onChange)
                    ActionSpecificFields(action, inLoop, variables, siblingLabels, availableTasks, onChange)
                    ActionCommonOptions(action, identity, onChange)
                }
            }
        }
    }
}
