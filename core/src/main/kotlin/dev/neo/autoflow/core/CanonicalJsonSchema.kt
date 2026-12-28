@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package dev.neo.autoflow.core

import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val canonicalSchemaJson = Json { prettyPrint = true }

/** Structural wire schema; graph/domain/capability rules remain enforced by validateCanonicalV3. */
fun canonicalWorkspaceV3JsonSchema(): String {
    val definitions = linkedMapOf<String, JsonElement>()
    val references = mutableMapOf<SerialDescriptor, String>()
    fun objectOf(vararg entries: Pair<String, JsonElement>) = JsonObject(linkedMapOf(*entries))
    fun type(name: String) = objectOf("type" to JsonPrimitive(name))
    lateinit var reference: (SerialDescriptor) -> JsonElement
    fun classBody(descriptor: SerialDescriptor, discriminator: String? = null): JsonObject {
        val properties = linkedMapOf<String, JsonElement>()
        if (discriminator != null) properties["type"] = objectOf("const" to JsonPrimitive(discriminator))
        repeat(descriptor.elementsCount) { index -> properties[descriptor.getElementName(index)] = reference(descriptor.getElementDescriptor(index)) }
        return objectOf("type" to JsonPrimitive("object"), "properties" to JsonObject(properties), "required" to JsonArray(properties.keys.map(::JsonPrimitive)), "additionalProperties" to JsonPrimitive(false))
    }
    fun body(descriptor: SerialDescriptor): JsonElement = when (descriptor.kind) {
        PrimitiveKind.STRING, PrimitiveKind.CHAR -> type("string")
        PrimitiveKind.BOOLEAN -> type("boolean")
        PrimitiveKind.BYTE, PrimitiveKind.SHORT, PrimitiveKind.INT, PrimitiveKind.LONG -> type("integer")
        PrimitiveKind.FLOAT, PrimitiveKind.DOUBLE -> type("number")
        SerialKind.ENUM -> objectOf("type" to JsonPrimitive("string"), "enum" to JsonArray((0 until descriptor.elementsCount).map { JsonPrimitive(descriptor.getElementName(it)) }))
        StructureKind.LIST -> objectOf("type" to JsonPrimitive("array"), "items" to reference(descriptor.getElementDescriptor(0)))
        StructureKind.MAP -> objectOf("type" to JsonPrimitive("object"), "additionalProperties" to reference(descriptor.getElementDescriptor(1)))
        StructureKind.CLASS, StructureKind.OBJECT -> classBody(descriptor)
        PolymorphicKind.SEALED -> {
            val alternatives = descriptor.getElementDescriptor(1)
            objectOf("oneOf" to JsonArray((0 until alternatives.elementsCount).map { index ->
                classBody(alternatives.getElementDescriptor(index), alternatives.getElementName(index))
            }))
        }
        else -> error("Unsupported canonical descriptor kind")
    }
    reference = { descriptor ->
        val name = references[descriptor] ?: "d${references.size}".also { name ->
            references[descriptor] = name
            definitions[name] = JsonNull
            val schema = body(descriptor)
            definitions[name] = if (descriptor.isNullable) objectOf("anyOf" to JsonArray(listOf(type("null"), schema))) else schema
        }
        objectOf("\$ref" to JsonPrimitive("#/\$defs/$name"))
    }
    val root = reference(WorkspaceV3.serializer().descriptor) as JsonObject
    val schema = objectOf(
        "\$schema" to JsonPrimitive("https://json-schema.org/draft/2020-12/schema"),
        "\$id" to JsonPrimitive("https://autoflow.neo.dev/schema/research/workspace-v3.json"),
        "title" to JsonPrimitive("AutoFlow Workspace v3 research structural wire schema"),
        "\$comment" to JsonPrimitive("Unreleased structural contract, not native catalog freeze. All emitted fields are required; semantic graph/spec/capability validation is additional."),
        "\$ref" to root.getValue("\$ref"), "\$defs" to JsonObject(definitions),
    )
    return canonicalSchemaJson.encodeToString(JsonElement.serializer(), schema) + "\n"
}
