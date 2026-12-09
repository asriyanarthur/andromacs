package com.example.andromacs.core.editor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * JVM tests for [ListBuffer] (S-061 TC-1/TC-2, T-351): coordinate mapping,
 * clamping and region text across line boundaries.
 */
class ListBufferTest {

    private val samples = listOf(
        ListBuffer(emptyList()),
        ListBuffer(listOf("")),
        ListBuffer(listOf("one")),
        ListBuffer(listOf("one", "two", "three")),
        ListBuffer(listOf("", "", "")),
        ListBuffer(listOf("a", "", "bb", "")),
        ListBuffer(listOf("заметка", "вторая строка", "x")),
        ListBuffer(List(50) { "line $it with some text" }),
    )

    @Test
    fun `offset and position are inverse on every reachable offset`() {
        for (buffer in samples) {
            for (offset in 0..buffer.length) {
                val position = buffer.positionOf(offset)
                assertEquals(
                    offset,
                    buffer.offsetOf(position.row, position.col),
                    "offset $offset of ${buffer.lines}",
                )
            }
        }
    }

    @Test
    fun `every line start and end maps to its row`() {
        for (buffer in samples) {
            var at = 0
            for (row in buffer.lines.indices) {
                assertEquals(row, buffer.rowOf(at))
                assertEquals(ListBuffer.Position(row, 0), buffer.positionOf(at))
                val end = at + buffer.lines[row].length
                assertEquals(ListBuffer.Position(row, buffer.lines[row].length), buffer.positionOf(end))
                at = end + 1
            }
        }
    }

    @Test
    fun `coordinates and offsets are clamped`() {
        val buffer = ListBuffer(listOf("ab", "cd"))
        assertEquals(0, buffer.offsetOf(-3, -3))
        assertEquals(buffer.length, buffer.offsetOf(99, 99))
        assertEquals(ListBuffer.Position(1, 2), buffer.positionOf(99))
        assertEquals(ListBuffer.Position(0, 0), buffer.positionOf(-5))
        assertEquals(0, ListBuffer(emptyList()).offsetOf(4, 4))
        assertEquals(ListBuffer.Position(0, 0), ListBuffer(emptyList()).positionOf(3))
    }

    @Test
    fun `region text across lines keeps the separators`() {
        val buffer = ListBuffer(listOf("one", "two", "three"))
        // From the middle of row 0 to the middle of row 2.
        val from = buffer.offsetOf(0, 1)
        val to = buffer.offsetOf(2, 2)
        assertEquals("ne\ntwo\nth", buffer.text(from, to))
        // Whole buffer.
        assertEquals("one\ntwo\nthree", buffer.text(0, buffer.length))
        // Reversed bounds are ordered, out-of-range bounds are clamped.
        assertEquals("ne\ntwo\nth", buffer.text(to, from))
        assertEquals("one\ntwo\nthree", buffer.text(-4, 99))
        assertEquals("", buffer.text(2, 2))
    }

    @Test
    fun `the last line has no trailing separator`() {
        val buffer = ListBuffer(listOf("a", "b"))
        assertEquals(3, buffer.length)
        assertEquals(ListBuffer.Position(1, 1), buffer.positionOf(buffer.length))
        assertEquals("a\nb", buffer.text(0, buffer.length))
    }

    @Test
    fun `line lengths and counts follow the lines`() {
        val buffer = ListBuffer(listOf("ab", "", "cde"))
        assertEquals(3, buffer.lineCount)
        assertEquals(2, buffer.lineLength(0))
        assertEquals(0, buffer.lineLength(1))
        assertEquals(3, buffer.lineLength(2))
        assertEquals(0, ListBuffer(emptyList()).lineCount)
        assertTrue(ListBuffer(emptyList()).text.isEmpty())
    }

    @Test
    fun `line length of an empty buffer is zero for any row`() {
        // T-353 (наблюдение ревью T-352): кламп не должен индексировать пустой список.
        val empty = ListBuffer(emptyList())
        assertEquals(0, empty.lineLength(0))
        assertEquals(0, empty.lineLength(-2))
        assertEquals(0, empty.lineLength(7))
        assertEquals(0, ListBuffer(listOf("ab", "")).lineLength(9))
    }
}
