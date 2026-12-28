package dev.neo.autoflow.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.Automation
import dev.neo.autoflow.core.CollisionPolicy
import dev.neo.autoflow.core.ScreenCondition
import dev.neo.autoflow.core.label
import dev.neo.autoflow.core.validationIssues
import kotlinx.coroutines.launch

internal val LocalEditorEnabled = compositionLocalOf { true }

private fun buildActionKeyOrder(
    actions: List<Action>,
    identities: List<ActionEditorIdentity>,
    pathPrefix: String = "",
    listId: String = "root",
    targetToLazyKey: MutableMap<String, String>,
    lazyKeys: MutableList<String>,
) {
    actions.forEachIndexed { index, action ->
        val identity = identities[index]
        targetToLazyKey["action-path:$pathPrefix$index"] = identity.id
        lazyKeys += identity.id
        if (action is Action.Branch) {
            lazyKeys += "${identity.id}:true-heading"
            buildActionKeyOrder(action.ifTrue, identity.ifTrue, "$pathPrefix$index.t.", "${identity.id}:true", targetToLazyKey, lazyKeys)
            lazyKeys += "${identity.id}:false-heading"
            buildActionKeyOrder(action.ifFalse, identity.ifFalse, "$pathPrefix$index.f.", "${identity.id}:false", targetToLazyKey, lazyKeys)
        }
        if (action is Action.Loop) {
            lazyKeys += "${identity.id}:body-heading"
            buildActionKeyOrder(action.body, identity.body, "$pathPrefix$index.b.", "${identity.id}:body", targetToLazyKey, lazyKeys)
        }
    }
    lazyKeys += "$listId:add"
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun EditorScreen(
    session: EditorSession, busy: Boolean, onChange: (Automation) -> Unit,
    onActionsChange: (List<Action>, List<ActionEditorIdentity>) -> Unit,
    onSave: () -> Unit, onBack: () -> Unit, snackbar: SnackbarHostState,
    permissionRevision: Int = 0,
    onReportError: (String) -> Unit = {},
    onResetDraft: () -> Unit = {},
    globalVariableNames: Set<String> = emptySet(),
    availableTasks: List<Pair<String, String>> = emptyList(),
) {
    val automation = session.current
    val issues = remember(automation) { automation.validationIssues().distinctBy { it.message to it.targetKey } }
    val variableDescriptors = remember(automation.actions, globalVariableNames) { collectVariableDescriptors(automation.actions, globalVariableNames) }
    var variableOverviewOpen by rememberSaveable(automation.id) { mutableStateOf(false) }
    val conditions = automation.conditions
    val conditionState = rememberSaveableStateHolder()
    val activeConditionCount = (if (conditions.charging) 1 else 0) +
        (if (conditions.notCharging) 1 else 0) +
        (if (conditions.wifi) 1 else 0) +
        (if (conditions.notWifi) 1 else 0) +
        (if (conditions.minimumBattery != 0) 1 else 0) +
        (if (conditions.maximumBattery != 100) 1 else 0) +
        (if (conditions.screenState != ScreenCondition.ANY) 1 else 0) +
        (if (!conditions.timeWindowStart.isNullOrEmpty() || !conditions.timeWindowEnd.isNullOrEmpty()) 1 else 0)
    var conditionsExpanded by rememberSaveable(automation.id) {
        mutableStateOf(activeConditionCount > 0)
    }
    var policyExpanded by rememberSaveable(automation.id) {
        mutableStateOf(automation.collisionPolicy != CollisionPolicy.IGNORE_NEW || automation.cooldownSeconds != 0 || automation.priority != 0)
    }
    var collapseEpoch by rememberSaveable(automation.id) { mutableIntStateOf(0) }
    var cardsDefaultExpanded by rememberSaveable(automation.id) { mutableStateOf(true) }
    var resetDialog by rememberSaveable(automation.id) { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val (targetToLazyKey, lazyKeys) = remember(automation.actions, session.actionIdentities) {
        val map = mutableMapOf("identity" to "identity", "trigger" to "trigger", "conditions" to "conditions", "policy" to "policy", "actions-heading" to "actions-heading")
        val order = mutableListOf("identity", "trigger", "permission-diagnosis", "conditions", "policy", "actions-heading")
        buildActionKeyOrder(automation.actions, session.actionIdentities, targetToLazyKey = map, lazyKeys = order)
        map to order
    }

    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("编辑自动化", style = MaterialTheme.typography.titleLarge) },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    navigationIcon = {
                        IconButton(onClick = onBack, enabled = !busy) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回，未保存时确认放弃") }
                    },
                    actions = {
                        if (session.dirty && session.existing) {
                            IconButton(onClick = { resetDialog = true }, enabled = !busy) {
                                Icon(Icons.Default.Restore, "还原未保存的修改")
                            }
                        }
                    },
                )
                AutoFlowDivider()
            }
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                Column(Modifier.fillMaxWidth()) {
                    AutoFlowDivider()
                    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
                        Button(
                            onClick = onSave,
                            enabled = !busy && issues.isEmpty(),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth().sizeIn(minHeight = 50.dp),
                        ) {
                            Text(if (busy) "正在保存…" else "保存自动化", style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
        },
    ) { padding ->
        val layoutDirection = LocalLayoutDirection.current
        Box(
            Modifier
                .fillMaxSize()
                .padding(
                    start = padding.calculateStartPadding(layoutDirection),
                    top = padding.calculateTopPadding(),
                    end = padding.calculateEndPadding(layoutDirection),
                    bottom = maxOf(padding.calculateBottomPadding(), imeBottom),
                ),
            contentAlignment = Alignment.TopCenter,
        ) {
            CompositionLocalProvider(LocalEditorEnabled provides !busy) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.widthIn(max = 720.dp).fillMaxSize().testTag("editor-list"),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item(key = "identity") {
                        AutoFlowCard(contentPadding = 16.dp, verticalSpacing = 12.dp) {
                            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                            ChipFlowRow(horizontalSpacing = 8.dp, verticalSpacing = 6.dp) {
                                StatusPill(if (session.dirty) "未保存的修改" else "编辑草稿", if (session.dirty) PillTone.ACCENT else PillTone.NEUTRAL, showDot = session.dirty)
                                StatusPill(if (automation.enabled) "保存后保持启用" else "保存后保持停用", if (automation.enabled) PillTone.POSITIVE else PillTone.NEUTRAL)
                            }
                            EditorTextField(automation.name, { onChange(automation.copy(name = it)) }, "名称", singleLine = true,
                                error = if (automation.name.isBlank() || automation.name.length > 120) "名称须为 1–120 字" else null)
                            EditorTextField(automation.description, { onChange(automation.copy(description = it)) }, "描述（可选）", error = if (automation.description.length > 500) "描述不能超过 500 字" else null)
                            Text("草稿不参与调度，保存后才会更新本地配置。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    item(key = "trigger") {
                        EditorSection("1", "何时触发") {
                            AutoFlowCard(contentPadding = 16.dp, verticalSpacing = 12.dp) {
                                TriggerFields(automation.trigger) { trigger -> onChange(automation.copy(trigger = trigger, exact = automation.exact && trigger.isTimeTrigger())) }
                                AutoFlowDivider()
                                ExactField(automation) { onChange(automation.copy(exact = it)) }
                            }
                        }
                    }
                    item(key = "permission-diagnosis") {
                        EditorPermissionDiagnosisBanner(automation, permissionRevision, onReportError)
                    }
                    item(key = "conditions") {
                        EditorSection("2", "满足条件") {
                            AutoFlowCard(contentPadding = 16.dp, verticalSpacing = 0.dp) {
                                TextButton(onClick = { conditionsExpanded = !conditionsExpanded }, enabled = !busy,
                                    modifier = Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp).semantics { stateDescription = if (conditionsExpanded) "已展开" else "已收起" }) {
                                    Text(if (activeConditionCount == 0) "不限制，触发后直接执行" else "$activeConditionCount 项条件，全部满足才执行", Modifier.weight(1f))
                                    ExpandChevron(expanded = conditionsExpanded)
                                }
                                AnimatedVisibility(conditionsExpanded, enter = AutoFlowMotion.expandEnter, exit = AutoFlowMotion.expandExit) {
                                    conditionState.SaveableStateProvider("conditions") {
                                        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            AutoFlowDivider()
                                            ConditionFields(conditions) { onChange(automation.copy(conditions = it)) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item(key = "policy") {
                        AutoFlowCard(contentPadding = 16.dp, verticalSpacing = 0.dp) {
                            TextButton(
                                onClick = { policyExpanded = !policyExpanded },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp).semantics { stateDescription = if (policyExpanded) "已展开" else "已收起" },
                            ) {
                                val summary = buildList {
                                    if (automation.collisionPolicy != CollisionPolicy.IGNORE_NEW) add(automation.collisionPolicy.label())
                                    if (automation.cooldownSeconds > 0) add("冷却 ${automation.cooldownSeconds} 秒")
                                    if (automation.priority > 0) add("优先级 ${automation.priority}")
                                }.joinToString(" · ")
                                Text(if (summary.isEmpty()) "运行策略（默认：忽略冲突 / 无冷却）" else "运行策略 · $summary", Modifier.weight(1f))
                                ExpandChevron(expanded = policyExpanded)
                            }
                            AnimatedVisibility(policyExpanded, enter = AutoFlowMotion.expandEnter, exit = AutoFlowMotion.expandExit) {
                                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    AutoFlowDivider()
                                    ExecutionPolicyFields(automation, onChange)
                                }
                            }
                        }
                    }
                    item(key = "actions-heading") {
                        EditorSection(
                            number = "3",
                            title = "依次执行",
                            trailing = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    TextButton(
                                        onClick = { variableOverviewOpen = true },
                                        enabled = !busy,
                                        modifier = Modifier.sizeIn(minHeight = 44.dp),
                                    ) {
                                        Icon(Icons.Default.DataObject, null)
                                        Text("变量")
                                    }
                                    if (automation.actions.size >= 2) {
                                        TextButton(
                                            onClick = {
                                                cardsDefaultExpanded = !cardsDefaultExpanded
                                                collapseEpoch++
                                            },
                                            enabled = !busy,
                                            modifier = Modifier.sizeIn(minHeight = 44.dp),
                                        ) {
                                            Icon(if (cardsDefaultExpanded) Icons.Default.UnfoldLess else Icons.Default.UnfoldMore, null)
                                            Text(if (cardsDefaultExpanded) "全部折叠" else "全部展开动作详情")
                                        }
                                    }
                                }
                            },
                        ) {
                            Text("按顺序执行；点击任意文本框右侧变量图标即可快速引用系统、本流程或全局变量。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    actionEditorItems(
                        actions = automation.actions,
                        identities = session.actionIdentities,
                        path = "",
                        depth = 0,
                        total = actionCount(automation.actions),
                        variables = variableDescriptors,
                        availableTasks = availableTasks,
                        collapseEpoch = collapseEpoch,
                        cardsDefaultExpanded = cardsDefaultExpanded,
                        onChange = onActionsChange,
                    )
                    if (issues.isNotEmpty()) item(key = "errors") {
                        Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("请修正后保存（点击条目可定位）", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onErrorContainer)
                                issues.forEach { issue ->
                                    Row(
                                        Modifier.fillMaxWidth()
                                            .sizeIn(minHeight = 48.dp)
                                            .clickable {
                                                if (issue.targetKey == "conditions") conditionsExpanded = true
                                                if (issue.targetKey == "policy") policyExpanded = true
                                                val key = targetToLazyKey[issue.targetKey]
                                                val targetIndex = key?.let(lazyKeys::indexOf)?.takeIf { it >= 0 }
                                                if (targetIndex != null) scope.launch { listState.animateScrollToItem(targetIndex) }
                                            }
                                            .padding(vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(issue.message, Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer)
                                        Icon(Icons.Default.ArrowUpward, "定位到问题项", tint = MaterialTheme.colorScheme.onErrorContainer)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (variableOverviewOpen) {
        VariablePickerSheet(
            variables = variableDescriptors,
            mode = VariablePickerMode.BROWSE,
            onSelect = {},
            onDismiss = { variableOverviewOpen = false },
        )
    }
    if (resetDialog) {
        ConfirmationDialog(
            title = "还原未保存的修改？",
            body = "当前草稿将恢复为上次保存的版本，不会离开编辑页。",
            confirm = "还原",
            onConfirm = { resetDialog = false; onResetDraft() },
            onDismiss = { resetDialog = false },
        )
    }
}

@Composable
private fun EditorSection(
    number: String,
    title: String,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.extraSmall) {
                Text("0$number", Modifier.padding(horizontal = 9.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer, fontFamily = FontFamily.Monospace)
            }
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
            trailing?.invoke()
        }
        content()
    }
}
