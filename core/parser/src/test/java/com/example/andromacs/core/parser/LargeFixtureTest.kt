package com.example.andromacs.core.parser

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * `large.org` is a generated 1 200-headline fixture; a full snapshot would be
 * huge and low-value (it is mechanical repetition). Instead T-023 pins the
 * shape, boundaries and per-section invariants (S-004 AC-1).
 */
class LargeFixtureTest {

    private val name = "large.org"

    @Test
    fun `large fixture keeps its generated shape`() {
        val doc = OrgParser.parse(Files.readAllLines(FixturePaths.org(name)), path = name)

        assertEquals(3_403, doc.lines)
        assertEquals(200, doc.roots.size)
        assertEquals(1_200, doc.flat().size)
        assertEquals(1_000, doc.roots.sumOf { it.children.size })
        assertEquals(2, doc.flat().maxOf { it.level })
        assertTrue(doc.blocks.isEmpty())

        assertEquals("Section 1", doc.roots.first().title)
        assertEquals("Section 200", doc.roots.last().title)
        assertEquals("Task 200.5", doc.roots.last().children.last().title)
    }

    @Test
    fun `large fixture sections and tasks have exact boundaries`() {
        val doc = OrgParser.parse(Files.readAllLines(FixturePaths.org(name)), path = name)

        doc.roots.forEachIndexed { sectionIndex, section ->
            val expectedStart = 3 + SECTION_STRIDE * sectionIndex
            assertEquals(expectedStart, section.startLine, "section ${sectionIndex + 1} start")
            assertEquals(
                expectedStart + SECTION_STRIDE,
                section.endLine,
                "section ${sectionIndex + 1} end",
            )
            assertEquals("Section ${sectionIndex + 1}", section.title)
            assertEquals(1, section.level)
            assertNull(section.todoKeyword)
            assertNull(section.priority)
            assertTrue(section.tags.isEmpty())
            assertNull(section.planning)
            assertTrue(section.properties.isEmpty())
            assertEquals(5, section.children.size)

            section.children.forEachIndexed { taskIndex, task ->
                val expectedTaskStart = expectedStart + 2 + TASK_STRIDE * taskIndex
                assertEquals(
                    expectedTaskStart,
                    task.startLine,
                    "task ${sectionIndex + 1}.${taskIndex + 1} start",
                )
                assertEquals(
                    expectedTaskStart + TASK_STRIDE,
                    task.endLine,
                    "task ${sectionIndex + 1}.${taskIndex + 1} end",
                )
                assertEquals(2, task.level)
                assertEquals("Task ${sectionIndex + 1}.${taskIndex + 1}", task.title)
                assertEquals("TODO", task.todoKeyword)
                assertEquals('A', task.priority)
                assertEquals(listOf("work"), task.tags)
                assertTrue(task.properties.isEmpty())
                assertTrue(task.children.isEmpty())

                val planning = task.planning
                assertTrue(planning != null, "task ${task.title} has no planning")
                assertTrue(
                    planning.scheduled != null && SCHEDULED.matches(planning.scheduled),
                    "task ${task.title} scheduled=${planning.scheduled}",
                )
                assertNull(planning.deadline)
                assertNull(planning.closed)
            }
        }
    }

    private fun OrgDocument.flat(): List<Headline> = roots.flatMap { it.flatten() }

    private fun Headline.flatten(): List<Headline> = listOf(this) + children.flatMap { it.flatten() }

    private companion object {
        /** 5 tasks x 3 lines + section headline + body + blank line. */
        const val SECTION_STRIDE = 17
        const val TASK_STRIDE = 3
        val SCHEDULED = Regex("""<2026-03-\d{2} Mon>""")
    }
}
