package com.example.andromacs.core.editor

import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Capture template model, validation, rendering and storage codec (T-054). */
class CaptureTemplateTest {

    private val timestamp = LocalDateTime.of(2026, 10, 29, 14, 5, 33)

    @Test
    fun `default template is the inbox`() {
        val template = CaptureTemplates.default()

        assertEquals(CaptureTemplates.DEFAULT_ID, template.id)
        assertEquals("inbox.org", template.targetFile)
        assertEquals("%t", template.headline)
        assertEquals(CaptureTemplateValidation.Valid, CaptureTemplates.validate(template))
    }

    @Test
    fun `renders time placeholders and note`() {
        val template = CaptureTemplate(
            id = "meeting",
            name = "Meeting",
            targetFile = "work.org",
            headline = "Meeting %T at %U",
            body = "created %t",
        )

        val rendered = CaptureTemplates.render(template, timestamp, note = "Discuss roadmap")

        assertEquals("Meeting 2026-10-29 at 14:05", rendered.headline)
        assertEquals("created 2026-10-29T14:05:33\n\nDiscuss roadmap", rendered.body)
    }

    @Test
    fun `todo and tags are part of the headline`() {
        val template = CaptureTemplate(
            id = "task",
            name = "Task",
            targetFile = "notes.org",
            headline = "Task %T",
            todoKeyword = "TODO",
            tags = listOf("work", ":home:", " "),
        )

        val rendered = CaptureTemplates.render(template, timestamp)

        assertEquals("TODO Task 2026-10-29 :work:home:", rendered.headline)
        assertEquals("", rendered.body)
    }

    @Test
    fun `percent escapes and unknown placeholders are literal`() {
        val template = CaptureTemplate(
            id = "x",
            name = "X",
            targetFile = "x.org",
            headline = "100%% done",
            body = "expr %(foo) unknown %x",
        )

        val rendered = CaptureTemplates.render(template, timestamp)

        assertEquals("100% done", rendered.headline)
        assertEquals("expr %(foo) unknown %x", rendered.body)
    }

    @Test
    fun `cursor marker is removed and empty title falls back to timestamp`() {
        val template = CaptureTemplate(
            id = "x",
            name = "X",
            targetFile = "x.org",
            headline = "%?",
            body = "before %? after",
        )

        val rendered = CaptureTemplates.render(template, timestamp)

        assertEquals("2026-10-29T14:05:33", rendered.headline)
        assertEquals("before  after", rendered.body)
    }

    @Test
    fun `validation rejects unsafe targets and broken fields`() {
        val valid = CaptureTemplates.default()
        fun invalidWith(transform: (CaptureTemplate) -> CaptureTemplate) =
            captureReason(transform(valid))

        assertEquals(
            CaptureTemplateValidation.Reason.EMPTY_ID,
            invalidWith { it.copy(id = " ") },
        )
        assertEquals(
            CaptureTemplateValidation.Reason.EMPTY_NAME,
            invalidWith { it.copy(name = "") },
        )
        assertEquals(
            CaptureTemplateValidation.Reason.EMPTY_HEADLINE,
            invalidWith { it.copy(headline = "  ") },
        )
        listOf("/abs.org", "../x.org", "a/../b.org", "~", "a\\b.org", "a//b.org").forEach {
            assertEquals(
                CaptureTemplateValidation.Reason.UNSAFE_TARGET,
                invalidWith { template -> template.copy(targetFile = it) },
                it,
            )
        }
        listOf("a b", "a:b", "").forEach { tag ->
            assertEquals(
                CaptureTemplateValidation.Reason.INVALID_TAG,
                invalidWith { template -> template.copy(tags = listOf(tag)) },
                tag,
            )
        }
    }

    @Test
    fun `safe relative targets are accepted`() {
        listOf("inbox.org", "notes/a.org", "a-b_c.org").forEach { path ->
            assertTrue(CaptureTemplates.isSafeRelativePath(path), path)
        }
    }

    @Test
    fun `codec round trips unicode and special characters`() {
        val templates = listOf(
            CaptureTemplates.default(),
            CaptureTemplate(
                id = "t-1",
                name = "Заметки \"quoted\"",
                targetFile = "notes/дневник.org",
                headline = "Запись %T",
                todoKeyword = "NEXT",
                tags = listOf("дом", "идея"),
                body = "line1\nline2\twith tab\\and slash",
            ),
        )

        val encoded = CaptureTemplateCodec.encode(templates)

        assertEquals(templates, CaptureTemplateCodec.decode(encoded))
    }

    @Test
    fun `codec tolerates empty and corrupt values`() {
        assertEquals(emptyList(), CaptureTemplateCodec.decode(null))
        assertEquals(emptyList(), CaptureTemplateCodec.decode(""))
        assertEquals(emptyList(), CaptureTemplateCodec.decode("not json"))
        assertEquals(emptyList(), CaptureTemplateCodec.decode("[{\"id\":\"x\"}]"))
        assertEquals(emptyList(), CaptureTemplateCodec.decode("[] trailing"))
        assertIs<List<CaptureTemplate>>(CaptureTemplateCodec.decode("[]"))
    }

    @Test
    fun `appendEntry writes heading and optional body`() {
        val created = CaptureFormat.appendEntry(null, "TODO Task", "body")
        assertEquals("* TODO Task\nbody\n", String(created))

        val headingOnly = CaptureFormat.appendEntry(null, "Title", "")
        assertEquals("* Title\n", String(headingOnly))

        val existing = "* Old\nbody\n".toByteArray()
        val appended = CaptureFormat.appendEntry(existing, "New", "text")
        assertEquals("* Old\nbody\n\n* New\ntext\n", String(appended))
    }

    @Test
    fun `appendEntry keeps CRLF and BOM`() {
        val existing = "\uFEFF* Old\r\n".toByteArray()
        val appended = CaptureFormat.appendEntry(existing, "New", "text")

        assertEquals("\uFEFF* Old\r\n\r\n* New\r\ntext\r\n", String(appended))
    }

    private fun captureReason(template: CaptureTemplate): CaptureTemplateValidation.Reason =
        assertIs<CaptureTemplateValidation.Invalid>(CaptureTemplates.validate(template)).reason
}
