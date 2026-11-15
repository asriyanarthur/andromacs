package com.example.andromacs.core.editor

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

/** Pure headline keyword editing (S-037 FR-T3, T-203). */
class TodoKeywordEditTest {

    private val document = """
        * TODO Project main :work:
        body line with TODO inside
        ** DONE Subtask
        ** WAITING Other [#B] :tag:
    """.trimIndent() + "\n"

    private fun buffer() = EditorBuffer.fromText(document)

    private fun edit(text: String, target: TodoTarget, next: String?): TodoEditResult =
        TodoKeywordEdit.apply(EditorBuffer.fromText(text), target, next)

    private fun edited(text: String, target: TodoTarget, next: String?): String =
        assertIs<TodoEditResult.Success>(edit(text, target, next)).buffer.text()

    @Test
    fun `replaces the keyword on the headline line only`() {
        val result = assertIs<TodoEditResult.Success>(
            TodoKeywordEdit.apply(buffer(), TodoTarget(0, "TODO"), "NEXT"),
        )

        assertEquals(
            document.replaceFirst("* TODO Project main", "* NEXT Project main"),
            result.buffer.text(),
        )
        // Bytes outside the heading line are untouched (identical tail).
        assertEquals(
            document.substringAfter("\n"),
            result.buffer.text().substringAfter("\n"),
        )
        assertEquals(document.length, result.buffer.text().length)
    }

    @Test
    fun `inserts the keyword before a priority cookie`() {
        assertEquals("* TODO [#A] Title\n", edited("* [#A] Title\n", TodoTarget(0, null), "TODO"))
        assertEquals(
            "** NEXT [#A] Build :work:\n",
            edited("** [#A] Build :work:\n", TodoTarget(0, null), "NEXT"),
        )
    }

    @Test
    fun `inserts the keyword after the stars when there is none`() {
        assertEquals("* TODO Title :tag:\n", edited("* Title :tag:\n", TodoTarget(0, null), "TODO"))
    }

    @Test
    fun `removes the keyword together with one separator`() {
        assertEquals(
            document.replaceFirst("* TODO Project main :work:", "* Project main :work:"),
            edited(document, TodoTarget(0, "TODO"), null),
        )
        assertEquals(
            document.replaceFirst("** WAITING Other [#B] :tag:", "** Other [#B] :tag:"),
            edited(document, TodoTarget(3, "WAITING"), null),
        )
    }

    @Test
    fun `removal does not leave double spaces`() {
        assertEquals("* Fix it\n", edited("* TODO  Fix it\n", TodoTarget(0, "TODO"), null))
        assertEquals("* Fix it\n", edited("* TODO Fix it\n", TodoTarget(0, "TODO"), null))
    }

    @Test
    fun `matches the current keyword case-insensitively and writes the given spelling`() {
        val doc = "* todo fix it\n"

        assertEquals("* NEXT fix it\n", edited(doc, TodoTarget(0, "TODO"), "NEXT"))
    }

    @Test
    fun `removes the keyword but keeps priority and tags`() {
        assertEquals(
            "** [#B] Wait here :a:b:\n",
            edited("** WAITING [#B] Wait here :a:b:\n", TodoTarget(0, "WAITING"), null),
        )
    }

    @Test
    fun `reports HeadlineMissing outside the buffer or on a non-headline line`() {
        assertEquals(
            TodoEditResult.HeadlineMissing,
            TodoKeywordEdit.apply(buffer(), TodoTarget(99, "TODO"), "NEXT"),
        )
        assertEquals(
            TodoEditResult.HeadlineMissing,
            TodoKeywordEdit.apply(buffer(), TodoTarget(1, null), "TODO"),
        )
        assertEquals(
            TodoEditResult.HeadlineMissing,
            TodoKeywordEdit.apply(EditorBuffer.fromText(""), TodoTarget(0, null), "TODO"),
        )
    }

    @Test
    fun `reports MalformedHeadline when the current keyword is not on the line`() {
        assertEquals(
            TodoEditResult.MalformedHeadline,
            edit("* Just a title\n", TodoTarget(0, "TODO"), "NEXT"),
        )
        // A longer token that merely starts the same is not the keyword.
        assertEquals(
            TodoEditResult.MalformedHeadline,
            edit("* TODOLIST item\n", TodoTarget(0, "TODO"), "NEXT"),
        )
    }

    @Test
    fun `keeps the document bytes including CRLF separators`() {
        val crlf = "* TODO A\r\nbody\r\n** DONE B\r\n"

        val result = assertIs<TodoEditResult.Success>(
            edit(crlf, TodoTarget(0, "TODO"), "CANCELLED"),
        )

        assertEquals("* CANCELLED A\r\nbody\r\n** DONE B\r\n", result.buffer.text())
        assertContentEquals(
            "* CANCELLED A\r\nbody\r\n** DONE B\r\n".toByteArray(),
            result.buffer.toBytes(),
        )
    }

    @Test
    fun `writing the same keyword is a no-op`() {
        val original = buffer()

        val result = assertIs<TodoEditResult.Success>(
            TodoKeywordEdit.apply(original, TodoTarget(0, "TODO"), "TODO"),
        )

        assertSame(original, result.buffer)
    }
}
