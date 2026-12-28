package dev.neo.autoflow

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.Automation
import dev.neo.autoflow.core.CanonicalV3ExportMode
import dev.neo.autoflow.core.CanonicalWorkspaceExportMode
import dev.neo.autoflow.core.Trigger
import dev.neo.autoflow.core.Workspace
import dev.neo.autoflow.core.decodeCanonicalWorkspaceV3
import dev.neo.autoflow.core.encodeCanonicalWorkspaceV3
import dev.neo.autoflow.core.inspectWorkflowXml
import dev.neo.autoflow.runtime.StateStore
import dev.neo.autoflow.runtime.AutoFlowGraph
import java.io.File
import java.io.IOException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CanonicalV3IntegrationTest {
    private fun isolated(): Pair<Context, File> {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val directory = File(base.cacheDir, "canonical-v3-${System.nanoTime()}").apply { mkdirs() }
        val context = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = directory
        }
        return context to directory
    }

    @Test fun failedV3ImportPublishesNothingAndAtomicRecoveryRetainsPreviousState() = runBlocking {
        val (context, directory) = isolated()
        var fail = false
        val graph = AutoFlowGraph(context) { if (fail) throw IOException("injected write fault") }
        try {
            withTimeout(10_000) { graph.workspace.filterNotNull().first() }
            graph.setKeepScreenOn(false)
            val before = StateStore(context).load()
            val bytes = File(directory, "workspace.json").readBytes()
            val automation = Automation(id = "source-task", name = "Atomic v3", enabled = true, trigger = Trigger.Daily(), actions = listOf(Action.Wait(1)))
            val exchange = encodeCanonicalWorkspaceV3(Workspace(automations = listOf(automation)), CanonicalV3ExportMode.INCLUDE_SECRETS)
            fail = true
            var rejected = false
            try { graph.importJson(exchange) } catch (_: IOException) { rejected = true }
            assertTrue(rejected)
            assertEquals(before.workspace, graph.workspace.value)
            assertEquals(before, StateStore(context).load())
            assertArrayEquals(bytes, File(directory, "workspace.json").readBytes())
            fail = false
            var duplicateRejected = false
            try { graph.importJson(exchange.replaceFirst("\"schemaVersion\":3", "\"schemaVersion\":3,\"schemaVersion\":3")) } catch (_: IllegalArgumentException) { duplicateRejected = true }
            assertTrue(duplicateRejected)
            assertEquals(before, StateStore(context).load())
            assertArrayEquals(bytes, File(directory, "workspace.json").readBytes())
            graph.importJson(exchange)
            val saved = StateStore(context).load()
            val copy = saved.workspace.automations.single()
            assertNotEquals(automation.id, copy.id)
            assertFalse(copy.enabled)
            assertEquals(mapOf(copy.id to true), saved.requestedActivation)
            assertTrue(saved.alarms.isEmpty())
            assertTrue(saved.pending.isEmpty())
            assertNotNull(saved.canonicalWorkspace)
            val task = saved.canonicalWorkspace!!.tasks.single()
            assertTrue(task.activation.scheduledEnabled)
            assertTrue(task.activation.importHold)
            var held = false
            try { graph.enqueue(copy.id) } catch (_: IllegalStateException) { held = true }
            assertTrue(held)
            assertEquals(saved, StateStore(context).load())
            var inconsistent = false
            try { StateStore(context).write(saved.copy(requestedActivation = emptyMap())) } catch (_: IllegalArgumentException) { inconsistent = true }
            assertTrue(inconsistent)
            assertEquals(saved, StateStore(context).load())
            val exported = decodeCanonicalWorkspaceV3(graph.exportCanonicalJson(CanonicalWorkspaceExportMode.INCLUDE_SECRETS))
            assertTrue(exported.requestedActivation.getValue(copy.id))
            graph.setEnabled(copy.id, false)
            assertTrue(StateStore(context).load().requestedActivation.isEmpty())
            graph.delete(copy.id)
            assertTrue(StateStore(context).load().canonicalWorkspace!!.tasks.isEmpty())
        } finally {
            graph.scope.cancel()
            directory.deleteRecursively()
        }
    }

    @Test fun androidParserAcceptsAuthenticNativeWaitAndRejectsInternalAndExternalDtd() {
        val source = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context.assets.open("NativeWaitMinimal.xml").bufferedReader().use { it.readText() }
        val report = inspectWorkflowXml(source)
        assertTrue(report.isImportable)
        assertEquals(listOf(Action.Wait(1)), report.requireAutomations().single().actions)
        listOf("<!DOCTYPE WorkflowData [<!ENTITY x 'expanded'>]>", "<!DOCTYPE WorkflowData SYSTEM 'file:///secret.xml'>").forEach { declaration ->
            var rejected = false
            try { inspectWorkflowXml(declaration + source) } catch (_: IllegalArgumentException) { rejected = true }
            assertTrue(rejected)
        }
    }
}
