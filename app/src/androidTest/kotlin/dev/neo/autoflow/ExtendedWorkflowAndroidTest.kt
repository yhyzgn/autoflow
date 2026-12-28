package dev.neo.autoflow

import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.ArrayOperation
import dev.neo.autoflow.core.Automation
import dev.neo.autoflow.core.BeepTone
import dev.neo.autoflow.core.BranchOperator
import dev.neo.autoflow.core.CollisionPolicy
import dev.neo.autoflow.core.Conditions
import dev.neo.autoflow.core.EventKind
import dev.neo.autoflow.core.RunStatus
import dev.neo.autoflow.core.TextOperation
import dev.neo.autoflow.core.Trigger
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import dev.neo.autoflow.runtime.PlatformDriver
import dev.neo.autoflow.runtime.StateStore
import dev.neo.autoflow.runtime.AutoFlowGraph
import dev.neo.autoflow.runtime.AutoFlowUserException
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExtendedWorkflowAndroidTest {
    private fun isolated(): Pair<Context, File> {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val directory = File(base.cacheDir, "extended-wf-${System.nanoTime()}").apply { mkdirs() }
        val context = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = directory
        }
        return context to directory
    }

    @Test fun globalVariablesPersistAndAutoFlowUserExceptionSurfacesReadableMessages() = runBlocking {
        val (context, directory) = isolated()
        val graph = AutoFlowGraph(context)
        try {
            withTimeout(10_000) { graph.workspace.filterNotNull().first() }
            graph.setGlobalVariable("greeting", "你好 AutoFlow")
            assertEquals(mapOf("greeting" to "你好 AutoFlow"), StateStore(context).load().workspace.globalVariables)

            val task = Automation(id = "pause-check", name = "暂停检查", trigger = Trigger.Manual, actions = listOf(Action.Wait(1)))
            graph.save(task, null)
            graph.setPaused(true)
            var message: String? = null
            try {
                graph.enqueue(task.id)
            } catch (ex: AutoFlowUserException) {
                message = ex.message
            }
            assertEquals("请先恢复自动化运行", message)

            graph.deleteGlobalVariable("greeting")
            assertTrue(StateStore(context).load().workspace.globalVariables.isEmpty())
        } finally {
            graph.scope.cancel()
            directory.deleteRecursively()
        }
    }

    @Test fun clipboardAndToastDriversExecuteOnAndroid() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scenario = androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java)
        try {
            val driver = PlatformDriver(context, "test-run-clipboard")
            driver.execute(Action.ClipboardCopy("autoflow-clip-verify"))
            driver.execute(Action.Toast("AutoFlow 轻提示实测", longDuration = false))
            var clipText: String? = null
            // On Android 10+, reading primaryClip requires window focus.
            withTimeout(5_000) {
                while (clipText == null) {
                    scenario.onActivity { activity ->
                        if (activity.hasWindowFocus()) {
                            val clipboard = activity.getSystemService(ClipboardManager::class.java)
                            clipText = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
                        }
                    }
                    if (clipText == null) kotlinx.coroutines.delay(100)
                }
            }
            assertEquals("autoflow-clip-verify", clipText)
        } finally {
            scenario.close()
        }
    }

    @Test fun subtaskGlobalsJsonAndTextRunEndToEndInWorker() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<dev.neo.autoflow.runtime.AutoFlowApplication>()
        val graph = app.graph
        val childId = "sub-${System.nanoTime()}"
        val parentId = "par-${System.nanoTime()}"
        val globalKey = "autoflow_e2e_result"
        try {
            withTimeout(10_000) { graph.workspace.filterNotNull().first() }
            val child = Automation(
                id = childId,
                name = "JSON 子任务",
                trigger = Trigger.Manual,
                actions = listOf(
                    Action.JsonExtract("\${par1}", "items[0].name", "rawName"),
                    Action.TextTransform("\${rawName}", TextOperation.UPPERCASE, saveAs = "upper"),
                    Action.Return("OK:\${upper}"),
                ),
            )
            val parent = Automation(
                id = parentId,
                name = "组合主任务",
                trigger = Trigger.Manual,
                actions = listOf(
                    Action.PerformTask(childId, param1 = """{"items":[{"name":"autoflow"}]}""", returnTo = "res"),
                    Action.BatteryRead("bat", "chg"),
                    Action.WifiRead("wifi"),
                    Action.SetGlobalVariable(globalKey, "\${res}|bat=\${bat}|wifi=\${wifi}"),
                ),
            )
            graph.save(child, null)
            graph.save(parent, null)
            graph.enqueue(parentId)
            val finished = withTimeout(20_000) {
                graph.workspace.filterNotNull().first { ws ->
                    ws.runs.any { it.automationId == parentId && it.status != RunStatus.RUNNING }
                }.runs.first { it.automationId == parentId }
            }
            assertEquals(RunStatus.SUCCEEDED, finished.status)
            assertTrue(finished.steps.any { it.path.startsWith("1.sub.") })
            val stored = graph.workspace.value?.globalVariables?.get(globalKey).orEmpty()
            assertTrue("Expected OK:AUTOFLOW in $stored", stored.startsWith("OK:AUTOFLOW|bat="))
            assertFalse(finished.steps.any { "OK:AUTOFLOW" in it.message })
        } finally {
            runCatching { graph.deleteGlobalVariable(globalKey) }
            runCatching { graph.delete(parentId) }
            runCatching { graph.delete(childId) }
        }
    }

    @Test fun fileSandboxRegexArrayAndBeepRunEndToEndInWorker() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<dev.neo.autoflow.runtime.AutoFlowApplication>()
        val graph = app.graph
        val taskId = "wave3-file-${System.nanoTime()}"
        val globalKey = "wave3_file_out"
        val fileName = "autoflow_test_${System.nanoTime()}.txt"
        try {
            withTimeout(10_000) { graph.workspace.filterNotNull().first() }
            val automation = Automation(
                id = taskId,
                name = "文件与数组正则实测",
                trigger = Trigger.Manual,
                actions = listOf(
                    Action.FileWrite(fileName, "line1:code=7788\n", append = false),
                    Action.FileWrite(fileName, "line2:ok", append = true),
                    Action.FileRead(fileName, "raw"),
                    Action.RegexExtract("\${raw}", "code=(\\d+)", 1, "code"),
                    Action.ArrayOp("arr", ArrayOperation.PUSH, "\${code}"),
                    Action.ArrayOp("arr", ArrayOperation.PUSH, "done"),
                    Action.ArrayOp("arr", ArrayOperation.JOIN, delimiter = "-", saveAs = "joined"),
                    Action.Branch(
                        variable = "joined",
                        equals = "7788",
                        ifTrue = listOf(
                            Action.Beep(BeepTone.CONFIRM, 100, 30),
                            Action.SetGlobalVariable(globalKey, "\${joined}"),
                        ),
                        ifFalse = emptyList(),
                        operator = BranchOperator.CONTAINS,
                    ),
                ),
            )
            graph.save(automation, null)
            graph.enqueue(taskId)
            val finished = withTimeout(20_000) {
                graph.workspace.filterNotNull().first { ws ->
                    ws.runs.any { it.automationId == taskId && it.status != RunStatus.RUNNING }
                }.runs.first { it.automationId == taskId }
            }
            assertEquals(RunStatus.SUCCEEDED, finished.status)
            assertEquals("7788-done", graph.workspace.value?.globalVariables?.get(globalKey))
        } finally {
            runCatching { graph.deleteGlobalVariable(globalKey) }
            runCatching { graph.delete(taskId) }
            File(File(app.filesDir, "autoflow_notes"), fileName).delete()
        }
    }

    @Test fun collisionAbortExistingAndTimeWindowAndCooldownBehaveAsConfigured() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<dev.neo.autoflow.runtime.AutoFlowApplication>()
        val graph = app.graph
        val windowTaskId = "wave3-win-${System.nanoTime()}"
        val cooldownTaskId = "wave3-cd-${System.nanoTime()}"
        val collisionTaskId = "wave3-col-${System.nanoTime()}"
        try {
            withTimeout(10_000) { graph.workspace.filterNotNull().first() }
            // Pick a 1-minute window 2 hours in the future so current time is guaranteed outside.
            val future = ZonedDateTime.now().plusHours(2)
            val fmt = DateTimeFormatter.ofPattern("HH:mm")
            val windowTask = Automation(
                id = windowTaskId,
                name = "时间段跳过验证",
                trigger = Trigger.Manual,
                conditions = Conditions(
                    timeWindowStart = future.format(fmt),
                    timeWindowEnd = future.plusMinutes(1).format(fmt),
                ),
                actions = listOf(Action.Wait(1)),
            )
            graph.save(windowTask, null)
            graph.enqueue(windowTaskId)
            val skipped = withTimeout(15_000) {
                graph.workspace.filterNotNull().first { ws ->
                    ws.runs.any { it.automationId == windowTaskId && it.status != RunStatus.RUNNING }
                }.runs.first { it.automationId == windowTaskId }
            }
            assertEquals(RunStatus.SKIPPED, skipped.status)
            assertTrue(skipped.message.contains("时间段"))

            // Verify cooldown suppresses immediate automatic device-event re-trigger.
            val cooldownTask = Automation(
                id = cooldownTaskId,
                name = "冷却验证",
                enabled = true,
                trigger = Trigger.DeviceEvent(EventKind.USER_PRESENT),
                cooldownSeconds = 60,
                actions = listOf(Action.SetVariable("v", "1")),
            )
            graph.save(cooldownTask, null)
            graph.event(EventKind.USER_PRESENT)
            withTimeout(15_000) {
                graph.workspace.filterNotNull().first { ws ->
                    ws.runs.any { it.automationId == cooldownTaskId && it.status == RunStatus.SUCCEEDED }
                }
            }
            graph.event(EventKind.USER_PRESENT)
            kotlinx.coroutines.delay(1_200)
            assertEquals(1, graph.workspace.value?.runs.orEmpty().count { it.automationId == cooldownTaskId })

            // Verify ABORT_EXISTING cancels in-flight run and completes replacement run.
            val collisionTask = Automation(
                id = collisionTaskId,
                name = "重入覆盖验证",
                trigger = Trigger.Manual,
                collisionPolicy = CollisionPolicy.ABORT_EXISTING,
                actions = listOf(Action.Wait(2), Action.SetVariable("ok", "yes")),
            )
            graph.save(collisionTask, null)
            graph.enqueue(collisionTaskId)
            withTimeout(10_000) {
                graph.workspace.filterNotNull().first { ws ->
                    ws.runs.any { it.automationId == collisionTaskId && it.status == RunStatus.RUNNING }
                }
            }
            graph.enqueue(collisionTaskId)
            val allRuns = withTimeout(20_000) {
                graph.workspace.filterNotNull().first { ws ->
                    val runs = ws.runs.filter { it.automationId == collisionTaskId }
                    runs.size >= 2 && runs.all { it.status != RunStatus.RUNNING }
                }.runs.filter { it.automationId == collisionTaskId }
            }
            assertTrue("Expected at least one CANCELLED and one SUCCEEDED, got ${allRuns.map { it.status }}",
                allRuns.any { it.status == RunStatus.CANCELLED } && allRuns.any { it.status == RunStatus.SUCCEEDED })
        } finally {
            runCatching { graph.delete(windowTaskId) }
            runCatching { graph.delete(cooldownTaskId) }
            runCatching { graph.delete(collisionTaskId) }
        }
    }

    @Test fun builtInTimeSecVariablePopulatesHhMmSsInRealRun() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<dev.neo.autoflow.runtime.AutoFlowApplication>()
        val graph = app.graph
        val taskId = "time-sec-${System.nanoTime()}"
        val globalKey = "time_sec_check_${System.nanoTime()}"
        try {
            withTimeout(10_000) { graph.workspace.filterNotNull().first() }
            graph.save(
                Automation(
                    id = taskId,
                    name = "秒级时间变量验证",
                    trigger = Trigger.Manual,
                    actions = listOf(Action.SetGlobalVariable(globalKey, "\${time_sec}")),
                ),
                null,
            )
            graph.enqueue(taskId)
            val finished = withTimeout(15_000) {
                graph.workspace.filterNotNull().first { ws ->
                    ws.runs.any { it.automationId == taskId && it.status != RunStatus.RUNNING }
                }.runs.first { it.automationId == taskId }
            }
            assertEquals(RunStatus.SUCCEEDED, finished.status)
            val captured = graph.workspace.value?.globalVariables?.get(globalKey).orEmpty()
            assertTrue("Expected HH:mm:ss format, got '$captured'", Regex("^\\d{2}:\\d{2}:\\d{2}$").matches(captured))
        } finally {
            runCatching { graph.deleteGlobalVariable(globalKey) }
            runCatching { graph.delete(taskId) }
        }
    }
}
