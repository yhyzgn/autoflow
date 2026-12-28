package dev.neo.autoflow.core

import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CanonicalWorkspaceExchangeTest {
    @Test fun `versioned exchange preserves explicit values and requested activation`() {
        val sourceWorkspace = Workspace(automations = listOf(
            Automation(
                id = "enabled-task", name = "Enabled request", enabled = true, trigger = Trigger.Manual,
                conditions = Conditions(charging = false, wifi = false, minimumBattery = 0),
                actions = listOf(Action.Wait(seconds = 5), Action.HttpRequest(
                    url = "https://example.test/path", body = "", saveAs = "", guard = null,
                )),
            ),
            Automation(id = "disabled-task", name = "Disabled request", enabled = false, trigger = Trigger.Manual),
        ))

        val encoded = encodeCanonicalWorkspaceExchange(sourceWorkspace, CanonicalWorkspaceExportMode.INCLUDE_SECRETS)
        val imported = decodeCanonicalWorkspaceExchange(encoded)

        assertEquals(CANONICAL_WORKSPACE_EXCHANGE_VERSION, imported.exchangeVersion)
        assertEquals(mapOf("enabled-task" to true, "disabled-task" to false), imported.requestedActivation)
        assertEquals(sourceWorkspace.automations, imported.workspace.automations)
        assertEquals(emptyList(), imported.workspace.runs)
        assertFalse(imported.workspace.paused)
        assertTrue(imported.workspace.keepScreenOn)
        assertTrue(encoded.contains("\"minimumBattery\":0"))
        assertTrue(encoded.contains("\"enabled\":false"))
        assertTrue(encoded.contains("\"body\":\"\""))
        assertTrue(encoded.contains("\"saveAs\":\"\""))
        assertTrue(encoded.contains("\"guard\":null"))
    }

    @Test fun `strict envelope rejects unknown fields and missing explicit presence without echoing values`() {
        val source = encodeCanonicalWorkspaceExchange(
            Workspace(automations = listOf(Automation(id = "safe", trigger = Trigger.Manual, actions = listOf(Action.Wait())))),
            CanonicalWorkspaceExportMode.INCLUDE_SECRETS,
        )
        val json = Json
        val root = json.parseToJsonElement(source).let { it as JsonObject }
        val unknown = JsonObject(root + ("privateMarker" to JsonPrimitive("secret-sentinel")))
        val failure = assertFailsWith<IllegalArgumentException> {
            decodeCanonicalWorkspaceExchange(json.encodeToString(JsonElement.serializer(), unknown))
        }
        assertFalse(failure.message.orEmpty().contains("secret-sentinel"))

        val workspace = root.getValue("workspace") as JsonObject
        val automation = workspace.getValue("automations").let { it as kotlinx.serialization.json.JsonArray }.single() as JsonObject
        val action = automation.getValue("actions").let { it as kotlinx.serialization.json.JsonArray }.single() as JsonObject
        val changedAction = JsonObject(action - "guard")
        val changedAutomation = JsonObject(automation + ("actions" to kotlinx.serialization.json.JsonArray(listOf(changedAction))))
        val changedWorkspace = JsonObject(workspace + ("automations" to kotlinx.serialization.json.JsonArray(listOf(changedAutomation))))
        val missingPresence = JsonObject(root + ("workspace" to changedWorkspace))
        assertFailsWith<IllegalArgumentException> {
            decodeCanonicalWorkspaceExchange(json.encodeToString(JsonElement.serializer(), missingPresence))
        }
    }

    @Test fun `redacted export never becomes an empty runnable secret configuration`() {
        val secret = "secret-sentinel"
        val source = encodeCanonicalWorkspaceExchange(
            Workspace(automations = listOf(Automation(
                id = "redacted", name = "Private title", trigger = Trigger.Manual,
                actions = listOf(Action.HttpRequest("https://example.test/$secret", body = secret, saveAs = "response")),
            ))),
        )
        assertFalse(source.contains(secret))
        assertTrue(source.contains("\"secretTreatment\":\"redacted\""))
        val failure = assertFailsWith<IllegalArgumentException> { decodeCanonicalWorkspaceExchange(source) }
        assertTrue(failure.message.orEmpty().contains("脱敏"))
        assertFalse(failure.message.orEmpty().contains(secret))
    }

    @Test fun `legacy workspace exchange remains readable`() {
        val imported = decodeCanonicalWorkspaceExchange(
            """{"schemaVersion":1,"automations":[{"id":"legacy","name":"Legacy","trigger":{"type":"dev.neo.autoflow.core.Trigger.Manual"},"actions":[{"type":"dev.neo.autoflow.core.Action.Wait","seconds":5}]}]}""",
        )
        assertEquals(null, imported.exchangeVersion)
        assertEquals(2, imported.workspace.schemaVersion)
        assertEquals(mapOf("legacy" to false), imported.requestedActivation)
    }

    @Test fun `authentic Tasker XML maps only proven Wait fields and reports every blocked action`() {
        val relative = Path.of("../docs/evidence/tasker-6.7.9-api30/130-ParityFormEvidence.tsk.xml")
        val fromRoot = Path.of("docs/evidence/tasker-6.7.9-api30/130-ParityFormEvidence.tsk.xml")
        val fixture = listOf(relative, fromRoot).firstOrNull(Files::isRegularFile)
            ?: error("Authentic Tasker XML evidence fixture is missing")
        val report = inspectTaskerXml(Files.readString(fixture))

        assertEquals("6.7.9", report.sourceVersion)
        assertEquals(64, report.sourceSha256.length)
        assertFalse(report.isImportable)
        assertEquals(mapOf("/Task[2]/Action[1]" to "Wait"), report.tasks.single().mappedActions)
        assertTrue(report.tasks.single().losses.any {
            it.path == "/Task[2]/Action[1]/se" && it.code == TaskerXmlLossCode.UNREPRESENTABLE_COMMON_FIELD
        })
        assertEquals(4, report.tasks.single().losses.count { it.code == TaskerXmlLossCode.UNSUPPORTED_ACTION })
        assertFailsWith<TaskerXmlImportException> { report.requireAutomations() }
    }

    @Test fun `synthetic minimal Wait XML maps seconds without inventing a real export fixture`() {
        val source = """<TaskerData sr="" dvi="1" tv="6.7.9"><Task sr="task1"><id>1</id><nme>Minimal Wait</nme><Action sr="act0" ve="7"><code>30</code><Int sr="arg0" val="0"/><Int sr="arg1" val="1"/><Int sr="arg2" val="0"/><Int sr="arg3" val="0"/><Int sr="arg4" val="0"/></Action></Task></TaskerData>"""
        val report = inspectTaskerXml(source)

        assertTrue(report.isImportable)
        assertEquals(listOf(Action.Wait(1)), report.requireAutomations().single().actions)
        assertEquals(64, report.sourceSha256.length)
    }

    @Test fun `authentic native minimal Wait export imports successfully`() {
        val source = Files.readString(Path.of("../docs/evidence/tasker-6.7.9-native-closure/NativeWaitMinimal.tsk.xml"))
        val report = inspectTaskerXml(source)
        assertTrue(report.isImportable)
        assertEquals("1fa3ed5", report.sourceSha256.take(7))
        val task = report.requireAutomations().single()
        assertEquals("NativeWaitMinimal", task.name)
        assertEquals(listOf(Action.Wait(1)), task.actions)
        assertFalse(task.enabled)
    }

    @Test fun `Tasker XML refuses DTD and external entity input`() {
        val source = """<!DOCTYPE TaskerData [<!ENTITY x SYSTEM "file:///secret.xml">]><TaskerData tv="6.7.9"><Task sr="task1"><id>1</id><nme>&x;</nme></Task></TaskerData>"""
        val failure = assertFailsWith<IllegalArgumentException> { inspectTaskerXml(source) }
        assertFalse(failure.message.orEmpty().contains("secret.xml"))
    }
}
