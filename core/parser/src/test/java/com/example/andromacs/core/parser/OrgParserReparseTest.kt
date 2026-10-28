package com.example.andromacs.core.parser

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * `reparse` must never drift from a full parse (S-004 TC-6, T-022; T-024 AC-3).
 *
 * v1 reparse is correctness-first and rebuilds the outline from the full
 * current source; these tests pin the invariant, not the implementation.
 */
class OrgParserReparseTest {

    private val fixtures = listOf(
        "empty.org",
        "no-final-newline.org",
        "crlf.org",
        "simple.org",
        "todo.org",
        "unicode.org",
        "links-and-blocks.org",
        "nested.org",
        "planning.org",
        "properties.org",
        "large.org",
    )

    @Test
    fun `reparse equals full parse for every fixture and range`() {
        for (name in fixtures) {
            val lines = Files.readAllLines(FixturePaths.org(name))
            val doc = OrgParser.parse(lines, path = name)
            val ranges = buildList {
                add(0..0)
                add(0..(lines.size - 1).coerceAtLeast(0))
                add(lines.size / 2..(lines.size / 2 + 1))
                add((lines.size - 1).coerceAtLeast(0)..(lines.size - 1).coerceAtLeast(0))
                add(0..Int.MAX_VALUE)
            }

            for (range in ranges) {
                assertEquals(
                    doc,
                    OrgParser.reparse(doc, range, lines.asSequence()),
                    "$name, range $range",
                )
            }
        }
    }

    @Test
    fun `reparse after appending a headline equals a full parse`() {
        val original = Files.readAllLines(FixturePaths.org("simple.org"))
        val doc = OrgParser.parse(original, path = "simple.org")

        val changed = original + listOf("", "* Appended", "Body.")
        val reparsed = OrgParser.reparse(
            doc = doc,
            changedRange = (original.size - 1)..(changed.size - 1),
            lines = changed.asSequence(),
        )

        assertEquals(OrgParser.parse(changed, path = "simple.org"), reparsed)
        assertEquals("Appended", reparsed.roots.last().title)
        assertEquals("simple.org", reparsed.path)
    }

    @Test
    fun `reparse accepts a range outside the document`() {
        val doc = OrgParser.parse(Files.readAllLines(FixturePaths.org("nested.org")))
        val sameContent = Files.readAllLines(FixturePaths.org("nested.org")).asSequence()

        assertEquals(doc, OrgParser.reparse(doc, -5..10_000, sameContent))
    }
}
