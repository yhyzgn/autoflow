package dev.neo.autoflow.runtime

import android.app.Application
import android.content.Context
import android.content.Intent
import dev.neo.autoflow.core.Automation
import dev.neo.autoflow.core.CollisionPolicy
import dev.neo.autoflow.core.EventKind
import dev.neo.autoflow.core.RunRecord
import dev.neo.autoflow.core.RunStatus
import dev.neo.autoflow.core.StepLog
import dev.neo.autoflow.core.Trigger
import dev.neo.autoflow.core.Workspace
import dev.neo.autoflow.core.CanonicalWorkspaceExportMode
import dev.neo.autoflow.core.WorkflowXmlImportReport
import dev.neo.autoflow.core.decodeCanonicalWorkspaceExchange
import dev.neo.autoflow.core.encodeCanonicalWorkspaceExchange
import dev.neo.autoflow.core.inspectWorkflowXml
import dev.neo.autoflow.core.migrateToCurrentVersion
import dev.neo.autoflow.core.nextAfter
import dev.neo.autoflow.core.validate
import dev.neo.autoflow.core.CANONICAL_V3_EXCHANGE_VERSION
import dev.neo.autoflow.core.CanonicalV3ExportMode
import dev.neo.autoflow.core.encodeCanonicalWorkspaceV3
import dev.neo.autoflow.core.toCanonicalV3
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class PowerMonitorStatus { NOT_REQUIRED, STARTING, ACTIVE, BLOCKED }
class AutoFlowUserException(message: String) : IllegalStateException(message)
internal fun shouldRetainAlarm(previous: Automation?, next: Automation?): Boolean =
    previous?.enabled == true && next?.enabled == true &&
        previous.trigger == next.trigger && previous.exact == next.exact

class AutoFlowApplication : Application() {
    lateinit var graph: AutoFlowGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AutoFlowGraph(this)
    }
}

class AutoFlowGraph internal constructor(context: Context, beforeFinishWrite: () -> Unit = {}) {
    internal val context: Context = context.applicationContext
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store = StateStore(this.context, beforeFinishWrite)
    private val scheduler = AndroidScheduler(this.context)
    private val mutex = Mutex()
    private var state: StoredState? = null
    private val executionLocks = mutableMapOf<String, Mutex>()
    private val mutableWorkspace = MutableStateFlow<Workspace?>(null)
    private val mutableError = MutableStateFlow<String?>(null)
    private val mutablePowerMonitorStatus = MutableStateFlow(PowerMonitorStatus.NOT_REQUIRED)
    @Volatile
    private var powerMonitorPendingStart = false
    private val mutableImportHoldIds = MutableStateFlow<Set<String>>(emptySet())
    val workspace: StateFlow<Workspace?> = mutableWorkspace.asStateFlow()
    val error: StateFlow<String?> = mutableError.asStateFlow()
    val powerMonitorStatus: StateFlow<PowerMonitorStatus> = mutablePowerMonitorStatus.asStateFlow()
    val importHoldIds: StateFlow<Set<String>> = mutableImportHoldIds.asStateFlow()

    init {
        WirelessAdbManager.refreshStatus(this.context)
        AppUpdateManager.cleanupInstalledCache(this.context)
        scope.launch {
            try {
                access { Unit }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return@launch
            }
            guarded { access { reconcile() } }
            guarded {
                access {
                    syncPowerMonitor(quietOnBackgroundBlock = true)?.let { mutableError.value = it }
                }
            }
            WirelessAdbManager.autoReconnectIfPaired(this@AutoFlowGraph.context)
        }
    }


    suspend fun save(automation: Automation, expectedOriginal: Automation?) = changeAutomation(automation.id) { current ->
        val existing = current.automations.firstOrNull { it.id == automation.id }
        require(existing == expectedOriginal) { "此自动化已被修改或删除，请重新打开后再保存" }
        val updated = automation.copy(updatedAt = System.currentTimeMillis())
        current.copy(automations = current.automations.filterNot { it.id == updated.id } + updated)
    }

    suspend fun delete(id: String) = changeAutomation(id) { current ->
        current.copy(automations = current.automations.filterNot { it.id == id })
    }

    suspend fun setEnabled(id: String, enabled: Boolean) = changeAutomation(id) { current ->
        require(current.automations.any { it.id == id }) { "自动化已不存在" }
        current.copy(automations = current.automations.map {
            if (it.id == id) it.copy(enabled = enabled, updatedAt = System.currentTimeMillis()) else it
        })
    }

    private suspend fun changeAutomation(id: String, transform: (Workspace) -> Workspace) = access {
        val old = current()
        val previous = old.workspace.automations.firstOrNull { it.id == id }
        val changed = transform(old.workspace)
        changed.validate()
        try {
            encodeWorkspaceExchange(store.json, changed)
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("配置超出完整备份安全边界；本次更改未保存，之前的数据已保留")
        }
        val next = changed.automations.firstOrNull { it.id == id }
        val nextTrigger = next?.trigger
        if (next?.enabled == true && nextTrigger is Trigger.Once && !shouldRetainAlarm(previous, next) &&
            nextTrigger.atEpochMillis <= System.currentTimeMillis()) {
            throw IllegalArgumentException("单次触发时间已过，请选择未来时间后再启用或保存")
        }
        val retainAlarm = shouldRetainAlarm(previous, next)
        commit(old.copy(
            workspace = changed,
            revisions = if (next != null) old.revisions + (id to uuid()) else old.revisions - id,
            alarms = if (retainAlarm) old.alarms else old.alarms - id,
            pending = old.pending - id,
            requestedActivation = old.requestedActivation - id,
        ))
        refreshAfterCommit(old, id, cancelAlarm = !retainAlarm)
    }

    private suspend fun refreshAfterCommit(
        old: StoredState,
        id: String? = null,
        cancelAlarm: Boolean = true,
        cancelAll: Boolean = false,
    ) {
        val failures = mutableListOf<String>()
        try {
            if (cancelAll) {
                old.alarms.forEach { (automationId, ticket) -> scheduler.cancelAlarm(automationId, ticket) }
                old.workspace.automations.forEach { scheduler.cancelWork(it.id) }
            } else if (id != null) {
                if (cancelAlarm) old.alarms[id]?.let { scheduler.cancelAlarm(id, it) }
                scheduler.cancelWork(id)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failures += "旧后台工作未能立即取消"
        }
        syncPowerMonitor()?.let(failures::add)
        try {
            reconcile()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failures += "时间计划未就绪"
        }
        if (failures.isNotEmpty()) mutableError.value = "状态已保存，但后台能力未完全就绪。${failures.joinToString("；")}，请检查设置并重试。"
    }

    suspend fun setPaused(paused: Boolean) = access {
        val old = current()
        commit(old.copy(
            workspace = old.workspace.copy(paused = paused),
            pending = if (paused) emptyMap() else old.pending,
            alarms = old.alarms,
            revisions = old.workspace.automations.associate { it.id to uuid() },
        ))
        refreshAfterCommit(old, cancelAll = true)
    }

    suspend fun setKeepScreenOn(on: Boolean) = access {
        val old = current()
        commit(old.copy(workspace = old.workspace.copy(keepScreenOn = on)))
    }

    suspend fun setGlobalVariable(name: String, value: String) = access {
        val old = current()
        val updated = old.workspace.copy(globalVariables = old.workspace.globalVariables + (name to value))
        updated.validate()
        try {
            encodeWorkspaceExchange(store.json, updated)
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("全局变量写入后超出 1 MiB 配置备份上限，未保存")
        }
        commit(old.copy(workspace = updated))
    }

    suspend fun deleteGlobalVariable(name: String) = access {
        val old = current()
        if (name !in old.workspace.globalVariables) return@access
        commit(old.copy(workspace = old.workspace.copy(globalVariables = old.workspace.globalVariables - name)))
    }

    suspend fun clearCompletedRuns(): Int = access {
        val old = current()
        val kept = old.workspace.runs.filter { it.status == RunStatus.RUNNING }
        val removed = old.workspace.runs.size - kept.size
        if (removed > 0) commit(old.copy(workspace = old.workspace.copy(runs = kept)))
        removed
    }

    internal suspend fun updateGlobalVariables(globals: Map<String, String>) = access {
        val old = current()
        val updated = old.workspace.copy(globalVariables = globals)
        updated.validate()
        try {
            encodeWorkspaceExchange(store.json, updated)
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("全局变量写入后超出 1 MiB 配置安全边界")
        }
        commit(old.copy(workspace = updated))
    }

    suspend fun enqueue(id: String) = access {
        val old = current()
        if (old.workspace.paused) throw AutoFlowUserException("请先恢复自动化运行")
        require(old.workspace.automations.any { it.id == id }) { "自动化已不存在" }
        val replace = queue(id, "手动运行", manual = true)
        current().pending[id]?.let { scheduler.enqueue(id, it, replace = replace) }
    }

    suspend fun cancelRun(id: String) = access {
        val old = current()
        require(old.workspace.automations.any { it.id == id }) { "自动化已不存在" }
        val activeRun = old.workspace.runs.firstOrNull { it.automationId == id && it.status == RunStatus.RUNNING }
        val hasPending = id in old.pending
        if (activeRun == null && !hasPending) return@access
        commit(old.copy(
            revisions = old.revisions + (id to uuid()),
            pending = old.pending - id,
        ))
        try {
            scheduler.cancelWork(id)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            mutableError.value = "已请求停止后续动作，但系统后台队列取消稍后生效"
        }
    }

    suspend fun importJson(json: String) {
        require(json.length <= 1_048_576 && json.toByteArray(Charsets.UTF_8).size <= 1_048_576) {
            "导入文件不能超过 1 MiB"
        }
        val imported = withContext(Dispatchers.Default) { decodeCanonicalWorkspaceExchange(json) }
        installImports(
            imported.workspace.automations,
            imported.requestedActivation,
            imported.exchangeVersion == CANONICAL_V3_EXCHANGE_VERSION,
            imported.workspace.globalVariables,
        )
    }

    suspend fun importWorkflowXml(xml: String): WorkflowXmlImportReport {
        val report = withContext(Dispatchers.Default) { inspectWorkflowXml(xml) }
        val automations = report.requireAutomations()
        installImports(automations, automations.associate { it.id to it.enabled })
        return report
    }

    private suspend fun installImports(
        automations: List<Automation>,
        requestedActivation: Map<String, Boolean>,
        canonical: Boolean = false,
        importedGlobals: Map<String, String> = emptyMap(),
    ) = access {
        val old = current()
        val used = old.workspace.automations.mapTo(mutableSetOf()) { it.id }
        val copies = automations.map { source ->
            var id = uuid()
            while (!used.add(id)) id = uuid()
            source to source.copy(id = id, enabled = false, updatedAt = System.currentTimeMillis())
        }
        val mergedGlobals = old.workspace.globalVariables + importedGlobals.filterKeys { it !in old.workspace.globalVariables }
        val merged = old.workspace.copy(
            automations = old.workspace.automations + copies.map { it.second },
            globalVariables = mergedGlobals,
        )
        merged.validate()
        try {
            encodeWorkspaceExchange(store.json, merged)
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("导入后配置总量超过 1 MiB 完整备份边界；未导入，之前的数据已保留")
        }
        val importedIntent = copies.associate { (source, copy) -> copy.id to (requestedActivation[source.id] ?: source.enabled) }
        commit(old.copy(
            workspace = merged,
            revisions = old.revisions + copies.associate { (_, copy) -> copy.id to uuid() },
            requestedActivation = old.requestedActivation + importedIntent,
            canonicalWorkspace = if (canonical || old.canonicalWorkspace != null) merged.toCanonicalV3(old.requestedActivation + importedIntent, (old.requestedActivation + importedIntent).keys) else null,
        ))
        importedIntent
    }

    suspend fun exportJson(): String = access {
        encodeWorkspaceExchange(store.json, current().workspace)
    }

    suspend fun exportCanonicalJson(mode: CanonicalWorkspaceExportMode = CanonicalWorkspaceExportMode.REDACT_SECRETS): String = access {
        val saved = current()
        encodeCanonicalWorkspaceV3(saved.workspace.copy(runs = emptyList()), if (mode == CanonicalWorkspaceExportMode.INCLUDE_SECRETS) CanonicalV3ExportMode.INCLUDE_SECRETS else CanonicalV3ExportMode.REDACT_SECRETS, saved.workspace.automations.associate { it.id to (saved.requestedActivation[it.id] ?: it.enabled) }, saved.requestedActivation.keys)
    }

    fun refreshSchedules() {
        WirelessAdbManager.refreshStatus(context)
        scope.launch { guarded { access { refreshAfterCommit(current()) } } }
        scope.launch { WirelessAdbManager.autoReconnectIfPaired(context) }
    }

    suspend fun restartPowerMonitor() = access {
        syncPowerMonitor(restart = true)?.let { mutableError.value = it }
    }

    internal fun needsPowerMonitor(): Boolean = workspace.value?.let { workspace ->
        !workspace.paused && workspace.automations.any { automation ->
            val trigger = automation.trigger
            automation.enabled && trigger is Trigger.DeviceEvent && trigger.event != EventKind.BOOT_COMPLETED
        }
    } == true

    private fun syncPowerMonitor(restart: Boolean = false, quietOnBackgroundBlock: Boolean = false): String? {
        return try {
            val intent = Intent(context, PowerMonitorService::class.java)
            val needsEvents = needsPowerMonitor()
            val keepResident = PowerMonitorService.isResidentEnabled(context)
            val canNotify = PowerMonitorService.notificationsVisible(context)
            if (!needsEvents) {
                mutablePowerMonitorStatus.value = PowerMonitorStatus.NOT_REQUIRED
                if (keepResident && canNotify) {
                    context.startForegroundService(intent)
                } else if (!powerMonitorPendingStart) {
                    context.stopService(intent)
                }
                null
            } else if (!canNotify) {
                mutablePowerMonitorStatus.value = PowerMonitorStatus.BLOCKED
                if (!powerMonitorPendingStart) context.stopService(intent)
                "设备事件监听未运行，请允许通知并开启通知权限与后台守护通道"
            } else if (!restart && (powerMonitorPendingStart || mutablePowerMonitorStatus.value in setOf(PowerMonitorStatus.ACTIVE, PowerMonitorStatus.STARTING))) {
                if (mutablePowerMonitorStatus.value != PowerMonitorStatus.ACTIVE) {
                    mutablePowerMonitorStatus.value = PowerMonitorStatus.STARTING
                }
                null
            } else {
                mutablePowerMonitorStatus.value = PowerMonitorStatus.STARTING
                powerMonitorPendingStart = true
                context.startForegroundService(intent)
                null
            }
        } catch (_: Exception) {
            powerMonitorPendingStart = false
            val needsEvents = needsPowerMonitor()
            mutablePowerMonitorStatus.value = if (needsEvents) PowerMonitorStatus.BLOCKED else PowerMonitorStatus.NOT_REQUIRED
            if (!needsEvents && quietOnBackgroundBlock) null
            else "设备事件监听启动被系统阻止，请打开应用后在设置中重新启动"
        }
    }

    internal suspend fun restorePowerMonitor() = access {
        syncPowerMonitor()?.let { mutableError.value = it }
    }

    internal suspend fun activatePowerMonitor(register: suspend () -> Unit): Boolean = access {
        powerMonitorPendingStart = false
        if (!needsPowerMonitor()) {
            mutablePowerMonitorStatus.value = PowerMonitorStatus.NOT_REQUIRED
            return@access false
        }
        register()
        mutablePowerMonitorStatus.value = PowerMonitorStatus.ACTIVE
        true
    }

    internal fun powerMonitorStopped() {
        if (powerMonitorPendingStart) return
        mutablePowerMonitorStatus.value = if (needsPowerMonitor()) PowerMonitorStatus.BLOCKED else PowerMonitorStatus.NOT_REQUIRED
    }

    internal fun powerMonitorFailed() {
        powerMonitorPendingStart = false
        powerMonitorStopped()
        mutableError.value = "设备事件监听未运行，请检查通知权限与后台运行设置，再从设置重新启动"
    }

    fun clearError() {
        if (state != null) mutableError.value = null
    }

    internal suspend fun rescheduleClock() = access {
        val old = current()
        val exactPermissionGranted = old.workspace.paused || scheduler.canUseExact()
        val now = System.currentTimeMillis()
        val automations = old.workspace.automations.associateBy { it.id }
        val blockedIds = if (exactPermissionGranted) emptySet() else old.alarms.keys.filterTo(mutableSetOf()) { id ->
            automations[id]?.let { it.enabled && it.exact && it.trigger !is Trigger.DeviceEvent && it.trigger != Trigger.Manual } == true
        }
        val retained = if (old.workspace.paused) old.alarms else old.alarms.filter { (id, ticket) ->
            ticket.at <= now || id in blockedIds
        }
        commit(old.copy(alarms = retained))
        old.alarms.forEach { (id, ticket) ->
            if (id !in retained || id in blockedIds) scheduler.cancelAlarm(id, ticket)
        }
        reconcile(exactPermissionGranted)
    }

    internal suspend fun alarm(id: String, token: String) {
        // AlarmManager can deliver broadcasts up to ~1s early due to RTC/Doze tick quantization.
        // Wait out small early jitter outside the lock so due alarms are never silently dropped.
        val waitMillis = access {
            val alarm = current().alarms[id] ?: return@access -1L
            if (alarm.token != token) return@access -1L
            val delta = alarm.at - System.currentTimeMillis()
            if (delta > 3_000L) -1L else delta.coerceAtLeast(0L)
        }
        if (waitMillis < 0L) return
        if (waitMillis > 0L) delay(waitMillis)
        access {
            val alarm = current().alarms[id] ?: return@access
            if (alarm.token != token || alarm.at > System.currentTimeMillis() + 50L) return@access
            reconcile(dueGraceMillis = 50L)
        }
    }

    internal suspend fun event(event: EventKind) = access {
        reconcile()
        val old = current()
        if (!old.workspace.paused) {
            val replaced = mutableSetOf<String>()
            old.workspace.automations.filter {
                it.enabled && (it.trigger as? Trigger.DeviceEvent)?.event == event
            }.sortedByDescending { it.priority }.forEach {
                val replace = queue(it.id, when (event) {
                    EventKind.BOOT_COMPLETED -> "设备重启"
                    EventKind.CHARGING_CONNECTED -> "接入电源"
                    EventKind.CHARGING_DISCONNECTED -> "断开电源"
                    EventKind.SCREEN_OFF -> "屏幕关闭"
                    EventKind.SCREEN_ON -> "屏幕点亮"
                    EventKind.WIFI_CONNECTED -> "Wi-Fi 已连接"
                    EventKind.WIFI_DISCONNECTED -> "Wi-Fi 已断开"
                    EventKind.BATTERY_LOW -> "电量不足"
                    EventKind.BATTERY_OKAY -> "电量恢复正常"
                    EventKind.HEADSET_PLUGGED -> "插入有线耳机"
                    EventKind.HEADSET_UNPLUGGED -> "拔出有线耳机"
                    EventKind.AIRPLANE_MODE_ON -> "开启飞行模式"
                    EventKind.AIRPLANE_MODE_OFF -> "关闭飞行模式"
                    EventKind.USER_PRESENT -> "解锁屏幕"
                })
                if (replace) replaced += it.id
            }
            current().pending.forEach { (id, ticket) -> scheduler.enqueue(id, ticket, replace = id in replaced) }
        }
    }

    internal suspend fun executionLock(id: String): Mutex = access {
        executionLocks.getOrPut(id) { Mutex() }
    }

    internal suspend fun claim(id: String, token: String): Triple<Automation, RunRecord, String>? = access {
        val old = current()
        val ticket = old.pending[id] ?: return@access null
        val automation = old.workspace.automations.find { it.id == id }
        if (ticket.token != token) return@access null
        if (automation == null || old.workspace.paused || (!ticket.manual && !automation.enabled) ||
            ticket.revision != old.revisions[id]) {
            commit(old.copy(pending = old.pending - id))
            return@access null
        }
        val run = RunRecord(automationId = id, automationName = automation.name, source = ticket.source)
        commit(old.copy(pending = old.pending - id,
            workspace = old.workspace.copy(runs = (listOf(run) + old.workspace.runs).take(200))))
        Triple(automation, run, ticket.revision)
    }

    internal suspend fun checkCurrent(automation: Automation, revision: String) = access {
        val old = current()
        if (old.workspace.paused || old.revisions[automation.id] != revision ||
            old.workspace.automations.find { it.id == automation.id } != automation) {
            throw CancellationException("自动化配置已更改或运行已暂停")
        }
    }

    internal suspend fun step(runId: String, step: StepLog) = updateRun(runId) {
        it.copy(steps = (it.steps + step).take(200))
    }

    internal suspend fun finish(runId: String, status: RunStatus, message: String) = updateRun(runId) {
        it.copy(status = status, message = message, finishedAt = System.currentTimeMillis())
    }

    private suspend fun updateRun(id: String, transform: (RunRecord) -> RunRecord) = access {
        val old = current()
        commit(old.copy(workspace = old.workspace.copy(runs = old.workspace.runs.map {
            if (it.id == id) transform(it) else it
        })))
    }

    private fun queue(id: String, source: String, manual: Boolean = false, expedited: Boolean = false): Boolean {
        val old = current()
        if (id in old.requestedActivation) throw AutoFlowUserException("请先检查并保存或确认启用导入的配置，再手动运行")
        val automation = old.workspace.automations.firstOrNull { it.id == id } ?: return false
        if (!manual && automation.cooldownSeconds > 0) {
            val lastRun = old.workspace.runs.firstOrNull { it.automationId == id && it.status != RunStatus.SKIPPED }
            if (lastRun != null && System.currentTimeMillis() - lastRun.startedAt < automation.cooldownSeconds * 1000L) {
                return false
            }
        }
        val activeOrPending = id in old.pending || old.workspace.runs.any {
            it.automationId == id && it.status == RunStatus.RUNNING
        }
        if (activeOrPending && automation.collisionPolicy == CollisionPolicy.IGNORE_NEW) return false
        val replaceExisting = activeOrPending && automation.collisionPolicy == CollisionPolicy.ABORT_EXISTING
        val revision = if (replaceExisting) uuid() else (old.revisions[id] ?: uuid())
        commit(old.copy(revisions = old.revisions + (id to revision), pending = old.pending +
            (id to ExecutionTicket(uuid(), revision, source, manual, expedited))))
        return replaceExisting
    }

    private suspend fun reconcile(exactPermissionGranted: Boolean = scheduler.canUseExact(), dueGraceMillis: Long = 0L) {
        val before = current()
        val now = Instant.now()
        val effectiveNowMillis = now.toEpochMilli() + dueGraceMillis
        val next = mutableMapOf<String, AlarmTicket>()
        val blocked = mutableListOf<String>()
        val blockedIds = mutableSetOf<String>()
        val replaced = mutableSetOf<String>()
        if (before.workspace.paused) {
            next.putAll(before.alarms)
        } else {
            before.workspace.automations.filter { it.enabled }.sortedByDescending { it.priority }.forEach { automation ->
                val timed = automation.trigger !is Trigger.DeviceEvent && automation.trigger != Trigger.Manual
                if (automation.exact && timed && !exactPermissionGranted) {
                    blocked += automation.name
                    blockedIds += automation.id
                    before.alarms[automation.id]?.let { next[automation.id] = it }
                    return@forEach
                }
                val existing = before.alarms[automation.id]
                if (existing != null && existing.at <= effectiveNowMillis) {
                    if (queue(automation.id, "定时触发", expedited = automation.exact)) replaced += automation.id
                }
                val at = if (existing != null && existing.at > effectiveNowMillis) existing.at
                    else automation.trigger.nextAfter(Instant.ofEpochMilli(effectiveNowMillis))?.toEpochMilli()
                if (at != null) next[automation.id] =
                    existing?.takeIf { it.at == at } ?: AlarmTicket(at, uuid())
            }
        }
        val old = current()
        val stalePendingIds = mutableSetOf<String>()
        if (!before.workspace.paused) {
            old.pending.forEach { (id, ticket) ->
                val automation = old.workspace.automations.firstOrNull { it.id == id }
                val invalid = automation == null || (!ticket.manual && !automation.enabled) || ticket.revision != old.revisions[id]
                if (invalid || scheduler.isPendingWorkFinished(ticket.token)) {
                    stalePendingIds += id
                }
            }
        }
        val activePending = if (stalePendingIds.isEmpty()) old.pending else old.pending - stalePendingIds
        commit(old.copy(alarms = next, pending = activePending))
        before.alarms.forEach { (id, ticket) ->
            if (before.workspace.paused || id in blockedIds || next[id] != ticket) scheduler.cancelAlarm(id, ticket)
        }
        if (!before.workspace.paused) {
            next.forEach { (id, ticket) ->
                if (id !in blockedIds) {
                    val automation = current().workspace.automations.first { it.id == id }
                    scheduler.schedule(id, ticket, automation.exact)
                }
            }
            current().pending.forEach { (id, ticket) -> scheduler.enqueue(id, ticket, replace = id in replaced) }
        }
        if (blocked.isNotEmpty()) {
            mutableError.value = "${blocked.joinToString("、")}：请授予系统“闹钟和提醒”权限；精确定时未安排"
        }
    }

    private fun current(): StoredState = checkNotNull(state) { "本地数据尚未成功载入" }

    private fun commit(value: StoredState) {
        val normalized = if (value.canonicalWorkspace == null) value else value.copy(canonicalWorkspace = value.workspace.toCanonicalV3(
            value.workspace.automations.associate { it.id to (value.requestedActivation[it.id] ?: it.enabled) }, value.requestedActivation.keys,
        ))
        store.write(normalized)
        state = normalized
        mutableWorkspace.value = normalized.workspace
        mutableImportHoldIds.value = normalized.requestedActivation.keys
    }

    private suspend fun <T> access(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (state == null) {
                try {
                    val loaded = store.load()
                    val recovered = loaded.copy(workspace = loaded.workspace.copy(
                        runs = loaded.workspace.runs.take(200).map {
                            if (it.status == RunStatus.RUNNING) it.copy(
                                status = RunStatus.INTERRUPTED,
                                finishedAt = System.currentTimeMillis(),
                                message = "进程已结束；为避免重复副作用，不会自动重放",
                            ) else it
                        },
                    ))
                    commit(recovered)
                } catch (failure: Exception) {
                    mutableError.value = "无法读取本地数据，原文件已保留。请检查存储空间或从系统备份恢复。"
                    throw failure
                }
            }
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutableError.value = if (failure is IllegalArgumentException || failure is AutoFlowUserException) failure.message
                    else "操作未能完成。请检查本地存储、系统权限与后台运行设置。"
                throw failure
            }
        }
    }

    internal suspend fun guarded(block: suspend () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (state != null) mutableError.value = "运行或定时恢复失败。请检查存储空间、闹钟权限与后台运行设置。"
        }
    }

    private fun uuid(): String = UUID.randomUUID().toString()
}
