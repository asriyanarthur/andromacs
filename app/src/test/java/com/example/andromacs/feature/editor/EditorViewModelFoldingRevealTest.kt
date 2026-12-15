package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.EditorWindow
import com.example.andromacs.core.editor.ProjectionSelection
import com.example.andromacs.core.editor.SourceRange
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.FoldingState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * T-388 (S-066 FR-12/FR-4): the targeted reveal of the projection. Navigation
 * to a target a fold or the sparse tree hides, and an ambiguous edit that
 * meets hidden bytes, show exactly what they touch — a visibility change of
 * the one EditorBuffer, never a source edit, dirty change or undo step, and
 * never a hidden widen of a narrowing.
 *
 * The fixture (`lines[i]` is the 0-based start offset of line `i`):
 * ```
 * 0  * Alpha       [0, 4)
 * 2    ** Beta     leaf
 * 4  * Gamma       [4, 8)
 * 6    ** Delta    leaf
 * 8  * Epsilon     leaf
 * ```
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelFoldingRevealTest {

    private val mainDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
        AppLog.reset()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        AppLog.reset()
    }

    private val text = "* Alpha\nbody alpha\n** Beta\nbody beta\n" +
        "* Gamma\nbody gamma\n** Delta\nbody delta\n* Epsilon\nbody epsilon\n"
    private val lines = intArrayOf(0, 8, 19, 27, 37, 45, 56, 65, 76, 86)
    private val alphaHidden = SourceRange(8, 37)
    private val gammaHidden = SourceRange(45, 76)
    private val whole = listOf(SourceRange(0, text.length))

    private class FakeRepository(private val text: String) : EditorDocumentRepository {
        override suspend fun load(relativePath: String): EditorLoadResult =
            EditorLoadResult.Loaded(EditorBuffer.fromText(text))

        override suspend fun revision(relativePath: String): Long? = 7L
    }

    private class FakeSaveRepository : EditorSaveRepository {
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome =
            SaveOutcome.Saved(SaveSuccess(relativePath, FileFingerprint.of(bytes), 8L, false))
    }

    /** Holds the first actual write; its coroutine cancellation releases it. */
    private class HeldFirstSaveStore : RecordingStore() {
        private val first = CompletableDeferred<Unit>()
        private var calls = 0

        override suspend fun save(relativePath: String, state: FoldingState) {
            calls++
            if (calls == 1) first.await()
            saved += relativePath to state
        }
    }

    /** Folding persistence of the test: every save is recorded, nothing is stored on disk. */
    private open class RecordingStore : EditorFoldingStore {
        val saved = mutableListOf<Pair<String, FoldingState>>()

        override suspend fun load(relativePath: String): FoldingState? = null

        override suspend fun save(relativePath: String, state: FoldingState) {
            saved += relativePath to state
        }
    }

    private fun TestScope.loaded(store: RecordingStore = RecordingStore()): Pair<EditorViewModel, RecordingStore> {
        val viewModel = EditorViewModel(
            relativePath = "reveal.org",
            repository = FakeRepository(text),
            saveRepository = FakeSaveRepository(),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            foldingStore = store,
        )
        viewModel.load()
        advanceUntilIdle()
        return viewModel to store
    }

    private fun TestScope.foldAlpha(viewModel: EditorViewModel) {
        viewModel.orgCycle(point = lines[0] + 2) // on the headline line (Tab routing, AC-1)
        advanceUntilIdle()
    }

    @Test
    fun hiddenJumpTargetUnfoldsItsSubtreeAndNothingElse() = runTest {
        val (viewModel, store) = loaded()
        foldAlpha(viewModel)
        val folded = listOf(SourceRange(0, 8), SourceRange(37, text.length))
        assertEquals(folded, viewModel.projectionVisibleRanges())
        assertEquals(1, store.saved.size) // the manual toggle was persisted
        val versionBefore = viewModel.foldingVersion.value

        // Occur/find jump to a line the fold hides: the line is revealed
        // before the selection is published, so the field can show it.
        viewModel.jumpToLine(3)
        advanceUntilIdle()

        assertEquals(lines[3], viewModel.selectionRequest.value!!.start)
        assertEquals(whole, viewModel.projectionVisibleRanges())
        assertTrue(viewModel.foldedHeadlineLineEnds().isEmpty())
        assertEquals(versionBefore + 1, viewModel.foldingVersion.value)
        // The reveal is a visibility change the user asked for: it is persisted too.
        assertEquals("reveal.org" to FoldingState(), store.saved.last())
        assertFalse(viewModel.isDirty)
        assertFalse(viewModel.historyState.value.canUndo)
        assertEquals(text, viewModel.buffer().editableText())
    }

    @Test
    fun defaultExpandedLoadSkipsTheInitialOrgParseUntilTheFirstFold() = runTest {
        val (viewModel, _) = loaded()
        fun parses() = AppLog.log.recentRecords().count { it.name == "perf.editor.org_parse" }
        assertEquals(0, parses())

        viewModel.orgCycle(lines[0])
        advanceUntilIdle()

        assertTrue(viewModel.foldedHeadlineLineEnds().isNotEmpty())
        assertEquals(1, parses())
    }

    @Test
    fun foldingPersistenceCoalescesABurstAndTheLastToggleWins() = runTest {
        val store = RecordingStore()
        val (viewModel, _) = loaded(store)
        viewModel.orgCycle(lines[0]) // collapsed
        runCurrent()
        assertTrue(store.saved.isEmpty())
        viewModel.orgCycle(lines[0]) // expanded
        runCurrent()
        advanceTimeBy(500)
        viewModel.orgCycle(lines[0]) // collapsed; restarts the debounce
        runCurrent()
        advanceTimeBy(999)
        runCurrent()
        assertTrue(store.saved.isEmpty())
        advanceTimeBy(1)
        runCurrent()

        assertEquals(listOf(true), store.saved.map { it.second.collapsed.isNotEmpty() })
    }

    @Test
    fun backgroundFlushWritesAPendingFoldingSnapshotImmediately() = runTest {
        val store = RecordingStore()
        val (viewModel, _) = loaded(store)
        viewModel.orgCycle(lines[0])
        runCurrent()
        assertTrue(store.saved.isEmpty())

        viewModel.flushFolding()
        runCurrent()

        assertEquals(1, store.saved.size)
        assertTrue(store.saved.single().second.collapsed.isNotEmpty())
    }

    @Test
    fun flushCancellingAnInFlightSaveDoesNotEraseThePendingSnapshot() = runTest {
        val store = HeldFirstSaveStore()
        val (viewModel, _) = loaded(store)
        viewModel.orgCycle(lines[0])
        advanceTimeBy(1_000)
        runCurrent() // the first writer is now suspended inside save

        viewModel.flushFolding()
        runCurrent()

        assertEquals(1, store.saved.size)
        assertTrue(store.saved.single().second.collapsed.isNotEmpty())
    }

    @Test
    fun hiddenExplicitSelectionIsRevealedByTheOwnerPolicy() = runTest {
        val (viewModel, store) = loaded()
        foldAlpha(viewModel)
        val versionBefore = viewModel.foldingVersion.value

        // The field asks the owner's reveal policy for a selection that is
        // hidden (ADR-0027 §3: an explicit selection becomes visible through
        // the owner, never by applying a stale visible offset).
        val shown = viewModel.projectionReveal(viewModel.projectionVisibleRanges(), ProjectionSelection.point(lines[3]))

        assertEquals(whole, shown)
        assertEquals(whole, viewModel.projectionVisibleRanges())
        assertEquals(versionBefore + 1, viewModel.foldingVersion.value)
        advanceUntilIdle()
        assertEquals(2, store.saved.size)
        assertFalse(viewModel.isDirty)
    }

    @Test
    fun windowedJumpToAFoldedLineRevealsItBeforeTheWindowMoves() = runTest {
        // Above the windowed threshold: the first headline owns a body of
        // 6000 lines and one child headline.
        val big = buildString {
            append("* Top\n")
            repeat(6000) { append("body line $it ${"x".repeat(24)}\n") }
            append("** Child\n")
            append("child body\n")
            append("* Next\n")
            append("tail\n")
        }
        val lineStarts = mutableListOf(0)
        big.forEachIndexed { index, ch -> if (ch == '\n') lineStarts += index + 1 }
        val viewModel = EditorViewModel(
            relativePath = "big.org",
            repository = FakeRepository(big),
            saveRepository = FakeSaveRepository(),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        viewModel.load()
        advanceUntilIdle()

        viewModel.orgCycle(point = 2) // the headline "Top"
        advanceUntilIdle()
        assertTrue(viewModel.foldedHeadlineLineEnds().isNotEmpty())

        // A jump into the folded body: the window opens around the line and
        // the line is visible — the window path publishes no selection the
        // field's reveal policy could answer, so the owner reveals first.
        viewModel.jumpToLine(2)
        advanceUntilIdle()
        val target = lineStarts[2]
        assertTrue(viewModel.foldedHeadlineLineEnds().isEmpty())
        assertTrue(viewModel.projectionVisibleRanges().any { target in it.start until it.endExclusive })

        // A jump to a visible line leaves a fold alone: "Next" is the joint
        // right after the hidden subtree.
        viewModel.orgCycle(point = 2)
        advanceUntilIdle()
        val next = big.substring(0, big.indexOf("* Next")).count { it == '\n' }
        viewModel.jumpToLine(next)
        advanceUntilIdle()
        assertTrue(viewModel.foldedHeadlineLineEnds().isNotEmpty())
    }

    @Test
    fun visibleJumpTargetUnfoldsNothing() = runTest {
        val (viewModel, store) = loaded()
        foldAlpha(viewModel)
        val folded = listOf(SourceRange(0, 8), SourceRange(37, text.length))
        val versionBefore = viewModel.foldingVersion.value
        val savesBefore = store.saved.size

        // A visible line, and the two joints around the gap (the end of the
        // headline line and the first byte after the hidden body), show as they are.
        for (visible in intArrayOf(lines[1], lines[4], lines[8] + 2)) {
            assertEquals(
                folded,
                viewModel.projectionReveal(viewModel.projectionVisibleRanges(), ProjectionSelection.point(visible)),
            )
        }
        assertEquals(folded, viewModel.projectionVisibleRanges())
        assertEquals(versionBefore, viewModel.foldingVersion.value)
        assertEquals(savesBefore, store.saved.size)
    }

    @Test
    fun rangeAcrossAFoldUnfoldsEverySubtreeItMeets() = runTest {
        val (viewModel, _) = loaded()
        foldAlpha(viewModel)
        viewModel.orgCycle(point = lines[4] + 2) // the headline Gamma
        advanceUntilIdle()
        val folded = listOf(SourceRange(0, 8), SourceRange(37, 45), SourceRange(76, text.length))
        assertEquals(folded, viewModel.projectionVisibleRanges())

        // An ambiguous edit from inside "* Gamma" into its hidden body meets
        // Gamma only; Alpha stays folded.
        val selection = ProjectionSelection(lines[4] + 2, lines[5] + 3)
        assertEquals(
            listOf(SourceRange(0, 8), SourceRange(37, text.length)),
            viewModel.projectionReveal(viewModel.projectionVisibleRanges(), selection),
        )
        assertEquals(listOf(SourceRange(0, 8), SourceRange(37, text.length)), viewModel.projectionVisibleRanges())
        assertFalse(viewModel.isDirty)
    }

    @Test
    fun revealNeverWidensANarrowing() = runTest {
        val (viewModel, _) = loaded()
        assertTrue(viewModel.mxNarrowToSubtree(lines[0])) // the subtree of Alpha: lines 0..3
        foldAlpha(viewModel)
        val narrowed = listOf(SourceRange(0, 8)) // [0, 37) minus the hidden [8, 37)
        assertEquals(narrowed, viewModel.projectionVisibleRanges())

        // A selection outside the narrowing is clamped away by the base range,
        // not shown: the reveal unfolds nothing and widens nothing.
        val outside = ProjectionSelection.point(lines[9])
        assertEquals(narrowed, viewModel.projectionReveal(viewModel.projectionVisibleRanges(), outside))
        assertEquals(narrowed, viewModel.projectionVisibleRanges())
        assertEquals(EditorWindow(0, 4), viewModel.narrowingState.value.window)
    }

    @Test
    fun rangeInsideASparseTreeShowsItsLinesWithAncestors() = runTest {
        val (viewModel, store) = loaded()
        viewModel.orgMatchSparseTree("Beta") // visible: {0 Alpha, 2 Beta}
        advanceUntilIdle()
        val sparse = listOf(SourceRange(0, 8), SourceRange(19, 27))
        assertEquals(sparse, viewModel.projectionVisibleRanges())
        val versionBefore = viewModel.foldingVersion.value

        // An ambiguous edit from "body beta" into "body gamma": lines 3..5
        // with the ancestors they need (Gamma joins); Delta and Epsilon stay hidden.
        val selection = ProjectionSelection(lines[3], lines[5] + 4)
        val expected = listOf(SourceRange(0, 8), SourceRange(19, 56))
        assertEquals(expected, viewModel.projectionReveal(viewModel.projectionVisibleRanges(), selection))
        assertEquals(expected, viewModel.projectionVisibleRanges())
        assertEquals(versionBefore + 1, viewModel.foldingVersion.value)
        assertFalse(viewModel.isDirty)
        // No fold changed: a sparse reveal is no folding persistence write.
        assertTrue(store.saved.isEmpty())
    }

    @Test
    fun sparseRangeEndingAtALineStartDoesNotRevealThatNextLine_forwardOrReversed() = runTest {
        val selections = listOf(
            ProjectionSelection(lines[2], lines[4]),
            ProjectionSelection(lines[4], lines[2]),
        )
        for (selection in selections) {
            val (viewModel, _) = loaded()
            viewModel.orgMatchSparseTree("Beta")
            advanceUntilIdle()

            val shown = viewModel.projectionReveal(viewModel.projectionVisibleRanges(), selection)

            // [Beta,Gamma) includes Beta's body, but not the Gamma headline at
            // the exclusive end. Direction must not change that boundary.
            assertEquals(listOf(SourceRange(0, 8), SourceRange(19, 37)), shown)
            assertFalse(viewModel.isDirty)
        }
    }

    @Test
    fun typingOnAFoldedHeadlineKeepsItFolded() = runTest {
        val (viewModel, _) = loaded()
        foldAlpha(viewModel)
        val folded = listOf(SourceRange(0, 8), SourceRange(37, text.length))

        // A character typed into the title of the folded headline.
        assertTrue(viewModel.onProjectionEdit(EditorBuffer.RangeEdit(2, 2, "X")))
        assertEquals("* XAlpha\nbody alpha\n", viewModel.buffer().editableText().subSequence(0, 20).toString())
        // At once, and after the debounced parse that re-checks level and title.
        assertEquals(listOf(SourceRange(0, 9), SourceRange(38, text.length + 1)), viewModel.projectionVisibleRanges())
        advanceUntilIdle()
        assertEquals(listOf(SourceRange(0, 9), SourceRange(38, text.length + 1)), viewModel.projectionVisibleRanges())
        assertTrue(viewModel.foldedHeadlineLineEnds().isNotEmpty())
    }

    @Test
    fun aLineInsertedAboveAFoldMovesItsHiddenRangeAtOnce() = runTest {
        val (viewModel, _) = loaded()
        foldAlpha(viewModel)

        assertTrue(viewModel.onProjectionEdit(EditorBuffer.RangeEdit(0, 0, "intro\n")))
        // Before any parse: the fold hides the same CONTENT as before — the
        // headline moved down with its subtree.
        val moved = listOf(SourceRange(0, 14), SourceRange(43, text.length + 6))
        assertEquals(moved, viewModel.projectionVisibleRanges())
        advanceUntilIdle()
        assertEquals(moved, viewModel.projectionVisibleRanges())
    }

    @Test
    fun hidingEverythingMovesAHiddenPointOntoTheVisibleHeadline() = runTest {
        val (viewModel, _) = loaded()
        viewModel.onSelectionChanged(lines[1], lines[1]) // the caret on the body that will be hidden

        viewModel.orgGlobalCycle()
        advanceUntilIdle()

        // Every headline with content is folded, including leaves at EOF.
        assertEquals(
            listOf(SourceRange(0, 8), SourceRange(37, 45), SourceRange(76, 86)),
            viewModel.projectionVisibleRanges(),
        )
        // The point is on the headline text (before its newline), not on the
        // joint: the next live key is one admitted visible edit.
        assertEquals(7, viewModel.selectionRequest.value?.start)
        assertEquals(7, viewModel.selectionRequest.value?.end)
    }

    @Test
    fun aSparseTreeMovesAHiddenPointOntoTheVisibleLine() = runTest {
        val (viewModel, _) = loaded()
        viewModel.onSelectionChanged(lines[3], lines[3]) // "body beta": hidden by the sparse tree

        viewModel.orgMatchSparseTree("Beta")
        advanceUntilIdle()

        assertEquals(listOf(SourceRange(0, 8), SourceRange(19, 27)), viewModel.projectionVisibleRanges())
        // The end of "** Beta" — its newline — not the joint after it.
        assertEquals(26, viewModel.selectionRequest.value?.start)
    }

    private fun EditorViewModel.buffer() = (state.value as EditorState.Loaded).buffer
}
