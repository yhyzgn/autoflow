package dev.neo.autoflow

import android.app.AlarmManager
import android.content.ContextWrapper
import java.io.File
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.ActionGuard
import dev.neo.autoflow.core.ActionGuardConnector
import dev.neo.autoflow.core.ActionGuardOperator
import dev.neo.autoflow.core.ActionGuardPredicate
import dev.neo.autoflow.core.Automation
import dev.neo.autoflow.core.EventKind
import dev.neo.autoflow.core.RunStatus
import dev.neo.autoflow.core.Trigger
import dev.neo.autoflow.core.Workspace
import dev.neo.autoflow.runtime.PowerMonitorStatus
import dev.neo.autoflow.runtime.StateStore
import dev.neo.autoflow.runtime.StoredState
import dev.neo.autoflow.runtime.AutoFlowApplication
import dev.neo.autoflow.runtime.shouldRetainAlarm
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith


@RunWith(AndroidJUnit4::class)
class RuntimeIntegrationTest {
    private val graph get() = ApplicationProvider.getApplicationContext<AutoFlowApplication>().graph
    @Test fun expiredOnceCannotBeNewlyEnabled() = runBlocking {
        val expired = Trigger.Once(System.currentTimeMillis() - 1_000)
        val rejectedAtSave = Automation(name = "仪器测试：过期单次保存", enabled = true, trigger = expired)
        var rejected = false
        try {
            graph.save(rejectedAtSave, null)
        } catch (_: IllegalArgumentException) {
            rejected = true
        }
        assertTrue("过期单次启用保存必须拒绝", rejected)
        assertFalse(graph.workspace.filterNotNull().first().automations.any { it.id == rejectedAtSave.id })

        val disabled = Automation(name = "仪器测试：过期单次启用", trigger = expired)
        graph.save(disabled, null)
        try {
            rejected = false
            try {
                graph.setEnabled(disabled.id, true)
            } catch (_: IllegalArgumentException) {
                rejected = true
            }
            assertTrue("过期单次不能从停用状态启用", rejected)
            assertFalse(graph.workspace.filterNotNull().first().automations.single { it.id == disabled.id }.enabled)
        } finally {
            graph.delete(disabled.id)
        }
    }

    @Test fun overdueAlarmTicketIsRetainedOnlyForUnchangedEnabledSchedule() {
        val enabled = Automation(enabled = true, exact = true, trigger = Trigger.Once(1_800_000_000_000))
        assertTrue(shouldRetainAlarm(enabled, enabled.copy(name = "编辑动作")))
        assertFalse(shouldRetainAlarm(enabled, enabled.copy(trigger = Trigger.Once(1_800_000_000_001))))
        assertFalse(shouldRetainAlarm(enabled, enabled.copy(exact = false)))
        assertFalse(shouldRetainAlarm(enabled, enabled.copy(enabled = false)))
    }

    @Test fun deeplyNestedImportIsRejectedBeforeDecodeAndPreservesWorkspace() = runBlocking {
        val existing = Automation(name = "仪器测试：深度保护", trigger = Trigger.Manual)
        graph.save(existing, null)
        val depth = "[".repeat(10_000) + "0" + "]".repeat(10_000)
        val malicious = "{\"schemaVersion\":1,\"automations\":$depth}"
        try {
            var rejected = false
            try {
                graph.importJson(malicious)
            } catch (_: IllegalArgumentException) {
                rejected = true
            }
            assertTrue("深度预算必须早于序列化解析", rejected)
            assertTrue(graph.workspace.filterNotNull().first().automations.any { it.id == existing.id })
        } finally {
            graph.delete(existing.id)
        }
    }



    @Test fun powerMonitorReceivesFrameworkBatteryTransitionAndStopsWhenPaused() = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        val before = withTimeout(15_000) { graph.workspace.filterNotNull().first() }
        val wasPaused = before.paused
        val automation = Automation(
            name = "仪器测试：电源广播",
            enabled = true,
            trigger = Trigger.DeviceEvent(EventKind.CHARGING_CONNECTED),
            actions = listOf(Action.SetVariable("signal", "connected"), Action.Wait(1)),
        )
        try {
            if (wasPaused) graph.setPaused(false)
            shellCommand("dumpsys battery set ac 0")
            graph.save(automation, null)
            withTimeout(15_000) { graph.powerMonitorStatus.first { it == PowerMonitorStatus.ACTIVE } }
            delay(500)
            shellCommand("dumpsys battery set ac 1")
            val workspace = withTimeout(30_000) {
                graph.workspace.filterNotNull().first { state ->
                    state.runs.any { it.automationId == automation.id && it.status != RunStatus.RUNNING }
                }
            }
            val run = workspace.runs.first { it.automationId == automation.id }
            assertEquals(RunStatus.SUCCEEDED, run.status)
            assertEquals("接入电源", run.source)
            assertTrue(run.startedAt >= System.currentTimeMillis() - 30_000)
            assertTrue(run.steps.all { it.success })
            delay(3_000)
            assertEquals(1, graph.workspace.value?.runs.orEmpty().count { it.automationId == automation.id })

            graph.setPaused(true)
            withTimeout(10_000) { graph.powerMonitorStatus.first { it == PowerMonitorStatus.NOT_REQUIRED } }
            shellCommand("dumpsys battery set ac 0")
            delay(500)
            shellCommand("dumpsys battery set ac 1")
            delay(3_000)
            assertEquals(1, graph.workspace.value?.runs.orEmpty().count { it.automationId == automation.id })
        } finally {
            shellCommand("dumpsys battery reset")
            if (graph.workspace.value?.automations?.any { it.id == automation.id } == true) graph.delete(automation.id)
            if (graph.workspace.value?.paused != wasPaused) graph.setPaused(wasPaused)
            scenario.close()
        }
    }
    private val deviceEventSources = listOf("屏幕关闭", "屏幕点亮", "Wi-Fi 已连接", "Wi-Fi 已断开", "电量不足")
    @Test fun powerMonitorQueuesNewDeviceEventsOnceAndRespectsGlobalPause() = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        val wasPaused = withTimeout(15_000) { graph.workspace.filterNotNull().first() }.paused
        val events = listOf(
            EventKind.SCREEN_OFF,
            EventKind.SCREEN_ON,
            EventKind.WIFI_CONNECTED,
            EventKind.WIFI_DISCONNECTED,
            EventKind.BATTERY_LOW,
        )
        val automations = events.mapIndexed { index, event ->
            Automation(
                id = "device-event-test-$index-${System.currentTimeMillis()}",
                name = "仪器测试：${event.name}",
                enabled = true,
                trigger = Trigger.DeviceEvent(event),
                actions = listOf(Action.Wait(1)),
            )
        }
        try {
            if (wasPaused) graph.setPaused(false)
            automations.forEachIndexed { index, automation ->
                val event = events[index]
                graph.save(automation, null)
                withTimeout(15_000) { graph.powerMonitorStatus.first { it == PowerMonitorStatus.ACTIVE } }
                graph.event(event)
                graph.event(event)
                val state = withTimeout(30_000) {
                    graph.workspace.filterNotNull().first { workspace ->
                        workspace.runs.any { it.automationId == automation.id && it.status != RunStatus.RUNNING }
                    }
                }
                val run = state.runs.first { it.automationId == automation.id }
                assertEquals(RunStatus.SUCCEEDED, run.status)
                assertEquals(deviceEventSources[index], run.source)
                delay(2_000)
                assertEquals(1, graph.workspace.value?.runs.orEmpty().count { it.automationId == automation.id })

                graph.setPaused(true)
                withTimeout(10_000) { graph.powerMonitorStatus.first { it == PowerMonitorStatus.NOT_REQUIRED } }
                graph.event(event)
                delay(500)
                assertEquals(1, graph.workspace.value?.runs.orEmpty().count { it.automationId == automation.id })
                graph.setPaused(false)
                graph.delete(automation.id)
            }
        } finally {
            if (graph.workspace.value?.paused != wasPaused) graph.setPaused(wasPaused)
            automations.forEach { automation ->
                if (graph.workspace.value?.automations?.any { it.id == automation.id } == true) graph.delete(automation.id)
            }
            scenario.close()
        }
    }

    private fun shellCommand(command: String): String {
        val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }
    }

    @Test fun disabledAutomationCanRunManuallyAndProducesRealStepHistory() = runBlocking {
        withTimeout(15_000) { graph.workspace.filterNotNull().first() }
        val automation = Automation(
            name = "仪器测试：手动流程",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.SetVariable("mode", "focus"),
                Action.Branch("mode", "focus", listOf(Action.SetVariable("branch", "matched"))),
            ),
        )
        graph.save(automation, null)
        try {
            graph.enqueue(automation.id)
            val workspace = withTimeout(30_000) {
                graph.workspace.filterNotNull().first { snapshot ->
                    snapshot.runs.any { it.automationId == automation.id && it.status != RunStatus.RUNNING }
                }
            }
            val run = workspace.runs.first { it.automationId == automation.id }
            assertEquals(RunStatus.SUCCEEDED, run.status)
            assertEquals(listOf("1", "2", "2.1"), run.steps.map { it.path })
            assertTrue(run.steps.all { it.success })
            assertFalse(workspace.automations.first { it.id == automation.id }.enabled)
        } finally {
            graph.delete(automation.id)
        }
    }

    @Test fun importsCopyIdentitiesAndDisableEvenEnabledContent() = runBlocking {
        val before = withTimeout(15_000) { graph.workspace.filterNotNull().first() }
        val imported = Automation(name = "仪器测试：导入", enabled = true, trigger = Trigger.Manual)
        graph.importJson(Json.encodeToString(Workspace(automations = listOf(imported))))
        val after = graph.workspace.filterNotNull().first { it.automations.size > before.automations.size }
        val copies = after.automations.filter { candidate -> before.automations.none { it.id == candidate.id } }
        try {
            assertEquals(1, copies.size)
            assertTrue(copies.single().id != imported.id)
            assertFalse(copies.single().enabled)
            assertTrue(after.runs.none { it.automationId == copies.single().id })
        } finally {
            copies.forEach { graph.delete(it.id) }
        }
    }

    @Test fun rejectedImportDoesNotDamageSavedAutomations() = runBlocking {
        val automation = Automation(name = "仪器测试：保持配置", trigger = Trigger.Manual)
        graph.save(automation, null)
        try {
            var rejected = false
            try {
                graph.importJson(Json.encodeToString(Workspace(schemaVersion = 999)))
            } catch (_: IllegalArgumentException) {
                rejected = true
            }
            assertTrue("不兼容版本必须拒绝导入", rejected)
            var parseMessage: String? = null
            try {
                graph.importJson("""{"schemaVersion":1,"automations":["https://secret.example/path"]}""")
            } catch (failure: Exception) {
                parseMessage = failure.message
            }
            assertTrue("损坏备份应返回安全格式错误", parseMessage?.contains("格式无效") == true)
            assertFalse("解析错误不得回显导入内容", parseMessage?.contains("secret.example") == true)
            val validGuard = ActionGuard(predicates = listOf(ActionGuardPredicate(ActionGuardOperator.NOT_EQUALS, "secret-left", "secret-right")), connectors = emptyList())
            val encodedGuard = Json.encodeToString(validGuard)
            val validSource = Json.encodeToString(Workspace(automations = listOf(
                Automation(id = "rejected-guard", actions = listOf(Action.Wait(guard = validGuard))),
            )))
            listOf(
                """{"version":3,"predicates":[],"connectors":[]}""",
                """{"version":2,"predicates":[{"operator":"unknown","left":"secret-left","right":"secret-right"}],"connectors":[]}""",
                """{"version":2,"predicates":[],"connectors":["And"]}""",
                """{"version":2,"predicates":[],"connectors":["unknown"]}""",
                """{"version":2,"predicates":[],"connectors":[],"unknown":true}""",
                """{"version":1,"operator":"eq","left":"secret-left","right":"secret-right","unknown":true}""",
                """{"version":1,"operator":"unknown","left":"secret-left","right":"secret-right"}""",
                """{"version":2,"operator":"neq","left":"secret-left","right":"secret-right"}""",
                """{"version":1,"operator":"neq","right":"secret-right"}""",
                """{"version":1,"operator":"neq","left":"secret-left"}""",
                """{"version":1,"operator":"matches_regex","left":"secret-left","right":"secret-right"}""",
                """{"version":1,"operator":"matches","right":"secret-right"}""",
                """{"version":1,"operator":"not_matches","left":"secret-left"}""",
                """{"version":1,"operator":"matches","left":"secret-left","right":"~Rsecret-right"}""",
                """{"version":1,"operator":"not_matches","left":"secret-left","right":"!~Rsecret-right"}""",
            ).forEach { guard ->
                val source = validSource.replace(encodedGuard, guard)
                val before = graph.workspace.value!!
                var failure: Exception? = null
                try { graph.importJson(source) } catch (rejectedGuard: Exception) { failure = rejectedGuard }
                assertTrue("非法动作条件必须整体拒绝", failure != null)
                assertFalse("错误不得回显条件文本", failure?.message?.contains("secret") == true)
                assertEquals(before, graph.workspace.value!!)
            }
            assertTrue(graph.workspace.filterNotNull().first().automations.any { it.id == automation.id && it.name == automation.name })
        } finally {
            graph.delete(automation.id)
        }
    }
    @Test fun v1PrivateAndExchangeDataMigrateWithoutDroppingGuards() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val directory = File(context.cacheDir, "v1-migration-${System.nanoTime()}").apply { mkdirs() }
        val isolated = object : ContextWrapper(context) { override fun getFilesDir(): File = directory }
        val legacy = Automation(name = "迁移测试-${System.nanoTime()}", trigger = Trigger.Manual, actions = listOf(Action.Wait()))
        try {
            StateStore(isolated).write(StoredState(workspace = Workspace(schemaVersion = 1, automations = listOf(legacy))))
            val loaded = StateStore(isolated).load()
            assertEquals(2, loaded.workspace.schemaVersion)
            assertEquals(legacy, loaded.workspace.automations.single())

            val legacyOperators = setOf(ActionGuardOperator.EQUALS, ActionGuardOperator.NOT_EQUALS,
                ActionGuardOperator.MATCHES, ActionGuardOperator.NOT_MATCHES)
            val guarded = legacy.copy(actions = ActionGuardOperator.entries.map { operator ->
                Action.Wait(guard = ActionGuard(predicates = listOf(ActionGuardPredicate(operator, "  ", "  ")), connectors = emptyList()))
            })
            val legacyGuards = guarded.actions.mapNotNull { it.guard }.filter { it.predicates.single().operator in legacyOperators }
            StateStore(isolated).write(StoredState(workspace = Workspace(automations = listOf(guarded))))
            assertEquals(guarded, StateStore(isolated).load().workspace.automations.single())
            for (schema in listOf(1, 2)) {
                val canonical = Json.encodeToString(StoredState(workspace = Workspace(schemaVersion = schema, automations = listOf(guarded))))
                var old = canonical
                legacyGuards.forEach { guard ->
                    val oldGuard = Json.encodeToString(guard.predicates.single()).removeSuffix("}") + ",\"version\":1}"
                    old = old.replace(Json.encodeToString(guard), oldGuard)
                }
                val stateFile = File(directory, "workspace.json")
                stateFile.writeText(old)
                val migrated = StateStore(isolated).load()
                assertEquals(2, migrated.workspace.schemaVersion)
                assertEquals(guarded.actions, migrated.workspace.automations.single().actions)
                assertTrue(migrated.workspace.automations.single().actions.all { it.guard!!.version == 2 })
                StateStore(isolated).write(migrated)
                assertFalse(stateFile.readText().contains("\"version\":1"))
                val legacyExchange = Json.encodeToString(Workspace(schemaVersion = schema, automations = listOf(guarded))).let { exchange ->
                    var source = exchange
                    legacyGuards.forEach { guard ->
                        val oldGuard = Json.encodeToString(guard.predicates.single()).removeSuffix("}") + ",\"version\":1}"
                        source = source.replace(Json.encodeToString(guard), oldGuard)
                    }
                    source
                }
                graph.importJson(legacyExchange)
                val importedOld = graph.workspace.value!!.automations.single { it.name == guarded.name && it.id != guarded.id }
                assertEquals(guarded.actions, importedOld.actions)
                assertTrue(importedOld.actions.all { it.guard!!.version == 2 })
                assertFalse(graph.exportJson().contains("\"version\":1"))
                graph.delete(importedOld.id)
            }
            graph.save(guarded, null)
            val exported = Json.decodeFromString<Workspace>(graph.exportJson())
            assertEquals(guarded.actions, exported.automations.single { it.id == guarded.id }.actions)
            graph.importJson(Json.encodeToString(exported.copy(automations = listOf(guarded))))
            val imported = graph.workspace.filterNotNull().first { workspace ->
                workspace.automations.any { it.name == guarded.name && it.id != guarded.id }
            }.automations.first { it.name == guarded.name && it.id != guarded.id }
            try {
                assertEquals(2, graph.workspace.value?.schemaVersion)
                assertEquals(guarded.actions, imported.actions)
            } finally {
                graph.delete(imported.id)
            }
            graph.importJson(Json.encodeToString(Workspace(schemaVersion = 1, automations = listOf(legacy))))
            val importedLegacy = graph.workspace.filterNotNull().first { workspace ->
                workspace.automations.any { it.name == legacy.name && it.id != legacy.id }
            }.automations.single { it.name == legacy.name && it.id != legacy.id }
            assertEquals(legacy.actions, importedLegacy.actions)
        } finally {
            graph.workspace.value?.automations?.filter { it.name == legacy.name }?.forEach { graph.delete(it.id) }
            directory.deleteRecursively()
        }
    }
    @Test fun saveRequiresUnchangedBaselineAndCannotReviveDeletedAutomation() = runBlocking {
        val initial = Automation(name = "仪器测试：并发保存", trigger = Trigger.Manual)
        graph.save(initial, null)
        try {
            val baseline = graph.workspace.value!!.automations.single { it.id == initial.id }
            graph.save(baseline.copy(name = "较新配置"), baseline)
            val newer = graph.workspace.value!!.automations.single { it.id == initial.id }
            var rejected = false
            try {
                graph.save(baseline.copy(description = "陈旧编辑"), baseline)
            } catch (_: IllegalArgumentException) {
                rejected = true
            }
            assertTrue("较旧编辑不得覆盖较新保存", rejected)
            assertEquals(newer, graph.workspace.value!!.automations.single { it.id == initial.id })
            graph.delete(initial.id)
            rejected = false
            try {
                graph.save(newer.copy(name = "不得复活"), newer)
            } catch (_: IllegalArgumentException) {
                rejected = true
            }
            assertTrue("已删除配置不得被旧草稿复活", rejected)
            assertFalse(graph.workspace.value!!.automations.any { it.id == initial.id })
        } finally {
            if (graph.workspace.value?.automations?.any { it.id == initial.id } == true) graph.delete(initial.id)
        }
    }

    @Test fun emptyOrIncompleteStateEnvelopeIsRejectedWithoutRewrite() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val directory = File(context.cacheDir, "invalid-state-${System.nanoTime()}").apply { mkdirs() }
        val isolated = object : ContextWrapper(context) {
            override fun getFilesDir(): File = directory
        }
        val file = File(directory, "workspace.json")
        try {
            for (source in listOf("{}", """{"workspace":{}}""")) {
                file.writeText(source)
                var rejected = false
                try {
                    StateStore(isolated).load()
                } catch (_: Exception) {
                    rejected = true
                }
                assertTrue("缺少必需 schema 字段的文档必须拒绝", rejected)
                assertEquals(source, file.readText())
            }
        } finally {
            directory.deleteRecursively()
        }
    }
    @Test fun oversizedStoredStringIsRejectedBeforeAtomicCommit() = runBlocking {
        val before = withTimeout(15_000) { graph.workspace.filterNotNull().first() }
        val invalid = Automation(
            name = "仪器测试：持久化长度上限",
            trigger = Trigger.Manual,
            actions = listOf(Action.HttpRequest(url = "https://example.com/" + "x".repeat(400_000))),
        )
        var rejected = false
        try {
            graph.save(invalid, null)
        } catch (_: IllegalArgumentException) {
            rejected = true
        }
        assertTrue("不能成功保存无法通过本机加载边界的配置", rejected)
        assertEquals(before.automations, graph.workspace.value?.automations)
        assertTrue("拒绝写入时应说明原数据已保留", graph.error.value?.contains("之前的数据已保留") == true)
    }
    @Test fun oversizedCombinedConfigsAreRejectedBeforeCommit() = runBlocking {
        val before = withTimeout(15_000) { graph.workspace.filterNotNull().first() }
        val invalid = Automation(
            name = "仪器测试：备份聚合上限",
            trigger = Trigger.Manual,
            actions = List(17) { Action.SetVariable("value", "x".repeat(65_536)) },
        )
        var rejected = false
        try {
            graph.save(invalid, null)
        } catch (_: IllegalArgumentException) {
            rejected = true
        }
        assertTrue("配置集合超过完整导入导出边界时必须在提交前拒绝", rejected)
        assertEquals(before.automations, graph.workspace.value?.automations)
        assertTrue(graph.error.value?.contains("未保存") == true)
    }
}
