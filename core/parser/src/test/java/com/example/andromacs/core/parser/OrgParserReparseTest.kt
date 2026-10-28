package com.example.andromacs.core.parser

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Fixture-wide reparse invariants (S-004 TC-6, AC-3; T-024).
 *
 * `reparse` must equal a full parse for unchanged content across many ranges,
 * for appended content and for invalid/outside ranges (safe full fallback).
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
            val source = LinesOrgDocumentSource(lines, name)

            for (range in rangesFor(lines.size)) {
                val newLines = if (range.isEmpty()) emptyList() else lines.subList(range.first, range.last + 1)
                assertEquals(
                    doc,
                    OrgParser.reparse(
                        doc = doc,
                        changedRange = range,
                        newLines = newLines,
                        totalLines = lines.size,
                        source = source,
                    ),
                    "$name, range $range",
                )
                assertEquals(
                    doc,
                    OrgParser.reparse(doc, range, lines.asSequence()),
                    "$name, full-source overload, range $range",
                )
            }
        }
    }

    @Test
    fun `reparse after appending a headline equals a full parse`() {
        val original = Files.readAllLines(FixturePaths.org("simple.org"))
        val doc = OrgParser.parse(original, path = "simple.org")

        val changed = original + listOf("", "* Appended", "Body.")
        val insertedRange = original.size..changed.lastIndex
        val reparsed = OrgParser.reparse(
            doc = doc,
            changedRange = insertedRange,
            newLines = changed.subList(insertedRange.first, insertedRange.last + 1),
            totalLines = changed.size,
            source = LinesOrgDocumentSource(changed, "simple.org"),
        )

        assertEquals(OrgParser.parse(changed, path = "simple.org"), reparsed)
        assertEquals("Appended", reparsed.roots.last().title)
        assertEquals("simple.org", reparsed.path)
    }

    @Test
    fun `invalid or outside ranges fall back to a full parse`() {
        val lines = Files.readAllLines(FixturePaths.org("nested.org"))
        val doc = OrgParser.parse(lines)
        val source = LinesOrgDocumentSource(lines)

        for (range in listOf(-5..10_000, 0..Int.MAX_VALUE, 100_000..100_001)) {
            assertEquals(
                doc,
                OrgParser.reparse(doc, range, emptyList(), lines.size, source),
                "range $range",
            )
            assertEquals(
                doc,
                OrgParser.reparse(doc, range, lines.asSequence()),
                "full-source overload, range $range",
            )
        }
    }

    private fun rangesFor(size: Int): List<IntRange> {
        if (size == 0) return listOf(0..-1)
        return listOf(
            0..0,
            0..(size - 1),
            size / 2..(size / 2),
            (size / 2)..(minOf(size - 1, size / 2 + 2)),
            (size - 1)..(size - 1),
        ).distinct()
    }
}
