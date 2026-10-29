package com.example.andromacs.core.emacs

/** Hand-written JSON encoder/parser for the bridge protocol (T-041). */
object JsonCodec {

    fun encode(value: JsonValue): String = buildString {
        write(value, this)
    }

    fun parse(text: String): JsonValue = JsonParser(text).parse()

    private fun write(value: JsonValue, out: StringBuilder) {
        when (value) {
            is JsonValue.Obj -> {
                out.append('{')
                var first = true
                for ((key, child) in value.fields) {
                    if (!first) out.append(',')
                    first = false
                    writeString(key, out)
                    out.append(':')
                    write(child, out)
                }
                out.append('}')
            }

            is JsonValue.Arr -> {
                out.append('[')
                value.items.forEachIndexed { index, child ->
                    if (index > 0) out.append(',')
                    write(child, out)
                }
                out.append(']')
            }

            is JsonValue.Str -> writeString(value.value, out)
            is JsonValue.Num -> out.append(value.value)
            is JsonValue.Bool -> out.append(if (value.value) "true" else "false")
            JsonValue.Null -> out.append("null")
        }
    }

    private fun writeString(value: String, out: StringBuilder) {
        out.append('"')
        for (char in value) {
            when (char) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> {
                    if (char < ' ') {
                        out.append("\\u")
                        out.append(char.code.toString(16).padStart(4, '0'))
                    } else {
                        out.append(char)
                    }
                }
            }
        }
        out.append('"')
    }

    private class JsonParser(private val text: String) {
        private var index = 0

        fun parse(): JsonValue {
            skipWhitespace()
            val value = parseValue()
            skipWhitespace()
            if (index != text.length) fail("Trailing characters at $index")
            return value
        }

        private fun parseValue(): JsonValue {
            if (index >= text.length) fail("Unexpected end of input")
            return when (val char = text[index]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> JsonValue.Str(parseString())
                't' -> {
                    expect("true")
                    JsonValue.Bool(true)
                }

                'f' -> {
                    expect("false")
                    JsonValue.Bool(false)
                }

                'n' -> {
                    expect("null")
                    JsonValue.Null
                }

                '-', in '0'..'9' -> parseNumber()
                else -> fail("Unexpected character '$char' at $index")
            }
        }

        private fun parseObject(): JsonValue.Obj {
            index++ // {
            skipWhitespace()
            val fields = linkedMapOf<String, JsonValue>()
            if (peek('}')) {
                index++
                return JsonValue.Obj(fields)
            }
            while (true) {
                skipWhitespace()
                if (!peek('"')) fail("Object key must be a string at $index")
                val key = parseString()
                skipWhitespace()
                if (!peek(':')) fail("Expected ':' at $index")
                index++
                skipWhitespace()
                fields[key] = parseValue()
                skipWhitespace()
                when {
                    peek(',') -> index++
                    peek('}') -> {
                        index++
                        return JsonValue.Obj(fields)
                    }

                    else -> fail("Expected ',' or '}' at $index")
                }
            }
        }

        private fun parseArray(): JsonValue.Arr {
            index++ // [
            skipWhitespace()
            val items = mutableListOf<JsonValue>()
            if (peek(']')) {
                index++
                return JsonValue.Arr(items)
            }
            while (true) {
                skipWhitespace()
                items += parseValue()
                skipWhitespace()
                when {
                    peek(',') -> index++
                    peek(']') -> {
                        index++
                        return JsonValue.Arr(items)
                    }

                    else -> fail("Expected ',' or ']' at $index")
                }
            }
        }

        private fun parseString(): String {
            if (!peek('"')) fail("Expected string at $index")
            index++
            val result = StringBuilder()
            while (index < text.length) {
                val char = text[index++]
                when {
                    char == '"' -> return result.toString()
                    char == '\\' -> {
                        if (index >= text.length) fail("Unterminated escape")
                        when (val escaped = text[index++]) {
                            '"' -> result.append('"')
                            '\\' -> result.append('\\')
                            '/' -> result.append('/')
                            'b' -> result.append('\b')
                            'f' -> result.append('\u000C')
                            'n' -> result.append('\n')
                            'r' -> result.append('\r')
                            't' -> result.append('\t')
                            'u' -> result.append(parseUnicodeEscape())
                            else -> fail("Invalid escape '\\$escaped'")
                        }
                    }

                    else -> result.append(char)
                }
            }
            fail("Unterminated string")
        }

        private fun parseUnicodeEscape(): Char {
            if (index + 4 > text.length) fail("Incomplete unicode escape")
            val hex = text.substring(index, index + 4)
            index += 4
            return hex.toIntOrNull(16)?.toChar() ?: fail("Invalid unicode escape $hex")
        }

        private fun parseNumber(): JsonValue.Num {
            val start = index
            if (peek('-')) index++
            if (index >= text.length || text[index] !in '0'..'9') {
                fail("Invalid number at $start")
            }
            while (index < text.length && text[index] in '0'..'9') index++
            if (index < text.length && (text[index] == '.' || text[index] == 'e' || text[index] == 'E')) {
                fail("Only integer numbers are supported at $start")
            }
            val value = text.substring(start, index).toLongOrNull()
                ?: fail("Number out of range at $start")
            return JsonValue.Num(value)
        }

        private fun expect(literal: String) {
            if (!text.startsWith(literal, index)) fail("Expected '$literal' at $index")
            index += literal.length
        }

        private fun peek(char: Char): Boolean = index < text.length && text[index] == char

        private fun skipWhitespace() {
            while (index < text.length && text[index].isWhitespace()) index++
        }

        private fun fail(message: String): Nothing = throw JsonParseException(message)
    }
}

class JsonParseException(message: String) : Exception(message)
