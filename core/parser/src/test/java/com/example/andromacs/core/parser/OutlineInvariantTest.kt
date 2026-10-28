package com.example.andromacs.core.parser

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Structural invariants that must hold for every fixture, independent of the
 * exact snapshot (S-004 AC-2, T-023):
 * headline ranges form a nested forest with exclusive `endLine`, blocks are
 * ordered and stay inside their headline.
 */
class OutlineInvariantTest {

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
    fun `headline ranges are nested and satisfy endLine semantics`() {
        for (name in fixtures) {
            val doc = parse(name)
            val flat = doc.flat()

            assertEquals(
                flat.map { it.startLine }.sorted(),
                flat.map { it.startLine },
                "$name: pre-order must follow source order",
            )

            for (headline in flat) {
                assertTrue(headline.startLine >= 0, "$name: negative start")
                assertTrue(headline.endLine > headline.startLine, "$name: empty range")
                assertTrue(headline.endLine <= doc.lines, "$name: range past EOF")

                val inside = flat.filter { other ->
                    other !== headline &&
                        other.startLine > headline.startLine &&
                        other.startLine < headline.endLine
                }
                for (other in inside) {
                    assertTrue(
                        other.level > headline.level,
                        "$name: ${other.title} (level ${other.level}) inside " +
                            "${headline.title} (level ${headline.level})",
                    )
                }

                if (headline.endLine < doc.lines) {
                    val next = flat.firstOrNull { it.startLine == headline.endLine }
                    assertNotNull(
                        next,
                        "$name: ${headline.title} ends at line ${headline.endLine} " +
                            "but no headline starts there",
                    )
                    assertTrue(
                        next.level <= headline.level,
                        "$name: ${headline.title} closes at ${next.title} with larger level",
                    )
                }

                for (child in headline.children) {
                    assertTrue(child.level > headline.level, "$name: child level")
                    assertTrue(child.startLine > headline.startLine, "$name: child start")
                    assertTrue(child.endLine <= headline.endLine, "$name: child end")
                }
            }

            for (i in flat.indices) {
                for (j in i + 1 until flat.size) {
                    val first = flat[i]
                    val second = flat[j]
                    val nested = first.startLine <= second.startLine &&
                        second.endLine <= first.endLine
                    val disjoint = first.endLine <= second.startLine ||
                        second.endLine <= first.startLine
                    assertTrue(
                        nested || disjoint,
                        "$name: ranges overlap partially: " +
                            "${first.title}[${first.startLine},${first.endLine}) and " +
                            "${second.title}[${second.startLine},${second.endLine})",
                    )
                }
            }
        }
    }

    @Test
    fun `blocks are ordered, non-overlapping and do not escape their headline`() {
        for (name in fixtures) {
            val doc = parse(name)
            val flat = doc.flat()

            var previousEnd = 0
            for (block in doc.blocks) {
                assertTrue(block.startLine >= previousEnd, "$name: overlapping blocks")
                assertTrue(block.endLine > block.startLine, "$name: empty block")
                assertTrue(block.endLine <= doc.lines, "$name: block past EOF")
                previousEnd = block.endLine

                val containing = flat
                    .filter { it.startLine <= block.startLine && block.endLine <= it.endLine }
                    .maxByOrNull { it.level }
                val startsInsideHeadline = flat.any { headline ->
                    headline.startLine <= block.startLine && block.startLine < headline.endLine
                }
                if (startsInsideHeadline) {
                    assertNotNull(
                        containing,
                        "$name: block ${block.startLine}..${block.endLine} escapes its headline",
                    )
                }
            }
        }
    }

    private fun parse(name: String): OrgDocument =
        OrgParser.parse(Files.readAllLines(FixturePaths.org(name)), path = name)

    private fun OrgDocument.flat(): List<Headline> = roots.flatMap { it.flatten() }

    private fun Headline.flatten(): List<Headline> = listOf(this) + children.flatMap { it.flatten() }
}
