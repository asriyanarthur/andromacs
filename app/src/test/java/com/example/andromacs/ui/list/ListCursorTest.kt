package com.example.andromacs.ui.list

import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests of the shared list cursor (S-059 AC-1, T-315): row steps,
 * boundaries without wrap, pages, buffer edges, region rows/text and the key
 * mapping of every list surface.
 */
class ListCursorTest {

    private val rows = listOf("a", "b", "c", "d", "e")

    // --- place / moveBy -----------------------------------------------------

    @Test
    fun `place keeps a known key and falls back to the first row`() {
        assertEquals("c", ListCursor.place(rows, "c"))
        assertEquals("a", ListCursor.place(rows, null))
        assertEquals("a", ListCursor.place(rows, "gone"))
        assertNull(ListCursor.place(emptyList(), "a"))
    }

    @Test
    fun `moveBy steps a row at a time without wrapping`() {
        assertEquals(ListCursor.MoveResult("b", false), ListCursor.moveBy(rows, "a", 1))
        assertEquals(ListCursor.MoveResult("d", false), ListCursor.moveBy(rows, "e", -1))
        // Boundary: the cursor stays on the first/last row and reports it.
        assertEquals(ListCursor.MoveResult("a", true), ListCursor.moveBy(rows, "a", -1))
        assertEquals(ListCursor.MoveResult("e", true), ListCursor.moveBy(rows, "e", 1))
        assertEquals(ListCursor.MoveResult("e", true), ListCursor.moveBy(rows, "b", 99))
    }

    @Test
    fun `moveBy from no cursor enters at the side of the direction`() {
        assertEquals("a", ListCursor.moveBy(rows, null, 1).key)
        assertEquals("e", ListCursor.moveBy(rows, null, -1).key)
        assertEquals("a", ListCursor.moveBy(rows, "gone", 3).key)
    }

    @Test
    fun `moveBy on an empty list reports a boundary`() {
        assertEquals(ListCursor.MoveResult(null, true), ListCursor.moveBy(emptyList(), null, 1))
    }

    @Test
    fun `deltaOf maps row and edge steps, pages stay for the screen`() {
        assertEquals(-1, ListCursor.deltaOf(ListCursor.Step.PREVIOUS))
        assertEquals(1, ListCursor.deltaOf(ListCursor.Step.NEXT))
        assertNull(ListCursor.deltaOf(ListCursor.Step.PAGE_DOWN))
        assertNull(ListCursor.deltaOf(ListCursor.Step.START))
    }

    // --- pages / edges ------------------------------------------------------

    @Test
    fun `moveByPage jumps a page and clamps at the edges`() {
        val long = (0 until 100).map { "r$it" }
        assertEquals("r10", ListCursor.moveByPage(long, "r0", pageRows = 10, down = true).key)
        assertEquals("r0", ListCursor.moveByPage(long, "r10", pageRows = 10, down = false).key)
        // A page larger than the list clamps to the last row.
        assertEquals("r99", ListCursor.moveByPage(long, "r0", pageRows = 500, down = true).key)
    }

    @Test
    fun `moveByPage needs at least one row of travel`() {
        // A degenerate viewport (0 lines) still advances one row, no stuck key.
        assertEquals("b", ListCursor.moveByPage(rows, "a", pageRows = 0, down = true).key)
        assertEquals("a", ListCursor.moveByPage(rows, "b", pageRows = 0, down = false).key)
    }

    @Test
    fun `start and end jump to the buffer edges`() {
        assertEquals(ListCursor.MoveResult("a", false), ListCursor.start(rows))
        assertEquals(ListCursor.MoveResult("e", false), ListCursor.end(rows))
        assertEquals(ListCursor.MoveResult(null, true), ListCursor.start(emptyList()))
        assertEquals(ListCursor.MoveResult(null, true), ListCursor.end(emptyList()))
    }

    // --- region rows / text -------------------------------------------------

    @Test
    fun `regionRows is inclusive regardless of direction`() {
        assertEquals(1..3, ListCursor.regionRows(rows, "b", "d"))
        assertEquals(1..3, ListCursor.regionRows(rows, "d", "b"))
        assertEquals(2..2, ListCursor.regionRows(rows, "c", "c"))
        assertNull(ListCursor.regionRows(emptyList(), "a", "b"))
    }

    @Test
    fun `regionRows clamps a stale key instead of dropping the region`() {
        // The mark row vanished after a list rebuild: the region survives on
        // the point row (S-059 §8).
        assertEquals(3..3, ListCursor.regionRows(rows, "gone", "d"))
        // Both keys stale: fall back to the first row.
        assertEquals(0..0, ListCursor.regionRows(rows, "gone", "also-gone"))
    }

    @Test
    fun `regionText joins the display text of the rows with newlines`() {
        val display = mapOf("a" to "Alpha", "b" to "Beta", "c" to "Gamma")
        assertEquals(
            "Beta\nGamma",
            ListCursor.regionText(rows, "b", "c") { key -> display.getValue(key) },
        )
        assertNull(ListCursor.regionText(emptyList(), "a", "b") { it })
    }

    // --- indexOf ------------------------------------------------------------

    @Test
    fun `indexOf locates the row or returns minus one`() {
        assertEquals(2, ListCursor.indexOf(rows, "c"))
        assertEquals(-1, ListCursor.indexOf(rows, "gone"))
        assertEquals(-1, ListCursor.indexOf(rows, null))
    }

    // --- ListKey mapping ----------------------------------------------------

    @Test
    fun `unmodified n and p step rows on both paths`() {
        assertEquals(ListKey.NEXT, ListKey.forChar('n', ctrl = false, alt = false))
        assertEquals(ListKey.PREVIOUS, ListKey.forChar('p', ctrl = false, alt = false))
        assertEquals(ListKey.NEXT, ListKey.forHardwareKey(Key.N, false, ctrl = false, alt = false))
        assertEquals(ListKey.PREVIOUS, ListKey.forHardwareKey(Key.P, false, ctrl = false, alt = false))
    }

    @Test
    fun `ctrl maps rows, pages, mark and quit`() {
        assertEquals(ListKey.NEXT, ListKey.forChar('n', ctrl = true, alt = false))
        assertEquals(ListKey.PREVIOUS, ListKey.forChar('p', ctrl = true, alt = false))
        assertEquals(ListKey.PAGE_DOWN, ListKey.forChar('v', ctrl = true, alt = false))
        assertEquals(ListKey.SET_MARK, ListKey.forChar(' ', ctrl = true, alt = false))
        assertEquals(ListKey.SET_MARK, ListKey.forChar('@', ctrl = true, alt = false))
        assertEquals(ListKey.KEYBOARD_QUIT, ListKey.forChar('g', ctrl = true, alt = false))
        // Регресс круга 2 T-317: отдельно нажатый модификатор = NUL, не mark.
        assertNull(ListKey.forChar('\u0000', ctrl = true, alt = false))
        assertEquals(ListKey.PAGE_DOWN, ListKey.forHardwareKey(Key.V, false, ctrl = true, alt = false))
        assertEquals(ListKey.SET_MARK, ListKey.forHardwareKey(Key.Spacebar, false, ctrl = true, alt = false))
        assertEquals(ListKey.KEYBOARD_QUIT, ListKey.forHardwareKey(Key.G, false, ctrl = true, alt = false))
    }

    @Test
    fun `alt maps pages, edges and copy`() {
        assertEquals(ListKey.PAGE_UP, ListKey.forChar('v', ctrl = false, alt = true))
        assertEquals(ListKey.BEGINNING, ListKey.forChar('<', ctrl = false, alt = true))
        assertEquals(ListKey.END, ListKey.forChar('>', ctrl = false, alt = true))
        assertEquals(ListKey.COPY_REGION, ListKey.forChar('w', ctrl = false, alt = true))
        assertEquals(
            ListKey.BEGINNING,
            ListKey.forHardwareKey(Key.Comma, shift = true, ctrl = false, alt = true),
        )
        assertEquals(
            ListKey.END,
            ListKey.forHardwareKey(Key.Period, shift = true, ctrl = false, alt = true),
        )
        assertEquals(
            ListKey.COPY_REGION,
            ListKey.forHardwareKey(Key.W, shift = false, ctrl = false, alt = true),
        )
    }

    @Test
    fun `unbound keys stay null`() {
        assertNull(ListKey.forChar('x', ctrl = false, alt = false))
        assertNull(ListKey.forChar('w', ctrl = false, alt = false))
        assertNull(ListKey.forChar('v', ctrl = false, alt = false))
        assertNull(ListKey.forHardwareKey(Key.V, shift = false, ctrl = false, alt = false))
        // Ctrl wins over Alt (the editor's convention).
        assertEquals(ListKey.PAGE_DOWN, ListKey.forChar('v', ctrl = true, alt = true))
    }

    @Test
    fun `log names follow the Emacs commands`() {
        assertEquals("next-line", ListKey.NEXT.logName)
        assertEquals("scroll-up-command", ListKey.PAGE_DOWN.logName)
        assertEquals("beginning-of-buffer", ListKey.BEGINNING.logName)
        assertEquals("set-mark-command", ListKey.SET_MARK.logName)
        assertEquals("kill-ring-save", ListKey.COPY_REGION.logName)
        assertTrue(ListKey.entries.all { it.logName.isNotBlank() })
    }
}
