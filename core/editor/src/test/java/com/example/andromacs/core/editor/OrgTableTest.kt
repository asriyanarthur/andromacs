package com.example.andromacs.core.editor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Org-table engine rules (S-033 FR-A, T-181). */
class OrgTableTest {

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    private fun lines(vararg text: String): List<String> = text.toList()

    /** LF offset of [column] (0-based char offset) on [line]. */
    private fun cursor(lines: List<String>, line: Int, column: Int): Int =
        lines.take(line).sumOf { it.length + 1 } + column

    /** Absolute offset of [needle] on [line] of [lines]. */
    private fun at(lines: List<String>, line: Int, needle: String): Int =
        lines.take(line).sumOf { it.length + 1 } + lines[line].indexOf(needle)

    // ------------------------------------------------------------------
    // TC-1: alignment, separator regeneration, idempotence
    // ------------------------------------------------------------------

    @Test
    fun `align pads columns and regenerates separator`() {
        val source = lines("| a | bb |", "|---|---|", "| ccc | d |")
        val result = OrgTable.alignAt(source, cursor(source, 0, 2))

        assertEquals(
            lines("| a   | bb |", "|-----+----|", "| ccc | d  |"),
            result.lines,
        )
        assertTrue(result.changed)
        assertEquals(2, result.columns)
        assertEquals(3, result.tableLines)
    }

    @Test
    fun `align is idempotent`() {
        val source = lines("| a | bb |", "|---|---|", "| ccc | d |")
        val first = OrgTable.alignAt(source, cursor(source, 0, 2))
        val second = OrgTable.alignAt(first.lines, first.cursor)

        assertEquals(first.lines, second.lines)
        assertFalse(second.changed)
        // Only the cursor keeps travelling: it sits in the last cell of row 0,
        // so the next Tab lands on the first cell of the next data row.
        assertEquals(at(first.lines, 2, "ccc"), second.cursor)
    }

    @Test
    fun `align of an already aligned table reports no change`() {
        val source = lines("| a | bb |", "|---+----|")
        val result = OrgTable.alignAt(source, cursor(source, 0, 2))

        assertEquals(lines("| a | bb |", "|---+----|"), result.lines)
        assertFalse(result.changed)
    }

    @Test
    fun `align keeps the leading indent of every line`() {
        val source = lines("  | a | b |", "  |---|---|")
        val result = OrgTable.alignAt(source, cursor(source, 0, 4))

        assertEquals(lines("  | a | b |", "  |---+---|"), result.lines)
    }

    @Test
    fun `align preserves surrounding text and line count`() {
        val source = lines("* Head", "|x|y|", "|---|", "|long|z|", "tail")
        val result = OrgTable.alignAt(source, cursor(source, 2, 0))

        assertEquals(lines("* Head", "| x    | y |", "|------+---|", "| long | z |", "tail"), result.lines)
        assertEquals(source.size, result.lines.size)
        assertEquals(3, result.tableLines)
    }

    // ------------------------------------------------------------------
    // TC-2: cursor navigation after align (FR-A3)
    // ------------------------------------------------------------------

    @Test
    fun `cursor moves to the next cell in the same row`() {
        val source = lines("| a | bb |", "|---|---|", "| ccc | d |")
        val result = OrgTable.alignAt(source, cursor(source, 0, 2))

        assertEquals(at(result.lines, 0, "bb"), result.cursor)
    }

    @Test
    fun `from the last cell of a row the cursor goes to the next row skipping the separator`() {
        val source = lines("| a | bb |", "|---|---|", "| ccc | d |")
        val result = OrgTable.alignAt(source, cursor(source, 0, 8))

        assertEquals(at(result.lines, 2, "ccc"), result.cursor)
    }

    @Test
    fun `last cell of the table keeps the cursor but still aligns`() {
        val source = lines("| a | bb |", "| ccc | d |")
        val start = cursor(source, 1, 9)
        val result = OrgTable.alignAt(source, start)

        assertEquals(start, result.cursor)
        assertTrue(result.changed)
        assertEquals(lines("| a   | bb |", "| ccc | d  |"), result.lines)
    }

    @Test
    fun `cursor on a separator line aligns and stays put`() {
        val source = lines("| a | bb |", "|---|---|", "| ccc | d |")
        val start = cursor(source, 1, 3)
        val result = OrgTable.alignAt(source, start)

        assertEquals(start, result.cursor)
        assertTrue(result.changed)
    }

    @Test
    fun `empty cell still receives the cursor right after the bar and space`() {
        val source = lines("| a |  | c |", "| d | e | f |")
        val result = OrgTable.alignAt(source, cursor(source, 0, 2))

        // Cell 1 is empty: the cursor sits right after "| " of that cell.
        assertEquals(lines("| a |   | c |", "| d | e | f |"), result.lines)
        assertEquals(cursor(result.lines, 0, 6), result.cursor)
    }

    // ------------------------------------------------------------------
    // TC-3: ragged rows
    // ------------------------------------------------------------------

    @Test
    fun `ragged table is normalised to the maximum column count`() {
        val source = lines("| a | b | c |", "| d |")
        val result = OrgTable.alignAt(source, cursor(source, 1, 2))

        assertEquals(3, result.columns)
        assertEquals(lines("| a | b | c |", "| d |   |   |"), result.lines)
    }

    @Test
    fun `longer row of a ragged table widens the column`() {
        val source = lines("| a |", "| d | e | f |")
        val result = OrgTable.alignAt(source, cursor(source, 0, 2))

        assertEquals(lines("| a |   |   |", "| d | e | f |"), result.lines)
    }

    @Test
    fun `ragged rows get trailing empty cells after a realignment`() {
        val source = lines("| a | b |", "| d | e | f |")
        val first = OrgTable.alignAt(source, cursor(source, 0, 2))
        val second = OrgTable.alignAt(first.lines, first.cursor)

        assertEquals(first.lines, second.lines)
        assertFalse(second.changed)
    }

    // ------------------------------------------------------------------
    // TC-4: moveColumnAt
    // ------------------------------------------------------------------

    @Test
    fun `move column right swaps contents in every row and realigns`() {
        val source = lines("| a | bb |", "|---|---|", "| ccc | d |")
        val result = OrgTable.moveColumnAt(source, cursor(source, 0, 2), +1)

        assertEquals(
            lines("| bb | a   |", "|----+-----|", "| d  | ccc |"),
            result.lines,
        )
        assertTrue(result.changed)
        assertEquals(at(result.lines, 0, "a"), result.cursor)
        assertEquals(2, result.columns)
    }

    @Test
    fun `move column left is the mirror image`() {
        val source = lines("| a | bb |", "| ccc | d |")
        val result = OrgTable.moveColumnAt(source, cursor(source, 0, 8), -1)

        assertEquals(lines("| bb | a   |", "| d  | ccc |"), result.lines)
        // The cursor's own cell moved one column left and is now the first one.
        assertEquals(at(result.lines, 0, "bb"), result.cursor)
    }

    @Test
    fun `move column left on the first column is a no-op`() {
        val source = lines("| a | bb |", "| ccc | d |")
        val result = OrgTable.moveColumnAt(source, cursor(source, 0, 2), -1)

        assertFalse(result.changed)
        assertEquals(source, result.lines)
        assertEquals(cursor(source, 0, 2), result.cursor)
        assertEquals(2, result.columns)
    }

    @Test
    fun `move column right on the last column is a no-op`() {
        val source = lines("| a | bb |", "| ccc | d |")
        val result = OrgTable.moveColumnAt(source, cursor(source, 0, 8), +1)

        assertFalse(result.changed)
        assertEquals(source, result.lines)
        assertEquals(cursor(source, 0, 8), result.cursor)
    }

    @Test
    fun `move column result is idempotent under align`() {
        val source = lines("| a | bb |", "| ccc | d |")
        val moved = OrgTable.moveColumnAt(source, cursor(source, 0, 2), +1)
        val aligned = OrgTable.alignAt(moved.lines, moved.cursor)

        assertEquals(moved.lines, aligned.lines)
        assertFalse(aligned.changed)
    }

    @Test
    fun `move column fills missing cells of ragged rows`() {
        val source = lines("| a | b | c |", "| d |")
        val result = OrgTable.moveColumnAt(source, cursor(source, 1, 2), +1)

        assertEquals(lines("| b | a | c |", "|   | d |   |"), result.lines)
    }

    // ------------------------------------------------------------------
    // TC-5: everything that is not a table is untouched
    // ------------------------------------------------------------------

    @Test
    fun `cursor outside a table is a no-op`() {
        val source = lines("* Head", "some text", "| a | bb |")
        val start = cursor(source, 1, 3)
        val result = OrgTable.alignAt(source, start)

        assertEquals(source, result.lines)
        assertEquals(start, result.cursor)
        assertFalse(result.changed)
        assertEquals(0, result.columns)
        assertEquals(0, result.tableLines)
        assertFalse(OrgTable.inTable(source, start))
    }

    @Test
    fun `table inside a src block is not a table`() {
        val source = lines("#+BEGIN_SRC kotlin", "| a | bb |", "|---|---|", "#+END_SRC")
        val start = cursor(source, 1, 2)

        assertTrue(OrgTable.isInsideSourceBlock(source, 1))
        assertFalse(OrgTable.inTable(source, start))
        val result = OrgTable.alignAt(source, start)
        assertEquals(source, result.lines)
        assertEquals(start, result.cursor)
        assertFalse(result.changed)
        assertEquals(0, result.columns)
    }

    @Test
    fun `src block delimiters are case insensitive and only pairs count`() {
        val source = lines(
            "#+begin_src org",
            "| inside |",
            "#+END_SRC",
            "",
            "| a |",
        )
        assertFalse(OrgTable.isInsideSourceBlock(source, 4))
        assertTrue(OrgTable.inTable(source, cursor(source, 4, 2)))

        val other = lines("#+BEGIN_SRC", "| a |")
        assertTrue(OrgTable.isInsideSourceBlock(other, 1))
    }

    @Test
    fun `line without the closing bar is not a table line`() {
        val source = lines("| a | b", "| c | d |")
        val start = cursor(source, 0, 2)

        assertFalse(OrgTable.isTableLine("| a | b"))
        assertNull(OrgTable.tableRange(source, 0))
        assertFalse(OrgTable.inTable(source, start))
        val result = OrgTable.alignAt(source, start)
        assertFalse(result.changed)
        assertEquals(source, result.lines)
    }

    // ------------------------------------------------------------------
    // Edge cases 5, 8, 9, 13-15 and robustness
    // ------------------------------------------------------------------

    @Test
    fun `isTableLine accepts indentation and trailing blanks only`() {
        assertTrue(OrgTable.isTableLine("| a |"))
        assertTrue(OrgTable.isTableLine("   | a | b |   "))
        assertTrue(OrgTable.isTableLine("||"))
        assertFalse(OrgTable.isTableLine("| a | b"))
        assertFalse(OrgTable.isTableLine("a | b |"))
        assertFalse(OrgTable.isTableLine(""))
    }

    @Test
    fun `tableRange is the maximal run of table lines`() {
        val source = lines("text", "| a |", "|---|", "| b |", "text", "| c |")

        assertEquals(1..3, OrgTable.tableRange(source, 2))
        assertEquals(1..3, OrgTable.tableRange(source, 1))
        assertEquals(5..5, OrgTable.tableRange(source, 5))
        assertNull(OrgTable.tableRange(source, 0))
        assertNull(OrgTable.tableRange(source, 99))
    }

    @Test
    fun `all-empty column keeps the minimum width of one`() {
        val source = lines("| a |", "|   |", "| bb |")
        val result = OrgTable.alignAt(source, cursor(source, 0, 2))

        assertEquals(lines("| a  |", "|    |", "| bb |"), result.lines)
        assertTrue(result.lines.all { OrgTable.isTableLine(it) })
        val again = OrgTable.alignAt(result.lines, result.cursor)
        assertFalse(again.changed)
    }

    @Test
    fun `lone empty table line is reported as a table but is not rewritten`() {
        val source = lines("||")
        val result = OrgTable.alignAt(source, 1)

        assertTrue(OrgTable.inTable(source, 1))
        assertEquals(source, result.lines)
        assertFalse(result.changed)
    }

    @Test
    fun `cursor exactly on the line break belongs to the table line`() {
        val source = lines("| a | bb |", "| ccc | d |")
        // offset == end of line 0 == the '\n' position
        val start = cursor(source, 0, source[0].length)

        assertTrue(OrgTable.inTable(source, start))
        val result = OrgTable.alignAt(source, start)
        assertTrue(result.changed)
        assertEquals(at(result.lines, 1, "ccc"), result.cursor)
    }

    @Test
    fun `cursor at the very start of a table line is inside the first cell`() {
        val source = lines("text", "| a | bb |")
        val start = cursor(source, 1, 0)
        val result = OrgTable.alignAt(source, start)

        assertEquals(at(result.lines, 1, "bb"), result.cursor)
    }

    @Test
    fun `cell containing a bar is split like in v1 and does not throw`() {
        val source = lines("""| a \| b | c |""", "| d | e | f |")
        val result = OrgTable.alignAt(source, cursor(source, 0, 2))

        // The escaped bar is a plain bar for the engine (S-033 §16).
        assertEquals(3, result.columns)
        assertTrue(result.changed)
    }

    @Test
    fun `cjk content uses character width`() {
        val source = lines("| япон | б |", "|---|")
        val result = OrgTable.alignAt(source, cursor(source, 0, 2))

        assertEquals(lines("| япон | б |", "|------+---|"), result.lines)
    }

    @Test
    fun `out of range input never throws and returns the input untouched`() {
        val empty = emptyList<String>()
        assertEquals(empty, OrgTable.alignAt(empty, 0).lines)
        assertFalse(OrgTable.alignAt(empty, 0).changed)
        assertFalse(OrgTable.inTable(empty, 0))
        assertNull(OrgTable.tableRange(empty, 0))
        assertFalse(OrgTable.isInsideSourceBlock(empty, 0))

        val source = lines("| a |")
        val negative = OrgTable.alignAt(source, -5)
        assertEquals(source, negative.lines)
        assertFalse(negative.changed)

        val beyond = OrgTable.alignAt(source, 500)
        assertEquals(source, beyond.lines)
        assertFalse(beyond.changed)

        assertEquals(listOf(""), OrgTable.alignAt(listOf(""), 0).lines)
    }

    @Test
    fun `unsupported move delta is a no-op`() {
        val source = lines("| a | bb |")
        val start = cursor(source, 0, 2)

        for (delta in listOf(0, 2, -2, 10)) {
            val result = OrgTable.moveColumnAt(source, start, delta)
            assertFalse(result.changed, "delta=$delta")
            assertEquals(source, result.lines)
            assertEquals(start, result.cursor)
            assertEquals(0, result.columns)
        }
    }

    @Test
    fun `move column outside a table is a no-op`() {
        val source = lines("text", "| a | bb |")
        val result = OrgTable.moveColumnAt(source, 2, +1)

        assertEquals(source, result.lines)
        assertEquals(2, result.cursor)
        assertFalse(result.changed)
        assertEquals(0, result.columns)
    }
}
