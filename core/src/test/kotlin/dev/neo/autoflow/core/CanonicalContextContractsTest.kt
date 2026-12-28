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

class CanonicalContextContractsTest {
    private val json = Json { encodeDefaults = true }
    fun familyFixture(): WorkspaceV3 {
        fun entry(value: CanonicalValue) = CanonicalValueEntry(value, CanonicalSensitivity.PUBLIC)
        fun ints(vararg values: Long) = entry(CanonicalValue.ArrayValue(values.map { CanonicalValue.IntegerValue(it) }))
        val base = Workspace(automations = listOf(Automation(id = "families", name = "Configuration fixture", trigger = Trigger.Daily(5, 17), actions = listOf(Action.Wait(1)), updatedAt = 123))).toCanonicalV3()
        val params = listOf(
            mapOf("applications" to entry(CanonicalValue.ArrayValue(listOf(CanonicalValue.AppValue("fixture.app", ".Main")))), "matching" to entry(CanonicalValue.StringValue("foreground"))),
            mapOf("weekdays" to ints(1, 5), "months" to ints(2, 12), "monthDays" to ints(1, 28), "timezone" to entry(CanonicalValue.StringValue("Europe/Paris"))),
            mapOf("latitude" to entry(CanonicalValue.DecimalValue("48.856600")), "longitude" to entry(CanonicalValue.DecimalValue("2.352200")), "radiusMetres" to entry(CanonicalValue.IntegerValue(250)), "provider" to entry(CanonicalValue.StringValue("fused")), "precision" to entry(CanonicalValue.StringValue("approximate-accepted")), "transition" to entry(CanonicalValue.StringValue("both"))),
            mapOf("datum" to entry(CanonicalValue.ReferenceValue("data", "boolean-state")), "expected" to entry(CanonicalValue.BooleanValue(false))),
        )
        val specs = canonicalContextConfigurationSpecs()
        val profile = base.profiles.single()
        return base.copy(
            specs = base.specs + specs,
            profiles = base.profiles + specs.mapIndexed { index, spec -> profile.copy(id = "config-profile-$index", contexts = listOf(CanonicalContext("config-context-$index", requireNotNull(spec.contextContract).family, spec.id, spec.specVersion, CanonicalTriggerMode.LEVEL, inverted = true, params = params[index])), diagnostics = listOf("Configuration retained; context runtime adapter is unavailable")) },
            data = listOf(CanonicalData("boolean-state", "state", CanonicalDataScope.GLOBAL, CanonicalDataLifetime.GLOBAL_PERSISTENT, CanonicalSerialization.JSON, CanonicalValue.BooleanValue(true), CanonicalSensitivity.PUBLIC)),
        )
    }

    @Test fun `concrete application day location state configuration values survive exchange and reject downgrade`() {
        val fixture = familyFixture()
        val encoded = encodeCanonicalWorkspaceV3Graph(fixture, CanonicalV3ExportMode.INCLUDE_SECRETS)
        assertEquals(fixture, decodeCanonicalWorkspaceV3(encoded).graph)
        assertEquals(fixture, decodeCanonicalWorkspaceV3Graph(json.encodeToString(fixture)))
        assertFailsWith<IllegalArgumentException> { fixture.toWorkspaceV2() }
    }

    @Test fun `family constraints reject empty selections impossible dates bad locations references and semantic drift`() {
        val graph = familyFixture()
        fun mutate(id: String, key: String, value: CanonicalValue) = graph.copy(profiles = graph.profiles.map { profile -> profile.copy(contexts = profile.contexts.map { context -> if (context.specId == id) context.copy(params = context.params + (key to CanonicalValueEntry(value, CanonicalSensitivity.PUBLIC))) else context }) })
        listOf(
            mutate("autoflow.config.application", "applications", CanonicalValue.ArrayValue(emptyList())),
            mutate("autoflow.config.day", "timezone", CanonicalValue.StringValue("../invalid")),
            mutate("autoflow.config.day", "monthDays", CanonicalValue.ArrayValue(listOf(CanonicalValue.IntegerValue(31)))),
            mutate("autoflow.config.location", "latitude", CanonicalValue.DecimalValue("90.01")),
            mutate("autoflow.config.location", "radiusMetres", CanonicalValue.IntegerValue(0)),
            mutate("autoflow.config.state-boolean-data", "datum", CanonicalValue.ReferenceValue("data", "missing")),
            graph.copy(data = graph.data.map { it.copy(value = CanonicalValue.StringValue("true")) }),
            graph.copy(profiles = graph.profiles.map { it.copy(diagnostics = emptyList()) }),
            graph.copy(profiles = graph.profiles.map { p -> p.copy(contexts = p.contexts.map { c -> if (c.specId == "autoflow.config.location") c.copy(triggerMode = CanonicalTriggerMode.EDGE) else c }) }),
            graph.copy(specs = graph.specs.map { if (it.id == "autoflow.config.location") it.copy(fields = emptyList()) else it }),
        ).forEach { assertFailsWith<IllegalArgumentException> { it.validateCanonicalV3() } }
    }

    @Test fun `representative Wait maps dialect label Continue and preserves complete rejected source`() {
        val source = """
            <WorkflowData sr="" dvi="1" tv="1.0">
                <Task sr="task3">
                    <id>3</id>
                    <nme>RepresentativeReview</nme>
                    <Action sr="act0" ve="7">
                        <code>30</code>
                        <se>false</se>
                        <label>NativeLabel</label>
                        <ConditionList sr="if"><Condition sr="c0" ve="3"><lhs>%leftleft</lhs><op>2</op><rhs>fixture</rhs></Condition></ConditionList>
                        <Int sr="arg0" val="0"/>
                        <Int sr="arg1" val="1"/>
                        <Int sr="arg2" val="0"/>
                        <Int sr="arg3" val="0"/>
                        <Int sr="arg4" val="0"/>
                    </Action>
                    <Action sr="act1" ve="7"><code>999</code></Action>
                    <Action sr="act2" ve="7"><code>998</code></Action>
                </Task>
            </WorkflowData>
        """.trimIndent()
        val report = inspectWorkflowXml(source)
        assertEquals(source, report.sourceXml)
        assertEquals(64, report.sourceSha256.length)
        assertFalse(report.isImportable)
        val task = report.tasks.single()
        assertEquals(2, task.losses.count { it.code == WorkflowXmlLossCode.UNSUPPORTED_ACTION })
        val node = task.mappedNodes.single()
        assertEquals("NativeLabel", node.commonFields.label)
        assertTrue(node.commonFields.continueAfterError)
        val condition = requireNotNull(node.commonFields.nativeCondition)
        assertEquals("%leftleft", condition.left)
        assertEquals("fixture", condition.right)
        assertEquals(CanonicalNativeConditionOperator.MATCHES, condition.operator)
        assertEquals(2, condition.nativeCode)
        assertEquals("workflowOperandsV1", condition.dialect)
        assertEquals(report.sourceSha256, condition.sourceSha256)
        assertEquals(report.sourceSha256, node.provenance["sourceSha256"])
        assertEquals(report.sourceSha256, inspectWorkflowXml(report.sourceXml).sourceSha256)
        assertFailsWith<WorkflowXmlImportException> { report.requireAutomations() }
        val base = Workspace(automations = listOf(Automation(id = "representative", name = "Configuration review", trigger = Trigger.Manual, actions = listOf(Action.Wait(1)), updatedAt = 1))).toCanonicalV3()
        val configured = base.copy(tasks = base.tasks.map { it.copy(nodes = listOf(node)) })
        assertEquals(configured, decodeCanonicalWorkspaceV3(encodeCanonicalWorkspaceV3Graph(configured, CanonicalV3ExportMode.INCLUDE_SECRETS)).graph)
        assertFailsWith<IllegalArgumentException> { configured.toWorkspaceV2() }
    }

    @Test fun `unknown or malformed native conditions remain blocked without guessing literal semantics`() {
        val source = """
            <WorkflowData sr="" dvi="1" tv="1.0">
                <Task sr="task3">
                    <id>3</id>
                    <nme>RepresentativeReview</nme>
                    <Action sr="act0" ve="7">
                        <code>30</code>
                        <ConditionList sr="if"><Condition sr="c0" ve="3"><lhs>%leftleft</lhs><op>2</op><rhs>fixture</rhs></Condition></ConditionList>
                        <Int sr="arg0" val="0"/>
                        <Int sr="arg1" val="1"/>
                        <Int sr="arg2" val="0"/>
                        <Int sr="arg3" val="0"/>
                        <Int sr="arg4" val="0"/>
                    </Action>
                </Task>
            </WorkflowData>
        """.trimIndent()
        listOf(source.replace("<op>2</op>", "<op>999</op>"), source.replace("<rhs>fixture</rhs>", "<rhs><nested/></rhs>")).forEach { xml ->
            val report = inspectWorkflowXml(xml)
            assertFalse(report.isImportable)
            assertEquals(null, report.tasks.single().mappedNodes.single().commonFields.nativeCondition)
            assertEquals(xml, report.sourceXml)
        }
    }
}
