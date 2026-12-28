package dev.neo.autoflow.runtime

import android.content.Context
import android.util.AtomicFile
import dev.neo.autoflow.core.Workspace
import dev.neo.autoflow.core.migrateToCurrentVersion
import dev.neo.autoflow.core.validate
import dev.neo.autoflow.core.WorkspaceV3
import dev.neo.autoflow.core.requireCanonicalJsonStructure
import dev.neo.autoflow.core.toWorkspaceV2
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.io.IOException
import java.io.OutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.Required
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToStream


private const val MAX_STORED_BYTES = 32 * 1_048_576
private const val MAX_WORKSPACE_EXCHANGE_BYTES = 1_048_576

private class SizeLimitExceededException : IOException()

private class LimitedOutputStream(private val limit: Int) : OutputStream() {
    private val output = ByteArrayOutputStream()

    override fun write(value: Int) {
        ensureCapacity(1)
        output.write(value)
    }

    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        ensureCapacity(length)
        output.write(bytes, offset, length)
    }

    fun toByteArray(): ByteArray = output.toByteArray()

    private fun ensureCapacity(count: Int) {
        if (count > limit - output.size()) throw SizeLimitExceededException()
    }
}


internal fun requireBoundedJsonStructure(source: String) = requireCanonicalJsonStructure(source, MAX_STORED_BYTES)

internal fun boundedPrivateJsonBytes(source: String): ByteArray {
    val bytes = source.toByteArray(Charsets.UTF_8)
    require(bytes.size <= MAX_STORED_BYTES) {
        "本地数据超过 32 MiB 安全限制；更改未保存，之前的数据已保留，请减少配置或动作内容"
    }
    try {
        requireBoundedJsonStructure(source)
    } catch (_: IllegalArgumentException) {
        throw IllegalArgumentException("新数据超过本机安全存储边界；更改未保存，之前的数据已保留")
    }
    return bytes
}

internal fun readBoundedPrivateJson(input: InputStream): String {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        if (count == 0) continue
        require(count <= MAX_STORED_BYTES - output.size()) { "本地文件超过 32 MiB 安全限制，原文件已保留" }
        output.write(buffer, 0, count)
    }
    val source = try {
        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(output.toByteArray())).toString()
    } catch (_: Exception) {
        throw IllegalArgumentException("本机 JSON 文件编码无效，原文件已保留")
    }
    requireBoundedJsonStructure(source)
    return source
}

@OptIn(ExperimentalSerializationApi::class)
internal fun encodeWorkspaceExchange(json: Json, workspace: Workspace): String {
    val output = LimitedOutputStream(MAX_WORKSPACE_EXCHANGE_BYTES)
    try {
        json.encodeToStream(workspace.copy(runs = emptyList(), paused = false, keepScreenOn = true), output)
    } catch (_: SizeLimitExceededException) {
        throw IllegalArgumentException("自动化配置总量超过 1 MiB，不支持完整备份")
    }
    val source = String(output.toByteArray(), Charsets.UTF_8)
    requireBoundedJsonStructure(source)
    return source
}
@Serializable
internal data class AlarmTicket(val at: Long, val token: String)

@Serializable
internal data class ExecutionTicket(
    val token: String,
    val revision: String,
    val source: String,
    val manual: Boolean = false,
    val expedited: Boolean = false,
)

@Serializable
internal data class StoredState(
    @Required
    val workspace: Workspace = Workspace(),
    val revisions: Map<String, String> = emptyMap(),
    val alarms: Map<String, AlarmTicket> = emptyMap(),
    val pending: Map<String, ExecutionTicket> = emptyMap(),
    val requestedActivation: Map<String, Boolean> = emptyMap(),
    val canonicalWorkspace: WorkspaceV3? = null,
)

internal class StateStore(context: Context, private val beforeFinishWrite: () -> Unit = {}) {
    private val file = AtomicFile(File(context.filesDir, "workspace.json"))
    val json = Json { encodeDefaults = true }

    fun load(): StoredState {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return StoredState()
        val source = file.openRead().use(::readBoundedPrivateJson)
        return json.decodeFromString<StoredState>(source).let { stored ->
            stored.copy(workspace = stored.workspace.migrateToCurrentVersion()).also { state ->
                state.workspace.validate()
                state.validateImportHolds()
            }
        }
    }

    fun write(state: StoredState) {
        state.validateImportHolds()
        val bytes = boundedPrivateJsonBytes(json.encodeToString(state))
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            beforeFinishWrite()
            file.finishWrite(stream)
        } catch (failure: Exception) {
            file.failWrite(stream)
            throw failure
        }
    }
}

private fun StoredState.validateImportHolds() {
    require(requestedActivation.keys.all { id -> workspace.automations.any { it.id == id && !it.enabled } }) { "Imported configurations must remain disabled until reviewed" }
    require(requestedActivation.keys.none { it in pending || it in alarms }) { "Imported configurations cannot have execution or scheduling tickets" }
    canonicalWorkspace?.let { graph ->
        require(graph.toWorkspaceV2(honorImportHolds = true) == workspace) { "Canonical private state does not match its runtime projection" }
        require(graph.tasks.filter { it.activation.importHold }.associate { it.sourceId to it.activation.scheduledEnabled } == requestedActivation) { "Canonical import holds do not match their stored activation requests" }
    }
}
