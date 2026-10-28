package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Table-driven tests for [HeadlineParser.parseHeadline] (S-004 TC-1, T-021).
 *
 * Every case also checks that the reported positions are consistent with the
 * returned values, so the editor can rely on them.
 */
class HeadlineParserTest {

    private data class Case(
        val line: String,
        val level: Int,
        val todo: String? = null,
        val priority: Char? = null,
        val title: String,
        val tags: List<String> = emptyList(),
        val config: OrgParseConfig = OrgParseConfig.DEFAULT,
    )

    private val cases = listOf(
        Case("* Introduction", 1, title = "Introduction"),
        Case("*** First Level-3 Headline", 3, title = "First Level-3 Headline"),
        Case("**** Level 4", 4, title = "Level 4"),
        Case("***** Level 5", 5, title = "Level 5"),
        Case("****** Level 6", 6, title = "Level 6"),
        Case("******* Level 7", 7, title = "Level 7"),
        Case("******** Level 8", 8, title = "Level 8"),
        Case("* Привет, мир", 1, title = "Привет, мир"),
        Case(
            "* TODO Fix the door handle [#A] :home:chore:",
            1,
            todo = "TODO",
            priority = 'A',
            title = "Fix the door handle",
            tags = listOf("home", "chore"),
        ),
        Case(
            "* NEXT Write final report [#B] :work:",
            1,
            todo = "NEXT",
            priority = 'B',
            title = "Write final report",
            tags = listOf("work"),
        ),
        Case("* Task with priority [#C]", 1, priority = 'C', title = "Task with priority"),
        Case("* Task [#D]", 1, title = "Task [#D]"),
        Case("* Task [#A] more", 1, title = "Task [#A] more"),
        Case("* Task[#A]", 1, title = "Task[#A]"),
        Case("* TODO :a::b:", 1, todo = "TODO", title = ":a::b:"),
        Case(
            "** DONE Measure the screw size :home:",
            2,
            todo = "DONE",
            title = "Measure the screw size",
            tags = listOf("home"),
        ),
        Case(
            "* NEXT Write project report [#B] :work:",
            1,
            todo = "NEXT",
            priority = 'B',
            title = "Write project report",
            tags = listOf("work"),
        ),
        Case(
            "** WAITING Review by colleague :work:review:",
            2,
            todo = "WAITING",
            title = "Review by colleague",
            tags = listOf("work", "review"),
        ),
        Case("* [#B] No keyword", 1, priority = 'B', title = "No keyword"),
        Case("* [#A]", 1, priority = 'A', title = ""),
        Case("* TODO", 1, todo = "TODO", title = ""),
        Case("* TODO [#B]", 1, todo = "TODO", priority = 'B', title = ""),
        Case(
            "* TODO [#C] :errand:",
            1,
            todo = "TODO",
            priority = 'C',
            title = "",
            tags = listOf("errand"),
        ),
        Case("* TODO [#A] Task", 1, todo = "TODO", priority = 'A', title = "Task"),
        Case("* TODO  [#A]  Task", 1, todo = "TODO", priority = 'A', title = "Task"),
        Case("*\tTODO\tTask", 1, todo = "TODO", title = "Task"),
        Case("*   Spacious title", 1, title = "Spacious title"),
        Case("* ", 1, title = ""),
        Case("** ", 2, title = ""),
        Case("* :a:b:", 1, title = "", tags = listOf("a", "b")),
        Case("* Title :tag1:tag2:", 1, title = "Title", tags = listOf("tag1", "tag2")),
        Case(
            "* Задача с тегами :работа:дом:",
            1,
            title = "Задача с тегами",
            tags = listOf("работа", "дом"),
        ),
        Case("* Tags with trailing spaces :one:   ", 1, title = "Tags with trailing spaces", tags = listOf("one")),
        Case("* Job :@home:#1:%done:", 1, title = "Job", tags = listOf("@home", "#1", "%done")),
        Case("* A :not a: tag", 1, title = "A :not a: tag"),
        Case("* Title::", 1, title = "Title::"),
        Case("* TODO[#A] Task", 1, title = "TODO[#A] Task"),
        Case("* [#D] Task", 1, title = "[#D] Task"),
        Case("* [#a] Task", 1, title = "[#a] Task"),
        Case("* text with * inside", 1, title = "text with * inside"),
        Case("* TODO Fix   the door", 1, todo = "TODO", title = "Fix   the door"),
        Case(
            "* PROJ Custom keyword",
            1,
            todo = "PROJ",
            title = "Custom keyword",
            config = OrgParseConfig(listOf("PROJ")),
        ),
        Case(
            "* TODO Custom keyword",
            1,
            title = "TODO Custom keyword",
            config = OrgParseConfig(listOf("PROJ")),
        ),
        Case("* TODO [#A]Title", 1, todo = "TODO", title = "[#A]Title"),
        Case("* TODO Task\r", 1, todo = "TODO", title = "Task"),
        Case("*".repeat(100) + " Deep", 100, title = "Deep"),
        Case("\uFEFF* BOM title", 1, title = "BOM title"),
        Case("* :tag: Title", 1, title = ":tag: Title"),
        Case("* Title\t:tag:", 1, title = "Title", tags = listOf("tag")),
        Case(
            "* TODO [#A] :tag: extra :work:",
            1,
            todo = "TODO",
            priority = 'A',
            title = ":tag: extra",
            tags = listOf("work"),
        ),
    )

    @Test
    fun `parses the headline table`() {
        assertTrue(cases.size >= 20, "the task requires at least 20 table cases")

        for (case in cases) {
            val spec = HeadlineParser.parseHeadline(case.line, case.config)
            assertNotNull(spec, "expected a headline for: ${case.line.quoted()}")

            assertEquals(case.level, spec.level, "level of ${case.line.quoted()}")
            assertEquals(case.todo, spec.todoKeyword, "TODO of ${case.line.quoted()}")
            assertEquals(case.priority, spec.priority, "priority of ${case.line.quoted()}")
            assertEquals(case.title, spec.title, "title of ${case.line.quoted()}")
            assertEquals(case.tags, spec.tags, "tags of ${case.line.quoted()}")

            assertPositionsConsistent(case.line, spec)
        }
    }

    @Test
    fun `rejects lines that are not headlines`() {
        val invalid = listOf(
            "",
            "*",
            "**",
            "*".repeat(100),
            "*text",
            "*TODO Task",
            "*bold*",
            "  * indented",
            "\t* tab-indented",
            "**TODO Task",
            "text",
            "#+TITLE: not a headline",
        )

        for (line in invalid) {
            assertNull(HeadlineParser.parseHeadline(line), "must not be a headline: ${line.quoted()}")
        }
    }

    @Test
    fun `reports raw positions of every part`() {
        val line = "*** TODO [#B] Some title :work:deep:"
        val spec = assertNotNull(HeadlineParser.parseHeadline(line))
        val positions = spec.positions

        assertEquals(TextRange(0, 3), positions.stars)
        assertEquals(TextRange(4, 8), positions.todoKeyword)
        assertEquals(TextRange(9, 13), positions.priority)
        assertEquals(TextRange(14, 24), positions.title)
        assertEquals(TextRange(25, 36), positions.tags)

        assertEquals("***", line.substring(positions.stars.start, positions.stars.end))
        assertEquals("TODO", line.substring(positions.todoKeyword!!.start, positions.todoKeyword!!.end))
        assertEquals("[#B]", line.substring(positions.priority!!.start, positions.priority!!.end))
        assertEquals("Some title", line.substring(positions.title.start, positions.title.end))
        assertEquals(":work:deep:", line.substring(positions.tags!!.start, positions.tags!!.end))
    }

    @Test
    fun `positions stay inside the original line for optional parts`() {
        val spec = assertNotNull(HeadlineParser.parseHeadline("* Just a title"))
        assertNull(spec.positions.todoKeyword)
        assertNull(spec.positions.priority)
        assertNull(spec.positions.tags)
        assertEquals(spec.title, "* Just a title".substring(spec.positions.title.start, spec.positions.title.end))
    }

    @Test
    fun `empty title has a collapsed title range`() {
        val spec = assertNotNull(HeadlineParser.parseHeadline("* TODO [#A]"))
        assertEquals("", spec.title)
        assertTrue(spec.positions.title.isEmpty())
        assertEquals(11, spec.positions.title.start)
    }

    private fun assertPositionsConsistent(line: String, spec: HeadlineSpec) {
        val positions = spec.positions
        assertTrue(positions.stars.start >= 0 && positions.stars.end <= line.length)
        assertTrue(positions.title.start >= positions.stars.end)
        assertTrue(positions.title.end <= line.length)
        assertEquals(spec.title, line.substring(positions.title.start, positions.title.end))

        positions.todoKeyword?.let { range ->
            assertEquals(spec.todoKeyword, line.substring(range.start, range.end))
        }
        positions.priority?.let { range ->
            assertEquals("[#${spec.priority}]", line.substring(range.start, range.end))
        }
        positions.tags?.let { range ->
            val block = line.substring(range.start, range.end)
            assertEquals(spec.tags, block.split(':').filter { tag -> tag.isNotEmpty() })
        }
    }

    private fun String.quoted(): String = "\"$this\""
}
