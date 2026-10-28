package com.example.andromacs.core.parser

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Smoke run of [HeadlineParser] over every golden fixture (T-021, docs/08).
 *
 * The expected numbers are pinned here on purpose: they make regressions in the
 * headline grammar visible until the full golden outline snapshots arrive in
 * T-023. Sources are read from `test-fixtures/org/` via
 * `andromacs.fixtures.dir` (no copies).
 */
class FixtureSmokeTest {

    private fun parse(name: String): List<HeadlineSpec> =
        Files.readAllLines(FixturePaths.org(name)).mapNotNull { line ->
            HeadlineParser.parseHeadline(line)
        }

    @Test
    fun `headline counts per fixture`() {
        val expected = mapOf(
            "empty.org" to 0,
            "no-final-newline.org" to 1,
            "crlf.org" to 2,
            "simple.org" to 6,
            "todo.org" to 7,
            "unicode.org" to 5,
            "links-and-blocks.org" to 6,
            "nested.org" to 11,
            "planning.org" to 5,
            "properties.org" to 4,
            "large.org" to 1_200,
        )

        for ((name, count) in expected) {
            assertEquals(count, parse(name).size, "headline count in $name")
        }
    }

    @Test
    fun `todo fixture metadata`() {
        val headlines = parse("todo.org")

        assertEquals(
            listOf(2, 3, 1, 1),
            listOf("TODO", "DONE", "NEXT", "WAITING").map { keyword ->
                headlines.count { it.todoKeyword == keyword }
            },
        )
        assertEquals(3, headlines.count { it.priority != null })
        assertEquals(listOf('A', 'B', 'C'), headlines.mapNotNull { it.priority })
        assertEquals(9, headlines.sumOf { it.tags.size })
        assertEquals(
            listOf("home", "chore"),
            headlines.first().tags,
        )
    }

    @Test
    fun `unicode fixture keeps cyrillic titles and tags`() {
        val headlines = parse("unicode.org")

        assertEquals("Привет, мир", headlines.first().title)
        assertEquals(listOf("работа", "дом"), headlines[2].tags)
        assertEquals("Задача с тегами", headlines[2].title)
        assertEquals(1, headlines.count { it.todoKeyword == "TODO" })
    }

    @Test
    fun `nested fixture exposes all levels 1 to 8`() {
        assertEquals(
            listOf(1, 2, 3, 4, 5, 6, 7, 8, 3, 2, 1),
            parse("nested.org").map { it.level },
        )
    }

    @Test
    fun `planning fixture keeps todo keywords without priorities`() {
        val headlines = parse("planning.org")

        assertEquals(2, headlines.count { it.todoKeyword == "TODO" })
        assertEquals(1, headlines.count { it.todoKeyword == "DONE" })
        assertEquals(1, headlines.count { it.todoKeyword == "NEXT" })
        assertEquals(1, headlines.count { it.todoKeyword == null })
        assertTrue(headlines.all { it.priority == null })
    }

    @Test
    fun `large fixture aggregates match the generator`() {
        val headlines = parse("large.org")

        assertEquals(1_200, headlines.size)
        assertEquals(200, headlines.count { it.todoKeyword == null })
        assertEquals(1_000, headlines.count { it.todoKeyword == "TODO" })
        assertEquals(1_000, headlines.count { it.priority == 'A' })
        assertEquals(1_000, headlines.count { it.tags == listOf("work") })
    }

    @Test
    fun `links and blocks do not produce false headlines`() {
        val headlines = parse("links-and-blocks.org")

        assertEquals(6, headlines.size)
        assertTrue(headlines.none { it.title.contains("not a headline") })
        assertEquals(
            listOf(
                "Section with links",
                "File link",
                "Section with a source block",
                "Python block",
                "Section with a drawer",
                "Unclosed drawer at EOF",
            ),
            headlines.map { it.title },
        )
    }

    @Test
    fun `crlf and no-final-newline fixtures are split into normal lines`() {
        val crlf = parse("crlf.org")
        assertEquals("TODO", crlf.first().todoKeyword)
        assertEquals("Windows-style file", crlf.first().title)
        assertEquals("Second headline", crlf[1].title)

        assertEquals("First headline", parse("no-final-newline.org").single().title)
    }

    @Test
    fun `classifier counts on the simple fixture`() {
        val counts = Files.readAllLines(FixturePaths.org("simple.org"))
            .groupingBy { line -> OrgLineClassifier.classify(line) }
            .eachCount()

        assertEquals(6, counts[OrgLineType.HEADLINE])
        assertEquals(2, counts[OrgLineType.KEYWORD])
        assertEquals(12, counts[OrgLineType.TEXT])
        assertEquals(20, counts.values.sum())
    }
}
