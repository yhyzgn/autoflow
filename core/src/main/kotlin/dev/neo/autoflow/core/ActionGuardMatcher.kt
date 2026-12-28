package dev.neo.autoflow.core

import java.util.Locale
import java.util.regex.Matcher
import java.util.regex.Pattern
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal suspend fun ActionGuardPredicate.matches(budget: GuardWorkBudget): Boolean = when (operator) {
    ActionGuardOperator.EQUALS, ActionGuardOperator.NOT_EQUALS -> {
        if (budget.spend(maxOf(left.length, right.length))) budget.checkpoint()
        currentCoroutineContext().ensureActive()
        val equal = left == right
        currentCoroutineContext().ensureActive()
        if (operator == ActionGuardOperator.NOT_EQUALS) !equal else equal
    }
    ActionGuardOperator.MATCHES, ActionGuardOperator.NOT_MATCHES -> {
        val pattern = when (right) { "On" -> "on"; "Off" -> "off"; else -> right }
        val matched = LiteralGlob(pattern, left, budget).matches()
        if (operator == ActionGuardOperator.NOT_MATCHES) !matched else matched
    }
    ActionGuardOperator.MATH_LESS_THAN, ActionGuardOperator.MATH_GREATER_THAN,
    ActionGuardOperator.MATH_EQUALS, ActionGuardOperator.MATH_NOT_EQUALS,
    ActionGuardOperator.EVEN, ActionGuardOperator.ODD -> when (val result = evaluateTaskerNumericCondition(operator, left, right, budget)) {
        is TaskerNumericConditionResult.Matched -> result.matches
        is TaskerNumericConditionResult.InvalidOperand -> false
    }
}

private class LiteralGlob(private val pattern: String, private val target: String, private val budget: GuardWorkBudget) {
    private var literalStart = -1
    private var literalEnd = -1
    private var literalAscii = true
    private var literalMatcher: Matcher? = null


    suspend fun matches(): Boolean {
        currentCoroutineContext().ensureActive()
        if (pattern.isEmpty()) return false
        if (budget.spend()) budget.checkpoint()
        val inverted = pattern[0] == '!'
        var start = if (inverted) 1 else 0
        var end = pattern.length
        while (start < end && pattern[start] == '/') { if (budget.spend()) budget.checkpoint(); start++ }
        while (start < end && pattern[end - 1] == '/') { if (budget.spend()) budget.checkpoint(); end-- }
        var branchStart = start
        var branchEnd = start
        while (true) {
            while (branchEnd < end && pattern[branchEnd] != '/') { if (budget.spend()) budget.checkpoint(); branchEnd++ }
            if (alternative(branchStart, branchEnd, insensitive(branchStart, branchEnd))) return !inverted
            if (branchEnd == end) return inverted
            if (budget.spend()) budget.checkpoint()
            branchStart = ++branchEnd
        }
    }

    private suspend fun insensitive(start: Int, end: Int): Boolean {
        var ascii = true
        for (index in start until end) {
            if (budget.spend()) budget.checkpoint()
            val value = pattern[index]
            if (value in 'A'..'Z') return false
            if (value.code > 127) ascii = false
        }
        if (ascii) return true
        if (budget.spend((end - start) * 2)) budget.checkpoint()
        currentCoroutineContext().ensureActive()
        val branch = pattern.substring(start, end)
        val result = branch.lowercase(Locale.getDefault()) == branch
        currentCoroutineContext().ensureActive()
        return result
    }

    private suspend fun alternative(start: Int, end: Int, insensitive: Boolean): Boolean {
        var position = start
        var text = 0
        var retryPattern = -1
        var retryText = -1
        literalStart = -1
        literalMatcher = null
        while (true) {
            if (budget.spend()) budget.checkpoint()
            if (position == end) {
                if (text == target.length) return true
            } else if (wildcard(pattern[position])) {
                val runStart = position
                var minimum = 0
                while (position < end && wildcard(pattern[position])) {
                    if (budget.spend()) budget.checkpoint()
                    if (pattern[position] == '+') minimum++
                    position++
                }
                // The pinned conversion collapses edge runs, but preserves every interior wildcard.
                minimum = when {
                    runStart == start && position == end ->
                        (if (pattern[runStart] == '+') 1 else 0) +
                            (if (position - runStart > 1 && pattern[position - 1] == '+') 1 else 0)
                    runStart == start -> if (pattern[runStart] == '+') 1 else 0
                    position == end -> if (pattern[position - 1] == '+') 1 else 0
                    else -> minimum
                }
                repeat(minimum) {
                    if (text == target.length) return false
                    if (budget.spend()) budget.checkpoint()
                    text = next(text)
                }
                if (position == end) return true
                retryPattern = position
                retryText = text
                continue
            } else {
                if (literalStart != position) {
                    literalStart = position
                    literalEnd = position
                    literalAscii = true
                    literalMatcher = null
                    while (literalEnd < end && !wildcard(pattern[literalEnd])) {
                        if (budget.spend()) budget.checkpoint()
                        if (pattern[literalEnd].code > 127) literalAscii = false
                        literalEnd++
                    }
                }
                val matchedEnd = literal(text, insensitive)
                if (matchedEnd >= 0) {
                    text = matchedEnd
                    position = literalEnd
                    continue
                }
            }
            if (retryPattern < 0 || retryText == target.length) return false
            if (budget.spend()) budget.checkpoint()
            retryText = next(retryText)
            text = retryText
            position = retryPattern
        }
    }

    private fun next(index: Int): Int = index + Character.charCount(target.codePointAt(index))

    private suspend fun literal(start: Int, insensitive: Boolean): Int {
        if (!literalAscii) return platformLiteral(start, insensitive)
        var text = start
        for (index in literalStart until literalEnd) {
            if (budget.spend()) budget.checkpoint()
            if (text == target.length) return -1
            val actual = target[text]
            if (insensitive && actual.code > 127) return platformLiteral(start, true)
            val expected = pattern[index]
            if (actual != expected && (!insensitive || asciiLower(actual) != asciiLower(expected))) return -1
            text++
        }
        return text
    }

    private suspend fun platformLiteral(start: Int, insensitive: Boolean): Int {
        val length = literalEnd - literalStart
        if (budget.spend(length * if (literalMatcher == null) 2 else 1)) budget.checkpoint()
        currentCoroutineContext().ensureActive()
        val result = try {
            // Only one parsed literal block reaches Pattern: no user regex, wildcard or search.
            val matcher = literalMatcher ?: Pattern.compile(
                pattern.substring(literalStart, literalEnd),
                Pattern.LITERAL or if (insensitive) Pattern.CASE_INSENSITIVE else 0,
            ).matcher(target).also { literalMatcher = it }
            currentCoroutineContext().ensureActive()
            if (matcher.region(start, target.length).lookingAt()) matcher.end() else -1
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            throw IllegalStateException("动作条件匹配失败")
        }
        currentCoroutineContext().ensureActive()
        return result
    }
}

private fun wildcard(value: Char): Boolean = value == '*' || value == '+'
private fun asciiLower(value: Char): Char = if (value in 'A'..'Z') value + 32 else value
