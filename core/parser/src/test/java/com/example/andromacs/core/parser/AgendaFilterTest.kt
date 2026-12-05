package com.example.andromacs.core.parser

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Agenda filters and tag codec (T-055). */
class AgendaFilterTest {

    private val today = LocalDate.of(2026, 3, 10)

    private fun entry(
        title: String,
        todo: String? = "TODO",
        tags: List<String> = emptyList(),
        due: LocalDate? = today,
        path: String = "a.org",
        line: Int = 1,
    ) = AgendaEntry(
        headline = title,
        filePath = path,
        startLine = line,
        dueDate = due,
        todoKeyword = todo,
        isOverdue = due?.isBefore(today) == true,
        isToday = due == today,
        isThisWeek = due != null && !due.isBefore(today) && due.isBefore(today.plusDays(7)),
        tags = tags,
    )

    @Test
    fun `empty filter returns the same groups`() {
        val groups = AgendaGroups(today = listOf(entry("A")))

        assertSame(groups, AgendaFilters.apply(groups, AgendaFilter()))
    }

    @Test
    fun `filters by one or several todo keywords`() {
        val groups = AgendaGroups(
            today = listOf(entry("Todo", todo = "TODO"), entry("Next", todo = "NEXT")),
            overdue = listOf(entry("Waiting", todo = "WAITING")),
        )

        val onlyTodo = AgendaFilters.apply(groups, AgendaFilter(todoKeywords = setOf("TODO")))
        assertEquals(listOf("Todo"), onlyTodo.today.map { it.headline })
        assertTrue(onlyTodo.overdue.isEmpty())
        assertEquals(1, onlyTodo.totalCount)

        val either = AgendaFilters.apply(
            groups,
            AgendaFilter(todoKeywords = setOf("todo", "next")),
        )
        assertEquals(listOf("Todo", "Next"), either.today.map { it.headline })
    }

    @Test
    fun `filters by any of the tags`() {
        val groups = AgendaGroups(
            today = listOf(
                entry("Home", tags = listOf("home")),
                entry("Work", tags = listOf("work", "urgent")),
                entry("None"),
            ),
        )

        val work = AgendaFilters.apply(groups, AgendaFilter(tags = setOf("work")))
        assertEquals(listOf("Work"), work.today.map { it.headline })

        val either = AgendaFilters.apply(groups, AgendaFilter(tags = setOf("home", "URGENT")))
        assertEquals(listOf("Home", "Work"), either.today.map { it.headline })
    }

    @Test
    fun `todo and tags are combined with and`() {
        val groups = AgendaGroups(
            today = listOf(
                entry("Todo work", todo = "TODO", tags = listOf("work")),
                entry("Next work", todo = "NEXT", tags = listOf("work")),
                entry("Todo home", todo = "TODO", tags = listOf("home")),
            ),
        )

        val result = AgendaFilters.apply(
            groups,
            AgendaFilter(todoKeywords = setOf("TODO"), tags = setOf("work")),
        )

        assertEquals(listOf("Todo work"), result.today.map { it.headline })
    }

    @Test
    fun `no matches yields empty groups with zero counts`() {
        val groups = AgendaGroups(today = listOf(entry("A", tags = listOf("x"))))

        val result = AgendaFilters.apply(groups, AgendaFilter(tags = setOf("missing")))

        assertEquals(0, result.totalCount)
        assertTrue(result.today.isEmpty())
    }

    @Test
    fun `done keyword can never match because selection excluded it`() {
        val groups = AgendaGroups(today = listOf(entry("A", todo = "TODO")))

        assertEquals(0, AgendaFilters.apply(groups, AgendaFilter(todoKeywords = setOf("DONE"))).totalCount)
    }

    /** T-232 (S-021 FR-6): chips are the distinct keywords of the visible rows,
     * in first-appearance order overdue → today → thisWeek → noDate. */
    @Test
    fun `available keywords are distinct in first-appearance order`() {
        val groups = AgendaGroups(
            overdue = listOf(entry("A", todo = "NEXT", tags = listOf("z", "a"))),
            today = listOf(entry("B", todo = "TODO", tags = listOf("a", "m"))),
            thisWeek = listOf(entry("D", todo = "NEXT")),
            noDate = listOf(entry("C", todo = null), entry("E", todo = "WAITING")),
        )

        assertEquals(listOf("NEXT", "TODO", "WAITING"), AgendaFilters.availableTodoKeywords(groups))
        assertEquals(listOf("a", "m", "z"), AgendaFilters.availableTags(groups))
    }

    /**
     * The chips come from the data, not from a global set: the selector already
     * dropped the done rows per their file, and a keyword the setting calls done
     * still gets a chip when a file's workflow keeps it active (FR-6).
     */
    @Test
    fun `chips include keywords outside the global setting when rows are active`() {
        val groups = AgendaGroups(
            today = listOf(
                entry("Todo", todo = "TODO"),
                entry("Cancelled per file", todo = "CANCELLED"),
            ),
        )

        assertEquals(listOf("TODO", "CANCELLED"), AgendaFilters.availableTodoKeywords(groups))
    }

    /** Blank/absent keywords never become chips. */
    @Test
    fun `blank keywords are not chips`() {
        val groups = AgendaGroups(
            today = listOf(entry("A", todo = "  "), entry("B", todo = null), entry("C", todo = "TODO")),
        )

        assertEquals(listOf("TODO"), AgendaFilters.availableTodoKeywords(groups))
    }

    /**
     * T-305 review D-6: a past body row is outside the rendered window, so it
     * never contributes a chip — otherwise picking it would show an empty list.
     */
    @Test
    fun `past body rows do not contribute chips`() {
        val groups = AgendaGroups(
            today = listOf(entry("Visible", todo = "TODO", tags = listOf("visible"))),
            pastBody = listOf(entry("Past body", todo = "CAL", tags = listOf("calendar"))),
        )

        assertEquals(listOf("TODO"), AgendaFilters.availableTodoKeywords(groups))
        assertEquals(listOf("visible"), AgendaFilters.availableTags(groups))
    }

    @Test
    fun `tag json decodes escaped values and rejects corruption`() {
        val tags = listOf("дом", "with space", "quote\"tag", "slash\\tag", "tab\there")

        assertEquals(tags, TagJsonCodec.decode(TagJsonCodec.encode(tags)))
        assertEquals(emptyList(), TagJsonCodec.decode(null))
        assertEquals(emptyList(), TagJsonCodec.decode(""))
        assertEquals(emptyList(), TagJsonCodec.decode("[a,b]"))
        assertEquals(emptyList(), TagJsonCodec.decode("[1,2]"))
        assertEquals(emptyList(), TagJsonCodec.decode("[["))
        assertEquals(listOf("a"), TagJsonCodec.decode(" [ \"a\" ] "))
    }

    @Test
    fun `agenda entries carry tags from rows and headlines`() {
        val row = HeadlineIndexRow(
            filePath = "notes.org",
            headlineIndex = 0,
            level = 1,
            todoKeyword = "TODO",
            priority = null,
            title = "Task",
            tagsJson = TagJsonCodec.encode(listOf("work", "home")),
            startLine = 3,
            endLine = 5,
            plannedDate = "2026-03-10",
        )
        val fromRow = AgendaEntryMapper.fromRow(row, today)
        assertEquals(listOf("work", "home"), fromRow.tags)

        val document = TestDocuments.parse(listOf("* TODO Task :alpha:beta:"))
        val fromHeadline = AgendaEntryMapper.fromHeadline(
            headline = document.roots.single(),
            filePath = "notes.org",
            today = today,
        )
        assertEquals(listOf("alpha", "beta"), fromHeadline.tags)
    }
}
