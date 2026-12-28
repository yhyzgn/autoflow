package dev.neo.autoflow.core

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DeviceEventTest {
    private val json = Json { encodeDefaults = true }

    @Test fun deviceEventNamesRoundTripThroughBackupAndExchangeFormats() {
        val automations = EventKind.entries.mapIndexed { index, event ->
            Automation(
                id = "event-$index",
                name = event.name,
                trigger = Trigger.DeviceEvent(event),
                actions = listOf(Action.Wait(1)),
                updatedAt = index.toLong(),
            )
        }
        val workspace = Workspace(automations = automations)
        val backup = json.encodeToString(workspace)
        assertEquals(workspace, json.decodeFromString<Workspace>(backup))
        EventKind.entries.forEach { event -> assertTrue(backup.contains("\"event\":\"${event.name}\"")) }

        val exchanged = decodeCanonicalWorkspaceExchange(
            encodeCanonicalWorkspaceExchange(workspace, CanonicalWorkspaceExportMode.INCLUDE_SECRETS),
        ).workspace
        assertEquals(automations, exchanged.automations)

        val canonicalV3 = decodeCanonicalWorkspaceV3(
            encodeCanonicalWorkspaceV3(workspace, CanonicalV3ExportMode.INCLUDE_SECRETS),
        ).graph.toWorkspaceV2()
        assertEquals(automations, canonicalV3.automations)
    }

    @Test fun deviceEventSummariesUsePlainChineseTitles() {
        val expected = mapOf(
            EventKind.CHARGING_CONNECTED to "接入电源时",
            EventKind.CHARGING_DISCONNECTED to "断开电源时",
            EventKind.BOOT_COMPLETED to "设备重启后",
            EventKind.SCREEN_OFF to "屏幕关闭时",
            EventKind.SCREEN_ON to "屏幕点亮时",
            EventKind.WIFI_CONNECTED to "Wi-Fi 已连接时",
            EventKind.WIFI_DISCONNECTED to "Wi-Fi 已断开时",
            EventKind.BATTERY_LOW to "电量不足时",
        )
        expected.forEach { (event, title) -> assertEquals(title, Trigger.DeviceEvent(event).summary()) }
    }
}
