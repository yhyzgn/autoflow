package dev.neo.autoflow.core

import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CanonicalTypedValuesTest {
    private val json = Json { encodeDefaults = true }
    private fun entry(value: CanonicalValue, sensitivity: CanonicalSensitivity = CanonicalSensitivity.PUBLIC) = CanonicalValueEntry(value, sensitivity, hidden = true)
    private fun field(key: String, type: CanonicalFieldType, limits: CanonicalFieldConstraints, sensitivity: CanonicalSensitivity = CanonicalSensitivity.PUBLIC) =
        CanonicalFieldSpec(key, type, limits, CanonicalValue.Unset, sensitivity = sensitivity, defaultKnowledge = CanonicalDefaultKnowledge.UNSET)

    private fun fixture(): WorkspaceV3 {
        val base = Workspace(automations = listOf(Automation(id = "typed", name = "Typed fixture", trigger = Trigger.Manual, actions = listOf(Action.Wait(1))))).toCanonicalV3()
        val payload = CanonicalSpec("fixture.document", CanonicalSpecKind.DATA, specVersion = 2, availability = CanonicalAvailability.ACTIVE, fields = listOf(
            field("token/~", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(100, false), CanonicalSensitivity.SECRET),
            field("task", CanonicalFieldType.REFERENCE, CanonicalFieldConstraints.Reference("task")),
        ), evidence = listOf("synthetic-typed-contract-not-native"))
        val fields = listOf(
            field("amount", CanonicalFieldType.DECIMAL, CanonicalFieldConstraints.Decimal("-2.50", "2.50")),
            field("app", CanonicalFieldType.APP, CanonicalFieldConstraints.App(allowActivity = true)),
            field("icon", CanonicalFieldType.ICON, CanonicalFieldConstraints.Icon(setOf(CanonicalIconSource.CONTENT_URI, CanonicalIconSource.RESOURCE))),
            field("bundle", CanonicalFieldType.BUNDLE_SELECT, CanonicalFieldConstraints.BundleSelect("fixture.provider", "fixture.bundle", 2)),
            field("document", CanonicalFieldType.STRUCTURED, CanonicalFieldConstraints.Structured(payload.id, payload.specVersion)),
            field("secrets", CanonicalFieldType.ARRAY, CanonicalFieldConstraints.Array(CanonicalArrayElementSpec(CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(100, false), sensitivity = CanonicalSensitivity.SECRET), 2)),
            field("nothing", CanonicalFieldType.NULL, CanonicalFieldConstraints.NullValue),
        )
        val spec = CanonicalSpec("fixture.typed-action", CanonicalSpecKind.ACTION, specVersion = 1, availability = CanonicalAvailability.ACTIVE, fields = fields, evidence = listOf("synthetic-typed-contract-not-native"))
        val params = mapOf(
            "amount" to entry(CanonicalValue.DecimalValue("1.2500")),
            "app" to entry(CanonicalValue.AppValue("fixture.app", ".MainActivity")),
            "icon" to entry(CanonicalValue.IconValue(CanonicalIconValue.ContentUri("content://fixture.provider/icon/1"))),
            "bundle" to entry(CanonicalValue.BundleSelectionValue("fixture.provider", "fixture.bundle", 2, mapOf("number" to entry(CanonicalValue.BundleInt32Value(0)), "token" to entry(CanonicalValue.BundleStringValue("BUNDLE_SECRET"), CanonicalSensitivity.SECRET)))),
            "document" to entry(CanonicalValue.StructuredValue(payload.id, payload.specVersion, mapOf("token/~" to entry(CanonicalValue.StringValue("NESTED_SECRET"), CanonicalSensitivity.SECRET), "task" to entry(CanonicalValue.ReferenceValue("task", base.tasks.single().id))))),
            "secrets" to entry(CanonicalValue.ArrayValue(listOf(CanonicalValue.StringValue("ARRAY_SECRET")))),
            "nothing" to entry(CanonicalValue.Null),
        )
        return base.copy(
            specs = base.specs + listOf(payload, spec),
            bundleSchemas = listOf(CanonicalBundleSchema("fixture.provider", "fixture.bundle", 2, listOf(CanonicalBundleFieldSpec("number", CanonicalBundleFieldType.INT32, true), CanonicalBundleFieldSpec("token", CanonicalBundleFieldType.STRING, true, CanonicalSensitivity.SECRET)))),
            tasks = base.tasks.map { task -> task.copy(nodes = listOf(CanonicalActionNode("typed-node", spec.id, spec.specVersion, params, CanonicalCommonFields()))) },
        )
    }

    private fun WorkspaceV3.withValue(key: String, value: CanonicalValue): WorkspaceV3 = copy(tasks = tasks.map { task -> task.copy(nodes = task.nodes.map { node -> node.copy(params = node.params + (key to node.params.getValue(key).copy(value = value))) }) })

    @Test fun `typed app icon decimal arrays structured and Bundle retain exact values through exchange`() {
        val graph = fixture()
        val source = encodeCanonicalWorkspaceV3Graph(graph, CanonicalV3ExportMode.INCLUDE_SECRETS)
        assertEquals(graph, decodeCanonicalWorkspaceV3(source).graph)
        assertEquals(graph, decodeCanonicalWorkspaceV3Graph(json.encodeToString(graph)))
        assertFailsWith<IllegalArgumentException> { graph.toWorkspaceV2() }
    }

    @Test fun `typed nested values reject wrong domain provider schema missing fields and dangling references`() {
        val graph = fixture()
        val node = graph.tasks.single().nodes.single()
        val bundle = node.params.getValue("bundle").value as CanonicalValue.BundleSelectionValue
        val document = node.params.getValue("document").value as CanonicalValue.StructuredValue
        listOf(
            graph.withValue("amount", CanonicalValue.DecimalValue("2.51")),
            graph.withValue("amount", CanonicalValue.DecimalValue("NaN")),
            graph.withValue("app", CanonicalValue.AppValue("../unsafe", ".MainActivity")),
            graph.withValue("icon", CanonicalValue.IconValue(CanonicalIconValue.ContentUri("file:///private/icon"))),
            graph.withValue("icon", CanonicalValue.IconValue(CanonicalIconValue.Resource("fixture.app", "drawable/../icon"))),
            graph.withValue("bundle", bundle.copy(providerId = "other.provider")),
            graph.withValue("bundle", bundle.copy(fields = bundle.fields + ("number" to entry(CanonicalValue.BundleInt64Value(0))))),
            graph.withValue("bundle", bundle.copy(fields = bundle.fields - "token")),
            graph.withValue("bundle", bundle.copy(fields = bundle.fields + ("extra" to entry(CanonicalValue.BundleStringValue("ignored"))))),
            graph.withValue("document", document.copy(schemaVersion = 1)),
            graph.withValue("document", document.copy(fields = document.fields + ("task" to entry(CanonicalValue.ReferenceValue("task", "missing"))))),
            graph.withValue("document", document.copy(fields = document.fields + ("token/~" to entry(CanonicalValue.StringValue("not-public"))))),
            graph.withValue("secrets", CanonicalValue.ArrayValue(listOf(CanonicalValue.IntegerValue(1)))),
            graph.withValue("secrets", CanonicalValue.ArrayValue(List(3) { CanonicalValue.StringValue("too-many") })),
            graph.copy(bundleSchemas = graph.bundleSchemas + graph.bundleSchemas.single()),
        ).forEach { assertFailsWith<IllegalArgumentException> { it.validateCanonicalV3() } }
        val spec = graph.specs.last()
        listOf(
            spec.fields.first().copy(type = CanonicalFieldType.STRING),
            spec.fields.first().copy(defaultKnowledge = CanonicalDefaultKnowledge.UNKNOWN),
            spec.fields.first().copy(constraints = CanonicalFieldConstraints.Decimal("3", "2")),
        ).forEach { bad -> assertFailsWith<IllegalArgumentException> { graph.copy(specs = graph.specs.dropLast(1) + spec.copy(fields = listOf(bad) + spec.fields.drop(1))).validateCanonicalV3() } }
    }

    @Test fun `redaction traverses structured Bundle data defaults and typed secret array elements`() {
        val sourceGraph = fixture()
        val document = sourceGraph.tasks.single().nodes.single().params.getValue("document").value
        val graph = sourceGraph.copy(
            specs = sourceGraph.specs.map { spec -> if (spec.id == "fixture.typed-action") spec.copy(fields = spec.fields.map { field -> if (field.key == "document") field.copy(default = document, defaultKnowledge = CanonicalDefaultKnowledge.VALUE) else field }) else spec },
            data = listOf(CanonicalData("document-data", "document", CanonicalDataScope.GLOBAL, CanonicalDataLifetime.GLOBAL_PERSISTENT, CanonicalSerialization.JSON, document, CanonicalSensitivity.PUBLIC)),
        )
        val source = encodeCanonicalWorkspaceV3Graph(graph)
        listOf("BUNDLE_SECRET", "NESTED_SECRET", "ARRAY_SECRET").forEach { assertFalse(it in source) }
        assertTrue("token~1~0/value" in source)
        assertTrue("/default/fields/token~1~0/value" in source)
        assertTrue("/secrets/value/values/0" in source)
        assertTrue("/data/0/value/fields/token~1~0/value" in source)
        assertFailsWith<IllegalArgumentException> { decodeCanonicalWorkspaceV3(source) }
        val included = encodeCanonicalWorkspaceV3Graph(graph, CanonicalV3ExportMode.INCLUDE_SECRETS)
        assertEquals(graph, decodeCanonicalWorkspaceV3(included).graph)
        assertFailsWith<IllegalArgumentException> { decodeCanonicalWorkspaceV3(included.replace("token~1~0/value", "tampered")) }
    }

    @Test fun `strict graph rejects primitive coercion duplicate schemas and duplicate XML task identities`() {
        val raw = json.encodeToString(fixture())
        assertFailsWith<IllegalArgumentException> { decodeCanonicalWorkspaceV3Graph(raw.replaceFirst("\"schemaVersion\":3", "\"schemaVersion\":\"3\"")) }
        assertFailsWith<IllegalArgumentException> { decodeCanonicalWorkspaceV3Graph(raw.replaceFirst("\"hidden\":true", "\"hidden\":\"true\"")) }
        assertFailsWith<IllegalArgumentException> { decodeCanonicalWorkspaceV3Graph(raw.replaceFirst("\"bundleSchemas\":", "\"bundleSchemas\":[],\"bundleSchemas\":")) }
        val source = """<WorkflowData sr="" dvi="1" tv="1.0"><Task sr="task2"><id>2</id><nme>Minimal</nme><Action sr="act0" ve="7"><code>30</code><Int sr="arg0" val="0"/><Int sr="arg1" val="1"/><Int sr="arg2" val="0"/><Int sr="arg3" val="0"/><Int sr="arg4" val="0"/></Action></Task></WorkflowData>"""
        val task = source.substring(source.indexOf("<Task "), source.indexOf("</Task>") + "</Task>".length)
        val duplicated = source.replace("</WorkflowData>", task + "</WorkflowData>")
        val report = inspectWorkflowXml(duplicated)
        assertFalse(report.isImportable)
        assertTrue(report.losses.any { it.blocking && it.code == WorkflowXmlLossCode.INVALID_TASK_ID })
        assertFailsWith<WorkflowXmlImportException> { report.requireAutomations() }
    }
}
