package com.example.andromacs.core.parser

import java.io.BufferedReader
import java.io.StringReader
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Document-level tests for [OrgParser] (S-004 FR-2…FR-6, T-022).
 */
class OrgParserTest {

    @Test
    fun `simple fixture builds a tree with exclusive end lines`() {
        val doc = parseFixture("simple.org")

        assertEquals(20, doc.lines)
        assertEquals(
            listOf("Introduction", "First Section", "Second Section"),
            doc.roots.map { it.title },
        )
        assertEquals(listOf(3, 6, 18), doc.roots.map { it.startLine })
        assertEquals(listOf(6, 18, 20), doc.roots.map { it.endLine })
        assertTrue(doc.blocks.isEmpty())

        val first = doc.roots[1]
        assertEquals(listOf("First Subsection", "Second Subsection"), first.children.map { it.title })
        assertEquals(listOf(9, 15), first.children.map { it.startLine })
        assertEquals(listOf(15, 18), first.children.map { it.endLine })

        val level3 = first.children[0].children.single()
        assertEquals(3, level3.level)
        assertEquals("First Level-3 Headline", level3.title)
        assertEquals(12, level3.startLine)
        assertEquals(15, level3.endLine)
    }

    @Test
    fun `nested fixture has exact start and end positions`() {
        val doc = parseFixture("nested.org")

        assertEquals(
            listOf(
                "Level 1",
                "Level 2",
                "Level 3",
                "Level 4",
                "Level 5",
                "Level 6",
                "Level 7",
                "Level 8",
                "Back to Level 3",
                "Back to Level 2",
                "Second Level 1",
            ),
            doc.flat().map { it.title },
        )
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7, 8, 3, 2, 1), doc.flat().map { it.level })
        assertEquals(
            listOf(0, 3, 6, 9, 12, 15, 18, 21, 24, 27, 30),
            doc.flat().map { it.startLine },
        )
        assertEquals(
            listOf(30, 27, 24, 24, 24, 24, 24, 24, 27, 30, 32),
            doc.flat().map { it.endLine },
        )

        // Tree shape: a single deep chain 1 -> ... -> 8, then a second level-3
        // sibling under the level-2 ancestor.
        assertEquals(2, doc.roots.size)
        assertEquals("Second Level 1", doc.roots[1].title)
        val level2 = doc.roots[0].children.first()
        assertEquals(2, level2.level)
        var node = level2
        for (expectedLevel in 3..8) {
            node = node.children.first()
            assertEquals(expectedLevel, node.level)
        }
        assertTrue(node.children.isEmpty())
        assertEquals(
            listOf("Level 3", "Back to Level 3"),
            level2.children.map { it.title },
        )
    }

    @Test
    fun `planning fixture attaches raw values to nearest headline`() {
        val doc = parseFixture("planning.org")
        val headlines = doc.flat()

        assertEquals(22, doc.lines)
        assertEquals(5, headlines.size)
        assertEquals(listOf(11, 11, 15, 19, 22), headlines.map { it.endLine })

        assertEquals(
            Planning(
                scheduled = "<2026-03-01 Sun>",
                deadline = "<2026-04-30 Thu>",
            ),
            headlines[0].planning,
        )
        assertEquals(Planning(closed = "[2026-02-15 Sun]"), headlines[1].planning)
        assertEquals(Planning(deadline = "<2026-03-20 Fri>"), headlines[2].planning)
        assertEquals(Planning(scheduled = "<2026-03-02 Mon +1w>"), headlines[3].planning)
        assertEquals(Planning(scheduled = "<2026-03-03 Tue 10:00>"), headlines[4].planning)

        // Submit tax declaration has a child (DONE Collect documents).
        assertEquals(listOf("Collect documents"), doc.roots[0].children.map { it.title })
    }

    @Test
    fun `planning before the first headline is ignored`() {
        val doc = parseText(
            """
            SCHEDULED: <2026-03-01 Sun>
            * A
            """.trimIndent(),
        )

        assertEquals(2, doc.lines)
        assertEquals(listOf("A"), doc.roots.map { it.title })
        assertNull(doc.roots.single().planning)
    }

    @Test
    fun `first planning value per kind wins`() {
        val doc = parseText(
            """
            * A
            SCHEDULED: <one>
            SCHEDULED: <two>
            DEADLINE: <three>
            CLOSED: <four>
            """.trimIndent(),
        )

        assertEquals(
            Planning(scheduled = "<one>", deadline = "<three>", closed = "<four>"),
            doc.roots.single().planning,
        )
    }

    @Test
    fun `properties fixture maps values and records drawer blocks`() {
        val doc = parseFixture("properties.org")
        val headlines = doc.flat()

        assertEquals(23, doc.lines)
        assertEquals(4, headlines.size)
        assertEquals(listOf(19, 16, 19, 23), headlines.map { it.endLine })

        val alpha = doc.roots[0]
        assertEquals(
            mapOf(
                "ID" to "a1b2c3d4-0000-1111-2222-333344445555",
                "CUSTOM_ID" to "alpha",
                "Effort" to "2h",
            ),
            alpha.properties,
        )
        assertEquals(listOf("ID", "CUSTOM_ID", "Effort"), alpha.properties.keys.toList())
        assertEquals(listOf("Task with effort", "Task without properties"), alpha.children.map { it.title })

        assertEquals(
            mapOf("Effort" to "0:30", "Location" to "Home"),
            alpha.children[0].properties,
        )
        assertTrue(alpha.children[1].properties.isEmpty())
        assertEquals(mapOf("ID" to "beta-id"), doc.roots[1].properties)

        assertEquals(
            listOf(
                Block(3, 8, BlockKind.DRAWER),
                Block(10, 14, BlockKind.DRAWER),
                Block(20, 23, BlockKind.DRAWER),
            ),
            doc.blocks,
        )
    }

    @Test
    fun `empty values and duplicate property keys are supported`() {
        val doc = parseText(
            """
            * A
            :PROPERTIES:
            :Empty:
            :Dup: one
            :Dup: two
            :END:
            """.trimIndent(),
        )

        assertEquals(
            mapOf("Empty" to "", "Dup" to "two"),
            doc.roots.single().properties,
        )
        assertEquals(listOf(Block(1, 6, BlockKind.DRAWER)), doc.blocks)
        assertEquals(6, doc.lines)
    }

    @Test
    fun `unterminated properties drawer ends at EOF`() {
        val doc = parseText(
            """
            * A
            :PROPERTIES:
            :X: 1
            """.trimIndent(),
        )

        assertEquals(mapOf("X" to "1"), doc.roots.single().properties)
        assertEquals(listOf(Block(1, 3, BlockKind.DRAWER)), doc.blocks)
        assertEquals(3, doc.roots.single().endLine)
    }

    @Test
    fun `unterminated properties drawer does not swallow the next headline`() {
        val doc = parseText(
            """
            * A
            :PROPERTIES:
            :X: 1
            * B
            """.trimIndent(),
        )

        assertEquals(listOf("A", "B"), doc.roots.map { it.title })
        assertEquals(mapOf("X" to "1"), doc.roots[0].properties)
        assertEquals(listOf(Block(1, 3, BlockKind.DRAWER)), doc.blocks)
        assertEquals(3, doc.roots[0].endLine)
    }

    @Test
    fun `properties drawer without a headline stays opaque`() {
        val doc = parseText(
            """
            :PROPERTIES:
            :X: 1
            :END:
            * A
            """.trimIndent(),
        )

        assertEquals(listOf(Block(0, 3, BlockKind.DRAWER)), doc.blocks)
        assertTrue(doc.roots.single().properties.isEmpty())
    }

    @Test
    fun `drawers and src blocks are opaque and positioned`() {
        val doc = parseFixture("links-and-blocks.org")
        val lines = Files.readAllLines(FixturePaths.org("links-and-blocks.org"))

        assertEquals(29, doc.lines)
        assertEquals(6, doc.flat().size)
        assertEquals(
            listOf(8, 8, 20, 20, 26, 29),
            doc.flat().map { it.endLine },
        )
        assertEquals(
            listOf(
                Block(9, 14, BlockKind.SRC),
                Block(16, 19, BlockKind.SRC),
                Block(21, 25, BlockKind.DRAWER),
                Block(27, 29, BlockKind.DRAWER),
            ),
            doc.blocks,
        )
        assertTrue(doc.flat().none { it.title.contains("not a headline") })

        assertEquals(SrcBlockOpen("kotlin"), SrcBlockParser.parseOpen(lines[9]))
        assertEquals(SrcBlockOpen("python"), SrcBlockParser.parseOpen(lines[16]))
        assertEquals("LOGBOOK", DrawerParser.openName(lines[21]))
        assertEquals("LOGBOOK", DrawerParser.openName(lines[27]))
    }

    @Test
    fun `unclosed src block extends to EOF and hides headlines`() {
        val doc = parseText(
            """
            * A
            #+BEGIN_SRC kotlin
            * Fake headline
            :PROPERTIES:
            :X: 1
            """.trimIndent(),
        )

        assertEquals(listOf("A"), doc.flat().map { it.title })
        assertEquals(listOf(Block(1, 5, BlockKind.SRC)), doc.blocks)
        assertEquals(5, doc.roots.single().endLine)
        assertTrue(doc.roots.single().properties.isEmpty())
    }

    @Test
    fun `END outside a drawer is ordinary text`() {
        val doc = parseText(
            """
            :END:
            * A
            :END:
            text
            :X: 1
            """.trimIndent(),
        )

        assertTrue(doc.blocks.isEmpty())
        assertTrue(doc.roots.single().properties.isEmpty())
        assertEquals(listOf("A"), doc.flat().map { it.title })
        assertEquals(5, doc.roots.single().endLine)
    }

    @Test
    fun `nested drawer and src openers are ignored inside opaque blocks`() {
        val drawerDoc = parseText(
            """
            * A
            :LOGBOOK:
            :INNER:
            SCHEDULED: <ignored>
            :X: 1
            :END:
            * B
            """.trimIndent(),
        )
        assertEquals(listOf(Block(1, 6, BlockKind.DRAWER)), drawerDoc.blocks)
        assertEquals(listOf("A", "B"), drawerDoc.roots.map { it.title })
        assertNull(drawerDoc.roots[0].planning)
        assertTrue(drawerDoc.roots[0].properties.isEmpty())

        val srcDoc = parseText(
            """
            * A
            #+BEGIN_SRC
            #+BEGIN_SRC
            #+END_SRC
            * B
            """.trimIndent(),
        )
        assertEquals(listOf(Block(1, 4, BlockKind.SRC)), srcDoc.blocks)
        assertEquals(listOf("A", "B"), srcDoc.roots.map { it.title })
    }

    @Test
    fun `children are nested by level and end at the next sibling`() {
        val doc = parseText(
            """
            * A
            ** B
            *** C
            ** D
            * E
            """.trimIndent(),
        )

        val a = doc.roots[0]
        val e = doc.roots[1]
        val b = a.children[0]
        val c = b.children.single()
        val d = a.children[1]

        assertEquals(listOf("B", "D"), a.children.map { it.title })
        assertEquals(listOf("C"), b.children.map { it.title })
        assertTrue(c.children.isEmpty())
        assertTrue(d.children.isEmpty())

        assertEquals(listOf(0, 1, 2, 3, 4), doc.flat().map { it.startLine })
        assertEquals(listOf(4, 3, 3, 4, 5), doc.flat().map { it.endLine })
        assertEquals(5, e.endLine)
    }

    @Test
    fun `empty file has no roots and no lines`() {
        val doc = parseFixture("empty.org")

        assertEquals(0, doc.lines)
        assertTrue(doc.roots.isEmpty())
        assertTrue(doc.blocks.isEmpty())
    }

    @Test
    fun `no final newline still yields the last line`() {
        val doc = parseFixture("no-final-newline.org")

        assertEquals(2, doc.lines)
        assertEquals("First headline", doc.roots.single().title)
        assertEquals(0, doc.roots.single().startLine)
        assertEquals(2, doc.roots.single().endLine)
    }

    @Test
    fun `crlf fixture and raw CRLF lines are parsed`() {
        val doc = parseFixture("crlf.org")
        assertEquals(7, doc.lines)
        assertEquals("TODO", doc.roots.single().todoKeyword)
        assertEquals("Windows-style file", doc.roots.single().title)
        assertEquals(7, doc.roots.single().endLine)

        val raw = OrgParser.parse(
            listOf(
                "* TODO Task\r",
                "SCHEDULED: <2026-03-01 Sun>\r",
                ":PROPERTIES:\r",
                ":X: 1\r",
                ":END:\r",
            ),
        )
        val headline = raw.roots.single()
        assertEquals("Task", headline.title)
        assertEquals(Planning(scheduled = "<2026-03-01 Sun>"), headline.planning)
        assertEquals(mapOf("X" to "1"), headline.properties)
        assertEquals(listOf(Block(2, 5, BlockKind.DRAWER)), raw.blocks)
    }

    @Test
    fun `BOM at the start of the document is ignored`() {
        val doc = parseText("\uFEFF* BOM title\nbody")

        assertEquals(2, doc.lines)
        assertEquals("BOM title", doc.roots.single().title)
        assertEquals(0, doc.roots.single().startLine)
    }

    @Test
    fun `reader overload matches the sequence overload`() {
        val text = """
            #+TITLE: Reader
            * TODO A
            SCHEDULED: <2026-03-01 Sun>
            ** B
            #+BEGIN_SRC kotlin
            * not a headline
            #+END_SRC
        """.trimIndent()

        val fromReader = OrgParser.parse(BufferedReader(StringReader(text)), path = "reader.org")
        val fromIterable = OrgParser.parse(text.lines(), path = "reader.org")

        assertEquals(fromIterable, fromReader)
        assertEquals("reader.org", fromReader.path)
    }

    @Test
    fun `random documents never break model invariants`() {
        val alphabet = "* \t:#[]ABCabcЭЮЯ\n+_@%".toCharArray()
        val random = kotlin.random.Random(seed = 20261030)

        repeat(500) { iteration ->
            val lineCount = random.nextInt(0, 40)
            val lines = List(lineCount) {
                buildString {
                    repeat(random.nextInt(0, 30)) {
                        append(alphabet[random.nextInt(alphabet.size)])
                    }
                }
            }
            val doc = OrgParser.parse(lines)
            val flattened = doc.flat()

            assertEquals(lineCount, doc.lines)
            for (headline in flattened) {
                assertTrue(headline.startLine >= 0, "iteration $iteration")
                assertTrue(headline.endLine > headline.startLine, "iteration $iteration")
                assertTrue(headline.endLine <= doc.lines, "iteration $iteration")
                for (child in headline.children) {
                    assertTrue(child.level > headline.level, "iteration $iteration")
                    assertTrue(child.startLine > headline.startLine, "iteration $iteration")
                    assertTrue(child.endLine <= headline.endLine, "iteration $iteration")
                }
            }
            for (block in doc.blocks) {
                assertTrue(block.startLine >= 0, "iteration $iteration")
                assertTrue(block.endLine > block.startLine, "iteration $iteration")
                assertTrue(block.endLine <= doc.lines, "iteration $iteration")
            }
        }
    }

    private fun parseFixture(name: String): OrgDocument =
        OrgParser.parse(Files.readAllLines(FixturePaths.org(name)).asSequence(), path = name)

    private fun parseText(text: String): OrgDocument =
        OrgParser.parse(text.lineSequence(), path = "test.org")

    private fun OrgDocument.flat(): List<Headline> = roots.flatMap { it.flatten() }

    private fun Headline.flatten(): List<Headline> = listOf(this) + children.flatMap { it.flatten() }
}
