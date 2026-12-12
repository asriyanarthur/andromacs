package com.example.andromacs.core.editor

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * TC-2 (S-064 §14, T-362): [EditorBuffer.replaceRanges] — one pass,
 * byte-faithful outside edits, separators/BOM/CRLF/final newline preserved,
 * preconditions enforced. Mutation control: exact byte assertions catch a
 * wrong separator source, a lost final newline or an off-by-one remap.
 */
class EditorBufferReplaceRangesTest {

    private val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

    private fun buffer(text: String) = EditorBuffer.fromText(text)

    @Test
    fun `empty edit list returns the same instance`() {
        val b = buffer("a\nb\n")
        assertSame(b, b.replaceRanges(emptyList()))
    }

    @Test
    fun `single insertion mid-line`() {
        val b = buffer("hello world\n")
        val out = b.replaceRanges(listOf(EditorBuffer.RangeEdit(5, 5, " big")))
        assertEquals("hello big world\n", out.editableText())
        assertTrue(out.endsWithNewline)
    }

    @Test
    fun `multiple non-overlapping edits apply in one pass`() {
        val b = buffer("aaa\nbbb\nccc\n")
        val out = b.replaceRanges(
            listOf(
                EditorBuffer.RangeEdit(0, 0, "X"),
                EditorBuffer.RangeEdit(4, 4, "Y"),
                EditorBuffer.RangeEdit(8, 8, "Z"),
            ),
        )
        assertEquals("Xaaa\nYbbb\nZccc\n", out.editableText())
        // One pass: no serialized text built (T-156 seam).
        assertEquals(0, out.textBuildCount)
    }

    @Test
    fun `deletion across lines keeps surrounding separators`() {
        val b = buffer("a\nb\nc\nd\n")
        // Remove "b\nc\n" (offsets 2..6): the \n after a stays, d survives.
        val out = b.replaceRanges(listOf(EditorBuffer.RangeEdit(2, 6, "")))
        assertEquals("a\nd\n", out.editableText())
    }

    @Test
    fun `whole line content deletion keeps its separator`() {
        val b = buffer("a\nb\n")
        // Range covers only "a" (0..1), not its \n → empty first line stays.
        val out = b.replaceRanges(listOf(EditorBuffer.RangeEdit(0, 1, "")))
        assertEquals("\nb\n", out.editableText())
    }

    @Test
    fun `replacement with newlines unfolds into lines`() {
        val b = buffer("start\nend\n")
        val out = b.replaceRanges(listOf(EditorBuffer.RangeEdit(6, 9, "X\nY")))
        assertEquals("start\nX\nY\n", out.editableText())
    }

    @Test
    fun `insertion at point-max after final newline`() {
        val b = buffer("a\n")
        val out = b.replaceRanges(listOf(EditorBuffer.RangeEdit(2, 2, "b")))
        // Final-newline state preserved (replaceRange rule): "a\nb\n".
        assertEquals("a\nb\n", out.editableText())
        assertTrue(out.endsWithNewline)
    }

    @Test
    fun `zero-width empty edit at point-max is identity (M-7 review M85)`() {
        val b = buffer("a\n")
        val out = b.replaceRanges(listOf(EditorBuffer.RangeEdit(2, 2, "")))
        assertSame(b, out)
        assertEquals("a\n", out.editableText())
    }

    @Test
    fun `edit covering the final newline deletes it (m-1 review M85)`() {
        val b = buffer("a\n")
        // DEL на point-max вне mc удаляет финальный newline — паритет.
        val out = b.replaceRanges(listOf(EditorBuffer.RangeEdit(1, 2, "")))
        assertEquals("a", out.editableText())
        assertTrue(!out.endsWithNewline)
    }

    @Test
    fun `edit covering the final newline with trailing newline keeps it (m-1)`() {
        val b = buffer("a\n")
        val out = b.replaceRanges(listOf(EditorBuffer.RangeEdit(1, 2, "x\n")))
        assertEquals("ax\n", out.editableText())
        assertTrue(out.endsWithNewline)
    }

    @Test
    fun `CRLF separators outside edits are byte-preserved`() {
        val bytes = "a\r\nb\r\nc\r\n".toByteArray()
        val b = EditorBuffer.fromBytes(bytes)
        // LF offset 2 = start of line "b"; insert X before it.
        val out = b.replaceRanges(listOf(EditorBuffer.RangeEdit(2, 2, "X")))
        // a/c separators stay CRLF; new content uses style.
        assertContentEquals("a\r\nXb\r\nc\r\n".toByteArray(), out.toBytes())
    }

    @Test
    fun `mixed endings outside edits survive`() {
        val b = EditorBuffer.fromBytes("a\r\nb\nc\r\n".toByteArray())
        val out = b.replaceRanges(listOf(EditorBuffer.RangeEdit(0, 1, "Z")))
        assertContentEquals("Z\r\nb\nc\r\n".toByteArray(), out.toBytes())
    }

    @Test
    fun `BOM preserved across batch edit`() {
        val b = EditorBuffer.fromBytes(bom + "a\nb\n".toByteArray())
        val out = b.replaceRanges(listOf(EditorBuffer.RangeEdit(0, 0, "X")))
        assertTrue(out.hadBom)
        assertContentEquals(bom + "Xa\nb\n".toByteArray(), out.toBytes())
    }

    @Test
    fun `missing final newline stays missing`() {
        val b = buffer("a\nb")
        val out = b.replaceRanges(listOf(EditorBuffer.RangeEdit(0, 0, "X")))
        assertEquals("Xa\nb", out.editableText())
        assertTrue(!out.endsWithNewline)
    }

    @Test
    fun `adjacent ranges are allowed`() {
        val b = buffer("abcd\n")
        val out = b.replaceRanges(
            listOf(
                EditorBuffer.RangeEdit(1, 2, "X"),
                EditorBuffer.RangeEdit(2, 3, "Y"),
            ),
        )
        assertEquals("aXYd\n", out.editableText())
    }

    @Test
    fun `unsorted ranges throw`() {
        val b = buffer("abcd\n")
        assertFailsWith<IllegalArgumentException> {
            b.replaceRanges(
                listOf(
                    EditorBuffer.RangeEdit(3, 3, "Y"),
                    EditorBuffer.RangeEdit(1, 1, "X"),
                ),
            )
        }
    }

    @Test
    fun `overlapping ranges throw`() {
        val b = buffer("abcd\n")
        assertFailsWith<IllegalArgumentException> {
            b.replaceRanges(
                listOf(
                    EditorBuffer.RangeEdit(1, 3, "X"),
                    EditorBuffer.RangeEdit(2, 4, "Y"),
                ),
            )
        }
    }

    @Test
    fun `identical ranges throw — caller deduplicates`() {
        val b = buffer("abcd\n")
        assertFailsWith<IllegalArgumentException> {
            b.replaceRanges(
                listOf(
                    EditorBuffer.RangeEdit(2, 2, "X"),
                    EditorBuffer.RangeEdit(2, 2, "X"),
                ),
            )
        }
    }

    @Test
    fun `out of bounds range throws`() {
        val b = buffer("ab\n")
        assertFailsWith<IllegalArgumentException> {
            b.replaceRanges(listOf(EditorBuffer.RangeEdit(0, 99, "X")))
        }
        assertFailsWith<IllegalArgumentException> {
            b.replaceRanges(listOf(EditorBuffer.RangeEdit(-1, 0, "X")))
        }
    }

    @Test
    fun `empty document insertion`() {
        val b = EditorBuffer.fromText("")
        val out = b.replaceRanges(listOf(EditorBuffer.RangeEdit(0, 0, "new")))
        assertEquals("new", out.editableText())
    }

    @Test
    fun `empty document — final newline follows the inserted text`() {
        // T-386: a document without lines has no final-newline state to keep,
        // so the text decides exactly as `withEditableText` does. Before, the
        // trailing separator was swallowed (Enter on a new file did nothing).
        val empty = EditorBuffer.fromText("")
        val enter = empty.replaceRanges(listOf(EditorBuffer.RangeEdit(0, 0, "\n")))
        assertEquals("\n", enter.editableText())
        assertTrue(enter.endsWithNewline)
        val block = empty.replaceRanges(listOf(EditorBuffer.RangeEdit(0, 0, "X\nY\n")))
        assertEquals("X\nY\n", block.editableText())
        assertTrue(block.endsWithNewline)
        val unterminated = empty.replaceRanges(listOf(EditorBuffer.RangeEdit(0, 0, "X\nY")))
        assertEquals("X\nY", unterminated.editableText())
        assertTrue(!unterminated.endsWithNewline)
    }

    @Test
    fun `text ending with a line break appended to a document without one ends the document with it`() {
        // T-386: at the end of the document the final newline follows the text,
        // and the flag says what the bytes say.
        val out = EditorBuffer.fromText("a").replaceRanges(listOf(EditorBuffer.RangeEdit(1, 1, "X\n")))
        assertEquals("aX\n", out.editableText())
        assertTrue(out.endsWithNewline)
        assertEquals("aX\n", String(out.toBytes()))
    }

    @Test
    fun `deleting through the end keeps the line break before it`() {
        // T-386: the result used to keep a phantom empty line without an
        // ending — same bytes, but `endsWithNewline` was false and the next
        // insertion at the end did not open a new last line.
        val deleted = EditorBuffer.fromText("* Head\nSECRET\nbody\n* Tail\n")
            .replaceRanges(listOf(EditorBuffer.RangeEdit(14, 26, "")))
        assertEquals("* Head\nSECRET\n", deleted.editableText())
        assertContentEquals("* Head\nSECRET\n".toByteArray(), deleted.toBytes())
        assertEquals(2, deleted.lineCount)
        assertTrue(deleted.endsWithNewline)
        // The same text loaded from disk behaves the same way.
        val loaded = EditorBuffer.fromBytes(deleted.toBytes())
        val typed = "* Head\nSECRET\nZ\n"
        assertEquals(typed, deleted.replaceRanges(listOf(EditorBuffer.RangeEdit(14, 14, "Z"))).editableText())
        assertEquals(typed, loaded.replaceRanges(listOf(EditorBuffer.RangeEdit(14, 14, "Z"))).editableText())
    }

    @Test
    fun `a trailing empty line without an ending edits like the terminated form`() {
        // T-386 (review MIN-3): the line API can leave `["a", ""]` + `[LF, null]`,
        // which renders as "a\n". An insertion at the virtual end used to drop
        // the line break there, while the terminated form kept it.
        val phantom = EditorBuffer.fromText("a").insertLine(1, "")
        assertEquals("a\n", phantom.editableText())
        assertTrue(!phantom.endsWithNewline)
        val canonical = EditorBuffer.fromText("a\n")
        val edits = listOf(
            EditorBuffer.RangeEdit(2, 2, "X"),
            EditorBuffer.RangeEdit(2, 2, "X\nY"),
            EditorBuffer.RangeEdit(1, 2, ""),
            EditorBuffer.RangeEdit(0, 2, "replacement"),
            EditorBuffer.RangeEdit(0, 0, ">"),
        )
        for (edit in edits) {
            val expected = canonical.replaceRanges(listOf(edit))
            val out = phantom.replaceRanges(listOf(edit))
            assertEquals(expected.editableText(), out.editableText(), "$edit")
            assertContentEquals(expected.toBytes(), out.toBytes(), "$edit")
            assertEquals(expected.endsWithNewline, out.endsWithNewline, "$edit")
        }
        // The line-ending style, the BOM and the dirty baseline are those of the buffer.
        val crlfPhantom = EditorBuffer.fromBytes(bom + "a\r\nb".toByteArray()).insertLine(2, "")
        assertEquals("a\nb\n", crlfPhantom.editableText())
        val out = crlfPhantom.replaceRanges(listOf(EditorBuffer.RangeEdit(4, 4, "X")))
        assertContentEquals(bom + "a\r\nb\r\nX\r\n".toByteArray(), out.toBytes())
        assertTrue(out.endsWithNewline)
        assertTrue(out.isDirty)
        // A zero-width empty edit is still the identity: no form is materialized.
        assertSame(phantom, phantom.replaceRanges(listOf(EditorBuffer.RangeEdit(2, 2, ""))))
    }

    @Test
    fun `replaceRanges does not serialize the buffer it is called on`() {
        // The seam has to be read on the instance the edit was applied to.
        val text = "line of text that is long enough to matter\n".repeat(20_000)
        val before = EditorBuffer.fromText(text)
        val after = before.replaceRanges(listOf(EditorBuffer.RangeEdit(500_100, 500_100, "X")))
        assertEquals(0, before.textBuildCount, "the edited buffer was serialized")
        assertEquals(0, after.textBuildCount, "the new buffer was serialized")
        assertEquals("X", after.text().substring(500_100, 500_101))
    }

    @Test
    fun `bytes outside edits are identical — large doc`() {
        val lines = List(500) { "line $it payload" }
        val b = buffer(lines.joinToString("\n") + "\n")
        val original = b.toBytes()
        // Edit only line 250: insert a marker at its start.
        val offset = lines.take(250).sumOf { it.length + 1 }
        val out = b.replaceRanges(listOf(EditorBuffer.RangeEdit(offset, offset, ">>")))
        val expected = String(original).replaceFirst("line 250 payload", ">>line 250 payload")
        assertContentEquals(expected.toByteArray(), out.toBytes())
    }
}