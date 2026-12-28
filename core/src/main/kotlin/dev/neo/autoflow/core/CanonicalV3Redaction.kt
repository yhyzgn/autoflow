package dev.neo.autoflow.core

internal class CanonicalV3Redactor(private val graph: WorkspaceV3, private val paths: MutableList<String>, private val redact: Boolean) {
    private val specs = graph.specs.associateBy { Triple(it.kind, it.id, it.specVersion) }
    private fun fields(kind: CanonicalSpecKind, id: String, version: Int) = specs[Triple(kind, id, version)]?.fields.orEmpty()
    private fun key(value: String) = value.replace("~", "~0").replace("/", "~1")
    private inline fun <T> List<T>.visit(transform: (Int, T) -> T): List<T> = if (redact) mapIndexed(transform) else {
        forEachIndexed { index, item -> transform(index, item) }; this
    }

    private fun value(value: CanonicalValue, sensitivity: CanonicalSensitivity, path: String, constraints: CanonicalFieldConstraints? = null): CanonicalValue {
        if (sensitivity == CanonicalSensitivity.SECRET && value != CanonicalValue.Unset) {
            paths += path
            return if (redact) CanonicalValue.Redacted else value
        }
        return when (value) {
            is CanonicalValue.StructuredValue -> {
                val changed = values(value.fields, fields(CanonicalSpecKind.DATA, value.schemaId, value.schemaVersion), "$path/fields")
                if (redact) value.copy(fields = changed) else value
            }
            is CanonicalValue.BundleSelectionValue -> {
                val changed = values(value.fields, emptyList(), "$path/fields")
                if (redact) value.copy(fields = changed) else value
            }
            is CanonicalValue.ArrayValue -> {
                val element = (constraints as? CanonicalFieldConstraints.Array)?.element
                val changed = value.values.visit { index, child -> value(child, element?.sensitivity ?: sensitivity, "$path/values/$index", element?.constraints) }
                if (redact) value.copy(values = changed) else value
            }
            is CanonicalValue.ObjectValue -> {
                value.values.forEach { (name, child) -> if (!redact) value(child, sensitivity, "$path/values/${key(name)}") }
                if (redact) value.copy(values = value.values.mapValues { (name, child) -> value(child, sensitivity, "$path/values/${key(name)}") }) else value
            }
            else -> value
        }
    }

    private fun values(entries: Map<String, CanonicalValueEntry>, fields: List<CanonicalFieldSpec>, path: String): Map<String, CanonicalValueEntry> {
        fun entry(name: String, entry: CanonicalValueEntry): CanonicalValueEntry {
            val changed = value(entry.value, entry.sensitivity, "$path/${key(name)}/value", fields.firstOrNull { it.key == name }?.constraints)
            return if (redact) entry.copy(value = changed) else entry
        }
        return if (redact) entries.mapValues { (name, item) -> entry(name, item) } else {
            entries.forEach { (name, item) -> entry(name, item) }; entries
        }
    }

    private fun node(node: CanonicalActionNode, path: String): CanonicalActionNode {
        val params = values(node.params, fields(CanonicalSpecKind.ACTION, node.typeId, node.specVersion), "$path/params")
        val children = if (redact) node.children.mapValues { (slot, children) -> children.visit { index, child -> node(child, "$path/children/${key(slot)}/$index") } } else {
            node.children.forEach { (slot, children) -> children.visit { index, child -> node(child, "$path/children/${key(slot)}/$index") } }; node.children
        }
        return if (redact) node.copy(params = params, children = children) else node
    }

    private fun component(component: CanonicalSceneComponent, path: String): CanonicalSceneComponent {
        val properties = values(component.properties, fields(CanonicalSpecKind.COMPONENT, component.typeId, component.specVersion), "$path/properties")
        val modifiers = component.modifiers.visit { index, modifier ->
            val changed = values(modifier.properties, fields(CanonicalSpecKind.MODIFIER, modifier.typeId, modifier.specVersion), "$path/modifiers/$index/properties")
            if (redact) modifier.copy(properties = changed) else modifier
        }
        val slots = if (redact) component.slots.mapValues { (slot, children) -> children.visit { index, child -> component(child, "$path/slots/${key(slot)}/$index") } } else {
            component.slots.forEach { (slot, children) -> children.visit { index, child -> component(child, "$path/slots/${key(slot)}/$index") } }; component.slots
        }
        return if (redact) component.copy(properties = properties, modifiers = modifiers, slots = slots) else component
    }

    fun apply(): WorkspaceV3 {
        val specs = graph.specs.visit { index, spec ->
            val changed = spec.fields.visit { fieldIndex, field ->
                val changed = value(field.default, field.sensitivity, "/specs/$index/fields/$fieldIndex/default", field.constraints)
                if (redact) field.copy(default = changed) else field
            }
            if (redact) spec.copy(fields = changed) else spec
        }
        val projects = graph.projects.visit { index, project ->
            val changed = values(project.properties.values, fields(CanonicalSpecKind.PROJECT, project.properties.specId, project.properties.specVersion), "/projects/$index/properties/values")
            if (redact) project.copy(properties = project.properties.copy(values = changed)) else project
        }
        val profiles = graph.profiles.visit { index, profile ->
            val changed = profile.contexts.visit { contextIndex, context ->
                val changed = values(context.params, fields(CanonicalSpecKind.CONTEXT, context.specId, context.specVersion), "/profiles/$index/contexts/$contextIndex/params")
                if (redact) context.copy(params = changed) else context
            }
            if (redact) profile.copy(contexts = changed) else profile
        }
        val tasks = graph.tasks.visit { index, task ->
            val changed = task.nodes.visit { nodeIndex, item -> node(item, "/tasks/$index/nodes/$nodeIndex") }
            if (redact) task.copy(nodes = changed) else task
        }
        val data = graph.data.visit { index, datum ->
            val changed = value(datum.value, datum.sensitivity, "/data/$index/value")
            if (redact) datum.copy(value = changed) else datum
        }
        val scenes = graph.scenes.visit { index, scene ->
            val properties = values(scene.properties.values, fields(CanonicalSpecKind.SCENE, scene.properties.specId, scene.properties.specVersion), "/scenes/$index/properties/values")
            val roots = scene.roots.visit { rootIndex, root -> component(root, "/scenes/$index/roots/$rootIndex") }
            if (redact) scene.copy(properties = scene.properties.copy(values = properties), roots = roots) else scene
        }
        val extensions = graph.extensions.visit { index, extension ->
            val fields = fields(CanonicalSpecKind.EXTENSION, extension.id, extension.specVersion)
            val configuration = values(extension.configuration, fields, "/extensions/$index/configuration")
            val result = values(extension.resultContract, fields, "/extensions/$index/resultContract")
            val update = values(extension.updateContract, fields, "/extensions/$index/updateContract")
            if (redact) extension.copy(configuration = configuration, resultContract = result, updateContract = update) else extension
        }
        return if (redact) graph.copy(specs = specs, projects = projects, profiles = profiles, tasks = tasks, data = data, scenes = scenes, extensions = extensions) else graph
    }
}
