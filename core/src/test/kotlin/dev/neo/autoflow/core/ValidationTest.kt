package dev.neo.autoflow.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class ValidationTest {
    @Test fun `screen setting defaults on for old workspaces and persists off`() {
        assertTrue(Json.decodeFromString<Workspace>("""{"schemaVersion":2}""").keepScreenOn)
        val workspace = Workspace(keepScreenOn = false)
        assertEquals(workspace, Json.decodeFromString<Workspace>(Json.encodeToString(workspace)))
    }

    @Test fun `network actions reject plaintext and embedded credentials`() {
        listOf("http://example.com", "file:///etc/passwd", "https://user:secret@example.com", "https://").forEach { url ->
            assertTrue(Automation(actions = listOf(Action.HttpRequest(url))).validationErrors().isNotEmpty(), url)
        }
        assertTrue(Automation(actions = listOf(Action.HttpRequest("https://example.com/\${date}"))).validationErrors().isEmpty())
    }

    @Test fun `import validates all workflows and rejects duplicate identity`() {
        val automation = Automation()
        assertFailsWith<IllegalArgumentException> { Workspace(automations = listOf(automation, automation)).validate() }
        assertFailsWith<IllegalArgumentException> { Workspace(schemaVersion = 3).validate() }
        assertFailsWith<IllegalArgumentException> { Workspace(automations = listOf(Automation(name = ""))).validate() }
    }

    @Test fun `guard operands preserve empty values and reject unsupported shapes`() {
        ActionGuardOperator.entries.forEach { operator ->
            val empty = ActionGuard(predicates = listOf(ActionGuardPredicate(operator, "", "")), connectors = emptyList())
            assertTrue(Automation(actions = listOf(Action.Wait(guard = empty))).validationErrors().isEmpty())
            val unsupported = empty.copy(version = 3)
            assertTrue(Automation(actions = listOf(Action.Branch(guard = unsupported))).validationErrors().isNotEmpty())
            listOf(empty.copy(predicates = listOf(empty.predicates.single().copy(left = "x".repeat(65_537)))), empty.copy(predicates = listOf(empty.predicates.single().copy(right = "x".repeat(65_537))))).forEach { tooLong ->
                assertTrue(Automation(actions = listOf(Action.Wait(guard = tooLong))).validationErrors().isNotEmpty())
            }
        }
        assertFailsWith<IllegalArgumentException> { StepLog("1", "等待", true, skipped = true) }
    }

    @Test fun `composite guard validates predicate and connector bounds`() {
        val predicate = ActionGuardPredicate(ActionGuardOperator.EQUALS, "", "")
        assertEquals(null, ActionGuard(predicates = emptyList(), connectors = emptyList()).validationError())
        assertEquals(null, ActionGuard(predicates = List(500) { predicate }, connectors = List(499) { ActionGuardConnector.AND }).validationError())
        listOf(
            ActionGuard(predicates = List(501) { predicate }, connectors = List(500) { ActionGuardConnector.AND }),
            ActionGuard(predicates = listOf(predicate, predicate), connectors = emptyList()),
            ActionGuard(predicates = emptyList(), connectors = listOf(ActionGuardConnector.OR)),
            ActionGuard(predicates = listOf(predicate), connectors = listOf(ActionGuardConnector.XOR)),
        ).forEach { assertTrue(it.validationError() != null) }
    }

    @Test fun `regex mode prefixes are rejected only for glob operators without leaking operands`() {
        for (operator in listOf(ActionGuardOperator.MATCHES, ActionGuardOperator.NOT_MATCHES)) {
            for (pattern in listOf("~R", "!~R", "~Rsecret-pattern", "!~Rsecret-pattern")) {
                val guard = ActionGuard(predicates = listOf(ActionGuardPredicate(operator, "secret-target", pattern)), connectors = emptyList())
                assertEquals("动作条件暂不支持正则表达式模式", guard.validationError())
                assertFailsWith<IllegalArgumentException> {
                    Workspace(automations = listOf(Automation(actions = listOf(Action.Wait(guard = guard))))).validate()
                }
            }
            for (pattern in listOf("", "/~R", "!!~R", "!/~R")) {
                assertEquals(null, ActionGuard(predicates = listOf(ActionGuardPredicate(operator, "", pattern)), connectors = emptyList()).validationError())
            }
        }
        for (operator in listOf(ActionGuardOperator.EQUALS, ActionGuardOperator.NOT_EQUALS)) {
            assertEquals(null, ActionGuard(predicates = listOf(ActionGuardPredicate(operator, "~R", "!~R")), connectors = emptyList()).validationError())
        }
    }

    @Test fun `workspace v1 migration preserves actions and run evidence`() {
        val old = Workspace(
            schemaVersion = 1,
            automations = listOf(Automation(actions = listOf(Action.Branch(variable = "mode", equals = "focus")))),
            runs = listOf(RunRecord(
                automationId = "legacy", automationName = "旧流程",
                steps = listOf(StepLog("1", "等待", true, "已完成")),
            )),
        )
        val migrated = old.migrateToCurrentVersion()
        assertEquals(2, migrated.schemaVersion)
        assertEquals(old.automations, migrated.automations)
        assertEquals(old.runs, migrated.runs)
        assertFailsWith<IllegalArgumentException> { Workspace(schemaVersion = 3).migrateToCurrentVersion() }
    }

    @Test fun `waiting and nested branch budgets protect background execution`() {
        assertTrue(Automation(actions = listOf(Action.Wait(300), Action.Wait(300))).validationErrors().isNotEmpty())
        var action: Action = Action.Notify()
        repeat(10) { action = Action.Branch(ifTrue = listOf(action)) }
        assertTrue(Automation(actions = listOf(action)).validationErrors().isNotEmpty())
        assertTrue(Automation(actions = List(201) { Action.Vibrate() }).validationErrors().isNotEmpty())
    }

    @Test fun `invalid day sets battery and reserved variables cannot enter the store`() {
        assertTrue(Automation(trigger = Trigger.Daily(days = emptySet())).validationErrors().isNotEmpty())
        assertTrue(Automation(trigger = Trigger.Daily(days = setOf(0, 8))).validationErrors().isNotEmpty())
        assertTrue(Automation(conditions = Conditions(minimumBattery = 101)).validationErrors().isNotEmpty())
        assertTrue(Automation(actions = listOf(Action.SetVariable("time", "spoof"))).validationErrors().isNotEmpty())
    }
}
