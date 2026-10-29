package com.example.andromacs.core.editor

/**
 * Headline range for property editing (T-051).
 *
 * [startLine] is the headline line, [endLineExclusive] is the parser's `endLine`
 * (the drawer must be inside the headline's subtree).
 */
data class PropertiesTarget(
    val startLine: Int,
    val endLineExclusive: Int,
)

sealed interface PropertiesEditResult {

    data class Success(val buffer: EditorBuffer) : PropertiesEditResult

    data class InvalidKey(val key: String) : PropertiesEditResult

    data class InvalidValue(val key: String) : PropertiesEditResult

    /** A `:PROPERTIES:` drawer without `:END:` before the subtree ends. */
    data object MalformedBlock : PropertiesEditResult

    data object HeadlineMissing : PropertiesEditResult
}

/**
 * Pure editing of the `:PROPERTIES:` drawer of a headline (S-009 FR-2, T-051).
 *
 * Rules:
 * - the drawer must follow the headline (after an optional planning line — Org
 *   keeps `SCHEDULED:/DEADLINE:/CLOSED:` immediately below the heading and the
 *   property drawer right after it);
 * - a missing drawer is created as `:PROPERTIES:` / `:KEY: value` / `:END:`
 *   right after the planning line;
 * - property lines keep the drawer's indentation; new lines use the drawer
 *   indentation, a brand-new drawer starts at column 0;
 * - keys are case-insensitive for lookup (last wins, as in the parser) and must
 *   not contain whitespace, colons or NUL, and must not be `END`;
 * - values are stored verbatim (single-line only in v1; multi-line values are
 *   rejected), empty becomes a bare `:KEY:`;
 * - setting the same value is a no-op returning the same buffer;
 * - removing the last property removes the whole drawer; [clear] removes it too.
 *
 * Untouched lines keep their bytes; line endings/BOM/final newline are
 * preserved by [EditorBuffer].
 */
object PropertiesEditor {

    private val PROPERTY_LINE = Regex("""^(\s*):([^\s:]+):(?:[ \t]*(.*))?$""")
    private val PLANNING_LINE =
        Regex("""^\s*(SCHEDULED|DEADLINE|CLOSED)\s*:.*$""", RegexOption.IGNORE_CASE)

    /** Current properties in source order (duplicates: last value wins). */
    fun read(buffer: EditorBuffer, target: PropertiesTarget): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        val range = when (val lookup = findBlock(buffer, target)) {
            is BlockLookup.Found -> lookup.block.contentStart until lookup.block.contentEnd
            is BlockLookup.Malformed -> (lookup.openLine + 1) until lookup.limit
            BlockLookup.Missing -> return emptyMap()
        }
        for (index in range) {
            val match = PROPERTY_LINE.matchEntire(buffer[index]) ?: continue
            val key = match.groupValues[2]
            if (key.equals(END, ignoreCase = true)) continue
            result[key] = match.groupValues[3].trim()
        }
        return result
    }

    fun setProperty(
        buffer: EditorBuffer,
        target: PropertiesTarget,
        key: String,
        value: String,
    ): PropertiesEditResult {
        if (!isValidTarget(buffer, target)) return PropertiesEditResult.HeadlineMissing
        if (!isValidKey(key)) return PropertiesEditResult.InvalidKey(key)
        if (!isValidValue(value)) return PropertiesEditResult.InvalidValue(key)

        val block = when (val lookup = findBlock(buffer, target)) {
            is BlockLookup.Malformed -> return PropertiesEditResult.MalformedBlock
            BlockLookup.Missing -> return insertBlock(buffer, target, key, value)
            is BlockLookup.Found -> lookup.block
        }

        val existing = (block.contentStart until block.contentEnd)
            .firstOrNull { index -> keyOf(buffer[index])?.equals(key, ignoreCase = true) == true }

        if (existing != null) {
            if (valueOf(buffer, existing) == value) {
                return PropertiesEditResult.Success(buffer)
            }
            val indent = PROPERTY_LINE.matchEntire(buffer[existing])?.groupValues?.get(1).orEmpty()
            return PropertiesEditResult.Success(
                buffer.replaceLine(existing, formatProperty(indent, key, value)),
            )
        }

        val indent = PROPERTY_LINE.matchEntire(buffer[block.openLine])
            ?.groupValues?.get(1).orEmpty()
        return PropertiesEditResult.Success(
            buffer.insertLine(block.contentEnd, formatProperty(indent, key, value)),
        )
    }

    fun removeProperty(
        buffer: EditorBuffer,
        target: PropertiesTarget,
        key: String,
    ): PropertiesEditResult {
        if (!isValidTarget(buffer, target)) return PropertiesEditResult.HeadlineMissing
        if (!isValidKey(key)) return PropertiesEditResult.InvalidKey(key)

        val block = when (val lookup = findBlock(buffer, target)) {
            is BlockLookup.Malformed -> return PropertiesEditResult.MalformedBlock
            BlockLookup.Missing -> return PropertiesEditResult.Success(buffer)
            is BlockLookup.Found -> lookup.block
        }
        val existing = (block.contentStart until block.contentEnd)
            .firstOrNull { index -> keyOf(buffer[index])?.equals(key, ignoreCase = true) == true }
            ?: return PropertiesEditResult.Success(buffer)

        val without = buffer.deleteLine(existing)
        val stillHasProperties = (block.contentStart until block.contentEnd - 1)
            .any { index -> keyOf(without[index]) != null }
        if (!stillHasProperties) {
            // One line was already deleted above, so the drawer end shifted up.
            return PropertiesEditResult.Success(
                without.replaceRange(block.openLine, block.endExclusive - 1, emptyList()),
            )
        }
        return PropertiesEditResult.Success(without)
    }

    /** Removes the whole drawer (no-op when absent). */
    fun clear(buffer: EditorBuffer, target: PropertiesTarget): PropertiesEditResult {
        if (!isValidTarget(buffer, target)) return PropertiesEditResult.HeadlineMissing
        val block = when (val lookup = findBlock(buffer, target)) {
            is BlockLookup.Malformed -> return PropertiesEditResult.MalformedBlock
            BlockLookup.Missing -> return PropertiesEditResult.Success(buffer)
            is BlockLookup.Found -> lookup.block
        }
        return PropertiesEditResult.Success(
            buffer.replaceRange(block.openLine, block.endExclusive, emptyList()),
        )
    }

    private fun insertBlock(
        buffer: EditorBuffer,
        target: PropertiesTarget,
        key: String,
        value: String,
    ): PropertiesEditResult {
        val insertAt = insertionLine(buffer, target)
        val lines = listOf(
            ":PROPERTIES:",
            formatProperty(indent = "", key = key, value = value),
            ":END:",
        )
        return PropertiesEditResult.Success(buffer.replaceRange(insertAt, insertAt, lines))
    }

    /** After the heading and an optional planning line (Org order). */
    private fun insertionLine(buffer: EditorBuffer, target: PropertiesTarget): Int {
        val limit = minOf(target.endLineExclusive, buffer.lineCount)
        var index = target.startLine + 1
        while (index < limit && PLANNING_LINE.matches(buffer[index])) index++
        return index
    }

    private data class Block(
        val openLine: Int,
        val endExclusive: Int,
        val contentStart: Int,
        val contentEnd: Int,
    )

    private sealed interface BlockLookup {
        data class Found(val block: Block) : BlockLookup
        data object Missing : BlockLookup
        data class Malformed(val openLine: Int, val limit: Int) : BlockLookup
    }

    private fun findBlock(buffer: EditorBuffer, target: PropertiesTarget): BlockLookup {
        if (!isValidTarget(buffer, target)) return BlockLookup.Missing
        val limit = minOf(target.endLineExclusive, buffer.lineCount)
        var open = -1
        for (index in (target.startLine + 1) until limit) {
            if (buffer[index].trim().equals(PROPERTIES, ignoreCase = true)) {
                open = index
                break
            }
        }
        if (open < 0) return BlockLookup.Missing

        for (index in (open + 1) until limit) {
            if (buffer[index].trim().equals(DRAWER_END, ignoreCase = true)) {
                return BlockLookup.Found(
                    Block(
                        openLine = open,
                        endExclusive = index + 1,
                        contentStart = open + 1,
                        contentEnd = index,
                    ),
                )
            }
        }
        return BlockLookup.Malformed(openLine = open, limit = limit)
    }

    private fun isValidTarget(buffer: EditorBuffer, target: PropertiesTarget): Boolean =
        target.startLine in 0 until buffer.lineCount &&
            target.endLineExclusive in (target.startLine + 1)..buffer.lineCount

    private fun keyOf(line: String): String? =
        PROPERTY_LINE.matchEntire(line)?.groupValues?.get(2)
            ?.takeUnless { key -> key.equals(END, ignoreCase = true) }

    private fun valueOf(buffer: EditorBuffer, index: Int): String =
        PROPERTY_LINE.matchEntire(buffer[index])?.groupValues?.get(3)?.trim().orEmpty()

    private fun formatProperty(indent: String, key: String, value: String): String =
        if (value.isEmpty()) "$indent:$key:" else "$indent:$key: $value"

    /** `true` for a key that can be written into a property drawer. */
    fun isValidKey(key: String): Boolean =
        key.isNotEmpty() &&
            !key.equals(END, ignoreCase = true) &&
            key.none { char -> char.isWhitespace() || char == ':' || char == '\u0000' }

    private fun isValidValue(value: String): Boolean =
        value.none { char -> char == '\n' || char == '\r' || char == '\u0000' }

    private const val PROPERTIES = ":PROPERTIES:"
    private const val DRAWER_END = ":END:"
    private const val END = "END"
}
