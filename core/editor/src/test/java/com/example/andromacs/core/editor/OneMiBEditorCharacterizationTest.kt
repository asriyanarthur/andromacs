package com.example.andromacs.core.editor

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pre-projection characterization of S-066/T-383 on a synthetic document larger
 * than 1 MiB. No wall-clock assertions: the emulator/device budgets are measured
 * by the spike and final gate. Here the document-wide invariants are deterministic.
 */
class OneMiBEditorCharacterizationTest {

    private data class Sample(
        val lines: List<String>,
        val separator: String,
        val bom: Boolean,
        val finalNewline: Boolean,
    ) {
        fun bytes(lines: List<String> = this.lines): ByteArray {
            val text = lines.joinToString(
                separator = separator,
                postfix = if (finalNewline) separator else "",
            )
            val content = text.toByteArray(Charsets.UTF_8)
            if (!bom) return content
            return byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + content
        }
    }

    private fun sample(separator: String, bom: Boolean, finalNewline: Boolean): Sample {
        val payload = "x".repeat(72)
        val lines = List(12_000) { index -> "* TODO item %05d %s".format(index, payload) }
        return Sample(lines, separator, bom, finalNewline).also {
            assertTrue(it.bytes().size > 1024 * 1024, "characterization input must exceed 1 MiB")
        }
    }

    @Test
    fun `one MiB window edit is byte faithful and document undo redo stays coherent`() {
        for (sample in listOf(
            sample(separator = "\n", bom = false, finalNewline = true),
            sample(separator = "\r\n", bom = true, finalNewline = false),
        )) {
            val originalBytes = sample.bytes()
            val original = EditorBuffer.fromBytes(originalBytes)
            assertContentEquals(originalBytes, original.toBytes())
            assertEquals(sample.bom, original.hadBom)
            assertEquals(sample.finalNewline, original.endsWithNewline)
            assertFalse(original.isDirty)
            val textBuildsBeforeWindow = original.textBuildCount

            val window = EditorWindow(5_000, 5_100)
            val edit = original.replaceWindowEditPreservingEndings(
                window,
                "EDITED one\nEDITED two\n",
            )
            val expectedLines = sample.lines.toMutableList().apply {
                subList(window.startLine, window.endExclusive).clear()
                addAll(window.startLine, listOf("EDITED one", "EDITED two"))
            }
            val expectedBytes = sample.bytes(expectedLines)

            assertEquals(EditorWindow(5_000, 5_002), edit.window)
            assertContentEquals(expectedBytes, edit.buffer.toBytes())
            assertEquals(sample.bom, edit.buffer.hadBom)
            assertEquals(sample.finalNewline, edit.buffer.endsWithNewline)
            assertTrue(edit.buffer.isDirty)
            assertEquals(
                textBuildsBeforeWindow,
                original.textBuildCount,
                "window read/edit serialized the source document",
            )

            val history = EditHistory(original)
            history.record(edit.buffer)
            assertContentEquals(originalBytes, checkNotNull(history.undo()).toBytes())
            assertContentEquals(expectedBytes, checkNotNull(history.redo()).toBytes())
            assertFalse(history.markSaved().isDirty)
        }
    }

    @Test
    fun `one MiB window edit stays inside requested bounds and preserves outer lines`() {
        val sample = sample(separator = "\n", bom = false, finalNewline = true)
        val original = EditorBuffer.fromBytes(sample.bytes())
        val bounds = EditorWindow(7_000, 7_400)
        val editWindow = EditorWindow(7_100, 7_200)
        val before = original.windowText(editWindow)
        val edit = original.replaceWindowEditPreservingEndings(
            editWindow,
            before.replaceFirst("item", "changed"),
        )

        val expectedLines = sample.lines.toMutableList().apply {
            this[7_100] = this[7_100].replaceFirst("item", "changed")
        }
        assertContentEquals(sample.bytes(expectedLines), edit.buffer.toBytes())
        assertEquals(sample.lines.take(7_100), edit.buffer.lines.take(7_100))
        assertEquals(
            sample.lines.subList(7_200, sample.lines.size),
            edit.buffer.lines.subList(7_200, edit.buffer.lineCount),
        )
        assertTrue(edit.window.startLine >= bounds.startLine)
        assertTrue(edit.window.endExclusive <= bounds.endExclusive)
    }
}
