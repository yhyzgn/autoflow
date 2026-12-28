package dev.neo.autoflow.core


fun WorkspaceV3.validateCanonicalV3() {
    require(schemaVersion == CANONICAL_SCHEMA_VERSION && specSchemaVersion == CANONICAL_SPEC_SCHEMA_VERSION) { "Unsupported canonical version" }
    fun unique(values: List<String>) = require(values.distinct().size == values.size && values.all { it.isNotBlank() }) { "Canonical identities must be unique and nonempty" }
    unique(specs.map { "${it.kind}:${it.id}:${it.specVersion}" })
    unique(projects.map { it.id }); unique(profiles.map { it.id }); unique(tasks.map { it.id }); unique(data.map { it.id }); unique(scenes.map { it.id }); unique(extensions.map { it.id }); unique(runs.map { it.id })
    unique(tasks.map { it.sourceId })
    require(tasks.map { it.displayOrder }.distinct().size == tasks.size)
    val owned = (canonicalActionSpecs() + canonicalContextConfigurationSpecs()).associateBy { it.id }
    val valueValidator = CanonicalValueValidator(specs, bundleSchemas)
    unique(bundleSchemas.map { "${it.providerId}:${it.schemaId}:${it.schemaVersion}" })
    bundleSchemas.forEach { schema ->
        require(packageName(schema.providerId) && schema.schemaId.isNotBlank() && schema.schemaVersion > 0)
        unique(schema.fields.map { it.key })
    }
    specs.forEach { spec ->
        require(spec.id.isNotBlank() && spec.specSchemaVersion == CANONICAL_SPEC_SCHEMA_VERSION && spec.specVersion > 0)
        owned[spec.id]?.let { require(spec == it) { "AutoFlow-owned specification has been modified" } }
        unique(spec.fields.map { it.key }); unique(spec.outputs); unique(spec.childSlots.toList())
        spec.fields.forEach { valueValidator.schema(it) }
        if (spec.kind == CanonicalSpecKind.CONTEXT) {
            val contract = requireNotNull(spec.contextContract) { "Context specification must declare its family and trigger semantics" }
            require(contract.family != CanonicalContextFamily.EVENT || contract.triggerMode == CanonicalTriggerMode.EDGE)
            require(contract.family in setOf(CanonicalContextFamily.TIME, CanonicalContextFamily.EVENT) || contract.triggerMode == CanonicalTriggerMode.LEVEL)
            require(!contract.supportsInversion || contract.triggerMode == CanonicalTriggerMode.LEVEL)
        } else require(spec.contextContract == null)
    }
    val specIndex = specs.associateBy { Triple(it.kind, it.id, it.specVersion) }
    fun spec(kind: CanonicalSpecKind, id: String, version: Int): CanonicalSpec = requireNotNull(specIndex[Triple(kind, id, version)]) { "Unknown canonical specification" }
    val taskIds = tasks.map { it.id }.toSet(); val profileIds = profiles.map { it.id }.toSet(); val sceneIds = scenes.map { it.id }.toSet(); val projectIds = projects.map { it.id }.toSet(); val dataIds = data.map { it.id }.toSet()
    val componentIds = mutableSetOf<String>()
    fun collectComponents(items: List<CanonicalSceneComponent>, depth: Int = 0) {
        require(depth < 64)
        items.forEach { component -> require(component.id.isNotBlank() && componentIds.add(component.id)); component.slots.values.forEach { collectComponents(it, depth + 1) } }
    }
    scenes.forEach { collectComponents(it.roots) }
    fun reference(value: CanonicalValue.ReferenceValue) {
        val targets = when (value.targetKind) { "task" -> taskIds; "profile" -> profileIds; "project" -> projectIds; "scene" -> sceneIds; "component" -> componentIds; "data" -> dataIds; "extension" -> extensions.map { it.id }.toSet(); else -> error("Unknown canonical reference kind") }
        require(value.targetId in targets) { "Dangling canonical reference" }
    }
    fun value(value: CanonicalValue, depth: Int = 0) {
        require(depth < 64) { "Canonical value is too deep" }
        when (value) {
            is CanonicalValue.ReferenceValue -> reference(value)
            is CanonicalValue.DecimalValue -> canonicalDecimal(value.value)
            is CanonicalValue.ArrayValue -> { require(value.values.size <= 500); value.values.forEach { value(it, depth + 1) } }
            is CanonicalValue.ObjectValue -> { require(value.values.size <= 500); value.values.values.forEach { value(it, depth + 1) } }
            is CanonicalValue.TemplateValue -> require(value.dialect == "autoflowTemplateV2")
            is CanonicalValue.StructuredValue -> {
                valueValidator.parameters(spec(CanonicalSpecKind.DATA, value.schemaId, value.schemaVersion), value.fields, depth + 1)
                value.fields.values.forEach { value(it.value, depth + 1) }
            }
            is CanonicalValue.BundleSelectionValue -> {
                val field = CanonicalFieldSpec("bundle", CanonicalFieldType.BUNDLE_SELECT, CanonicalFieldConstraints.BundleSelect(value.providerId, value.schemaId, value.schemaVersion), CanonicalValue.Unset, defaultKnowledge = CanonicalDefaultKnowledge.UNSET)
                valueValidator.value(field, value, depth + 1)
            }
            is CanonicalValue.AppValue -> require(packageName(value.packageName) && (value.activityName == null || value.activityName.matches(Regex("\\.?[A-Za-z_$][A-Za-z0-9_$.]*"))))
            is CanonicalValue.IconValue -> when (val icon = value.source) {
                is CanonicalIconValue.Resource -> require(packageName(icon.packageName) && icon.resourceName.matches(Regex("[a-z][a-z0-9_]*/[a-z][a-z0-9_]*")))
                is CanonicalIconValue.ContentUri -> require(runCatching { java.net.URI(icon.uri) }.getOrNull()?.let { it.scheme == "content" && !it.authority.isNullOrBlank() && it.userInfo == null && it.fragment == null } == true)
            }
            CanonicalValue.Redacted -> error("Redacted values cannot be installed")
            else -> Unit
        }
    }
    fun parameters(spec: CanonicalSpec, values: Map<String, CanonicalValueEntry>) {
        valueValidator.parameters(spec, values)
        values.values.forEach { value(it.value) }
    }
    specs.forEach { spec -> spec.fields.forEach { value(it.default) } }
    val nodeIds = mutableSetOf<String>()
    fun nodes(items: List<CanonicalActionNode>, depth: Int = 0) {
        require(depth < 64) { "Canonical action tree is too deep" }
        items.forEach { node ->
            require(node.nodeId.isNotBlank() && nodeIds.add(node.nodeId))
            val action = spec(CanonicalSpecKind.ACTION, node.typeId, node.specVersion)
            parameters(action, node.params)
            node.commonFields.condition?.validationError()?.let { error("Invalid canonical action condition") }
            node.commonFields.nativeCondition?.let { condition ->
                require(node.commonFields.condition == null && !node.unsupportedReason.isNullOrBlank()) { "Native operand semantics are not executable by the literal guard runtime" }
                require(condition.dialect == "taskerOperandsV6_7_9" && condition.productVersion == "6.7.9" && condition.nativeCode == condition.operator.code)
                require(condition.sourceSha256.matches(Regex("[0-9a-f]{64}")) && condition.left.length <= 65_536 && condition.right.length <= 65_536)
                require(node.provenance["sourceSha256"] == condition.sourceSha256)
            }
            require(node.children.keys == action.childSlots) { "Action child slots do not match the specification" }
            unique(node.outputBindings.map { it.outputId })
            node.outputBindings.forEach { binding ->
                require(binding.outputId in action.outputs && binding.sensitivity != CanonicalSensitivity.PUBLIC)
                if (binding.target.targetKind == "taskData") require(validVariableName(binding.target.targetId)) else reference(binding.target)
            }
            node.children.values.forEach { nodes(it, depth + 1) }
        }
    }
    tasks.forEach { task ->
        require(task.displayOrder >= 0 && task.activation.policyId == "autoflowSchedulerV2" && task.cooldownMillis >= 0)
        val filters = task.admissionFilters
        require(
            filters.sampleAt == "runStart" &&
                filters.failureOutcome == "skipped" &&
                filters.minimumBatteryPercent in 0..100 &&
                filters.maximumBatteryPercent in 0..100 &&
                filters.minimumBatteryPercent <= filters.maximumBatteryPercent &&
                !(filters.chargingRequired && filters.chargingForbidden) &&
                !(filters.wifiRequired && filters.wifiForbidden) &&
                filters.screenState in setOf("ANY", "ON", "OFF") &&
                ((filters.timeWindowStart == null && filters.timeWindowEnd == null) ||
                    (filters.timeWindowStart != null && filters.timeWindowEnd != null &&
                        validClockTime(filters.timeWindowStart) && validClockTime(filters.timeWindowEnd))),
        )
        task.inputs.forEach { (name, declaration) -> require(name.isNotBlank() && declaration.scope == CanonicalDataScope.TASK && declaration.lifetime == CanonicalDataLifetime.TASK_RUN) }
        task.result?.let { require(it.scope == CanonicalDataScope.TASK && it.lifetime == CanonicalDataLifetime.TASK_RUN) }
        nodes(task.nodes)
    }
    val contextIds = mutableSetOf<String>()
    profiles.forEach { profile ->
        require(profile.contexts.isNotEmpty() && profile.enterTaskId in taskIds && (profile.exitTaskId == null || profile.exitTaskId in taskIds) && profile.cooldownMillis >= 0)
        profile.contexts.forEach { context ->
            require(context.id.isNotBlank() && contextIds.add(context.id))
            val contextSpec = spec(CanonicalSpecKind.CONTEXT, context.specId, context.specVersion)
            parameters(contextSpec, context.params)
            val contract = requireNotNull(contextSpec.contextContract)
            require(context.family == contract.family && context.triggerMode == contract.triggerMode && (!context.inverted || contract.supportsInversion))
            require(context.family == CanonicalContextFamily.TIME || context.schedule == null)
            if (context.specId == "autoflow.context.time") require(context.schedule != null)
            validateContextConfiguration(context)
            if (context.specId.startsWith("autoflow.config.")) require(profile.diagnostics.isNotEmpty()) { "Unreleased context configurations must explain their unavailable runtime" }
            when (val schedule = context.schedule) {
                is CanonicalSchedule.Once -> require(schedule.atEpochMillis > 0)
                is CanonicalSchedule.Daily -> require(schedule.hour in 0..23 && schedule.minute in 0..59 && schedule.second in 0..59 && schedule.days.isNotEmpty() && schedule.days.all { it in 1..7 } && schedule.zonePolicy == "systemDefault")
                is CanonicalSchedule.Interval -> require(schedule.minutes in 15..525600 && schedule.anchorEpochMillis > 0)
                null -> Unit
            }
        }
    }
    projects.forEach { project ->
        require(project.name.isNotBlank() && project.memberProfileIds.all { it in profileIds } && project.memberTaskIds.all { it in taskIds })
        unique(project.memberProfileIds); unique(project.memberTaskIds)
        parameters(spec(CanonicalSpecKind.PROJECT, project.properties.specId, project.properties.specVersion), project.properties.values)
        project.declarations.forEach { (name, declaration) ->
            require(name.isNotBlank() && declaration.scope == CanonicalDataScope.PROJECT && declaration.lifetime == CanonicalDataLifetime.PROJECT_PERSISTENT)
            data.singleOrNull { it.ownerId == project.id && it.name == name }?.let { datum ->
                require(datum.scope == declaration.scope && datum.lifetime == declaration.lifetime && datum.serialization == declaration.serialization && datum.sensitivity == declaration.sensitivity)
                require(datum.value == CanonicalValue.Unset || matchesValueSchema(datum.value, declaration.valueType))
            }
        }
    }
    unique(data.map { "${it.scope}:${it.ownerId}:${it.name}" })
    data.forEach { datum ->
        require(datum.name.isNotBlank())
        val (owners, lifetime) = when (datum.scope) {
            CanonicalDataScope.TASK -> taskIds to CanonicalDataLifetime.TASK_RUN
            CanonicalDataScope.SCENE -> sceneIds to CanonicalDataLifetime.SCENE_INSTANCE
            CanonicalDataScope.PROJECT -> projectIds to CanonicalDataLifetime.PROJECT_PERSISTENT
            CanonicalDataScope.PROFILE -> profileIds to CanonicalDataLifetime.PROFILE_PERSISTENT
            CanonicalDataScope.GLOBAL -> emptySet<String>() to CanonicalDataLifetime.GLOBAL_PERSISTENT
        }
        require(datum.lifetime == lifetime && if (datum.scope == CanonicalDataScope.GLOBAL) datum.ownerId == null else datum.ownerId in owners)
        require(datum.serialization != CanonicalSerialization.UTF8 || datum.value is CanonicalValue.StringValue || datum.value == CanonicalValue.Unset)
        value(datum.value)
    }
    scenes.forEach { scene ->
        require(scene.name.isNotBlank())
        parameters(spec(CanonicalSpecKind.SCENE, scene.properties.specId, scene.properties.specVersion), scene.properties.values)
        unique(scene.eventBindings.map { it.eventId })
        scene.eventBindings.forEach { require(it.taskId in taskIds && it.eventId.isNotBlank()) }
        fun components(items: List<CanonicalSceneComponent>) {
            items.forEach { component ->
                val componentSpec = spec(CanonicalSpecKind.COMPONENT, component.typeId, component.specVersion)
                parameters(componentSpec, component.properties)
                require(component.slots.keys.all { it in componentSpec.childSlots })
                component.modifiers.forEach { modifier -> parameters(spec(CanonicalSpecKind.MODIFIER, modifier.typeId, modifier.specVersion), modifier.properties) }
                component.slots.values.forEach(::components)
            }
        }
        components(scene.roots)
    }
    extensions.forEach { extension ->
        require(extension.packageName.matches(Regex("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)+")) && extension.signingIdentity.isNotBlank() && extension.protocolVersion > 0)
        val extensionSpec = spec(CanonicalSpecKind.EXTENSION, extension.id, extension.specVersion)
        require(extensionSpec.availability == CanonicalAvailability.CONDITIONAL && !extension.unavailableReason.isNullOrBlank())
        parameters(extensionSpec.copy(fields = extensionSpec.fields.filterNot { it.key.startsWith("result.") || it.key.startsWith("update.") }), extension.configuration)
        parameters(extensionSpec.copy(fields = extensionSpec.fields.filter { it.key.startsWith("result.") }), extension.resultContract)
        parameters(extensionSpec.copy(fields = extensionSpec.fields.filter { it.key.startsWith("update.") }), extension.updateContract)
    }
    runs.forEach { run ->
        require(run.taskId == null || run.taskId in taskIds)
        run.legacyStatus?.let { require(run.status == it.toCanonicalStatus()) }
        require(run.steps.all { !(it.success && it.skipped) && it.outcome == when { it.success -> "succeeded"; it.skipped -> "skipped"; else -> "failed" } })
    }
}

private fun matchesValueSchema(value: CanonicalValue, schema: CanonicalValueSchema): Boolean = when (schema) {
    CanonicalValueSchema.STRING -> value is CanonicalValue.StringValue
    CanonicalValueSchema.INTEGER -> value is CanonicalValue.IntegerValue
    CanonicalValueSchema.DECIMAL -> value is CanonicalValue.DecimalValue
    CanonicalValueSchema.BOOLEAN -> value is CanonicalValue.BooleanValue
    CanonicalValueSchema.NULL -> value == CanonicalValue.Null
    CanonicalValueSchema.ARRAY -> value is CanonicalValue.ArrayValue
    CanonicalValueSchema.OBJECT -> value is CanonicalValue.ObjectValue
}
