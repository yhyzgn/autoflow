package dev.neo.autoflow.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DeviceActionsTest {
    private val json = Json { encodeDefaults = true }
    private val guard = ActionGuard(predicates = listOf(ActionGuardPredicate(ActionGuardOperator.EQUALS, "literal", "literal")), connectors = emptyList())

    @Test fun `ringer mode validates version and supports all three modes`() {
        RingerMode.entries.forEach { assertTrue(automation(Action.RingerMode(it)).validationErrors().isEmpty()) }
        assertTrue(automation(Action.RingerMode(version = 2)).validationErrors().isNotEmpty())
    }

    @Test fun `media volume accepts inclusive percent range and rejects invalid values and version`() {
        listOf(0, 50, 100).forEach { assertTrue(automation(Action.MediaVolume(it)).validationErrors().isEmpty()) }
        listOf(Int.MIN_VALUE, -1, 101, Int.MAX_VALUE).forEach { assertTrue(automation(Action.MediaVolume(it)).validationErrors().isNotEmpty()) }
        assertTrue(automation(Action.MediaVolume(version = 2)).validationErrors().isNotEmpty())
    }

    @Test fun `screen brightness accepts inclusive percent range and rejects invalid values and version`() {
        listOf(0, 50, 100).forEach { assertTrue(automation(Action.ScreenBrightness(it)).validationErrors().isEmpty()) }
        listOf(Int.MIN_VALUE, -1, 101, Int.MAX_VALUE).forEach { assertTrue(automation(Action.ScreenBrightness(it)).validationErrors().isNotEmpty()) }
        assertTrue(automation(Action.ScreenBrightness(version = 2)).validationErrors().isNotEmpty())
    }

    @Test fun `ringer modes roundtrip workspace canonical envelope and v3 including guards`() {
        RingerMode.entries.forEach { roundtrip(Action.RingerMode(it, guard = guard)) }
    }

    @Test fun `media volume roundtrips workspace canonical envelope and v3 including endpoints`() {
        listOf(0, 37, 100).forEach { roundtrip(Action.MediaVolume(it, guard = guard)) }
    }

    @Test fun `screen brightness roundtrips workspace canonical envelope and v3 including endpoints`() {
        listOf(0, 63, 100).forEach { roundtrip(Action.ScreenBrightness(it, guard = guard)) }
    }

    @Test fun `unknown malformed and future action data rejects entire mixed backup`() {
        val workspace = Workspace(automations = listOf(automation(Action.Wait(1)), automation(Action.RingerMode(), Action.MediaVolume(37), Action.ScreenBrightness(63)).copy(id = "device-second")))
        val source = json.encodeToString(workspace)
        listOf(
            source.replace("\"version\":1", "\"version\":2"),
            source.replace("Action.MediaVolume", "Action.UnknownDeviceAction"),
            source.replace("\"mode\":\"RINGING\"", "\"mode\":\"UNKNOWN\""),
            source.replace("\"percent\":37", "\"percent\":101"),
            source.replace("\"percent\":63", "\"percent\":-1"),
            source.replace("\"percent\":37", "\"percent\":1.5"),
            source.replace("\"percent\":37", "\"percent\":2147483648"),
            source.replace("\"percent\":37", "\"unknown\":true,\"percent\":37"),
        ).forEach { invalid ->
            assertTrue(invalid != source)
            assertFailsWith<IllegalArgumentException> { decodeCanonicalWorkspaceExchange(invalid) }
        }
        val canonical = encodeCanonicalWorkspaceV3(workspace, CanonicalV3ExportMode.INCLUDE_SECRETS)
        listOf(
            canonical.replace("autoflow.action.media-volume", "autoflow.action.unknown-device-action"),
            canonical.replace("\"value\":37", "\"value\":101"),
            canonical.replace("\"value\":63", "\"value\":2147483648"),
            canonical.replace("\"specVersion\":1", "\"specVersion\":2"),
        ).forEach { invalid ->
            assertTrue(invalid != canonical)
            assertFailsWith<IllegalArgumentException> { decodeCanonicalWorkspaceV3(invalid).graph.toWorkspaceV2() }
        }
    }

    @Test fun `old workspace bytes and saved canonical graphs remain compatible`() {
        val source = requireNotNull(javaClass.getResource("/canonical-fixtures/v2/golden/all-actions-nested-branches.json")).readText()
        val workspace = decodeCanonicalWorkspaceExchange(source).workspace
        assertEquals(source, json.encodeToString(workspace))
        val graph = workspace.toCanonicalV3()
        val older = graph.copy(specs = graph.specs.filterNot { it.id in setOf("autoflow.action.ringer-mode", "autoflow.action.media-volume", "autoflow.action.screen-brightness") })
        assertEquals(workspace, decodeCanonicalWorkspaceV3Graph(json.encodeToString(older)).toWorkspaceV2())
        assertFailsWith<IllegalArgumentException> { older.copy(specs = older.specs.filterNot { it.id == "autoflow.action.wait" }).toWorkspaceV2() }
    }

    @Test fun `successful device actions record only the configured safe result not driver output`() = runBlocking {
        val report = WorkflowEngine().execute(automation(Action.RingerMode(RingerMode.VIBRATE), Action.MediaVolume(50), Action.ScreenBrightness(63)), emptyMap(), { "SECRET_DRIVER_RESPONSE" })
        assertTrue(report.succeeded)
        assertEquals(listOf("已切换为振动", "媒体音量已设为 50%", "屏幕亮度已设为 63%"), report.steps.map { it.message })
        assertTrue(report.steps.all { it.success })
        assertFalse(json.encodeToString(report.steps).contains("SECRET_DRIVER_RESPONSE"))
    }

    @Test fun `unavailable capability, missing permission or rejected system write fails the step and stops later effects`() = runBlocking {
        listOf(
            Action.RingerMode() to "需要勿扰权限",
            Action.RingerMode(RingerMode.VIBRATE) to "此设备没有振动器",
            Action.ScreenBrightness() to "需要修改系统设置的权限",
            Action.MediaVolume() to "系统拒绝修改媒体音量",
        ).forEach { (action, reason) ->
            var calls = 0
            val report = WorkflowEngine().execute(automation(action, Action.MediaVolume(10)), emptyMap(), { calls++; error(reason) })
            assertFalse(report.succeeded)
            assertEquals(1, calls)
            assertEquals(reason, report.steps.single().message)
            assertFalse(report.steps.single().success)
        }
    }

    @Test fun `cancelled device action is not recorded as success or failure`() {
        val steps = mutableListOf<StepLog>()
        assertFailsWith<CancellationException> {
            runBlocking { WorkflowEngine().execute(automation(Action.MediaVolume()), emptyMap(), { throw CancellationException() }, steps::add) }
        }
        assertTrue(steps.isEmpty())
    }

    private fun automation(vararg actions: Action) = Automation(id = "device-actions", trigger = Trigger.Manual, actions = actions.toList(), updatedAt = 123)

    private fun roundtrip(action: Action) {
        val workspace = Workspace(automations = listOf(automation(action)))
        assertEquals(workspace, json.decodeFromString<Workspace>(json.encodeToString(workspace)))
        assertEquals(workspace, decodeCanonicalWorkspaceExchange(encodeCanonicalWorkspaceExchange(workspace, CanonicalWorkspaceExportMode.INCLUDE_SECRETS)).workspace)
        assertEquals(workspace, decodeCanonicalWorkspaceV3Graph(json.encodeToString(workspace.toCanonicalV3())).toWorkspaceV2())
        assertEquals(workspace.automations, decodeCanonicalWorkspaceV3(encodeCanonicalWorkspaceV3(workspace, CanonicalV3ExportMode.INCLUDE_SECRETS)).graph.toWorkspaceV2().automations)
    }
}
