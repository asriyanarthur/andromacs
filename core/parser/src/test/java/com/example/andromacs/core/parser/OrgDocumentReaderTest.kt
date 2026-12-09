package com.example.andromacs.core.parser

import java.io.ByteArrayInputStream
import java.io.StringReader
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Tests for [OrgDocumentReader] and [PathOrgDocumentSource] (S-004 FR-9, T-024).
 */
class OrgDocumentReaderTest {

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
    )

    @Test
    fun `path reader matches direct parser on every fixture`() {
        for (name in fixtures) {
            val path = FixturePaths.org(name)
            val lines = Files.readAllLines(path)

            assertEquals(
                TestDocuments.parse(lines, path = name),
                OrgDocumentReader.read(path, documentPath = name),
                name,
            )
        }
    }

    @Test
    fun `merged planning line keeps both dates and the agenda picks the deadline`() {
        // T-359 (дефект гейта M84): PlanningEdit.set дописывает второй ключ в
        // ту же строку («как Org») — сканер обязан вернуть ОБА поля, селекция
        // повестки — deadline wins (S-051 FR-3). До фикса индекс видел только
        // SCHEDULED, и записанный DEADLINE не менял строку повестки.
        val document = TestDocuments.parse(
            listOf(
                "* TODO Task",
                "SCHEDULED: 2019-06-01 Sat DEADLINE: <2026-12-10 Thu>",
                "note",
            ),
            path = "merged.org",
        )
        val headline = document.roots.single()
        assertEquals("2019-06-01 Sat", headline.planning?.scheduled)
        assertEquals("<2026-12-10 Thu>", headline.planning?.deadline)
        assertEquals(
            java.time.LocalDate.of(2026, 12, 10),
            AgendaDateParser.select(headline)?.date,
        )
        assertEquals("note", headline.body)
    }

    @Test
    fun `input stream and buffered reader overloads match the path reader`() {
        val path = FixturePaths.org("links-and-blocks.org")
        val bytes = Files.readAllBytes(path)
        val expected = OrgDocumentReader.read(path, documentPath = "links.org")

        assertEquals(
            expected,
            OrgDocumentReader.read(ByteArrayInputStream(bytes), path = "links.org"),
        )
        assertEquals(
            expected,
            OrgDocumentReader.read(
                StringReader(String(bytes, Charsets.UTF_8)).buffered(),
                path = "links.org",
            ),
        )
    }

    @Test
    fun `source exposes line count and lazy ranges`() {
        val path = FixturePaths.org("nested.org")
        val lines = Files.readAllLines(path)
        val source = OrgDocumentReader.source(path, documentPath = "nested.org")

        assertEquals(lines.size, source.lineCount)
        assertEquals("nested.org", source.path)
        assertEquals(lines.subList(0, 3), source.readLines(0..2))
        assertEquals(lines.subList(10, 11), source.readLines(10..10))
        assertEquals(lines.subList(0, lines.size), source.readLines(0..lines.lastIndex))
        assertEquals(emptyList(), source.readLines(5..4))
        assertEquals(TestDocuments.parse(lines, "nested.org"), source.readDocument())
    }

    @Test
    fun `source rejects ranges outside the document`() {
        val source = OrgDocumentReader.source(FixturePaths.org("simple.org"))

        assertFailsWith<IllegalArgumentException> { source.readLines(-1..0) }
        assertFailsWith<IllegalArgumentException> { source.readLines(0..source.lineCount) }
        assertFailsWith<IllegalArgumentException> {
            source.readLines(source.lineCount..source.lineCount)
        }
    }

    @Test
    fun `empty and large sources report correct line counts`() {
        val empty = OrgDocumentReader.source(FixturePaths.org("empty.org"))
        assertEquals(0, empty.lineCount)
        assertTrue(empty.readDocument().roots.isEmpty())

        val large = OrgDocumentReader.source(FixturePaths.org("large.org"))
        assertEquals(3_403, large.lineCount)
        assertEquals(1_200, large.readDocument().let { doc ->
            doc.roots.sumOf { root -> 1 + root.children.size }
        })
    }

    @Test
    fun `crlf source keeps CRLF semantics`() {
        val source = OrgDocumentReader.source(FixturePaths.org("crlf.org"))
        val doc = source.readDocument()

        assertEquals(7, doc.lines)
        assertEquals("Windows-style file", doc.roots.single().title)
        assertEquals(5, doc.roots.single().children.single().startLine)
    }
}
