package dev.neo.autoflow.core

import java.math.BigDecimal
import java.net.URI

fun validateCanonicalParameters(spec: CanonicalSpec, values: Map<String, CanonicalValueEntry>) {
    val validator = CanonicalValueValidator(emptyList(), emptyList())
    spec.fields.forEach { validator.schema(it) }
    validator.parameters(spec, values)
}

internal class CanonicalValueValidator(specs: List<CanonicalSpec>, bundleSchemas: List<CanonicalBundleSchema>) {
    private val structured = specs.filter { it.kind == CanonicalSpecKind.DATA }.associateBy { it.id to it.specVersion }
    private val bundles = bundleSchemas.associateBy { Triple(it.providerId, it.schemaId, it.schemaVersion) }

    fun parameters(spec: CanonicalSpec, values: Map<String, CanonicalValueEntry>, depth: Int = 0) {
        require(depth < 64) { "Canonical values are too deep" }
        require(spec.specSchemaVersion == CANONICAL_SPEC_SCHEMA_VERSION && spec.specVersion > 0)
        require(spec.availability == CanonicalAvailability.ACTIVE || spec.availability == CanonicalAvailability.CONDITIONAL) { "Unresolved specification cannot describe configured values" }
        require(values.keys == spec.fields.map { it.key }.toSet()) { "Canonical parameters must explicitly cover the declared fields" }
        spec.fields.forEach { field ->
            require(field.resolution == CanonicalFieldResolution.READY && field.visibility == CanonicalVisibility.ALWAYS) { "Unresolved canonical field cannot be configured" }
            val entry = values.getValue(field.key)
            require(entry.sensitivity == field.sensitivity) { "Canonical field sensitivity does not match its specification" }
            value(field, entry.value, depth + 1)
        }
    }

    fun schema(field: CanonicalFieldSpec, depth: Int = 0) {
        require(depth < 64 && (field.nativeIndex == null || field.nativeIndex >= 0))
        require(field.bindingModes.isNotEmpty())
        if (field.resolution == CanonicalFieldResolution.READY) {
            require(field.defaultKnowledge != CanonicalDefaultKnowledge.UNKNOWN)
            require(field.type != CanonicalFieldType.UNRESOLVED && field.constraints != CanonicalFieldConstraints.Unresolved)
            require(field.bindingModes.all { it == CanonicalBindingMode.LITERAL || it == CanonicalBindingMode.TEMPLATE }) { "Binding semantics are unresolved" }
        }
        require((field.defaultKnowledge == CanonicalDefaultKnowledge.VALUE) == (field.default != CanonicalValue.Unset)) { "Unknown default and explicit unset are distinct" }
        when (val limits = field.constraints) {
            is CanonicalFieldConstraints.Integer -> require(field.type == CanonicalFieldType.INT && limits.minimum <= limits.maximum)
            is CanonicalFieldConstraints.Decimal -> require(field.type == CanonicalFieldType.DECIMAL && decimal(limits.minimum) <= decimal(limits.maximum))
            is CanonicalFieldConstraints.Duration -> require(field.type == CanonicalFieldType.DURATION && limits.minimum <= limits.maximum && limits.unit in setOf("seconds", "milliseconds"))
            is CanonicalFieldConstraints.Text -> require(field.type in setOf(CanonicalFieldType.STRING, CanonicalFieldType.VARIABLE) && limits.maximumCharacters >= 0)
            is CanonicalFieldConstraints.Enum -> require(field.type == CanonicalFieldType.ENUM && limits.options.isNotEmpty() && limits.options.all { it.id.isNotBlank() } && limits.options.map { it.id }.distinct().size == limits.options.size)
            is CanonicalFieldConstraints.Reference -> require(field.type == CanonicalFieldType.REFERENCE && limits.targetKind in setOf("task", "profile", "project", "scene", "component", "data", "extension"))
            is CanonicalFieldConstraints.Structured -> require(field.type == CanonicalFieldType.STRUCTURED && structured.containsKey(limits.schemaId to limits.schemaVersion))
            is CanonicalFieldConstraints.Array -> {
                require(field.type == CanonicalFieldType.ARRAY && limits.maximumItems in 0..20_000)
                schema(limits.element.field(), depth + 1)
            }
            is CanonicalFieldConstraints.App -> require(field.type == CanonicalFieldType.APP)
            is CanonicalFieldConstraints.Icon -> require(field.type == CanonicalFieldType.ICON && limits.sources.isNotEmpty())
            is CanonicalFieldConstraints.BundleSelect -> require(field.type == CanonicalFieldType.BUNDLE_SELECT && bundles.containsKey(Triple(limits.providerId, limits.schemaId, limits.schemaVersion)))
            CanonicalFieldConstraints.BooleanValue -> require(field.type == CanonicalFieldType.BOOL)
            CanonicalFieldConstraints.NullValue -> require(field.type == CanonicalFieldType.NULL)
            CanonicalFieldConstraints.Unresolved -> require(field.resolution != CanonicalFieldResolution.READY)
        }
        if (field.resolution == CanonicalFieldResolution.READY && field.defaultKnowledge == CanonicalDefaultKnowledge.VALUE) {
            value(field.copy(validation = emptyList()), field.default, depth + 1)
        }
    }

    fun value(field: CanonicalFieldSpec, value: CanonicalValue, depth: Int = 0) {
        require(depth < 64) { "Canonical values are too deep" }
        if (value == CanonicalValue.Unset) { require(!field.required) { "Required field is unset" }; return }
        require(value != CanonicalValue.Redacted) { "Redacted fields cannot be installed" }
        val binding = if (value is CanonicalValue.TemplateValue) CanonicalBindingMode.TEMPLATE else CanonicalBindingMode.LITERAL
        require(binding in field.bindingModes) { "Field binding mode is not permitted" }
        val valid = when (val limits = field.constraints) {
            is CanonicalFieldConstraints.Integer -> value is CanonicalValue.IntegerValue && value.value in limits.minimum..limits.maximum
            is CanonicalFieldConstraints.Decimal -> value is CanonicalValue.DecimalValue && decimal(value.value).let { it >= decimal(limits.minimum) && it <= decimal(limits.maximum) }
            is CanonicalFieldConstraints.Duration -> value is CanonicalValue.IntegerValue && value.value in limits.minimum..limits.maximum
            is CanonicalFieldConstraints.Text -> {
                val text = when (value) { is CanonicalValue.StringValue -> value.value; is CanonicalValue.TemplateValue -> value.text.takeIf { value.dialect == "autoflowTemplateV2" }; else -> null }
                text != null && text.length <= limits.maximumCharacters
            }
            is CanonicalFieldConstraints.Enum -> value is CanonicalValue.StringValue && limits.options.any { it.id == value.value }
            CanonicalFieldConstraints.BooleanValue -> value is CanonicalValue.BooleanValue
            CanonicalFieldConstraints.NullValue -> value == CanonicalValue.Null
            is CanonicalFieldConstraints.Reference -> value is CanonicalValue.ReferenceValue && value.targetKind == limits.targetKind
            is CanonicalFieldConstraints.App -> value is CanonicalValue.AppValue && packageName(value.packageName) && (value.activityName == null || limits.allowActivity && value.activityName.matches(Regex("\\.?[A-Za-z_$][A-Za-z0-9_$.]*")))
            is CanonicalFieldConstraints.Icon -> value is CanonicalValue.IconValue && when (val source = value.source) {
                is CanonicalIconValue.Resource -> CanonicalIconSource.RESOURCE in limits.sources && packageName(source.packageName) && source.resourceName.matches(Regex("[a-z][a-z0-9_]*/[a-z][a-z0-9_]*"))
                is CanonicalIconValue.ContentUri -> CanonicalIconSource.CONTENT_URI in limits.sources && runCatching { URI(source.uri) }.getOrNull()?.let { it.scheme == "content" && !it.authority.isNullOrBlank() && it.userInfo == null && it.fragment == null } == true
            }
            is CanonicalFieldConstraints.Structured -> value is CanonicalValue.StructuredValue && value.schemaId == limits.schemaId && value.schemaVersion == limits.schemaVersion && run {
                parameters(requireNotNull(structured[limits.schemaId to limits.schemaVersion]), value.fields, depth + 1); true
            }
            is CanonicalFieldConstraints.Array -> value is CanonicalValue.ArrayValue && value.values.size <= limits.maximumItems && run {
                value.values.forEach { value(limits.element.field(), it, depth + 1) }; true
            }
            is CanonicalFieldConstraints.BundleSelect -> value is CanonicalValue.BundleSelectionValue && value.providerId == limits.providerId && value.schemaId == limits.schemaId && value.schemaVersion == limits.schemaVersion && run {
                val bundle = requireNotNull(bundles[Triple(limits.providerId, limits.schemaId, limits.schemaVersion)])
                require(value.fields.keys == bundle.fields.map { it.key }.toSet())
                bundle.fields.forEach { item ->
                    val entry = value.fields.getValue(item.key)
                    require(entry.sensitivity == item.sensitivity)
                    require(if (entry.value == CanonicalValue.Unset) !item.required else bundleValue(item.type, entry.value)) { "Invalid typed Bundle field" }
                }; true
            }
            CanonicalFieldConstraints.Unresolved -> false
        }
        require(valid) { "Canonical parameter type or domain is invalid" }
        field.validation.forEach { rule ->
            when (rule) {
                CanonicalValidationRule.HTTPS_WITHOUT_USERINFO -> {
                    val text = when (value) { is CanonicalValue.StringValue -> value.value; is CanonicalValue.TemplateValue -> value.text; else -> error("Invalid URL field") }
                    val uri = runCatching { URI(text.replace(Regex("\\$\\{[A-Za-z_][A-Za-z0-9_.]*}"), "value")) }.getOrNull()
                    require(uri?.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null) { "Invalid HTTPS field" }
                }
                CanonicalValidationRule.TASKER_VARIABLE_NAME -> require(value is CanonicalValue.StringValue && (value.value.isEmpty() || validVariableName(value.value))) { "Invalid variable name" }
                CanonicalValidationRule.VARIABLE_READ_NAME -> require(value is CanonicalValue.StringValue && value.value.matches(Regex("[A-Za-z_][A-Za-z0-9_]{0,63}"))) { "Invalid variable read target" }
                CanonicalValidationRule.NONEMPTY -> require(value !is CanonicalValue.StringValue || value.value.isNotEmpty()) { "Empty field is not permitted" }
            }
        }
    }

    private fun CanonicalArrayElementSpec.field() = CanonicalFieldSpec("element", type, constraints, CanonicalValue.Unset, bindingModes = bindingModes, sensitivity = sensitivity, validation = validation, defaultKnowledge = CanonicalDefaultKnowledge.UNSET)

    private fun bundleValue(type: CanonicalBundleFieldType, value: CanonicalValue): Boolean = when (type) {
        CanonicalBundleFieldType.STRING -> value is CanonicalValue.BundleStringValue
        CanonicalBundleFieldType.BOOLEAN -> value is CanonicalValue.BundleBooleanValue
        CanonicalBundleFieldType.INT32 -> value is CanonicalValue.BundleInt32Value
        CanonicalBundleFieldType.INT64 -> value is CanonicalValue.BundleInt64Value
        CanonicalBundleFieldType.FLOAT32 -> value is CanonicalValue.BundleFloat32Value && value.value.toFloatOrNull()?.isFinite() == true
        CanonicalBundleFieldType.FLOAT64 -> value is CanonicalValue.BundleFloat64Value && value.value.toDoubleOrNull()?.isFinite() == true
        CanonicalBundleFieldType.STRING_ARRAY -> value is CanonicalValue.BundleStringArrayValue
        CanonicalBundleFieldType.BOOLEAN_ARRAY -> value is CanonicalValue.BundleBooleanArrayValue
        CanonicalBundleFieldType.INT32_ARRAY -> value is CanonicalValue.BundleInt32ArrayValue
        CanonicalBundleFieldType.INT64_ARRAY -> value is CanonicalValue.BundleInt64ArrayValue
        CanonicalBundleFieldType.FLOAT32_ARRAY -> value is CanonicalValue.BundleFloat32ArrayValue && value.values.all { it.toFloatOrNull()?.isFinite() == true }
        CanonicalBundleFieldType.FLOAT64_ARRAY -> value is CanonicalValue.BundleFloat64ArrayValue && value.values.all { it.toDoubleOrNull()?.isFinite() == true }
    }
}

internal fun canonicalDecimal(value: String): BigDecimal {
    require(value.matches(Regex("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?"))) { "Invalid canonical decimal" }
    return try { BigDecimal(value) } catch (_: NumberFormatException) { throw IllegalArgumentException("Invalid canonical decimal") }
}
private fun decimal(value: String) = canonicalDecimal(value)
internal fun packageName(value: String): Boolean = value.matches(Regex("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)+"))
