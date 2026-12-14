package com.example.andromacs.core.parser

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Org face scanner tests (S-030 FR-A, T-167).
 *
 * Covers every line class of FR-A3, every inline construct of FR-A4, the block
 * states of FR-A2, the edge cases of S-030 §8, the invariants of FR-A5 and a
 * fuzz pass (seed fixed, so a failure is reproducible).
 */
class OrgFaceScannerTest {

    // ------------------------------------------------------------------
    // Headings (FR-A3)
    // ------------------------------------------------------------------

    @Test
    fun `heading level one paints the stars and the title`() {
        val spans = scan("* Title")

        assertEquals(
            listOf(
                OrgFaceSpan(0, 1, OrgFace.HEADING, level = 1),
                OrgFaceSpan(2, 7, OrgFace.HEADING, level = 1),
            ),
            spans,
        )
    }

    @Test
    fun `heading with TODO and tags yields three kinds of faces`() {
        val spans = scan("* TODO Задача :tag:")

        assertEquals(OrgFace.HEADING, spans[0].face)
        assertEquals(OrgFace.TODO_KEYWORD, spans[1].face)
        assertEquals(2 until 6, spans[1].start until spans[1].end)
        assertEquals(OrgFace.HEADING, spans[2].face)
        assertEquals("Задача", "* TODO Задача :tag:".substring(spans[2].start, spans[2].end))
        assertEquals(OrgFace.TAGS, spans.last().face)
        assertEquals(":tag:", "* TODO Задача :tag:".substring(spans.last().start, spans.last().end))
        assertInvariants("* TODO Задача :tag:", spans)
    }

    @Test
    fun `done keyword of the default set is a DONE face`() {
        val spans = scan("** DONE x")

        assertEquals(OrgFace.DONE_KEYWORD, spans[1].face)
        assertEquals(3 until 7, spans[1].start until spans[1].end)
        assertEquals(2, spans[0].level)
    }

    @Test
    fun `keyword missing from the set stays plain text`() {
        val spans = scan("* PROJ x")

        assertTrue(spans.none { it.face == OrgFace.TODO_KEYWORD })
        assertTrue(spans.none { it.face == OrgFace.DONE_KEYWORD })
        assertTrue(spans.all { it.face == OrgFace.HEADING })
    }

    @Test
    fun `custom keyword set is honoured`() {
        val keywords = TodoKeywordSet(active = listOf("PROJ"), done = listOf("KILL"))
        val lines = listOf("* PROJ x", "** KILL y")
        val text = lines.joinToString("\n")
        val spans = OrgFaceScanner.scanBlock(lines, keywords)

        val active = spans.single { it.face == OrgFace.TODO_KEYWORD }
        assertEquals("PROJ", text.substring(active.start, active.end))
        val done = spans.single { it.face == OrgFace.DONE_KEYWORD }
        assertEquals("KILL", text.substring(done.start, done.end))
    }

    @Test
    fun `priority cookie is a separate face`() {
        val spans = scan("* TODO [#A] Task")

        val priority = spans.single { it.face == OrgFace.PRIORITY }
        assertEquals("[#A]", "* TODO [#A] Task".substring(priority.start, priority.end))
        assertInvariants("* TODO [#A] Task", spans)
    }

    @Test
    fun `heading level above eight is clamped to eight`() {
        val spans = scan("********* deep")

        assertEquals(OrgFace.HEADING, spans[0].face)
        assertEquals(9, spans[0].end)
        assertEquals(OrgFaceScanner.MAX_HEADING_LEVEL, spans[0].level)
    }

    @Test
    fun `stars alone are a heading of the matching level`() {
        val spans = scan("***")

        assertEquals(listOf(OrgFaceSpan(0, 3, OrgFace.HEADING, level = 3)), spans)
    }

    @Test
    fun `stars without a following space are not a heading`() {
        val text = "*bold*"
        val spans = scan(text)

        assertTrue(spans.none { it.face == OrgFace.HEADING })
        assertEquals(listOf(OrgFaceSpan(1, 5, OrgFace.BOLD)), spans)
    }

    @Test
    fun `heading title carries inline faces and heading gaps around them`() {
        val text = "* Hello *world*"
        val spans = scan(text)

        assertEquals(
            listOf(
                OrgFaceSpan(0, 1, OrgFace.HEADING, level = 1),
                OrgFaceSpan(2, 9, OrgFace.HEADING, level = 1),
                OrgFaceSpan(9, 14, OrgFace.BOLD),
                OrgFaceSpan(14, 15, OrgFace.HEADING, level = 1),
            ),
            spans,
        )
        assertEquals("world", text.substring(spans[2].start, spans[2].end))
    }

    // ------------------------------------------------------------------
    // Block states (FR-A2)
    // ------------------------------------------------------------------

    @Test
    fun `closed source block yields two delimiters and a body`() {
        val lines = listOf("#+BEGIN_SRC kotlin", "val x = 1", "#+END_SRC")
        val spans = OrgFaceScanner.scanBlock(lines)

        assertEquals(
            listOf(
                OrgFaceSpan(0, 18, OrgFace.BLOCK_DELIM),
                OrgFaceSpan(19, 28, OrgFace.BLOCK_BODY),
                OrgFaceSpan(29, 38, OrgFace.BLOCK_DELIM),
            ),
            spans,
        )
        assertInvariants(lines.joinToString("\n"), spans)
    }

    @Test
    fun `unclosed block keeps the body state to the end`() {
        val lines = listOf("#+BEGIN_SRC", "int a;", "int b;")
        val spans = OrgFaceScanner.scanBlock(lines)

        assertEquals(OrgFace.BLOCK_DELIM, spans[0].face)
        assertEquals(listOf(OrgFace.BLOCK_BODY, OrgFace.BLOCK_BODY), spans.drop(1).map { it.face })
        assertEquals("int a;", lines.joinToString("\n").substring(spans[1].start, spans[1].end))
    }

    @Test
    fun `block delimiters are case insensitive`() {
        val lines = listOf("#+begin_src", "x", "#+end_src")
        val spans = OrgFaceScanner.scanBlock(lines)

        assertEquals(OrgFace.BLOCK_DELIM, spans[0].face)
        assertEquals(OrgFace.BLOCK_BODY, spans[1].face)
        assertEquals(OrgFace.BLOCK_DELIM, spans[2].face)
    }

    @Test
    fun `inside a block a comment-looking line stays block body`() {
        val lines = listOf("#+BEGIN_EXAMPLE", "# not a comment", "#+END_EXAMPLE")
        val spans = OrgFaceScanner.scanBlock(lines)

        assertEquals(OrgFace.BLOCK_BODY, spans[1].face)
    }

    @Test
    fun `meta and comment lines get their own faces`() {
        val spans = OrgFaceScanner.scanBlock(listOf("#+TITLE: Test", "# a comment"))

        assertEquals(OrgFace.META_LINE, spans[0].face)
        assertEquals(0 until 13, spans[0].start until spans[0].end)
        assertEquals(OrgFace.COMMENT, spans[1].face)
        assertEquals(14 until 25, spans[1].start until spans[1].end)
    }

    // ------------------------------------------------------------------
    // Drawers and properties (FR-A3)
    // ------------------------------------------------------------------

    @Test
    fun `drawer delimiters are DRAWER and the body is plain`() {
        val lines = listOf(":LOGBOOK:", "*bold* text", ":END:")
        val text = lines.joinToString("\n")
        val spans = OrgFaceScanner.scanBlock(lines)

        assertEquals(listOf(OrgFace.DRAWER, OrgFace.DRAWER), spans.map { it.face })
        assertEquals(":LOGBOOK:", text.substring(spans[0].start, spans[0].end))
        assertEquals(":END:", text.substring(spans[1].start, spans[1].end))
    }

    @Test
    fun `properties drawer paints the keys only`() {
        val lines = listOf(":PROPERTIES:", ":ID: abc", ":END:")
        val spans = OrgFaceScanner.scanBlock(lines)

        assertEquals(3, spans.size)
        assertEquals(OrgFace.DRAWER, spans[0].face)
        assertEquals(":ID:", lines.joinToString("\n").substring(spans[1].start, spans[1].end))
        assertEquals(OrgFace.DRAWER, spans[2].face)
        assertInvariants(lines.joinToString("\n"), spans)
    }

    @Test
    fun `drawer without END does not throw and stays plain`() {
        val lines = listOf(":LOGBOOK:", "anything *here*")
        val spans = OrgFaceScanner.scanBlock(lines)

        assertEquals(listOf(OrgFaceSpan(0, 9, OrgFace.DRAWER)), spans)
    }

    // ------------------------------------------------------------------
    // Planning and lists (FR-A3)
    // ------------------------------------------------------------------

    @Test
    fun `planning keyword and timestamp are separate faces`() {
        val text = "SCHEDULED: <2026-11-14 Fri>"
        val spans = OrgFaceScanner.scanBlock(listOf(text))

        assertEquals(OrgFaceSpan(0, 10, OrgFace.SPECIAL_KEYWORD), spans[0])
        assertEquals(OrgFace.TIMESTAMP, spans[1].face)
        assertEquals("<2026-11-14 Fri>", text.substring(spans[1].start, spans[1].end))
    }

    @Test
    fun `planning keys are case insensitive`() {
        val spans = OrgFaceScanner.scanBlock(listOf("deadline: [2026-11-14 Sun]"))

        assertEquals(OrgFace.SPECIAL_KEYWORD, spans[0].face)
        assertEquals(0 until 9, spans[0].start until spans[0].end)
        assertEquals(OrgFace.TIMESTAMP, spans[1].face)
    }

    @Test
    fun `list bullets of all four shapes are LIST_BULLET`() {
        val cases = mapOf(
            "- item" to (0 until 1),
            "+ item" to (0 until 1),
            "1. item" to (0 until 2),
            "1) item" to (0 until 2),
            "  10. item" to (2 until 5),
        )

        for ((line, expected) in cases) {
            val spans = OrgFaceScanner.scanBlock(listOf(line))
            val bullet = spans.first()
            assertEquals(OrgFace.LIST_BULLET, bullet.face, line)
            assertEquals(expected, bullet.start until bullet.end, line)
            assertInvariants(line, spans)
        }
    }

    // ------------------------------------------------------------------
    // Inline emphasis (FR-A4)
    // ------------------------------------------------------------------

    @Test
    fun `six emphasis markers produce six faces with markers excluded`() {
        val text = "*bold* /it/ _u_ +s+ ~c~ =v="
        val spans = OrgFaceScanner.scanInline(text)

        assertEquals(
            listOf(
                OrgFaceSpan(1, 5, OrgFace.BOLD),
                OrgFaceSpan(8, 10, OrgFace.ITALIC),
                OrgFaceSpan(13, 14, OrgFace.UNDERLINE),
                OrgFaceSpan(17, 18, OrgFace.STRIKE),
                OrgFaceSpan(21, 22, OrgFace.CODE),
                OrgFaceSpan(25, 26, OrgFace.VERBATIM),
            ),
            spans,
        )
        assertEquals("bold", text.substring(1, 5))
        assertEquals("it", text.substring(8, 10))
    }

    @Test
    fun `unclosed emphasis yields no span`() {
        assertTrue(OrgFaceScanner.scanInline("*bold").isEmpty())
        assertTrue(OrgFaceScanner.scanInline("/italic").isEmpty())
        assertTrue(OrgFaceScanner.scanInline("=verbatim").isEmpty())
    }

    @Test
    fun `emphasis requires Org border characters`() {
        assertTrue(OrgFaceScanner.scanInline("a*b*c").isEmpty(), "no space before the marker")
        assertTrue(OrgFaceScanner.scanInline("*bold *").isEmpty(), "space before the closing marker")
        assertTrue(OrgFaceScanner.scanInline("* bold*").isEmpty(), "space after the opening marker")
        assertEquals(
            listOf(OrgFaceSpan(2, 6, OrgFace.BOLD)),
            OrgFaceScanner.scanInline("(*bold*)"),
        )
        assertEquals(
            listOf(OrgFaceSpan(3, 7, OrgFace.BOLD)),
            OrgFaceScanner.scanInline("x *bold*, y"),
        )
    }

    @Test
    fun `word internal underscore is not an emphasis`() {
        assertTrue(OrgFaceScanner.scanInline("snake_case_name").isEmpty())
        assertTrue(OrgFaceScanner.scanInline("foo_bar").isEmpty())
        assertEquals(
            listOf(OrgFaceSpan(1, 6, OrgFace.UNDERLINE)),
            OrgFaceScanner.scanInline("_under_ x"),
        )
    }

    @Test
    fun `doubled markers are not emphasis`() {
        assertTrue(OrgFaceScanner.scanInline("**bold**").isEmpty())
        assertTrue(OrgFaceScanner.scanInline("__under__").isEmpty())
    }

    // ------------------------------------------------------------------
    // Links (FR-A4)
    // ------------------------------------------------------------------

    @Test
    fun `bracket link with a label is one LINK span and a clickable target`() {
        val text = "see [[https://x][label]] now"
        val spans = OrgFaceScanner.scanInline(text)
        val link = spans.single()

        assertEquals(OrgFace.LINK, link.face)
        assertEquals("[[https://x][label]]", text.substring(link.start, link.end))
        val links = OrgFaceScanner.links(text)
        assertEquals(1, links.size)
        assertEquals("https://x", links[0].target)
        assertEquals(link.start, links[0].start)
        assertEquals(link.end, links[0].end)
    }

    @Test
    fun `plain bracket link without a label keeps its target`() {
        val links = OrgFaceScanner.links("[[target]]")

        assertEquals(listOf(OrgInlineLink(0, 10, "target")), links)
        assertEquals(listOf(OrgFaceSpan(0, 10, OrgFace.LINK)), OrgFaceScanner.scanInline("[[target]]"))
    }

    @Test
    fun `angle autolink is a LINK span`() {
        val text = "<https://e.com>"
        val links = OrgFaceScanner.links(text)

        assertEquals(listOf(OrgInlineLink(0, 15, "https://e.com")), links)
        assertEquals(OrgFace.LINK, OrgFaceScanner.scanInline(text).single().face)
    }

    @Test
    fun `bare url is a link with trailing punctuation stripped`() {
        val text = "see https://e.com."
        val links = OrgFaceScanner.links(text)

        assertEquals(listOf(OrgInlineLink(4, 17, "https://e.com")), links)
        assertEquals(OrgFaceSpan(4, 17, OrgFace.LINK), OrgFaceScanner.scanInline(text).single())
    }

    @Test
    fun `url inside a word is not a link`() {
        assertTrue(OrgFaceScanner.links("xhttp://e.com").isEmpty())
    }

    @Test
    fun `emphasis crossing a link is not produced`() {
        val text = "*see [[https://x]]*"
        val spans = OrgFaceScanner.scanInline(text)

        assertEquals(listOf(OrgFace.LINK), spans.map { it.face })
    }

    // ------------------------------------------------------------------
    // Timestamps (FR-A4)
    // ------------------------------------------------------------------

    @Test
    fun `angle and square timestamps are both recognised`() {
        val text = "<2026-11-14 Fri> and [2026-11-14]"
        val spans = OrgFaceScanner.scanInline(text)

        assertEquals(
            listOf(
                OrgFaceSpan(0, 16, OrgFace.TIMESTAMP),
                OrgFaceSpan(21, 33, OrgFace.TIMESTAMP),
            ),
            spans,
        )
        assertEquals("<2026-11-14 Fri>", text.substring(0, 16))
        assertEquals("[2026-11-14]", text.substring(21, 33))
    }

    @Test
    fun `angle brackets without a date are not a timestamp`() {
        assertTrue(OrgFaceScanner.scanInline("<a b>").isEmpty())
        assertTrue(OrgFaceScanner.scanInline("a [b] c").isEmpty())
    }

    // ------------------------------------------------------------------
    // Edge cases (S-030 §8) and block offsets
    // ------------------------------------------------------------------

    @Test
    fun `empty input yields empty lists`() {
        assertTrue(OrgFaceScanner.scanBlock(emptyList()).isEmpty())
        assertTrue(OrgFaceScanner.scanBlock(listOf("")).isEmpty())
        assertTrue(OrgFaceScanner.scanBlock(listOf("", "   ", "\t")).isEmpty())
        assertTrue(OrgFaceScanner.scanInline("").isEmpty())
        assertTrue(OrgFaceScanner.links("").isEmpty())
    }

    @Test
    fun `offsets follow the joined text of the window`() {
        val lines = listOf("body", "* Title")
        val text = lines.joinToString("\n")
        val spans = OrgFaceScanner.scanBlock(lines)

        assertEquals(5, spans[0].start)
        assertEquals("*", text.substring(spans[0].start, spans[0].end))
        assertEquals("Title", text.substring(spans[1].start, spans[1].end))
        assertInvariants(text, spans)
    }

    @Test
    fun `crlf leaves the carriage return inside the spans`() {
        val lines = listOf("* TODO x\r", "body *b*\r")
        val text = lines.joinToString("\n")
        val spans = OrgFaceScanner.scanBlock(lines)

        assertEquals(
            listOf(
                OrgFaceSpan(0, 1, OrgFace.HEADING, level = 1),
                OrgFaceSpan(2, 6, OrgFace.TODO_KEYWORD),
                OrgFaceSpan(7, 8, OrgFace.HEADING, level = 1),
                OrgFaceSpan(16, 17, OrgFace.BOLD),
            ),
            spans,
        )
        assertEquals("b", text.substring(spans.last().start, spans.last().end))
        assertInvariants(text, spans)
    }

    // ------------------------------------------------------------------
    // Org tables (S-033 FR-C1, TC-6)
    // ------------------------------------------------------------------

    @Test
    fun `table row is one TABLE span over the whole line`() {
        val line = "| x | y |"
        val spans = OrgFaceScanner.scanBlock(listOf(line))

        assertEquals(listOf(OrgFaceSpan(0, line.length, OrgFace.TABLE)), spans)
        assertEquals(line, line.substring(spans[0].start, spans[0].end))
        assertInvariants(line, spans)
    }

    @Test
    fun `table row has no inline faces`() {
        val line = "|  *bold* | =v= | [[https://example.com]] |"
        val spans = OrgFaceScanner.scanBlock(listOf(line))

        assertEquals(1, spans.size, "inline markup inside a table row must not be split")
        assertEquals(OrgFace.TABLE, spans[0].face)
        assertInvariants(line, spans)
    }

    @Test
    fun `indented table row covers the leading whitespace`() {
        val line = "  | a | b |"
        val spans = OrgFaceScanner.scanBlock(listOf(line))

        assertEquals(listOf(OrgFaceSpan(0, line.length, OrgFace.TABLE)), spans)
        assertInvariants(line, spans)
    }

    @Test
    fun `table row inside an example block stays BLOCK_BODY`() {
        val lines = listOf("#+BEGIN_EXAMPLE", "| x | y |", "#+END_EXAMPLE")
        val spans = OrgFaceScanner.scanBlock(lines)

        assertEquals(
            listOf(OrgFace.BLOCK_DELIM, OrgFace.BLOCK_BODY, OrgFace.BLOCK_DELIM),
            spans.map { it.face },
        )
        assertTrue(spans.none { it.face == OrgFace.TABLE })
        assertInvariants(lines.joinToString("\n"), spans)
    }

    @Test
    fun `table row inside a properties drawer keeps the drawer behaviour`() {
        val lines = listOf(":PROPERTIES:", "| x |", ":END:")
        val spans = OrgFaceScanner.scanBlock(lines)

        assertEquals(listOf(OrgFace.DRAWER, OrgFace.DRAWER), spans.map { it.face })
        assertTrue(spans.none { it.face == OrgFace.TABLE })
        assertInvariants(lines.joinToString("\n"), spans)
    }

    @Test
    fun `table row after a heading does not break the heading scan`() {
        val lines = listOf("* Title", "|x|")
        val text = lines.joinToString("\n")
        val spans = OrgFaceScanner.scanBlock(lines)

        assertEquals(
            listOf(
                OrgFaceSpan(0, 1, OrgFace.HEADING, level = 1),
                OrgFaceSpan(2, 7, OrgFace.HEADING, level = 1),
                OrgFaceSpan(8, 11, OrgFace.TABLE),
            ),
            spans,
        )
        assertEquals("|x|", text.substring(8, 11))
        assertInvariants(text, spans)
    }

    // ------------------------------------------------------------------
    // Invariants and fuzz (FR-A5, NFR-2)
    // ------------------------------------------------------------------

    @Test
    fun `scanner is deterministic`() {
        val lines = listOf("* TODO a *b* [[x]]", ":PROPERTIES:", ":ID: 1", ":END:")
        assertEquals(OrgFaceScanner.scanBlock(lines), OrgFaceScanner.scanBlock(lines))
        assertEquals(OrgFaceScanner.scanInline("*a* /b/ <u>"), OrgFaceScanner.scanInline("*a* /b/ <u>"))
        assertEquals(OrgFaceScanner.links("[[a]] <https://b>"), OrgFaceScanner.links("[[a]] <https://b>"))
    }

    @Test
    fun `fuzz 500 random lines keeps the invariants and stays fast`() {
        val random = Random(seed = 20261114)
        val started = System.nanoTime()
        var slowest = 0L
        var slowestIteration = -1

        repeat(500) { iteration ->
            val lineStarted = System.nanoTime()
            val line = randomLine(random)
            val lines = listOf(line, line.reversed())
            val text = lines.joinToString("\n")

            val block = OrgFaceScanner.scanBlock(lines)
            assertEquals(block, OrgFaceScanner.scanBlock(lines), "iteration $iteration: not deterministic")
            assertInvariants(text, block, iteration)

            val inline = OrgFaceScanner.scanInline(line)
            assertEquals(inline, OrgFaceScanner.scanInline(line), "iteration $iteration: not deterministic")
            assertInvariants(line, inline, iteration)

            var previousEnd = 0
            for (link in OrgFaceScanner.links(line)) {
                assertTrue(link.start >= previousEnd, "iteration $iteration: links intersect")
                assertTrue(link.end > link.start, "iteration $iteration: empty link")
                assertTrue(link.end <= line.length, "iteration $iteration: link out of bounds")
                previousEnd = link.end
            }
            val took = System.nanoTime() - lineStarted
            if (took > slowest) {
                slowest = took
                slowestIteration = iteration
            }
        }

        // S-030 NFR-2: no line hangs. What is bounded is one line — the whole
        // run depends on how loaded the machine is (24-30 ms alone, 122 ms
        // under a parallel run of the suite; testing-flaky 53).
        val slowestMs = slowest / 1_000_000.0
        assertTrue(slowestMs < 100, "iteration $slowestIteration took ${"%.1f".format(slowestMs)} ms")
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        assertTrue(elapsedMs < 2_000, "fuzz took $elapsedMs ms")
    }

    @Test
    fun `arbitrary markup soup never throws and never overlaps`() {
        val samples = listOf(
            "*",
            "**",
            "*** ",
            "* TODO",
            "* TODO [#",
            "[[]]",
            "[[a][b][c]]",
            "<https://",
            "https://",
            ":PROPERTIES:",
            "#+BEGIN_SRC",
            "#+END_SRC",
            "SCHEDULED: <2026-11-14",
            "*a*b*c*",
            "=a=~b~",
            "_",
            "+",
        )
        for (line in samples) {
            assertInvariants(line, OrgFaceScanner.scanInline(line))
            assertInvariants(line, OrgFaceScanner.scanBlock(listOf(line)))
            OrgFaceScanner.links(line)
        }
    }

    @Test
    fun `very long pathological line stays linear`() {
        val text = "* x ".repeat(2000)
        val started = System.nanoTime()
        val spans = OrgFaceScanner.scanInline(text)
        val elapsedMs = (System.nanoTime() - started) / 1_000_000

        assertInvariants(text, spans)
        assertTrue(elapsedMs < 100, "pathological line took $elapsedMs ms")
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private fun scan(vararg lines: String, keywords: TodoKeywordSet = TodoKeywordSet.DEFAULT) =
        OrgFaceScanner.scanBlock(lines.toList(), keywords)

    private fun assertInvariants(
        text: String,
        spans: List<OrgFaceSpan>,
        iteration: Int = -1,
    ) {
        val where = if (iteration >= 0) "iteration $iteration" else "input \"$text\""
        var previousEnd = 0
        for (span in spans) {
            assertTrue(span.start >= 0, "$where: negative start ${span.start}")
            assertTrue(span.end > span.start, "$where: empty span ${span.start}..${span.end}")
            assertTrue(span.end <= text.length, "$where: span ${span.start}..${span.end} out of ${text.length}")
            assertTrue(span.start >= previousEnd, "$where: spans intersect at ${span.start}")
            previousEnd = span.end
        }
    }

    private val alphabet = (
        "* /_+~=:#[]<>(){}'\"-.,;!?\\|" +
            " \t" +
            "abcXYZ019" +
            "аяПривет日" +
            "http:// https:// TODO DONE SCHEDULED: :END: :PROPERTIES: #+BEGIN_SRC "
        ).toCharArray()

    private fun randomLine(random: Random): String = buildString {
        repeat(random.nextInt(0, 120)) {
            append(alphabet[random.nextInt(alphabet.size)])
        }
    }
}
