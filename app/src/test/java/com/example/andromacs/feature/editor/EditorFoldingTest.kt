package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.SourceRange
import com.example.andromacs.core.parser.FoldingKey
import com.example.andromacs.core.parser.FoldingState
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure core of the editor folding (T-388, S-066 FR-3/FR-10/FR-15):
 * anchors, edit-delta shifts, reconciliation and the projection runs —
 * no Android, no coroutines, no buffer.
 *
 * The fixture mirrors `simple.org` (the parser snapshot pins its
 * `startLine/endLine` semantics):
 *
 * ```
 * 0  * One            [0, 4)   body on 1, child at 2
 * 2  ** Two           [2, 4)   leaf at 3
 * 4  * Three          [4, 5)   leaf
 * ```
 */
class EditorFoldingTest {

    private fun headline(
        level: Int,
        title: String,
        startLine: Int,
        endLine: Int,
        children: List<Headline> = emptyList(),
    ) = Headline(level = level, title = title, startLine = startLine, endLine = endLine, children = children)

    private val leafThree = headline(1, "Three", 4, 5)
    private val leafTwo = headline(2, "Two", 2, 4)
    private val parentOne = headline(1, "One", 0, 4, children = listOf(leafTwo))
    private val document = OrgDocument(path = "folding.org", lines = 5, roots = listOf(parentOne, leafThree))

    private fun sparseDocument(): OrgDocument {
        val childB = headline(2, "Beta", 2, 4)
        val childC = headline(2, "Gamma", 4, 6)
        val parentA = headline(1, "Alpha", 0, 6, children = listOf(childB, childC))
        val parentD = headline(1, "Delta", 6, 8)
        return OrgDocument(path = "sparse.org", lines = 8, roots = listOf(parentA, parentD))
    }

    /** Every line starts at its index times a fixed line length. */
    private fun lineStart(line: Int): Int = line * 10

    @Test
    fun anchorsCoverParentsOnlyWithExclusiveSubtreeEnd() {
        val anchors = EditorFolding.anchorsOf(document)
        assertEquals(listOf(EditorFoldAnchor(FoldingKey(0, 1), "One", 4)), anchors)
    }

    @Test
    fun headlineLinesCoverParentsAndLeaves() {
        assertEquals(setOf(0, 2, 4), EditorFolding.headlineLines(document))
    }

    @Test
    fun hiddenRangeKeepsHeadlineVisibleAndUsesExclusiveEnd() {
        val anchor = EditorFolding.anchorsOf(document).single()
        val hidden = EditorFolding.hiddenRanges(
            anchors = listOf(anchor),
            collapsed = setOf(anchor.key),
            lineCount = 5,
            lineStartOffset = ::lineStart,
        )
        // [lineStart(0+1), lineStart(4)) — the headline line 0 stays visible.
        assertEquals(listOf(SourceRange(10, 40)), hidden)
    }

    @Test
    fun visibleRunsSubtractHiddenFromTheBase() {
        val base = SourceRange(0, 50)
        val hidden = listOf(SourceRange(10, 40))
        assertEquals(
            listOf(SourceRange(0, 10), SourceRange(40, 50)),
            EditorFolding.visibleRuns(base, hidden),
        )
    }

    @Test
    fun visibleRunsIntersectHiddenWithTheBase() {
        val base = SourceRange(20, 60)
        val hidden = listOf(SourceRange(10, 40), SourceRange(45, 70))
        // The base starts INSIDE the first hidden range: [20,40) is hidden,
        // not visible; the only gap is between the two hidden ranges.
        assertEquals(
            listOf(SourceRange(40, 45)),
            EditorFolding.visibleRuns(base, hidden),
        )
    }

    @Test
    fun visibleRunsNeverReturnAnEmptyProjection() {
        assertEquals(
            listOf(SourceRange(0, 10)),
            EditorFolding.visibleRuns(SourceRange(0, 10), listOf(SourceRange(0, 10))),
        )
    }

    @Test
    fun fieldLocalOffsetMapsThroughVisibleRuns() {
        val ranges = listOf(SourceRange(0, 10), SourceRange(40, 50))

        // Inside the first run: identity.
        assertEquals(5, EditorFolding.fieldLocalOffset(5, ranges))
        // Inside the second run: minus every hidden byte before it (10 + 30).
        assertEquals(15, EditorFolding.fieldLocalOffset(45, ranges))
        // Hidden bytes between runs map to nothing — a headline covered by a
        // collapsed parent is not decorated (the outermost fold is).
        assertNull(EditorFolding.fieldLocalOffset(20, ranges))
        // The end of the last run is the field-length boundary.
        assertEquals(20, EditorFolding.fieldLocalOffset(50, ranges))
        // Outside the projection: nothing.
        assertNull(EditorFolding.fieldLocalOffset(60, ranges))
    }

    @Test
    fun sparseKeepsMatchesAndAncestorsAndHidesOtherBytes() {
        val controller = EditorSparseController()
        val outcome = controller.apply(sparseDocument(), "beta")

        assertEquals("beta", outcome.query)
        assertEquals(1, outcome.matchCount)
        assertTrue(outcome.changed)
        assertEquals(
            setOf(0, 2),
            controller.visibleLines(),
        )
        assertEquals(
            listOf(
                SourceRange(10, 20),
                SourceRange(30, 80),
            ),
            controller.hiddenRanges(8, ::lineStart),
        )
    }

    @Test
    fun sparseNoMatchLeavesOneCaretPosition() {
        val controller = EditorSparseController()
        controller.apply(sparseDocument(), "missing")

        assertEquals(0, controller.visibleLines().size)
        assertEquals(
            listOf(SourceRange(0, 80)),
            controller.hiddenRanges(8, ::lineStart),
        )
        assertEquals(
            listOf(SourceRange(0, 0)),
            EditorFolding.visibleRuns(
                base = SourceRange(0, 80),
                hidden = controller.hiddenRanges(8, ::lineStart),
                emptyProjection = SourceRange(0, 0),
            ),
        )
    }

    @Test
    fun sparseTargetedRevealAddsOnlyTargetAndAncestors() {
        val controller = EditorSparseController()
        controller.apply(sparseDocument(), "beta")

        assertTrue(controller.reveal(sparseDocument(), line = 5))
        assertEquals(setOf(0, 2, 4, 5), controller.visibleLines())
        assertEquals(
            listOf(
                SourceRange(10, 20),
                SourceRange(30, 40),
                SourceRange(60, 80),
            ),
            controller.hiddenRanges(8, ::lineStart),
        )

        // A repeat is idempotent, and a visible retained line does not widen.
        assertFalse(controller.reveal(sparseDocument(), line = 5))
        assertFalse(controller.reveal(sparseDocument(), line = 2))
    }

    @Test
    fun sparseBlankQueryClearsVisibilityAndNavigationRevealsAgain() {
        val controller = EditorSparseController()
        controller.apply(sparseDocument(), "beta")

        val cleared = controller.apply(sparseDocument(), "  ")

        assertNull(cleared.query)
        assertEquals(0, cleared.matchCount)
        assertTrue(cleared.changed)
        assertTrue(controller.visibleLines().isEmpty())
        assertTrue(controller.hiddenRanges(8, ::lineStart).isEmpty())
        assertFalse(controller.reveal(sparseDocument(), line = 5))
    }

    @Test
    fun sparseReparseKeepsTargetedRevealInsideTheNewDocument() {
        val controller = EditorSparseController()
        controller.apply(sparseDocument(), "beta")
        assertTrue(controller.reveal(sparseDocument(), line = 5))

        controller.onParsed(sparseDocument())

        assertEquals(setOf(0, 2, 4, 5), controller.visibleLines())
    }

    @Test
    fun reconcileKeepsMatchingAnchorAndDropsRewrittenTitle() {
        val key = FoldingKey(0, 1)
        val anchors = EditorFolding.anchorsOf(document)

        // A collapsed key whose anchor survived keeps the fold.
        assertEquals(
            FoldingState(collapsed = setOf(key)),
            EditorFolding.reconcile(setOf(key), mapOf(key to "One"), anchors),
        )

        // The same line/level with a rewritten title unfolds (FR-15).
        assertEquals(
            FoldingState(),
            EditorFolding.reconcile(setOf(key), mapOf(key to "Renamed"), anchors),
        )

        // A key with no anchor at all unfolds too.
        assertEquals(
            FoldingState(),
            EditorFolding.reconcile(setOf(FoldingKey(3, 1)), emptyMap(), anchors),
        )
    }

    @Test
    fun lineEditShiftsKeysAboveTheEditAndRevealsTouchedHeadlines() {
        val key = FoldingKey(4, 1)
        val titles = mapOf(key to "Three")

        // An edit above the key shifts it with the line delta.
        val (shifted, shiftedTitles) = EditorFolding.applyLineEdit(
            collapsed = setOf(key),
            titles = titles,
            oldLineCount = 5,
            newLineCount = 7,
            editedLine = 0,
            editedEndLineExclusive = 2,
        )
        assertEquals(setOf(FoldingKey(6, 1)), shifted)
        assertEquals(mapOf(FoldingKey(6, 1) to "Three"), shiftedTitles)

        // An edit that touches the headline itself reveals it.
        val (touched, _) = EditorFolding.applyLineEdit(
            collapsed = setOf(key),
            titles = titles,
            oldLineCount = 5,
            newLineCount = 5,
            editedLine = 4,
            editedEndLineExclusive = 5,
        )
        assertTrue(touched.isEmpty())

        // An edit above the key shifts it by the line delta (−1 here).
        val (below, belowTitles) = EditorFolding.applyLineEdit(
            collapsed = setOf(key),
            titles = titles,
            oldLineCount = 5,
            newLineCount = 4,
            editedLine = 0,
            editedEndLineExclusive = 2,
        )
        assertEquals(setOf(FoldingKey(3, 1)), below)
        assertEquals(mapOf(FoldingKey(3, 1) to "Three"), belowTitles)

        // Unknown span (0): nothing is shifted, the parse reconciles.
        val (unknown, _) = EditorFolding.applyLineEdit(
            collapsed = setOf(key),
            titles = titles,
            oldLineCount = 5,
            newLineCount = 4,
            editedLine = 0,
            editedEndLineExclusive = 0,
        )
        assertEquals(setOf(key), unknown)
    }

    @Test
    fun controllerCycleMovesHiddenPointOntoTheHeadline() {
        val controller = EditorFoldingController()
        controller.applyLoaded(document, startup = FoldingState(), persisted = null)

        // Collapse from a point inside the soon-hidden body: the point moves
        // to the END of the headline line (AC-1: point on the visible headline).
        val collapsed = controller.cycle(line = 0, point = 25) { line -> lineStart(line) }
        assertEquals(OrgCycleOutcome.Toggled(FoldingKey(0, 1), collapsed = true, point = 9), collapsed)

        // Expand: the point stays where the caller had it.
        val expanded = controller.cycle(line = 0, point = 9) { line -> lineStart(line) }
        assertEquals(OrgCycleOutcome.Toggled(FoldingKey(0, 1), collapsed = false, point = 9), expanded)
    }

    @Test
    fun controllerCycleClassifiesNoHeadlineAndLeaf() {
        val controller = EditorFoldingController()
        controller.applyLoaded(document, startup = FoldingState(), persisted = null)

        assertEquals(OrgCycleOutcome.NoHeadline, controller.cycle(1, 0) { line -> lineStart(line) })
        assertEquals(OrgCycleOutcome.LeafHeadline, controller.cycle(2, 20) { line -> lineStart(line) })
    }

    @Test
    fun controllerLoadedStatePrefersPersistedOverStartup() {
        val controller = EditorFoldingController()
        val startup = FoldingState(collapsed = setOf(FoldingKey(0, 1)))

        // No persisted entry: STARTUP applies, reconciled against anchors.
        controller.applyLoaded(document, startup, persisted = null)
        assertEquals(setOf(FoldingKey(0, 1)), controller.collapsed)

        // A persisted entry — even EMPTY — wins over STARTUP (S-046 FR-4).
        controller.applyLoaded(document, startup, persisted = FoldingState())
        assertTrue(controller.collapsed.isEmpty())

        // A persisted key without an anchor is dropped (ambiguous → revealed).
        controller.applyLoaded(document, FoldingState(), persisted = FoldingState(collapsed = setOf(FoldingKey(3, 1))))
        assertTrue(controller.collapsed.isEmpty())
    }

    @Test
    fun controllerHideAllShowAllToggleAroundTheAnchors() {
        val controller = EditorFoldingController()
        controller.applyLoaded(document, startup = FoldingState(), persisted = null)

        assertTrue(controller.hideAll())
        assertEquals(setOf(FoldingKey(0, 1)), controller.collapsed)
        assertFalse(controller.hideAll()) // already collapsed — no change

        assertTrue(controller.showAll())
        assertTrue(controller.collapsed.isEmpty())
        assertFalse(controller.showAll())
    }

    @Test
    fun controllerLineEditFeedsStateAndReconcileOnParse() {
        val controller = EditorFoldingController()
        controller.applyLoaded(document, startup = FoldingState(), persisted = null)
        controller.cycle(0, 5) { line -> lineStart(line) } // collapse One (parent)

        // An edit inside the subtree, below the headline: the key survives.
        controller.onLineEdit(oldLineCount = 5, newLineCount = 6, editedLine = 2, editedEndLineExclusive = 4)
        assertEquals(setOf(FoldingKey(0, 1)), controller.collapsed)

        // The parse of the grown document validates the anchor and its title.
        val grown = OrgDocument("folding.org", 6, listOf(parentOne, leafThree))
        controller.onParsed(grown)
        assertEquals(setOf(FoldingKey(0, 1)), controller.collapsed)

        // A parse whose anchor title was rewritten reveals the fold.
        val renamed = OrgDocument(
            "folding.org",
            6,
            listOf(headline(1, "Renamed", 0, 4, children = listOf(leafTwo)), leafThree),
        )
        controller.onParsed(renamed)
        assertTrue(controller.collapsed.isEmpty())
    }

    @Test
    fun controllerResetClearsEverything() {
        val controller = EditorFoldingController()
        controller.applyLoaded(document, FoldingState(collapsed = setOf(FoldingKey(0, 1))), null)
        controller.reset()
        assertTrue(controller.collapsed.isEmpty())
        assertTrue(controller.anchors.isEmpty())
        assertTrue(controller.headlineLines.isEmpty())
        assertNull(controller.titles[FoldingKey(0, 1)])
    }
}
