package dev.neo.autoflow.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val jsonExtractor = Json { ignoreUnknownKeys = true }

internal fun extractJsonPath(source: String, path: String): String {
    require(source.length <= 65_536) { "JSON 内容超过 64 KiB 上限" }
    require(path.isNotBlank() && path.length <= 512) { "JSON 路径不能为空且不能超过 512 字符" }
    val root = try {
        jsonExtractor.parseToJsonElement(source)
    } catch (_: Exception) {
        throw IllegalArgumentException("无法解析 JSON 内容")
    }
    val tokens = parseJsonPathTokens(path)
    var current: JsonElement = root
    for (token in tokens) {
        current = when (token) {
            is PathToken.Key -> {
                val obj = current as? JsonObject ?: throw IllegalArgumentException("JSON 路径不匹配：期望对象")
                obj[token.name] ?: throw IllegalArgumentException("JSON 路径不存在")
            }
            is PathToken.Index -> {
                val arr = current as? JsonArray ?: throw IllegalArgumentException("JSON 路径不匹配：期望数组")
                if (token.index !in arr.indices) throw IllegalArgumentException("JSON 数组索引越界")
                arr[token.index]
            }
        }
    }
    return when (current) {
        is JsonNull -> ""
        is JsonPrimitive -> current.content
        else -> current.toString()
    }
}

private sealed interface PathToken {
    data class Key(val name: String) : PathToken
    data class Index(val index: Int) : PathToken
}

private fun parseJsonPathTokens(path: String): List<PathToken> {
    val trimmed = path.trim().removePrefix("$").removePrefix(".")
    require(trimmed.isNotEmpty()) { "JSON 路径无效" }
    val tokens = mutableListOf<PathToken>()
    var i = 0
    while (i < trimmed.length) {
        if (trimmed[i] == '.') {
            i++
            continue
        }
        if (trimmed[i] == '[') {
            val close = trimmed.indexOf(']', i + 1)
            require(close > i + 1) { "JSON 数组索引格式无效" }
            val idx = trimmed.substring(i + 1, close).toIntOrNull()
                ?: throw IllegalArgumentException("JSON 数组索引必须为非负整数")
            require(idx >= 0) { "JSON 数组索引必须为非负整数" }
            tokens += PathToken.Index(idx)
            i = close + 1
        } else {
            val start = i
            while (i < trimmed.length && trimmed[i] != '.' && trimmed[i] != '[') i++
            val key = trimmed.substring(start, i)
            require(key.isNotEmpty()) { "JSON 路径格式无效" }
            tokens += PathToken.Key(key)
        }
        require(tokens.size <= 64) { "JSON 路径层级过多" }
    }
    require(tokens.isNotEmpty()) { "JSON 路径无效" }
    return tokens
}

internal fun applyTextTransform(
    source: String,
    operation: TextOperation,
    argument: String,
    replacement: String,
): String {
    require(source.length <= 65_536) { "输入文本超过 64 KiB 上限" }
    val result = when (operation) {
        TextOperation.TRIM -> source.trim()
        TextOperation.UPPERCASE -> source.uppercase()
        TextOperation.LOWERCASE -> source.lowercase()
        TextOperation.LENGTH -> source.length.toString()
        TextOperation.REPLACE -> {
            require(argument.isNotEmpty()) { "替换目标文本不能为空" }
            source.replace(argument, replacement)
        }
        TextOperation.SUBSTRING -> {
            val parts = argument.split(",").map { it.trim() }
            require(parts.size in 1..2) { "截取参数格式应为 起始位置 或 起始位置,结束位置" }
            val start = parts[0].toIntOrNull() ?: throw IllegalArgumentException("截取起始位置必须为整数")
            val end = if (parts.size == 2) {
                parts[1].toIntOrNull() ?: throw IllegalArgumentException("截取结束位置必须为整数")
            } else source.length
            val safeStart = start.coerceIn(0, source.length)
            val safeEnd = end.coerceIn(safeStart, source.length)
            source.substring(safeStart, safeEnd)
        }
        TextOperation.SPLIT_PICK -> {
            require(argument.isNotEmpty()) { "分隔符不能为空" }
            val index = replacement.trim().toIntOrNull()
                ?: throw IllegalArgumentException("分割序号必须为从 1 开始的整数")
            require(index >= 1) { "分割序号必须大于等于 1" }
            val items = source.split(argument)
            if (index > items.size) throw IllegalArgumentException("分割结果不足第 $index 项")
            items[index - 1]
        }
    }
    require(result.length <= 65_536) { "转换后的文本超过 64 KiB 上限" }
    return result
}

private val clockTimeRegex = Regex("^([01][0-9]|2[0-3]):([0-5][0-9])(?::([0-5][0-9]))?$")
private val safeFileNameRegex = Regex("^[\\p{L}\\p{N}._\\- ]{1,120}$")

fun validClockTime(value: String): Boolean = clockTimeRegex.matches(value)

fun parseClockTimeParts(value: String): Triple<Int, Int, Int>? {
    val match = clockTimeRegex.matchEntire(value) ?: return null
    val hour = match.groupValues[1].toInt()
    val minute = match.groupValues[2].toInt()
    val second = match.groupValues[3].takeIf { it.isNotEmpty() }?.toInt() ?: 0
    return Triple(hour, minute, second)
}

fun formatClockTime(hour: Int, minute: Int, second: Int = 0): String =
    if (second == 0) "%02d:%02d".format(hour, minute) else "%02d:%02d:%02d".format(hour, minute, second)

fun isWithinTimeWindow(nowHour: Int, nowMinute: Int, start: String, end: String, nowSecond: Int = 0): Boolean {
    val startMatch = clockTimeRegex.matchEntire(start) ?: return false
    val endMatch = clockTimeRegex.matchEntire(end) ?: return false
    val nowSeconds = nowHour * 3600 + nowMinute * 60 + nowSecond.coerceIn(0, 59)
    val startSecPart = startMatch.groupValues[3].takeIf { it.isNotEmpty() }?.toInt() ?: 0
    val endHasSec = endMatch.groupValues[3].isNotEmpty()
    val endSecPart = if (endHasSec) endMatch.groupValues[3].toInt() else 59
    val startSeconds = startMatch.groupValues[1].toInt() * 3600 + startMatch.groupValues[2].toInt() * 60 + startSecPart
    val endSeconds = endMatch.groupValues[1].toInt() * 3600 + endMatch.groupValues[2].toInt() * 60 + endSecPart
    return if (startSeconds <= endSeconds) {
        nowSeconds in startSeconds..endSeconds
    } else {
        nowSeconds >= startSeconds || nowSeconds <= endSeconds
    }
}

fun validSafeFileName(name: String): Boolean {
    val trimmed = name.trim()
    return trimmed.isNotEmpty() &&
        trimmed != "." &&
        trimmed != ".." &&
        !trimmed.contains("..") &&
        safeFileNameRegex.matches(trimmed)
}

internal fun evaluateBranchCondition(
    operator: BranchOperator,
    variableName: String,
    locals: Map<String, String>,
    globals: Map<String, String>,
    rightTemplate: String,
    render: (String) -> String,
): Boolean {
    val definedValue = locals[variableName] ?: globals[variableName]
    return when (operator) {
        BranchOperator.IS_SET -> !definedValue.isNullOrEmpty()
        BranchOperator.IS_NOT_SET -> definedValue.isNullOrEmpty()
        BranchOperator.EQUALS -> {
            val left = definedValue ?: throw IllegalArgumentException("变量 $variableName 尚未定义")
            left == render(rightTemplate)
        }
        BranchOperator.NOT_EQUALS -> {
            val left = definedValue ?: throw IllegalArgumentException("变量 $variableName 尚未定义")
            left != render(rightTemplate)
        }
        BranchOperator.CONTAINS -> {
            val left = definedValue ?: throw IllegalArgumentException("变量 $variableName 尚未定义")
            left.contains(render(rightTemplate))
        }
        BranchOperator.NOT_CONTAINS -> {
            val left = definedValue ?: throw IllegalArgumentException("变量 $variableName 尚未定义")
            !left.contains(render(rightTemplate))
        }
        BranchOperator.REGEX_MATCH -> {
            val left = definedValue ?: throw IllegalArgumentException("变量 $variableName 尚未定义")
            val pattern = render(rightTemplate)
            require(pattern.length <= 256) { "正则表达式不能超过 256 字符" }
            require(left.length <= 65_536) { "正则匹配输入不能超过 64 KiB" }
            val regex = try { Regex(pattern) } catch (_: Exception) { throw IllegalArgumentException("正则表达式语法无效") }
            regex.containsMatchIn(left)
        }
        BranchOperator.LESS_THAN, BranchOperator.GREATER_THAN -> {
            val leftRaw = definedValue ?: throw IllegalArgumentException("变量 $variableName 尚未定义")
            val rightRaw = render(rightTemplate)
            val leftNum = leftRaw.trim().toDoubleOrNull()
                ?: throw IllegalArgumentException("数值比较左侧不是有效数字")
            val rightNum = rightRaw.trim().toDoubleOrNull()
                ?: throw IllegalArgumentException("数值比较右侧不是有效数字")
            require(leftNum.isFinite() && rightNum.isFinite()) { "数值比较不支持无穷大或 NaN" }
            if (operator == BranchOperator.LESS_THAN) leftNum < rightNum else leftNum > rightNum
        }
    }
}

internal fun applyRegexExtract(source: String, pattern: String, groupIndex: Int): String {
    require(source.length <= 65_536) { "输入文本超过 64 KiB 上限" }
    require(pattern.isNotEmpty() && pattern.length <= 256) { "正则表达式须为 1–256 字符" }
    require(groupIndex in 0..9) { "捕获组序号须为 0–9" }
    val regex = try {
        Regex(pattern)
    } catch (_: Exception) {
        throw IllegalArgumentException("正则表达式语法无效")
    }
    val match = regex.find(source) ?: throw IllegalArgumentException("未找到正则匹配内容")
    if (groupIndex >= match.groupValues.size) {
        throw IllegalArgumentException("正则匹配不包含捕获组 $groupIndex")
    }
    return match.groupValues[groupIndex]
}

internal fun applyArrayOperation(
    currentRaw: String?,
    operation: ArrayOperation,
    value: String,
    indexRaw: String,
    delimiter: String,
): Pair<String?, String?> {
    val list = decodeArrayItems(currentRaw).toMutableList()
    return when (operation) {
        ArrayOperation.PUSH -> {
            require(list.size < 500) { "数组元素已达 500 个上限" }
            list.add(value)
            val encoded = encodeArrayItems(list)
            encoded to list.size.toString()
        }
        ArrayOperation.POP -> {
            if (list.isEmpty()) throw IllegalArgumentException("数组为空，无法弹出元素")
            val removed = list.removeAt(list.lastIndex)
            val encoded = encodeArrayItems(list)
            encoded to removed
        }
        ArrayOperation.GET -> {
            val idx = indexRaw.trim().toIntOrNull()
                ?: throw IllegalArgumentException("数组序号必须为从 1 开始的整数")
            require(idx in 1..list.size) { "数组序号 $idx 越界（当前长度 ${list.size}）" }
            null to list[idx - 1]
        }
        ArrayOperation.LENGTH -> null to list.size.toString()
        ArrayOperation.JOIN -> {
            val joined = list.joinToString(delimiter)
            require(joined.length <= 65_536) { "拼接结果超过 64 KiB 上限" }
            null to joined
        }
        ArrayOperation.CONTAINS -> null to (value in list).toString()
        ArrayOperation.SORT -> {
            list.sort()
            val encoded = encodeArrayItems(list)
            encoded to list.size.toString()
        }
        ArrayOperation.CLEAR -> encodeArrayItems(emptyList()) to "0"
    }
}

private fun decodeArrayItems(raw: String?): List<String> {
    if (raw.isNullOrEmpty()) return emptyList()
    require(raw.length <= 65_536) { "数组内容超过 64 KiB 上限" }
    val trimmed = raw.trim()
    if (trimmed.startsWith("[")) {
        val parsed = runCatching { jsonExtractor.parseToJsonElement(trimmed) as? JsonArray }.getOrNull()
        if (parsed != null) {
            return parsed.map { element ->
                when (element) {
                    is JsonNull -> ""
                    is JsonPrimitive -> element.content
                    else -> element.toString()
                }
            }
        }
    }
    return raw.lineSequence().filter { it.isNotEmpty() }.toList()
}

private fun encodeArrayItems(items: List<String>): String {
    val encoded = JsonArray(items.map { JsonPrimitive(it) }).toString()
    require(encoded.length <= 65_536) { "数组编码结果超过 64 KiB 上限" }
    return encoded
}
