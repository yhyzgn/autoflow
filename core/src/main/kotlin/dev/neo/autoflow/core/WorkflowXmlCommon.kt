package dev.neo.autoflow.core

internal fun mapWorkflowCommonFields(action: XmlNode, path: String, sourceHash: String, losses: MutableList<WorkflowXmlLoss>): CanonicalCommonFields {
    fun reject(name: String) { losses += WorkflowXmlLoss("$path/$name", WorkflowXmlLossCode.UNREPRESENTABLE_COMMON_FIELD, true) }
    fun leaf(name: String): String? {
        val fields = action.children.filter { it.name == name }
        if (fields.isEmpty()) return null
        if (fields.size != 1 || fields.single().attributes.isNotEmpty() || fields.single().children.isNotEmpty()) { reject(name); return null }
        return fields.single().text.toString()
    }
    val label = leaf("label")
    val stop = leaf("se")
    if (stop != null && stop !in setOf("true", "false")) reject("se")
    if (label != null) reject("label")
    if (stop == "false") reject("se")
    val conditions = action.children.filter { it.name == "ConditionList" }
    val condition = if (conditions.isEmpty()) null else {
        reject("ConditionList")
        val list = conditions.singleOrNull()
        val item = list?.children?.singleOrNull()
        if (list?.attributes != mapOf("sr" to "if") || list.text.isNotBlank() || item?.name != "Condition" || item.attributes != mapOf("sr" to "c0", "ve" to "3") || item.text.isNotBlank() ||
            item.children.map { it.name }.toSet() != setOf("lhs", "op", "rhs") || item.children.size != 3 || item.children.any { it.attributes.isNotEmpty() || it.children.isNotEmpty() }) null
        else {
            val operator = when (item.childText("op")) { "0" -> CanonicalNativeConditionOperator.EQUALS; "2" -> CanonicalNativeConditionOperator.MATCHES; else -> null }
            operator?.let { CanonicalNativeCondition("workflowOperandsV1", "1.0", it, it.code, requireNotNull(item.childText("lhs")), requireNotNull(item.childText("rhs")), sourceHash) }
        }
    }
    return CanonicalCommonFields(label = label, continueAfterError = stop == "false", nativeCondition = condition)
}
