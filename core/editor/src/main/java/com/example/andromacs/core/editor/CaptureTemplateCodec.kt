package com.example.andromacs.core.editor

/**
 * Minimal JSON codec for the capture template list (T-054).
 *
 * Stored in DataStore as one string; no JSON dependency is added. The encoder
 * is deterministic and escapes control characters/Unicode properly; the decoder
 * is deliberately forgiving — a corrupt value yields an empty list instead of
 * crashing the settings screen.
 *
 * Format: `[{"id":…,"name":…,"targetFile":…,"headline":…,
 * "todoKeyword":null|"…","tags":["…"],"body":…}]`
 */
object CaptureTemplateCodec {

    fun encode(templates: List<CaptureTemplate>): String = buildString {
        append('[')
        templates.forEachIndexed { index, template ->
            if (index > 0) append(',')
            append('{')
            append("\"id\":").append(quote(template.id)).append(',')
            append("\"name\":").append(quote(template.name)).append(',')
            append("\"targetFile\":").append(quote(template.targetFile)).append(',')
            append("\"headline\":").append(quote(template.headline)).append(',')
            append("\"todoKeyword\":")
                .append(template.todoKeyword?.let(::quote) ?: "null")
                .append(',')
            append("\"tags\":[")
            template.tags.forEachIndexed { tagIndex, tag ->
                if (tagIndex > 0) append(',')
                append(quote(tag))
            }
            append("],")
            append("\"body\":").append(quote(template.body))
            append('}')
        }
        append(']')
    }

    fun decode(text: String?): List<CaptureTemplate> {
        val source = text?.trim().orEmpty()
        if (source.isEmpty()) return emptyList()
        return try {
            val parser = Parser(source)
            val root = parser.parseValue() ?: return emptyList()
            parser.skipWhitespace()
            if (!parser.atEnd()) return emptyList()
            val array = root as? List<*> ?: return emptyList()
            array.mapNotNull(::toTemplate)
        } catch (_: IllegalArgumentException) {
            emptyList()
        }
    }

    private fun toTemplate(value: Any?): CaptureTemplate? {
        val objectValue = value as? Map<*, *> ?: return null
        val id = objectValue["id"] as? String ?: return null
        val name = objectValue["name"] as? String ?: return null
        val targetFile = objectValue["targetFile"] as? String ?: return null
        val headline = objectValue["headline"] as? String ?: return null
        val todoKeyword = objectValue["todoKeyword"] as? String
        val tags = (objectValue["tags"] as? List<*>)
            ?.mapNotNull { it as? String }
            .orEmpty()
        val body = objectValue["body"] as? String ?: ""
        return CaptureTemplate(
            id = id,
            name = name,
            targetFile = targetFile,
            headline = headline,
            todoKeyword = todoKeyword,
            tags = tags,
            body = body,
        )
    }

    private fun quote(value: String): String = buildString {
        append('"')
        for (char in value) {
            when (char) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                else -> if (char < ' ') {
                    append("\\u")
                    append(char.code.toString(16).padStart(4, '0'))
                } else {
                    append(char)
                }
            }
        }
        append('"')
    }

    private class Parser(private val text: String) {

        private var index = 0

        fun atEnd(): Boolean = index >= text.length

        fun skipWhitespace() {
            while (index < text.length && text[index].isWhitespace()) index++
        }

        fun parseValue(): Any? {
            skipWhitespace()
            if (atEnd()) return null
            return when (val char = text[index]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                else -> if (char == '-' || char.isDigit()) parseNumber() else fail()
            }
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            val result = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (peek() == '}') {
                index++
                return result
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                val value = parseValue()
                result[key] = value
                skipWhitespace()
                when (val char = peek()) {
                    ',' -> index++
                    '}' -> {
                        index++
                        return result
                    }

                    else -> fail(char)
                }
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            val result = mutableListOf<Any?>()
            skipWhitespace()
            if (peek() == ']') {
                index++
                return result
            }
            while (true) {
                result += parseValue()
                skipWhitespace()
                when (val char = peek()) {
                    ',' -> index++
                    ']' -> {
                        index++
                        return result
                    }

                    else -> fail(char)
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val out = StringBuilder()
            while (index < text.length) {
                when (val char = text[index++]) {
                    '"' -> return out.toString()
                    '\\' -> {
                        require(index < text.length) { "Unterminated escape" }
                        when (val escape = text[index++]) {
                            '"' -> out.append('"')
                            '\\' -> out.append('\\')
                            '/' -> out.append('/')
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                require(index + 4 <= text.length) { "Bad unicode escape" }
                                val code = text.substring(index, index + 4).toInt(16)
                                index += 4
                                out.append(code.toChar())
                            }

                            else -> throw IllegalArgumentException("Bad escape: $escape")
                        }
                    }

                    else -> out.append(char)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseLiteral(literal: String, value: Any?): Any? {
            require(text.startsWith(literal, index)) { "Bad literal" }
            index += literal.length
            return value
        }

        private fun parseNumber(): Double {
            val start = index
            while (index < text.length &&
                (text[index].isDigit() || text[index] in "-+.eE")
            ) {
                index++
            }
            return text.substring(start, index).toDouble()
        }

        private fun peek(): Char? = if (index < text.length) text[index] else null

        private fun expect(char: Char) {
            require(index < text.length && text[index] == char) {
                "Expected '$char' at $index"
            }
            index++
        }

        private fun fail(char: Char? = null): Nothing =
            throw IllegalArgumentException("Unexpected '$char' at $index")
    }
}
