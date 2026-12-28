package dev.neo.autoflow.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ExtendedActionsTest {
    private val json = Json { encodeDefaults = true }

    @Test fun `math eval and variable clear execute with template expansion and rounding`() = runTest {
        val delivered = mutableListOf<Action>()
        val automation = Automation(actions = listOf(
            Action.SetVariable("price", "12.5"),
            Action.MathEval("(\${price} * 2) + 0.00000000004", "total"),
            Action.Notify("结果", "\${total}"),
            Action.VariableClear("price"),
            Action.Notify("已清除", "\${price}"),
        ))
        val report = WorkflowEngine().execute(automation, emptyMap(), { delivered += it; "" })
        assertFalse(report.succeeded)
        assertEquals<List<Action>>(listOf(Action.Notify("结果", "25")), delivered)
        assertEquals(listOf(true, true, true, true, false), report.steps.map { it.success })
        assertTrue(report.steps.last().message.contains("price"))
        assertTrue(report.steps.none { "12.5" in it.message || "25" in it.message })
    }

    @Test fun `goto jumps to unique label and stops safely at 200 step cap`() = runTest {
        val delivered = mutableListOf<Action>()
        val bounded = Automation(actions = listOf(
            Action.SetVariable("n", "1"),
            Action.MathEval("\${n} + 1", "n", stepLabel = "inc"),
            Action.Branch("n", "4", ifTrue = listOf(Action.Stop(StopScope.FLOW))),
            Action.Goto("inc"),
        ))
        val report = WorkflowEngine().execute(bounded, emptyMap(), { delivered += it; "" })
        assertTrue(report.succeeded)
        assertEquals("已停止", report.message)
        assertTrue(report.steps.any { it.message.contains("已跳转至步骤 2") })

        val infinite = Automation(actions = listOf(
            Action.SetVariable("x", "1", stepLabel = "start"),
            Action.Goto("start"),
        ))
        val capped = WorkflowEngine().execute(infinite, emptyMap(), { "" })
        assertFalse(capped.succeeded)
        assertEquals(MAX_RECORDED_STEPS, capped.steps.size)
        assertFalse(capped.steps.last().success)
        assertTrue(capped.steps.last().message.contains("200"))
    }

    @Test fun `continue after error records failed step exposes err vars and continues`() = runTest {
        val delivered = mutableListOf<Action>()
        val automation = Automation(actions = listOf(
            Action.Vibrate(100, continueAfterError = true),
            Action.Notify("错误码", "err=\${err};msg=\${errmsg}"),
            Action.Notify("清理后", "\${err}"),
        ))
        val report = WorkflowEngine().execute(automation, emptyMap(), { action ->
            delivered += action
            if (action is Action.Vibrate) throw IllegalStateException("设备无振动器")
            ""
        })
        assertFalse(report.succeeded)
        assertEquals(listOf(false, true, false), report.steps.map { it.success })
        assertEquals("设备无振动器（已继续）", report.steps[0].message)
        assertEquals(Action.Notify("错误码", "err=1;msg=设备无振动器"), delivered[1])
        assertTrue(report.steps[2].message.contains("err"))

        val finishesWithContinuedError = Automation(actions = listOf(
            Action.Vibrate(100, continueAfterError = true),
            Action.Toast("继续完成了"),
        ))
        val continuedReport = WorkflowEngine().execute(finishesWithContinuedError, emptyMap(), { action ->
            if (action is Action.Vibrate) throw IllegalStateException("设备无振动器")
            ""
        })
        assertTrue(continuedReport.succeeded)
        assertTrue(continuedReport.message.contains("含 1 步出错后继续"))
    }

    @Test fun `system actions expand templates and redact sensitive outputs in logs`() = runTest {
        val delivered = mutableListOf<Action>()
        val secret = "SUPER_SECRET_TOKEN_123"
        val automation = Automation(actions = listOf(
            Action.SetVariable("token", secret),
            Action.Toast("Hi \${token}", longDuration = true),
            Action.ClipboardCopy("copy:\${token}"),
            Action.OpenUrl("https://example.test/p?k=\${token}"),
            Action.LaunchApp("com.example.demo"),
            Action.Torch(TorchMode.ON),
            Action.MediaControl(MediaCommand.NEXT),
        ))
        val report = WorkflowEngine().execute(automation, emptyMap(), { action ->
            delivered += action
            if (action is Action.Torch) "手电筒已开启" else ""
        })
        assertTrue(report.succeeded)
        assertEquals(Action.Toast("Hi $secret", longDuration = true), delivered[0])
        assertEquals(Action.ClipboardCopy("copy:$secret"), delivered[1])
        assertEquals(Action.OpenUrl("https://example.test/p?k=$secret"), delivered[2])
        assertEquals(Action.LaunchApp("com.example.demo"), delivered[3])
        assertEquals(Action.Torch(TorchMode.ON), delivered[4])
        assertEquals(Action.MediaControl(MediaCommand.NEXT), delivered[5])
        assertTrue(report.steps.none { secret in it.message || "example.test" in it.message })
        assertEquals("手电筒已开启", report.steps[5].message)
    }

    @Test fun `validation enforces bounds and produces accurate issue target keys`() {
        val invalid = Automation(
            name = "",
            conditions = Conditions(minimumBattery = 120),
            actions = listOf(
                Action.LaunchApp("not a package"),
                Action.OpenUrl("http://insecure.example"),
                Action.Toast(""),
                Action.MathEval("", "time"),
                Action.VariableClear("date"),
                Action.Goto("missing"),
                Action.Wait(1, stepLabel = "dup"),
                Action.Wait(1, stepLabel = "dup"),
            ),
        )
        val issues = invalid.validationIssues()
        assertTrue(issues.any { it.targetKey == "identity" })
        assertTrue(issues.any { it.targetKey == "conditions" })
        assertTrue(issues.any { it.targetKey == "action-path:0" && "包名" in it.message })
        assertTrue(issues.any { it.targetKey == "action-path:1" && "HTTPS" in it.message })
        assertTrue(issues.any { it.targetKey == "action-path:2" && "轻提示" in it.message })
        assertTrue(issues.any { it.targetKey == "action-path:3" && "表达式" in it.message })
        assertTrue(issues.any { it.targetKey == "action-path:4" && "内置" in it.message })
        assertTrue(issues.any { it.targetKey == "action-path:5" && "missing" in it.message })
        assertTrue(issues.any { it.targetKey == "action-path:6" && "重复" in it.message })
    }

    @Test fun `all new actions and common fields round trip through v2 v3 and redaction`() {
        val secret = "SECRET_VALUE_999"
        val sensitive = "SENSITIVE_TOAST_777"
        val workspace = Workspace(automations = listOf(Automation(
            id = "extended-v3",
            name = "扩展动作全量往返",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.Toast("提示 $sensitive", longDuration = true, stepLabel = "  keep spaces  ", continueAfterError = true),
                Action.ClipboardCopy("clip-$secret"),
                Action.LaunchApp("dev.neo.autoflow"),
                Action.OpenUrl("https://example.test/$secret"),
                Action.Torch(TorchMode.TOGGLE),
                Action.MediaControl(MediaCommand.PLAY_PAUSE),
                Action.MathEval("2 + 3 * 4", "sum"),
                Action.VariableClear("sum"),
                Action.Goto("  keep spaces  "),
            ),
            updatedAt = 456L,
        )))

        val v3 = workspace.toCanonicalV3()
        val encodedV3 = encodeCanonicalWorkspaceV3Graph(v3, CanonicalV3ExportMode.INCLUDE_SECRETS)
        val decodedV3 = decodeCanonicalWorkspaceV3(encodedV3)
        assertEquals(v3, decodedV3.graph)
        assertEquals(workspace, decodedV3.graph.toWorkspaceV2())

        val redactedV3 = encodeCanonicalWorkspaceV3Graph(v3, CanonicalV3ExportMode.REDACT_SECRETS)
        assertFalse(secret in redactedV3)

        val exchange = encodeCanonicalWorkspaceExchange(workspace, CanonicalWorkspaceExportMode.INCLUDE_SECRETS)
        assertEquals(workspace.automations, decodeCanonicalWorkspaceExchange(exchange).workspace.automations)
        val redactedV1 = encodeCanonicalWorkspaceExchange(workspace, CanonicalWorkspaceExportMode.REDACT_SECRETS)
        assertFalse(secret in redactedV1)
        assertFalse(sensitive in redactedV1)
        assertFalse("keep spaces" in redactedV1)

        // Exact stepLabel whitespace survives plain v2 JSON serialization too.
        assertEquals(workspace, json.decodeFromString<Workspace>(json.encodeToString(workspace)))
    }
}
