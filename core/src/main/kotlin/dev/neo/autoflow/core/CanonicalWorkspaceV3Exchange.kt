@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package dev.neo.autoflow.core

import java.nio.charset.StandardCharsets.UTF_8
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

const val CANONICAL_V3_EXCHANGE_VERSION = 3
private const val CANONICAL_V3_FORMAT = "autoflow.canonical"
private const val MAX_CANONICAL_V3_BYTES = 1_048_576

@Serializable
private enum class V3ImportPolicy { @SerialName("disabled-copy") DISABLED_COPY }
@Serializable
private enum class V3SecretTreatment { @SerialName("included") INCLUDED, @SerialName("redacted") REDACTED }
@Serializable
private data class V3Envelope(
    val format: String,
    val schemaVersion: Int,
    val specSchemaVersion: Int,
    val importPolicy: V3ImportPolicy,
    val secretTreatment: V3SecretTreatment,
    val redactedPaths: List<String>,
    val graph: WorkspaceV3,
    val secretPaths: List<String>,
)

enum class CanonicalV3ExportMode { REDACT_SECRETS, INCLUDE_SECRETS }
data class CanonicalWorkspaceV3Import(
    val graph: WorkspaceV3,
    val requestedActivation: Map<String, Boolean>,
)

private val v3Json = Json {
    encodeDefaults = true
    explicitNulls = true
    ignoreUnknownKeys = false
}

fun encodeCanonicalWorkspaceV3(
    workspace: Workspace,
    mode: CanonicalV3ExportMode = CanonicalV3ExportMode.REDACT_SECRETS,
    requestedActivation: Map<String, Boolean> = workspace.automations.associate { it.id to it.enabled },
    importHolds: Set<String> = emptySet(),
): String = encodeCanonicalWorkspaceV3Graph(workspace.toCanonicalV3(requestedActivation, importHolds), mode)

fun encodeCanonicalWorkspaceV3Graph(
    graph: WorkspaceV3,
    mode: CanonicalV3ExportMode = CanonicalV3ExportMode.REDACT_SECRETS,
): String {
    graph.validateCanonicalV3()
    val secretPaths = mutableListOf<String>()
    val payload = CanonicalV3Redactor(graph, secretPaths, mode == CanonicalV3ExportMode.REDACT_SECRETS).apply()
    val redacted = if (mode == CanonicalV3ExportMode.REDACT_SECRETS) secretPaths else emptyList()
    val envelope = V3Envelope(
        format = CANONICAL_V3_FORMAT,
        schemaVersion = CANONICAL_V3_EXCHANGE_VERSION,
        specSchemaVersion = CANONICAL_SPEC_SCHEMA_VERSION,
        importPolicy = V3ImportPolicy.DISABLED_COPY,
        secretTreatment = if (mode == CanonicalV3ExportMode.INCLUDE_SECRETS) V3SecretTreatment.INCLUDED else V3SecretTreatment.REDACTED,
        redactedPaths = redacted,
        graph = payload,
        secretPaths = secretPaths,
    )
    val source = v3Json.encodeToString(envelope)
    requireCanonicalJsonStructure(source)
    return source
}

fun decodeCanonicalWorkspaceV3(source: String): CanonicalWorkspaceV3Import {
    require(source.toByteArray(UTF_8).size <= MAX_CANONICAL_V3_BYTES) { "Canonical workspace exchange exceeds the 1 MiB limit" }
    requireCanonicalJsonStructure(source)
    val envelope = try { v3Json.decodeFromString<V3Envelope>(source) } catch (_: Exception) {
        throw IllegalArgumentException("Canonical v3 workspace exchange is invalid or unsupported")
    }
    requireCanonicalJsonShape(v3Json.parseToJsonElement(source), v3Json.parseToJsonElement(v3Json.encodeToString(envelope)))
    require(envelope.format == CANONICAL_V3_FORMAT && envelope.schemaVersion == CANONICAL_V3_EXCHANGE_VERSION &&
        envelope.specSchemaVersion == CANONICAL_SPEC_SCHEMA_VERSION && envelope.importPolicy == V3ImportPolicy.DISABLED_COPY) {
        "Canonical v3 workspace exchange is invalid or unsupported"
    }
    require(envelope.secretTreatment == V3SecretTreatment.INCLUDED && envelope.redactedPaths.isEmpty()) {
        "脱敏备份不含可恢复的原始配置，不能导入；请使用明确包含配置内容的备份。"
    }
    envelope.graph.validateCanonicalV3()
    require(envelope.secretPaths == envelope.graph.secretPaths()) { "Canonical secret manifest does not match the declared configuration" }
    return CanonicalWorkspaceV3Import(
        graph = envelope.graph,
        requestedActivation = envelope.graph.tasks.associate { it.sourceId to it.activation.scheduledEnabled },
    )
}

private fun WorkspaceV3.secretPaths(): List<String> = mutableListOf<String>().also { CanonicalV3Redactor(this, it, false).apply() }
