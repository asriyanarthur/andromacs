package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Смоук-прогон Rust-ядра по всем golden-фикстурам (T-021 → T-098).
 *
 * Ожидаемые числа зафиксированы здесь намеренно: они делают регрессии
 * грамматики заголовков видимыми, пока полные golden-снапшоты (T-023) покрывают
 * лишь часть фикстур. Источники читаются из `test-fixtures/org/` через
 * `andromacs.fixtures.dir` (без копий).
 */
class FixtureSmokeTest {

    private fun headlines(name: String): List<Headline> =
        TestDocuments.parseFixture(name).flat()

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
            assertEquals(count, headlines(name).size, "headline count in $name")
        }
    }

    @Test
    fun `todo fixture metadata`() {
        val todo = headlines("todo.org")

        assertEquals(
            listOf(2, 3, 1, 1),
            listOf("TODO", "DONE", "NEXT", "WAITING").map { keyword ->
                todo.count { it.todoKeyword == keyword }
            },
        )
        assertEquals(3, todo.count { it.priority != null })
        assertEquals(listOf('A', 'B', 'C'), todo.mapNotNull { it.priority })
        assertEquals(9, todo.sumOf { it.tags.size })
        assertEquals(
            listOf("home", "chore"),
            todo.first().tags,
        )
    }

    @Test
    fun `unicode fixture keeps cyrillic titles and tags`() {
        val unicode = headlines("unicode.org")

        assertEquals("Привет, мир", unicode.first().title)
        assertEquals(listOf("работа", "дом"), unicode[2].tags)
        assertEquals("Задача с тегами", unicode[2].title)
        assertEquals(1, unicode.count { it.todoKeyword == "TODO" })
    }

    @Test
    fun `nested fixture exposes all levels 1 to 8`() {
        assertEquals(
            listOf(1, 2, 3, 4, 5, 6, 7, 8, 3, 2, 1),
            headlines("nested.org").map { it.level },
        )
    }

    @Test
    fun `planning fixture keeps todo keywords without priorities`() {
        val planning = headlines("planning.org")

        assertEquals(2, planning.count { it.todoKeyword == "TODO" })
        assertEquals(1, planning.count { it.todoKeyword == "DONE" })
        assertEquals(1, planning.count { it.todoKeyword == "NEXT" })
        assertEquals(1, planning.count { it.todoKeyword == null })
        assertTrue(planning.all { it.priority == null })
    }

    @Test
    fun `large fixture aggregates match the generator`() {
        val large = headlines("large.org")

        assertEquals(1_200, large.size)
        assertEquals(200, large.count { it.todoKeyword == null })
        assertEquals(1_000, large.count { it.todoKeyword == "TODO" })
        assertEquals(1_000, large.count { it.priority == 'A' })
        assertEquals(1_000, large.count { it.tags == listOf("work") })
    }

    @Test
    fun `links and blocks do not produce false headlines`() {
        val links = headlines("links-and-blocks.org")

        assertEquals(6, links.size)
        assertTrue(links.none { it.title.contains("not a headline") })
        assertEquals(
            listOf(
                "Section with links",
                "File link",
                "Section with a source block",
                "Python block",
                "Section with a drawer",
                "Unclosed drawer at EOF",
            ),
            links.map { it.title },
        )
    }

    @Test
    fun `crlf and no-final-newline fixtures are split into normal lines`() {
        val crlf = headlines("crlf.org")
        assertEquals("TODO", crlf.first().todoKeyword)
        assertEquals("Windows-style file", crlf.first().title)
        assertEquals("Second headline", crlf[1].title)

        assertEquals("First headline", headlines("no-final-newline.org").single().title)
    }

    private fun OrgDocument.flat(): List<Headline> = roots.flatMap { it.flatten() }

    private fun Headline.flatten(): List<Headline> = listOf(this) + children.flatMap { it.flatten() }
}
