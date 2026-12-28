package dev.neo.autoflow.core

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.yield
import kotlin.coroutines.CoroutineContext

internal class GuardWorkBudget(private val context: CoroutineContext) {
    private var remaining = 4_000_000

    fun spend(units: Int = 1): Boolean {
        if (units > remaining) {
            context.ensureActive()
            throw IllegalStateException("动作条件计算超出安全上限")
        }
        val previous = remaining
        remaining -= units
        return previous / 256 != remaining / 256
    }

    suspend fun checkpoint() {
        currentCoroutineContext().ensureActive()
        yield()
        currentCoroutineContext().ensureActive()
    }
}

internal suspend fun ActionGuard.matches(): Boolean {
    val context = currentCoroutineContext()
    context.ensureActive()
    validationError()?.let { throw IllegalArgumentException(it) }
    if (predicates.isEmpty()) return true
    return evaluate(0, predicates.size, 0, GuardWorkBudget(context))
}

private suspend fun ActionGuard.evaluate(start: Int, end: Int, rank: Int, budget: GuardWorkBudget): Boolean {
    if (end - start == 1) return predicates[start].matches(budget)
    var segmentStart = start
    var trueCount = 0
    var boundary = start
    while (boundary < end) {
        if (budget.spend()) budget.checkpoint()
        if (boundary == end - 1 || connectors[boundary].precedence() == rank) {
            val result = evaluate(segmentStart, boundary + 1, rank + 1, budget)
            when (rank) {
                0, 3 -> if (result && ++trueCount == 2) return false
                1, 4 -> if (result) return true
                2, 5 -> if (!result) return false
            }
            segmentStart = boundary + 1
        }
        boundary++
    }
    return when (rank) {
        0, 3 -> trueCount == 1
        1, 4 -> false
        else -> true
    }
}

// Pinned ConditionList ranks, not enum/picker order or conventional language precedence.
private fun ActionGuardConnector.precedence(): Int = when (this) {
    ActionGuardConnector.XOR -> 0
    ActionGuardConnector.OR -> 1
    ActionGuardConnector.AND -> 2
    ActionGuardConnector.XOR_HIGH -> 3
    ActionGuardConnector.OR_HIGH -> 4
    ActionGuardConnector.AND_HIGH -> 5
}
