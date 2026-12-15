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
    fun anchorsCoverHeadlinesWithContentAndExclusiveSubtreeEnd() {
        val anchors = EditorFolding.anchorsOf(document)
        assertEquals(
            listOf(
                EditorFoldAnchor(FoldingKey(0, 1), "One", 4),
                EditorFoldAnchor(FoldingKey(2, 2), "Two", 4),
            ),
            anchors,
        )
    }

    @Test
    fun headlineLinesCoverParentsAndLeaves() {
        assertEquals(setOf(0, 2, 4), EditorFolding.headlineLines(document))
    }

    @Test
    fun hiddenRangeKeepsHeadlineVisibleAndUsesExclusiveEnd() {
        val anchor = EditorFolding.anchorsOf(document).single { it.key == FoldingKey(0, 1) }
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
        val outcome = controller.apply(sparseDocument(), "missing")

        // The first query already hides everything: the activity itself changed.
        assertTrue(outcome.changed)
        assertEquals(0, outcome.matchCount)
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

        // A blank query clears an active tree (a change) and is a no-op without one.
        assertTrue(controller.apply(sparseDocument(), "  ").changed)
        assertFalse(EditorSparseController().apply(sparseDocument(), "  ").changed)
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
    fun sparseTreeIsSetOnce_typingNeitherHidesAMatchNorAddsNewOnesSilently() {
        val controller = EditorSparseController()
        controller.apply(sparseDocument(), "beta") // Alpha + Beta

        // A parse in which Beta was renamed away from the query: Emacs does not
        // re-run the match on typing — the tree the user works in stays put …
        val renamed = OrgDocument(
            path = "sparse.org",
            lines = 8,
            roots = listOf(headline(1, "Alpha", 0, 6, children = listOf(headline(2, "Bee", 2, 4), headline(2, "Zeta", 4, 6))), headline(1, "Delta", 6, 8)),
        )
        controller.onParsed(renamed)
        assertEquals(setOf(0, 2), controller.visibleLines())

        // … while a headline that comes to match joins the tree.
        val joined = OrgDocument(
            path = "sparse.org",
            lines = 8,
            roots = listOf(headline(1, "Alpha", 0, 6, children = listOf(headline(2, "Bee", 2, 4), headline(2, "Zeta", 4, 6))), headline(1, "Beta-delta", 6, 8)),
        )
        controller.onParsed(joined)
        assertEquals(setOf(0, 2, 6), controller.visibleLines())
    }

    @Test
    fun engineMatchIsNotReinterpretedAsATitleSubstringOnLaterParses() {
        val controller = EditorSparseController()
        controller.applyEngineMatches(sparseDocument(), "LEVEL=2", matchedLines = setOf(2))
        assertEquals(setOf(0, 2), controller.visibleLines())

        val withLiteralMatchText = OrgDocument(
            path = "sparse.org",
            lines = 8,
            roots = listOf(
                headline(1, "Alpha", 0, 6, children = listOf(headline(2, "Bee", 2, 4), headline(2, "Zeta", 4, 6))),
                headline(1, "LEVEL=2", 6, 8),
            ),
        )
        controller.onParsed(withLiteralMatchText)

        // MATCH operators are not title text, and an engine answer is fixed
        // until the user explicitly runs another query.
        assertEquals(setOf(0, 2), controller.visibleLines())
    }

    @Test
    fun aLineTypedOnInsideASparseTreeStaysVisible() {
        val controller = EditorSparseController()
        controller.apply(sparseDocument(), "nothing-matches") // the caret-only projection
        assertTrue(controller.visibleLines().isEmpty())

        // An in-line edit on line 5: the line the user types on becomes visible.
        controller.onLineEdit(oldLineCount = 8, newLineCount = 8, editedLine = 5, editedEndLineExclusive = 6)
        assertEquals(setOf(5), controller.visibleLines())
        assertEquals(
            listOf(SourceRange(0, 50), SourceRange(60, 80)),
            controller.hiddenRanges(8, ::lineStart),
        )
    }

    @Test
    fun sparseLinesFollowAnEditAboveThem() {
        val controller = EditorSparseController()
        controller.apply(sparseDocument(), "beta") // {0, 2}

        // A whole line inserted before line 0: everything moves down with it,
        // and the new line — where the caret is — is visible.
        controller.onLineEdit(8, 9, 0, 1, insertedAtLineStart = true)
        assertEquals(setOf(0, 1, 3), controller.visibleLines())

        // A line deleted below: the sparse lines above it stay; the line the
        // deletion collapsed onto (line 6, where the caret is) is visible.
        controller.onLineEdit(9, 8, 6, 7)
        assertEquals(setOf(0, 1, 3, 6), controller.visibleLines())
    }

    @Test
    fun sparseRevealLinesShowsTheRangeWithAncestorsOnly() {
        val controller = EditorSparseController()
        controller.apply(sparseDocument(), "beta") // visible: {0, 2}

        // The body of Gamma (5) and the headline Delta (6): Gamma itself joins
        // as the ancestor of 5, Delta is the headline of 6 — nothing else opens.
        assertTrue(controller.revealLines(5, 6))
        assertEquals(setOf(0, 2, 4, 5, 6), controller.visibleLines())

        // An already visible line changes nothing; so does an inverted range.
        assertFalse(controller.revealLines(2, 2))
        assertFalse(controller.revealLines(6, 5))

        // Without an active query there is nothing to reveal.
        controller.apply(sparseDocument(), "beta") // fresh reveals
        controller.apply(sparseDocument(), "")
        assertFalse(controller.revealLines(0, 7))

        // Never applied: no parse to walk.
        val fresh = EditorSparseController()
        assertFalse(fresh.revealLines(0, 7))
    }

    @Test
    fun foldedIntoNamesOverlappingSubtreesAndStrictlyContainingOnes() {
        val anchors = EditorFolding.anchorsOf(document) // One: hidden [10, 40)
        val collapsed = setOf(FoldingKey(0, 1))

        // A non-empty range meeting the hidden bytes.
        assertEquals(setOf(FoldingKey(0, 1)), EditorFolding.foldedInto(anchors, collapsed, 5, ::lineStart, 5, 45))
        assertEquals(setOf(FoldingKey(0, 1)), EditorFolding.foldedInto(anchors, collapsed, 5, ::lineStart, 15, 20))
        // A range entirely inside the visible headline line: nothing.
        assertTrue(EditorFolding.foldedInto(anchors, collapsed, 5, ::lineStart, 0, 10).isEmpty())

        // A collapsed point strictly inside the hidden subtree.
        assertEquals(setOf(FoldingKey(0, 1)), EditorFolding.foldedInto(anchors, collapsed, 5, ::lineStart, 25, 25))
        // The joints around the gap are visible positions: nothing unfolds.
        assertTrue(EditorFolding.foldedInto(anchors, collapsed, 5, ::lineStart, 10, 10).isEmpty())
        assertTrue(EditorFolding.foldedInto(anchors, collapsed, 5, ::lineStart, 40, 40).isEmpty())
        // A key that is not collapsed names nothing.
        assertTrue(EditorFolding.foldedInto(anchors, emptySet(), 5, ::lineStart, 5, 45).isEmpty())
    }

    @Test
    fun controllerRevealUnfoldsOnlyTheNamedKeys() {
        val controller = EditorFoldingController()
        controller.applyLoaded(document, FoldingState(), persisted = null)
        controller.hideAll()

        assertTrue(controller.reveal(listOf(FoldingKey(0, 1))))
        assertEquals(setOf(FoldingKey(2, 2)), controller.collapsed)
        assertEquals(mapOf(FoldingKey(2, 2) to "Two"), controller.titles)

        // A key that is not collapsed, an unknown one and an empty list change nothing.
        assertFalse(controller.reveal(listOf(FoldingKey(0, 1))))
        assertFalse(controller.reveal(listOf(FoldingKey(3, 1))))
        assertFalse(controller.reveal(emptyList()))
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
    fun applyEditMovesAnchorsWithKeysAndRevealsTouchedHeadlines() {
        val three = FoldingKey(4, 1)
        val one = EditorFoldAnchor(FoldingKey(0, 1), "One", 4)
        val titles = mapOf(three to "Three")

        fun shift(oldLines: Int, newLines: Int, editedLine: Int, end: Int) =
            EditorFolding.applyEdit(listOf(one), setOf(three), titles, oldLines, newLines, editedLine, end)

        // A line inserted inside One's subtree (lines 2–3): the subtree grows
        // with it, the key below moves by the delta, its title travels along.
        shift(5, 6, 2, 4).also {
            assertEquals(setOf(FoldingKey(5, 1)), it.collapsed)
            assertEquals(mapOf(FoldingKey(5, 1) to "Three"), it.titles)
            assertEquals(listOf(EditorFoldAnchor(FoldingKey(0, 1), "One", 5)), it.anchors)
        }

        // The headline line changed structurally (a line added on it): revealed.
        assertTrue(shift(5, 6, 4, 6).collapsed.isEmpty())

        // An edit inside that one line — a typed title — moves no anchor: the
        // key stays, the outdated title is forgotten for the parse to re-record.
        shift(5, 5, 4, 5).also {
            assertEquals(setOf(three), it.collapsed)
            assertTrue(it.titles.isEmpty())
            assertEquals(listOf(one), it.anchors)
        }

        // An edit crossing the subtree end is ambiguous: the anchor is revealed.
        assertTrue(shift(5, 4, 3, 5).anchors.isEmpty())

        // An edit at the very start of the line AFTER the subtree belongs to
        // that next entry: the subtree keeps its end.
        assertEquals(listOf(EditorFoldAnchor(FoldingKey(0, 1), "One", 4)), shift(5, 6, 4, 6).anchors)

        // An unknown span moves nothing.
        assertEquals(listOf(one), shift(5, 4, 0, 0).anchors)
        assertEquals(setOf(three), shift(5, 4, 0, 0).collapsed)
    }

    @Test
    fun wholeLinesInsertedBeforeAFoldedHeadlineMoveItDownIntact() {
        val three = FoldingKey(4, 1)
        val one = EditorFoldAnchor(FoldingKey(0, 1), "One", 4)

        // A newline typed at the very start of the folded headline: the
        // headline and its subtree move down whole, the fold and its title travel along.
        val moved = EditorFolding.applyEdit(
            anchors = listOf(one),
            collapsed = setOf(three, FoldingKey(0, 1)),
            titles = mapOf(three to "Three", FoldingKey(0, 1) to "One"),
            oldLineCount = 5,
            newLineCount = 6,
            editedLine = 0,
            editedEndLineExclusive = 1,
            insertedAtLineStart = true,
        )
        assertEquals(setOf(FoldingKey(5, 1), FoldingKey(1, 1)), moved.collapsed)
        assertEquals(mapOf(FoldingKey(5, 1) to "Three", FoldingKey(1, 1) to "One"), moved.titles)
        assertEquals(listOf(EditorFoldAnchor(FoldingKey(1, 1), "One", 5)), moved.anchors)
    }

    @Test
    fun inLineEditOfAFoldedHeadlineKeepsTheFold_TheParseDecidesByLevelAndTitle() {
        val controller = EditorFoldingController()
        controller.applyLoaded(document, FoldingState(), persisted = null)
        controller.cycle(0, 0) { line -> lineStart(line) }
        assertEquals(mapOf(FoldingKey(0, 1) to "One"), controller.titles)

        // A title typed on the folded headline: the anchor does not move, the
        // fold stays, the old title is forgotten …
        controller.onLineEdit(oldLineCount = 5, newLineCount = 5, editedLine = 0, editedEndLineExclusive = 1)
        assertEquals(setOf(FoldingKey(0, 1)), controller.collapsed)
        assertEquals(
            listOf(
                EditorFoldAnchor(FoldingKey(0, 1), "One", 4),
                EditorFoldAnchor(FoldingKey(2, 2), "Two", 4),
            ),
            controller.anchors,
        )
        assertTrue(controller.titles.isEmpty())

        // … and the parse of the renamed headline keeps it folded, the new
        // title being the reference from now on.
        val renamed = OrgDocument("folding.org", 5, listOf(headline(1, "Renamed", 0, 4, children = listOf(leafTwo)), leafThree))
        controller.onParsed(renamed)
        assertEquals(setOf(FoldingKey(0, 1)), controller.collapsed)
        assertEquals(mapOf(FoldingKey(0, 1) to "Renamed"), controller.titles)

        // A key that drifted onto another headline (no edit delta reached it,
        // e.g. after an undo) is revealed by the parse.
        val other = OrgDocument("folding.org", 5, listOf(headline(1, "Other", 0, 4, children = listOf(leafTwo)), leafThree))
        controller.onParsed(other)
        assertTrue(controller.collapsed.isEmpty())
    }

    @Test
    fun aStructuralEditOnAFoldedHeadlineLineRevealsIt() {
        val controller = EditorFoldingController()
        controller.applyLoaded(document, FoldingState(), persisted = null)
        controller.cycle(0, 0) { line -> lineStart(line) }

        // A newline inside the headline (or at its start): the line is no
        // longer what the anchor described — revealed, conservatively.
        controller.onLineEdit(oldLineCount = 5, newLineCount = 6, editedLine = 0, editedEndLineExclusive = 2)
        assertTrue(controller.collapsed.isEmpty())
        assertEquals(listOf(EditorFoldAnchor(FoldingKey(3, 2), "Two", 5)), controller.anchors)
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
    fun controllerCycleFoldsLastLeafBodyToHeadlineOnly() {
        val lastLeaf = headline(level = 1, title = "Last", startLine = 0, endLine = 2)
        val document = OrgDocument(path = "last-leaf.org", lines = 2, roots = listOf(lastLeaf))
        val controller = EditorFoldingController()
        controller.applyLoaded(document, startup = FoldingState(), persisted = null)

        val collapsed = controller.cycle(line = 0, point = 15) { line -> lineStart(line) }

        assertEquals(OrgCycleOutcome.Toggled(FoldingKey(0, 1), collapsed = true, point = 9), collapsed)
        assertEquals(
            listOf(SourceRange(10, 20)),
            EditorFolding.hiddenRanges(controller.anchors, controller.collapsed, 2, ::lineStart),
        )
        assertEquals(
            listOf(SourceRange(0, 10)),
            EditorFolding.visibleRuns(
                base = SourceRange(0, 20),
                hidden = EditorFolding.hiddenRanges(controller.anchors, controller.collapsed, 2, ::lineStart),
            ),
        )
    }

    @Test
    fun controllerCycleClassifiesNoHeadlineAndBodylessHeadline() {
        val controller = EditorFoldingController()
        controller.applyLoaded(document, startup = FoldingState(), persisted = null)

        assertEquals(OrgCycleOutcome.NoHeadline, controller.cycle(1, 0) { line -> lineStart(line) })
        assertEquals(OrgCycleOutcome.LeafHeadline, controller.cycle(4, 40) { line -> lineStart(line) })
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
    fun persistedFoldRequiresTheSameTitleAndRejectsLegacyAmbiguousKeys() {
        val key = FoldingKey(0, 1)
        val saved = FoldingState(collapsed = setOf(key), titles = mapOf(key to "One"))
        val controller = EditorFoldingController()
        controller.applyLoaded(document, startup = FoldingState(), persisted = saved)
        assertEquals(setOf(key), controller.collapsed)

        val renamed = OrgDocument(
            "folding.org",
            document.lines,
            listOf(headline(1, "Renamed", 0, 4, children = listOf(leafTwo)), leafThree),
        )
        controller.applyLoaded(renamed, startup = FoldingState(), persisted = saved)
        assertTrue(controller.collapsed.isEmpty())

        // v1/partial records have no title proof: fail open, never fold another
        // headline merely because it reused the same line and level.
        controller.applyLoaded(
            document,
            startup = FoldingState(),
            persisted = FoldingState(collapsed = setOf(key)),
        )
        assertTrue(controller.collapsed.isEmpty())
    }

    @Test
    fun controllerHideAllShowAllToggleAroundTheAnchors() {
        val controller = EditorFoldingController()
        controller.applyLoaded(document, startup = FoldingState(), persisted = null)

        assertTrue(controller.hideAll())
        assertEquals(setOf(FoldingKey(0, 1), FoldingKey(2, 2)), controller.collapsed)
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
