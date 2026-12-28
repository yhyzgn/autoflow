@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package dev.neo.autoflow.core


import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.Required
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

const val CANONICAL_SCHEMA_VERSION = 3
const val CANONICAL_SPEC_SCHEMA_VERSION = 1

@Serializable
data class WorkspaceV3(
    @Required val schemaVersion: Int = CANONICAL_SCHEMA_VERSION,
    @Required val specSchemaVersion: Int = CANONICAL_SPEC_SCHEMA_VERSION,
    val specs: List<CanonicalSpec> = emptyList(),
    @Required val bundleSchemas: List<CanonicalBundleSchema> = emptyList(),
    val projects: List<CanonicalProject> = emptyList(),
    val profiles: List<CanonicalProfile> = emptyList(),
    val tasks: List<CanonicalTask> = emptyList(),
    val data: List<CanonicalData> = emptyList(),
    val scenes: List<CanonicalScene> = emptyList(),
    val extensions: List<CanonicalExtension> = emptyList(),
    val runs: List<CanonicalRunEvidence> = emptyList(),
    val settings: CanonicalSettings = CanonicalSettings(),
)

@Serializable enum class CanonicalSpecKind { ACTION, CONTEXT, DATA, STATE, PROJECT, SCENE, COMPONENT, MODIFIER, EXTENSION }
@Serializable enum class CanonicalAvailability { ACTIVE, CONDITIONAL, UNSUPPORTED, RESEARCH }
@Serializable enum class CanonicalFieldType { INT, DECIMAL, ENUM, STRING, BOOL, APP, ICON, BUNDLE_SELECT, VARIABLE, DURATION, REFERENCE, STRUCTURED, ARRAY, NULL, UNRESOLVED }
@Serializable enum class CanonicalSensitivity { PUBLIC, SENSITIVE, SECRET }
@Serializable enum class CanonicalBindingMode { LITERAL, TEMPLATE, VARIABLE, EXPRESSION }
@Serializable enum class CanonicalDataScope { TASK, SCENE, PROJECT, PROFILE, GLOBAL }
@Serializable enum class CanonicalDataLifetime { TASK_RUN, SCENE_INSTANCE, PROJECT_PERSISTENT, PROFILE_PERSISTENT, GLOBAL_PERSISTENT }
@Serializable enum class CanonicalSerialization { JSON, UTF8, NATIVE_TYPED }
@Serializable enum class CanonicalComposition { ALL }
@Serializable enum class CanonicalContextFamily { APPLICATION, TIME, DAY, LOCATION, STATE, EVENT }
@Serializable enum class CanonicalTriggerMode { EDGE, LEVEL }
@Serializable enum class CanonicalSceneVersion { LEGACY_GEOMETRY, RESPONSIVE_V2 }
@Serializable enum class CanonicalRunStatus { QUEUED, STARTED, PAUSED, CANCELLED, INTERRUPTED, FAILED, SUCCEEDED, SKIPPED }
@Serializable enum class CanonicalPolicy { IGNORE, ABORT_EXISTING, RUN_CONCURRENTLY, NONE, RESEARCH_UNRESOLVED }
@Serializable enum class CanonicalTaskKind { MANUAL, ONCE, DAILY, INTERVAL, EVENT, UNSUPPORTED }
@Serializable enum class CanonicalExtensionKind { ACTION, EVENT, STATE }
@Serializable enum class CanonicalValueSchema { STRING, INTEGER, DECIMAL, BOOLEAN, NULL, ARRAY, OBJECT }
@Serializable enum class CanonicalDefaultKnowledge { VALUE, UNSET, UNKNOWN }
@Serializable enum class CanonicalIconSource { RESOURCE, CONTENT_URI }
@Serializable enum class CanonicalBundleFieldType { STRING, BOOLEAN, INT32, INT64, FLOAT32, FLOAT64, STRING_ARRAY, BOOLEAN_ARRAY, INT32_ARRAY, INT64_ARRAY, FLOAT32_ARRAY, FLOAT64_ARRAY }

@Serializable
sealed interface CanonicalValue {
    @Serializable @SerialName("unset") data object Unset : CanonicalValue
    @Serializable @SerialName("redacted") data object Redacted : CanonicalValue
    @Serializable @SerialName("null") data object Null : CanonicalValue
    @Serializable @SerialName("string") data class StringValue(val value: String) : CanonicalValue
    @Serializable @SerialName("integer") data class IntegerValue(val value: Long) : CanonicalValue
    @Serializable @SerialName("decimal") data class DecimalValue(val value: String) : CanonicalValue
    @Serializable @SerialName("boolean") data class BooleanValue(val value: Boolean) : CanonicalValue
    @Serializable @SerialName("array") data class ArrayValue(val values: List<CanonicalValue>) : CanonicalValue
    @Serializable @SerialName("object") data class ObjectValue(val values: Map<String, CanonicalValue>) : CanonicalValue
    @Serializable @SerialName("template") data class TemplateValue(val dialect: String, val text: String) : CanonicalValue
    @Serializable @SerialName("reference") data class ReferenceValue(val targetKind: String, val targetId: String) : CanonicalValue
    @Serializable @SerialName("app") data class AppValue(val packageName: String, val activityName: String? = null) : CanonicalValue
    @Serializable @SerialName("icon") data class IconValue(val source: CanonicalIconValue) : CanonicalValue
    @Serializable @SerialName("structured") data class StructuredValue(val schemaId: String, val schemaVersion: Int, val fields: Map<String, CanonicalValueEntry>) : CanonicalValue
    @Serializable @SerialName("bundleSelection") data class BundleSelectionValue(val providerId: String, val schemaId: String, val schemaVersion: Int, val fields: Map<String, CanonicalValueEntry>) : CanonicalValue
    @Serializable @SerialName("bundleString") data class BundleStringValue(val value: String) : CanonicalValue
    @Serializable @SerialName("bundleBoolean") data class BundleBooleanValue(val value: Boolean) : CanonicalValue
    @Serializable @SerialName("bundleInt32") data class BundleInt32Value(val value: Int) : CanonicalValue
    @Serializable @SerialName("bundleInt64") data class BundleInt64Value(val value: Long) : CanonicalValue
    @Serializable @SerialName("bundleFloat32") data class BundleFloat32Value(val value: String) : CanonicalValue
    @Serializable @SerialName("bundleFloat64") data class BundleFloat64Value(val value: String) : CanonicalValue
    @Serializable @SerialName("bundleStringArray") data class BundleStringArrayValue(val values: List<String>) : CanonicalValue
    @Serializable @SerialName("bundleBooleanArray") data class BundleBooleanArrayValue(val values: List<Boolean>) : CanonicalValue
    @Serializable @SerialName("bundleInt32Array") data class BundleInt32ArrayValue(val values: List<Int>) : CanonicalValue
    @Serializable @SerialName("bundleInt64Array") data class BundleInt64ArrayValue(val values: List<Long>) : CanonicalValue
    @Serializable @SerialName("bundleFloat32Array") data class BundleFloat32ArrayValue(val values: List<String>) : CanonicalValue
    @Serializable @SerialName("bundleFloat64Array") data class BundleFloat64ArrayValue(val values: List<String>) : CanonicalValue
}

@Serializable
sealed interface CanonicalIconValue {
    @Serializable @SerialName("resource") data class Resource(val packageName: String, val resourceName: String) : CanonicalIconValue
    @Serializable @SerialName("contentUri") data class ContentUri(val uri: String) : CanonicalIconValue
}

@Serializable
sealed interface CanonicalFieldConstraints {
    @Serializable @SerialName("integer") data class Integer(val minimum: Long, val maximum: Long) : CanonicalFieldConstraints
    @Serializable @SerialName("decimal") data class Decimal(val minimum: String, val maximum: String) : CanonicalFieldConstraints
    @Serializable @SerialName("text") data class Text(val maximumCharacters: Int, val multiline: Boolean) : CanonicalFieldConstraints
    @Serializable @SerialName("enum") data class Enum(val options: List<CanonicalEnumOption>) : CanonicalFieldConstraints
    @Serializable @SerialName("duration") data class Duration(val unit: String, val minimum: Long, val maximum: Long) : CanonicalFieldConstraints
    @Serializable @SerialName("reference") data class Reference(val targetKind: String) : CanonicalFieldConstraints
    @Serializable @SerialName("structured") data class Structured(val schemaId: String, val schemaVersion: Int) : CanonicalFieldConstraints
    @Serializable @SerialName("array") data class Array(val element: CanonicalArrayElementSpec, val maximumItems: Int) : CanonicalFieldConstraints
    @Serializable @SerialName("app") data class App(val allowActivity: Boolean) : CanonicalFieldConstraints
    @Serializable @SerialName("icon") data class Icon(val sources: Set<CanonicalIconSource>) : CanonicalFieldConstraints
    @Serializable @SerialName("bundleSelect") data class BundleSelect(val providerId: String, val schemaId: String, val schemaVersion: Int) : CanonicalFieldConstraints
    @Serializable @SerialName("unresolved") data object Unresolved : CanonicalFieldConstraints
    @Serializable @SerialName("null") data object NullValue : CanonicalFieldConstraints
    @Serializable @SerialName("boolean") data object BooleanValue : CanonicalFieldConstraints
}

@Serializable data class CanonicalArrayElementSpec(
    val type: CanonicalFieldType,
    val constraints: CanonicalFieldConstraints,
    val bindingModes: Set<CanonicalBindingMode> = setOf(CanonicalBindingMode.LITERAL),
    val sensitivity: CanonicalSensitivity = CanonicalSensitivity.PUBLIC,
    val validation: List<CanonicalValidationRule> = emptyList(),
)

@Serializable data class CanonicalEnumOption(val id: String, val nativeValue: Long?, val label: String)
@Serializable enum class CanonicalFieldResolution { READY, RESEARCH, UNSUPPORTED }
@Serializable enum class CanonicalVisibility { ALWAYS, RESEARCH_UNRESOLVED }
@Serializable enum class CanonicalValidationRule { HTTPS_WITHOUT_USERINFO, TASKER_VARIABLE_NAME, VARIABLE_READ_NAME, NONEMPTY }

@Serializable
data class CanonicalFieldSpec(
    val key: String,
    val type: CanonicalFieldType,
    val constraints: CanonicalFieldConstraints,
    val default: CanonicalValue,
    val required: Boolean = true,
    val bindingModes: Set<CanonicalBindingMode> = setOf(CanonicalBindingMode.LITERAL),
    val sensitivity: CanonicalSensitivity = CanonicalSensitivity.PUBLIC,
    val resolution: CanonicalFieldResolution = CanonicalFieldResolution.READY,
    val visibility: CanonicalVisibility = CanonicalVisibility.ALWAYS,
    val validation: List<CanonicalValidationRule> = emptyList(),
    val nativeIndex: Int? = null,
    val defaultKnowledge: CanonicalDefaultKnowledge = CanonicalDefaultKnowledge.VALUE,
)

@Serializable
data class CanonicalSpec(
    val id: String,
    val kind: CanonicalSpecKind,
    val specSchemaVersion: Int = CANONICAL_SPEC_SCHEMA_VERSION,
    val specVersion: Int,
    val availability: CanonicalAvailability,
    val fields: List<CanonicalFieldSpec>,
    val evidence: List<String> = emptyList(),
    val outputs: List<String> = emptyList(),
    val childSlots: Set<String> = emptySet(),
    val contextContract: CanonicalContextContract? = null,
)
@Serializable data class CanonicalBundleFieldSpec(val key: String, val type: CanonicalBundleFieldType, val required: Boolean, val sensitivity: CanonicalSensitivity = CanonicalSensitivity.PUBLIC)
@Serializable data class CanonicalBundleSchema(val providerId: String, val schemaId: String, val schemaVersion: Int, val fields: List<CanonicalBundleFieldSpec>)
@Serializable data class CanonicalContextContract(val family: CanonicalContextFamily, val triggerMode: CanonicalTriggerMode, val supportsInversion: Boolean = false)

@Serializable data class CanonicalValueEntry(val value: CanonicalValue, val sensitivity: CanonicalSensitivity, val hidden: Boolean = false)
@Serializable data class CanonicalTypedValues(val specId: String, val specVersion: Int, val values: Map<String, CanonicalValueEntry>)

@Serializable
data class CanonicalProject(
    val id: String, val name: String,
    val memberProfileIds: List<String> = emptyList(), val memberTaskIds: List<String> = emptyList(),
    val declarations: Map<String, CanonicalDataDeclaration> = emptyMap(),
    val properties: CanonicalTypedValues,
)

@Serializable data class CanonicalDataDeclaration(val valueType: CanonicalValueSchema, val scope: CanonicalDataScope, val lifetime: CanonicalDataLifetime, val serialization: CanonicalSerialization, val sensitivity: CanonicalSensitivity)
@Serializable
data class CanonicalProfile(
    val id: String, val name: String, val description: String, val enabled: Boolean, val updatedAt: Long,
    val contexts: List<CanonicalContext>, val composition: CanonicalComposition = CanonicalComposition.ALL,
    val enterTaskId: String, val exitTaskId: String? = null, val priority: Int = 0,
    val collisionPolicy: CanonicalPolicy, val restorePolicy: CanonicalPolicy, val cooldownMillis: Long = 0,
    val diagnostics: List<String> = emptyList(),
)

@Serializable data class CanonicalContext(val id: String, val family: CanonicalContextFamily, val specId: String, val specVersion: Int, val triggerMode: CanonicalTriggerMode, val inverted: Boolean = false, val params: Map<String, CanonicalValueEntry> = emptyMap(), val schedule: CanonicalSchedule? = null)

@Serializable
sealed interface CanonicalSchedule {
    @Serializable @SerialName("once") data class Once(val atEpochMillis: Long) : CanonicalSchedule
    @Serializable @SerialName("daily") data class Daily(
        val hour: Int,
        val minute: Int,
        val days: Set<Int>,
        val zonePolicy: String = "systemDefault",
        @EncodeDefault(EncodeDefault.Mode.NEVER) val second: Int = 0,
    ) : CanonicalSchedule
    @Serializable @SerialName("interval") data class Interval(val minutes: Long, val anchorEpochMillis: Long) : CanonicalSchedule
}

@Serializable data class CanonicalTask(val id: String, val sourceId: String, val name: String, val description: String, val updatedAt: Long, val displayOrder: Int, val activation: CanonicalActivation, val admissionFilters: CanonicalAdmissionFilters, val nodes: List<CanonicalActionNode>, val label: String? = null, val priority: Int = 0, val collisionPolicy: CanonicalPolicy, val keepRunning: Boolean = false, val cancellationPolicy: CanonicalPolicy, val inputs: Map<String, CanonicalDataDeclaration> = emptyMap(), val result: CanonicalDataDeclaration? = null, @EncodeDefault(EncodeDefault.Mode.NEVER) val cooldownMillis: Long = 0)
@Serializable data class CanonicalActivation(val kind: CanonicalTaskKind, val scheduledEnabled: Boolean, val precisionRequested: Boolean, val policyId: String = "autoflowSchedulerV2", val importHold: Boolean = false)
@Serializable data class CanonicalAdmissionFilters(
    val sampleAt: String = "runStart",
    val failureOutcome: String = "skipped",
    val chargingRequired: Boolean,
    val minimumBatteryPercent: Int,
    val wifiRequired: Boolean,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val chargingForbidden: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val wifiForbidden: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val maximumBatteryPercent: Int = 100,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val screenState: String = "ANY",
    @EncodeDefault(EncodeDefault.Mode.NEVER) val timeWindowStart: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val timeWindowEnd: String? = null,
)
@Serializable data class CanonicalActionNode(val nodeId: String, val typeId: String, val specVersion: Int, val params: Map<String, CanonicalValueEntry>, val commonFields: CanonicalCommonFields, val outputBindings: List<CanonicalOutputBinding> = emptyList(), val children: Map<String, List<CanonicalActionNode>> = emptyMap(), val unsupportedReason: String? = null, val provenance: Map<String, String> = emptyMap())
@Serializable data class CanonicalCommonFields(@EncodeDefault(EncodeDefault.Mode.ALWAYS) val condition: ActionGuard? = null, val label: String? = null, val continueAfterError: Boolean = false, val nativeCondition: CanonicalNativeCondition? = null)
@Serializable data class CanonicalOutputBinding(val outputId: String, val target: CanonicalValue.ReferenceValue, val sensitivity: CanonicalSensitivity)
@Serializable enum class CanonicalNativeConditionOperator(val code: Int) { EQUALS(0), MATCHES(2) }
@Serializable data class CanonicalNativeCondition(val dialect: String, val productVersion: String, val operator: CanonicalNativeConditionOperator, val nativeCode: Int, val left: String, val right: String, val sourceSha256: String)
@Serializable data class CanonicalData(val id: String, val name: String, val scope: CanonicalDataScope, val lifetime: CanonicalDataLifetime, val serialization: CanonicalSerialization, val value: CanonicalValue, val sensitivity: CanonicalSensitivity, val ownerId: String? = null)
@Serializable data class CanonicalScene(val id: String, val name: String, val sceneVersion: CanonicalSceneVersion, val properties: CanonicalTypedValues, val roots: List<CanonicalSceneComponent>, val eventBindings: List<CanonicalSceneEventBinding> = emptyList())
@Serializable data class CanonicalSceneComponent(val id: String, val typeId: String, val specVersion: Int, val properties: Map<String, CanonicalValueEntry>, val modifiers: List<CanonicalSceneModifier> = emptyList(), val slots: Map<String, List<CanonicalSceneComponent>> = emptyMap())
@Serializable data class CanonicalSceneModifier(val typeId: String, val specVersion: Int, val properties: Map<String, CanonicalValueEntry>)
@Serializable data class CanonicalSceneEventBinding(val eventId: String, val taskId: String, val priority: Int = 0)
@Serializable data class CanonicalExtension(val id: String, val kind: CanonicalExtensionKind, val packageName: String, val signingIdentity: String, val protocolVersion: Int, val specVersion: Int, val configuration: Map<String, CanonicalValueEntry>, val permissionManifest: List<String>, val resultContract: Map<String, CanonicalValueEntry>, val updateContract: Map<String, CanonicalValueEntry>, val unavailableReason: String?)
@Serializable data class CanonicalRunEvidence(val id: String, val taskId: String? = null, val sourceTaskId: String, val taskNameSnapshot: String, val startedAt: Long, val finishedAt: Long? = null, val status: CanonicalRunStatus, val legacyStatus: RunStatus? = null, val source: String, val message: String, val steps: List<CanonicalStepEvidence>, val cancellationCause: String? = null)
@Serializable data class CanonicalStepEvidence(val path: String, val label: String, val success: Boolean, val message: String, val skipped: Boolean, val outcome: String, val outputMetadata: Map<String, String> = emptyMap(), val redacted: Boolean = true)
@Serializable data class CanonicalSettings(val paused: Boolean = false, val keepScreenOn: Boolean = true)
