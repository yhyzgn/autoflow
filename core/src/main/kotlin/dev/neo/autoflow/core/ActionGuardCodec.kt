package dev.neo.autoflow.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull

// Independent of a caller's permissive Json settings: guard wire contracts are strict.
private val guardJson = Json

@Serializable
private data class GuardWireV1(
    val version: Int,
    val operator: ActionGuardOperator,
    val left: String,
    val right: String,
)

@Serializable
private data class GuardWireV2(
    val version: Int,
    val predicates: List<ActionGuardPredicate>,
    val connectors: List<ActionGuardConnector>,
)

object ActionGuardSerializer : KSerializer<ActionGuard> {
    override val descriptor: SerialDescriptor = GuardWireV2.serializer().descriptor

    override fun deserialize(decoder: Decoder): ActionGuard {
        val input = decoder as? JsonDecoder ?: throw SerializationException("动作条件只支持 JSON 格式")
        try {
            val source = input.decodeJsonElement() as? JsonObject
                ?: throw SerializationException("动作条件格式不受支持")
            val version = source["version"] as? JsonPrimitive
            val guard = when (version?.takeUnless { it.isString }?.intOrNull) {
                1 -> guardJson.decodeFromJsonElement<GuardWireV1>(source).let {
                    when (it.operator) {
                        ActionGuardOperator.EQUALS, ActionGuardOperator.NOT_EQUALS,
                        ActionGuardOperator.MATCHES, ActionGuardOperator.NOT_MATCHES -> Unit
                        else -> throw SerializationException("动作条件版本不支持此运算符")
                    }
                    ActionGuard(predicates = listOf(ActionGuardPredicate(it.operator, it.left, it.right)), connectors = emptyList())
                }
                2 -> guardJson.decodeFromJsonElement<GuardWireV2>(source).let {
                    ActionGuard(predicates = it.predicates, connectors = it.connectors)
                }
                else -> throw SerializationException("动作条件版本不受支持")
            }
            guard.structureValidationError()?.let { throw SerializationException(it) }
            return guard
        } catch (_: SerializationException) {
            // Decoder errors may contain user operands or unknown field values.
            throw SerializationException("动作条件格式或版本不受支持")
        }
    }

    override fun serialize(encoder: Encoder, value: ActionGuard) {
        value.structureValidationError()?.let { throw SerializationException(it) }
        encoder.encodeSerializableValue(GuardWireV2.serializer(), GuardWireV2(2, value.predicates, value.connectors))
    }
}
