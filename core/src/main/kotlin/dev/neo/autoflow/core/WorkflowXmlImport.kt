package dev.neo.autoflow.core

import java.io.StringReader
import java.nio.charset.StandardCharsets.UTF_8
import java.security.MessageDigest
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.EntityResolver
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.XMLReader
import org.xml.sax.ext.DefaultHandler2

private const val MAX_WORKFLOW_XML_BYTES = 1_048_576
private const val MAX_WORKFLOW_XML_DEPTH = 64
private const val MAX_WORKFLOW_XML_NODES = 20_000
private const val MAX_WORKFLOW_XML_TEXT_CHARS = 65_536
private const val PINNED_WORKFLOW_XML_VERSION = "1.0"

enum class WorkflowXmlLossCode {
    UNSUPPORTED_DOCUMENT_ELEMENT,
    UNSUPPORTED_TASK_FIELD,
    UNSUPPORTED_ACTION,
    UNSUPPORTED_ACTION_VERSION,
    UNSUPPORTED_ARGUMENTS,
    UNREPRESENTABLE_COMMON_FIELD,
    INVALID_TASK_ID,
    INVALID_TASK_NAME,
    EMPTY_TASK,
    INVALID_MAPPED_ACTION,
    OMITTED_TASK_METADATA,
}

data class WorkflowXmlLoss(val path: String, val code: WorkflowXmlLossCode, val blocking: Boolean)

data class WorkflowXmlTaskReport(
    val sourceId: String?,
    val mappedActions: Map<String, String>,
    val losses: List<WorkflowXmlLoss>,
    val automation: Automation?,
    val mappedNodes: List<CanonicalActionNode>,
)

data class WorkflowXmlImportReport(
    val sourceVersion: String,
    val sourceSha256: String,
    val tasks: List<WorkflowXmlTaskReport>,
    val losses: List<WorkflowXmlLoss>,
    val sourceXml: String,
) {
    val isImportable: Boolean get() = tasks.isNotEmpty() && losses.none { it.blocking } && tasks.all { it.automation != null }

    fun requireAutomations(): List<Automation> {
        if (!isImportable) throw WorkflowXmlImportException(this)
        return tasks.map { requireNotNull(it.automation) }
    }
}

class WorkflowXmlImportException(val report: WorkflowXmlImportReport) :
    IllegalArgumentException("工作流 XML 未完整映射，未导入任何内容（${report.blockingLossSummary()}）。结构化损失报告可供调用方检查。")

private fun WorkflowXmlImportReport.blockingLossSummary(): String =
    (losses + tasks.flatMap { it.losses }).filter { it.blocking }.groupingBy { it.code }.eachCount()
        .entries.joinToString("、") { "${it.key}×${it.value}" }


/** Inspects the supported workflow XML slice; unsupported input remains diagnostic, never executable. */
fun inspectWorkflowXml(source: String): WorkflowXmlImportReport {
    if (source.toByteArray(UTF_8).size > MAX_WORKFLOW_XML_BYTES) throw IllegalArgumentException("工作流 XML exceeds the 1 MiB limit")
    val root = try {
        val builder = SecureWorkflowXmlTreeBuilder()
        secureXmlReader().apply {
            contentHandler = builder
            setProperty("http://xml.org/sax/properties/lexical-handler", builder)
        }.parse(InputSource(StringReader(source)))
        builder.root ?: throw IllegalArgumentException()
    } catch (_: Exception) {
        throw IllegalArgumentException("工作流 XML is malformed, unsafe, or unsupported")
    }
    if (root.name != "WorkflowData" || root.attributes["tv"] != PINNED_WORKFLOW_XML_VERSION) {
        throw IllegalArgumentException("Only the pinned 工作流 XML slice is supported")
    }

    val documentLosses = mutableListOf<WorkflowXmlLoss>()
    if (root.attributes.keys.any { it !in setOf("sr", "dvi", "tv") }) {
        documentLosses += WorkflowXmlLoss("/WorkflowData", WorkflowXmlLossCode.UNSUPPORTED_DOCUMENT_ELEMENT, true)
    }
    val tasks = mutableListOf<WorkflowXmlTaskReport>()
    val hash = MessageDigest.getInstance("SHA-256").digest(source.toByteArray(UTF_8)).joinToString("") { "%02x".format(it) }
    root.children.forEachIndexed { index, element ->
        if (element.name == "Task") tasks += inspectTask(element, hash)
        else documentLosses += WorkflowXmlLoss("/WorkflowData/Child[$index]", WorkflowXmlLossCode.UNSUPPORTED_DOCUMENT_ELEMENT, true)
    }
    if (tasks.isEmpty()) documentLosses += WorkflowXmlLoss("/WorkflowData/Task", WorkflowXmlLossCode.EMPTY_TASK, true)
    val sourceIds = tasks.mapNotNull { it.sourceId }
    if (sourceIds.distinct().size != sourceIds.size) documentLosses += WorkflowXmlLoss("/WorkflowData/Task/id", WorkflowXmlLossCode.INVALID_TASK_ID, true)
    return WorkflowXmlImportReport(PINNED_WORKFLOW_XML_VERSION, hash, tasks, documentLosses, source)
}

private fun inspectTask(task: XmlNode, sourceHash: String): WorkflowXmlTaskReport {
    val sourceId = task.childText("id")
    val index = sourceId?.takeIf { it.matches(Regex("[0-9]{1,12}")) }
    val taskPath = index?.let { "/Task[$it]" } ?: "/Task"
    val losses = mutableListOf<WorkflowXmlLoss>()
    if (task.attributes.keys != setOf("sr") || task.attributes["sr"] != index?.let { "task$it" }) {
        losses += WorkflowXmlLoss("$taskPath/@sr", WorkflowXmlLossCode.INVALID_TASK_ID, true)
    }
    if (index == null) losses += WorkflowXmlLoss("$taskPath/id", WorkflowXmlLossCode.INVALID_TASK_ID, true)
    val name = task.childText("nme")
    if (name.isNullOrBlank() || name.length > 120) losses += WorkflowXmlLoss("$taskPath/nme", WorkflowXmlLossCode.INVALID_TASK_NAME, true)

    task.children.filter { it.name in setOf("cdate", "edate") }.forEach { metadata ->
        if (metadata.text.toString().toLongOrNull() == null || metadata.children.isNotEmpty()) {
            losses += WorkflowXmlLoss("$taskPath/${metadata.name}", WorkflowXmlLossCode.UNSUPPORTED_TASK_FIELD, true)
        } else {
            losses += WorkflowXmlLoss("$taskPath/${metadata.name}", WorkflowXmlLossCode.OMITTED_TASK_METADATA, false)
        }
    }
    task.children.forEachIndexed { fieldIndex, field ->
        if (field.name !in setOf("id", "nme", "cdate", "edate", "Action")) {
            losses += WorkflowXmlLoss("$taskPath/Field[$fieldIndex]", WorkflowXmlLossCode.UNSUPPORTED_TASK_FIELD, true)
        }
    }
    if (task.children.count { it.name == "id" } != 1 || task.children.count { it.name == "nme" } != 1) {
        losses += WorkflowXmlLoss(taskPath, WorkflowXmlLossCode.UNSUPPORTED_TASK_FIELD, true)
    }

    val actions = task.children.filter { it.name == "Action" }
    val mappedPaths = linkedMapOf<String, String>()
    val mappedActions = mutableListOf<Action>()
    val mappedNodes = mutableListOf<CanonicalActionNode>()
    actions.forEachIndexed { actionIndex, action ->
        val actionId = action.attributes["sr"]
        val actionPath = "$taskPath/Action[$actionIndex]"
        if (action.attributes.keys != setOf("sr", "ve") || action.attributes["ve"] != "7" ||
            actionId != "act$actionIndex") {
            losses += WorkflowXmlLoss("$actionPath/@sr", WorkflowXmlLossCode.UNSUPPORTED_ACTION_VERSION, true)
            return@forEachIndexed
        }
        val codes = action.children.filter { it.name == "code" }
        val code = codes.singleOrNull()?.text?.toString()?.toIntOrNull()
        if (codes.size != 1 || codes.single().children.isNotEmpty()) {
            losses += WorkflowXmlLoss("$actionPath/code", WorkflowXmlLossCode.UNSUPPORTED_ARGUMENTS, true)
            return@forEachIndexed
        }
        val common = mapWorkflowCommonFields(action, actionPath, sourceHash, losses)
        when (code) {
            30 -> {
                val mapped = mapWaitAction(action, actionPath, losses)
                if (mapped != null) {
                    mappedActions += mapped
                    mappedPaths[actionPath] = "Wait"
                    mappedNodes += CanonicalActionNode(
                        "xml-$index:action-$actionIndex", "autoflow.action.wait", 1,
                        mapOf("seconds" to CanonicalValueEntry(CanonicalValue.IntegerValue(mapped.seconds), CanonicalSensitivity.PUBLIC)),
                        common, unsupportedReason = if (common.label != null || common.continueAfterError || common.nativeCondition != null) "Common XML fields are not supported by the current importer runtime" else null,
                        provenance = mapOf("productVersion" to PINNED_WORKFLOW_XML_VERSION, "nativeCode" to "30", "sourceSha256" to sourceHash, "sourcePath" to actionPath),
                    )
                }
            }
            61 -> {
                val mapped = mapVibrateAction(action, actionPath, losses)
                if (mapped != null) {
                    mappedActions += mapped
                    mappedPaths[actionPath] = "Vibrate"
                    mappedNodes += CanonicalActionNode(
                        "xml-$index:action-$actionIndex", "autoflow.action.vibrate", 1,
                        mapOf("milliseconds" to CanonicalValueEntry(CanonicalValue.IntegerValue(mapped.milliseconds), CanonicalSensitivity.PUBLIC)),
                        common, unsupportedReason = if (common.label != null || common.continueAfterError || common.nativeCondition != null) "Common XML fields are not supported by the current importer runtime" else null,
                        provenance = mapOf("productVersion" to PINNED_WORKFLOW_XML_VERSION, "nativeCode" to "61", "sourceSha256" to sourceHash, "sourcePath" to actionPath),
                    )
                }
            }
            else -> {
                losses += WorkflowXmlLoss("$actionPath/code", WorkflowXmlLossCode.UNSUPPORTED_ACTION, true)
            }
        }
    }
    if (actions.isEmpty()) losses += WorkflowXmlLoss("$taskPath/Action", WorkflowXmlLossCode.EMPTY_TASK, true)
    if (mappedActions.size != actions.size) {
        // A recognized action with an unrepresentable field is still not a complete task mapping.
        if (mappedActions.isEmpty() && actions.isNotEmpty() && losses.none { it.blocking }) {
            losses += WorkflowXmlLoss("$taskPath/Action", WorkflowXmlLossCode.UNSUPPORTED_ACTION, true)
        }
    }
    val automation = if (losses.none { it.blocking } && index != null && !name.isNullOrBlank()) {
        Automation(id = "xml-$index", name = name, enabled = false, trigger = Trigger.Manual, actions = mappedActions)
            .takeIf { it.validationErrors().isEmpty() }
            ?: run {
                losses += WorkflowXmlLoss(taskPath, WorkflowXmlLossCode.INVALID_MAPPED_ACTION, true)
                null
            }
    } else null
    return WorkflowXmlTaskReport(index, mappedPaths, losses, automation, mappedNodes)
}

private fun mapWaitAction(action: XmlNode, path: String, losses: MutableList<WorkflowXmlLoss>): Action.Wait? {
    val arguments = mutableMapOf<Int, Long>()
    action.children.filter { it.name != "code" && it.name !in setOf("label", "se", "ConditionList") }
        .forEachIndexed { fieldIndex, field ->
            val key = Regex("arg([0-9]+)").matchEntire(field.attributes["sr"].orEmpty())?.groupValues?.get(1)?.toIntOrNull()
            val value = if (field.name == "Int" && field.attributes.keys == setOf("sr", "val") && field.children.isEmpty() && field.text.isBlank()) {
                field.attributes["val"]?.toLongOrNull()
            } else null
            if (key == null || value == null || arguments.put(key, value) != null) {
                losses += WorkflowXmlLoss("$path/Field[$fieldIndex]", WorkflowXmlLossCode.UNSUPPORTED_ARGUMENTS, true)
            }
        }
    if (arguments.keys != (0..4).toSet()) {
        losses += WorkflowXmlLoss("$path/arg0..arg4", WorkflowXmlLossCode.UNSUPPORTED_ARGUMENTS, true)
        return null
    }
    val values = (0..4).map { arguments.getValue(it) }
    if (values[0] !in 0..999 || values[1] !in 0..59 || values[2] !in 0..59 || values[3] !in 0..23 || values[4] !in 0..60) {
        losses += WorkflowXmlLoss("$path/arg0..arg4", WorkflowXmlLossCode.UNSUPPORTED_ARGUMENTS, true)
        return null
    }
    if (values[0] != 0L) {
        losses += WorkflowXmlLoss("$path/arg0", WorkflowXmlLossCode.UNSUPPORTED_ARGUMENTS, true)
        return null
    }
    val seconds = values[1] + values[2] * 60 + values[3] * 3_600 + values[4] * 86_400
    if (seconds !in 1..300) {
        losses += WorkflowXmlLoss("$path/arg0..arg4", WorkflowXmlLossCode.UNSUPPORTED_ARGUMENTS, true)
        return null
    }
    return Action.Wait(seconds)
}

private fun mapVibrateAction(action: XmlNode, path: String, losses: MutableList<WorkflowXmlLoss>): Action.Vibrate? {
    val arguments = mutableMapOf<Int, Long>()
    action.children.filter { it.name != "code" && it.name !in setOf("label", "se", "ConditionList") }
        .forEachIndexed { fieldIndex, field ->
            val key = Regex("arg([0-9]+)").matchEntire(field.attributes["sr"].orEmpty())?.groupValues?.get(1)?.toIntOrNull()
            val value = if (field.name == "Int" && field.attributes.keys == setOf("sr", "val") && field.children.isEmpty() && field.text.isBlank()) {
                field.attributes["val"]?.toLongOrNull()
            } else null
            if (key == null || value == null || arguments.put(key, value) != null) {
                losses += WorkflowXmlLoss("$path/Field[$fieldIndex]", WorkflowXmlLossCode.UNSUPPORTED_ARGUMENTS, true)
            }
        }
    val ms = arguments[0]
    if (arguments.keys != setOf(0) || ms == null || ms !in 1..5000) {
        losses += WorkflowXmlLoss("$path/arg0", WorkflowXmlLossCode.UNSUPPORTED_ARGUMENTS, true)
        return null
    }
    return Action.Vibrate(ms)
}

internal data class XmlNode(
    val name: String,
    val attributes: Map<String, String>,
    val children: MutableList<XmlNode> = mutableListOf(),
    val text: StringBuilder = StringBuilder(),
) {
    fun childText(name: String): String? = children.singleOrNull { it.name == name }?.takeIf { it.children.isEmpty() }?.text?.toString()
}

private class SecureWorkflowXmlTreeBuilder : DefaultHandler2() {
    private val stack = ArrayDeque<XmlNode>()
    var root: XmlNode? = null
        private set
    private var nodes = 0
    override fun startDTD(name: String?, publicId: String?, systemId: String?) {
        throw SAXException("XML document types are disabled")
    }

    override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes) {
        require(++nodes <= MAX_WORKFLOW_XML_NODES)
        require(stack.size < MAX_WORKFLOW_XML_DEPTH)
        val values = (0 until attributes.length).associate { attributes.getQName(it) to attributes.getValue(it) }
        val element = XmlNode(qName, values)
        if (stack.isEmpty()) {
            require(root == null)
            root = element
        } else stack.last().children += element
        stack.addLast(element)
    }

    override fun characters(ch: CharArray, start: Int, length: Int) {
        val element = stack.lastOrNull() ?: return
        require(element.text.length + length <= MAX_WORKFLOW_XML_TEXT_CHARS)
        element.text.append(ch, start, length)
    }

    override fun endElement(uri: String?, localName: String?, qName: String) {
        require(stack.removeLastOrNull()?.name == qName)
    }
}

private fun secureXmlReader(): XMLReader {
    val reader = SAXParserFactory.newInstance().apply { isNamespaceAware = false; isValidating = false }.newSAXParser().xmlReader
    reader.entityResolver = EntityResolver { _, _ -> throw SAXException("External XML entities are disabled") }
    return reader
}
