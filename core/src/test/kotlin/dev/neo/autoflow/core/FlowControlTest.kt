package dev.neo.autoflow.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class FlowControlTest {
    private fun errors(vararg actions: Action) = Automation(actions = actions.toList()).validationErrors()
    private val builtins = mapOf("time" to "12:00")

    @Test fun `loop validates counts list size text variable body version and tree limits`() {
        listOf(1, 100).forEach { assertTrue(errors(Action.Loop(count = it)).isEmpty()) }
        listOf(0, 101, Int.MAX_VALUE).forEach { assertTrue(errors(Action.Loop(count = it)).isNotEmpty()) }
        listOf("", " \n\t", (1..101).joinToString("\n")).forEach {
            assertTrue(errors(Action.Loop(mode = LoopMode.LIST, items = it)).isNotEmpty())
        }
        assertTrue(errors(Action.Loop(mode = LoopMode.LIST, items = (1..100).joinToString("\n"))).isEmpty())
        assertTrue(errors(Action.Loop(items = "x".repeat(65537))).isNotEmpty())
        listOf("task", "time", "date", "9name", "a.b", "a".repeat(65)).forEach {
            assertTrue(errors(Action.Loop(variable = it)).isNotEmpty(), it)
        }
        listOf("", "_item1", "a".repeat(64)).forEach { assertTrue(errors(Action.Loop(variable = it)).isEmpty()) }
        assertTrue(errors(Action.Loop(body = emptyList())).isNotEmpty())
        assertTrue(errors(Action.Loop(version = 2)).isNotEmpty())
        assertTrue(errors(Action.Loop(body = List(200) { Action.Notify() })).isNotEmpty())
        var nested: Action = Action.Notify()
        repeat(8) { nested = Action.Loop(body = listOf(nested)) }
        assertTrue(errors(nested).isEmpty())
        assertTrue(errors(Action.Branch(ifTrue = listOf(nested))).isNotEmpty())
    }

    @Test fun `wait validates interval timeout battery version and shared wait budget`() {
        listOf(1L, 60L).forEach { assertTrue(errors(Action.WaitUntil(intervalSeconds = it)).isEmpty()) }
        listOf(0L, 61L, Long.MAX_VALUE).forEach { assertTrue(errors(Action.WaitUntil(intervalSeconds = it)).isNotEmpty()) }
        listOf(1L, 300L).forEach { assertTrue(errors(Action.WaitUntil(timeoutSeconds = it)).isEmpty()) }
        listOf(0L, 301L, Long.MAX_VALUE).forEach { assertTrue(errors(Action.WaitUntil(timeoutSeconds = it)).isNotEmpty()) }
        listOf(0, 100).forEach { assertTrue(errors(Action.WaitUntil(minimumBattery = it)).isEmpty()) }
        listOf(-1, 101).forEach { assertTrue(errors(Action.WaitUntil(minimumBattery = it)).isNotEmpty()) }
        assertTrue(errors(Action.WaitUntil(version = 2)).isNotEmpty())
        assertTrue(errors(Action.Wait(120), Action.WaitUntil(timeoutSeconds = 300)).isEmpty())
        assertTrue(errors(Action.Wait(121), Action.WaitUntil(timeoutSeconds = 300)).isNotEmpty())
        assertTrue(errors(Action.Branch(ifTrue = listOf(Action.WaitUntil(timeoutSeconds = 300)), ifFalse = listOf(Action.Wait(121)))).isNotEmpty())
    }

    @Test fun `break requires enclosing loop including inside branches`() {
        val stop = Action.Stop(StopScope.LOOP)
        assertEquals(listOf("结束本次循环只能放在循环内"), errors(stop))
        assertTrue(errors(Action.Branch(ifTrue = listOf(stop))).isNotEmpty())
        assertTrue(errors(Action.Loop(body = listOf(Action.Branch(ifTrue = listOf(stop))))).isEmpty())
        assertTrue(errors(Action.Stop(version = 2)).isNotEmpty())
        assertTrue(errors(Action.Stop()).isEmpty())
    }

    @Test fun `count loop assigns round numbers executes body in order and extends paths`() = runTest {
        val delivered = mutableListOf<String>()
        val report = WorkflowEngine().execute(Automation(actions = listOf(
            Action.Loop(count = 3, variable = "round", body = listOf(Action.Notify("a", "\${round}"), Action.Notify("b", "\${round}"))),
            Action.Notify("last", "\${round}"),
        )), emptyMap(), { action -> (action as Action.Notify).let { delivered += "${it.title}:${it.body}" }; "" })
        assertEquals(listOf("a:1", "b:1", "a:2", "b:2", "a:3", "b:3", "last:3"), delivered)
        assertEquals(listOf("1", "1.1.1", "1.1.2", "1.2.1", "1.2.2", "1.3.1", "1.3.2", "2"), report.steps.map { it.path })
        assertTrue(report.succeeded)
    }

    @Test fun `list loop preserves each nonempty item and never logs variable values`() = runTest {
        val delivered = mutableListOf<String>()
        val report = WorkflowEngine().execute(Automation(actions = listOf(Action.Loop(
            mode = LoopMode.LIST, items = " secret-one \n\n \t\nsecret-two", variable = "item",
            body = listOf(Action.SetVariable("copy", "\${item}"), Action.Notify("item", "\${copy}")),
        ))), emptyMap(), { delivered += (it as Action.Notify).body; "" })
        assertEquals(listOf(" secret-one ", "secret-two"), delivered)
        assertTrue(report.succeeded)
        assertFalse(Json.encodeToString(report.steps).contains("secret-"))
    }

    @Test fun `break inside nested loop leaves nearest loop and continues outer body`() = runTest {
        val delivered = mutableListOf<String>()
        val report = WorkflowEngine().execute(Automation(actions = listOf(Action.Loop(count = 2, variable = "outer", body = listOf(
            Action.Loop(count = 3, body = listOf(Action.Branch("outer", "\${outer}", listOf(Action.Stop(StopScope.LOOP))), Action.Notify("unreachable"))),
            Action.Notify("outer", "\${outer}"),
        )), Action.Notify("after"))), builtins, { delivered += (it as Action.Notify).title; "" })
        assertEquals(listOf("outer", "outer", "after"), delivered)
        assertEquals(2, report.steps.count { it.message == "已结束本次循环" })
        assertTrue(report.succeeded)
    }

    @Test fun `stop inside branch succeeds without executing remaining loop or outer actions`() = runTest {
        val delivered = mutableListOf<Action>()
        val report = WorkflowEngine().execute(Automation(actions = listOf(Action.Loop(count = 3, body = listOf(
            Action.Branch("mode", "ready", listOf(Action.Stop())), Action.Notify("unreachable"),
        )), Action.Notify("also unreachable"))), mapOf("mode" to "ready"), { delivered += it; "" })
        assertTrue(report.succeeded)
        assertTrue(delivered.isEmpty())
        assertEquals("已停止", report.message)
        assertEquals("已停止", report.steps.last().message)
        assertEquals("1.1.1.1", report.steps.last().path)
    }

    @Test fun `step budget writes explicit final failure before further side effects`() = runTest {
        var calls = 0
        val published = mutableListOf<StepLog>()
        val report = WorkflowEngine().execute(Automation(actions = listOf(Action.Loop(count = 100, body = listOf(Action.Notify(), Action.Notify())))),
            builtins, { calls++; "" }, onStep = { published += it })
        assertFalse(report.succeeded)
        assertEquals(200, report.steps.size)
        assertEquals(report.steps, published)
        assertEquals(198, calls)
        assertFalse(report.steps.last().success)
        assertTrue(report.steps.last().message.contains("200 步上限"))
    }

    @Test fun `wait checks immediately and records zero elapsed time`() = runTest {
        var checks = 0
        val report = WorkflowEngine { testScheduler.currentTime }.execute(Automation(actions = listOf(Action.WaitUntil())), emptyMap(),
            { error("wait must not reach driver") }, conditionReader = { condition, threshold ->
                assertEquals(DeviceCondition.CHARGING, condition); assertEquals(50, threshold); checks++; true
            })
        assertEquals(1, checks)
        assertEquals(0L, testScheduler.currentTime)
        assertTrue(report.succeeded)
        assertEquals("条件已成立，已等待 0 秒", report.steps.single().message)
    }

    @Test fun `wait succeeds on second check and then executes next action`() = runTest {
        var checks = 0
        var delivered = 0
        val report = WorkflowEngine { testScheduler.currentTime }.execute(Automation(actions = listOf(Action.WaitUntil(intervalSeconds = 5), Action.Notify())),
            builtins, { delivered++; "" }, conditionReader = { _, _ -> ++checks == 2 })
        assertEquals(2, checks)
        assertEquals(5_000L, testScheduler.currentTime)
        assertEquals(1, delivered)
        assertTrue(report.succeeded)
        assertEquals("条件已成立，已等待 5 秒", report.steps.first().message)
    }

    @Test fun `wait timeout fails and ends run without overshooting nonmultiple deadline`() = runTest {
        var delivered = 0
        val report = WorkflowEngine { testScheduler.currentTime }.execute(Automation(actions = listOf(Action.WaitUntil(intervalSeconds = 5, timeoutSeconds = 7), Action.Notify())),
            emptyMap(), { delivered++; "" }, conditionReader = { _, _ -> false })
        assertEquals(7_000L, testScheduler.currentTime)
        assertEquals(0, delivered)
        assertFalse(report.succeeded)
        assertEquals("等待 7 秒后超时，结束流程", report.steps.single().message)
    }
    @Test fun `wait timeout continue records outcome and proceeds`() = runTest {
        var delivered = 0
        val report = WorkflowEngine { testScheduler.currentTime }.execute(Automation(actions = listOf(Action.WaitUntil(timeoutSeconds = 1, onTimeout = TimeoutBehavior.CONTINUE), Action.Notify())),
            builtins, { delivered++; "" }, conditionReader = { _, _ -> false })
        assertEquals(1, delivered)
        assertTrue(report.succeeded)
        assertEquals("等待 1 秒后超时，继续下一步", report.steps.first().message)
    }

    @Test fun `unreadable condition fails rather than appearing disconnected`() = runTest {
        val report = WorkflowEngine().execute(Automation(actions = listOf(Action.WaitUntil(condition = DeviceCondition.NOT_CHARGING))), emptyMap(),
            { "" }, conditionReader = { _, _ -> error("无法读取电池状态") })
        assertFalse(report.succeeded)
        assertEquals("无法读取电池状态", report.steps.single().message)
    }

    @Test fun `cancellation during loop propagates without success or failure for pending step`() = runTest {
        val steps = mutableListOf<StepLog>()
        var calls = 0
        val job = launch {
            assertFailsWith<CancellationException> {
                WorkflowEngine().execute(Automation(actions = listOf(Action.Loop(count = 100, body = listOf(Action.Notify())))), builtins,
                    { calls++; delay(1000); "" }, onStep = { steps += it })
            }
        }
        runCurrent()
        job.cancelAndJoin()
        assertEquals(1, calls)
        assertEquals(listOf("1"), steps.map { it.path })
        assertTrue(steps.all { it.success })
    }

    @Test fun `cancellation during wait stops checks promptly and remains cancellation`() = runTest {
        val steps = mutableListOf<StepLog>()
        var checks = 0
        val job = launch {
            assertFailsWith<CancellationException> {
                WorkflowEngine { testScheduler.currentTime }.execute(Automation(actions = listOf(Action.WaitUntil())), emptyMap(), { "" },
                    onStep = { steps += it }, conditionReader = { _, _ -> checks++; false })
            }
        }
        runCurrent()
        job.cancelAndJoin()
        assertEquals(1, checks)
        assertTrue(steps.isEmpty())
        assertEquals(0L, testScheduler.currentTime)
    }

    @Test fun `flow actions roundtrip legacy JSON canonical envelope and v3 graph`() {
        val guard = ActionGuard(predicates = listOf(ActionGuardPredicate(ActionGuardOperator.EQUALS, "a", "a")), connectors = emptyList())
        val workspace = Workspace(automations = listOf(Automation(id = "flow-roundtrip", trigger = Trigger.Manual, actions = listOf(
            Action.Loop(mode = LoopMode.LIST, items = "one\ntwo", variable = "item", body = listOf(
                Action.Branch("item", "two", listOf(Action.Stop(StopScope.LOOP))), Action.WaitUntil(condition = DeviceCondition.BATTERY_AT_LEAST, minimumBattery = 35, intervalSeconds = 3, timeoutSeconds = 25, onTimeout = TimeoutBehavior.CONTINUE, guard = guard),
                Action.Loop(count = 2, body = listOf(Action.Notify("item", "\${item}"))),
            ), guard = guard), Action.Stop(guard = guard),
        ))))
        val json = Json { encodeDefaults = true }
        assertEquals(workspace, json.decodeFromString<Workspace>(json.encodeToString(workspace)))
        assertEquals(workspace, decodeCanonicalWorkspaceExchange(encodeCanonicalWorkspaceExchange(workspace, CanonicalWorkspaceExportMode.INCLUDE_SECRETS)).workspace)
        val v3 = workspace.toCanonicalV3()
        assertEquals(workspace, decodeCanonicalWorkspaceV3Graph(json.encodeToString(v3)).toWorkspaceV2())
        assertEquals(workspace.automations, decodeCanonicalWorkspaceV3(encodeCanonicalWorkspaceV3(workspace, CanonicalV3ExportMode.INCLUDE_SECRETS)).graph.toWorkspaceV2().automations)
        val source = json.encodeToString(workspace)
        listOf(source.replace("\"version\":1", "\"version\":2"), source.replace("Loop\"", "UnknownFlow\""), source.replace("\"count\":2", "\"count\":0"), source.replace("\"count\":2", "\"unknown\":true,\"count\":2")).forEach {
            assertFailsWith<IllegalArgumentException> { decodeCanonicalWorkspaceExchange(it) }
        }
    }

    @Test fun `old saved snapshot retains exact actions and evidence after loading`() {
        val source = requireNotNull(javaClass.getResource("/canonical-fixtures/v2/golden/all-actions-nested-branches.json")).readText()
        val json = Json { encodeDefaults = true }
        val restored = decodeCanonicalWorkspaceExchange(source).workspace
        assertEquals(source, json.encodeToString(restored))
    }
}
