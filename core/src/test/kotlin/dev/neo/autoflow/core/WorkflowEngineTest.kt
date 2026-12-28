package dev.neo.autoflow.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class WorkflowEngineTest {
    @Test fun `literal guards compare exact text and continue after a skip`() = runTest {
        val delivered = mutableListOf<Action>()
        val automation = Automation(actions = listOf(
            Action.Wait(guard = ActionGuard(predicates = listOf(ActionGuardPredicate(ActionGuardOperator.EQUALS, "", "")), connectors = emptyList())),
            Action.Wait(guard = ActionGuard(predicates = listOf(ActionGuardPredicate(ActionGuardOperator.EQUALS, " A", " A")), connectors = emptyList())),
            Action.Wait(guard = ActionGuard(predicates = listOf(ActionGuardPredicate(ActionGuardOperator.EQUALS, "é", "é")), connectors = emptyList())),
            Action.Wait(guard = ActionGuard(predicates = listOf(ActionGuardPredicate(ActionGuardOperator.EQUALS, "Case", "case")), connectors = emptyList())),
            Action.Notify("later", "continues"),
        ))
        val report = WorkflowEngine().execute(automation, emptyMap(), { delivered += it; "" })
        assertTrue(report.succeeded)
        assertEquals(listOf(Action.Wait(guard = automation.actions[0].guard), Action.Wait(guard = automation.actions[1].guard), Action.Wait(guard = automation.actions[2].guard), Action.Notify("later", "continues")), delivered)
        assertEquals(listOf(false, false, false, true, false), report.steps.map { it.skipped })
        assertEquals(listOf(true, true, true, false, true), report.steps.map { it.success })
        assertTrue(report.steps.none { it.message.contains("Case") || it.message.contains("case") })
    }

    @Test fun `not equals is the exact literal complement and continues after skips`() = runTest {
        listOf(
            "" to "", "" to " ", " A" to "A", "Case" to "case", "é" to "e\u0301",
            "😀" to "😀", "*+" to "*+", "\${task}" to "literal task", "%task" to "literal task",
        ).forEach { (left, right) ->
            val guarded = Action.Wait(guard = ActionGuard(predicates = listOf(ActionGuardPredicate(ActionGuardOperator.NOT_EQUALS, left, right)), connectors = emptyList()))
            val later = Action.Notify("later", "continues")
            val delivered = mutableListOf<Action>()
            val report = WorkflowEngine().execute(
                Automation(actions = listOf(guarded, later)), mapOf("task" to "literal task"),
                { delivered += it; "" },
            )
            assertTrue(report.succeeded)
            assertEquals(if (left != right) listOf(guarded, later) else listOf(later), delivered)
            assertEquals(listOf(left == right, false), report.steps.map { it.skipped })
            assertEquals(listOf(left != right, true), report.steps.map { it.success })
            assertTrue(report.steps.all { it.message in setOf("已完成", "条件不匹配，已跳过") })
        }
    }

    @Test fun `false not equals guards skip every action before resolution or mutation`() = runTest {
        val secret = "literal-secret-\${missing}-%missing"
        val guard = ActionGuard(predicates = listOf(ActionGuardPredicate(ActionGuardOperator.NOT_EQUALS, secret, secret)), connectors = emptyList())
        val later = Action.Notify("later", "unchanged")
        val actions = listOf(
            Action.Notify("\${missing}", "\${missing}", guard),
            Action.Wait(guard = guard), Action.Vibrate(guard = guard),
            Action.HttpRequest("https://example.com/\${missing}", guard = guard),
            Action.SetVariable("mode", "changed", guard),
            Action.Branch("missing", ifTrue = listOf(Action.Notify()), guard = guard),
            Action.Notify("later", "\${mode}"),
        )
        val delivered = mutableListOf<Action>()
        val report = WorkflowEngine().execute(Automation(actions = actions), mapOf("mode" to "unchanged"), { delivered += it; "" })
        assertTrue(report.succeeded)
        assertEquals<List<Action>>(listOf(later), delivered)
        assertEquals((1..7).map(Int::toString), report.steps.map { it.path })
        assertEquals(List(6) { true } + false, report.steps.map { it.skipped })
        assertTrue(report.steps.none { secret in it.message || "missing" in it.message })
    }

    @Test fun `unsupported guard versions reject the whole automation before dispatch`() = runTest {
        ActionGuardOperator.entries.forEach { operator ->
            val actions = listOf(Action.Notify(), Action.Branch(ifTrue = listOf(
                Action.Wait(guard = ActionGuard(version = 3, predicates = listOf(ActionGuardPredicate(operator, "secret-left", "secret-right")), connectors = emptyList())),
            )))
            val delivered = mutableListOf<Action>()
            val failure = assertFailsWith<IllegalArgumentException> {
                WorkflowEngine().execute(Automation(actions = actions), emptyMap(), { delivered += it; "" })
            }
            assertTrue(delivered.isEmpty())
            assertTrue(failure.message?.contains("secret") == false)
        }
    }

    @Test fun `literal guards do not expand variables or leak operands`() = runTest {
        val left = "\${task}"
        val right = "literal task"
        val delivered = mutableListOf<Action>()
        val report = WorkflowEngine().execute(
            Automation(name = "literal task", actions = listOf(
                Action.Wait(guard = ActionGuard(predicates = listOf(ActionGuardPredicate(ActionGuardOperator.EQUALS, left, right)), connectors = emptyList())),
                Action.Notify("later", "continues"),
            )),
            mapOf("task" to right),
            { delivered += it; "" },
        )
        assertTrue(report.succeeded)
        assertEquals<List<Action>>(listOf(Action.Notify("later", "continues")), delivered)
        assertTrue(report.steps.first().skipped)
        assertFalse(report.steps.first().success)
        assertTrue(report.steps.all { left !in it.message && right !in it.message })
    }

    @Test fun `matching guard preserves driver failure and cancellation semantics`() = runTest {
        listOf(
            ActionGuard(predicates = listOf(ActionGuardPredicate(ActionGuardOperator.EQUALS, "same", "same")), connectors = emptyList()),
            ActionGuard(predicates = listOf(ActionGuardPredicate(ActionGuardOperator.NOT_EQUALS, "left", "right")), connectors = emptyList()),
            ActionGuard(predicates = listOf(ActionGuardPredicate(ActionGuardOperator.MATCHES, "same", "s*")), connectors = emptyList()),
            ActionGuard(predicates = listOf(ActionGuardPredicate(ActionGuardOperator.NOT_MATCHES, "left", "right")), connectors = emptyList()),
        ).forEach { guard ->
            val automation = Automation(actions = listOf(Action.Wait(guard = guard)))
            val failure = WorkflowEngine().execute(
                automation, emptyMap(), driver = { throw SecurityException("permission denied") },
            )
            assertFalse(failure.succeeded)
            assertFalse(failure.steps.single().success)
            assertFalse(failure.steps.single().skipped)
            assertFailsWith<CancellationException> {
                WorkflowEngine().execute(automation, emptyMap(), driver = { throw CancellationException("用户取消") })
            }
        }
    }

    @Test fun `unknown guard forms and invalid step combinations are rejected`() {
        listOf(
            """{"version":1,"operator":"contains","left":"x","right":"y"}""",
            """{"version":1,"operator":"eq","right":"y"}""",
            """{"version":1,"operator":"neq","left":"x"}""",
            """{"version":1,"operator":"neq","right":"y"}""",
            """{"version":1,"left":"x","right":"y"}""",
            """{"operator":"neq","left":"x","right":"y"}""",
            """{"version":1,"operator":"neq","left":null,"right":"y"}""",
            """{"version":1,"operator":"neq","left":"x","right":"y","unknown":true}""",
            """{"version":1,"operator":"matches_regex","left":"x","right":"y"}""",
            """{"version":1,"operator":"matches","right":"y"}""",
            """{"version":1,"operator":"not_matches","left":"x"}""",
        ).forEach { source -> assertFailsWith<Exception> { Json.decodeFromString<ActionGuard>(source) } }
        assertFailsWith<Exception> { Json.decodeFromString<StepLog>("""{"path":"1","label":"x","success":true,"skipped":true}""") }
    }
    @Test fun `guard roundtrip preserves literals while legacy defaults stay compact`() {
        val json = Json { encodeDefaults = true }
        val workspace = Workspace(automations = listOf(Automation(actions = ActionGuardOperator.entries.map { operator ->
            Action.Wait(guard = ActionGuard(predicates = listOf(ActionGuardPredicate(operator, "  ", "\${task} %task é\u0301")), connectors = emptyList()))
        })))
        val encoded = json.encodeToString(workspace)
        assertEquals(workspace, json.decodeFromString<Workspace>(encoded))
        val legacy = Workspace(schemaVersion = 1, automations = listOf(Automation(actions = listOf(Action.Wait()))), runs = listOf(
            RunRecord(automationId = "legacy", automationName = "旧流程", steps = listOf(StepLog("1", "等待", true))),
        ))
        val oldJson = json.encodeToString(legacy)
        assertTrue("\"guard\"" !in oldJson)
        assertTrue("\"skipped\":false" !in oldJson)
        val migrated = json.decodeFromString<Workspace>(oldJson).migrateToCurrentVersion()
        assertEquals(2, migrated.schemaVersion)
        assertEquals(legacy.automations, migrated.automations)
        assertEquals(legacy.runs, migrated.runs)
    }
    @Test fun `variables and nested branches resolve before device actions`() = runTest {
        val delivered = mutableListOf<Action>()
        val automation = Automation(actions = listOf(
            Action.SetVariable("mode", "focus"),
            Action.Branch("mode", "focus", listOf(Action.Notify("\${task}", "\${mode}")), listOf(Action.Vibrate())),
        ))
        val report = WorkflowEngine().execute(automation, mapOf("task" to "深度工作"), { delivered += it; "" })
        assertTrue(report.succeeded)
        assertEquals<List<Action>>(listOf(Action.Notify("深度工作", "focus")), delivered)
        assertEquals(listOf("1", "2", "2.1"), report.steps.map { it.path })
    }

    @Test fun `network response can be used by later conditions without leaking to log`() = runTest {
        val requests = mutableListOf<Action>()
        val automation = Automation(actions = listOf(
            Action.HttpRequest("https://example.com/status", saveAs = "status"),
            Action.Branch("status", "ready", listOf(Action.Notify("服务状态", "\${status}"))),
        ))
        val report = WorkflowEngine().execute(automation, emptyMap(), { requests += it; "ready" })
        assertTrue(report.succeeded)
        assertEquals(Action.Notify("服务状态", "ready"), requests.last())
        assertTrue(report.steps.none { "ready" in it.message })
    }

    @Test fun `failed action stops later side effects and records failure`() = runTest {
        val delivered = mutableListOf<Action>()
        val automation = Automation(actions = listOf(Action.Vibrate(), Action.Notify()))
        val report = WorkflowEngine().execute(automation, emptyMap(), { delivered += it; throw IllegalStateException("设备不可用") })
        assertFalse(report.succeeded)
        assertEquals<List<Action>>(listOf(Action.Vibrate()), delivered)
        assertEquals("设备不可用", report.steps.single().message)
        assertFalse(report.steps.single().success)
    }

    @Test fun `undefined variable fails visibly instead of becoming empty text`() = runTest {
        val delivered = mutableListOf<Action>()
        val report = WorkflowEngine().execute(Automation(actions = listOf(Action.Notify("测试", "\${missing}"))), emptyMap(), { delivered += it; "" })
        assertFalse(report.succeeded)
        assertTrue(report.steps.single().message.contains("missing"))
        assertTrue(delivered.isEmpty())
    }

    @Test fun `cancellation is propagated and not reported as ordinary failure`() = runTest {
        assertFailsWith<CancellationException> {
            WorkflowEngine().execute(Automation(actions = listOf(Action.Wait(1))), emptyMap(), { throw CancellationException("用户取消") })
        }
    }

    @Test fun `false branch never runs its true actions`() = runTest {
        val delivered = mutableListOf<Action>()
        val automation = Automation(actions = listOf(Action.Branch("mode", "focus", listOf(Action.Vibrate()), listOf(Action.Notify("休息", "放松一下")))))
        val report = WorkflowEngine().execute(automation, mapOf("mode" to "rest"), { delivered += it; "" })
        assertTrue(report.succeeded)
        assertEquals<List<Action>>(listOf(Action.Notify("休息", "放松一下")), delivered)
    }

    @Test fun `backups roundtrip every trigger and nested action`() {
        val workspace = Workspace(automations = listOf(
            Automation(trigger = Trigger.DeviceEvent(EventKind.CHARGING_CONNECTED), actions = listOf(
                Action.SetVariable(), Action.Branch(ifTrue = listOf(Action.HttpRequest("https://example.com")), ifFalse = listOf(Action.Wait(), Action.Vibrate(), Action.Notify())),
            )),
            Automation(trigger = Trigger.Once(1)),
            Automation(trigger = Trigger.Manual),
            Automation(trigger = Trigger.Interval()),
        ))
        val json = Json { encodeDefaults = true }
        assertEquals(workspace, json.decodeFromString<Workspace>(json.encodeToString(workspace)))
    }
}
