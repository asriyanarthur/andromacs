package com.example.andromacs.feature.agenda

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import com.example.andromacs.core.parser.AgendaDateKind
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.OrgFace
import com.example.andromacs.ui.theme.LightOrgFaces
import com.example.andromacs.ui.theme.spanStyle
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Week-view cells of the «Даты» agenda (S-055 FR-R1…R5): the pure builder
 * renders the Emacs column order — padded `category:`, the 12-column time
 * cell with its dots, the leader, keyword, title and tags. No Compose here.
 */
class AgendaWeekTextTest {

    private val faces = LightOrgFaces
    private val today = LocalDate.of(2026, 12, 5)

    private fun entry(
        headline: String = "Task",
        filePath: String = "home.org",
        due: LocalDate? = today,
        start: LocalTime? = null,
        end: LocalTime? = null,
        keyword: String? = "TODO",
        tags: List<String> = emptyList(),
        kind: AgendaDateKind? = AgendaDateKind.SCHEDULED,
        priority: String? = null,
        isDone: Boolean = false,
    ) = AgendaEntry(
        headline = headline,
        filePath = filePath,
        startLine = 1,
        dueDate = due,
        todoKeyword = keyword,
        isOverdue = false,
        isToday = due == today,
        isThisWeek = false,
        tags = tags,
        dateKind = kind,
        priority = priority,
        startTime = start,
        endTime = end,
        isDone = isDone,
    )

    private fun row(
        entry: AgendaEntry,
        categoryWidth: Int = AgendaWeekText.categoryWidth(listOf(entry)),
        timeCell: String = AgendaWeekText.timeCell(entry),
        leader: String = "",
        leaderFace: OrgFace? = null,
    ): AnnotatedString = AgendaWeekText.row(
        entry = entry,
        categoryWidth = categoryWidth,
        timeCell = timeCell,
        leader = leader,
        leaderFace = leaderFace,
        faces = faces,
    )

    private fun AnnotatedString.assertSpan(start: Int, end: Int, style: SpanStyle) {
        assertTrue(
            "span [$start,$end) $style not in ${spanStyles.map { "${it.start}-${it.end}" }}",
            spanStyles.any { it.start == start && it.end == end && it.item == style },
        )
    }

    // ---- time cells -----------------------------------------------------

    @Test
    fun `single time gets the dot filler inside a five character token`() {
        assertEquals(" 9:00......", AgendaWeekText.timeCell(entry(start = LocalTime.of(9, 0))))
        assertEquals(" 8:00......", AgendaWeekText.gridCell(8))
        assertEquals("13:15......", AgendaWeekText.nowCell(LocalTime.of(13, 15)))
    }

    @Test
    fun `a time range has no dots`() {
        val cell = AgendaWeekText.timeCell(
            entry(start = LocalTime.of(20, 30), end = LocalTime.of(21, 30)),
        )
        assertEquals("20:30-21:30", cell)
    }

    @Test
    fun `untimed entry has an empty cell`() {
        assertEquals("", AgendaWeekText.timeCell(entry(start = null)))
    }

    // ---- grid lines -----------------------------------------------------

    @Test
    fun `grid line indents by the category column and rules with dashes`() {
        assertEquals(
            "       " + " 8:00......" + " " + "----------------",
            AgendaWeekText.gridLine(categoryWidth = 6, cell = AgendaWeekText.gridCell(8)),
        )
        assertTrue(AgendaWeekText.gridLine(6, " 8:00......").endsWith(AgendaWeekText.GRID_RULE))
    }

    @Test
    fun `now line carries the org current time tail`() {
        val line = AgendaWeekText.nowLine(6, AgendaWeekText.nowCell(LocalTime.of(13, 15)))
        assertTrue(line.contains("13:15......"))
        assertTrue(line.endsWith(AgendaWeekText.NOW_TAIL))
        assertTrue(AgendaWeekText.NOW_TAIL.startsWith("now - "))
    }

    @Test
    fun `grid hours are the emacs default set`() {
        assertEquals(listOf(8, 10, 12, 14, 16, 18, 20), AgendaWeekText.GRID_HOURS)
    }

    // ---- row layout -----------------------------------------------------

    @Test
    fun `category column is padded to the window width`() {
        val text = row(entry(filePath = "home.org"), categoryWidth = 10)
        assertTrue(text.text.startsWith("home:     " + AgendaWeekText.CATEGORY_GAP))
        text.assertSpan(0, 5, AgendaRowText.categoryStyle(faces))
    }

    @Test
    fun `timed row puts the cell in twelve columns and the leader after it`() {
        val text = row(
            entry(start = LocalTime.of(9, 0)),
            categoryWidth = 6,
            leader = "Scheduled:  ",
            leaderFace = OrgFace.SCHED,
        )
        val expected = "home: " + " " + " 9:00......" + " " + "Scheduled:  " + "TODO Task"
        assertEquals(expected, text.text)
        val cellStart = "home:  ".length
        text.assertSpan(cellStart, cellStart + " 9:00......".length, faces.spanStyle(OrgFace.SCHED))
        val leaderStart = "home:  ".length + AgendaWeekText.TIME_COLUMN_WIDTH
        text.assertSpan(leaderStart, leaderStart + 12, faces.spanStyle(OrgFace.SCHED))
    }

    @Test
    fun `untimed row has no time column, the leader starts right after the category`() {
        val text = row(
            entry(start = null),
            categoryWidth = 6,
            leader = "Scheduled:  ",
            leaderFace = OrgFace.SCHED,
        )
        assertEquals("home: " + " " + "Scheduled:  " + "TODO Task", text.text)
    }

    @Test
    fun `priority cookie sits between the keyword and the title`() {
        val text = row(entry(priority = "A"), categoryWidth = 0)
        assertEquals("home: " + "TODO [#A] Task", text.text)
        val start = text.text.indexOf("[#A]")
        text.assertSpan(start, start + 4, faces.spanStyle(OrgFace.PRIORITY))
    }

    @Test
    fun `tags close the line in the bold tail`() {
        val text = row(entry(tags = listOf("notwork", "calendar")), categoryWidth = 0)
        assertTrue(text.text.endsWith("  :notwork:calendar:"))
        val start = text.text.length - ":notwork:calendar:".length
        text.assertSpan(start, text.text.length, faces.spanStyle(OrgFace.TAGS))
    }

    @Test
    fun `done row paints keyword and title with the done faces`() {
        val text = row(entry(keyword = "DONE", isDone = true), categoryWidth = 0)
        val keywordStart = text.text.indexOf("DONE")
        text.assertSpan(keywordStart, keywordStart + 4, faces.spanStyle(OrgFace.DONE_KEYWORD))
        val titleStart = text.text.indexOf("Task")
        text.assertSpan(titleStart, titleStart + 4, faces.spanStyle(OrgFace.HEADLINE_DONE))
    }

    @Test
    fun `overdue leader takes the warning face`() {
        val text = row(
            entry(due = today.minusDays(306)),
            categoryWidth = 6,
            timeCell = "",
            leader = "Sched.306x:  ",
            leaderFace = OrgFace.WARNING,
        )
        val start = text.text.indexOf("Sched.")
        text.assertSpan(start, start + "Sched.306x:  ".length, faces.spanStyle(OrgFace.WARNING))
    }

    @Test
    fun `category width is the longest category of the window`() {
        val entries = listOf(
            entry(filePath = "a.org"),
            entry(filePath = "large-edit.org"),
        )
        assertEquals("large-edit:".length, AgendaWeekText.categoryWidth(entries))
    }

    @Test
    fun `empty window has a zero width category column`() {
        assertEquals(0, AgendaWeekText.categoryWidth(emptyList()))
    }
}
