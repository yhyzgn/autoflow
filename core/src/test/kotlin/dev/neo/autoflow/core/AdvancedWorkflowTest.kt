package dev.neo.autoflow.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AdvancedWorkflowTest {
    private val json = Json { encodeDefaults = true }

    @Test fun `global variables persist across mutations and locals shadow globals`() = runTest {
        val snapshots = mutableListOf<Map<String, String>>()
        val delivered = mutableListOf<Action>()
        val automation = Automation(actions = listOf(
            Action.Notify("全局初始", "\${counter}"),
            Action.SetVariable("counter", "local_99"),
            Action.Notify("局部覆盖", "\${counter}"),
            Action.SetGlobalVariable("counter", "42"),
            Action.VariableClear("counter"),
            Action.Notify("回到全局", "\${counter}"),
            Action.ClearGlobalVariable("counter"),
        ))
        val report = WorkflowEngine().execute(
            automation = automation,
            initialVariables = emptyMap(),
            driver = { delivered += it; "" },
            initialGlobalVariables = mapOf("counter" to "10"),
            onGlobalVariablesChange = { snapshots += it },
        )
        assertTrue(report.succeeded)
        assertEquals<List<Action>>(
            listOf(
                Action.Notify("全局初始", "10"),
                Action.Notify("局部覆盖", "local_99"),
                Action.Notify("回到全局", "42"),
            ),
            delivered,
        )
        assertEquals(listOf(mapOf("counter" to "42"), emptyMap()), snapshots)
        assertTrue(report.steps.none { "local_99" in it.message || "42" in it.message })
    }

    @Test fun `perform task passes parameters returns result and enforces recursion depth`() = runTest {
        val delivered = mutableListOf<Action>()
        val child = Automation(
            id = "child-add",
            name = "加法子任务",
            actions = listOf(
                Action.MathEval("\${par1} + \${par2}", "sum"),
                Action.Return("结果=\${sum}"),
            ),
        )
        val parent = Automation(
            id = "parent",
            name = "主流程",
            actions = listOf(
                Action.PerformTask("child-add", param1 = "17", param2 = "25", returnTo = "answer"),
                Action.Notify("子任务返回", "\${answer}"),
            ),
        )
        val report = WorkflowEngine().execute(
            automation = parent,
            initialVariables = mapOf("time" to "10:00", "date" to "2026-12-24", "task" to "主流程"),
            driver = { delivered += it; "" },
            taskResolver = { id -> if (id == "child-add") child else null },
        )
        assertTrue(report.succeeded)
        assertEquals<List<Action>>(listOf(Action.Notify("子任务返回", "结果=42")), delivered)
        assertTrue(report.steps.any { it.path.startsWith("1.sub.") })

        val recursive = Automation(id = "loop-self", actions = listOf(Action.PerformTask("loop-self")))
        val depthReport = WorkflowEngine().execute(
            automation = recursive,
            initialVariables = emptyMap(),
            driver = { "" },
            taskResolver = { id -> if (id == "loop-self") recursive else null },
        )
        assertFalse(depthReport.succeeded)
        assertTrue(depthReport.steps.last().message.contains("嵌套超过"))
    }

    @Test fun `json extract resolves nested paths arrays and rejects invalid input`() = runTest {
        val delivered = mutableListOf<Action>()
        val payload = """{"data":{"items":[{"title":"Alpha"},{"title":"Beta","count":7}],"empty":null}}"""
        val automation = Automation(actions = listOf(
            Action.SetVariable("raw", payload),
            Action.JsonExtract("\${raw}", "data.items[1].title", "name"),
            Action.JsonExtract("\${raw}", "data.items[1].count", "num"),
            Action.JsonExtract("\${raw}", "data.empty", "nil"),
            Action.Notify("提取", "\${name}-\${num}-\${nil}"),
        ))
        val report = WorkflowEngine().execute(automation, emptyMap(), { delivered += it; "" })
        assertTrue(report.succeeded)
        assertEquals<List<Action>>(listOf(Action.Notify("提取", "Beta-7-")), delivered)
        assertTrue(report.steps.none { "Beta" in it.message })

        val bad = Automation(actions = listOf(
            Action.JsonExtract("""{"a":1}""", "a.b[0]", "out"),
        ))
        val badReport = WorkflowEngine().execute(bad, emptyMap(), { "" })
        assertFalse(badReport.succeeded)
    }

    @Test fun `text transform supports all seven operations deterministically`() = runTest {
        val delivered = mutableListOf<Action>()
        val automation = Automation(actions = listOf(
            Action.TextTransform("  Hello, World  ", TextOperation.TRIM, saveAs = "t1"),
            Action.TextTransform("\${t1}", TextOperation.UPPERCASE, saveAs = "t2"),
            Action.TextTransform("\${t2}", TextOperation.LOWERCASE, saveAs = "t3"),
            Action.TextTransform("\${t3}", TextOperation.REPLACE, argument = "world", replacement = "autoflow", saveAs = "t4"),
            Action.TextTransform("\${t4}", TextOperation.LENGTH, saveAs = "len"),
            Action.TextTransform("\${t4}", TextOperation.SUBSTRING, argument = "0,5", saveAs = "sub"),
            Action.TextTransform("a,b,c", TextOperation.SPLIT_PICK, argument = ",", replacement = "2", saveAs = "picked"),
            Action.Notify("文本", "\${t4}|\${len}|\${sub}|\${picked}"),
        ))
        val report = WorkflowEngine().execute(automation, emptyMap(), { delivered += it; "" })
        assertTrue(report.succeeded)
        assertEquals<List<Action>>(listOf(Action.Notify("文本", "hello, autoflow|15|hello|b")), delivered)
    }

    @Test fun `battery read wifi read and device actions execute and round trip through v3`() = runTest {
        val delivered = mutableListOf<Action>()
        val automation = Automation(
            id = "full-device-flow",
            name = "设备与状态组合",
            trigger = Trigger.DeviceEvent(EventKind.HEADSET_PLUGGED),
            actions = listOf(
                Action.BatteryRead("lvl", "chg"),
                Action.WifiRead("wifi"),
                Action.StreamVolume(AudioStream.ALARM, 75),
                Action.AutoBrightness(true),
                Action.ScreenTimeout(120),
                Action.ShareText("电量 \${lvl}% 充电:\${chg} WiFi:\${wifi}", subject = "状态"),
            ),
            updatedAt = 789L,
        )
        val report = WorkflowEngine().execute(
            automation = automation,
            initialVariables = emptyMap(),
            driver = { delivered += it; "" },
            batteryReader = { BatterySnapshot(88, true) },
            wifiReader = { false },
        )
        assertTrue(report.succeeded)
        assertEquals(
            Action.ShareText("电量 88% 充电:true WiFi:false", subject = "状态"),
            delivered.last(),
        )

        val secret = "GLOBAL_API_KEY_SECRET"
        val workspace = Workspace(
            automations = listOf(
                automation,
                Automation(
                    id = "all-new-actions",
                    name = "全部新动作",
                    trigger = Trigger.DeviceEvent(EventKind.USER_PRESENT),
                    actions = listOf(
                        Action.SetGlobalVariable("api_key", secret),
                        Action.ClearGlobalVariable("api_key"),
                        Action.PerformTask("full-device-flow", param1 = "p1-$secret", param2 = "p2", returnTo = "ret"),
                        Action.Return("ok-$secret"),
                        Action.JsonExtract("""{"k":"$secret"}""", "k", "out"),
                        Action.TextTransform("  $secret  ", TextOperation.TRIM, saveAs = "trimmed"),
                    ),
                    updatedAt = 790L,
                ),
            ),
            globalVariables = mapOf("token" to secret),
        )

        val v3 = workspace.toCanonicalV3()
        val encodedV3 = encodeCanonicalWorkspaceV3Graph(v3, CanonicalV3ExportMode.INCLUDE_SECRETS)
        val decodedV3 = decodeCanonicalWorkspaceV3(encodedV3)
        assertEquals(v3, decodedV3.graph)
        assertEquals(workspace, decodedV3.graph.toWorkspaceV2())

        val redactedV3 = encodeCanonicalWorkspaceV3Graph(v3, CanonicalV3ExportMode.REDACT_SECRETS)
        assertFalse(secret in redactedV3)

        val exchangeV1 = encodeCanonicalWorkspaceExchange(workspace, CanonicalWorkspaceExportMode.INCLUDE_SECRETS)
        assertEquals(workspace.globalVariables, decodeCanonicalWorkspaceExchange(exchangeV1).workspace.globalVariables)
        val redactedV1 = encodeCanonicalWorkspaceExchange(workspace, CanonicalWorkspaceExportMode.REDACT_SECRETS)
        assertFalse(secret in redactedV1)

        assertEquals(workspace, json.decodeFromString<Workspace>(json.encodeToString(workspace)))
    }
}
