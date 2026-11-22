package com.example.andromacs.feature.agenda

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import com.example.andromacs.core.parser.AgendaDateKind
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.OrgFace
import com.example.andromacs.ui.theme.LightOrgFaces
import com.example.andromacs.ui.theme.spanStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Emacs-like agenda row (S-031 FR-C2/C3, FR-D1; T-173): the pure builder of
 * [AgendaRowText] renders the category prefix, keyword faces, inline title
 * faces, the overdue tag and the tags tail; the layout itself is Compose-only.
 */
class AgendaRowTextTest {

    private val faces = LightOrgFaces
    private val today = LocalDate.of(2026, 11, 15)

    private fun entry(
        headline: String = "Task",
        filePath: String = "notes.org",
        dueDate: LocalDate? = null,
        keyword: String? = "TODO",
        isOverdue: Boolean = false,
        tags: List<String> = emptyList(),
        dateKind: AgendaDateKind? = null,
        priority: String? = null,
        isDone: Boolean = false,
    ) = AgendaEntry(
        headline = headline,
        filePath = filePath,
        startLine = 1,
        dueDate = dueDate,
        todoKeyword = keyword,
        isOverdue = isOverdue,
        isToday = false,
        isThisWeek = false,
        tags = tags,
        dateKind = dateKind,
        priority = priority,
        isDone = isDone,
    )

    private fun row(entry: AgendaEntry): AnnotatedString = AgendaRowText.row(entry, today, faces)

    private fun AnnotatedString.assertSpan(start: Int, end: Int, style: SpanStyle) {
        val found = spanStyles.any { range ->
            range.start == start && range.end == end && range.item == style
        }
        assertTrue(
            "span [$start,$end) with $style not found in " +
                "${spanStyles.map { "${it.start}-${it.end}:${it.item}" }}",
            found,
        )
    }

    private fun AnnotatedString.styleAt(offset: Int): SpanStyle? =
        spanStyles.lastOrNull { offset >= it.start && offset < it.end }?.item

    // ------------------------------------------------------------------
    // Category prefix
    // ------------------------------------------------------------------

    @Test
    fun `category is the file name without org and carries the muted structure face`() {
        val text = row(entry(filePath = "/org/work/notes.org"))
        assertEquals("notes: TODO Task", text.text)
        text.assertSpan(0, "notes: ".length, AgendaRowText.categoryStyle(faces))
    }

    @Test
    fun `category of a path without a dot-org suffix is kept as is`() {
        assertEquals("notes", AgendaRowText.categoryOf("notes.org"))
        assertEquals("notes", AgendaRowText.categoryOf("a/b/notes.org"))
        assertEquals("notes", AgendaRowText.categoryOf("notes"))
    }

    // ------------------------------------------------------------------
    // Keyword faces (FR-C2)
    // ------------------------------------------------------------------

    @Test
    fun `active keyword is painted with TODO_KEYWORD`() {
        val text = row(entry(headline = "Task", keyword = "NEXT"))
        val start = text.text.indexOf("NEXT")
        text.assertSpan(start, start + "NEXT".length, faces.spanStyle(OrgFace.TODO_KEYWORD))
    }

    @Test
    fun `done keyword and its title are painted with the done faces`() {
        val text = row(entry(headline = "Task", keyword = "DONE", isDone = true))
        val keywordStart = text.text.indexOf("DONE")
        text.assertSpan(keywordStart, keywordStart + 4, faces.spanStyle(OrgFace.DONE_KEYWORD))
        val titleStart = text.text.indexOf("Task")
        text.assertSpan(titleStart, titleStart + 4, faces.spanStyle(OrgFace.HEADLINE_DONE))
    }

    /**
     * T-232 (S-021 FR-5/FR-7 ред. M50): the done style is the per-file flag of
     * the entry, not a global keyword set — CANCEL done per its file is grey,
     * CANCELLED active per its file keeps the TODO face.
     */
    @Test
    fun `the done style follows the per-file isDone flag of the entry`() {
        val cancel = row(entry(headline = "Task", keyword = "CANCEL", isDone = true))
        val cancelStart = cancel.text.indexOf("CANCEL")
        cancel.assertSpan(cancelStart, cancelStart + 6, faces.spanStyle(OrgFace.DONE_KEYWORD))

        val cancelled = row(entry(headline = "Task", keyword = "CANCELLED", isDone = false))
        val cancelledStart = cancelled.text.indexOf("CANCELLED")
        cancelled.assertSpan(cancelledStart, cancelledStart + 9, faces.spanStyle(OrgFace.TODO_KEYWORD))
        val titleStart = cancelled.text.indexOf("Task")
        assertTrue(
            "an active CANCELLED task must not get the done title colour",
            cancelled.spanStyles.none { it.start == titleStart && it.end == titleStart + 4 },
        )
    }

    @Test
    fun `an active title has no base colour`() {
        val text = row(entry(headline = "Task", keyword = "TODO"))
        val titleStart = text.text.indexOf("Task")
        assertTrue(
            "the title of an active task must not be painted",
            text.spanStyles.none { it.start == titleStart && it.end == titleStart + 4 },
        )
    }

    @Test
    fun `a task without a keyword has no keyword segment`() {
        val text = row(entry(headline = "Task", keyword = null))
        assertEquals("notes: Task", text.text)
        assertTrue(text.spanStyles.none { it.item == faces.spanStyle(OrgFace.TODO_KEYWORD) })
    }

    // ------------------------------------------------------------------
    // Title inline faces
    // ------------------------------------------------------------------

    @Test
    fun `inline emphasis of the title is painted on top`() {
        val text = row(entry(headline = "Fix *bold* thing"))
        val start = text.text.indexOf("bold")
        text.assertSpan(start, start + 4, faces.spanStyle(OrgFace.BOLD))
    }

    // ------------------------------------------------------------------
    // Overdue tags (FR-D1)
    // ------------------------------------------------------------------

    @Test
    fun `overdue scheduled entry gets the SCHED tag`() {
        val text = row(
            entry(
                dueDate = LocalDate.of(2026, 11, 12),
                isOverdue = true,
                dateKind = AgendaDateKind.SCHEDULED,
            ),
        )
        assertTrue(text.text, text.text.endsWith("  Sched. 4x: <2026-11-12 Thu>"))
        val start = text.text.indexOf("Sched.")
        text.assertSpan(start, text.text.length, faces.spanStyle(OrgFace.SCHED))
    }

    @Test
    fun `overdue deadline entry gets the WARNING tag`() {
        val text = row(
            entry(
                dueDate = LocalDate.of(2026, 11, 12),
                isOverdue = true,
                dateKind = AgendaDateKind.DEADLINE,
            ),
        )
        assertTrue(text.text, text.text.endsWith("  -3d.: <2026-11-12 Thu>"))
        val start = text.text.indexOf("-3d.")
        text.assertSpan(start, text.text.length, faces.spanStyle(OrgFace.WARNING))
    }

    @Test
    fun `overdue entry of unknown kind falls back to the Sched tag`() {
        val text = row(
            entry(dueDate = LocalDate.of(2026, 11, 12), isOverdue = true, dateKind = null),
        )
        assertTrue(text.text, text.text.endsWith("  Sched. 4x: <2026-11-12 Thu>"))
        val start = text.text.indexOf("Sched.")
        text.assertSpan(start, text.text.length, faces.spanStyle(OrgFace.SCHED))
    }

    @Test
    fun `a not overdue entry has no date tag`() {
        val text = row(entry(dueDate = today, isOverdue = false, dateKind = AgendaDateKind.DEADLINE))
        assertEquals("notes: TODO Task", text.text)
        assertNull(text.styleAt(text.text.length - 1))
    }

    @Test
    fun `an overdue entry without a date renders no tag`() {
        val text = row(entry(dueDate = null, isOverdue = true, dateKind = AgendaDateKind.SCHEDULED))
        assertEquals("notes: TODO Task", text.text)
    }

    // ------------------------------------------------------------------
    // Priority cookie (FR-C2, T-177)
    // ------------------------------------------------------------------

    @Test
    fun `priority is rendered as a cookie after the keyword with the PRIORITY face`() {
        val text = row(entry(headline = "Task", keyword = "TODO", priority = "A"))
        assertEquals("notes: TODO [#A] Task", text.text)
        val start = text.text.indexOf("[#A]")
        text.assertSpan(start, start + "[#A]".length, faces.spanStyle(OrgFace.PRIORITY))
    }

    @Test
    fun `an entry without priority has no cookie segment`() {
        val text = row(entry(headline = "Task", keyword = "TODO", priority = null))
        assertEquals("notes: TODO Task", text.text)
        assertTrue(text.text.none { it == '[' })
    }

    @Test
    fun `a blank priority is treated as absent`() {
        val text = row(entry(headline = "Task", keyword = "TODO", priority = "  "))
        assertEquals("notes: TODO Task", text.text)
    }

    @Test
    fun `priority without a keyword follows the category prefix`() {
        val text = row(entry(headline = "Task", keyword = null, priority = "C"))
        assertEquals("notes: [#C] Task", text.text)
        val start = text.text.indexOf("[#C]")
        text.assertSpan(start, start + "[#C]".length, faces.spanStyle(OrgFace.PRIORITY))
    }

    // ------------------------------------------------------------------
    // Tags tail (FR-C2)
    // ------------------------------------------------------------------

    @Test
    fun `tags are rendered as one bold Emacs tail`() {
        val text = AgendaRowText.tags(listOf("work", "home"), faces)
        assertEquals(":work:home:", text.text)
        text.assertSpan(0, ":work:home:".length, faces.spanStyle(OrgFace.TAGS))
    }

    @Test
    fun `an entry without tags has an empty tail`() {
        assertEquals("", AgendaRowText.tags(emptyList(), faces).text)
        assertEquals("", AgendaRowText.tagsText(emptyList()))
    }
}
