package com.example.andromacs.core.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * JVM tests of [HeadingAtCursor] (S-038 TC-9, ред. M53, T-235): the headline
 * under the editor cursor, resolved over the whole buffer.
 */
class HeadingAtCursorTest {

    private val buffer = EditorBuffer.fromText(
        "#+TITLE: Demo\n" +
            "\n" +
            "* TODO First task\n" +
            "SCHEDULED: <2026-11-20 Fri>\n" +
            "  Body of the first task.\n" +
            "\n" +
            "** DONE Child\n" +
            "   Child body.\n" +
            "* Second task\n",
    )

    @Test
    fun `cursor on the headline resolves to that headline`() {
        assertEquals(2, HeadingAtCursor.find(buffer, 2))
        assertEquals(6, HeadingAtCursor.find(buffer, 6))
        assertEquals(8, HeadingAtCursor.find(buffer, 8))
    }

    @Test
    fun `cursor in the body resolves to the headline above`() {
        assertEquals(2, HeadingAtCursor.find(buffer, 4))
        // A blank line still belongs to the subtree above it.
        assertEquals(2, HeadingAtCursor.find(buffer, 5))
        assertEquals(6, HeadingAtCursor.find(buffer, 7))
    }

    @Test
    fun `cursor on the planning line resolves to its headline`() {
        assertEquals(2, HeadingAtCursor.find(buffer, 3))
    }

    @Test
    fun `cursor before the first headline resolves to null`() {
        assertNull(HeadingAtCursor.find(buffer, 0))
        assertNull(HeadingAtCursor.find(buffer, 1))
    }

    @Test
    fun `a document without headlines resolves to null`() {
        val plain = EditorBuffer.fromText("Just text\nMore text\n")
        assertNull(HeadingAtCursor.find(plain, 0))
        assertNull(HeadingAtCursor.find(plain, 1))
    }

    @Test
    fun `an empty buffer resolves to null`() {
        assertNull(HeadingAtCursor.find(EditorBuffer.fromText(""), 0))
    }

    @Test
    fun `stars without a following space are not a headline`() {
        val bold = EditorBuffer.fromText("*not a headline*\n** \n")
        assertNull(HeadingAtCursor.find(bold, 0))
        // `** ` (stars + space, empty title) is a headline shape.
        assertEquals(1, HeadingAtCursor.find(bold, 1))
    }

    @Test
    fun `an out-of-range cursor line is clamped to the buffer edges`() {
        assertEquals(8, HeadingAtCursor.find(buffer, 999))
        assertNull(HeadingAtCursor.find(buffer, -5))
    }

    @Test
    fun `CRLF lines resolve like LF lines`() {
        val crlf = EditorBuffer.fromText(
            "* TODO First\r\nSCHEDULED: <2026-11-20 Fri>\r\nbody\r\n",
        )
        assertEquals(0, HeadingAtCursor.find(crlf, 0))
        assertEquals(0, HeadingAtCursor.find(crlf, 1))
        assertEquals(0, HeadingAtCursor.find(crlf, 2))
    }

    @Test
    fun `a BOM does not hide the first headline`() {
        val bom = EditorBuffer.fromText("\uFEFF* TODO First\nbody\n")
        assertEquals(0, HeadingAtCursor.find(bom, 0))
        assertEquals(0, HeadingAtCursor.find(bom, 1))
    }

    @Test
    fun `the scan stops at the nearest headline, not the top-level one`() {
        // Cursor in the child body → the child headline (line 6), not line 2.
        assertEquals(6, HeadingAtCursor.find(buffer, 7))
    }
}
