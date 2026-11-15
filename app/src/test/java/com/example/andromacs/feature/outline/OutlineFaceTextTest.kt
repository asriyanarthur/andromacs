package com.example.andromacs.feature.outline

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.graphics.Color
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgFace
import com.example.andromacs.core.parser.OrgLink
import com.example.andromacs.core.parser.OrgLinkParser
import com.example.andromacs.core.parser.TodoKeywordSet
import com.example.andromacs.ui.theme.LightOrgFaces
import com.example.andromacs.ui.theme.spanStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Faces of the outline row (S-030 FR-D, T-169): the pure builders of
 * [OutlineFaceText] paint the palette of §5.5, keep the links clickable and
 * turn an overdue planning date into `WARNING`.
 */
class OutlineFaceTextTest {

    private val faces = LightOrgFaces

    private fun AnnotatedString.assertSpan(start: Int, end: Int, style: SpanStyle) {
        val found = spanStyles.any { range ->
            range.start == start && range.end == end && range.item == style
        }
        assertTrue(
            "span [$start,$end) with $style not found in ${spanStyles.map { "${it.start}-${it.end}:${it.item}" }}",
            found,
        )
    }

    // ------------------------------------------------------------------
    // Title (FR-D3)
    // ------------------------------------------------------------------

    @Test
    fun `title is painted with the level face`() {
        for (level in 1..8) {
            val title = "Fix the door handle"
            val text = OutlineFaceText.title(
                title = title,
                level = level,
                done = false,
                links = emptyList(),
                faces = faces,
                onLinkClick = {},
            )
            assertEquals(title, text.text)
            text.assertSpan(0, title.length, faces.spanStyle(OrgFace.HEADING, level))
        }
    }

    @Test
    fun `title level above eight is clamped to the last palette entry`() {
        val text = OutlineFaceText.title("Deep", 12, done = false, links = emptyList(), faces = faces, onLinkClick = {})
        text.assertSpan(0, 4, faces.spanStyle(OrgFace.HEADING, 8))
        assertEquals(8, OutlineFaceText.headingLevel(99))
        assertEquals(1, OutlineFaceText.headingLevel(0))
        assertEquals(1, OutlineFaceText.headingLevel(-3))
    }

    @Test
    fun `done title is painted with HEADLINE_DONE`() {
        val title = "Measure the screw size"
        val text = OutlineFaceText.title(title, 2, done = true, links = emptyList(), faces = faces, onLinkClick = {})
        text.assertSpan(0, title.length, faces.spanStyle(OrgFace.HEADLINE_DONE))
        assertTrue(
            "a done title must not be painted with the level colour",
            text.spanStyles.none { it.item == faces.spanStyle(OrgFace.HEADING, 2) },
        )
    }

    @Test
    fun `inline emphasis is painted on top of the level face`() {
        val title = "Fix *bold* thing"
        val text = OutlineFaceText.title(title, 3, done = false, links = emptyList(), faces = faces, onLinkClick = {})
        val start = title.indexOf("bold")
        text.assertSpan(0, title.length, faces.spanStyle(OrgFace.HEADING, 3))
        text.assertSpan(start, start + 4, faces.spanStyle(OrgFace.BOLD))
    }

    @Test
    fun `empty title gets the placeholder`() {
        val text = OutlineFaceText.title("", 1, done = false, links = emptyList(), faces = faces, onLinkClick = {})
        assertEquals(OutlineFaceText.UNTITLED, text.text)
        assertTrue(text.length > 0)
    }

    @Test
    fun `links stay clickable and carry the parsed targets`() {
        val title = "See [[https://example.com][site]] now"
        val links = OrgLinkParser.parse(title)
        assertEquals(1, links.size)
        val clicked = mutableListOf<OrgLink>()
        val text = OutlineFaceText.title(
            title = title,
            level = 1,
            done = false,
            links = links,
            faces = faces,
            onLinkClick = { link -> clicked += link },
        )
        assertEquals(title, text.text)

        val annotations = text.getLinkAnnotations(0, text.length)
        assertEquals(1, annotations.size)
        val range = annotations.single()
        val link = links.single()
        assertEquals(link.start, range.start)
        assertEquals(link.end, range.end)
        val clickable = range.item as LinkAnnotation.Clickable
        assertEquals("${link.start}:${link.target}", clickable.tag)

        clickable.linkInteractionListener?.onClick(clickable)
        assertEquals(listOf(link), clicked)
    }

    // ------------------------------------------------------------------
    // Keyword / tags (FR-D1, FR-D2)
    // ------------------------------------------------------------------

    @Test
    fun `active and done keywords use the S-030 colours`() {
        val active = OutlineFaceText.todoKeyword("TODO", done = false, faces = faces)
        assertEquals("TODO", active.text)
        active.assertSpan(0, 4, faces.spanStyle(OrgFace.TODO_KEYWORD))

        val done = OutlineFaceText.todoKeyword("CANCELLED", done = true, faces = faces)
        done.assertSpan(0, 9, faces.spanStyle(OrgFace.DONE_KEYWORD))
    }

    @Test
    fun `tags are one bold emacs text without chips`() {
        assertEquals(":home:chore:", OutlineFaceText.tagsText(listOf("home", "chore")))
        assertEquals(":home:", OutlineFaceText.tagsText(listOf("home")))
        assertEquals("", OutlineFaceText.tagsText(emptyList()))

        val text = OutlineFaceText.tags(listOf("home", "chore"), faces)
        assertEquals(":home:chore:", text.text)
        text.assertSpan(0, text.length, faces.spanStyle(OrgFace.TAGS))
    }

    // ------------------------------------------------------------------
    // Body (FR-D4)
    // ------------------------------------------------------------------

    @Test
    fun `body paints every inline emphasis face`() {
        val body = "*bold* /it/ _u_ +s+ ~c~ =v="
        val text = OutlineFaceText.body(body, faces)
        assertEquals(body, text.text)
        val cases = listOf(
            "bold" to OrgFace.BOLD,
            "it" to OrgFace.ITALIC,
            "u" to OrgFace.UNDERLINE,
            "s" to OrgFace.STRIKE,
            "c" to OrgFace.CODE,
            "v" to OrgFace.VERBATIM,
        )
        for ((content, face) in cases) {
            val start = body.indexOf(content)
            text.assertSpan(start, start + content.length, faces.spanStyle(face))
        }
    }

    @Test
    fun `body links and timestamps are painted but not clickable`() {
        val body = "See [[https://example.com][site]] at <2026-03-01 Sun>."
        val text = OutlineFaceText.body(body, faces)
        val linkStart = body.indexOf("[[")
        text.assertSpan(linkStart, linkStart + "[[https://example.com][site]]".length, faces.spanStyle(OrgFace.LINK))
        val stampStart = body.indexOf("<2026")
        text.assertSpan(stampStart, stampStart + "<2026-03-01 Sun>".length, faces.spanStyle(OrgFace.TIMESTAMP))
        assertTrue("body links are not clickable", text.getLinkAnnotations(0, text.length).isEmpty())
    }

    @Test
    fun `body without markup has no spans`() {
        val body = "The handle keeps falling off."
        assertTrue(OutlineFaceText.body(body, faces).spanStyles.isEmpty())
    }

    // ------------------------------------------------------------------
    // Planning (FR-D5)
    // ------------------------------------------------------------------

    private fun part(label: String, value: String, overdue: Boolean = false) =
        OutlineFaceText.PlanningPart(label = label, value = value, overdue = overdue)

    @Test
    fun `planning keywords and dates are painted`() {
        val scheduled = part("SCHEDULED: <2026-03-01 Sun>", "<2026-03-01 Sun>")
        val closed = part("CLOSED: [2026-02-28 Sat]", "[2026-02-28 Sat]")
        val text = OutlineFaceText.planning(listOf(scheduled, closed), faces)
        assertEquals("SCHEDULED: <2026-03-01 Sun> · CLOSED: [2026-02-28 Sat]", text.text)

        text.assertSpan(0, "SCHEDULED:".length, faces.spanStyle(OrgFace.SPECIAL_KEYWORD))
        text.assertSpan(
            "SCHEDULED: ".length,
            scheduled.label.length,
            faces.spanStyle(OrgFace.TIMESTAMP),
        )
        val closedStart = scheduled.label.length + OutlineFaceText.PLANNING_SEPARATOR.length
        text.assertSpan(closedStart, closedStart + "CLOSED:".length, faces.spanStyle(OrgFace.SPECIAL_KEYWORD))
    }

    @Test
    fun `overdue planning date becomes a warning`() {
        val label = "DEADLINE: <2026-03-01 Sun>"
        val text = OutlineFaceText.planning(listOf(part(label, "<2026-03-01 Sun>", overdue = true)), faces)
        text.assertSpan(0, "DEADLINE:".length, faces.spanStyle(OrgFace.SPECIAL_KEYWORD))
        text.assertSpan(
            "DEADLINE: ".length,
            label.length,
            faces.spanStyle(OrgFace.WARNING),
        )
        assertTrue(
            "an overdue date must not keep the TIMESTAMP face",
            text.spanStyles.none { it.item == faces.spanStyle(OrgFace.TIMESTAMP) },
        )
    }

    @Test
    fun `empty planning parts paint nothing`() {
        val text = OutlineFaceText.planning(emptyList(), faces)
        assertEquals("", text.text)
        assertTrue(text.spanStyles.isEmpty())
    }

    @Test
    fun `overdue is decided against the injected today`() {
        val today = LocalDate.of(2026, 11, 15)
        assertTrue(OutlineFaceText.isOverdue("<2026-11-01 Sun>", today))
        assertTrue(OutlineFaceText.isOverdue("[2026-10-31 Sat 10:00]", today))
        assertFalse(OutlineFaceText.isOverdue("<2026-11-15 Sun>", today))
        assertFalse(OutlineFaceText.isOverdue("<2026-11-20 Fri>", today))
        assertFalse(OutlineFaceText.isOverdue("+1w", today))
        assertFalse(OutlineFaceText.isOverdue("nil", today))
        assertFalse(OutlineFaceText.isOverdue("<2026-13-45 Fri>", today))
    }

    @Test
    fun `date of a planning value ignores relative shifts`() {
        assertEquals(LocalDate.of(2026, 3, 1), OutlineFaceText.dateOf("<2026-03-01 Sun>"))
        assertEquals(null, OutlineFaceText.dateOf("+2d"))
    }

    // ------------------------------------------------------------------
    // Properties (FR-D6)
    // ------------------------------------------------------------------

    @Test
    fun `property key is painted with the drawer face`() {
        val text = OutlineFaceText.property("ID", "abc-123", faces)
        assertEquals(":ID: abc-123", text.text)
        text.assertSpan(0, ":ID:".length, faces.spanStyle(OrgFace.DRAWER))
        assertNotNull(text.spanStyles.firstOrNull())
    }

    // ------------------------------------------------------------------
    // Robustness (NFR-3)
    // ------------------------------------------------------------------

    @Test
    fun `builders never throw on arbitrary text`() {
        val garbage = "* bold /it _u +s ~c =v [[ broken <2026-<> #+ :KEY:"
        assertNotNull(OutlineFaceText.body(garbage, faces))
        assertNotNull(OutlineFaceText.title(garbage, 1, false, emptyList(), faces) {})
        assertTrue(OutlineFaceText.scanInlineGuarded("").isEmpty())
    }

    // ------------------------------------------------------------------
    // Raw row of the outline (S-033 FR-D2/FR-D3, TC-9)
    // ------------------------------------------------------------------

    private val rawLines = listOf(
        "* TODO [#A] Task :work:",
        "SCHEDULED: <2026-03-01 Sun>",
        "The handle keeps falling off.",
        "** DONE Child :home:",
        "M4 x 30 mm.",
        "* Other",
    )

    private fun headline(
        startLine: Int,
        endLine: Int,
        children: List<Headline> = emptyList(),
        level: Int = 1,
        title: String = "Task",
    ) = Headline(
        level = level,
        title = title,
        startLine = startLine,
        endLine = endLine,
        children = children,
    )

    @Test
    fun `raw slice stops at the first child`() {
        val child = headline(startLine = 3, endLine = 5, level = 2, title = "Child")
        val parent = headline(startLine = 0, endLine = 5, children = listOf(child))

        assertEquals(
            listOf(
                "* TODO [#A] Task :work:",
                "SCHEDULED: <2026-03-01 Sun>",
                "The handle keeps falling off.",
            ),
            OutlineFaceText.rawSlice(rawLines, parent),
        )
    }

    @Test
    fun `raw slice of a leaf runs to the end line`() {
        val child = headline(startLine = 3, endLine = 5, level = 2, title = "Child")
        assertEquals(
            listOf("** DONE Child :home:", "M4 x 30 mm."),
            OutlineFaceText.rawSlice(rawLines, child),
        )
    }

    @Test
    fun `raw slice of the last headline ends at end of file`() {
        val last = headline(startLine = 5, endLine = 6, title = "Other")
        assertEquals(listOf("* Other"), OutlineFaceText.rawSlice(rawLines, last))
    }

    @Test
    fun `raw slice out of range is empty and logs an error`() {
        val log = EventLog()
        AppLog.install(log)
        try {
            val beyond = headline(startLine = 9, endLine = 10)

            assertEquals(emptyList<String>(), OutlineFaceText.rawSlice(rawLines, beyond))
            val event = log.recentRecords()
                .filterIsInstance<LogRecord.Event>()
                .single { record -> record.name == OutlineFaceText.RAW_SLICE_ERROR_EVENT }
            assertEquals(EventKind.ERROR, event.kind)
            assertEquals("9", event.attributes["start"])
            assertEquals("10", event.attributes["end"])
            assertEquals("6", event.attributes["lines"])
        } finally {
            AppLog.reset()
        }
    }

    @Test
    fun `raw row text is the joined slice`() {
        val slice = rawLines.subList(0, 3)
        val text = OutlineFaceText.rawRow(slice, TodoKeywordSet.DEFAULT, faces) {}

        assertEquals(slice.joinToString("\n"), text.text)
    }

    @Test
    fun `raw row paints the scanBlock faces of the slice`() {
        val text = OutlineFaceText.rawRow(rawLines.subList(0, 3), TodoKeywordSet.DEFAULT, faces) {}
        val headingLine = rawLines[0]

        // `* ` + `TODO` + title of the heading line (scanBlock faces).
        text.assertSpan(0, 1, faces.spanStyle(OrgFace.HEADING, 1))
        text.assertSpan(2, 6, faces.spanStyle(OrgFace.TODO_KEYWORD))
        // The priority cookie is its own face.
        text.assertSpan(
            headingLine.indexOf("[#A]"),
            headingLine.indexOf("[#A]") + 4,
            faces.spanStyle(OrgFace.PRIORITY),
        )
        // The planning keyword is `SPECIAL_KEYWORD` on the next line.
        val planStart = headingLine.length + 1
        text.assertSpan(planStart, planStart + "SCHEDULED:".length, faces.spanStyle(OrgFace.SPECIAL_KEYWORD))
    }

    @Test
    fun `raw row paints a table row with the TABLE face`() {
        val slice = listOf("* Task", "| a | bb |", "|---|---|", "| ccc | d   |")
        val text = OutlineFaceText.rawRow(slice, TodoKeywordSet.DEFAULT, faces) {}

        var lineStart = 0
        for (line in slice.drop(1)) {
            lineStart = text.text.indexOf(line, lineStart)
            text.assertSpan(lineStart, lineStart + line.length, faces.spanStyle(OrgFace.TABLE))
            lineStart += line.length
        }
    }

    @Test
    fun `raw row keeps links clickable at slice offsets`() {
        val slice = listOf(
            "* Task",
            "See [[https://example.com][site]] and <https://example.org>.",
        )
        val clicked = mutableListOf<OrgLink>()
        val text = OutlineFaceText.rawRow(slice, TodoKeywordSet.DEFAULT, faces) { link -> clicked += link }

        val secondStart = slice[0].length + 1
        val expectedStart = secondStart + slice[1].indexOf("[[")
        val expectedEnd = secondStart + slice[1].indexOf("]]") + 2

        val annotations = text.getLinkAnnotations(0, text.length)
        assertEquals(1, annotations.size)
        val range = annotations.single()
        assertEquals(expectedStart, range.start)
        assertEquals(expectedEnd, range.end)
        text.assertSpan(expectedStart, expectedEnd, faces.spanStyle(OrgFace.LINK))

        val clickable = range.item as LinkAnnotation.Clickable
        clickable.linkInteractionListener?.onClick(clickable)
        val link = clicked.single()
        assertEquals(OrgLinkParser.parse("[[https://example.com][site]]").single().target, link.target)
        assertEquals(expectedStart, link.start)
        assertEquals(expectedEnd, link.end)
    }

    @Test
    fun `raw row of an empty slice is empty and never throws`() {
        val text = OutlineFaceText.rawRow(emptyList(), TodoKeywordSet.DEFAULT, faces) {}
        assertEquals("", text.text)
        assertTrue(text.spanStyles.isEmpty())

        val garbage = listOf("* broken [[ <2026-<> #+ :KEY:", "| a | b", "~~~")
        assertNotNull(OutlineFaceText.rawRow(garbage, TodoKeywordSet.DEFAULT, faces) {})
    }

    // ------------------------------------------------------------------
    // «…» of a folded subtree (S-036 FR-D1/FR-D2, TC-4)
    // ------------------------------------------------------------------

    @Test
    fun `collapsed ellipsis is inserted at the end of the first line`() {
        val slice = listOf("* Task", "The handle keeps falling off.")
        val text = OutlineFaceText.rawRow(
            slice = slice,
            todoKeywords = TodoKeywordSet.DEFAULT,
            faces = faces,
            collapsedEllipsis = true,
        ) {}
        assertEquals("* Task…\nThe handle keeps falling off.", text.text)
        // The indicator sits right after the headline line, before the break.
        assertEquals("* Task".length, text.text.indexOf(OutlineFaceText.ELLIPSIS))
    }

    @Test
    fun `ellipsis is painted with the given style on top of the heading face`() {
        val slice = listOf("* Task", "Body")
        val ellipsisStyle = SpanStyle(color = Color.Red)
        val text = OutlineFaceText.rawRow(
            slice = slice,
            todoKeywords = TodoKeywordSet.DEFAULT,
            faces = faces,
            collapsedEllipsis = true,
            ellipsisStyle = ellipsisStyle,
        ) {}
        text.assertSpan("* Task".length, "* Task…".length, ellipsisStyle)
    }

    @Test
    fun `ellipsis shifts the faces after the insertion point`() {
        val slice = listOf("* Task", "SCHEDULED: <2026-03-01 Sun>")
        val text = OutlineFaceText.rawRow(
            slice = slice,
            todoKeywords = TodoKeywordSet.DEFAULT,
            faces = faces,
            collapsedEllipsis = true,
        ) {}
        // The faces of the first line keep their (unchanged) ranges.
        text.assertSpan(0, 1, faces.spanStyle(OrgFace.HEADING, 1))
        text.assertSpan(2, "* Task".length, faces.spanStyle(OrgFace.HEADING, 1))
        // Everything after the insertion point is shifted by one.
        val planStart = "* Task…".length + 1
        text.assertSpan(planStart, planStart + "SCHEDULED:".length, faces.spanStyle(OrgFace.SPECIAL_KEYWORD))
    }

    @Test
    fun `ellipsis keeps the links clickable and shifts their offsets`() {
        val slice = listOf(
            "* Task",
            "See [[https://example.com][site]] and <https://example.org>.",
        )
        val clicked = mutableListOf<OrgLink>()
        val text = OutlineFaceText.rawRow(
            slice = slice,
            todoKeywords = TodoKeywordSet.DEFAULT,
            faces = faces,
            collapsedEllipsis = true,
            onLinkClick = { link -> clicked += link },
        )

        val secondStart = "* Task…".length + 1
        val expectedStart = secondStart + slice[1].indexOf("[[")
        val expectedEnd = secondStart + slice[1].indexOf("]]") + 2

        val annotations = text.getLinkAnnotations(0, text.length)
        assertEquals(1, annotations.size)
        val range = annotations.single()
        assertEquals(expectedStart, range.start)
        assertEquals(expectedEnd, range.end)
        text.assertSpan(expectedStart, expectedEnd, faces.spanStyle(OrgFace.LINK))

        val clickable = range.item as LinkAnnotation.Clickable
        clickable.linkInteractionListener?.onClick(clickable)
        val link = clicked.single()
        assertEquals(OrgLinkParser.parse("[[https://example.com][site]]").single().target, link.target)
        assertEquals(expectedStart, link.start)
        assertEquals(expectedEnd, link.end)
    }

    @Test
    fun `ellipsis flag off keeps the text and faces byte for byte`() {
        val slice = rawLines.subList(0, 3)
        val plain = OutlineFaceText.rawRow(slice, TodoKeywordSet.DEFAULT, faces) {}
        val withFlagOff = OutlineFaceText.rawRow(
            slice = slice,
            todoKeywords = TodoKeywordSet.DEFAULT,
            faces = faces,
            collapsedEllipsis = false,
            ellipsisStyle = SpanStyle(color = Color.Red),
        ) {}

        assertEquals(plain.text, withFlagOff.text)
        assertEquals(plain.spanStyles, withFlagOff.spanStyles)
        assertEquals(
            plain.getLinkAnnotations(0, plain.length).map { it.start to it.end },
            withFlagOff.getLinkAnnotations(0, withFlagOff.length).map { it.start to it.end },
        )
        assertFalse(withFlagOff.text.contains(OutlineFaceText.ELLIPSIS))
    }

    @Test
    fun `ellipsis of an empty first line does not throw`() {
        val text = OutlineFaceText.rawRow(
            slice = listOf("", "Body"),
            todoKeywords = TodoKeywordSet.DEFAULT,
            faces = faces,
            collapsedEllipsis = true,
        ) {}
        assertEquals("…\nBody", text.text)
    }

    // ------------------------------------------------------------------
    // Inplace-поиск: подсветка (S-037 FR-S3, TC-5)
    // ------------------------------------------------------------------

    private val highlight = SpanStyle(background = Color.Yellow)
    private val currentHighlight = SpanStyle(background = Color.Cyan)

    @Test
    fun `raw row paints the highlight background on every range`() {
        val slice = listOf("* Task", "Body body")
        // Slice coordinates: "* Task\nBody body" — "Body" at 7, "body" at 12.
        val text = OutlineFaceText.rawRow(
            slice = slice,
            todoKeywords = TodoKeywordSet.DEFAULT,
            faces = faces,
            highlights = listOf(7 until 11, 12 until 16),
            highlightStyle = highlight,
        ) {}
        assertEquals(slice.joinToString("\n"), text.text)
        text.assertSpan(7, 11, highlight)
        text.assertSpan(12, 16, highlight)
    }

    @Test
    fun `current highlight is painted with its own style on top of the others`() {
        val slice = listOf("* Task", "Body body")
        val text = OutlineFaceText.rawRow(
            slice = slice,
            todoKeywords = TodoKeywordSet.DEFAULT,
            faces = faces,
            highlights = listOf(7 until 11, 12 until 16),
            currentHighlight = 12 until 16,
            highlightStyle = highlight,
            currentHighlightStyle = currentHighlight,
        ) {}
        text.assertSpan(7, 11, highlight)
        text.assertSpan(12, 16, highlight)
        text.assertSpan(12, 16, currentHighlight)
    }

    @Test
    fun `ellipsis shifts the highlight offsets like the faces`() {
        val slice = listOf("* Task", "Body body")
        val text = OutlineFaceText.rawRow(
            slice = slice,
            todoKeywords = TodoKeywordSet.DEFAULT,
            faces = faces,
            collapsedEllipsis = true,
            highlights = listOf(7 until 11, 12 until 16),
            highlightStyle = highlight,
        ) {}
        // The «…» sits at the end of the first line, everything after shifts +1.
        assertEquals("* Task…", text.text.substring(0, "* Task…".length))
        text.assertSpan(8, 12, highlight)
        text.assertSpan(13, 17, highlight)
    }

    @Test
    fun `a highlighted link stays clickable`() {
        val slice = listOf("* Task", "See [[https://example.com][site]].")
        val textStart = slice[0].length + 1
        val siteStart = textStart + slice[1].indexOf("site")
        val clicked = mutableListOf<OrgLink>()
        val text = OutlineFaceText.rawRow(
            slice = slice,
            todoKeywords = TodoKeywordSet.DEFAULT,
            faces = faces,
            highlights = listOf(siteStart until (siteStart + "site".length)),
            highlightStyle = highlight,
            onLinkClick = { link -> clicked += link },
        )

        text.assertSpan(siteStart, siteStart + "site".length, highlight)
        val annotations = text.getLinkAnnotations(0, text.length)
        assertEquals(1, annotations.size)
        val range = annotations.single()
        assertEquals(textStart + slice[1].indexOf("[["), range.start)
        assertEquals(textStart + slice[1].indexOf("]]") + 2, range.end)
        val clickable = range.item as LinkAnnotation.Clickable
        clickable.linkInteractionListener?.onClick(clickable)
        assertEquals(
            OrgLinkParser.parse("[[https://example.com][site]]").single().target,
            clicked.single().target,
        )
    }

    @Test
    fun `no highlights keeps the row byte for byte`() {
        val slice = rawLines.subList(0, 3)
        val plain = OutlineFaceText.rawRow(slice, TodoKeywordSet.DEFAULT, faces) {}
        val withEmptyHighlights = OutlineFaceText.rawRow(
            slice = slice,
            todoKeywords = TodoKeywordSet.DEFAULT,
            faces = faces,
            highlights = emptyList(),
            highlightStyle = highlight,
            currentHighlightStyle = currentHighlight,
        ) {}
        assertEquals(plain.text, withEmptyHighlights.text)
        assertEquals(plain.spanStyles, withEmptyHighlights.spanStyles)
    }
}
