package com.paregi.animetv.desktop

internal class JsonParseException(message: String) : IllegalArgumentException(message)

internal sealed interface JsonValue

internal data object JsonNull : JsonValue

internal data class JsonBoolean(val value: Boolean) : JsonValue

internal data class JsonNumber(val raw: String) : JsonValue {
    fun toIntOrNull(): Int? {
        raw.toIntOrNull()?.let { return it }
        if (raw.length > MAX_DOUBLE_FALLBACK_LENGTH) return null
        val value = raw.toDoubleOrNull()?.takeIf { it.isFinite() && it % 1.0 == 0.0 } ?: return null
        return if (value >= Int.MIN_VALUE.toDouble() && value <= Int.MAX_VALUE.toDouble()) {
            value.toInt()
        } else {
            null
        }
    }

    fun toLongOrNull(): Long? {
        raw.toLongOrNull()?.let { return it }
        if (raw.length > MAX_DOUBLE_FALLBACK_LENGTH) return null
        val value = raw.toDoubleOrNull()?.takeIf { it.isFinite() && it % 1.0 == 0.0 } ?: return null
        // Bound with Double first so huge exponents cannot allocate a giant BigDecimal.
        return if (value >= -9223372036854775808.0 && value < 9223372036854775808.0) {
            runCatching { java.math.BigDecimal(raw).longValueExact() }.getOrNull()
        } else {
            null
        }
    }

    fun toDoubleOrNull(): Double? = raw.toDoubleOrNull()?.takeIf { it.isFinite() }

    private companion object {
        const val MAX_DOUBLE_FALLBACK_LENGTH = 64
    }
}

internal data class JsonString(val value: String) : JsonValue

internal class JsonArray(val elements: List<JsonValue>) : JsonValue {
    val size: Int get() = elements.size

    operator fun get(index: Int): JsonValue = elements[index]

    fun optObject(index: Int): JsonObject? = elements.getOrNull(index) as? JsonObject

    fun optString(index: Int): String? = (elements.getOrNull(index) as? JsonString)?.value

    fun toNonBlankStringList(): List<String> = elements.mapNotNull { value ->
        (value as? JsonString)?.value?.trim()?.takeIf {
            it.isNotEmpty() && !it.equals("null", ignoreCase = true)
        }
    }
}

internal class JsonObject(val fields: Map<String, JsonValue>) : JsonValue {
    fun containsKey(key: String): Boolean = fields.containsKey(key)

    fun optObject(key: String): JsonObject? = fields[key] as? JsonObject

    fun optArray(key: String): JsonArray? = fields[key] as? JsonArray

    fun optString(key: String): String? = (fields[key] as? JsonString)?.value

    fun optNonBlank(key: String): String? = optString(key)?.trim()?.takeIf {
        it.isNotEmpty() && !it.equals("null", ignoreCase = true)
    }

    fun optInt(key: String): Int? = (fields[key] as? JsonNumber)?.toIntOrNull()

    fun optLong(key: String): Long? = (fields[key] as? JsonNumber)?.toLongOrNull()

    fun optBoolean(key: String, default: Boolean = false): Boolean =
        (fields[key] as? JsonBoolean)?.value ?: default
}

internal object DesktopAniListJson {
    private const val MAX_DEPTH = 128
    private const val HEX_DIGITS = "0123456789abcdef"

    fun parse(input: String): JsonValue {
        val parser = Parser(input)
        val value = parser.parseValue(depth = 0)
        parser.skipWhitespace()
        if (!parser.isAtEnd()) {
            throw parser.error("Unexpected trailing character")
        }
        return value
    }

    fun parseObject(input: String): JsonObject {
        val value = parse(input)
        return value as? JsonObject ?: throw JsonParseException("Expected JSON object at root")
    }

    fun encodeString(value: String): String {
        val sb = StringBuilder(value.length + 2)
        appendEncodedString(sb, value)
        return sb.toString()
    }

    fun encodeValue(value: Any?): String {
        val sb = StringBuilder()
        appendValue(sb, value)
        return sb.toString()
    }

    fun encodeGraphQlRequest(query: String, variables: Map<String, Any?>? = null): String {
        val sb = StringBuilder(query.length + 64)
        sb.append("{\"query\":")
        appendEncodedString(sb, query)
        if (!variables.isNullOrEmpty()) {
            sb.append(",\"variables\":")
            appendMap(sb, variables)
        }
        sb.append('}')
        return sb.toString()
    }

    private fun appendValue(sb: StringBuilder, value: Any?) {
        when (value) {
            null, JsonNull -> sb.append("null")
            is Boolean -> sb.append(if (value) "true" else "false")
            is JsonBoolean -> sb.append(if (value.value) "true" else "false")
            is JsonNumber -> sb.append(value.raw)
            is Number -> {
                if (value is Double && !value.isFinite()) {
                    throw IllegalArgumentException("Non-finite Double cannot be encoded as JSON")
                }
                if (value is Float && !value.isFinite()) {
                    throw IllegalArgumentException("Non-finite Float cannot be encoded as JSON")
                }
                sb.append(value.toString())
            }
            is String -> appendEncodedString(sb, value)
            is JsonString -> appendEncodedString(sb, value.value)
            is JsonObject -> appendMap(sb, value.fields)
            is JsonArray -> appendIterable(sb, value.elements)
            is Map<*, *> -> appendMap(sb, value)
            is Iterable<*> -> appendIterable(sb, value)
            else -> throw IllegalArgumentException("Unsupported JSON value type: ${value::class.qualifiedName}")
        }
    }

    private fun appendMap(sb: StringBuilder, map: Map<*, *>) {
        sb.append('{')
        var first = true
        for ((rawKey, value) in map) {
            val key = rawKey as? String
                ?: throw IllegalArgumentException("JSON object keys must be strings")
            if (!first) sb.append(',')
            first = false
            appendEncodedString(sb, key)
            sb.append(':')
            appendValue(sb, value)
        }
        sb.append('}')
    }

    private fun appendIterable(sb: StringBuilder, items: Iterable<*>) {
        sb.append('[')
        var first = true
        for (item in items) {
            if (!first) sb.append(',')
            first = false
            appendValue(sb, item)
        }
        sb.append(']')
    }

    private fun appendEncodedString(sb: StringBuilder, value: String) {
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    val code = ch.code
                    sb.append("\\u00")
                    sb.append(HEX_DIGITS[(code ushr 4) and 0xF])
                    sb.append(HEX_DIGITS[code and 0xF])
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
    }

    private class Parser(private val src: String) {
        private var pos = 0

        fun isAtEnd(): Boolean = pos >= src.length

        fun skipWhitespace() {
            while (pos < src.length) {
                when (src[pos]) {
                    ' ', '\t', '\n', '\r' -> pos++
                    else -> return
                }
            }
        }

        fun parseValue(depth: Int): JsonValue {
            if (depth > MAX_DEPTH) throw error("Maximum JSON nesting depth ($MAX_DEPTH) exceeded")
            skipWhitespace()
            if (isAtEnd()) throw error("Unexpected end of JSON input")
            return when (src[pos]) {
                '{' -> parseObject(depth + 1)
                '[' -> parseArray(depth + 1)
                '"' -> JsonString(parseString())
                't' -> parseLiteral("true", JsonBoolean(true))
                'f' -> parseLiteral("false", JsonBoolean(false))
                'n' -> parseLiteral("null", JsonNull)
                '-', in '0'..'9' -> parseNumber()
                else -> throw error("Unexpected character '${src[pos]}'")
            }
        }

        private fun parseObject(depth: Int): JsonObject {
            pos++ // '{'
            skipWhitespace()
            val fields = LinkedHashMap<String, JsonValue>()
            if (peek('}')) {
                pos++
                return JsonObject(fields)
            }
            while (true) {
                skipWhitespace()
                if (!peek('"')) throw error("Expected string key in object")
                val key = parseString()
                skipWhitespace()
                expect(':')
                val value = parseValue(depth)
                fields[key] = value
                skipWhitespace()
                when {
                    peek(',') -> pos++
                    peek('}') -> {
                        pos++
                        return JsonObject(fields)
                    }
                    else -> throw error("Expected ',' or '}' in object")
                }
            }
        }

        private fun parseArray(depth: Int): JsonArray {
            pos++ // '['
            skipWhitespace()
            val elements = ArrayList<JsonValue>()
            if (peek(']')) {
                pos++
                return JsonArray(elements)
            }
            while (true) {
                elements.add(parseValue(depth))
                skipWhitespace()
                when {
                    peek(',') -> pos++
                    peek(']') -> {
                        pos++
                        return JsonArray(elements)
                    }
                    else -> throw error("Expected ',' or ']' in array")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when {
                    ch == '"' -> return sb.toString()
                    ch == '\\' -> {
                        if (isAtEnd()) throw error("Unterminated escape sequence")
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                val first = parseHexUnit()
                                if (Character.isHighSurrogate(first) &&
                                    pos + 6 <= src.length &&
                                    src[pos] == '\\' &&
                                    src[pos + 1] == 'u'
                                ) {
                                    val saved = pos
                                    pos += 2
                                    val second = parseHexUnit()
                                    if (Character.isLowSurrogate(second)) {
                                        sb.append(first)
                                        sb.append(second)
                                    } else {
                                        pos = saved
                                        sb.append(first)
                                    }
                                } else {
                                    sb.append(first)
                                }
                            }
                            else -> throw error("Invalid escape sequence '\\$esc'")
                        }
                    }
                    ch.code < 0x20 -> throw error("Unescaped control character in string")
                    else -> sb.append(ch)
                }
            }
            throw error("Unterminated JSON string")
        }

        private fun parseHexUnit(): Char {
            if (pos + 4 > src.length) throw error("Incomplete unicode escape sequence")
            var code = 0
            repeat(4) {
                val digit = hexValue(src[pos++])
                if (digit < 0) throw error("Invalid hex digit in unicode escape")
                code = (code shl 4) or digit
            }
            return code.toChar()
        }

        private fun parseNumber(): JsonNumber {
            val start = pos
            if (peek('-')) pos++
            if (isAtEnd()) throw error("Invalid number")
            when (val first = src[pos]) {
                '0' -> {
                    pos++
                    if (pos < src.length && src[pos] in '0'..'9') {
                        throw error("Leading zeros are not allowed in JSON numbers")
                    }
                }
                in '1'..'9' -> {
                    pos++
                    while (pos < src.length && src[pos] in '0'..'9') pos++
                }
                else -> throw error("Invalid number character '$first'")
            }
            if (peek('.')) {
                pos++
                val fracStart = pos
                while (pos < src.length && src[pos] in '0'..'9') pos++
                if (pos == fracStart) throw error("Expected digit after decimal point")
            }
            if (peek('e') || peek('E')) {
                pos++
                if (peek('+') || peek('-')) pos++
                val expStart = pos
                while (pos < src.length && src[pos] in '0'..'9') pos++
                if (pos == expStart) throw error("Expected digit in number exponent")
            }
            return JsonNumber(src.substring(start, pos))
        }

        private fun parseLiteral(literal: String, value: JsonValue): JsonValue {
            if (!src.startsWith(literal, startIndex = pos)) {
                throw error("Invalid literal token")
            }
            pos += literal.length
            return value
        }

        private fun peek(expected: Char): Boolean = pos < src.length && src[pos] == expected

        private fun expect(expected: Char) {
            if (pos >= src.length || src[pos] != expected) {
                throw error("Expected '$expected'")
            }
            pos++
        }

        private fun hexValue(ch: Char): Int = when (ch) {
            in '0'..'9' -> ch - '0'
            in 'a'..'f' -> ch - 'a' + 10
            in 'A'..'F' -> ch - 'A' + 10
            else -> -1
        }

        fun error(message: String): JsonParseException = JsonParseException("$message at index $pos")
    }
}
