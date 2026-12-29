package dev.neo.autoflow.ui

import android.app.Application
import android.net.Uri
import android.util.AtomicFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.Automation
import dev.neo.autoflow.core.CanonicalWorkspaceExportMode
import dev.neo.autoflow.core.WorkflowXmlImportException
import dev.neo.autoflow.core.WorkflowXmlImportReport
import dev.neo.autoflow.core.validationErrors
import dev.neo.autoflow.runtime.AutoFlowApplication
import dev.neo.autoflow.runtime.AutoFlowUserException
import dev.neo.autoflow.runtime.boundedPrivateJsonBytes
import dev.neo.autoflow.runtime.readBoundedPrivateJson
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal data class ActionEditorIdentity(
    val id: String = UUID.randomUUID().toString(),
    val ifTrue: List<ActionEditorIdentity> = emptyList(),
    val ifFalse: List<ActionEditorIdentity> = emptyList(),
    val body: List<ActionEditorIdentity> = emptyList(),
)

internal fun actionEditorIdentities(actions: List<Action>): List<ActionEditorIdentity> = actions.map { action ->
    when (action) {
        is Action.Branch -> ActionEditorIdentity(ifTrue = actionEditorIdentities(action.ifTrue), ifFalse = actionEditorIdentities(action.ifFalse))
        is Action.Loop -> ActionEditorIdentity(body = actionEditorIdentities(action.body))
        else -> ActionEditorIdentity()
    }
}

@Serializable
internal data class EditorSession(
    val original: Automation,
    val current: Automation,
    val existing: Boolean = false,
    // UI identity follows edits and draft recovery; it is never part of the execution model.
    val actionIdentities: List<ActionEditorIdentity> = actionEditorIdentities(current.actions),
) {
    val dirty: Boolean get() = original != current
}
internal data class UiOperation(val busy: Boolean = false, val message: String? = null)
@Serializable
private data class DraftWrite(val token: String, val session: EditorSession?)

class AutoFlowViewModel(application: Application, private val savedState: SavedStateHandle) : AndroidViewModel(application) {
    val graph = (application as AutoFlowApplication).graph
    private val json = Json { encodeDefaults = true }
    private fun hasPersistedDraftFile(): Boolean {
        val file = draftFile()
        return file.baseFile.exists() || File(file.baseFile.path + ".bak").exists()
    }

    private val _editor = MutableStateFlow<EditorSession?>(null)
    internal val editor = _editor.asStateFlow()
    private val _restoring = MutableStateFlow(savedState.get<String>("draftToken") != null || hasPersistedDraftFile())
    internal val restoring = _restoring.asStateFlow()
    private val _operation = MutableStateFlow(UiOperation())
    internal val operation = _operation.asStateFlow()
    private val _xmlImportReport = MutableStateFlow<WorkflowXmlImportReport?>(null)
    internal val xmlImportReport = _xmlImportReport.asStateFlow()
    private val _appearance = MutableStateFlow(AutoFlowThemeStore.load(application))
    internal val appearance = _appearance.asStateFlow()
    private val writes = Channel<DraftWrite>(Channel.CONFLATED)

    init {
        viewModelScope.launch {
            val token = savedState.get<String>("draftToken")
            if (token != null || hasPersistedDraftFile()) {
                try {
                    val restored = withContext(Dispatchers.IO) {
                        val stored = draftFile().openRead().use(::readBoundedPrivateJson).let { json.decodeFromString<DraftWrite>(it) }
                        if (token != null) {
                            require(stored.token == token) { "草稿标识不匹配" }
                            stored
                        } else {
                            // Cold reopen or post-update install: restore only genuinely unsaved drafts.
                            stored.takeIf { it.session?.dirty == true }
                        }
                    }
                    if (restored?.session != null) {
                        savedState["draftToken"] = restored.token
                        _editor.value = restored.session
                        if (token == null) report("已恢复上次未保存的草稿")
                    } else if (token == null) {
                        withContext(Dispatchers.IO) { runCatching { draftFile().delete() } }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    if (token != null) report("草稿恢复失败；已保存的自动化没有变化。")
                    else withContext(Dispatchers.IO) { runCatching { draftFile().delete() } }
                    savedState.remove<String>("draftToken")
                } finally {
                    _restoring.value = false
                }
            }
            for (write in writes) {
                try {
                    withContext(Dispatchers.IO) {
                        val file = draftFile()
                        if (write.session == null) file.delete() else {
                            val bytes = boundedPrivateJsonBytes(json.encodeToString(write))
                            val stream = file.startWrite()
                            try { stream.write(bytes); file.finishWrite(stream) }
                            catch (failure: Exception) { file.failWrite(stream); throw failure }
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) { report("草稿暂存失败，请保存自动化以免丢失修改。") }
            }
        }
    }

    private fun draftFile() = AtomicFile(File(getApplication<Application>().filesDir, "editor-draft.json"))

    internal fun edit(automation: Automation) {
        if (_operation.value.busy || _restoring.value) return
        val session = EditorSession(automation, automation, graph.workspace.value?.automations?.any { it.id == automation.id } == true)
        val token = UUID.randomUUID().toString()
        savedState["draftToken"] = token
        _editor.value = session
        writes.trySend(DraftWrite(token, session))
    }

    internal fun update(automation: Automation) {
        val session = _editor.value ?: return
        if (_operation.value.busy) return
        updateEditor(session.copy(current = automation))
    }

    internal fun updateActions(actions: List<Action>, identities: List<ActionEditorIdentity>) {
        val session = _editor.value ?: return
        if (_operation.value.busy) return
        updateEditor(session.copy(current = session.current.copy(actions = actions), actionIdentities = identities))
    }

    private fun updateEditor(next: EditorSession) {
        _editor.value = next
        savedState.get<String>("draftToken")?.let { writes.trySend(DraftWrite(it, next)) }
    }

    internal fun closeEditor() {
        if (_operation.value.busy) return
        _editor.value = null
        savedState.remove<String>("draftToken")?.let { writes.trySend(DraftWrite(it, null)) }
    }

    internal fun resetDraft() {
        val session = _editor.value ?: return
        if (_operation.value.busy || !session.dirty) return
        updateEditor(session.copy(current = session.original, actionIdentities = actionEditorIdentities(session.original.actions)))
        report("已还原为上次保存的内容")
    }

    internal fun save() {
        val session = _editor.value ?: return
        val automation = session.current
        val errors = automation.validationErrors()
        if (errors.isNotEmpty()) { report(errors.joinToString("；")); return }
        perform("自动化已保存") {
            graph.save(automation, expectedOriginal = session.original.takeIf { session.existing })
            _editor.value = null
            savedState.remove<String>("draftToken")?.let { writes.trySend(DraftWrite(it, null)) }
        }
    }

    internal fun delete(id: String) = perform("自动化已删除") { graph.delete(id) }
    internal fun enable(id: String, enabled: Boolean) = perform(if (enabled) "已启用" else "已停用") { graph.setEnabled(id, enabled) }
    internal fun pause(paused: Boolean) = perform(if (paused) "全部自动化已暂停" else "自动化已恢复") { graph.setPaused(paused) }
    internal fun keepScreenOn(on: Boolean) = perform(if (on) "已开启屏幕常亮" else "已关闭屏幕常亮") { graph.setKeepScreenOn(on) }
    internal fun setGlobalVariable(name: String, value: String) = perform("已保存全局变量 $name") { graph.setGlobalVariable(name, value) }
    internal fun deleteGlobalVariable(name: String) = perform("已删除全局变量 $name") { graph.deleteGlobalVariable(name) }
    internal fun run(id: String) = perform("已加入执行队列，请在记录中查看结果") { graph.enqueue(id) }
    internal fun cancelRun(id: String) = perform("已请求停止本次运行（已完成的外部操作无法撤销）") { graph.cancelRun(id) }
    internal fun clearCompletedRuns() = perform("已清空已结束的运行记录") { graph.clearCompletedRuns() }
    internal fun restartPowerMonitor() = perform("已请求启动设备事件监听，请查看实际状态") { graph.restartPowerMonitor() }
    internal fun clearXmlImportReport() { _xmlImportReport.value = null }

    internal fun setThemeMode(mode: ThemeMode) {
        val next = _appearance.value.copy(mode = mode)
        _appearance.value = next
        AutoFlowThemeStore.save(getApplication(), next)
    }

    internal fun setThemePalette(palette: ThemePalette) {
        val next = _appearance.value.copy(palette = palette)
        _appearance.value = next
        AutoFlowThemeStore.save(getApplication(), next)
    }

    internal fun importDocument(uri: Uri) = perform("导入完成；所有副本均已停用，请检查后启用") {
        val text = try {
            withContext(Dispatchers.IO) {
                val resolver = getApplication<Application>().contentResolver
                val bytes = resolver.openInputStream(uri)?.use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (output.size() <= 1_048_576) {
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        val count = input.read(buffer, 0, minOf(buffer.size, 1_048_577 - output.size()))
                        if (count < 0) break
                        if (count == 0) {
                            val single = input.read()
                            if (single < 0) break
                            output.write(single)
                        } else output.write(buffer, 0, count)
                    }
                    if (output.size() > 1_048_576) throw DocumentInputException("备份文件不能超过 1 MiB")
                    output.toByteArray()
                } ?: throw DocumentInputException("无法读取所选文件")
                Charsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                    .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(bytes)).toString()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (safe: DocumentInputException) {
            throw safe
        } catch (_: Exception) {
            throw DocumentInputException("无法读取备份，请检查文件权限、格式与 UTF-8 编码。")
        }
        if (text.trimStart().startsWith("<")) graph.importWorkflowXml(text) else graph.importJson(text)
    }

    internal fun exportDocument(uri: Uri, mode: CanonicalWorkspaceExportMode = CanonicalWorkspaceExportMode.INCLUDE_SECRETS) = perform(
        if (mode == CanonicalWorkspaceExportMode.INCLUDE_SECRETS) {
            "完整备份已导出；文件可能包含请求地址、变量和动作条件各项文字，请妥善保管"
        } else {
            "脱敏快照已导出；敏感字段已替换为占位符，仅用于审阅分享（不可重新导入）"
        },
    ) {
        val text = graph.exportCanonicalJson(mode)
        val bytes = withContext(Dispatchers.IO) { text.toByteArray(Charsets.UTF_8) }
        if (bytes.size > 1_048_576) throw DocumentInputException("配置超过 1 MiB，无法生成导出文件")
        try {
            withContext(Dispatchers.IO) {
                val resolver = getApplication<Application>().contentResolver
                resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
                    ?: throw DocumentInputException("无法写入所选位置")
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            throw DocumentInputException("备份写入失败，请检查目标位置及访问权限；已保存配置没有变化。")
        }
    }

    internal fun report(message: String) { _operation.value = _operation.value.copy(message = message) }
    internal fun clearMessage() { _operation.value = _operation.value.copy(message = null) }
    private fun userMessage(failure: Exception): String = when (failure) {
        is WorkflowXmlImportException -> {
            _xmlImportReport.value = failure.report
            failure.message ?: "工作流 XML 包含暂不支持的字段，已显示诊断详情。"
        }
        is kotlinx.serialization.SerializationException -> "备份格式无效或版本不受支持。"
        is java.io.IOException -> "文件读写失败，请重新选择位置或文件。"
        is SecurityException -> "系统拒绝了这项文件或权限操作。"
        is AutoFlowUserException -> failure.message?.takeIf { it.isNotBlank() } ?: "当前状态不允许此操作。"
        is IllegalArgumentException -> failure.message?.takeIf { it.isNotBlank() } ?: "输入内容无效。"
        else -> "操作失败，请重试。"
    }


    private fun perform(success: String, block: suspend () -> Unit) {
        if (_operation.value.busy) return
        _operation.value = UiOperation(busy = true)
        viewModelScope.launch {
            try { block(); _operation.value = UiOperation(message = success) }
            catch (cancelled: CancellationException) { _operation.value = UiOperation(); throw cancelled }
            catch (failure: Exception) { _operation.value = UiOperation(message = userMessage(failure)) }
        }
    }
    internal fun editTemplate(automation: Automation) {
        edit(automation.copy(id = UUID.randomUUID().toString(), enabled = false, updatedAt = System.currentTimeMillis()))
    }
}

private class DocumentInputException(message: String) : IllegalArgumentException(message)
