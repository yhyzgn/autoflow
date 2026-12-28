package dev.neo.autoflow.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.TreeMap
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal enum class NumericOperandSide { LEFT, RIGHT }

internal sealed interface TaskerNumericConditionResult {
    data class Matched(val matches: Boolean) : TaskerNumericConditionResult
    data class InvalidOperand(val side: NumericOperandSide) : TaskerNumericConditionResult
}

// Tasker 6.7.9 literal expressions only; variable substitution belongs to the caller.
internal suspend fun evaluateTaskerNumericCondition(
    operator: ActionGuardOperator,
    left: String,
    right: String,
    budget: GuardWorkBudget,
): TaskerNumericConditionResult {
    currentCoroutineContext().ensureActive()
    if (budget.spend()) budget.checkpoint()
    val unary = when (operator) {
        ActionGuardOperator.EVEN, ActionGuardOperator.ODD -> true
        ActionGuardOperator.MATH_LESS_THAN, ActionGuardOperator.MATH_GREATER_THAN,
        ActionGuardOperator.MATH_EQUALS, ActionGuardOperator.MATH_NOT_EQUALS -> false
        else -> throw IllegalArgumentException("不是数值条件操作符")
    }
    if (unary && left.isEmpty()) return TaskerNumericConditionResult.Matched(false)
    if (!unary && (left.isEmpty() || right.isEmpty())) {
        return TaskerNumericConditionResult.Matched(when (operator) {
            ActionGuardOperator.MATH_EQUALS -> left.isEmpty() && right.isEmpty()
            ActionGuardOperator.MATH_NOT_EQUALS -> left.isEmpty() != right.isEmpty()
            else -> false
        })
    }
    val lhs = numericOperand(left, budget)
        ?: return TaskerNumericConditionResult.InvalidOperand(NumericOperandSide.LEFT)
    if (unary) {
        val even = lhs % 2.0 == 0.0
        return TaskerNumericConditionResult.Matched(if (operator == ActionGuardOperator.EVEN) even else !even)
    }
    val rhs = numericOperand(right, budget)
        ?: return TaskerNumericConditionResult.InvalidOperand(NumericOperandSide.RIGHT)
    return TaskerNumericConditionResult.Matched(when (operator) {
        ActionGuardOperator.MATH_LESS_THAN -> lhs < rhs
        ActionGuardOperator.MATH_GREATER_THAN -> lhs > rhs
        ActionGuardOperator.MATH_EQUALS -> lhs == rhs
        ActionGuardOperator.MATH_NOT_EQUALS -> lhs != rhs
        else -> error("不是二元数值条件操作符")
    })
}

internal suspend fun evaluateMathExpression(input: String): String {
    val context = currentCoroutineContext()
    context.ensureActive()
    if (input.isBlank()) throw IllegalArgumentException("数学表达式不能为空")
    val budget = GuardWorkBudget(context)
    val value = numericOperand(input, budget) ?: throw IllegalArgumentException("数学表达式无效或结果非有限数值")
    val decimal = BigDecimal(java.lang.Double.toString(value)).setScale(10, RoundingMode.HALF_UP).stripTrailingZeros()
    return if (decimal.compareTo(BigDecimal.ZERO) == 0) "0" else decimal.toPlainString()
}

private suspend fun numericOperand(input: String, budget: GuardWorkBudget): Double? {
    var compact: StringBuilder? = null
    for (index in input.indices) {
        if (budget.spend()) budget.checkpoint()
        val character = input[index]
        if (numericWhitespace(character)) {
            if (compact == null) compact = StringBuilder(input.length).append(input, 0, index)
        } else {
            compact?.append(character)
        }
    }
    val expression = compact?.toString() ?: input
    return try {
        val value = NumericExpression(expression, budget).evaluate()
        // Only the completed operand must be finite; functions can consume NaN or infinity.
        if (!value.isFinite()) return null
        currentCoroutineContext().ensureActive()
        val rounded = BigDecimal(java.lang.Double.toString(value)).setScale(10, RoundingMode.HALF_UP).toDouble()
        currentCoroutineContext().ensureActive()
        rounded
    } catch (_: NumericSyntaxException) {
        null
    } catch (_: NumberFormatException) {
        null
    }
}

// Android Pattern's Unicode White_Space, not JVM's default ASCII \s or Character.isWhitespace.
private fun numericWhitespace(character: Char): Boolean = character in '\u0009'..'\u000D' ||
    character == ' ' || character == '\u0085' || character == '\u00A0' || character == '\u1680' ||
    character in '\u2000'..'\u200A' || character == '\u2028' || character == '\u2029' ||
    character == '\u202F' || character == '\u205F' || character == '\u3000'

private class NumericSyntaxException : RuntimeException()

private class NumericExpression(private val text: String, private val budget: GuardWorkBudget) {
    private var position = 0

    suspend fun evaluate(): Double = range(0, text.length, 0)

    private suspend fun spend(units: Int = 1) {
        if (budget.spend(units)) budget.checkpoint()
    }

    private suspend fun range(start: Int, end: Int, depth: Int): Double {
        var limit = end
        while (limit > start && Character.isWhitespace(text[limit - 1])) {
            spend()
            limit--
        }
        position = start
        if (position >= limit) throw NumericSyntaxException()
        val value = expression(1, limit, depth)
        if (position != limit) throw NumericSyntaxException()
        return value
    }

    private suspend fun expression(minimum: Int, end: Int, depth: Int): Double {
        // A resource failure, never a syntax rejection or a successful negated comparison.
        if (depth >= 256) {
            currentCoroutineContext().ensureActive()
            throw IllegalStateException("动作条件计算超出安全上限")
        }
        spend()
        var value = operand(end, depth)
        while (position < end) {
            spend()
            val implicit = text[position] == '('
            val operator = if (implicit) '*' else text[position]
            val precedence = precedence(operator)
            if (precedence < minimum) break
            if (!implicit) position++
            val rhs = expression(precedence + 1, end, depth + 1)
            value = when (operator) {
                '+' -> value + rhs
                '-' -> value - rhs
                '*' -> value * rhs
                '/' -> value / rhs
                '%' -> value % rhs
                '^' -> Math.pow(value, rhs)
                else -> throw NumericSyntaxException()
            }
        }
        return value
    }

    private suspend fun operand(end: Int, depth: Int): Double {
        while (position < end && Character.isWhitespace(text[position])) {
            spend()
            position++
        }
        if (position >= end) throw NumericSyntaxException()
        val start = position
        var parenthesis = -1
        while (position < end) {
            spend()
            val character = text[position]
            if (character == '(') {
                if (parenthesis == -1) parenthesis = position
                position = closingParenthesis(position, end) + 1
            } else if (precedence(character) != 0 &&
                !(position == start && (character == '+' || character == '-'))) {
                break
            } else {
                position++
            }
        }
        val tokenEnd = position
        if (start == tokenEnd) throw NumericSyntaxException()
        if (text[start] == '(') {
            val value = range(start + 1, tokenEnd - 1, depth + 1)
            position = tokenEnd
            return value
        }
        if (Character.isLetter(text[start])) {
            if (parenthesis == -1) return constants[text.substring(start, tokenEnd)] ?: throw NumericSyntaxException()
            val name = text.substring(start, parenthesis)
            val functionIndex = functions.indexOfFirst { it.equals(name, ignoreCase = true) }
            if (functionIndex == -1) throw NumericSyntaxException()
            val argument = range(parenthesis + 1, tokenEnd - 1, depth + 1)
            currentCoroutineContext().ensureActive()
            val value = function(functionIndex, argument)
            currentCoroutineContext().ensureActive()
            position = tokenEnd
            return value
        }
        // Adjacency is multiplication only after a numeric prefix, not after arbitrary atoms.
        val numberEnd = if (parenthesis == -1) tokenEnd else parenthesis
        position = numberEnd
        spend(numberEnd - start)
        currentCoroutineContext().ensureActive()
        val number = text.substring(start, numberEnd).trim { it <= ' ' }
        val value = if (number.startsWith("0x", ignoreCase = true)) {
            java.lang.Long.parseLong(number.substring(2), 16).toDouble()
        } else {
            java.lang.Double.parseDouble(number)
        }
        currentCoroutineContext().ensureActive()
        return value
    }

    private suspend fun closingParenthesis(start: Int, end: Int): Int {
        var nesting = 1
        var index = start + 1
        while (index < end) {
            spend()
            when (text[index]) {
                '(' -> nesting++
                ')' -> if (--nesting == 0) return index
            }
            index++
        }
        throw NumericSyntaxException()
    }
}

private fun precedence(operator: Char): Int = when (operator) {
    '+', '-' -> 1
    '*', '/', '%' -> 2
    '^' -> 3
    else -> 0
}

private val constants = TreeMap<String, Double>(String.CASE_INSENSITIVE_ORDER).apply {
    put("E", Math.E)
    put("EUL", 0.577215664901533)
    put("LN2", 0.693147180559945)
    put("LN10", 2.302585092994046)
    put("LOG2E", 1.442695040888963)
    put("LOG10E", 0.434294481903252)
    put("PHI", 1.618033988749895)
    put("PI", Math.PI)
}

private val functions = arrayOf(
    "abs", "acos", "asin", "atan", "cbrt", "ceil", "cos", "cosh", "exp", "expm1", "floor", "getExp",
    "log", "log10", "log1p", "nextup", "round", "roundhe", "signum", "sin", "sinh", "sqrt", "tan",
    "tanh", "todeg", "torad", "ulp",
)

private fun function(index: Int, value: Double): Double = when (index) {
    0 -> Math.abs(value)
    1 -> Math.acos(value)
    2 -> Math.asin(value)
    3 -> Math.atan(value)
    4 -> Math.cbrt(value)
    5 -> Math.ceil(value)
    6 -> Math.cos(value)
    7 -> Math.cosh(value)
    8 -> Math.exp(value)
    9 -> Math.expm1(value)
    10 -> Math.floor(value)
    11 -> Math.getExponent(value).toDouble()
    12 -> Math.log(value)
    13 -> Math.log10(value)
    14 -> Math.log1p(value)
    15 -> Math.nextUp(value)
    16 -> Math.round(value).toDouble()
    17 -> Math.rint(value)
    18 -> Math.signum(value)
    19 -> Math.sin(value)
    20 -> Math.sinh(value)
    21 -> Math.sqrt(value)
    22 -> Math.tan(value)
    23 -> Math.tanh(value)
    24 -> Math.toDegrees(value)
    25 -> Math.toRadians(value)
    26 -> Math.ulp(value)
    else -> throw NumericSyntaxException()
}
