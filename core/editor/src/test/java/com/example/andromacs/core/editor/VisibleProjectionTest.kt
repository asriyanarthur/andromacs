package com.example.andromacs.core.editor

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * T-386 AC-1 (ADR-0027 §1/§6, S-066 FR-10): the source↔visible mapping.
 *
 * The spike of T-385 is the behavioural oracle: the numbers asserted for
 * `"* Head\nSECRET\nbody\n* Tail\n"` folded at `[0,7) + [14,26)` are its own.
 * Mutation control: exact offsets and directions catch a wrong affinity side,
 * an off-by-one on a joint and a selection that grows over hidden bytes.
 */
class VisibleProjectionTest {

    private val source = "* Head\nSECRET\nbody\n* Tail\n"

    /** Folded fixture of the spike: `"* Head\n"` + `"body\n* Tail\n"`. */
    private fun folded(): VisibleProjection =
        VisibleProjection.of("buf", 3L, 7L, source.length, listOf(SourceRange(0, 7), SourceRange(14, 26)))

    private fun withRuns(vararg ranges: IntRange): VisibleProjection = VisibleProjection.of(
        "buf",
        0L,
        0L,
        source.length,
        ranges.map { SourceRange(it.first, it.last + 1) },
    )

    // ------------------------------------------------------------------
    // Runs and joints
    // ------------------------------------------------------------------

    @Test
    fun `runs carry source and visible positions`() {
        val projection = folded()
        assertEquals(listOf(ProjectionRun(0, 7, 0), ProjectionRun(14, 26, 7)), projection.runs)
        assertEquals(19, projection.visibleLength)
        assertEquals(7, projection.hiddenLength)
        assertEquals(ProjectionToken("buf", 3L, 7L), projection.token)
        assertFalse(projection.isFullyVisible)
    }

    @Test
    fun `every run boundary round-trips with an explicit affinity`() {
        val projection = folded()
        for (run in projection.runs) {
            val visibleStart = projection.sourceToVisible(run.sourceStart, ProjectionAffinity.START)
            val visibleEnd = projection.sourceToVisible(run.sourceEnd, ProjectionAffinity.END)
            assertNotNull(visibleStart, "start ${run.sourceStart}")
            assertNotNull(visibleEnd, "end ${run.sourceEnd}")
            assertEquals(run.sourceStart, projection.visibleToSource(visibleStart!!, ProjectionAffinity.START))
            assertEquals(run.sourceEnd, projection.visibleToSource(visibleEnd!!, ProjectionAffinity.END))
        }
        assertEquals(7, projection.sourceToVisible(7, ProjectionAffinity.END))
        assertEquals(7, projection.visibleToSource(7, ProjectionAffinity.END))
        assertEquals(14, projection.visibleToSource(7, ProjectionAffinity.START))
        assertEquals(7, projection.sourceToVisible(14, ProjectionAffinity.START))
        assertEquals(projection.visibleLength, projection.sourceToVisible(source.length, ProjectionAffinity.END))
    }

    @Test
    fun `a joint has two source positions and one visible position`() {
        val projection = folded()
        // Source 7 is the end of the hidden gap: visible only as the end of the first run.
        assertNull(projection.sourceToVisible(7, ProjectionAffinity.START))
        assertEquals(7, projection.sourceToVisible(7, ProjectionAffinity.END))
        // Source 14 starts the next run: the same field position, with either affinity.
        assertEquals(7, projection.sourceToVisible(14, ProjectionAffinity.END))
        // The visible joint belongs to the next run with START and to the previous one with END.
        assertEquals(14, projection.visibleToSource(7, ProjectionAffinity.START))
        assertEquals(ProjectionRun(14, 26, 7), projection.runAtVisible(7, ProjectionAffinity.START))
        assertEquals(ProjectionRun(0, 7, 0), projection.runAtVisible(7, ProjectionAffinity.END))
        assertTrue(projection.isInternalVisibleJoint(7))
        assertFalse(projection.isInternalVisibleJoint(6))
        assertFalse(projection.isInternalVisibleJoint(0))
        assertFalse(projection.isInternalVisibleJoint(19))
    }

    @Test
    fun `hidden and out-of-range offsets are not representable`() {
        val projection = folded()
        for (offset in 8..13) {
            assertNull(projection.sourceToVisible(offset, ProjectionAffinity.START), "hidden $offset")
            assertNull(projection.sourceToVisible(offset, ProjectionAffinity.END), "hidden $offset")
        }
        assertNull(projection.sourceToVisible(-1, ProjectionAffinity.START))
        assertNull(projection.sourceToVisible(source.length + 1, ProjectionAffinity.END))
        assertNull(projection.visibleToSource(-1, ProjectionAffinity.START))
        assertNull(projection.visibleToSource(20, ProjectionAffinity.END))
        assertNull(projection.runAtVisible(20, ProjectionAffinity.START))
    }

    @Test
    fun `positions inside a run ignore the affinity`() {
        val projection = folded()
        for (affinity in ProjectionAffinity.entries) {
            assertEquals(5, projection.sourceToVisible(5, affinity))
            assertEquals(12, projection.sourceToVisible(19, affinity))
            assertEquals(5, projection.visibleToSource(5, affinity))
            assertEquals(19, projection.visibleToSource(12, affinity))
            assertEquals(0, projection.sourceToVisible(0, affinity))
            assertEquals(0, projection.visibleToSource(0, affinity))
        }
    }

    // ------------------------------------------------------------------
    // Text
    // ------------------------------------------------------------------

    @Test
    fun `visible text joins only the visible runs`() {
        assertEquals("* Head\nbody\n* Tail\n", folded().visibleText(source))
        assertEquals(source, VisibleProjection.whole("buf", 0L, 0L, source.length).visibleText(source))
        assertFailsWith<IllegalArgumentException> { folded().visibleText("short") }
    }

    @Test
    fun `canonical text is the whole source range including hidden bytes`() {
        val projection = folded()
        // Visible 6..12 maps to source 6..19; the copy includes `SECRET\n`.
        val absolute = projection.toAbsoluteSelection(ProjectionSelection(6, 12), ProjectionAffinity.START, ProjectionSelection.point(0))
        assertEquals(ProjectionSelection(6, 19), absolute)
        assertEquals("\nSECRET\nbody\n", projection.canonicalText(source, absolute))
        assertEquals(ProjectionSelection(absolute.end, absolute.start), projection.toAbsoluteSelection(ProjectionSelection(12, 6), ProjectionAffinity.START, ProjectionSelection.point(0)))
    }

    // ------------------------------------------------------------------
    // Selection
    // ------------------------------------------------------------------

    @Test
    fun `a region keeps its direction and never grows over hidden bytes`() {
        val projection = folded()
        val fallback = ProjectionSelection.point(0)
        assertEquals(ProjectionSelection(14, 19), projection.toAbsoluteSelection(ProjectionSelection(7, 12), ProjectionAffinity.START, fallback))
        assertEquals(ProjectionSelection(19, 14), projection.toAbsoluteSelection(ProjectionSelection(12, 7), ProjectionAffinity.START, fallback))
        assertEquals(ProjectionSelection(0, 7), projection.toAbsoluteSelection(ProjectionSelection(0, 7), ProjectionAffinity.START, fallback))
        assertEquals(ProjectionSelection(7, 0), projection.toAbsoluteSelection(ProjectionSelection(7, 0), ProjectionAffinity.END, fallback))
        // A region that ends on the joint covers nothing hidden, whatever the caret affinity.
        assertEquals(ProjectionSelection(0, 7), projection.toAbsoluteSelection(ProjectionSelection(0, 7), ProjectionAffinity.END, fallback))
        assertFalse(projection.selectionCrossesHidden(ProjectionSelection(14, 19)))
        assertFalse(projection.selectionCrossesHidden(ProjectionSelection(0, 7)))
        assertTrue(projection.selectionCrossesHidden(ProjectionSelection(6, 19)))
    }

    @Test
    fun `a collapsed caret on the joint follows its affinity`() {
        val projection = folded()
        assertEquals(ProjectionSelection.point(14), projection.toAbsoluteSelection(ProjectionSelection.point(7), ProjectionAffinity.START, ProjectionSelection.point(0)))
        assertEquals(ProjectionSelection.point(7), projection.toAbsoluteSelection(ProjectionSelection.point(7), ProjectionAffinity.END, ProjectionSelection.point(0)))
        assertEquals(ProjectionSelection.point(7), projection.toVisibleSelection(ProjectionSelection.point(7), ProjectionAffinity.END))
        assertEquals(ProjectionSelection.point(7), projection.toVisibleSelection(ProjectionSelection.point(14), ProjectionAffinity.START))
        assertNull(projection.toVisibleSelection(ProjectionSelection.point(7), ProjectionAffinity.START))
        assertNull(projection.toVisibleSelection(ProjectionSelection.point(10), ProjectionAffinity.END))
        assertNull(projection.toVisibleSelection(ProjectionSelection(4, 10), ProjectionAffinity.START))
    }

    @Test
    fun `absolute to visible keeps the direction`() {
        val projection = folded()
        assertEquals(ProjectionSelection(7, 12), projection.toVisibleSelection(ProjectionSelection(14, 19), ProjectionAffinity.START))
        assertEquals(ProjectionSelection(12, 7), projection.toVisibleSelection(ProjectionSelection(19, 14), ProjectionAffinity.START))
        assertEquals(ProjectionSelection(0, 7), projection.toVisibleSelection(ProjectionSelection(0, 7), ProjectionAffinity.START))
        assertEquals(ProjectionSelection(7, 0), projection.toVisibleSelection(ProjectionSelection(7, 0), ProjectionAffinity.END))
        assertEquals(ProjectionSelection(0, 19), projection.toVisibleSelection(ProjectionSelection(0, 26), ProjectionAffinity.START))
    }

    @Test
    fun `round trip of every selection the field can show`() {
        val projection = folded()
        for (start in 0..projection.visibleLength) for (end in 0..projection.visibleLength) {
            for (affinity in ProjectionAffinity.entries) {
                val visible = ProjectionSelection(start, end)
                val absolute = projection.toAbsoluteSelection(visible, affinity, ProjectionSelection.point(0))
                assertEquals(visible, projection.toVisibleSelection(absolute, affinity), "$visible / $affinity")
            }
        }
    }

    @Test
    fun `nearest boundary is where a hidden caret goes`() {
        val projection = folded()
        assertEquals(VisibleBoundary(7, 7), projection.nearestBoundary(10))
        assertEquals(VisibleBoundary(7, 7), projection.nearestBoundary(8))
        assertEquals(VisibleBoundary(14, 7), projection.nearestBoundary(12))
        assertEquals(VisibleBoundary(0, 0), projection.nearestBoundary(2))
        assertEquals(VisibleBoundary(26, 19), projection.nearestBoundary(25))
    }

    // ------------------------------------------------------------------
    // Hidden bytes
    // ------------------------------------------------------------------

    @Test
    fun `hidden ranges are the gaps between visible runs`() {
        val projection = VisibleProjection.of("buf", 0L, 0L, 40, listOf(SourceRange(5, 10), SourceRange(20, 30)))
        assertEquals(listOf(SourceRange(0, 5), SourceRange(10, 20), SourceRange(30, 40)), projection.hiddenRanges())
        assertEquals(25, projection.hiddenLength)
        assertEquals(15, projection.visibleLength)
    }

    @Test
    fun `an edit touches hidden bytes when it leaves a single visible run`() {
        val projection = VisibleProjection.of("buf", 0L, 0L, 40, listOf(SourceRange(5, 10), SourceRange(20, 30)))
        // Inside one run.
        assertFalse(projection.touchesHidden(5, 10))
        assertFalse(projection.touchesHidden(22, 25))
        // Into a gap.
        assertTrue(projection.touchesHidden(8, 12))
        assertTrue(projection.touchesHidden(18, 22))
        assertTrue(projection.touchesHidden(0, 40))
        // Insertion on a visible position, joint included.
        assertFalse(projection.touchesHidden(7, 7))
        assertFalse(projection.touchesHidden(5, 5))
        assertFalse(projection.touchesHidden(10, 10))
        assertFalse(projection.touchesHidden(20, 20))
        assertFalse(projection.touchesHidden(30, 30))
        // Insertion strictly inside hidden bytes or outside the source.
        assertTrue(projection.touchesHidden(2, 2))
        assertTrue(projection.touchesHidden(15, 15))
        assertTrue(projection.touchesHidden(35, 35))
        assertTrue(projection.touchesHidden(41, 41))
        assertTrue(projection.touchesHidden(-1, -1))
    }

    @Test
    fun `a non-empty change belongs to the one run containing it`() {
        val projection = folded()
        assertEquals(ProjectionRun(0, 7, 0), projection.containingRun(2, 7))
        assertEquals(ProjectionRun(14, 26, 7), projection.containingRun(7, 12))
        assertNull(projection.containingRun(6, 8), "crosses the joint")
        assertNull(projection.containingRun(5, 5), "empty range")
        assertNull(projection.containingRun(18, 20), "leaves the visible text")
    }

    // ------------------------------------------------------------------
    // Empty and fully hidden documents
    // ------------------------------------------------------------------

    @Test
    fun `an empty document is one empty run`() {
        val projection = VisibleProjection.of("buf", 0L, 0L, 0, listOf(SourceRange(0, 0)))
        assertEquals(listOf(ProjectionRun(0, 0, 0)), projection.runs)
        assertEquals("", projection.visibleText(""))
        assertTrue(projection.isEmpty)
        assertEquals(ProjectionSelection.point(0), projection.toVisibleSelection(ProjectionSelection.point(0), ProjectionAffinity.START))
        assertNull(projection.visibleToSource(1, ProjectionAffinity.START))
        assertTrue(projection.isFullyVisible)
    }

    @Test
    fun `a fully hidden document keeps one caret position`() {
        val projection = VisibleProjection.of("buf", 0L, 0L, 7, listOf(SourceRange(0, 0)))
        assertEquals(listOf(ProjectionRun(0, 0, 0)), projection.runs)
        assertEquals(0, projection.visibleLength)
        assertEquals(7, projection.hiddenLength)
        assertEquals(0, projection.visibleToSource(0, ProjectionAffinity.START))
        assertEquals(0, projection.visibleToSource(0, ProjectionAffinity.END))
        assertNull(projection.sourceToVisible(3, ProjectionAffinity.START))
        assertEquals(listOf(SourceRange(0, 7)), projection.hiddenRanges())
    }

    @Test
    fun `a fully hidden document keeps one caret position where it is put`() {
        // `listOf(14 to 14)` of the spike: nothing visible, the caret at source 14.
        val projection = VisibleProjection.of("buf", 0L, 0L, 26, listOf(SourceRange.point(14)))
        assertEquals(listOf(ProjectionRun(14, 14, 0)), projection.runs)
        assertEquals(26, projection.hiddenLength)
        assertEquals(14, projection.visibleToSource(0, ProjectionAffinity.START))
        assertEquals(14, projection.visibleToSource(0, ProjectionAffinity.END))
        assertEquals(0, projection.sourceToVisible(14, ProjectionAffinity.START))
        assertNull(projection.sourceToVisible(13, ProjectionAffinity.END))
        assertNull(projection.sourceToVisible(15, ProjectionAffinity.START))
    }

    @Test
    fun `no visible range means a single caret at the start`() {
        val projection = VisibleProjection.of("buf", 0L, 0L, 7, emptyList())
        assertEquals(listOf(ProjectionRun(0, 0, 0)), projection.runs)
        // A range that falls outside the source shows nothing either.
        assertEquals(listOf(ProjectionRun(0, 0, 0)), VisibleProjection.of("buf", 0L, 0L, 7, listOf(SourceRange(9, 12))).runs)
    }

    @Test
    fun `an empty range is dropped wherever something is visible`() {
        val base = listOf(SourceRange(0, 7), SourceRange(14, 26))
        // On a run start, on a run end, inside a run, inside the gap, outside the source.
        for (dropped in listOf(0, 3, 7, 10, 14, 20, 26, 30)) {
            val projection = VisibleProjection.of("buf", 0L, 0L, 26, base + SourceRange.point(dropped))
            assertEquals(folded().runs, projection.runs, "empty at $dropped")
        }
        // A joint keeps exactly two source positions — the end before the gap
        // and the start after it; a third one would break the inverse mapping.
        assertEquals(folded().runs, VisibleProjection.of("buf", 0L, 0L, 26, base + listOf(SourceRange.point(10), SourceRange.point(12))).runs)
        // Several caret candidates for an empty projection: the first one wins.
        assertEquals(listOf(ProjectionRun(9, 9, 0)), VisibleProjection.of("buf", 0L, 0L, 26, listOf(SourceRange.point(12), SourceRange.point(9), SourceRange(40, 45))).runs)
    }

    // ------------------------------------------------------------------
    // Normalization
    // ------------------------------------------------------------------

    @Test
    fun `ranges are sorted merged and clamped`() {
        val projection = VisibleProjection.of(
            "buf",
            0L,
            0L,
            30,
            listOf(SourceRange(20, 25), SourceRange(0, 4), SourceRange(3, 8), SourceRange(28, 40), SourceRange(40, 45)),
        )
        assertEquals(listOf(ProjectionRun(0, 8, 0), ProjectionRun(20, 25, 8), ProjectionRun(28, 30, 13)), projection.runs)
    }

    @Test
    fun `adjacent ranges are one run - no joint without hidden bytes`() {
        val projection = withRuns(0..6, 7..25)
        assertEquals(listOf(ProjectionRun(0, 26, 0)), projection.runs)
        assertTrue(projection.isFullyVisible)
        assertFalse(projection.isInternalVisibleJoint(7))
    }

    @Test
    fun `an inverted range is a programming error`() {
        assertFailsWith<IllegalArgumentException> { VisibleProjection.of("buf", 0L, 0L, 26, listOf(SourceRange(7, 3))) }
    }

    @Test
    fun `a hand-built projection must be canonical`() {
        val runs = listOf(ProjectionRun(0, 7, 0), ProjectionRun(14, 26, 7))
        assertEquals(folded(), VisibleProjection("buf", 3L, 7L, 26, runs))
        assertFailsWith<IllegalArgumentException> { VisibleProjection("buf", 0L, 0L, 26, emptyList()) }
        assertFailsWith<IllegalArgumentException> { VisibleProjection("buf", 0L, 0L, 26, listOf(ProjectionRun(14, 26, 0), ProjectionRun(0, 7, 12))) }
        assertFailsWith<IllegalArgumentException> { VisibleProjection("buf", 0L, 0L, 26, listOf(ProjectionRun(0, 7, 0), ProjectionRun(7, 26, 7))) }
        // An empty run is reserved for a projection that shows nothing.
        assertFailsWith<IllegalArgumentException> { VisibleProjection("buf", 0L, 0L, 26, listOf(ProjectionRun(0, 7, 0), ProjectionRun(10, 10, 7), ProjectionRun(14, 26, 7))) }
        assertFailsWith<IllegalArgumentException> { VisibleProjection("buf", 0L, 0L, 26, listOf(ProjectionRun(0, 0, 0), ProjectionRun(9, 9, 0))) }
        assertFailsWith<IllegalArgumentException> { VisibleProjection("buf", 0L, 0L, 26, listOf(ProjectionRun(0, 7, 0), ProjectionRun(14, 27, 7))) }
        assertFailsWith<IllegalArgumentException> { VisibleProjection("buf", 0L, 0L, 26, listOf(ProjectionRun(0, 7, 2))) }
    }

    // ------------------------------------------------------------------
    // Versions
    // ------------------------------------------------------------------

    @Test
    fun `changing the version is a new projection of the same visibility`() {
        val projection = folded()
        val next = projection.withVersions(editCount = 4L, projectionVersion = 8L)
        assertEquals(ProjectionToken("buf", 4L, 8L), next.token)
        assertEquals(projection.runs, next.runs)
        assertEquals(projection.visibleLength, next.visibleLength)
        assertFalse(next == projection)
        assertTrue(next.withVersions(3L, 7L) == projection)
        assertTrue(projection.withVersions() === projection)
        assertEquals(projection.visibleRanges(), listOf(SourceRange(0, 7), SourceRange(14, 26)))
    }

    // ------------------------------------------------------------------
    // Range helpers
    // ------------------------------------------------------------------

    @Test
    fun `union merges what is visible now with what is revealed`() {
        assertEquals(
            listOf(SourceRange(0, 13), SourceRange(16, 18)),
            VisibleProjection.union(listOf(SourceRange(0, 4), SourceRange(4, 13), SourceRange(16, 18), SourceRange.point(20))),
        )
        assertEquals(listOf(SourceRange(0, 10)), VisibleProjection.union(listOf(SourceRange(5, 10), SourceRange(0, 3), SourceRange(2, 6))))
        assertEquals(emptyList(), VisibleProjection.union(emptyList()))
    }

    @Test
    fun `ranges follow an edit by their boundaries`() {
        // Insertion at 10: a range starting there stays before it, one ending there grows.
        assertEquals(
            listOf(SourceRange(0, 12), SourceRange(10, 14), SourceRange(14, 22)),
            VisibleProjection.remapRanges(listOf(SourceRange(0, 10), SourceRange(10, 12), SourceRange(12, 20)), 10, 10, 2),
        )
        // Deletion of 4..9: boundaries inside collapse to the start, the end moves.
        assertEquals(
            listOf(SourceRange(0, 4), SourceRange(4, 4), SourceRange(4, 4), SourceRange(9, 11)),
            VisibleProjection.remapRanges(listOf(SourceRange(0, 4), SourceRange(4, 9), SourceRange(6, 8), SourceRange(14, 16)), 4, 9, -5),
        )
    }

    // ------------------------------------------------------------------
    // Window equivalence
    // ------------------------------------------------------------------

    @Test
    fun `without hidden bytes the mapping is the one of EditWindowController`() {
        val lines = List(300) { "line $it ${"x".repeat(it % 7)}" }
        val document = object : WindowDocument {
            override val lineCount: Int get() = lines.size
            override val endsWithNewline: Boolean = true
            override fun lineCharLength(line: Int): Int = lines[line].length
            override fun lineByteLength(line: Int): Int = lineCharLength(line)
        }
        val controller = EditWindowController(document, EditWindowPolicy(visibleLines = 10, minLines = 20, maxWindowBytes = 256))
        controller.ensureVisible(EditorWindow(250, 251))
        val text = lines.joinToString("\n") + "\n"
        val windowStart = controller.toAbsoluteOffset(0)!!
        val windowEnd = windowStart + controller.windowLength
        val projection = VisibleProjection.of("buf", 0L, 0L, text.length, listOf(SourceRange(windowStart, windowEnd)))

        assertEquals(EditorBuffer.fromText(text).windowText(controller.window), projection.visibleText(text))
        for (offset in 0..text.length) {
            for (affinity in ProjectionAffinity.entries) {
                assertEquals(controller.toLocalOffset(offset), projection.sourceToVisible(offset, affinity), "source $offset")
            }
        }
        for (offset in 0..controller.windowLength) {
            for (affinity in ProjectionAffinity.entries) {
                assertEquals(controller.toAbsoluteOffset(offset), projection.visibleToSource(offset, affinity), "visible $offset")
            }
        }
    }

    // ------------------------------------------------------------------
    // Properties
    // ------------------------------------------------------------------

    private fun randomRanges(rnd: Random, length: Int): List<SourceRange> {
        val count = rnd.nextInt(0, 7)
        return List(count) {
            val a = rnd.nextInt(-2, length + 3)
            val b = a + rnd.nextInt(0, 9)
            SourceRange(minOf(a, b), maxOf(a, b))
        }
    }

    private fun randomSource(rnd: Random, length: Int): String =
        List(length) { "ab\n\u00e9\u05d0".let { it[rnd.nextInt(it.length)] } }.joinToString("")

    @Test
    fun `property - mapping is total on visible positions and consistent with the text`() {
        val rnd = Random(386)
        repeat(3_000) { iteration ->
            val text = randomSource(rnd, rnd.nextInt(0, 40))
            val projection = VisibleProjection.of("buf", 0L, 0L, text.length, randomRanges(rnd, text.length))

            // Canonical runs: separated, contiguous, inside the source.
            projection.runs.zipWithNext().forEach { (a, b) -> assertTrue(b.sourceStart > a.sourceEnd, "iteration $iteration: $a $b") }
            assertEquals(0, projection.runs.first().visibleStart, "iteration $iteration")
            assertTrue(projection.runs.all { it.sourceEnd <= text.length }, "iteration $iteration")

            val visible = projection.visibleText(text)
            assertEquals(projection.visibleLength, visible.length, "iteration $iteration")
            assertEquals(text.length - visible.length, projection.hiddenRanges().sumOf { it.length }, "iteration $iteration")

            // Every visible position maps, and the mapping is monotone.
            var previousStart = -1
            var previousEnd = -1
            for (offset in 0..projection.visibleLength) {
                val start = projection.visibleToSource(offset, ProjectionAffinity.START)
                val end = projection.visibleToSource(offset, ProjectionAffinity.END)
                assertNotNull(start, "iteration $iteration: visible $offset / START")
                assertNotNull(end, "iteration $iteration: visible $offset / END")
                assertTrue(start >= previousStart && end >= previousEnd, "iteration $iteration: not monotone at $offset")
                previousStart = start
                previousEnd = end
                assertTrue(start in 0..text.length && end in 0..text.length)
                // Mapping back gives the same field position.
                assertEquals(offset, projection.sourceToVisible(start!!, ProjectionAffinity.START), "iteration $iteration")
                assertEquals(offset, projection.sourceToVisible(end!!, ProjectionAffinity.END), "iteration $iteration")
            }

            // Every source offset is visible or hidden — never both, never
            // neither. The oracle is set-based, the implementation searches.
            for (offset in 0..text.length) {
                val asStart = projection.sourceToVisible(offset, ProjectionAffinity.START)
                val asEnd = projection.sourceToVisible(offset, ProjectionAffinity.END)
                val visibleAt = asStart ?: asEnd
                val expectedVisible = projection.runs.any { run ->
                    if (run.isEmpty) offset == run.sourceStart else offset in run.sourceStart..run.sourceEnd
                }
                assertEquals(expectedVisible, visibleAt != null, "iteration $iteration: source $offset")
                assertEquals(!expectedVisible, projection.touchesHidden(offset, offset), "iteration $iteration: $offset")
                if (visibleAt != null) {
                    assertEquals(
                        offset,
                        projection.visibleToSource(visibleAt, if (asStart != null) ProjectionAffinity.START else ProjectionAffinity.END),
                        "iteration $iteration: source $offset",
                    )
                }
            }
            assertEquals(text.length - visible.length, projection.hiddenRanges().sumOf { it.length }, "iteration $iteration: hidden")
        }
    }

    @Test
    fun `property - a fully visible projection is the identity mapping`() {
        val rnd = Random(387)
        repeat(1_000) {
            val text = randomSource(rnd, rnd.nextInt(0, 60))
            val projection = VisibleProjection.whole("buf", 0L, 0L, text.length)
            assertTrue(projection.isFullyVisible)
            assertEquals(text, projection.visibleText(text))
            for (offset in 0..text.length) {
                assertEquals(offset, projection.sourceToVisible(offset, ProjectionAffinity.START))
                assertEquals(offset, projection.sourceToVisible(offset, ProjectionAffinity.END))
                assertEquals(offset, projection.visibleToSource(offset, ProjectionAffinity.START))
                assertEquals(offset, projection.visibleToSource(offset, ProjectionAffinity.END))
            }
            assertFalse(projection.touchesHidden(0, text.length))
            assertTrue(projection.hiddenRanges().isEmpty())
        }
    }
}
