package dev.neo.autoflow

import android.app.AlarmManager
import android.os.Build
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.Automation
import dev.neo.autoflow.core.RunStatus
import dev.neo.autoflow.core.Trigger
import dev.neo.autoflow.runtime.StateStore
import dev.neo.autoflow.runtime.AutoFlowApplication
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Host-controlled sequence on an owned API 31+ emulator:
 * allow -> preparePreviouslyRegisteredDueTicket; deny -> deniedProcessRetainsTicket;
 * allow -> grantedProcessCatchesUpOnce; deny -> deniedNewExactConfigCreatesNoTicket;
 * allow -> nearFutureExactAlarmRunsThroughSystem.
 * Revoke only between instrumentation invocations: Android kills the target process on revoke.
 */
@RunWith(AndroidJUnit4::class)
class ExactPermissionHostStageTest {
    private val graph get() = ApplicationProvider.getApplicationContext<AutoFlowApplication>().graph
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val alarmManager get() = context.getSystemService(AlarmManager::class.java)
    private val store get() = StateStore(context)
    private fun requireExactAlarmApi() {
        org.junit.Assume.assumeTrue(
            "exact-alarm host stages require Android 12/API 31+",
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
        )
    }

    @Test fun preparePreviouslyRegisteredDueTicket() = runBlocking {
        requireExactAlarmApi()
        assertTrue("host must grant exact alarms before preparing a real ticket", alarmManager.canScheduleExactAlarms())
        withTimeout(15_000) { graph.workspace.filterNotNull().first() }
        val id = "host_stage_retained_ticket"
        if (graph.workspace.value?.automations?.any { it.id == id } == true) graph.delete(id)
        val scheduledAt = System.currentTimeMillis() + 60_000
        val automation = Automation(
            id = id,
            name = "Host stage: retained exact ticket",
            enabled = true,
            exact = true,
            trigger = Trigger.Once(scheduledAt),
            actions = listOf(Action.SetVariable("signal", "catch-up")),
        )
        graph.save(automation, null)
        val registered = store.load()
        val ticket = registered.alarms[id] ?: error("save did not persist an AlarmTicket")
        assertTrue(ticket.at > System.currentTimeMillis())
        assertFalse(registered.pending.containsKey(id))
        assertFalse(registered.workspace.runs.any { it.automationId == id })

        val dueAt = System.currentTimeMillis() - 1_000
        val dueAutomation = automation.copy(trigger = Trigger.Once(dueAt))
        val dueTicket = ticket.copy(at = dueAt)
        store.write(registered.copy(
            workspace = registered.workspace.copy(automations = registered.workspace.automations.map {
                if (it.id == id) dueAutomation else it
            }),
            alarms = registered.alarms + (id to dueTicket),
        ))
        val staged = store.load()
        assertEquals(dueTicket, staged.alarms[id])
        assertEquals(dueAt, (staged.workspace.automations.first { it.id == id }.trigger as Trigger.Once).atEpochMillis)
    }

    @Test fun deniedProcessRetainsExistingTicketWithoutQueueing() = runBlocking {
        requireExactAlarmApi()
        assertFalse("host must revoke exact-alarm access before this stage", alarmManager.canScheduleExactAlarms())
        val id = "host_stage_retained_ticket"
        val workspace = withTimeout(15_000) {
            graph.workspace.filterNotNull().first { it.automations.any { automation -> automation.id == id } }
        }
        val ticket = store.load().alarms[id] ?: error("denied reconcile discarded the existing AlarmTicket")
        assertTrue(ticket.at <= System.currentTimeMillis())
        assertTrue(workspace.automations.any { it.id == id && it.enabled })
        assertFalse(store.load().pending.containsKey(id))
        assertFalse(workspace.runs.any { it.automationId == id })
        delay(2_500)
        assertEquals(ticket, store.load().alarms[id])
        assertFalse(graph.workspace.value?.runs.orEmpty().any { it.automationId == id })
        assertFalse(store.load().pending.containsKey(id))
    }

    @Test fun grantedProcessCatchesUpExistingTicketExactlyOnce() = runBlocking {
        requireExactAlarmApi()
        assertTrue("host must grant exact-alarm access before this stage", alarmManager.canScheduleExactAlarms())
        val id = "host_stage_retained_ticket"
        val completed = withTimeout(20_000) {
            graph.workspace.filterNotNull().first { workspace ->
                workspace.runs.any { it.automationId == id && it.status != RunStatus.RUNNING }
            }
        }
        assertEquals(1, completed.runs.count { it.automationId == id })
        val run = completed.runs.first { it.automationId == id }
        assertEquals(RunStatus.SUCCEEDED, run.status)
        assertEquals("定时触发", run.source)
        delay(1_500)
        assertEquals(1, graph.workspace.value?.runs.orEmpty().count { it.automationId == id })
        if (graph.workspace.value?.automations?.any { it.id == id } == true) graph.delete(id)
    }

    @Test fun deniedNewExactConfigCreatesNoTicketOrRun() = runBlocking {
        requireExactAlarmApi()
        assertFalse("host must revoke exact-alarm access before this stage", alarmManager.canScheduleExactAlarms())
        withTimeout(15_000) { graph.workspace.filterNotNull().first() }
        val id = "host_stage_no_new_ticket"
        val automation = Automation(
            id = id,
            name = "Host stage: denied exact alarm",
            enabled = true,
            exact = true,
            trigger = Trigger.Once(System.currentTimeMillis() + 2_000),
            actions = listOf(Action.SetVariable("signal", "must-not-run")),
        )
        try {
            graph.save(automation, null)
            assertFalse(store.load().alarms.containsKey(id))
            assertFalse(store.load().pending.containsKey(id))
            delay(3_000)
            assertFalse(graph.workspace.value?.runs.orEmpty().any { it.automationId == id })
        } finally {
            if (graph.workspace.value?.automations?.any { it.id == id } == true) graph.delete(id)
        }
    }

    @Test fun nearFutureExactAlarmRunsThroughSystemExactlyOnce() = runBlocking {
        requireExactAlarmApi()
        assertTrue("host must grant exact-alarm access before this stage", alarmManager.canScheduleExactAlarms())
        val initial = withTimeout(15_000) { graph.workspace.filterNotNull().first() }
        val wasPaused = initial.paused
        if (wasPaused) graph.setPaused(false)
        val scheduledAt = System.currentTimeMillis() + 4_000
        val automation = Automation(
            name = "Host stage: real exact delivery",
            enabled = true,
            exact = true,
            trigger = Trigger.Once(scheduledAt),
            actions = listOf(Action.SetVariable("signal", "alarm")),
        )
        try {
            graph.save(automation, null)
            assertNotNull(store.load().alarms[automation.id])
            val completed = withTimeout(45_000) {
                graph.workspace.filterNotNull().first { workspace ->
                    workspace.runs.any { it.automationId == automation.id && it.status != RunStatus.RUNNING }
                }
            }
            val run = completed.runs.first { it.automationId == automation.id }
            assertEquals(RunStatus.SUCCEEDED, run.status)
            assertEquals("定时触发", run.source)
            assertTrue(run.startedAt >= scheduledAt)
            assertNotNull(run.finishedAt)
            assertTrue(run.finishedAt!! >= run.startedAt)
            assertTrue(run.steps.isNotEmpty() && run.steps.all { it.success })
            delay(1_500)
            assertEquals(1, graph.workspace.value?.runs.orEmpty().count { it.automationId == automation.id })
        } finally {
            if (graph.workspace.value?.automations?.any { it.id == automation.id } == true) graph.delete(automation.id)
            if (graph.workspace.value?.paused != wasPaused) graph.setPaused(wasPaused)
        }
    }
}
