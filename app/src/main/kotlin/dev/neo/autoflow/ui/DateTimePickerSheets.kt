package dev.neo.autoflow.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.abs
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeWheelPickerSheet(
    initialHour: Int,
    initialMinute: Int,
    initialSecond: Int = 0,
    title: String = "选择时间",
    subtitle: String = "上下滑动或点选时、分、秒（24 小时制）",
    onDismiss: () -> Unit,
    onConfirm: (hour: Int, minute: Int, second: Int) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var hour by remember(initialHour) { mutableIntStateOf(initialHour.coerceIn(0, 23)) }
    var minute by remember(initialMinute) { mutableIntStateOf(initialMinute.coerceIn(0, 59)) }
    var second by remember(initialSecond) { mutableIntStateOf(initialSecond.coerceIn(0, 59)) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                    Icon(Icons.Default.Close, "关闭时间选择器")
                }
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "%02d:%02d:%02d".format(hour, minute, second),
                    style = MaterialTheme.typography.displaySmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                )
            }

            HorizontalFilterRail {
                AutoFlowChoiceChip(
                    selected = false,
                    onClick = {
                        val now = LocalTime.now()
                        hour = now.hour
                        minute = now.minute
                        second = now.second
                    },
                    label = "当前时间",
                )
                AutoFlowChoiceChip(
                    selected = second == 0,
                    onClick = { second = 0 },
                    label = "秒归零 (:00)",
                )
                listOf(
                    Triple(8, 0, 0) to "08:00:00",
                    Triple(12, 0, 0) to "12:00:00",
                    Triple(18, 0, 0) to "18:00:00",
                    Triple(22, 0, 0) to "22:00:00",
                ).forEach { (preset, label) ->
                    AutoFlowChoiceChip(
                        selected = hour == preset.first && minute == preset.second && second == preset.third,
                        onClick = {
                            hour = preset.first
                            minute = preset.second
                            second = preset.third
                        },
                        label = label,
                    )
                }
            }

            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        Text("时", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                        Text("", modifier = Modifier.padding(horizontal = 4.dp))
                        Text("分", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                        Text("", modifier = Modifier.padding(horizontal = 4.dp))
                        Text("秒", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        TimeWheelColumn(
                            value = hour,
                            range = 0..23,
                            unitLabel = "小时",
                            tag = "wheel-hour",
                            modifier = Modifier.weight(1f),
                            onSelect = { hour = it },
                        )
                        Text(":", style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TimeWheelColumn(
                            value = minute,
                            range = 0..59,
                            unitLabel = "分钟",
                            tag = "wheel-minute",
                            modifier = Modifier.weight(1f),
                            onSelect = { minute = it },
                        )
                        Text(":", style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TimeWheelColumn(
                            value = second,
                            range = 0..59,
                            unitLabel = "秒",
                            tag = "wheel-second",
                            modifier = Modifier.weight(1f),
                            onSelect = { second = it },
                        )
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.weight(1f).sizeIn(minHeight = 48.dp),
                ) { Text("取消") }
                Button(
                    onClick = { onConfirm(hour, minute, second) },
                    enabled = LocalEditorEnabled.current,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.weight(1f).sizeIn(minHeight = 48.dp),
                ) { Text("确定") }
            }
        }
    }
}

@Composable
private fun TimeWheelColumn(
    value: Int,
    range: IntRange,
    unitLabel: String,
    tag: String,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) {
    val items = remember(range) { range.toList() }
    val itemHeight = 44.dp
    val visibleCount = 5
    val itemHeightPx = with(LocalDensity.current) { itemHeight.roundToPx() }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (value - range.first).coerceIn(0, items.lastIndex))
    val flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)
    val scope = rememberCoroutineScope()
    val currentValue by rememberUpdatedState(value)
    val currentOnSelect by rememberUpdatedState(onSelect)
    var programmaticScroll by remember { mutableStateOf(false) }

    LaunchedEffect(value) {
        val targetIndex = (value - range.first).coerceIn(0, items.lastIndex)
        if (!listState.isScrollInProgress && listState.firstVisibleItemIndex != targetIndex) {
            programmaticScroll = true
            try {
                listState.scrollToItem(targetIndex)
            } finally {
                programmaticScroll = false
            }
        }
    }

    LaunchedEffect(listState, items, itemHeightPx) {
        snapshotFlow {
            val offset = listState.firstVisibleItemScrollOffset
            val idx = listState.firstVisibleItemIndex + if (offset > itemHeightPx / 2) 1 else 0
            idx.coerceIn(0, items.lastIndex)
        }.distinctUntilChanged().collect { idx ->
            if (!programmaticScroll) {
                val next = items[idx]
                if (next != currentValue) currentOnSelect(next)
            }
        }
    }

    Box(
        modifier = modifier.height(itemHeight * visibleCount),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(itemHeight)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)),
        )
        LazyColumn(
            state = listState,
            flingBehavior = flingBehavior,
            contentPadding = PaddingValues(vertical = itemHeight * (visibleCount / 2)),
            modifier = Modifier.fillMaxWidth().height(itemHeight * visibleCount).testTag(tag),
        ) {
            items(items.size, key = { items[it] }) { index ->
                val number = items[index]
                val distance = abs(number - value)
                val isSelected = distance == 0
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(itemHeight)
                        .semantics { contentDescription = "$unitLabel %02d".format(number) }
                        .clickable {
                            currentOnSelect(number)
                            scope.launch {
                                programmaticScroll = true
                                try {
                                    listState.animateScrollToItem(index)
                                } finally {
                                    programmaticScroll = false
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "%02d".format(number),
                        fontFamily = FontFamily.Monospace,
                        style = when (distance) {
                            0 -> MaterialTheme.typography.titleLarge
                            1 -> MaterialTheme.typography.titleMedium
                            else -> MaterialTheme.typography.bodyMedium
                        },
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = when (distance) {
                            0 -> MaterialTheme.colorScheme.primary
                            1 -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
                            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f)
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DatePickerSheet(
    initialEpochMillis: Long,
    onDismiss: () -> Unit,
    onConfirm: (selectedUtcDateMillis: Long) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val local = remember(initialEpochMillis) { Instant.ofEpochMilli(initialEpochMillis).atZone(ZoneId.systemDefault()) }
    val initialUtcMillis = remember(initialEpochMillis) {
        local.toLocalDate().withYear(local.year.coerceIn(1900, 2100)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }
    val pickerState = rememberDatePickerState(
        initialSelectedDateMillis = initialUtcMillis,
        initialDisplayMode = DisplayMode.Picker,
    )
    val today = remember { LocalDate.now() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("选择日期", style = MaterialTheme.typography.titleLarge)
                    Text("在日历中点选日期，或使用下方快捷日期", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                    Icon(Icons.Default.Close, "关闭日期选择器")
                }
            }

            Box(Modifier.padding(horizontal = 20.dp)) {
                HorizontalFilterRail {
                    listOf(
                        today to "今天",
                        today.plusDays(1) to "明天",
                        today.plusDays(2) to "后天",
                        today.plusDays(7) to "一周后",
                    ).forEach { (targetDate, label) ->
                        val utcMillis = targetDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                        AutoFlowChoiceChip(
                            selected = pickerState.selectedDateMillis == utcMillis,
                            onClick = {
                                pickerState.selectedDateMillis = utcMillis
                                pickerState.displayedMonthMillis = utcMillis
                            },
                            label = label,
                        )
                    }
                }
            }

            DatePicker(
                state = pickerState,
                showModeToggle = false,
                title = null,
                headline = null,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.weight(1f).sizeIn(minHeight = 48.dp),
                ) { Text("取消") }
                Button(
                    onClick = {
                        pickerState.selectedDateMillis?.let { onConfirm(it) }
                    },
                    enabled = pickerState.selectedDateMillis != null && LocalEditorEnabled.current,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.weight(1f).sizeIn(minHeight = 48.dp),
                ) { Text("确定") }
            }
        }
    }
}
