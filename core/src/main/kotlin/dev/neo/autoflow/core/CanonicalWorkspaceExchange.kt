@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package dev.neo.autoflow.core

import java.nio.charset.StandardCharsets.UTF_8
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

const val CANONICAL_WORKSPACE_EXCHANGE_VERSION = 1
private const val CANONICAL_WORKSPACE_FORMAT = "autoflow.canonical.workspace"
private const val MAX_EXCHANGE_BYTES = 1_048_576
private fun requireBoundedJsonStructure(source: String) = requireCanonicalJsonStructure(source)

@Serializable
internal enum class CanonicalImportPolicy {
    @SerialName("disabled-copy") DISABLED_COPY,
}

@Serializable
internal enum class CanonicalSecretTreatment {
    @SerialName("included") INCLUDED,
    @SerialName("redacted") REDACTED,
}

@Serializable
internal data class CanonicalWorkspaceEnvelope(
    val format: String,
    val schemaVersion: Int,
    val importPolicy: CanonicalImportPolicy,
    val secretTreatment: CanonicalSecretTreatment,
    val redactedPaths: List<String>,
    val workspace: Workspace,
)

enum class CanonicalWorkspaceExportMode { REDACT_SECRETS, INCLUDE_SECRETS }

data class CanonicalWorkspaceImport(
    val workspace: Workspace,
    val requestedActivation: Map<String, Boolean>,
    val exchangeVersion: Int?,
)

private val canonicalJson = Json {
    encodeDefaults = true
    explicitNulls = true
    ignoreUnknownKeys = false
}

/** Encodes the current Workspace v2 exchange slice; this is not the proposed full Workspace v3 graph. */
fun encodeCanonicalWorkspaceExchange(
    workspace: Workspace,
    mode: CanonicalWorkspaceExportMode = CanonicalWorkspaceExportMode.REDACT_SECRETS,
): String {
    workspace.validate()
    val normalized = workspace.copy(runs = emptyList(), paused = false, keepScreenOn = true)
    val redactedPaths = mutableListOf<String>()
    val payload = if (mode == CanonicalWorkspaceExportMode.INCLUDE_SECRETS) normalized
    else normalized.redactedCopy(redactedPaths)
    val envelope = CanonicalWorkspaceEnvelope(
        format = CANONICAL_WORKSPACE_FORMAT,
        schemaVersion = CANONICAL_WORKSPACE_EXCHANGE_VERSION,
        importPolicy = CanonicalImportPolicy.DISABLED_COPY,
        secretTreatment = if (mode == CanonicalWorkspaceExportMode.INCLUDE_SECRETS) {
            CanonicalSecretTreatment.INCLUDED
        } else {
            CanonicalSecretTreatment.REDACTED
        },
        redactedPaths = redactedPaths,
        workspace = payload,
    )
    val document = canonicalJson.encodeToJsonElement(envelope).jsonObject
    val explicitWorkspace = document.getValue("workspace").explicitWorkspacePresence()
    val source = canonicalJson.encodeToString(
        JsonObject.serializer(), JsonObject(document + ("workspace" to explicitWorkspace)),
    )
    if (source.toByteArray(UTF_8).size > MAX_EXCHANGE_BYTES) {
        throw IllegalArgumentException("Canonical workspace exchange exceeds the 1 MiB limit")
    }
    try {
        requireBoundedJsonStructure(source)
    } catch (_: IllegalArgumentException) {
        throw IllegalArgumentException("Canonical workspace exchange exceeds safe structure limits")
    }
    return source
}

/** Decodes either the strict v1 envelope or the pre-envelope Workspace v1/v2 format. */
fun decodeCanonicalWorkspaceExchange(source: String): CanonicalWorkspaceImport {
    val bytes = source.toByteArray(UTF_8).size
    if (bytes > MAX_EXCHANGE_BYTES) throw IllegalArgumentException("Canonical workspace exchange exceeds the 1 MiB limit")
    try {
        requireBoundedJsonStructure(source)
    } catch (_: IllegalArgumentException) {
        throw IllegalArgumentException("Canonical workspace exchange is invalid or exceeds safe structure limits")
    }
    val root = try {
        canonicalJson.parseToJsonElement(source) as? JsonObject
            ?: throw IllegalArgumentException("备份格式无效或版本不受支持")
    } catch (_: Exception) {
        throw IllegalArgumentException("备份格式无效或版本不受支持")
    }

    if ((root["format"] as? JsonPrimitive)?.content == "autoflow.canonical") {
        val imported = decodeCanonicalWorkspaceV3(source)
        return CanonicalWorkspaceImport(imported.graph.toWorkspaceV2(), imported.requestedActivation, CANONICAL_V3_EXCHANGE_VERSION)
    }
    if ("format" !in root) {
        val legacy = try {
            canonicalJson.decodeFromJsonElement<Workspace>(root).migrateToCurrentVersion().also { it.validate() }
        } catch (_: Exception) {
            throw IllegalArgumentException("备份格式无效或版本不受支持")
        }
        return CanonicalWorkspaceImport(legacy, legacy.automations.associate { it.id to it.enabled }, null)
    }

    val envelope = try {
        canonicalJson.decodeFromJsonElement<CanonicalWorkspaceEnvelope>(root)
    } catch (_: Exception) {
        throw IllegalArgumentException("备份格式无效或版本不受支持")
    }
    if (envelope.format != CANONICAL_WORKSPACE_FORMAT ||
        envelope.schemaVersion != CANONICAL_WORKSPACE_EXCHANGE_VERSION ||
        envelope.importPolicy != CanonicalImportPolicy.DISABLED_COPY) {
        throw IllegalArgumentException("备份格式无效或版本不受支持")
    }
    if (envelope.secretTreatment == CanonicalSecretTreatment.REDACTED) {
        throw IllegalArgumentException("脱敏备份不含可恢复的原始配置，不能导入；请使用明确包含配置内容的备份。")
    }
    if (envelope.redactedPaths.isNotEmpty()) throw IllegalArgumentException("备份格式无效或版本不受支持")

    val expectedShape = canonicalJson.encodeToJsonElement<Workspace>(envelope.workspace).explicitWorkspacePresence()
    if (!hasSameJsonShape(root.getValue("workspace"), expectedShape)) {
        throw IllegalArgumentException("备份缺少必需字段，格式无效")
    }
    val workspace = try {
        envelope.workspace.migrateToCurrentVersion().also { it.validate() }
    } catch (_: Exception) {
        throw IllegalArgumentException("备份格式无效或版本不受支持")
    }
    if (workspace.runs.isNotEmpty() || workspace.paused || !workspace.keepScreenOn) {
        throw IllegalArgumentException("Canonical workspace exchange contains unsupported runtime state")
    }
    return CanonicalWorkspaceImport(
        workspace = workspace,
        requestedActivation = workspace.automations.associate { it.id to it.enabled },
        exchangeVersion = envelope.schemaVersion,
    )
}

private fun Workspace.redactedCopy(paths: MutableList<String>): Workspace = copy(
    automations = automations.mapIndexed { automationIndex, automation ->
        paths += "/automations/$automationIndex/name"
        paths += "/automations/$automationIndex/description"
        automation.copy(
            name = "[REDACTED]",
            description = "[REDACTED]",
            actions = automation.actions.mapIndexed { actionIndex, action ->
                action.redactedCopy("/automations/$automationIndex/actions/$actionIndex", paths)
            },
        )
    },
    globalVariables = globalVariables.mapValues { (key, _) ->
        paths += "/globalVariables/$key"
        "[REDACTED]"
    },
)

private fun Action.redactedCopy(path: String, paths: MutableList<String>): Action {
    fun secret(field: String): String {
        paths += "$path/$field"
        return "[REDACTED]"
    }
    val redactedGuard = guard?.let { current ->
        current.copy(predicates = current.predicates.mapIndexed { index, predicate ->
            predicate.copy(
                left = secret("guard/predicates/$index/left"),
                right = secret("guard/predicates/$index/right"),
            )
        })
    }
    val redactedLabel = stepLabel?.let { secret("stepLabel") }
    return when (this) {
        is Action.Notify -> copy(title = secret("title"), body = secret("body"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.Wait -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.Vibrate -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.HttpRequest -> copy(url = secret("url"), body = secret("body"), saveAs = secret("saveAs"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.SetVariable -> copy(name = secret("name"), value = secret("value"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.Branch -> copy(
            variable = secret("variable"), equals = secret("equals"),
            ifTrue = ifTrue.mapIndexed { index, child -> child.redactedCopy("$path/ifTrue/$index", paths) },
            ifFalse = ifFalse.mapIndexed { index, child -> child.redactedCopy("$path/ifFalse/$index", paths) },
            guard = redactedGuard, stepLabel = redactedLabel,
        )
        is Action.Loop -> copy(items = secret("items"), variable = if (variable.isEmpty()) "" else secret("variable"),
            body = body.mapIndexed { index, child -> child.redactedCopy("$path/body/$index", paths) }, guard = redactedGuard, stepLabel = redactedLabel)
        is Action.WaitUntil -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.Stop -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.RingerMode -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.MediaVolume -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.ScreenBrightness -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.Toast -> copy(message = secret("message"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.ClipboardCopy -> copy(text = secret("text"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.LaunchApp -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.OpenUrl -> copy(url = secret("url"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.Torch -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.MediaControl -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.MathEval -> copy(expression = secret("expression"), saveAs = secret("saveAs"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.VariableClear -> copy(name = secret("name"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.Goto -> copy(targetLabel = secret("targetLabel"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.SetGlobalVariable -> copy(name = secret("name"), value = secret("value"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.ClearGlobalVariable -> copy(name = secret("name"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.PerformTask -> copy(param1 = secret("param1"), param2 = secret("param2"), returnTo = if (returnTo.isEmpty()) "" else secret("returnTo"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.Return -> copy(value = secret("value"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.JsonExtract -> copy(source = secret("source"), path = secret("path"), saveAs = secret("saveAs"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.TextTransform -> copy(source = secret("source"), argument = secret("argument"), replacement = secret("replacement"), saveAs = secret("saveAs"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.StreamVolume -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.AutoBrightness -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.ScreenTimeout -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.ShareText -> copy(text = secret("text"), subject = secret("subject"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.BatteryRead -> copy(saveLevelAs = if (saveLevelAs.isEmpty()) "" else secret("saveLevelAs"), saveChargingAs = if (saveChargingAs.isEmpty()) "" else secret("saveChargingAs"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.WifiRead -> copy(saveConnectedAs = secret("saveConnectedAs"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.ArrayOp -> copy(arrayVar = secret("arrayVar"), value = secret("value"), index = secret("index"), delimiter = secret("delimiter"), saveAs = if (saveAs.isEmpty()) "" else secret("saveAs"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.RegexExtract -> copy(source = secret("source"), pattern = secret("pattern"), saveAs = secret("saveAs"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.Beep -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.Say -> copy(text = secret("text"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.ClipboardRead -> copy(saveAs = secret("saveAs"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.FileWrite -> copy(fileName = secret("fileName"), content = secret("content"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.FileRead -> copy(fileName = secret("fileName"), saveAs = secret("saveAs"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.DndMode -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.CloseApp -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.GoHome -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.OpenSystemSettings -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.CancelNotifications -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.SetAlarm -> copy(message = if (message.isEmpty()) "" else secret("message"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.SetTimer -> copy(message = if (message.isEmpty()) "" else secret("message"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.DialNumber -> copy(phoneNumber = secret("phoneNumber"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.OpenDeepLink -> copy(uri = secret("uri"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.WaitRandom -> copy(saveAs = if (saveAs.isEmpty()) "" else secret("saveAs"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.RandomNumber -> copy(saveAs = secret("saveAs"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.FormatDateTime -> copy(format = secret("format"), saveAs = secret("saveAs"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.DeviceInfoRead -> copy(
            saveModelAs = if (saveModelAs.isEmpty()) "" else secret("saveModelAs"),
            saveAndroidVersionAs = if (saveAndroidVersionAs.isEmpty()) "" else secret("saveAndroidVersionAs"),
            saveNetworkTypeAs = if (saveNetworkTypeAs.isEmpty()) "" else secret("saveNetworkTypeAs"),
            saveVolumeAs = if (saveVolumeAs.isEmpty()) "" else secret("saveVolumeAs"),
            guard = redactedGuard,
            stepLabel = redactedLabel,
        )
        is Action.FileDelete -> copy(fileName = secret("fileName"), guard = redactedGuard, stepLabel = redactedLabel)
        is Action.ScreenRotation -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.ToggleWifi -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.ToggleBluetooth -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.ToggleMobileData -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.ToggleAirplaneMode -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.ToggleLocation -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.ToggleDarkMode -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.TogglePowerSaver -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.ToggleNfc -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.GlobalKeyEvent -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.AppEnableState -> copy(guard = redactedGuard, stepLabel = redactedLabel)
        is Action.SystemSettingWrite -> copy(value = secret("value"), guard = redactedGuard, stepLabel = redactedLabel)
    }
}

private fun JsonElement.explicitWorkspacePresence(): JsonElement {
    val workspace = jsonObject
    val automations = workspace.getValue("automations").jsonArray.map { automationElement ->
        val automation = automationElement.jsonObject
        val actions = automation.getValue("actions").jsonArray.map(::explicitActionPresence)
        JsonObject(automation + ("actions" to JsonArray(actions)))
    }
    val runs = workspace.getValue("runs").jsonArray.map { runElement ->
        val run = runElement.jsonObject
        val steps = run.getValue("steps").jsonArray.map { stepElement ->
            val step = stepElement.jsonObject
            JsonObject(step + ("skipped" to (step["skipped"] ?: JsonPrimitive(false))))
        }
        JsonObject(run + ("steps" to JsonArray(steps)))
    }
    return JsonObject(workspace + ("automations" to JsonArray(automations)) + ("runs" to JsonArray(runs)))
}

private fun explicitActionPresence(element: JsonElement): JsonElement {
    val action = element.jsonObject
    val withGuard = action + ("guard" to (action["guard"] ?: JsonNull))
    val withTrue = withGuard["ifTrue"]?.jsonArray?.map(::explicitActionPresence)?.let { withGuard + ("ifTrue" to JsonArray(it)) } ?: withGuard
    val withFalse = withTrue["ifFalse"]?.jsonArray?.map(::explicitActionPresence)?.let { withTrue + ("ifFalse" to JsonArray(it)) } ?: withTrue
    val withBody = (withFalse["body"] as? JsonArray)?.map(::explicitActionPresence)?.let { withFalse + ("body" to JsonArray(it)) } ?: withFalse
    return JsonObject(withBody)
}

private fun hasSameJsonShape(actual: JsonElement, expected: JsonElement): Boolean = when (expected) {
    is JsonObject -> (actual as? JsonObject)?.let { obj ->
        obj.keys == expected.keys && expected.all { (key, value) -> hasSameJsonShape(obj.getValue(key), value) }
    } == true
    is JsonArray -> (actual as? JsonArray)?.let { array ->
        array.size == expected.size && array.indices.all { hasSameJsonShape(array[it], expected[it]) }
    } == true
    else -> actual !is JsonObject && actual !is JsonArray
}


