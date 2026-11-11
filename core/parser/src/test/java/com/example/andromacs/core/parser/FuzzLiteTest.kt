package com.example.andromacs.core.parser

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Fuzz-lite (S-004 AC-5, T-021 AC-2; T-098 — через Rust-ядро).
 *
 * Случайные строки не должны приводить к падению разбора и не должны ломать
 * позиционные инварианты документа (заголовки упорядочены, диапазоны не выходят
 * за пределы файла). Сид фиксирован, поэтому падения воспроизводимы.
 */
class FuzzLiteTest {

    private val alphabet = (
        "* \t:#[]ABCabcXYZ0123-+_@%," +
            "аяПривет日🚀\r" +
            "TODO DONE NEXT WAITING"
        ).toCharArray()

    @Test
    fun `random documents never throw and keep positions consistent`() {
        val random = Random(seed = 20261029)

        repeat(500) { iteration ->
            val lineCount = random.nextInt(0, 40)
            val lines = List(lineCount) { randomLine(random) }

            // Разбор не бросает на произвольном вводе…
            val document = TestDocuments.parse(lines)

            // …и детерминирован.
            assertEquals(document, TestDocuments.parse(lines), "нестабильный разбор на итерации $iteration")

            val flat = document.flat()
            assertEquals(
                flat.map { it.startLine }.sorted(),
                flat.map { it.startLine },
                "итерация $iteration: заголовки вне порядка источника",
            )
            for (headline in flat) {
                assertTrue(headline.startLine >= 0, "итерация $iteration: отрицательный startLine")
                assertTrue(headline.endLine > headline.startLine, "итерация $iteration: пустой диапазон")
                assertTrue(
                    headline.endLine <= document.lines,
                    "итерация $iteration: диапазон за пределами документа",
                )
                assertTrue(headline.level >= 1, "итерация $iteration: неположительный уровень")
            }
            for (block in document.blocks) {
                assertTrue(block.startLine >= 0, "итерация $iteration: отрицательный блок")
                assertTrue(block.endLine > block.startLine, "итерация $iteration: пустой блок")
                assertTrue(
                    block.endLine <= document.lines,
                    "итерация $iteration: блок за пределами документа",
                )
            }
        }
    }

    private fun randomLine(random: Random): String {
        val length = random.nextInt(0, 64)
        return buildString(length) {
            repeat(length) {
                append(alphabet[random.nextInt(alphabet.size)])
            }
        }
    }

    private fun OrgDocument.flat(): List<Headline> = roots.flatMap { it.flatten() }

    private fun Headline.flatten(): List<Headline> = listOf(this) + children.flatMap { it.flatten() }
}
