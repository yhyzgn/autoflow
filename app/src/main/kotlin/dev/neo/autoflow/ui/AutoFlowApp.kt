package dev.neo.autoflow.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.neo.autoflow.core.Automation
import dev.neo.autoflow.core.CanonicalWorkspaceExportMode
import dev.neo.autoflow.core.WorkflowXmlImportReport
import dev.neo.autoflow.runtime.AppUpdateManager

private enum class Tab(val title: String, val icon: ImageVector) {
    AUTOMATIONS("自动化", Icons.Default.Bolt), TEMPLATES("模板", Icons.Default.AutoAwesome),
    LOGS("记录", Icons.Default.History), SETTINGS("设置", Icons.Default.Settings),
}

private enum class SettingsSubPage { NONE, GLOBALS, NOTES }

@Composable
fun AutoFlowApp(vm: AutoFlowViewModel = viewModel()) {
    val appearance by vm.appearance.collectAsStateWithLifecycle()
    AutoFlowTheme(appearance = appearance) {
        AutoFlowAppContent(vm = vm, appearance = appearance)
    }
}

@Composable
private fun AutoFlowAppContent(vm: AutoFlowViewModel, appearance: AppearanceSettings) {
    val workspace by vm.graph.workspace.collectAsStateWithLifecycle()
    val graphError by vm.graph.error.collectAsStateWithLifecycle()
    val editor by vm.editor.collectAsStateWithLifecycle()
    val restoring by vm.restoring.collectAsStateWithLifecycle()
    val operation by vm.operation.collectAsStateWithLifecycle()
    val powerStatus by vm.graph.powerMonitorStatus.collectAsStateWithLifecycle()
    val importHoldIds by vm.graph.importHoldIds.collectAsStateWithLifecycle()
    val xmlReport by vm.xmlImportReport.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.AUTOMATIONS.name) }
    var query by rememberSaveable { mutableStateOf("") }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var discardDialog by rememberSaveable { mutableStateOf(false) }
    var importDialog by rememberSaveable { mutableStateOf(false) }
    var exportSheet by rememberSaveable { mutableStateOf(false) }
    var updateSheetOpen by rememberSaveable { mutableStateOf(false) }
    var promptedUpdateTag by rememberSaveable { mutableStateOf<String?>(null) }
    var subPageName by rememberSaveable { mutableStateOf(SettingsSubPage.NONE.name) }
    var logFilterAutomationId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingExportMode by rememberSaveable { mutableStateOf(CanonicalWorkspaceExportMode.INCLUDE_SECRETS.name) }
    var permissionRevision by remember { mutableIntStateOf(0) }
    val subPage = SettingsSubPage.valueOf(subPageName)
    val snackbar = remember { SnackbarHostState() }
    val pageState = rememberSaveableStateHolder()
    val focusManager = LocalFocusManager.current
    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val homeFocus = remember { FocusRequester() }
    LaunchedEffect(restoring, workspace != null) {
        if (!restoring && workspace != null && editor == null && subPage == SettingsSubPage.NONE) homeFocus.requestFocus()
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? -> uri?.let(vm::importDocument) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        uri?.let { vm.exportDocument(it, CanonicalWorkspaceExportMode.valueOf(pendingExportMode)) }
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permissionRevision++; vm.graph.refreshSchedules() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val rootView = LocalView.current
    val appContext = LocalContext.current
    val updateState by AppUpdateManager.state.collectAsStateWithLifecycle()
    val keepScreenOn = workspace?.keepScreenOn != false
    LaunchedEffect(appContext) {
        AppUpdateManager.autoCheckIfDue(appContext)
    }
    LaunchedEffect(updateState.pendingPromptTag, editor == null, subPage, tab) {
        val tag = updateState.pendingPromptTag ?: return@LaunchedEffect
        if (editor != null || subPage != SettingsSubPage.NONE || promptedUpdateTag == tag) return@LaunchedEffect
        if (tab == Tab.SETTINGS.name) return@LaunchedEffect
        promptedUpdateTag = tag
        val result = snackbar.showSnackbar(
            message = "发现新版本 $tag",
            actionLabel = "查看更新",
            withDismissAction = true,
            duration = SnackbarDuration.Long,
        )
        when (result) {
            SnackbarResult.ActionPerformed -> updateSheetOpen = true
            SnackbarResult.Dismissed -> AppUpdateManager.dismissPromptForSession(tag)
        }
    }
    DisposableEffect(rootView, keepScreenOn) {
        rootView.keepScreenOn = keepScreenOn
        onDispose { rootView.keepScreenOn = false }
    }
    DisposableEffect(lifecycle, vm) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) { permissionRevision++; vm.graph.refreshSchedules() }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(operation.message) { operation.message?.let { snackbar.showSnackbar(it); vm.clearMessage() } }
    val session = editor
    val requestBack = {
        if (!operation.busy) {
            if (session?.dirty == true) discardDialog = true else { focusManager.clearFocus(); vm.closeEditor() }
        }
    }
    BackHandler(enabled = session != null) { requestBack() }
    BackHandler(enabled = session == null && subPage != SettingsSubPage.NONE) {
        focusManager.clearFocus()
        subPageName = SettingsSubPage.NONE.name
    }
    BackHandler(enabled = session == null && subPage == SettingsSubPage.NONE && tab != Tab.AUTOMATIONS.name) { focusManager.clearFocus(); tab = Tab.AUTOMATIONS.name }
    if (restoring) {
        Surface(Modifier.fillMaxSize()) { LoadingPanel("正在恢复草稿") }
        return
    }
    val selectedTab = Tab.valueOf(tab)
    val currentWorkspace = workspace
    val navKey = when {
        session != null -> "editor:${session.current.id}"
        subPage != SettingsSubPage.NONE -> "sub:${subPage.name}"
        else -> "home"
    }
    AnimatedContent(
        targetState = Triple(session, subPage, navKey),
        contentKey = { it.third },
        transitionSpec = {
            val enteringHome = targetState.third == "home"
            val direction = if (enteringHome) -1 else 1
            val fastExitOffset = spring<IntOffset>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 750f)
            val fastExitFloat = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 750f)
            (fadeIn(AutoFlowMotion.ListFadeSpring) +
                slideInHorizontally(AutoFlowMotion.PageOffsetSpring) { direction * it / 10 } +
                scaleIn(AutoFlowMotion.SnappySpring, initialScale = if (enteringHome) 0.98f else 0.96f)) togetherWith
                (fadeOut(fastExitFloat) +
                    slideOutHorizontally(fastExitOffset) { -direction * it / 16 } +
                    scaleOut(fastExitFloat, targetScale = if (enteringHome) 0.97f else 0.98f))
        },
        label = "页面切换",
    ) { (shownSession, shownSubPage, shownKey) ->
        val isCurrentDestination = shownKey == navKey
        if (shownSession != null) {
            val active = isCurrentDestination && session?.current?.id == shownSession.current.id
            val availableTasks = remember(currentWorkspace?.automations, shownSession.current.id) {
                currentWorkspace?.automations.orEmpty()
                    .filter { it.id != shownSession.current.id }
                    .map { it.id to it.name }
            }
            Box(if (active) Modifier.fillMaxSize() else Modifier.fillMaxSize().clearAndSetSemantics {}) {
                EditorScreen(
                    session = shownSession,
                    busy = operation.busy || !active,
                    onChange = vm::update,
                    onActionsChange = vm::updateActions,
                    onSave = { focusManager.clearFocus(); vm.save() },
                    onBack = requestBack,
                    snackbar = snackbar,
                    permissionRevision = permissionRevision,
                    onReportError = vm::report,
                    onResetDraft = vm::resetDraft,
                    globalVariableNames = currentWorkspace?.globalVariables?.keys.orEmpty(),
                    availableTasks = availableTasks,
                )
            }
        } else if (shownSubPage == SettingsSubPage.GLOBALS && currentWorkspace != null) {
            Box(if (isCurrentDestination) Modifier.fillMaxSize() else Modifier.fillMaxSize().clearAndSetSemantics {}) {
                GlobalVariablesScreen(
                    variables = currentWorkspace.globalVariables,
                    busy = operation.busy || !isCurrentDestination,
                    snackbar = snackbar,
                    onSave = vm::setGlobalVariable,
                    onDelete = vm::deleteGlobalVariable,
                    onBack = { focusManager.clearFocus(); subPageName = SettingsSubPage.NONE.name },
                )
            }
        } else if (shownSubPage == SettingsSubPage.NOTES) {
            Box(if (isCurrentDestination) Modifier.fillMaxSize() else Modifier.fillMaxSize().clearAndSetSemantics {}) {
                PrivateNotesScreen(
                    snackbar = snackbar,
                    onMessage = vm::report,
                    onBack = { focusManager.clearFocus(); subPageName = SettingsSubPage.NONE.name },
                )
            }
        } else {
            val mainBusy = operation.busy || !isCurrentDestination
            BoxWithConstraints((if (isCurrentDestination) Modifier.fillMaxSize() else Modifier.fillMaxSize().clearAndSetSemantics {}).focusRequester(homeFocus).focusTarget()) {
                val wide = maxWidth >= 600.dp
                Scaffold(
                    modifier = Modifier.fillMaxSize().imePadding(), contentWindowInsets = WindowInsets.safeDrawing,
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = {
                        if (session == null) {
                            SnackbarHost(
                                hostState = snackbar,
                                modifier = Modifier.padding(bottom = if (selectedTab == Tab.AUTOMATIONS) 80.dp else 0.dp),
                            )
                        }
                    },
                    bottomBar = {
                        if (!wide) Column {
                            HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                            NavigationBar(windowInsets = WindowInsets.navigationBars, containerColor = MaterialTheme.colorScheme.surfaceContainerLowest, tonalElevation = 0.dp) {
                                Tab.entries.forEach { item ->
                                    val isSelected = selectedTab == item
                                    val iconScale by animateFloatAsState(
                                        targetValue = if (isSelected) 1.12f else 1f,
                                        animationSpec = AutoFlowMotion.PlayfulSpring,
                                        label = "nav-icon-scale-${item.name}",
                                    )
                                    NavigationBarItem(
                                        selected = isSelected,
                                        onClick = { if (!mainBusy) { focusManager.clearFocus(); tab = item.name } },
                                        icon = {
                                            val iconContent: @Composable () -> Unit = {
                                                Icon(item.icon, null, modifier = Modifier.graphicsLayer { scaleX = iconScale; scaleY = iconScale })
                                            }
                                            if (item == Tab.SETTINGS && updateState.hasUpdateBadge) {
                                                BadgedBox(badge = { Badge() }) { iconContent() }
                                            } else {
                                                iconContent()
                                            }
                                        },
                                        enabled = !mainBusy,
                                        colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer, selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer, selectedTextColor = MaterialTheme.colorScheme.onSurface, unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant, unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant),
                                        label = { Text(item.title, fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal) },
                                    )
                                }
                            }
                        }
                    },
                ) { padding ->
                    Row(Modifier.fillMaxSize().padding(padding)) {
                        if (wide) NavigationRail(Modifier.verticalScroll(rememberScrollState())) {
                            Tab.entries.forEach { item ->
                                val isSelected = selectedTab == item
                                val iconScale by animateFloatAsState(
                                    targetValue = if (isSelected) 1.12f else 1f,
                                    animationSpec = AutoFlowMotion.PlayfulSpring,
                                    label = "rail-icon-scale-${item.name}",
                                )
                                NavigationRailItem(
                                    selected = isSelected,
                                    onClick = { if (!mainBusy) { focusManager.clearFocus(); tab = item.name } },
                                    icon = {
                                        val iconContent: @Composable () -> Unit = {
                                            Icon(item.icon, null, modifier = Modifier.graphicsLayer { scaleX = iconScale; scaleY = iconScale })
                                        }
                                        if (item == Tab.SETTINGS && updateState.hasUpdateBadge) {
                                            BadgedBox(badge = { Badge() }) { iconContent() }
                                        } else {
                                            iconContent()
                                        }
                                    },
                                    enabled = !mainBusy,
                                    colors = NavigationRailItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer, selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer),
                                    label = { Text(item.title, fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal) },
                                )
                            }
                        }
                        BoxWithConstraints(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                            val fabBoundsWidthPx = with(LocalDensity.current) { maxWidth.toPx() }
                            val fabBoundsHeightPx = with(LocalDensity.current) { maxHeight.toPx() }
                            var fabRestingHeightPx by remember(fabBoundsWidthPx) { mutableFloatStateOf(fabBoundsHeightPx) }
                            if (fabBoundsHeightPx > fabRestingHeightPx) fabRestingHeightPx = fabBoundsHeightPx
                            val imeSettled = !keyboardVisible && fabBoundsHeightPx >= fabRestingHeightPx - 24f
                            Column(Modifier.widthIn(max = 840.dp).fillMaxSize()) {
                                if (operation.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                                if (currentWorkspace != null) graphError?.let { ErrorBanner(it, vm.graph::clearError) }
                                val body = Modifier.weight(1f).fillMaxWidth()
                                if (currentWorkspace == null) {
                                    if (graphError == null) LoadingPanel("正在读取自动化", body)
                                    else Column(body.padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("无法读取配置", style = MaterialTheme.typography.headlineMedium)
                                        Text("已保存数据不会被空配置覆盖。", modifier = Modifier.padding(vertical = 16.dp))
                                        Text(graphError.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 16.dp))
                                        OutlinedButton(onClick = vm.graph::refreshSchedules) { Text("重新读取") }
                                    }
                                } else AnimatedContent(
                                    targetState = selectedTab, modifier = body,
                                    transitionSpec = {
                                        val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                                        val fastExitOffset = spring<IntOffset>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 750f)
                                        (fadeIn(AutoFlowMotion.ListFadeSpring) +
                                            slideInHorizontally(AutoFlowMotion.PageOffsetSpring) { dir * it / 16 }) togetherWith
                                            (fadeOut(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 750f)) +
                                                slideOutHorizontally(fastExitOffset) { -dir * it / 20 })
                                    },
                                    label = "主页面",
                                ) { shownTab ->
                                    pageState.SaveableStateProvider(shownTab.name) {
                                        val inactive = mainBusy || shownTab != selectedTab
                                        val page = if (shownTab == selectedTab) Modifier.fillMaxSize() else Modifier.fillMaxSize().clearAndSetSemantics {}
                                        when (shownTab) {
                                            Tab.AUTOMATIONS -> DashboardScreen(
                                                workspace = currentWorkspace,
                                                query = query,
                                                onQuery = { next -> if (next.length <= 500) query = next else vm.report("搜索词最多 500 字") },
                                                busy = inactive,
                                                permissionRevision = permissionRevision,
                                                importHoldIds = importHoldIds,
                                                onCreate = { focusManager.clearFocus(); vm.edit(Automation()) },
                                                onTemplates = { focusManager.clearFocus(); tab = Tab.TEMPLATES.name },
                                                onEdit = { focusManager.clearFocus(); vm.edit(it) },
                                                onDuplicate = { focusManager.clearFocus(); vm.editTemplate(it) },
                                                onEnable = vm::enable,
                                                onRun = vm::run,
                                                onCancelRun = vm::cancelRun,
                                                onInspectRuns = { id ->
                                                    focusManager.clearFocus()
                                                    logFilterAutomationId = id
                                                    tab = Tab.LOGS.name
                                                },
                                                onDelete = { deleteId = it },
                                                onPause = vm::pause,
                                                onKeepScreenOn = vm::keepScreenOn,
                                                modifier = page,
                                            )
                                            Tab.TEMPLATES -> TemplatesScreen(currentWorkspace, { focusManager.clearFocus(); vm.editTemplate(it) }, inactive, page)
                                            Tab.LOGS -> LogsScreen(
                                                runs = currentWorkspace.runs,
                                                automations = currentWorkspace.automations,
                                                paused = currentWorkspace.paused,
                                                importHoldIds = importHoldIds,
                                                filterAutomationId = logFilterAutomationId,
                                                onClearAutomationFilter = { logFilterAutomationId = null },
                                                busy = inactive,
                                                onRunAgain = vm::run,
                                                onEditAutomation = { focusManager.clearFocus(); vm.edit(it) },
                                                onCancelRun = vm::cancelRun,
                                                onClearCompletedRuns = vm::clearCompletedRuns,
                                                modifier = page,
                                            )
                                            Tab.SETTINGS -> SettingsScreen(
                                                workspace = currentWorkspace,
                                                appearance = appearance,
                                                busy = inactive,
                                                revision = permissionRevision,
                                                onThemeModeChange = vm::setThemeMode,
                                                onThemePaletteChange = vm::setThemePalette,
                                                onImport = { importDialog = true },
                                                onExport = { exportSheet = true },
                                                onOpenGlobals = { focusManager.clearFocus(); subPageName = SettingsSubPage.GLOBALS.name },
                                                onOpenNotes = { focusManager.clearFocus(); subPageName = SettingsSubPage.NOTES.name },
                                                onPause = vm::pause,
                                                onRefresh = vm.graph::refreshSchedules,
                                                onError = vm::report,
                                                onRequestNotifications = { if (Build.VERSION.SDK_INT >= 33) notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                                modifier = page,
                                                powerStatus = powerStatus,
                                                onRestartMonitor = vm::restartPowerMonitor,
                                                onKeepScreenOn = vm::keepScreenOn,
                                            )
                                        }
                                    }
                                }
                            }
                            if (selectedTab == Tab.AUTOMATIONS && currentWorkspace != null && !mainBusy && imeSettled) {
                                DraggableCreateFab(
                                    containerWidthPx = fabBoundsWidthPx,
                                    containerHeightPx = fabRestingHeightPx,
                                    onClick = { focusManager.clearFocus(); vm.edit(Automation()) },
                                    modifier = Modifier.align(Alignment.TopStart),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    if (session != null && discardDialog) ConfirmationDialog("放弃未保存的修改？", "草稿将被删除，已保存的配置不会改变。", "放弃修改", { discardDialog = false; focusManager.clearFocus(); vm.closeEditor() }, { discardDialog = false })
    deleteId?.let { id ->
        val name = currentWorkspace?.automations?.firstOrNull { it.id == id }?.name ?: "自动化"
        ConfirmationDialog("删除「$name」？", "未来调度会取消，执行记录会保留。已经完成的通知和网络请求无法撤销。", "删除", { deleteId = null; vm.delete(id) }, { deleteId = null })
    }
    if (importDialog) ConfirmationDialog("导入自动化配置", "只选择你信任的 JSON 或 工作流 XML（最大 1 MiB）。工作流 XML 目前只支持有明确映射的 Wait 配置；存在不支持字段时会拒绝整个文件并报告，不会静默跳过。导入会创建停用副本，不运行动作、不覆盖现有配置。", "选择文件", { importDialog = false; importLauncher.launch(arrayOf("application/json", "application/xml", "text/xml", "text/*", "application/octet-stream")) }, { importDialog = false })
    if (exportSheet) ExportModeSheet(
        onExportFull = {
            exportSheet = false
            pendingExportMode = CanonicalWorkspaceExportMode.INCLUDE_SECRETS.name
            exportLauncher.launch("autoflow-backup.json")
        },
        onExportRedacted = {
            exportSheet = false
            pendingExportMode = CanonicalWorkspaceExportMode.REDACT_SECRETS.name
            exportLauncher.launch("autoflow-redacted-snapshot.json")
        },
        onDismiss = { exportSheet = false },
    )
    xmlReport?.let { report ->
        WorkflowXmlDiagnosticSheet(report = report, onDismiss = vm::clearXmlImportReport)
    }
    if (updateSheetOpen) {
        UpdateReleaseBottomSheet(
            permissionRevision = permissionRevision,
            openSettings = { intent ->
                try {
                    appContext.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    vm.report("此设备没有提供对应设置页。")
                } catch (_: SecurityException) {
                    vm.report("系统不允许打开该设置页。")
                }
            },
            onMessage = vm::report,
            onDismiss = { updateSheetOpen = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportModeSheet(onExportFull: () -> Unit, onExportRedacted: () -> Unit, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("选择导出方式", style = MaterialTheme.typography.titleLarge)
                    Text("导出仅包含配置与全局变量，不包含执行记录", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "关闭导出选项") }
            }
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth().clickable(onClick = onExportFull),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconBadge(
                        icon = Icons.Default.FileDownload,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("导出完整备份", style = MaterialTheme.typography.titleMedium)
                            StatusPill("可恢复", PillTone.POSITIVE)
                        }
                        Text("保留请求地址、正文、全局变量与动作条件原文，适合迁移或自用备份，请妥善保管。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth().clickable(onClick = onExportRedacted),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconBadge(
                        icon = Icons.Default.Shield,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("导出脱敏快照", style = MaterialTheme.typography.titleMedium)
                            StatusPill("仅审阅", PillTone.NEUTRAL)
                        }
                        Text("敏感与秘密字段自动替换为占位符，适合分享或排查问题结构，不可重新导入。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.size(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorkflowXmlDiagnosticSheet(report: WorkflowXmlImportReport, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val allLosses = remember(report) { report.losses + report.tasks.flatMap { it.losses } }
    val blocking = remember(allLosses) { allLosses.filter { it.blocking } }
    val mappedCount = remember(report) { report.tasks.sumOf { it.mappedActions.size } }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(0.75f).navigationBarsPadding().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("工作流 XML 导入诊断", style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "关闭诊断") }
            }
            StatusPill("版本 ${report.sourceVersion} · 已识别 $mappedCount 个动作 · ${blocking.size} 项阻塞", PillTone.ERROR)
            Text("存在未支持字段，已中止导入，本地已保存配置未受影响。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                blocking.take(40).forEach { loss ->
                    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(loss.path, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onErrorContainer)
                            Text(loss.code.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                if (blocking.size > 40) Text("其余 ${blocking.size - 40} 项已省略。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = onDismiss, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp).sizeIn(minHeight = 48.dp)) {
                Text("知道了")
            }
        }
    }
}

@Composable
private fun LoadingPanel(label: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        CircularProgressIndicator(Modifier.semantics { contentDescription = label })
        Text(label, Modifier.padding(top = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ErrorBanner(message: String, onDismiss: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp).semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.padding(16.dp)) {
            Icon(Icons.Default.ErrorOutline, null, tint = MaterialTheme.colorScheme.onErrorContainer)
            Text(message, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onErrorContainer)
            TextButton(onClick = onDismiss) { Text("关闭提示") }
        }
    }
}

@Composable
private fun DraggableCreateFab(
    containerWidthPx: Float,
    containerHeightPx: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val fabSizeDp = 56.dp
    val edgeMarginDp = 16.dp
    val fabSizePx = with(density) { fabSizeDp.toPx() }
    val marginPx = with(density) { edgeMarginDp.toPx() }
    val minX = marginPx
    val maxX = (containerWidthPx - fabSizePx - marginPx).coerceAtLeast(minX)
    var restingHeightPx by remember(containerWidthPx) { mutableFloatStateOf(containerHeightPx) }
    if (containerHeightPx > restingHeightPx) restingHeightPx = containerHeightPx
    val minY = marginPx
    val maxY = (restingHeightPx - fabSizePx - marginPx).coerceAtLeast(minY)
    val rangeX = (maxX - minX).coerceAtLeast(0f)
    val rangeY = (maxY - minY).coerceAtLeast(0f)
    val throwThresholdPxPerSec = with(density) { 240.dp.toPx() }
    val prefs = remember(context) {
        context.applicationContext.getSharedPreferences("autoflow_appearance", Context.MODE_PRIVATE)
    }
    var savedFracX by remember {
        mutableFloatStateOf(if (prefs.getFloat("fab_frac_x", 1f) >= 0.5f) 1f else 0f)
    }
    var savedFracY by remember {
        mutableFloatStateOf(prefs.getFloat("fab_frac_y", 1f).coerceIn(0f, 1f))
    }
    val animX = remember { Animatable((minX + rangeX * savedFracX).coerceIn(minX, maxX)) }
    val animY = remember { Animatable((minY + rangeY * savedFracY).coerceIn(minY, maxY)) }
    var dragging by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }

    LaunchedEffect(minX, maxX, minY, maxY) {
        val softMinX = (marginPx * 0.25f).coerceAtMost(minX)
        val softMaxX = (containerWidthPx - fabSizePx - marginPx * 0.25f).coerceAtLeast(maxX)
        val softMinY = (marginPx * 0.25f).coerceAtMost(minY)
        val softMaxY = (restingHeightPx - fabSizePx - marginPx * 0.25f).coerceAtLeast(maxY)
        animX.updateBounds(lowerBound = softMinX, upperBound = softMaxX)
        animY.updateBounds(lowerBound = softMinY, upperBound = softMaxY)
        if (!dragging) {
            animX.snapTo((minX + rangeX * savedFracX).coerceIn(minX, maxX))
            animY.snapTo((minY + rangeY * savedFracY).coerceIn(minY, maxY))
        }
    }

    val scale by animateFloatAsState(
        targetValue = when {
            dragging -> 1.12f
            pressed -> 0.92f
            else -> 1f
        },
        animationSpec = AutoFlowMotion.PlayfulSpring,
        label = "fab-scale",
    )
    val elevation by animateDpAsState(
        targetValue = if (dragging) 12.dp else 4.dp,
        animationSpec = AutoFlowMotion.DpSpring,
        label = "fab-elevation",
    )
    val iconRotation by animateFloatAsState(
        targetValue = if (dragging) 90f else 0f,
        animationSpec = AutoFlowMotion.PlayfulSpring,
        label = "fab-icon-rotation",
    )
    val latestOnClick by rememberUpdatedState(onClick)
    val interactionSource = remember { MutableInteractionSource() }

    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        shadowElevation = elevation,
        modifier = modifier
            .offset { IntOffset(animX.value.roundToInt(), animY.value.roundToInt()) }
            .size(fabSizeDp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = "新建自动化"
                onClick(label = "新建自动化") {
                    latestOnClick()
                    true
                }
            }
            .focusable(interactionSource = interactionSource)
            .onKeyEvent { event ->
                val isActivationKey = event.key == Key.Enter ||
                    event.key == Key.NumPadEnter ||
                    event.key == Key.Spacebar ||
                    event.key == Key.DirectionCenter
                when {
                    !isActivationKey -> false
                    event.type == KeyEventType.KeyDown -> true
                    event.type == KeyEventType.KeyUp -> {
                        latestOnClick()
                        true
                    }
                    else -> false
                }
            }
            .indication(interactionSource, ripple(bounded = true)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(minX, maxX, minY, maxY) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val press = PressInteraction.Press(down.position)
                        interactionSource.tryEmit(press)
                        pressed = true
                        val velocityTracker = VelocityTracker()
                        var curX = animX.value.coerceIn(minX, maxX)
                        var curY = animY.value.coerceIn(minY, maxY)
                        velocityTracker.addPosition(down.uptimeMillis, Offset(curX, curY))
                        var moved = false
                        val dragStart = awaitTouchSlopOrCancellation(down.id) { change, over ->
                            change.consume()
                            moved = true
                            pressed = false
                            dragging = true
                            curX = (curX + over.x).coerceIn(minX, maxX)
                            curY = (curY + over.y).coerceIn(minY, maxY)
                            velocityTracker.addPosition(change.uptimeMillis, Offset(curX, curY))
                            scope.launch {
                                animX.snapTo(curX)
                                animY.snapTo(curY)
                            }
                        }
                        if (dragStart != null) {
                            interactionSource.tryEmit(PressInteraction.Cancel(press))
                            drag(dragStart.id) { change ->
                                val delta = change.positionChange()
                                if (delta != Offset.Zero) {
                                    change.consume()
                                    curX = (curX + delta.x).coerceIn(minX, maxX)
                                    curY = (curY + delta.y).coerceIn(minY, maxY)
                                    velocityTracker.addPosition(change.uptimeMillis, Offset(curX, curY))
                                    scope.launch {
                                        animX.snapTo(curX)
                                        animY.snapTo(curY)
                                    }
                                }
                            }
                            dragging = false
                            val velocity = velocityTracker.calculateVelocity()
                            val vx = velocity.x.coerceIn(-4500f, 4500f)
                            val vy = velocity.y.coerceIn(-3500f, 3500f)
                            val midX = (minX + maxX) / 2f
                            val projectedX = curX + vx * 0.22f
                            val snapRight = when {
                                vx > throwThresholdPxPerSec -> true
                                vx < -throwThresholdPxPerSec -> false
                                else -> projectedX >= midX
                            }
                            val targetX = if (snapRight) maxX else minX
                            val targetY = (curY + vy * 0.14f).coerceIn(minY, maxY)
                            savedFracX = if (snapRight) 1f else 0f
                            savedFracY = if (rangeY > 0f) ((targetY - minY) / rangeY).coerceIn(0f, 1f) else 1f
                            prefs.edit()
                                .putFloat("fab_frac_x", savedFracX)
                                .putFloat("fab_frac_y", savedFracY)
                                .apply()
                            scope.launch {
                                animX.animateTo(
                                    targetValue = targetX,
                                    animationSpec = spring(dampingRatio = 0.62f, stiffness = 360f),
                                    initialVelocity = vx,
                                )
                            }
                            scope.launch {
                                animY.animateTo(
                                    targetValue = targetY,
                                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
                                    initialVelocity = vy,
                                )
                            }
                        } else if (!moved && currentEvent.changes.any { it.id == down.id && it.changedToUp() }) {
                            pressed = false
                            interactionSource.tryEmit(PressInteraction.Release(press))
                            latestOnClick()
                        } else {
                            pressed = false
                            dragging = false
                            interactionSource.tryEmit(PressInteraction.Cancel(press))
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = null,
                modifier = Modifier.size(26.dp).graphicsLayer { rotationZ = iconRotation },
            )
        }
    }
}

@Composable
internal fun ConfirmationDialog(title: String, body: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(body) }, confirmButton = { Button(onClick = onConfirm) { Text(confirm) } }, dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } })
}
