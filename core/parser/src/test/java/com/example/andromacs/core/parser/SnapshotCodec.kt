package com.example.andromacs.core.parser

/**
 * Deterministic, dependency-free JSON codec for golden outline snapshots
 * (S-004 AC-1, T-023).
 *
 * The snapshot is the **normalized outline**, not raw file text: document line
 * count, headline metadata/positions/tree and opaque blocks. The path is
 * omitted (the snapshot file name identifies the fixture), and property keys
 * are sorted so formatting/order changes do not create noise.
 *
 * This is an encoder only: tests compare text, they never parse snapshots.
 * That keeps the format readable and the test surface small.
 */
internal object SnapshotCodec {

    fun encode(doc: OrgDocument): String = buildString {
        append("{\n")
        append("  \"lines\": ${doc.lines},\n")
        append("  \"roots\": ")
        appendHeadlines(doc.roots, indentLevel = 1)
        append(",\n")
        append("  \"blocks\": ")
        appendBlocks(doc.blocks, indentLevel = 1)
        append("\n}\n")
    }

    private fun StringBuilder.appendHeadlines(headlines: List<Headline>, indentLevel: Int) {
        if (headlines.isEmpty()) {
            append("[]")
            return
        }
        append("[\n")
        headlines.forEachIndexed { index, headline ->
            append(indent(indentLevel + 1))
            appendHeadline(headline, level = indentLevel + 1)
            if (index != headlines.lastIndex) append(",")
            append("\n")
        }
        append(indent(indentLevel)).append("]")
    }

    private fun StringBuilder.appendHeadline(headline: Headline, level: Int) {
        append("{\n")
        appendField(level + 1, "level", headline.level.toString())
        appendField(level + 1, "startLine", headline.startLine.toString())
        appendField(level + 1, "endLine", headline.endLine.toString())
        appendStringField(level + 1, "title", headline.title)
        appendNullableStringField(level + 1, "todoKeyword", headline.todoKeyword)
        appendNullableStringField(level + 1, "priority", headline.priority?.toString())

        append(indent(level + 1)).append("\"tags\": ")
        appendStringArray(headline.tags)
        append(",\n")

        append(indent(level + 1)).append("\"planning\": ")
        if (headline.planning == null) {
            append("null")
        } else {
            appendPlanning(headline.planning, level = level + 1)
        }
        append(",\n")

        append(indent(level + 1)).append("\"properties\": ")
        appendProperties(headline.properties, level = level + 1)
        append(",\n")

        appendStringField(level + 1, "body", headline.body)

        append(indent(level + 1)).append("\"children\": ")
        appendHeadlines(headline.children, indentLevel = level + 1)
        append("\n").append(indent(level)).append("}")
    }

    private fun StringBuilder.appendPlanning(planning: Planning, level: Int) {
        append("{\n")
        appendNullableStringField(level + 1, "scheduled", planning.scheduled)
        appendNullableStringField(level + 1, "deadline", planning.deadline)
        appendNullableStringField(level + 1, "closed", planning.closed, trailingComma = false)
        append(indent(level)).append("}")
    }

    private fun StringBuilder.appendProperties(properties: Map<String, String>, level: Int) {
        if (properties.isEmpty()) {
            append("{}")
            return
        }
        append("{\n")
        val keys = properties.keys.sorted()
        keys.forEachIndexed { index, key ->
            append(indent(level + 1))
            appendJsonString(key)
            append(": ")
            appendJsonString(properties.getValue(key))
            if (index != keys.lastIndex) append(",")
            append("\n")
        }
        append(indent(level)).append("}")
    }

    private fun StringBuilder.appendBlocks(blocks: List<Block>, indentLevel: Int) {
        if (blocks.isEmpty()) {
            append("[]")
            return
        }
        append("[\n")
        blocks.forEachIndexed { index, block ->
            append(indent(indentLevel + 1))
            appendBlock(block, level = indentLevel + 1)
            if (index != blocks.lastIndex) append(",")
            append("\n")
        }
        append(indent(indentLevel)).append("]")
    }

    private fun StringBuilder.appendBlock(block: Block, level: Int) {
        append("{\n")
        appendStringField(level + 1, "kind", block.kind.name)
        appendField(level + 1, "startLine", block.startLine.toString())
        appendField(level + 1, "endLine", block.endLine.toString(), trailingComma = false)
        append(indent(level)).append("}")
    }

    private fun StringBuilder.appendField(
        level: Int,
        name: String,
        value: String,
        trailingComma: Boolean = true,
    ) {
        append(indent(level))
        appendJsonString(name)
        append(": ").append(value)
        if (trailingComma) append(",")
        append("\n")
    }

    private fun StringBuilder.appendStringField(
        level: Int,
        name: String,
        value: String,
        trailingComma: Boolean = true,
    ) {
        append(indent(level))
        appendJsonString(name)
        append(": ")
        appendJsonString(value)
        if (trailingComma) append(",")
        append("\n")
    }

    private fun StringBuilder.appendNullableStringField(
        level: Int,
        name: String,
        value: String?,
        trailingComma: Boolean = true,
    ) {
        append(indent(level))
        appendJsonString(name)
        append(": ")
        if (value == null) append("null") else appendJsonString(value)
        if (trailingComma) append(",")
        append("\n")
    }

    private fun StringBuilder.appendStringArray(values: List<String>) {
        append("[")
        values.forEachIndexed { index, value ->
            if (index > 0) append(", ")
            appendJsonString(value)
        }
        append("]")
    }

    private fun StringBuilder.appendJsonString(value: String) {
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
                else -> {
                    if (char < ' ') {
                        append("\\u").append(char.code.toString(16).padStart(4, '0'))
                    } else {
                        append(char)
                    }
                }
            }
        }
        append('"')
    }

    private fun indent(level: Int): String = "  ".repeat(level)
}
