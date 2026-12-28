package dev.neo.autoflow

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.ActionGuard
import dev.neo.autoflow.core.ActionGuardOperator
import dev.neo.autoflow.core.ActionGuardPredicate
import dev.neo.autoflow.core.ActionGuardConnector
import dev.neo.autoflow.core.Automation
import dev.neo.autoflow.core.WorkflowEngine
import java.util.Locale
import java.util.regex.Pattern
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GuardPatternIntegrationTest {
    @Test fun compositePrecedenceAndLazySkipsPreserveContinuationLogs() = runBlocking {
        val yes = ActionGuardPredicate(ActionGuardOperator.EQUALS, "secret", "secret")
        val no = yes.copy(right = "different")
        val expensive = ActionGuardPredicate(ActionGuardOperator.NOT_MATCHES, "a".repeat(65_536), "*" + "a".repeat(1_000) + "b")
        val cases = listOf(
            ActionGuard(predicates = listOf(yes, no, no), connectors = listOf(ActionGuardConnector.OR, ActionGuardConnector.AND)) to true,
            ActionGuard(predicates = listOf(no, yes, yes), connectors = listOf(ActionGuardConnector.AND, ActionGuardConnector.XOR_HIGH)) to false,
            ActionGuard(predicates = listOf(yes, yes, yes), connectors = listOf(ActionGuardConnector.XOR, ActionGuardConnector.XOR_HIGH)) to true,
            ActionGuard(predicates = listOf(yes, yes, expensive), connectors = listOf(ActionGuardConnector.XOR, ActionGuardConnector.XOR)) to false,
            ActionGuard(predicates = listOf(yes, expensive), connectors = listOf(ActionGuardConnector.OR_HIGH)) to true,
            ActionGuard(predicates = listOf(no, expensive), connectors = listOf(ActionGuardConnector.AND)) to false,
        )
        for ((guard, expected) in cases) {
            val guarded = Action.Wait(guard = guard)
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

    @Test fun literalNumericExpressionsPreservePlatformResultsAndRedactedSkips() = runBlocking {
        val cases = listOf(
            ActionGuardPredicate(ActionGuardOperator.MATH_LESS_THAN, "1+2", "4") to true,
            ActionGuardPredicate(ActionGuardOperator.MATH_GREATER_THAN, "2^3^2", "63") to true,
            ActionGuardPredicate(ActionGuardOperator.MATH_EQUALS, "0.1+0.2", "0.3") to true,
            ActionGuardPredicate(ActionGuardOperator.MATH_NOT_EQUALS, "secret-invalid", "0") to false,
            ActionGuardPredicate(ActionGuardOperator.EVEN, "2.00000000001", "secret-unreached") to true,
            ActionGuardPredicate(ActionGuardOperator.ODD, "-2.5", "secret-unreached") to true,
        )
        for ((predicate, expected) in cases) {
            val guarded = Action.Wait(guard = ActionGuard(predicates = listOf(predicate), connectors = emptyList()))
            val later = Action.Notify("later", "continues")
            val delivered = mutableListOf<Action>()
            val report = WorkflowEngine().execute(Automation(actions = listOf(guarded, later)), emptyMap(), { delivered += it; "" })
            assertTrue(report.succeeded)
            assertEquals(if (expected) listOf(guarded, later) else listOf(later), delivered)
            assertEquals(listOf(!expected, false), report.steps.map { it.skipped })
            assertTrue(report.steps.all { it.message in setOf("已完成", "条件不匹配，已跳过") })
        }
    }

    @Test fun platformLiteralBlocksAndGlobFollowPinnedEnglishCondition() = runBlocking {
        val flags = Pattern.LITERAL or Pattern.CASE_INSENSITIVE
        val sharpS = Pattern.compile("ss", flags).matcher("ß")
        assertTrue("Android full folding must match one target character atomically", sharpS.lookingAt())
        assertEquals(1, sharpS.end())
        val expanded = Pattern.compile("ß", flags).matcher("ss")
        assertTrue(expanded.lookingAt())
        assertEquals(2, expanded.end())
        assertFalse("A composition boundary cannot split a folded character", Pattern.compile("s", flags).matcher("ß").lookingAt())

        val original = Locale.getDefault()
        try {
            for (locale in listOf(Locale.ROOT, Locale.forLanguageTag("tr"))) {
                Locale.setDefault(locale)
                for ((target, pattern) in listOf(
                    "" to "", "text" to "", "" to "!", "text" to "!", "!a" to "!!a", "!b" to "!!a",
                    "" to "/", "a" to "///a///", "" to "a//b", "c" to "a//b", "a" to "a//b",
                    "Xa" to "++a", "aX" to "a+++", "X" to "+++", "XX" to "+++", "" to "*+*",
                    "aXb" to "a++b", "aXXb" to "a++b", "SHELL" to "Help/*shell", "help" to "Help/*shell",
                    "\n" to "+", "a\nb" to "a+b", "😀" to "+", "😀" to "++", "😀😀" to "++",
                    "😀a" to "++a", "ß" to "ss", "ss" to "ß", "ß" to "s*", "ß" to "*ss*",
                    "fußball" to "fussball", "fußball" to "fus+sball", "K" to "k", "ſ" to "s",
                    "İ" to "i", "i" to "İ", "Σ" to "σ", "A😀" to "A\uD83D*", "A\uD83D" to "A\uD83D*",
                    "\uDC00" to "+", "\uD800" to "\uD800", "\uD800" to "*\uD800*", "a.b" to "a.b", "acb" to "a.b",
                    "~R" to "/~R", "!~R" to "!!~R", "\\literal" to "\\*", "\${task}" to "\${task}",
                    "on" to "On", "ON" to "On", "off" to "Off", "OFF" to "Off", "on" to "ON", "off" to "OFF",
                    "ON" to "on", "On" to "!On", "on" to "!On", "on" to "On/x", "on" to "/On", "on" to "On/", "on" to " On",
                )) {
                    val expected = try { pinnedKernel(target, pattern) } catch (_: Exception) { null }
                    for (operator in listOf(ActionGuardOperator.MATCHES, ActionGuardOperator.NOT_MATCHES)) {
                        var delivered = false
                        val report = WorkflowEngine().execute(
                            Automation(actions = listOf(Action.Wait(guard = ActionGuard(predicates = listOf(ActionGuardPredicate(operator, target, pattern)), connectors = emptyList())))),
                            mapOf("task" to "must not expand"), { delivered = true; "" },
                        )
                        val step = report.steps.single()
                        if (expected == null) {
                            assertFalse(report.succeeded)
                            assertFalse(delivered)
                            assertFalse(step.success)
                            assertFalse(step.skipped)
                            assertEquals("动作条件匹配失败", step.message)
                        } else {
                            assertTrue("$locale target=$target pattern=$pattern", report.succeeded)
                            val matches = if (operator == ActionGuardOperator.NOT_MATCHES) !expected else expected
                            assertEquals("$locale $operator target=$target pattern=$pattern", matches, delivered)
                            assertEquals(!matches, step.skipped)
                            assertEquals(matches, step.success)
                            assertTrue(step.message == "已完成" || step.message == "条件不匹配，已跳过")
                        }
                    }
                }
            }
        } finally {
            Locale.setDefault(original)
        }
    }
}

// Trusted short fixtures only; this oracle independently follows the pinned conversion facts.
private fun pinnedKernel(target: String, pattern: String): Boolean {
    if (pattern.isEmpty()) return false
    val conditionPattern = when (pattern) { "On" -> "On/on"; "Off" -> "Off/off"; else -> pattern }
    val inverted = conditionPattern.startsWith('!')
    val matched = conditionPattern.removePrefix("!").trim('/').split('/').any { branch ->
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
