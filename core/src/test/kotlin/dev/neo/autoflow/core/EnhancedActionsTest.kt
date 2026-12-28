package dev.neo.autoflow.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EnhancedActionsTest {
    @Test
    fun launchAppStackModesAndCloseAppRoundTripCanonicalV2AndV3() {
        val automation = Automation(
            id = "enhanced-apps-1",
            name = "应用栈与强杀测试",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.LaunchApp("com.example.demo", launchMode = AppLaunchMode.NEW_TASK),
                Action.LaunchApp("com.example.demo", launchMode = AppLaunchMode.CLEAR_TASK),
                Action.LaunchApp("com.example.demo", launchMode = AppLaunchMode.EXCLUDE_RECENTS),
                Action.CloseApp("com.example.demo", method = CloseAppMethod.WIRELESS_ADB),
                Action.CloseApp("com.example.demo", method = CloseAppMethod.ROOT_FORCE_STOP),
                Action.CloseApp("com.example.demo", method = CloseAppMethod.AUTO),
                Action.GoHome(),
                Action.OpenSystemSettings(SystemSettingsTarget.APPLICATION_DETAILS, "com.example.demo"),
                Action.CancelNotifications(),
                Action.SetAlarm(7, 30, "起床 \${date}", skipUi = true),
                Action.SetTimer(90, "倒计时", skipUi = false),
                Action.DialNumber("10086"),
                Action.OpenDeepLink("weixin://dl/scan", "com.tencent.mm"),
                Action.WaitRandom(1, 2, "slept"),
                Action.RandomNumber(10, 20, "roll"),
                Action.FormatDateTime("yyyy-MM-dd", 3600, "fmt"),
                Action.DeviceInfoRead("m", "v", "n", "vol"),
                Action.FileDelete("note.txt"),
                Action.ScreenRotation(false),
                Action.ToggleWifi(true),
                Action.ToggleBluetooth(false),
                Action.ToggleMobileData(true),
                Action.ToggleAirplaneMode(false),
                Action.ToggleLocation(true),
                Action.ToggleDarkMode(DarkModeSetting.NIGHT),
                Action.TogglePowerSaver(true),
                Action.ToggleNfc(false),
                Action.GlobalKeyEvent(GlobalKeyAction.SCREENSHOT),
                Action.AppEnableState("com.example.demo", enabled = false),
                Action.SystemSettingWrite(SettingNamespace.GLOBAL, "animator_duration_scale", "0.5"),
            ),
        )
        assertEquals(emptyList<String>(), automation.validationErrors())

        val workspace = Workspace(automations = listOf(automation))
        val v3 = workspace.toCanonicalV3()
        val backFromV3 = v3.toWorkspaceV2()
        assertEquals(workspace, backFromV3)

        val exportedFull = encodeCanonicalWorkspaceExchange(workspace, CanonicalWorkspaceExportMode.INCLUDE_SECRETS)
        val imported = decodeCanonicalWorkspaceExchange(exportedFull)
        assertEquals(workspace, imported.workspace)

        val exportedRedacted = encodeCanonicalWorkspaceExchange(workspace, CanonicalWorkspaceExportMode.REDACT_SECRETS)
        assertTrue(exportedRedacted.contains("[REDACTED]"))
    }

    @Test
    fun enhancedCoreActionsExecuteInWorkflowEngine() = runBlocking {
        val delivered = mutableListOf<Action>()
        val automation = Automation(
            id = "enhanced-exec-1",
            name = "增强动作执行测试",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.RandomNumber(5, 5, "fixed_rand"),
                Action.FormatDateTime("EPOCH_S", 0, "ts"),
                Action.DeviceInfoRead("model", "os", "net", "vol"),
                Action.SetAlarm(9, 15, "值=\${fixed_rand}-\${model}"),
                Action.OpenDeepLink("amapuri://route/plan?v=\${net}"),
                Action.CloseApp("com.example.target", CloseAppMethod.ROOT_FORCE_STOP),
                Action.LaunchApp("com.example.target", launchMode = AppLaunchMode.NEW_TASK),
            ),
        )
        val report = WorkflowEngine().execute(
            automation = automation,
            initialVariables = mapOf("date" to "2026-12-25"),
            driver = { action ->
                delivered += action
                when (action) {
                    is Action.CloseApp -> "已通过 Root 强制停止"
                    is Action.LaunchApp -> "已请求启动（独立新任务栈）"
                    else -> ""
                }
            },
            deviceInfoReader = {
                DeviceInfoSnapshot(model = "Pixel 9", androidVersion = "15", networkType = "wifi", mediaVolumePercent = 60)
            },
        )
        assertTrue("Expected execution succeeded: ${report.message}", report.succeeded)
        assertEquals(7, report.steps.size)
        val alarm = delivered.filterIsInstance<Action.SetAlarm>().single()
        assertEquals("值=5-Pixel 9", alarm.message)
        val deepLink = delivered.filterIsInstance<Action.OpenDeepLink>().single()
        assertEquals("amapuri://route/plan?v=wifi", deepLink.uri)
        val close = delivered.filterIsInstance<Action.CloseApp>().single()
        assertEquals(CloseAppMethod.ROOT_FORCE_STOP, close.method)
        val launch = delivered.filterIsInstance<Action.LaunchApp>().single()
        assertEquals(AppLaunchMode.NEW_TASK, launch.launchMode)
    }

    @Test
    fun enhancedActionsRejectInvalidInputs() {
        val invalid = listOf(
            Action.CloseApp("not a package"),
            Action.OpenDeepLink("file:///etc/passwd"),
            Action.DialNumber("abc!@#"),
            Action.WaitRandom(10, 5),
            Action.RandomNumber(100, 10, "r"),
            Action.FormatDateTime("invalid[pattern", 0, "t"),
            Action.DeviceInfoRead("", "", "", ""),
            Action.FileDelete("../secret.txt"),
            Action.SetAlarm(25, 0),
            Action.SetTimer(0),
            Action.AppEnableState("bad pkg name"),
            Action.SystemSettingWrite(SettingNamespace.GLOBAL, "InvalidKey", "1"),
            Action.SystemSettingWrite(SettingNamespace.GLOBAL, "animator_duration_scale", "1;reboot"),
            Action.SystemSettingWrite(SettingNamespace.GLOBAL, "animator_duration_scale", "1 2"),
        )
        invalid.forEach { action ->
            val errors = Automation(name = "无效校验", trigger = Trigger.Manual, actions = listOf(action)).validationErrors()
            assertTrue("Expected validation error for $action", errors.isNotEmpty())
        }
    }

    @Test
    fun workflowXmlImportsVibrateActionAndRejectsOutOfRange() {
        val validXml = """<WorkflowData sr="" dvi="1" tv="1.0"><Task sr="task7"><id>7</id><nme>Vibrate Only</nme><Action sr="act0" ve="7"><code>61</code><Int sr="arg0" val="250"/></Action></Task></WorkflowData>"""
        val report = inspectWorkflowXml(validXml)
        assertTrue("Expected Vibrate 工作流 XML importable: ${report.tasks.firstOrNull()?.losses}", report.isImportable)
        assertEquals(listOf(Action.Vibrate(250)), report.requireAutomations().single().actions)

        val badXml = """<WorkflowData sr="" dvi="1" tv="1.0"><Task sr="task8"><id>8</id><nme>Bad Vibrate</nme><Action sr="act0" ve="7"><code>61</code><Int sr="arg0" val="0"/></Action></Task></WorkflowData>"""
        val badReport = inspectWorkflowXml(badXml)
        assertTrue("Expected out-of-range Vibrate XML rejected", !badReport.isImportable)
    }
}
