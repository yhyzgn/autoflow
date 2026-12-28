package dev.neo.autoflow.core

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CompositeGuardTest {
    private fun truth(value: Boolean) = ActionGuardPredicate(ActionGuardOperator.EQUALS, "literal", if (value) "literal" else "different")

    @Test fun `empty guard is true`() = runTest {
        assertTrue(ActionGuard(predicates = emptyList(), connectors = emptyList()).matches())
    }

    @Test fun `all five adjacent rank boundaries follow precedence rather than left folding`() = runTest {
        val ranks = listOf(ActionGuardConnector.XOR, ActionGuardConnector.OR, ActionGuardConnector.AND,
            ActionGuardConnector.XOR_HIGH, ActionGuardConnector.OR_HIGH, ActionGuardConnector.AND_HIGH)
        for ((low, high) in ranks.zipWithNext()) {
            for (bits in 0..7) {
                val a = bits and 1 != 0
                val b = bits and 2 != 0
                val c = bits and 4 != 0
                fun combine(op: ActionGuardConnector, left: Boolean, right: Boolean) = when (op) {
                    ActionGuardConnector.AND, ActionGuardConnector.AND_HIGH -> left && right
                    ActionGuardConnector.OR, ActionGuardConnector.OR_HIGH -> left || right
                    ActionGuardConnector.XOR, ActionGuardConnector.XOR_HIGH -> left != right
                }
                assertEquals(combine(low, a, combine(high, b, c)), ActionGuard(
                    predicates = listOf(truth(a), truth(b), truth(c)), connectors = listOf(low, high),
                ).matches(), "$low $high bits=$bits")
                assertEquals(combine(low, combine(high, a, b), c), ActionGuard(
                    predicates = listOf(truth(a), truth(b), truth(c)), connectors = listOf(high, low),
                ).matches(), "$high $low bits=$bits")
            }
        }
    }

    @Test fun `three true xor subgroups are false not parity`() = runTest {
        for (connector in listOf(ActionGuardConnector.XOR, ActionGuardConnector.XOR_HIGH)) {
            assertFalse(ActionGuard(predicates = List(3) { truth(true) }, connectors = List(2) { connector }).matches())
        }
    }

    @Test fun `mixed normal and high xor group independently`() = runTest {
        assertTrue(ActionGuard(predicates = List(3) { truth(true) },
            connectors = listOf(ActionGuardConnector.XOR, ActionGuardConnector.XOR_HIGH)).matches())
    }

    @Test fun `lazy connectors skip valid budget failing leaves and continue logging`() = runTest {
        val expensive = ActionGuardPredicate(ActionGuardOperator.NOT_MATCHES, "a".repeat(65_536), "*" + "a".repeat(1_000) + "b")
        for ((values, connectors, expected) in listOf(
            Triple(listOf(truth(false), expensive), listOf(ActionGuardConnector.AND), false),
            Triple(listOf(truth(true), expensive), listOf(ActionGuardConnector.OR), true),
            Triple(listOf(truth(true), truth(true), expensive), List(2) { ActionGuardConnector.XOR }, false),
            Triple(listOf(truth(false), expensive), listOf(ActionGuardConnector.AND_HIGH), false),
            Triple(listOf(truth(true), expensive), listOf(ActionGuardConnector.OR_HIGH), true),
            Triple(listOf(truth(true), truth(true), expensive), List(2) { ActionGuardConnector.XOR_HIGH }, false),
        )) {
            val guarded = Action.Wait(guard = ActionGuard(predicates = values, connectors = connectors))
            val later = Action.Notify("later", "continues")
            val delivered = mutableListOf<Action>()
            val report = WorkflowEngine().execute(Automation(actions = listOf(guarded, later)), emptyMap(), { delivered += it; "" })
            assertTrue(report.succeeded)
            assertEquals(if (expected) listOf(guarded, later) else listOf(later), delivered)
            assertEquals(listOf(!expected, false), report.steps.map { it.skipped })
            assertEquals(listOf(expected, true), report.steps.map { it.success })
            assertTrue(report.steps.all { it.message in setOf("已完成", "条件不匹配，已跳过") })
        }
    }

    @Test fun `all evaluated leaves share one budget and exhaustion is failure`() = runTest {
        val literal = "a".repeat(65_536)
        for ((operator, count, connector) in listOf(
            Triple(ActionGuardOperator.EQUALS, 100, ActionGuardConnector.AND),
            Triple(ActionGuardOperator.MATCHES, 20, ActionGuardConnector.AND),
            Triple(ActionGuardOperator.NOT_MATCHES, 20, ActionGuardConnector.OR),
        )) {
            val guard = ActionGuard(predicates = List(count) { ActionGuardPredicate(operator, literal, literal) },
                connectors = List(count - 1) { connector })
            val delivered = mutableListOf<Action>()
            val report = WorkflowEngine().execute(Automation(actions = listOf(Action.Wait(guard = guard), Action.Notify())),
                emptyMap(), { delivered += it; "" })
            assertFalse(report.succeeded)
            assertTrue(delivered.isEmpty())
            assertFalse(report.steps.single().skipped)
            assertEquals("动作条件计算超出安全上限", report.steps.single().message)
        }
    }

    @Test fun `cancellation during composite rank scanning never dispatches or records a step`() = runTest {
        val guard = ActionGuard(predicates = List(500) { truth(true) }, connectors = List(499) { ActionGuardConnector.AND })
        val delivered = mutableListOf<Action>()
        val steps = mutableListOf<StepLog>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            WorkflowEngine().execute(Automation(actions = listOf(Action.Wait(guard = guard))), emptyMap(),
                { delivered += it; "" }, steps::add)
        }
        assertTrue(job.isActive)
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
        assertTrue(delivered.isEmpty())
        assertTrue(steps.isEmpty())
    }

    @Test fun `invalid skipped predicate rejects whole workflow before side effects`() = runTest {
        val invalid = ActionGuardPredicate(ActionGuardOperator.MATCHES, "secret", "~Rsecret")
        val guard = ActionGuard(predicates = listOf(truth(true), invalid), connectors = listOf(ActionGuardConnector.OR))
        val delivered = mutableListOf<Action>()
        val steps = mutableListOf<StepLog>()
        assertFailsWith<IllegalArgumentException> {
            WorkflowEngine().execute(Automation(actions = listOf(Action.Notify(), Action.Wait(guard = guard))), emptyMap(), { delivered += it; "" }, steps::add)
        }
        assertTrue(delivered.isEmpty())
        assertTrue(steps.isEmpty())
    }

    @Test fun `numeric leaves preserve results without variable expansion or invalid neq inversion`() = runTest {
        val cases = listOf(
            ActionGuardPredicate(ActionGuardOperator.MATH_LESS_THAN, "1+2", "4") to true,
            ActionGuardPredicate(ActionGuardOperator.MATH_GREATER_THAN, "2^3^2", "63") to true,
            ActionGuardPredicate(ActionGuardOperator.MATH_EQUALS, "sin(pi/2)", "1") to true,
            ActionGuardPredicate(ActionGuardOperator.MATH_NOT_EQUALS, "1/0", "0") to false,
            ActionGuardPredicate(ActionGuardOperator.MATH_NOT_EQUALS, "1", "invalid-expression-secret") to false,
            ActionGuardPredicate(ActionGuardOperator.MATH_EQUALS, "\${n}", "1") to false,
            ActionGuardPredicate(ActionGuardOperator.EVEN, "2.00000000001", "not parsed") to true,
            ActionGuardPredicate(ActionGuardOperator.ODD, "3.5", "not parsed") to true,
            ActionGuardPredicate(ActionGuardOperator.EVEN, "2.5", "not parsed") to false,
        )
        for ((predicate, expected) in cases) {
            val guard = ActionGuard(predicates = listOf(predicate), connectors = emptyList())
            assertEquals(guard, Json.decodeFromString<ActionGuard>(Json.encodeToString(guard)))
            val guarded = Action.Wait(guard = guard)
            val later = Action.Notify("later", "continues")
            val delivered = mutableListOf<Action>()
            val report = WorkflowEngine().execute(Automation(actions = listOf(guarded, later)), mapOf("n" to "1"),
                { delivered += it; "" })
            val expectedCalls: List<Action> = if (expected) listOf(guarded, later) else listOf(later)
            assertTrue(report.succeeded)
            assertEquals(expectedCalls, delivered)
            assertEquals(!expected, report.steps.first().skipped)
            assertTrue(report.steps.none { "invalid-expression-secret" in it.message })
        }
    }

    @Test fun `numeric parsing spends the same budget as preceding literal leaves`() = runTest {
        val literal = "a".repeat(65_536)
        val numeric = ActionGuardPredicate(ActionGuardOperator.MATH_GREATER_THAN, "1+".repeat(1_000) + "1", "0")
        assertTrue(ActionGuard(predicates = listOf(numeric), connectors = emptyList()).matches())
        val guard = ActionGuard(predicates = List(61) { ActionGuardPredicate(ActionGuardOperator.EQUALS, literal, literal) } + numeric,
            connectors = List(61) { ActionGuardConnector.AND })
        val delivered = mutableListOf<Action>()
        val report = WorkflowEngine().execute(Automation(actions = listOf(Action.Wait(guard = guard))), emptyMap(),
            { delivered += it; "" })
        assertFalse(report.succeeded)
        assertTrue(delivered.isEmpty())
        assertFalse(report.steps.single().skipped)
        assertEquals("动作条件计算超出安全上限", report.steps.single().message)
    }

    @Test fun `strict legacy guards migrate losslessly and always write canonical v2`() {
        for (operator in listOf("eq", "neq", "matches", "not_matches")) {
            val legacy = """{"version":1,"operator":"$operator","left":"  %literal ","right":"é\\\\literal"}"""
            val migrated = Json.decodeFromString<ActionGuard>(legacy)
            assertEquals(2, migrated.version)
            assertEquals("\"$operator\"", Json.encodeToString(migrated.predicates.single().operator))
            assertEquals("  %literal ", migrated.predicates.single().left)
            assertEquals("é\\\\literal", migrated.predicates.single().right)
            assertTrue(migrated.connectors.isEmpty())
            val encoded = Json.encodeToString(migrated)
            assertTrue("\"version\":2" in encoded)
            assertTrue("\"predicates\"" in encoded)
            assertTrue("\"connectors\"" in encoded)
            assertEquals(migrated, Json.decodeFromString<ActionGuard>(encoded))
        }
    }

    @Test fun `strict v2 rejects unknown fields operators connectors versions and counts`() {
        val valid = """{"version":2,"predicates":[{"operator":"eq","left":"x","right":"x"}],"connectors":[]}"""
        listOf(
            valid.replace("\"version\":2", "\"version\":3"),
            valid.replace("\"eq\"", "\"unknown\""),
            valid.replace("\"connectors\":[]", "\"connectors\":[\"And\"]"),
            valid.replace("\"connectors\":[]", "\"connectors\":[\"unknown\"]"),
            valid.replace("\"connectors\":[]", "\"connectors\":[],\"unknown\":true"),
            valid.replace("\"left\":\"x\"", "\"left\":\"x\",\"unknown\":true"),
            valid.replace("\"connectors\":[]", "\"connectors\":[],\"operator\":\"eq\""),
            """{"version":1,"operator":"math_equals","left":"1","right":"1"}""",
            """{"version":1,"operator":"even","left":"2","right":""}""",
        ).forEach { source ->
            for (format in listOf(Json, Json { ignoreUnknownKeys = true })) {
                assertFailsWith<Exception> { format.decodeFromString<ActionGuard>(source) }
            }
        }
    }
}
