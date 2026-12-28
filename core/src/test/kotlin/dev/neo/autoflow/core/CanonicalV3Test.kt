package dev.neo.autoflow.core

import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CanonicalV3Test {
    private val json = Json { encodeDefaults = true }
    private fun workspace() = Workspace(automations = listOf(Automation(
        id = "v3-test", name = "V3 test", trigger = Trigger.Manual, enabled = true,
        actions = listOf(Action.SetVariable("result", "ok"), Action.HttpRequest("https://example.test/", body = "\${result}", saveAs = ""), Action.Notify("Test", "\${result}")),
        updatedAt = 123,
    )))

    @Test fun `fourteen existing goldens survive v2 v3 v2 byte for byte`() {
        val root = Path.of(requireNotNull(javaClass.getResource("/canonical-fixtures/v2/golden")).toURI())
        Files.list(root).use { paths -> paths.filter { it.toString().endsWith(".json") }.forEach { path ->
            val source = Files.readString(path)
            val old = json.decodeFromString<Workspace>(source)
            val graph = old.toCanonicalV3()
            val decoded = decodeCanonicalWorkspaceV3Graph(json.encodeToString(graph))
            assertEquals(source, json.encodeToString(decoded.toWorkspaceV2()), path.fileName.toString())
        } }
    }

    @Test fun `schedule admission action and guard traces remain unchanged`() = runBlocking {
        val guard = ActionGuard(predicates = listOf(ActionGuardPredicate(ActionGuardOperator.EQUALS, "\${literal}", "\${literal}")), connectors = emptyList())
        val old = workspace().copy(automations = listOf(workspace().automations.single().copy(
            trigger = Trigger.Daily(2, 30, (1..7).toSet()), conditions = Conditions(true, true, 42),
            actions = listOf(Action.SetVariable("result", "ok"), Action.Branch("result", "ok", listOf(Action.HttpRequest("https://example.test/", body = "\${result}", saveAs = "response", guard = guard)), emptyList())),
        )))
        val projected = old.toCanonicalV3().toWorkspaceV2()
        val now = Instant.parse("2026-03-08T06:59:59Z")
        assertEquals(old.automations.single().trigger.nextAfter(now, ZoneId.of("America/New_York")), projected.automations.single().trigger.nextAfter(now, ZoneId.of("America/New_York")))
        assertEquals(old.automations.single().conditions, projected.automations.single().conditions)
        suspend fun trace(automation: Automation): Pair<ExecutionReport, List<Action>> {
            val actions = mutableListOf<Action>()
            val report = WorkflowEngine().execute(automation, emptyMap(), { action -> actions += action; "actual-response" })
            return report to actions
        }
        assertEquals(trace(old.automations.single()), trace(projected.automations.single()))
    }

    @Test fun `unrepresentable v3 metadata is never silently downgraded`() {
        val graph = workspace().toCanonicalV3()
        val task = graph.tasks.single()
        val node = task.nodes.first()
        val changes = listOf(
            graph.copy(tasks = listOf(task.copy(label = ""))),
            graph.copy(tasks = listOf(task.copy(keepRunning = true))),
            graph.copy(tasks = listOf(task.copy(nodes = listOf(node.copy(provenance = mapOf("nativeId" to "123"))) + task.nodes.drop(1)))),
            graph.copy(tasks = listOf(task.copy(nodes = listOf(node.copy(params = node.params.mapValues { (_, entry) -> entry.copy(hidden = true) })) + task.nodes.drop(1)))),
            graph.copy(settings = graph.settings.copy(paused = true), tasks = listOf(task.copy(displayOrder = 5))),
        )
        changes.forEach { assertFailsWith<IllegalArgumentException> { it.toWorkspaceV2() } }
    }

    @Test fun `graph preserves requested activation independently from import hold`() {
        val graph = workspace().toCanonicalV3(importHolds = setOf("v3-test"))
        assertTrue(graph.tasks.single().activation.scheduledEnabled)
        assertTrue(graph.tasks.single().activation.importHold)
        assertFalse(graph.toWorkspaceV2(honorImportHolds = true).automations.single().enabled)
        assertTrue(graph.toWorkspaceV2().automations.single().enabled)
        val imported = decodeCanonicalWorkspaceV3(encodeCanonicalWorkspaceV3Graph(graph, CanonicalV3ExportMode.INCLUDE_SECRETS))
        assertEquals(mapOf("v3-test" to true), imported.requestedActivation)
        assertEquals(graph, imported.graph)
    }

    @Test fun `field type domain binding sensitivity and owned spec revision are enforced`() {
        val graph = workspace().toCanonicalV3()
        val task = graph.tasks.single()
        val node = task.nodes[1]
        fun mutate(key: String, entry: CanonicalValueEntry): WorkspaceV3 = graph.copy(tasks = listOf(task.copy(nodes = task.nodes.map { if (it == node) node.copy(params = node.params + (key to entry)) else it })))
        listOf(
            mutate("method", CanonicalValueEntry(CanonicalValue.IntegerValue(0), CanonicalSensitivity.PUBLIC)),
            mutate("method", CanonicalValueEntry(CanonicalValue.StringValue("PATCH"), CanonicalSensitivity.PUBLIC)),
            mutate("method", CanonicalValueEntry(CanonicalValue.TemplateValue("autoflowTemplateV2", "GET"), CanonicalSensitivity.PUBLIC)),
            mutate("url", node.params.getValue("url").copy(sensitivity = CanonicalSensitivity.PUBLIC)),
            mutate("url", CanonicalValueEntry(CanonicalValue.TemplateValue("autoflowTemplateV2", "http://example.test/"), CanonicalSensitivity.SECRET)),
            graph.copy(specs = graph.specs.map { if (it.id == node.typeId) it.copy(fields = it.fields.map { f -> f.copy(sensitivity = CanonicalSensitivity.PUBLIC) }) else it }),
            graph.copy(specs = graph.specs.map { if (it.id == "autoflow.context.time") it.copy(specVersion = 2) else it }),
            graph.copy(specs = graph.specs.map { if (it.id == "autoflow.context.event") it.copy(fields = emptyList()) else it }),
            graph.copy(tasks = listOf(task.copy(nodes = task.nodes.map { if (it == node) it.copy(specVersion = 2) else it }))),
        ).forEach { assertFailsWith<IllegalArgumentException> { it.validateCanonicalV3() } }
    }

    @Test fun `typed unset empty null zero and false remain distinct and nested values are checked`() {
        val values = listOf(CanonicalValue.Unset, CanonicalValue.Null, CanonicalValue.StringValue(""), CanonicalValue.IntegerValue(0), CanonicalValue.BooleanValue(false), CanonicalValue.ArrayValue(emptyList()), CanonicalValue.ObjectValue(emptyMap()))
        val graph = workspace().toCanonicalV3().copy(data = values.mapIndexed { index, value -> CanonicalData("data-$index", "item$index", CanonicalDataScope.GLOBAL, CanonicalDataLifetime.GLOBAL_PERSISTENT, CanonicalSerialization.JSON, value, CanonicalSensitivity.PUBLIC) })
        assertEquals(graph, decodeCanonicalWorkspaceV3Graph(json.encodeToString(graph)))
        val nested = CanonicalValue.ObjectValue(mapOf("amount" to CanonicalValue.DecimalValue("not-a-decimal")))
        val bad = graph.copy(data = listOf(graph.data.first().copy(value = CanonicalValue.ArrayValue(listOf(nested)))))
        assertFailsWith<IllegalArgumentException> { bad.validateCanonicalV3() }
        val dangling = graph.copy(data = listOf(graph.data.first().copy(value = CanonicalValue.ReferenceValue("scene", "missing"))))
        assertFailsWith<IllegalArgumentException> { dangling.validateCanonicalV3() }
        assertFailsWith<IllegalArgumentException> { graph.copy(tasks = graph.tasks + graph.tasks.single().copy(id = "other")).validateCanonicalV3() }
    }

    @Test fun `raw graph envelope and legacy reject equal and escaped duplicate keys`() {
        val raw = json.encodeToString(workspace().toCanonicalV3())
        val envelope = encodeCanonicalWorkspaceV3(workspace(), CanonicalV3ExportMode.INCLUDE_SECRETS)
        val legacy = json.encodeToString(workspace())
        listOf(raw, envelope, legacy).forEachIndexed { index, source ->
            listOf(source.replaceFirst("\"schemaVersion\":", "\"schemaVersion\":3,\"schemaVersion\":"), source.replaceFirst("\"schemaVersion\":", "\"schemaVersion\":3,\"schema\\u0056ersion\":"))
                .forEach { duplicate -> assertFailsWith<IllegalArgumentException> { if (index == 0) decodeCanonicalWorkspaceV3Graph(duplicate) else decodeCanonicalWorkspaceExchange(duplicate) } }
        }
        assertFailsWith<IllegalArgumentException> { decodeCanonicalWorkspaceV3Graph(raw.replaceFirst("\"specSchemaVersion\":1,", "")) }
        assertFailsWith<IllegalArgumentException> { decodeCanonicalWorkspaceV3Graph(raw.replaceFirst("\"schemaVersion\":3", "\"schemaVersion\":4")) }
        assertFailsWith<IllegalArgumentException> { decodeCanonicalWorkspaceV3Graph("[".repeat(65) + "]".repeat(65)) }
    }

    @Test fun `secret manifest and redacted values cannot be installed or retagged`() {
        val old = workspace().copy(automations = workspace().automations.map { it.copy(actions = listOf(Action.HttpRequest("https://secret.test/token", body = "SECRET_BODY"))) })
        val source = encodeCanonicalWorkspaceV3(old)
        assertFalse("SECRET_BODY" in source)
        assertFalse("secret.test" in source)
        assertTrue("redacted" in source)
        assertFailsWith<IllegalArgumentException> { decodeCanonicalWorkspaceV3(source) }
        val included = encodeCanonicalWorkspaceV3(old, CanonicalV3ExportMode.INCLUDE_SECRETS)
        assertFailsWith<IllegalArgumentException> { decodeCanonicalWorkspaceV3(included.replace("\"SECRET\"", "\"PUBLIC\"")) }
        assertFailsWith<IllegalArgumentException> { decodeCanonicalWorkspaceV3(included.replace("\"secretPaths\":[", "\"secretPaths\":[\"/bogus\",")) }
    }
    @Test fun `concrete project scene modifier extension and evidence fields survive exchange`() {
        fun text(key: String) = CanonicalFieldSpec(key, CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(100, true), CanonicalValue.StringValue(""))
        fun spec(id: String, kind: CanonicalSpecKind, fields: List<CanonicalFieldSpec>, slots: Set<String> = emptySet()) = CanonicalSpec(id, kind, specVersion = 1, availability = if (kind == CanonicalSpecKind.EXTENSION) CanonicalAvailability.CONDITIONAL else CanonicalAvailability.ACTIVE, fields = fields, evidence = listOf("synthetic-structural-fixture-not-native"), childSlots = slots)
        fun values(vararg entries: Pair<String, String>) = entries.associate { (key, value) -> key to CanonicalValueEntry(CanonicalValue.StringValue(value), CanonicalSensitivity.PUBLIC, hidden = true) }
        val source = workspace().toCanonicalV3()
        val task = source.tasks.single().id
        val projectSpec = spec("fixture.project", CanonicalSpecKind.PROJECT, listOf(text("note")))
        val sceneSpec = spec("fixture.scene", CanonicalSpecKind.SCENE, listOf(text("background")))
        val componentSpec = spec("fixture.component", CanonicalSpecKind.COMPONENT, listOf(text("content")), setOf("children"))
        val modifierSpec = spec("fixture.modifier", CanonicalSpecKind.MODIFIER, listOf(text("padding")))
        val extensionSpec = spec("fixture.extension", CanonicalSpecKind.EXTENSION, listOf(text("config"), text("result.name"), text("update.mode")))
        val graph = source.copy(
            specs = source.specs + listOf(projectSpec, sceneSpec, componentSpec, modifierSpec, extensionSpec),
            projects = listOf(CanonicalProject("project", "Fixture", memberTaskIds = listOf(task), properties = CanonicalTypedValues(projectSpec.id, 1, values("note" to "")))),
            scenes = listOf(CanonicalScene("scene", "Responsive fixture", CanonicalSceneVersion.RESPONSIVE_V2, CanonicalTypedValues(sceneSpec.id, 1, values("background" to "white")), listOf(CanonicalSceneComponent("root", componentSpec.id, 1, values("content" to ""), listOf(CanonicalSceneModifier(modifierSpec.id, 1, values("padding" to "0"))), mapOf("children" to listOf(CanonicalSceneComponent("child", componentSpec.id, 1, values("content" to "child")))))), listOf(CanonicalSceneEventBinding("tap", task, 7)))),
            extensions = listOf(CanonicalExtension(extensionSpec.id, CanonicalExtensionKind.ACTION, "fixture.provider", "sha256:fixture", 1, 1, values("config" to ""), listOf("fixture.permission"), values("result.name" to "result"), values("update.mode" to "manual"), "Provider unavailable; configuration only")),
            runs = listOf(CanonicalRunEvidence("run", task, "v3-test", "Snapshot", 1, status = CanonicalRunStatus.PAUSED, source = "fixture", message = "paused", steps = listOf(CanonicalStepEvidence("1", "Wait", false, "cancelled", false, "failed", mapOf("type" to "string"))), cancellationCause = "user")),
        )
        assertEquals(graph, decodeCanonicalWorkspaceV3(encodeCanonicalWorkspaceV3Graph(graph, CanonicalV3ExportMode.INCLUDE_SECRETS)).graph)
        assertFailsWith<IllegalArgumentException> { graph.toWorkspaceV2() }
        assertFailsWith<IllegalArgumentException> { graph.copy(scenes = graph.scenes.map { it.copy(eventBindings = listOf(CanonicalSceneEventBinding("tap", "missing"))) }).validateCanonicalV3() }
    }
}
