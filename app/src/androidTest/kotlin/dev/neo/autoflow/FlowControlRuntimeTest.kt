package dev.neo.autoflow

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.Automation
import dev.neo.autoflow.core.RunStatus
import dev.neo.autoflow.core.Trigger
import dev.neo.autoflow.runtime.AutoFlowApplication
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FlowControlRuntimeTest {
    @Test fun loopRunsRealWaitAndPersistsEveryRoundStep() = runBlocking {
        val graph = ApplicationProvider.getApplicationContext<AutoFlowApplication>().graph
        val before = withTimeout(15_000) { graph.workspace.filterNotNull().first() }
        val automation = Automation(name = "循环运行验收", trigger = Trigger.Manual, actions = listOf(
            Action.Loop(count = 2, variable = "round", body = listOf(Action.Wait(1))), Action.Stop(),
        ))
        try {
            if (before.paused) graph.setPaused(false)
            graph.save(automation, null)
            graph.enqueue(automation.id)
            val workspace = withTimeout(30_000) {
                graph.workspace.filterNotNull().first { state -> state.runs.any { it.automationId == automation.id && it.status != RunStatus.RUNNING } }
            }
            val run = workspace.runs.first { it.automationId == automation.id }
            assertEquals(RunStatus.SUCCEEDED, run.status)
            assertEquals("已停止", run.message)
            assertEquals(listOf("1", "1.1.1", "1.2.1", "2"), run.steps.map { it.path })
            assertEquals(listOf("循环 2 次", "等待 1 秒", "等待 1 秒", "停止"), run.steps.map { it.label })
            assertTrue(run.steps.all { it.success })
            assertTrue(requireNotNull(run.finishedAt) - run.startedAt >= 2_000)
        } finally {
            if (graph.workspace.value?.automations?.any { it.id == automation.id } == true) graph.delete(automation.id)
            if (graph.workspace.value?.paused != before.paused) graph.setPaused(before.paused)
        }
    }
}
