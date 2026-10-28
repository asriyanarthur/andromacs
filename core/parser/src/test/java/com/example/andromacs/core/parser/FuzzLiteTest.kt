package com.example.andromacs.core.parser

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Fuzz-lite (S-004 AC-5, T-021 AC-2): random lines must never make the parser
 * throw and must not break the positional invariants. The seed is fixed, so
 * failures are reproducible.
 */
class FuzzLiteTest {

    private val alphabet = (
        "* \t:#[]ABCabcXYZ0123-+_@%," +
            "аяПривет日🚀\r" +
            "TODO DONE NEXT WAITING"
        ).toCharArray()

    @Test
    fun `random lines never throw and keep positions consistent`() {
        val random = Random(seed = 20261029)

        repeat(2_000) { iteration ->
            val length = random.nextInt(0, 64)
            val line = buildString(length) {
                repeat(length) {
                    append(alphabet[random.nextInt(alphabet.size)])
                }
            }

            val type = OrgLineClassifier.classify(line)
            val spec = HeadlineParser.parseHeadline(line)

            if (type == OrgLineType.HEADLINE) {
                assertTrue(spec != null, "HEADLINE without spec at iteration $iteration: ${line.quoted()}")
            }
            if (spec == null) return@repeat

            assertTrue(spec.level >= 1, "level at iteration $iteration: ${line.quoted()}")
            val positions = spec.positions

            assertRange(line, positions.stars, "stars", iteration)
            assertEquals("*".repeat(spec.level), line.substring(positions.stars.start, positions.stars.end))
            assertRange(line, positions.title, "title", iteration)
            assertEquals(spec.title, line.substring(positions.title.start, positions.title.end))
            assertTrue(positions.stars.end <= positions.title.start)
            assertTrue(spec.title.none { it == '\n' })

            positions.todoKeyword?.let { range ->
                assertRange(line, range, "todo", iteration)
                assertEquals(spec.todoKeyword, line.substring(range.start, range.end))
                assertTrue(range.end <= positions.title.start)
            }
            positions.priority?.let { range ->
                assertRange(line, range, "priority", iteration)
                assertEquals(4, range.length, "priority length at iteration $iteration")
                assertTrue(spec.priority in 'A'..'C')
                // Canonical priority precedes the title; the fixture-compatible
                // trailing priority follows it.
                assertTrue(
                    range.end <= positions.title.start || positions.title.end <= range.start,
                    "priority/title overlap at iteration $iteration: ${line.quoted()}",
                )
            }
            positions.tags?.let { range ->
                assertRange(line, range, "tags", iteration)
                assertEquals(
                    spec.tags,
                    line.substring(range.start, range.end).split(':').filter { it.isNotEmpty() },
                )
                assertTrue(positions.title.end <= range.start)
                assertTrue(spec.tags.isNotEmpty())
            }
        }
    }

    private fun assertRange(line: String, range: TextRange, part: String, iteration: Int) {
        assertTrue(range.start >= 0, "$part start at iteration $iteration")
        assertTrue(range.end <= line.length, "$part end at iteration $iteration: ${line.quoted()}")
        assertTrue(range.start <= range.end)
    }

    private fun String.quoted(): String = "\"$this\""
}
