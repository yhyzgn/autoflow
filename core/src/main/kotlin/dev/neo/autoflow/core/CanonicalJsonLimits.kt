package dev.neo.autoflow.core

import java.util.ArrayDeque
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

private const val MAX_JSON_DEPTH = 64
private const val MAX_JSON_ENTRIES = 500
private const val MAX_JSON_STRING_CHARS = 393_216

/** Checks raw keys before kotlinx.serialization can collapse duplicate object members. */
fun requireCanonicalJsonStructure(source: String, maximumBytes: Int = 1_048_576) {
    require(source.length <= maximumBytes && source.toByteArray(Charsets.UTF_8).size <= maximumBytes) { "Canonical JSON exceeds the safe size limit" }
    val frames = ArrayDeque<JsonFrame>()
    var stringStart = -1
    var escaped = false
    source.forEachIndexed { index, character ->
        if (stringStart >= 0) {
            require(index - stringStart <= MAX_JSON_STRING_CHARS) { "Canonical JSON string exceeds the safe limit" }
            when {
                escaped -> escaped = false
                character == '\\' -> escaped = true
                character == '"' -> {
                    var next = index + 1
                    while (next < source.length && source[next].isWhitespace()) next++
                    if (next < source.length && source[next] == ':') {
                        val frame = frames.peekLast()
                        require(frame != null && frame.open == '{') { "Invalid JSON object member" }
                        val key = try { Json.decodeFromString<String>(source.substring(stringStart, index + 1)) } catch (_: Exception) {
                            throw IllegalArgumentException("Invalid JSON object key")
                        }
                        require(frame.keys.add(key)) { "Duplicate JSON object key" }
                    }
                    stringStart = -1
                }
            }
        } else when (character) {
            '"' -> stringStart = index
            '{', '[' -> {
                require(frames.size < MAX_JSON_DEPTH) { "Canonical JSON nesting exceeds the safe limit" }
                frames.addLast(JsonFrame(character))
            }
            ',' -> {
                val frame = frames.peekLast() ?: throw IllegalArgumentException("Invalid JSON structure")
                require(++frame.commas < MAX_JSON_ENTRIES) { "Canonical JSON container exceeds the safe limit" }
            }
            '}', ']' -> {
                val frame = frames.pollLast() ?: throw IllegalArgumentException("Invalid JSON structure")
                require(frame.open == if (character == '}') '{' else '[') { "Invalid JSON structure" }
            }
        }
    }
    require(stringStart < 0 && frames.isEmpty()) { "Invalid JSON structure" }
}

internal fun requireCanonicalJsonShape(actual: JsonElement, expected: JsonElement) {
    val same = when (expected) {
        is JsonObject -> actual is JsonObject && actual.keys == expected.keys && expected.all { (key, value) ->
            requireCanonicalJsonShape(actual.getValue(key), value)
            true
        }
        is JsonArray -> actual is JsonArray && actual.size == expected.size && expected.indices.all { index ->
            requireCanonicalJsonShape(actual[index], expected[index])
            true
        }
        JsonNull -> actual == JsonNull
        is JsonPrimitive -> actual is JsonPrimitive && actual != JsonNull && actual.isString == expected.isString &&
            (actual.booleanOrNull != null) == (expected.booleanOrNull != null)
    }
    require(same) { "Canonical JSON requires explicit field presence" }
}

private data class JsonFrame(val open: Char, var commas: Int = 0, val keys: MutableSet<String> = mutableSetOf())
