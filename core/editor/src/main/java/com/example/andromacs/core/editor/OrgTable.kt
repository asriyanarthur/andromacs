package com.example.andromacs.core.editor

/**
 * Pure org-table engine for the editor (S-033 FR-A, T-181).
 *
 * Text model: `lines: List<String>` (lines without separators) plus `cursor` —
 * an LF offset into `lines.joinToString("\n")`. The engine never touches
 * Android/Compose and never throws; anything it cannot recognise comes back as
 * the untouched input with `changed = false`.
 *
 * Behaviour mirrors the subset of Emacs `org-table` the editor needs:
 * - a table line starts with `|` after `trimStart` **and** ends with `|` after
 *   `trimEnd` (a line `| a | b` without the closing bar is plain text);
 * - a table is the maximal run of adjacent table lines around the cursor line;
 * - a line inside a `#+BEGIN_…`/`#+END_…` block is **not** a table line, even
 *   when it looks like one — the caller then falls back to plain Tab/movement;
 * - cells are the `|`-separated pieces between the outer bars, with content
 *   trimmed; a separator line (only `-`, `:`, spaces/tabs inside the bars and
 *   at least one `-`) is regenerated rather than measured;
 * - column width is the longest trimmed content in the column, at least 1;
 * - ragged rows are normalised to the widest row (missing trailing cells are
 *   empty), the leading indent of every line is preserved, the number of lines
 *   never changes, and the operation is idempotent;
 * - `alignAt` moves the cursor to the start of the content of the next cell
 *   (first cell of the next row after the last cell of a row; unchanged for a
 *   separator line and for the very last cell of the table);
 * - `moveColumnAt(±1)` swaps the cursor column with its neighbour in every row
 *   (separator rows included, their cells are regenerated anyway) and realigns.
 *
 * Known v1 limitations (S-033 §16): escaped `\|` inside a cell is split like a
 * real bar, and cell width is counted in characters, not display columns
 * (CJK/emoji are "one wide" for us).
 */
object OrgTable {

    /**
     * Result of a table operation.
     *
     * [lines] is the (possibly rewritten) document, [cursor] is the LF offset to
     * publish back to the editor, [changed] tells whether [lines] differs from
     * the input, [columns] is the table width in columns (0 outside a table) and
     * [tableLines] is the number of lines in the table (0 outside a table).
     */
    data class TableResult(
        val lines: List<String>,
        val cursor: Int,
        val changed: Boolean,
        val columns: Int,
        val tableLines: Int,
    )

    /** `true` when [line] starts with `|` and ends with `|` (after trimming). */
    fun isTableLine(line: String): Boolean =
        line.trimStart().startsWith("|") && line.trimEnd().endsWith("|")

    /**
     * `true` when [lineIndex] sits inside a `#+BEGIN_…`/`#+END_…` block.
     *
     * Only the delimiters above the line are counted, case-insensitively; any
     * other `#+` keyword is ignored. An unbalanced block therefore swallows the
     * rest of the file (same as Emacs).
     */
    fun isInsideSourceBlock(lines: List<String>, lineIndex: Int): Boolean {
        if (lineIndex <= 0) return false
        val limit = minOf(lineIndex, lines.size)
        var depth = 0
        for (index in 0 until limit) {
            when (DELIMITER.find(lines[index])?.groupValues?.get(1)?.lowercase()) {
                "begin" -> depth++
                "end" -> if (depth > 0) depth--
            }
        }
        return depth > 0
    }

    /**
     * Inclusive range of the table around [lineIndex], or `null` when the line
     * is not a table line. Purely textual: a table-shaped run inside a src
     * block still yields a range — [inTable] is the entry point that applies
     * the block rule.
     */
    fun tableRange(lines: List<String>, lineIndex: Int): IntRange? {
        if (lineIndex !in lines.indices) return null
        if (!isTableLine(lines[lineIndex])) return null
        var start = lineIndex
        while (start > 0 && isTableLine(lines[start - 1])) start--
        var end = lineIndex
        while (end < lines.lastIndex && isTableLine(lines[end + 1])) end++
        return start..end
    }

    /** `true` when [cursor] is on a table line outside a `#+BEGIN_…` block. */
    fun inTable(lines: List<String>, cursor: Int): Boolean {
        val lineIndex = lineIndexAt(lines, cursor) ?: return false
        if (!isTableLine(lines[lineIndex])) return false
        return !isInsideSourceBlock(lines, lineIndex)
    }

    /**
     * Aligns the table around [cursor] and moves the cursor to the next cell.
     *
     * The cursor is left alone when it sits on a separator line or in the last
     * cell of the table; in both cases the alignment still happens.
     */
    fun alignAt(lines: List<String>, cursor: Int): TableResult {
        val context = contextAt(lines, cursor) ?: return noop(lines, cursor)
        val aligned = alignRows(context.rows)
        val newLines = withRows(lines, context.range, aligned.texts)
        val changed = newLines != lines
        val newCursor = nextCellCursor(newLines, context, aligned.widths)
            ?: cursor
        return TableResult(
            lines = newLines,
            cursor = newCursor,
            changed = changed,
            columns = aligned.widths.size,
            tableLines = context.rows.size,
        )
    }

    /**
     * Swaps the cursor column with its neighbour ([delta] is `+1` or `-1`) in
     * every row of the table and realigns; the cursor lands at the start of the
     * content of the moved cell. Edge columns and any other [delta] are no-ops.
     */
    fun moveColumnAt(lines: List<String>, cursor: Int, delta: Int): TableResult {
        val context = contextAt(lines, cursor) ?: return noop(lines, cursor)
        val columns = context.rows.maxOf { it.cells.size }
        if (delta != 1 && delta != -1) return noop(lines, cursor)
        if (columns == 0) {
            return TableResult(lines, cursor, false, 0, context.rows.size)
        }
        val from = cellIndexAt(context.rawLine, context.cursorOffset, columns)
        val to = from + delta
        if (to !in 0 until columns) {
            // Edge column: Emacs reports a no-op and the table stays untouched.
            return TableResult(lines, cursor, false, columns, context.rows.size)
        }
        val swapped = context.rows.map { row ->
            val cells = MutableList(columns) { row.cells.getOrElse(it) { "" } }
            val keep = cells[from]
            cells[from] = cells[to]
            cells[to] = keep
            row.copy(cells = cells)
        }
        val aligned = alignRows(swapped)
        val newLines = withRows(lines, context.range, aligned.texts)
        val changed = newLines != lines
        val rowIndex = context.cursorLine - context.range.first
        val newCursor = lineStart(newLines, context.range.first + rowIndex) +
            contentOffset(aligned.widths, to, swapped[rowIndex].indent.length) +
            if (swapped[rowIndex].separator) 0 else 1
        return TableResult(
            lines = newLines,
            cursor = newCursor,
            changed = changed,
            columns = aligned.widths.size,
            tableLines = context.rows.size,
        )
    }

    // ---------------------------------------------------------------------
    // Rows
    // ---------------------------------------------------------------------

    /** One parsed table line: indent, trimmed cells and separator flag. */
    private data class Row(
        val indent: String,
        val cells: List<String>,
        val separator: Boolean,
    )

    /** Parsed surroundings of a cursor that sits on a table line. */
    private data class Context(
        val range: IntRange,
        val rows: List<Row>,
        val cursorLine: Int,
        /** Offset of the cursor inside its line. */
        val cursorOffset: Int,
        /** The cursor line verbatim: the cell under the cursor is decided by raw offsets. */
        val rawLine: String,
    )

    private data class Aligned(val texts: List<String>, val widths: List<Int>)

    private fun noop(lines: List<String>, cursor: Int): TableResult =
        TableResult(lines, cursor, changed = false, columns = 0, tableLines = 0)

    private fun contextAt(lines: List<String>, cursor: Int): Context? {
        val lineIndex = lineIndexAt(lines, cursor) ?: return null
        val line = lines[lineIndex]
        if (!isTableLine(line)) return null
        if (isInsideSourceBlock(lines, lineIndex)) return null
        val range = tableRange(lines, lineIndex) ?: return null
        val rows = range.map { parseRow(lines[it]) }
        if (rows.all { it.cells.isEmpty() }) return null
        return Context(
            range = range,
            rows = rows,
            cursorLine = lineIndex,
            cursorOffset = cursor - lineStart(lines, lineIndex),
            rawLine = line,
        )
    }

    private fun parseRow(line: String): Row {
        val indent = line.takeWhile { it == ' ' || it == '\t' }
        val trimmed = line.trim()
        val inner = if (trimmed.length >= 2) trimmed.substring(1, trimmed.length - 1) else ""
        // Emacs separator: only dashes/colons/pluses/blanks between the bars,
        // with at least one dash (so an all-empty row `||` stays a data row).
        val separator = inner.any { it == '-' } && inner.all {
            it == '-' || it == ':' || it == '+' || it == '|' || it == ' ' || it == '\t'
        }
        val cells = when {
            inner.isEmpty() -> emptyList()
            separator -> inner.split('|').flatMap { part -> part.split('+') }.map { it.trim() }
            else -> inner.split('|').map { it.trim() }
        }
        return Row(indent = indent, cells = cells, separator = separator)
    }

    /**
     * Renders [rows] with shared column widths. Separator rows are regenerated
     * from the widths, data rows are left-padded (cells are content-aligned).
     */
    private fun alignRows(rows: List<Row>): Aligned {
        val columns = rows.maxOf { it.cells.size }
        if (columns == 0) return Aligned(rows.map { it.indent + "||" }, emptyList())
        val widths = MutableList(columns) { 1 }
        for (row in rows) {
            if (row.separator) continue
            for (index in row.cells.indices) {
                if (row.cells[index].length > widths[index]) {
                    widths[index] = row.cells[index].length
                }
            }
        }
        val texts = rows.map { row ->
            if (row.separator) {
                row.indent + "|" + widths.joinToString("+") { "-".repeat(it + 2) } + "|"
            } else {
                row.indent + "|" + widths.mapIndexed { index, width ->
                    " " + row.cells.getOrElse(index) { "" }.padEnd(width) + " |"
                }.joinToString("")
            }
        }
        return Aligned(texts, widths)
    }

    private fun withRows(lines: List<String>, range: IntRange, rows: List<String>): List<String> {
        val result = ArrayList<String>(lines.size)
        result.addAll(lines.subList(0, range.first))
        result.addAll(rows)
        if (range.last + 1 < lines.size) result.addAll(lines.subList(range.last + 1, lines.size))
        return result
    }

    // ---------------------------------------------------------------------
    // Cursor arithmetic
    // ---------------------------------------------------------------------

    /**
     * Line index containing [cursor], or `null` when the cursor is outside the
     * document. A cursor on the line break (`lineStart + line.length`) belongs
     * to the line it terminates; a cursor at `lineStart` belongs to that line.
     */
    private fun lineIndexAt(lines: List<String>, cursor: Int): Int? {
        if (cursor < 0) return null
        var start = 0
        for (index in lines.indices) {
            val length = lines[index].length
            if (cursor <= start + length) return index
            start += length + 1
        }
        return null
    }

    private fun lineStart(lines: List<String>, index: Int): Int {
        var start = 0
        val limit = minOf(index, lines.size)
        for (position in 0 until limit) start += lines[position].length + 1
        return start
    }

    /**
     * Cell under [offset] in a data line: the number of bars strictly before the
     * cursor minus one, clamped to the cell count. A cursor on a bar therefore
     * belongs to the cell to its left; right after a bar — to the cell to its
     * right. Both the indent before the first bar and trailing blanks after the
     * last one clamp to the outermost cells.
     */
    private fun cellIndexAt(line: String, offset: Int, columns: Int): Int {
        val safeOffset = offset.coerceIn(0, line.length)
        var bars = 0
        for (index in 0 until safeOffset) if (line[index] == '|') bars++
        return (bars - 1).coerceIn(0, maxOf(0, columns - 1))
    }

    /**
     * Start of the content of cell [cell] in a rendered data line: indent, `|`,
     * then every earlier cell occupies `" " + width + " |"` (width + 3 chars).
     */
    private fun contentOffset(widths: List<Int>, cell: Int, indentLength: Int): Int {
        var offset = indentLength + 1
        for (index in 0 until minOf(cell, widths.size)) offset += widths[index] + 3
        return offset
    }

    private fun nextCellCursor(
        newLines: List<String>,
        context: Context,
        widths: List<Int>,
    ): Int? {
        val rowIndex = context.cursorLine - context.range.first
        val row = context.rows[rowIndex]
        if (row.separator) return null
        if (widths.isEmpty()) return null
        val cell = cellIndexAt(context.rawLine, context.cursorOffset, widths.size)
        val line = context.range.first + rowIndex
        if (cell < widths.size - 1) {
            return lineStart(newLines, line) + contentOffset(widths, cell + 1, row.indent.length) + 1
        }
        // Last cell of a row: first cell of the next data row (separators skipped).
        for (nextIndex in rowIndex + 1 until context.rows.size) {
            val next = context.rows[nextIndex]
            if (next.separator) continue
            val nextLine = context.range.first + nextIndex
            return lineStart(newLines, nextLine) + contentOffset(widths, 0, next.indent.length) + 1
        }
        return null
    }

    private val DELIMITER = Regex("""^\s*#\+(begin|end)_[A-Za-z0-9_]+\b""", RegexOption.IGNORE_CASE)
}
