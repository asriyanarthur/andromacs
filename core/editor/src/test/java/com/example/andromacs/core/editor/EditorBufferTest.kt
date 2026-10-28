package com.example.andromacs.core.editor

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * JVM tests for [EditorBuffer] (S-005 FR-1, T-027).
 *
 * Round-trip assertions compare raw bytes, so BOM/line-ending/final-newline
 * preservation is verified against the real fixtures.
 */
class EditorBufferTest {

    private val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

    @Test
    fun `empty document round-trips`() {
        val buffer = EditorBuffer.fromBytes(byteArrayOf())

        assertEquals(0, buffer.lineCount)
        assertEquals("", buffer.text())
        assertFalse(buffer.endsWithNewline)
        assertFalse(buffer.hadBom)
        assertEquals(LineEnding.LF, buffer.lineEndingStyle)
        assertFalse(buffer.isDirty)
        assertContentEquals(byteArrayOf(), buffer.toBytes())
    }

    @Test
    fun `file with a single newline is one empty line`() {
        val buffer = EditorBuffer.fromText("\n")

        assertEquals(listOf(""), buffer.lines)
        assertTrue(buffer.endsWithNewline)
        assertEquals("\n", buffer.text())
        assertFalse(buffer.isDirty)
    }

    @Test
    fun `LF text with and without final newline round-trips`() {
        val withNewline = EditorBuffer.fromText("a\nb\n")
        assertEquals(listOf("a", "b"), withNewline.lines)
        assertTrue(withNewline.endsWithNewline)
        assertEquals(LineEnding.LF, withNewline.lineEndingStyle)
        assertEquals("a\nb\n", withNewline.text())

        val withoutNewline = EditorBuffer.fromText("a\nb")
        assertFalse(withoutNewline.endsWithNewline)
        assertEquals("a\nb", withoutNewline.text())
    }

    @Test
    fun `all org fixtures round-trip byte-for-byte`() {
        val fixtures = listOf(
            "empty.org",
            "no-final-newline.org",
            "crlf.org",
            "simple.org",
            "todo.org",
            "unicode.org",
            "links-and-blocks.org",
            "nested.org",
            "planning.org",
            "properties.org",
            "large.org",
        )

        for (name in fixtures) {
            val bytes = Files.readAllBytes(FixturePaths.org(name))
            val buffer = EditorBuffer.fromBytes(bytes)
            assertContentEquals(bytes, buffer.toBytes(), name)
            assertFalse(buffer.isDirty, name)
        }
    }

    @Test
    fun `crlf fixture keeps style and line count`() {
        val buffer = EditorBuffer.fromBytes(Files.readAllBytes(FixturePaths.org("crlf.org")))

        assertEquals(LineEnding.CRLF, buffer.lineEndingStyle)
        assertEquals(7, buffer.lineCount)
        assertTrue(buffer.endsWithNewline)
        assertTrue(buffer.text().contains("\r\n"))
        assertFalse(buffer.text().replace("\r\n", "").contains('\n'))
    }

    @Test
    fun `unicode fixture keeps non-ascii content`() {
        val bytes = Files.readAllBytes(FixturePaths.org("unicode.org"))
        val buffer = EditorBuffer.fromBytes(bytes)

        assertTrue(buffer.lines.any { it.contains("Привет") })
        assertContentEquals(bytes, buffer.toBytes())
    }

    @Test
    fun `BOM is detected, hidden from text and restored on write`() {
        val payload = "a\nb".toByteArray(Charsets.UTF_8)
        val original = bom + payload
        val buffer = EditorBuffer.fromBytes(original)

        assertTrue(buffer.hadBom)
        assertEquals("a\nb", buffer.text())
        assertEquals(listOf("a", "b"), buffer.lines)
        assertContentEquals(original, buffer.toBytes())

        val edited = buffer.replaceLine(0, "A")
        assertTrue(edited.hadBom)
        assertContentEquals(bom + "A\nb".toByteArray(Charsets.UTF_8), edited.toBytes())
    }

    @Test
    fun `BOM-only file round-trips`() {
        val buffer = EditorBuffer.fromBytes(bom)

        assertTrue(buffer.hadBom)
        assertEquals(0, buffer.lineCount)
        assertContentEquals(bom, buffer.toBytes())
    }

    @Test
    fun `fromText detects a leading BOM character`() {
        val buffer = EditorBuffer.fromText("\uFEFFa\r\n")

        assertTrue(buffer.hadBom)
        assertEquals("a\r\n", buffer.text())
        assertContentEquals(bom + "a\r\n".toByteArray(Charsets.UTF_8), buffer.toBytes())
    }

    @Test
    fun `mixed line endings round-trip and style comes from the first newline`() {
        val text = "a\r\nb\nc\r\n"
        val buffer = EditorBuffer.fromText(text)

        assertEquals(LineEnding.CRLF, buffer.lineEndingStyle)
        assertEquals(text, buffer.text())
        assertTrue(buffer.endsWithNewline)
    }

    @Test
    fun `replaceLine keeps BOM, style and final newline`() {
        val original = bom + "a\r\nb\r\n".toByteArray(Charsets.UTF_8)
        val buffer = EditorBuffer.fromBytes(original)

        val edited = buffer.replaceLine(1, "B")

        assertEquals("a\r\nB\r\n", edited.text())
        assertContentEquals(bom + "a\r\nB\r\n".toByteArray(Charsets.UTF_8), edited.toBytes())
        assertEquals(LineEnding.CRLF, edited.lineEndingStyle)
        assertTrue(edited.hadBom)
    }

    @Test
    fun `insertLine at end preserves missing or present final newline`() {
        val withoutFinal = EditorBuffer.fromText("a\nb")
        val insertedWithout = withoutFinal.insertLine(2, "c")
        assertEquals("a\nb\nc", insertedWithout.text())
        assertFalse(insertedWithout.endsWithNewline)

        val withFinal = EditorBuffer.fromText("a\nb\n")
        val insertedWith = withFinal.insertLine(2, "c")
        assertEquals("a\nb\nc\n", insertedWith.text())
        assertTrue(insertedWith.endsWithNewline)
    }

    @Test
    fun `insertLine in the middle uses the detected style for new lines`() {
        val buffer = EditorBuffer.fromBytes(Files.readAllBytes(FixturePaths.org("crlf.org")))
        val edited = buffer.insertLine(1, "")

        assertEquals(LineEnding.CRLF, edited.lineEndingStyle)
        assertEquals(8, edited.lineCount)
        assertTrue(edited.text().contains("\r\n\r\n"))
        assertContentEquals(edited.toBytes(), EditorBuffer.fromBytes(edited.toBytes()).toBytes())
    }

    @Test
    fun `deleteLine preserves the document final-newline state`() {
        val noFinal = EditorBuffer.fromText("a\nb").deleteLine(1)
        assertEquals("a", noFinal.text())
        assertFalse(noFinal.endsWithNewline)

        val withFinal = EditorBuffer.fromText("a\nb\n").deleteLine(1)
        assertEquals("a\n", withFinal.text())
        assertTrue(withFinal.endsWithNewline)

        val empty = EditorBuffer.fromText("a\n").deleteLine(0)
        assertEquals("", empty.text())
        assertEquals(0, empty.lineCount)
    }

    @Test
    fun `replaceRange replaces multiple lines and keeps boundary endings`() {
        val buffer = EditorBuffer.fromText("a\nb\nc\nd\n")

        val edited = buffer.replaceRange(1, 3, listOf("B", "C"))

        assertEquals(listOf("a", "B", "C", "d"), edited.lines)
        assertEquals("a\nB\nC\nd\n", edited.text())
        assertEquals(listOf("b", "c"), buffer.range(1, 3))
        assertEquals("b\nc\n", buffer.range(1, 3).joinToString("") { "$it\n" })
    }

    @Test
    fun `replaceRange with no lines deletes the range`() {
        val edited = EditorBuffer.fromText("a\nb\nc").replaceRange(1, 2, emptyList())

        assertEquals(listOf("a", "c"), edited.lines)
        assertEquals("a\nc", edited.text())
    }

    @Test
    fun `line operations reject embedded newlines and invalid ranges`() {
        val buffer = EditorBuffer.fromText("a\nb")

        assertFailsWith<IllegalArgumentException> {
            buffer.replaceLine(0, "x\ny")
        }
        assertFailsWith<IllegalArgumentException> {
            buffer.insertLine(0, "x\ry")
        }
        assertFailsWith<IllegalArgumentException> {
            buffer.replaceRange(-1, 0, emptyList())
        }
        assertFailsWith<IllegalArgumentException> {
            buffer.replaceRange(2, 1, emptyList())
        }
        assertFailsWith<IllegalArgumentException> {
            buffer.deleteLine(2)
        }
    }

    @Test
    fun `dirty follows content, not operation history`() {
        val buffer = EditorBuffer.fromText("a\nb\n")
        assertFalse(buffer.isDirty)

        val changed = buffer.replaceLine(0, "x")
        assertTrue(changed.isDirty)

        val restored = changed.replaceLine(0, "a")
        assertFalse(restored.isDirty)

        val saved = changed.markSaved()
        assertFalse(saved.isDirty)
        assertEquals("x\nb\n", saved.text())

        val afterSave = saved.replaceLine(0, "a")
        assertTrue(afterSave.isDirty)
    }

    @Test
    fun `editable text normalizes CRLF while preserving metadata`() {
        val original = bom + "a\r\nb\r\n".toByteArray(Charsets.UTF_8)
        val buffer = EditorBuffer.fromBytes(original)

        assertEquals("a\nb\n", buffer.editableText())
        assertTrue(buffer.hadBom)
        assertEquals(LineEnding.CRLF, buffer.lineEndingStyle)
    }

    @Test
    fun `withEditableText preserves BOM and style and follows final newline`() {
        val original = bom + "a\r\nb\r\n".toByteArray(Charsets.UTF_8)
        val buffer = EditorBuffer.fromBytes(original)

        val edited = buffer.withEditableText("a\nB\nC")
        assertEquals("a\r\nB\r\nC", edited.text())
        assertFalse(edited.endsWithNewline)
        assertTrue(edited.hadBom)
        assertEquals(LineEnding.CRLF, edited.lineEndingStyle)
        assertContentEquals(bom + "a\r\nB\r\nC".toByteArray(Charsets.UTF_8), edited.toBytes())
    }

    @Test
    fun `withEditableText can add or remove the final newline`() {
        val without = EditorBuffer.fromText("a\nb")
        val added = without.withEditableText("a\nb\n")
        assertEquals("a\nb\n", added.text())
        assertTrue(added.endsWithNewline)

        val with = EditorBuffer.fromText("a\nb\n")
        val removed = with.withEditableText("a\nb")
        assertEquals("a\nb", removed.text())
        assertFalse(removed.endsWithNewline)
    }

    @Test
    fun `editing back to the original editable text is clean`() {
        val buffer = EditorBuffer.fromText("a\nb\n")
        val changed = buffer.withEditableText("a\nB\n")
        assertTrue(changed.isDirty)

        val restored = changed.withEditableText("a\nb\n")
        assertFalse(restored.isDirty)
        assertEquals(buffer.text(), restored.text())
    }

    @Test
    fun `withEditableText normalizes pasted CRLF to the document style`() {
        val buffer = EditorBuffer.fromText("a\nb\n")

        val edited = buffer.withEditableText("a\r\nB\r\n")

        assertEquals("a\nB\n", edited.text())
        assertEquals(LineEnding.LF, edited.lineEndingStyle)
        assertTrue(edited.isDirty)
    }

    @Test
    fun `large fixture loads into lines and round-trips`() {
        val bytes = Files.readAllBytes(FixturePaths.org("large.org"))
        val buffer = EditorBuffer.fromBytes(bytes)

        assertEquals(3_403, buffer.lineCount)
        assertContentEquals(bytes, buffer.toBytes())
        assertFalse(buffer.isDirty)
    }

    @Test
    fun `first newline determines style for insertion`() {
        val buffer = EditorBuffer.fromText("a\nb\r\n")
        assertEquals(LineEnding.LF, buffer.lineEndingStyle)

        val inserted = buffer.insertLine(1, "x")
        assertTrue(inserted.text().contains("a\nx\nb"))
        assertTrue(inserted.text().endsWith("\r\n"))
    }
}
