package dev.neo.autoflow.core

import java.util.Locale
import java.util.regex.Pattern
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GuardMatcherTest {

    @Test fun `short trusted fixtures agree with independent pinned English condition oracle`() = runTest {
        val patterns = listOf("") + listOf("a", "A", "b", "*", "+", "/", "!").let { alphabet ->
            alphabet + alphabet.flatMap { first -> alphabet.map { second -> first + second } }
        } + listOf("++a", "a+++", "+++", "*+*", "a++b", "a*+b", "a//b", "!*a*/*B*", "Help/*shell", "\\*", "a.b", "/~R", "!!~R", "On", "Off", "ON", "OFF", "on", "off", "!On", "On/x", "/On", "On/", " On")
        val alphabet = listOf("a", "b", "\n")
        val targets = listOf("") + alphabet + alphabet.flatMap { a -> alphabet.map { b -> a + b } } +
            alphabet.flatMap { a -> alphabet.flatMap { b -> alphabet.map { c -> a + b + c } } } + listOf("On", "on", "ON", "Off", "off", "OFF", "x")
        for (pattern in patterns) for (target in targets) {
            val expected = pinnedMatches(target, pattern)
            assertEquals(expected, observed(target, pattern), "target=$target pattern=$pattern")
            assertEquals(!expected, observed(target, pattern, ActionGuardOperator.NOT_MATCHES), "negative target=$target pattern=$pattern")
        }
    }
    @Test fun `literal blocks use the current platform Unicode and surrogate semantics`() = runTest {
        val original = Locale.getDefault()
        try {
            for (locale in listOf(Locale.ROOT, Locale.forLanguageTag("tr"))) {
                Locale.setDefault(locale)
                for ((target, pattern) in listOf(
                    "SHELL" to "Help/*shell", "help" to "Help/*shell", "\n" to "+", "😀" to "+", "😀" to "++",
                    "😀😀" to "++", "ß" to "ss", "ss" to "ß", "ß" to "s*", "ß" to "*ss*",
                    "fußball" to "fussball", "fußball" to "fus+sball", "K" to "k", "ſ" to "s",
                    "İ" to "i", "i" to "İ", "Σ" to "σ", "A😀" to "A\uD83D*", "A\uD83D" to "A\uD83D*",
                    "\uDC00" to "+", "\uD800" to "\uD800", "\uD800" to "*\uD800*", "\${task}" to "\${task}",
                )) {
                    assertEquals(pinnedMatches(target, pattern), observed(target, pattern), "$locale target=$target pattern=$pattern")
                }
            }
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test fun `maximum sized literal remains linear within the guard budget`() = runTest {
        val literal = "a".repeat(65_536)
        assertTrue(observed(literal, literal))
        assertFalse(observed(literal.dropLast(1), literal))
    }

    @Test fun `all alternatives share a budget and exhaustion is a redacted failure never inversion`() = runTest {
        val branch = "*" + "a".repeat(1_000) + "b"
        for (operator in listOf(ActionGuardOperator.MATCHES, ActionGuardOperator.NOT_MATCHES)) {
            for (prefix in listOf("", "!")) {
                val delivered = mutableListOf<Action>()
                val report = WorkflowEngine().execute(
                    Automation(actions = listOf(
                        Action.Wait(guard = ActionGuard(predicates = listOf(ActionGuardPredicate(operator, "a".repeat(3_000), "$prefix$branch/$branch")), connectors = emptyList())),
                        Action.Notify("later", "must not run"),
                    )), emptyMap(), { delivered += it; "" },
                )
                assertFalse(report.succeeded)
                assertTrue(delivered.isEmpty())
                val step = report.steps.single()
                assertFalse(step.success)
                assertFalse(step.skipped)
                assertEquals("动作条件计算超出安全上限", step.message)
            }
        }
    }

    @Test fun `cancellation during matcher scanning propagates without a failed or skipped step`() = runTest {
        val steps = mutableListOf<StepLog>()
        val delivered = mutableListOf<Action>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            WorkflowEngine().execute(
                Automation(actions = listOf(Action.Wait(guard = ActionGuard(
                    predicates = listOf(ActionGuardPredicate(ActionGuardOperator.NOT_MATCHES, "a".repeat(65_536), "*" + "a".repeat(1_000) + "b")), connectors = emptyList(),
                )))), emptyMap(), { delivered += it; "" }, steps::add,
            )
        }
        assertTrue(job.isActive)
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
        assertTrue(steps.isEmpty())
        assertTrue(delivered.isEmpty())
    }

    private suspend fun observed(target: String, pattern: String, operator: ActionGuardOperator = ActionGuardOperator.MATCHES): Boolean {
        var delivered = false
        val report = WorkflowEngine().execute(
            Automation(actions = listOf(Action.Wait(guard = ActionGuard(predicates = listOf(ActionGuardPredicate(operator, target, pattern)), connectors = emptyList())))),
            mapOf("task" to "expanded task"), { delivered = true; "" },
        )
        assertTrue(report.succeeded)
        assertEquals(!delivered, report.steps.single().skipped)
        assertEquals(delivered, report.steps.single().success)
        assertTrue(report.steps.single().message in setOf("已完成", "条件不匹配，已跳过"))
        return delivered
    }
}

// Test-only oracle: short trusted fixtures may use the independently inspected regex conversion.
private fun pinnedMatches(target: String, pattern: String): Boolean {
    if (pattern.isEmpty()) return false
    val conditionPattern = when (pattern) { "On" -> "On/on"; "Off" -> "Off/off"; else -> pattern }
    val inverted = conditionPattern.startsWith('!')
    val alternatives = conditionPattern.removePrefix("!").trim('/').split('/')
    val matched = alternatives.any { branch ->
        val wildcards = branch.filter { it == '*' || it == '+' }
        var nonempty = 0
        var expression = buildString {
            Pattern.compile("[*+]").split(branch).forEachIndexed { index, part ->
                if (nonempty > 0) append(if (wildcards[index - 1] == '*') ".*" else ".+")
                if (part.isNotEmpty()) { append(Pattern.quote(part)); nonempty++ }
            }
        }
        val startsWildcard = branch.firstOrNull() == '*' || branch.firstOrNull() == '+'
        if (startsWildcard) expression = (if (branch[0] == '*') ".*" else ".+") + expression
        val suffix = if (startsWildcard) branch.drop(1) else branch
        if (suffix.lastOrNull() == '*' || suffix.lastOrNull() == '+') expression += if (suffix.last() == '*') ".*" else ".+"
        val flags = Pattern.DOTALL or if (branch.lowercase(Locale.getDefault()) == branch) Pattern.CASE_INSENSITIVE else 0
        Pattern.compile(expression, flags).matcher(target).matches()
    }
    return if (inverted) !matched else matched
}
