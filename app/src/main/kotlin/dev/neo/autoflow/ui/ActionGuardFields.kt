package dev.neo.autoflow.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.ActionGuard
import dev.neo.autoflow.core.ActionGuardConnector
import dev.neo.autoflow.core.ActionGuardOperator
import dev.neo.autoflow.core.ActionGuardPredicate
import dev.neo.autoflow.core.MAX_GUARD_PREDICATES
import dev.neo.autoflow.core.validationError

private fun emptyPredicate() = ActionGuardPredicate(ActionGuardOperator.EQUALS, "", "")

@Composable
internal fun ActionGuardFields(action: Action, identity: String, actionIndex: Int? = null, onChange: (Action) -> Unit) {
    val guard = action.guard
    val currentAction by rememberUpdatedState(action)
    val currentOnChange by rememberUpdatedState(onChange)
    // Ephemeral keys follow the action identity; neither row keys nor UUIDs enter saved guards.
    val rowKeys = remember(identity, guard == null) { List(guard?.predicates?.size ?: 0) { Any() }.toMutableList() }
    if (guard != null) {
        while (rowKeys.size < guard.predicates.size) rowKeys.add(Any())
        while (rowKeys.size > guard.predicates.size) rowKeys.removeAt(rowKeys.lastIndex)
    }
    fun update(transform: (ActionGuard) -> ActionGuard?) {
        val latest = currentAction
        latest.guard?.let { currentOnChange(latest.withGuard(transform(it))) }
    }
    if (guard == null) {
        OutlinedButton(
            onClick = { currentOnChange(currentAction.withGuard(ActionGuard(predicates = listOf(emptyPredicate()), connectors = emptyList()))) },
            enabled = LocalEditorEnabled.current,
            modifier = Modifier.sizeIn(minHeight = 48.dp).semantics { contentDescription = "添加动作条件" },
        ) { Text("添加动作条件") }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (actionIndex != null) "动作 ${actionIndex + 1} 条件 · 字面量" else "动作条件 · 字面量",
                style = MaterialTheme.typography.titleSmall,
            )
            guard.predicates.forEachIndexed { index, predicate ->
                val rowKey = rowKeys[index]
                key(rowKey) {
                    if (index > 0) {
                        GuardChoice(
                            guard.connectors[index - 1], ActionGuardConnector.entries,
                            { it.editorLabel() }, "动作条件连接符 $index", "guard-connector:${index - 1}",
                        ) { connector ->
                            update { latest ->
                                val gap = rowKeys.indexOf(rowKey) - 1
                                if (gap !in latest.connectors.indices) latest else latest.copy(
                                    connectors = latest.connectors.toMutableList().apply { set(gap, connector) },
                                )
                            }
                        }
                    }
                    Column(Modifier.testTag("guard-predicate:$index"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("条件 ${index + 1}", style = MaterialTheme.typography.labelLarge)
                        fun changePredicate(transform: (ActionGuardPredicate) -> ActionGuardPredicate) {
                            update { latest ->
                                val position = rowKeys.indexOf(rowKey)
                                if (position !in latest.predicates.indices) latest else latest.copy(
                                    predicates = latest.predicates.toMutableList().apply { set(position, transform(get(position))) },
                                )
                            }
                        }
                        GuardChoice(predicate.operator, ActionGuardOperator.entries, { it.editorLabel() }, "动作条件运算符", "guard-operator") {
                            operator -> changePredicate { it.copy(operator = operator) }
                        }
                        val pattern = predicate.operator == ActionGuardOperator.MATCHES || predicate.operator == ActionGuardOperator.NOT_MATCHES
                        val unary = predicate.operator == ActionGuardOperator.EVEN || predicate.operator == ActionGuardOperator.ODD
                        val numeric = when (predicate.operator) {
                            ActionGuardOperator.EQUALS, ActionGuardOperator.NOT_EQUALS,
                            ActionGuardOperator.MATCHES, ActionGuardOperator.NOT_MATCHES -> false
                            ActionGuardOperator.MATH_LESS_THAN, ActionGuardOperator.MATH_GREATER_THAN,
                            ActionGuardOperator.MATH_EQUALS, ActionGuardOperator.MATH_NOT_EQUALS,
                            ActionGuardOperator.EVEN, ActionGuardOperator.ODD -> true
                        }
                        Text(
                            when {
                                pattern -> "右侧为匹配式，不展开变量。空匹配式不成立；/ 分隔备选，* 为任意长度，+ 至少一个字符。首个 ! 反转结果；首尾连续通配符按固定版本规则折叠。每个备选独立判断大小写。"
                                unary -> "只计算左侧数值表达式，不展开变量；以舍入后的浮点余数判断奇偶，不先取整。右值保留但不参与判断，无效表达式为不成立。"
                                numeric -> "固定版本数值表达式，不展开变量；按 10 位小数 HALF_UP 舍入后比较。无效表达式为不成立，数值不等也不反转错误。"
                                else -> "只比较原始文本，不展开变量；空白、大小写和 Unicode 均保持原样。"
                            },
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val error = predicate.validationError()
                        EditorTextField(predicate.left, { value -> changePredicate { it.copy(left = value) } }, if (numeric) "条件左值（数值表达式）" else "条件左值（字面量）", error = error)
                        if (!unary) EditorTextField(predicate.right, { value -> changePredicate { it.copy(right = value) } }, when {
                            pattern -> "条件匹配式（不展开变量）"
                            numeric -> "条件右值（数值表达式）"
                            else -> "条件右值（字面量）"
                        }, error = error)
                        TextButton(
                            onClick = {
                                update { latest ->
                                    val position = rowKeys.indexOf(rowKey)
                                    if (position !in latest.predicates.indices) latest else {
                                        rowKeys.removeAt(position)
                                        if (latest.predicates.size == 1) null else latest.copy(
                                            predicates = latest.predicates.toMutableList().apply { removeAt(position) },
                                            // Middle deletion keeps the incoming connector and removes the outgoing one.
                                            connectors = latest.connectors.toMutableList().apply { removeAt(minOf(position, lastIndex)) },
                                        )
                                    }
                                }
                            },
                            enabled = LocalEditorEnabled.current,
                            modifier = Modifier.sizeIn(minHeight = 48.dp).semantics { contentDescription = "删除条件 ${index + 1}" },
                        ) { Text("删除条件") }
                    }
                }
            }
            if (guard.predicates.isEmpty()) Text("空条件始终成立。", style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(
                onClick = {
                    update { latest ->
                        if (latest.predicates.size >= MAX_GUARD_PREDICATES) latest else {
                            rowKeys.add(Any())
                            latest.copy(
                                predicates = latest.predicates + emptyPredicate(),
                                connectors = if (latest.predicates.isEmpty()) emptyList() else latest.connectors + ActionGuardConnector.AND,
                            )
                        }
                    }
                },
                enabled = LocalEditorEnabled.current && guard.predicates.size < MAX_GUARD_PREDICATES,
                modifier = Modifier.sizeIn(minHeight = 48.dp).semantics { contentDescription = "添加条件子句" },
            ) { Text("添加条件子句") }
            TextButton(
                onClick = { currentOnChange(currentAction.withGuard(null)) },
                enabled = LocalEditorEnabled.current,
                modifier = Modifier.sizeIn(minHeight = 48.dp).semantics { contentDescription = "移除动作条件" },
            ) { Text("移除动作条件") }
        }
    }
}

@Composable
private fun <T> GuardChoice(value: T, choices: List<T>, label: (T) -> String, description: String, tag: String, onChange: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(
        onClick = { open = true },
        enabled = LocalEditorEnabled.current,
        modifier = Modifier.testTag(tag).sizeIn(minHeight = 48.dp).semantics { contentDescription = description },
    ) {
        Text(label(value))
        Spacer(Modifier.width(4.dp))
        Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp))
    }
    if (open) {
        SelectionBottomSheet(
            title = "选择$description",
            options = choices.map { choice -> SelectionOption(choice, label(choice)) },
            selected = value,
            searchable = false,
            onSelect = onChange,
            onDismiss = { open = false },
        )
    }
}

private fun ActionGuardOperator.editorLabel(): String = when (this) {
    ActionGuardOperator.EQUALS -> "Equals (eq)"
    ActionGuardOperator.NOT_EQUALS -> "Not Equals (neq)"
    ActionGuardOperator.MATCHES -> "Matches (matches)"
    ActionGuardOperator.NOT_MATCHES -> "Not Matches (not_matches)"
    ActionGuardOperator.MATH_LESS_THAN -> "Maths: Less Than"
    ActionGuardOperator.MATH_GREATER_THAN -> "Maths: Greater Than"
    ActionGuardOperator.MATH_EQUALS -> "Maths: Equals"
    ActionGuardOperator.MATH_NOT_EQUALS -> "Maths: Isn't Equal To"
    ActionGuardOperator.EVEN -> "Maths: Is Even"
    ActionGuardOperator.ODD -> "Maths: Is Odd"
}

private fun ActionGuardConnector.editorLabel(): String = when (this) {
    ActionGuardConnector.AND -> "And"
    ActionGuardConnector.OR -> "Or"
    ActionGuardConnector.XOR -> "Xor"
    ActionGuardConnector.AND_HIGH -> "And2"
    ActionGuardConnector.OR_HIGH -> "Or2"
    ActionGuardConnector.XOR_HIGH -> "Xor2"
}
