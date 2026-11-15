package com.example.andromacs.core.editor

import java.time.LocalDate

/** Outcome of [PlanningEdit] (S-038 FR-P1, T-208). */
sealed interface PlanningEditResult {

    data class Success(val buffer: EditorBuffer) : PlanningEditResult

    /** [PlanningEdit] start line is outside the buffer or is not a heading. */
    data object HeadlineMissing : PlanningEditResult
}

/**
 * Adds, replaces and removes `SCHEDULED:`/`DEADLINE:` entries of an outline
 * heading (S-038 FR-P1, T-208).
 *
 * The planning line is the **first line directly after the heading** when it
 * carries a planning keyword (`SCHEDULED:`, `DEADLINE:` or `CLOSED:`), matching
 * [ClockEngine]'s notion of a planning line. Timestamp rewriting is delegated
 * to [PlanningDate], so a date change keeps the time of day, the time range and
 * the repeater; a missing time stays missing.
 *
 * Rules:
 * - [set] with the same type present → its date is replaced in place;
 * - [set] with another type present → ` TYPE: <...>` is appended to the same
 *   line (both entries share the planning line, as Org does);
 * - [set] without a planning line → a new line is inserted right after the
 *   heading;
 * - [remove] deletes keyword + timestamp; an entry of the other type keeps the
 *   line alive, otherwise the line is deleted;
 * - `CLOSED:` is never touched (it is not an editable [PlanningDate.Type]).
 *
 * Everything outside the edited line stays byte-for-byte identical — the same
 * [EditorBuffer] guarantees apply (CRLF, BOM, final newline).
 */
object PlanningEdit {

    private val PLANNING_LINE =
        Regex("""^\s*(SCHEDULED|DEADLINE|CLOSED)\s*:""", RegexOption.IGNORE_CASE)

    private val EXTRA_SPACES = Regex("""[ \t]{2,}""")

    /** Sets (or replaces) the [type] date of the heading at [headlineStartLine]. */
    fun set(
        buffer: EditorBuffer,
        headlineStartLine: Int,
        type: PlanningDate.Type,
        date: LocalDate,
    ): PlanningEditResult {
        if (!isHeadline(buffer, headlineStartLine)) return PlanningEditResult.HeadlineMissing

        val lineIndex = planningLine(buffer, headlineStartLine)
        if (lineIndex == null) {
            val inserted = "${type.keyword}: <${PlanningDate.formatDate(date)}>"
            return PlanningEditResult.Success(
                buffer.insertLine(headlineStartLine + 1, inserted),
            )
        }

        val line = buffer[lineIndex]
        val target = PlanningDate.find(line).firstOrNull { it.type == type }
        val updated = if (target != null) {
            PlanningDate.replaceDate(line, target, date)
        } else {
            // Append another type next to the existing entry, one space apart.
            val separator = if (line.isEmpty() || line.last().isWhitespace()) "" else " "
            line + separator + "${type.keyword}: <${PlanningDate.formatDate(date)}>"
        }
        return PlanningEditResult.Success(buffer.replaceLine(lineIndex, updated))
    }

    /**
     * Removes the [type] entry of the heading at [headlineStartLine].
     *
     * A heading without a planning line or without that type returns the buffer
     * unchanged (idempotent); an emptied line is deleted.
     */
    fun remove(
        buffer: EditorBuffer,
        headlineStartLine: Int,
        type: PlanningDate.Type,
    ): PlanningEditResult {
        if (!isHeadline(buffer, headlineStartLine)) return PlanningEditResult.HeadlineMissing

        val lineIndex = planningLine(buffer, headlineStartLine)
            ?: return PlanningEditResult.Success(buffer)

        val line = buffer[lineIndex]
        val target = PlanningDate.find(line).firstOrNull { it.type == type }
            ?: return PlanningEditResult.Success(buffer)

        val start = target.keywordStart
        val end = target.timestampEndExclusive ?: target.keywordEndExclusive
        val before = line.substring(0, start)
        var updated = before + line.substring(minOf(end, line.length))
        updated = EXTRA_SPACES.replace(updated, " ").trimEnd()
        if (before.isBlank()) updated = updated.trimStart()

        return if (updated.isBlank()) {
            PlanningEditResult.Success(buffer.deleteLine(lineIndex))
        } else {
            PlanningEditResult.Success(buffer.replaceLine(lineIndex, updated))
        }
    }

    private fun isHeadline(buffer: EditorBuffer, line: Int): Boolean =
        line in 0 until buffer.lineCount && buffer[line].startsWith("*")

    /** Index of the planning line directly under the heading, `null` when absent. */
    private fun planningLine(buffer: EditorBuffer, headlineStartLine: Int): Int? {
        val index = headlineStartLine + 1
        if (index >= buffer.lineCount) return null
        return if (PLANNING_LINE.containsMatchIn(buffer[index])) index else null
    }
}
