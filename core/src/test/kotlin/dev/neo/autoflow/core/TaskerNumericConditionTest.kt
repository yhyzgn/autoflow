package dev.neo.autoflow.core

import java.util.Locale
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TaskerNumericConditionTest {
    // Expected cases derive from pinned 6.7.9 control flow and platform API contracts, not native execution.
    @Test fun `legacy token cursor accepts only the pinned numeric expression boundaries`() = runTest {
        for ((expression, value) in listOf(
            "2+-3" to "-1", "2--3" to "5", "2^-3" to "0.125", "1d" to "1", "1F" to "1",
            "2++3" to "5", "2-+3" to "-1", "1f" to "1", "1D" to "1",
            "1e3" to "1000", "0xF" to "15", "0Xf" to "15", "-0x1p2" to "-4", "+0x1p2" to "4",
            "2(3+4)" to "14", "2((3))" to "6", "1/2(3)" to "1.5", "2(3)^2" to "18",
            "2^3^2" to "64", "-2^2" to "4", "2+3*4" to "14", "(2+3)*4" to "20",
            "round(1e309)" to "9223372036854775807", "round(sqrt(-1))" to "0", "getExp(1e309)" to "1024",
            "(1/0)^0" to "1", "1/(1/0)" to "0", "10^-400" to "0",
            "1 2" to "12", "1\u00A02" to "12", "\u0085P I\u3000" to "PI",
        )) assertMatched(ActionGuardOperator.MATH_EQUALS, expression, value, true)
    }

    @Test fun `signed hex float dispatch and Unicode function folding do not expand the language`() = runTest {
        for ((expression, value) in listOf("-0x1.0p0" to "-1", "+0x1p0" to "1", "ſin(0)" to "0")) {
            assertMatched(ActionGuardOperator.MATH_EQUALS, expression, value, true)
        }
        for (expression in listOf("round(NaN)", "round(Infinity)", "0x1p0")) {
            assertEquals(TaskerNumericConditionResult.InvalidOperand(NumericOperandSide.LEFT),
                evaluate(ActionGuardOperator.MATH_NOT_EQUALS, expression, "0"))
        }
    }

    @Test fun `malformed syntax and final nonfinite values stay invalid for both equality polarities`() = runTest {
        for (expression in listOf(
            "(2", "2)", "()", "sin()", "sin(0", "(2)(3)", "2(3)(4)", "(2)3", "2PI", "PI(2)",
            "2sin(0)", "sin(0)2", "--2", "++2", "1+", "1**2", "1e+3", "1e-3", "-0xF", "+0xF",
            "0x1p2", "0x8000000000000000", "-PI", "-(2)", "+sin(0)", "2junk", "PIjunk", "sin(0)junk",
            "min(1,2)", "max(1,2)", "random()", "toDegrees(1)", "toRadians(1)", "abs1", "1,2", "1=1",
            " ", "1e309", "1/0", "0/0", "sqrt(-1)", "NaN", "Infinity", "%x",
        )) {
            for (operator in listOf(ActionGuardOperator.MATH_EQUALS, ActionGuardOperator.MATH_NOT_EQUALS)) {
                assertEquals(TaskerNumericConditionResult.InvalidOperand(NumericOperandSide.LEFT),
                    evaluate(operator, expression, "1"), expression)
            }
        }
        assertEquals(TaskerNumericConditionResult.InvalidOperand(NumericOperandSide.RIGHT),
            evaluate(ActionGuardOperator.MATH_NOT_EQUALS, "1", "bad"))
    }

    @Test fun `all pinned function names map to platform math without adding modern aliases`() = runTest {
        for ((expression, value) in listOf(
            "abs(-2)" to "2", "acos(1)" to "0", "asin(0)" to "0", "atan(0)" to "0", "cbrt(8)" to "2",
            "ceil(1.2)" to "2", "cos(0)" to "1", "cosh(0)" to "1", "exp(0)" to "1", "expm1(0)" to "0",
            "floor(1.2)" to "1", "getExp(8)" to "3", "log(E)" to "1", "log10(100)" to "2", "log1p(0)" to "0",
            "nextup(1)" to "1", "round(2.5)" to "3", "round(-2.5)" to "-2", "roundhe(2.5)" to "2",
            "signum(-2)" to "-1", "sin(0)" to "0", "sinh(0)" to "0", "sqrt(4)" to "2", "tan(0)" to "0",
            "tanh(0)" to "0", "todeg(PI)" to "180", "torad(180)" to "PI", "ulp(1)" to "0",
        )) assertMatched(ActionGuardOperator.MATH_EQUALS, expression, value, true)
    }

    @Test fun `constants and functions use locale independent Java case matching`() = runTest {
        val previous = Locale.getDefault()
        try {
            for (locale in listOf(Locale.ROOT, Locale.forLanguageTag("tr-TR"))) {
                Locale.setDefault(locale)
                for ((name, value) in listOf(
                    "e" to "2.718281828459045", "eUl" to "0.577215664901533", "ln2" to "0.693147180559945",
                    "ln10" to "2.302585092994046", "log2e" to "1.442695040888963", "log10e" to "0.434294481903252",
                    "phi" to "1.618033988749895", "pı" to "3.141592653589793", "SİN(0)" to "0", "sın(0)" to "0",
                )) assertMatched(ActionGuardOperator.MATH_EQUALS, name, value, true)
            }
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test fun `rounding is per completed operand with decimal half up not epsilon comparison`() = runTest {
        for ((left, right, equal) in listOf(
            Triple("0.1+0.2", "0.3", true), Triple("1.00000000004", "1", true),
            Triple("1.00000000005", "1", false), Triple("-0.00000000005", "-0.0000000001", true),
            Triple("0.00000000005", "0.0000000001", true), Triple("-0.0", "0", true),
            Triple("9007199254740992", "9007199254740993", true),
            Triple("(0.00000000004+0.00000000004)", "0.0000000001", true),
        )) {
            assertMatched(ActionGuardOperator.MATH_EQUALS, left, right, equal)
            assertMatched(ActionGuardOperator.MATH_NOT_EQUALS, left, right, !equal)
        }
        assertMatched(ActionGuardOperator.MATH_LESS_THAN, "1.00000000004", "1", false)
        assertMatched(ActionGuardOperator.MATH_LESS_THAN, "1", "1.00000000005", true)
        assertMatched(ActionGuardOperator.MATH_GREATER_THAN, "1.00000000005", "1", true)
    }

    @Test fun `empty shortcuts precede parsing and unary operators ignore their right side`() = runTest {
        assertMatched(ActionGuardOperator.MATH_EQUALS, "", "", true)
        assertMatched(ActionGuardOperator.MATH_NOT_EQUALS, "", "", false)
        for ((left, right) in listOf("" to "bad", "bad" to "", "" to " ")) {
            assertMatched(ActionGuardOperator.MATH_EQUALS, left, right, false)
            assertMatched(ActionGuardOperator.MATH_NOT_EQUALS, left, right, true)
            assertMatched(ActionGuardOperator.MATH_LESS_THAN, left, right, false)
            assertMatched(ActionGuardOperator.MATH_GREATER_THAN, left, right, false)
        }
        assertMatched(ActionGuardOperator.EVEN, "", "bad", false)
        assertMatched(ActionGuardOperator.ODD, "", "bad", false)
        for ((value, even) in listOf("-4" to true, "0" to true, "2.5" to false, "-2.5" to false,
            "2.00000000004" to true, "2.00000000005" to false)) {
            assertMatched(ActionGuardOperator.EVEN, value, "bad", even)
            assertMatched(ActionGuardOperator.ODD, value, "bad", !even)
        }
        assertIs<TaskerNumericConditionResult.InvalidOperand>(evaluate(ActionGuardOperator.ODD, "NaN", ""))
    }

    @Test fun `both operands share guard budget and exhaustion remains a redacted failure`() = runTest {
        val budget = GuardWorkBudget(currentCoroutineContext())
        budget.spend(3_999_700)
        val operand = "1" + " ".repeat(200)
        try {
            evaluateTaskerNumericCondition(ActionGuardOperator.MATH_NOT_EQUALS, operand, operand, budget)
            error("Expected shared budget exhaustion")
        } catch (failure: IllegalStateException) {
            assertEquals("动作条件计算超出安全上限", failure.message)
        }
    }

    @Test fun `deep nesting fails operationally instead of escaping as stack overflow or numeric false`() = runTest {
        try {
            evaluate(ActionGuardOperator.MATH_NOT_EQUALS, "(".repeat(300) + "1" + ")".repeat(300), "2")
            error("Expected nesting limit")
        } catch (failure: IllegalStateException) {
            assertEquals("动作条件计算超出安全上限", failure.message)
        }
    }

    @Test fun `cancellation during preprocessing propagates without manufacturing a comparison`() = runTest {
        var returned = false
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            evaluate(ActionGuardOperator.MATH_NOT_EQUALS, "1+".repeat(30_000) + "1", "0")
            returned = true
        }
        assertTrue(job.isActive)
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
        assertFalse(returned)
    }

    private suspend fun evaluate(operator: ActionGuardOperator, left: String, right: String): TaskerNumericConditionResult =
        evaluateTaskerNumericCondition(operator, left, right, GuardWorkBudget(currentCoroutineContext()))

    private suspend fun assertMatched(operator: ActionGuardOperator, left: String, right: String, expected: Boolean) {
        assertEquals(TaskerNumericConditionResult.Matched(expected), evaluate(operator, left, right),
            "$operator: $left / $right")
    }
}
