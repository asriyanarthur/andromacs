package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.ProjectionSelection
import com.example.andromacs.core.editor.SourceRange
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.ui.edit.KillRing
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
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
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * T-388 AC-5 (S-066 FR-5/FR-13, ADR-0027 §5): the explicit structural
 * commands of the editor work from the point on the live buffer. An Org
 * subtree — folded or not — is deleted or moved only through them, on the
 * parse of the current version: one change, one undo step, dirty, the disk
 * untouched; a stale parse is refused. Properties are a buffer edit too.
 *
 * ```
 * 0  * Alpha       [0, 4)     lines[0]  = 0
 * 2    ** Beta     leaf       lines[2]  = 19
 * 4  * Gamma       [4, 8)     lines[4]  = 37
 * 6    ** Delta    leaf       lines[6]  = 56
 * 8  * Epsilon     [8, 10)    lines[8]  = 76
 * 9  body epsilon             length    = 99
 * ```
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelStructuralTest {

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
    private val alphaBlock = "* Alpha\nbody alpha\n** Beta\nbody beta\n"
    private val gammaBlock = "* Gamma\nbody gamma\n** Delta\nbody delta\n"
    private val epsilonBlock = "* Epsilon\nbody epsilon\n"
    private val lines = intArrayOf(0, 8, 19, 27, 37, 45, 56, 65, 76, 86)

    private class FakeRepository(private val text: String) : EditorDocumentRepository {
        override suspend fun load(relativePath: String): EditorLoadResult =
            EditorLoadResult.Loaded(EditorBuffer.fromText(text))

        override suspend fun revision(relativePath: String): Long? = 7L
    }

    private class FakeSaveRepository : EditorSaveRepository {
        var saves = 0

        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome {
            saves++
            return SaveOutcome.Saved(SaveSuccess(relativePath, FileFingerprint.of(bytes), 8L, false))
        }
    }

    private fun TestScope.loaded(
        text: String = this@EditorViewModelStructuralTest.text,
        ioDispatcher: CoroutineDispatcher = UnconfinedTestDispatcher(testScheduler),
    ): Triple<EditorViewModel, FakeSaveRepository, KillRing> {
        val save = FakeSaveRepository()
        val ring = KillRing()
        val viewModel = EditorViewModel(
            relativePath = "structural.org",
            repository = FakeRepository(text),
            saveRepository = save,
            ioDispatcher = ioDispatcher,
            killRing = ring,
        )
        viewModel.load()
        // A held dispatcher is emptied after every main step: the load chains
        // its revision probe and the initial parse behind each other.
        repeat(3) {
            (ioDispatcher as? HeldDispatcher)?.release()
            advanceUntilIdle()
        }
        return Triple(viewModel, save, ring)
    }

    /** A dispatcher the test empties by hand: a parse stays in flight until then. */
    private class HeldDispatcher : CoroutineDispatcher() {
        private val queue = ArrayDeque<Runnable>()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            queue += block
        }

        val pending: Int get() = queue.size

        fun releaseOne() {
            if (queue.isNotEmpty()) queue.removeFirst().run()
        }

        fun release() {
            while (queue.isNotEmpty()) queue.removeFirst().run()
        }
    }

    private fun EditorViewModel.buffer() = (state.value as EditorState.Loaded).buffer

    private fun EditorViewModel.text() = buffer().editableText().toString()

    @Test
    fun ordinaryYankAcrossAFoldRevealsAndRejectsBeforeMutation() = runTest {
        val (viewModel, _, _) = loaded()
        assertEquals(OrgSubtreeResult.OK, viewModel.orgCopySubtree(lines[0]))
        viewModel.orgCycle(lines[0])
        advanceUntilIdle()

        val mark = lines[0] + 2
        val point = lines[4] + 2
        viewModel.setMark(mark)
        viewModel.movePointTo(mark, point, "hardware", "test-setup")
        val before = viewModel.text()
        val undoBefore = viewModel.historyState.value.canUndo

        val inserted = viewModel.yank(point)

        assertNull(inserted)
        assertEquals(before, viewModel.text())
        assertFalse(viewModel.isDirty)
        assertEquals(undoBefore, viewModel.historyState.value.canUndo)
        assertEquals(listOf(SourceRange(0, before.length)), viewModel.projectionVisibleRanges())
    }

    @Test
    fun collapsedYankStrictlyInsideFoldIsRejectedBeforeMutation() = runTest {
        val (viewModel, _, ring) = loaded("* Top\nhidden\n* Next\n")
        ring.push("X")
        viewModel.orgCycle(0)
        advanceUntilIdle()
        val before = viewModel.text()

        val inserted = viewModel.yank(8)

        assertNull(inserted)
        assertEquals(before, viewModel.text())
        assertFalse(viewModel.isDirty)
        assertFalse(viewModel.historyState.value.canUndo)
    }

    @Test
    fun collapsedProjectionEditStrictlyInsideFoldIsRejectedButVisibleControlsPass() = runTest {
        val (viewModel, _, _) = loaded("* Top\nhidden\n* Next\n")
        viewModel.orgCycle(0)
        advanceUntilIdle()
        val before = viewModel.text()

        assertFalse(viewModel.onProjectionEdit(EditorBuffer.RangeEdit(8, 8, "X")))
        assertEquals(before, viewModel.text())
        assertFalse(viewModel.isDirty)
        assertFalse(viewModel.historyState.value.canUndo)

        // The rejected point is visible now: a same-point retry is ordinary.
        assertTrue(viewModel.onProjectionEdit(EditorBuffer.RangeEdit(8, 8, "R")))
        assertEquals("* Top\nhiRdden\n* Next\n", viewModel.text())
    }

    @Test
    fun paletteInsertStrictlyInsideFoldIsRejectedBeforeMutation() = runTest {
        val (viewModel, _, _) = loaded("* Top\nhidden\n* Next\n")
        viewModel.orgCycle(0)
        advanceUntilIdle()
        val before = viewModel.text()

        // Offset 8 lies strictly inside the hidden "hidden", not a joint.
        assertFalse(viewModel.mxInsertText(8, "X"))
        assertEquals(before, viewModel.text())
        assertFalse(viewModel.isDirty)
        assertFalse(viewModel.historyState.value.canUndo)

        // The rejected point is revealed now: the palette retry applies
        // as an ordinary write (T-398 round 3 M-2, C-1).
        assertTrue(viewModel.mxInsertText(8, "R"))
        assertEquals("* Top\nhiRdden\n* Next\n", viewModel.text())
    }

    @Test
    fun collapsedProjectionEditAtBothFoldJointSidesRemainsAllowed() = runTest {
        val (viewModel, _, _) = loaded("* Top\nhidden\n* Next\n")
        viewModel.orgCycle(0)
        advanceUntilIdle()

        // First edit the downstream side so the upstream offset stays exact.
        assertTrue(viewModel.onProjectionEdit(EditorBuffer.RangeEdit(13, 13, "B")))
        assertTrue(viewModel.onProjectionEdit(EditorBuffer.RangeEdit(6, 6, "A")))

        assertEquals("* Top\nAhidden\nB* Next\n", viewModel.text())
    }

    @Test
    fun yankPopAfterFoldingItsInsertionRejectsWithoutConsumingTheRingThenRetriesVisible() = runTest {
        val (viewModel, _, ring) = loaded()
        ring.push("* Old\nbody old\n")
        ring.push("* New\nbody new\n")
        assertTrue(viewModel.yank(0) != null)
        viewModel.orgCycle(0)
        advanceUntilIdle()
        val before = viewModel.text()
        assertTrue(viewModel.yankPopAvailable)

        assertNull(viewModel.yankPop())

        assertEquals(before, viewModel.text())
        assertTrue(viewModel.yankPopAvailable)
        assertTrue(viewModel.projectionVisibleRanges().any { it.start == 0 && it.endExclusive >= 15 })
        assertTrue(viewModel.yankPop() != null)
        assertTrue(viewModel.text().startsWith("* Old\nbody old\n"))
    }

    @Test
    fun queryReplaceMatchHiddenBeforeConfirmRevealsAndRejectsWithoutAdvancing() = runTest {
        val (viewModel, _, _) = loaded()
        assertEquals(
            ReplaceStartResult.Started,
            viewModel.startQueryReplace("body alpha", "REPLACED", false, 0),
        )
        val match = viewModel.replaceState.value?.match
        viewModel.orgCycle(0)
        advanceUntilIdle()
        val before = viewModel.text()

        viewModel.confirmReplace()

        assertEquals(before, viewModel.text())
        assertFalse(viewModel.isDirty)
        assertEquals(match, viewModel.replaceState.value?.match)
        assertTrue(viewModel.projectionVisibleRanges().any { range ->
            match != null && match.absoluteStart >= range.start && match.absoluteEnd <= range.endExclusive
        })
        viewModel.confirmReplace()
        assertTrue(viewModel.text().contains("REPLACED"))
    }

    // --- cut -----------------------------------------------------------------

    @Test
    fun cutRemovesTheSubtreeByItsCanonicalRange_oneUndo_theDiskUntouched() = runTest {
        val (viewModel, save, ring) = loaded()

        assertEquals(OrgSubtreeResult.OK, viewModel.orgCutSubtree(lines[1]))

        assertEquals(gammaBlock + epsilonBlock, viewModel.text())
        assertEquals(alphaBlock, ring.head())
        assertTrue(viewModel.isDirty)
        assertTrue(viewModel.historyState.value.canUndo)
        assertEquals(0, save.saves)
        // Point: the next surviving headline took the place of the cut one.
        assertEquals(0, viewModel.selectionRequest.value?.start)
        // One undo returns the whole subtree.
        assertTrue(viewModel.undo())
        assertEquals(text, viewModel.text())
        assertFalse(viewModel.isDirty)
    }

    @Test
    fun cutPointEndsOnTheNearestHeadlineWhenNothingSurvivesBelow() = runTest {
        val (viewModel, _, _) = loaded()

        assertEquals(OrgSubtreeResult.OK, viewModel.orgCutSubtree(lines[5])) // inside Gamma

        // Line 4 now holds "* Epsilon": the point is on it.
        assertEquals(alphaBlock + epsilonBlock, viewModel.text())
        assertEquals(lines[4], viewModel.selectionRequest.value?.start)
    }

    @Test
    fun cutDeletesAFoldedSubtreeWithoutRevealingItFirst() = runTest {
        val (viewModel, _, ring) = loaded()
        viewModel.orgCycle(lines[4]) // Gamma folded: lines 5–7 hidden
        advanceUntilIdle()

        assertEquals(OrgSubtreeResult.OK, viewModel.orgCutSubtree(lines[4]))

        assertEquals(alphaBlock + epsilonBlock, viewModel.text())
        assertEquals(gammaBlock, ring.head())
        // The fold of a removed node is gone; the other anchors followed the edit.
        assertTrue(viewModel.foldedHeadlineLineEnds().isEmpty())
        assertTrue(viewModel.undo())
        assertEquals(text, viewModel.text())
        advanceUntilIdle()
        // After the undo the parse restores the tree; the fold itself is not an undo step.
        assertTrue(viewModel.foldedHeadlineLineEnds().isEmpty())
    }

    @Test
    fun cutWithoutAHeadlineChangesNothing() = runTest {
        val (viewModel, _, ring) = loaded("plain text\nno headline here\n")

        assertEquals(OrgSubtreeResult.NO_HEADLINE, viewModel.orgCutSubtree(3))

        assertEquals("plain text\nno headline here\n", viewModel.text())
        assertNull(ring.head())
        assertFalse(viewModel.isDirty)
    }

    @Test
    fun cutOnAStaleParseIsRefused() = runTest {
        // The parser answers on a dispatcher the test holds back.
        val io = HeldDispatcher()
        val (viewModel, _, ring) = loaded(ioDispatcher = io)
        assertTrue(viewModel.mxInsertText(lines[9], "!")) // a buffer version nobody parsed yet

        var result: OrgSubtreeResult? = null
        val command = launch { result = viewModel.orgCutSubtree(lines[1]) }
        // The command runs up to its parse, which waits on the held dispatcher …
        runCurrent()
        assertEquals("the command waits for the parse", null, result)
        // … and the buffer moves on meanwhile.
        assertTrue(viewModel.mxInsertText(lines[9], "?"))
        io.release()
        advanceUntilIdle()
        command.join()

        assertEquals(OrgSubtreeResult.STALE_PARSE, result)
        assertEquals(text.replaceRange(lines[9], lines[9], "?!"), viewModel.text())
        assertNull(ring.head())
    }

    @Test
    fun cutInsideSparseDoesNotRevealSurvivingBodyLines() = runTest {
        val (viewModel, save, _) = loaded()
        viewModel.orgMatchSparseTree("Beta")
        advanceUntilIdle()

        assertEquals(OrgSubtreeResult.OK, viewModel.orgCutSubtree(lines[4])) // Gamma
        advanceUntilIdle()

        // New source = alphaBlock + epsilonBlock. Only the old matches and the
        // navigation target (the new Epsilon headline) are visible.
        val epsilonStart = alphaBlock.length
        assertEquals(
            listOf(
                SourceRange(0, 8),
                SourceRange(19, 27),
                SourceRange(epsilonStart, epsilonStart + "* Epsilon\n".length),
            ),
            viewModel.projectionVisibleRanges(),
        )
        assertEquals(alphaBlock + epsilonBlock, viewModel.text())
        assertEquals(0, save.saves)
        assertTrue(viewModel.undo())
        assertEquals(text, viewModel.text())
    }

    @Test
    fun cutOfAMatchedParentDropsItsOldSparseIndices() = runTest {
        val (viewModel, _, _) = loaded()
        viewModel.orgMatchSparseTree("Beta")
        advanceUntilIdle()

        assertEquals(OrgSubtreeResult.OK, viewModel.orgCutSubtree(lines[0]))
        advanceUntilIdle()

        assertEquals(gammaBlock + epsilonBlock, viewModel.text())
        // Alpha/Beta were removed; only the navigation target Gamma is visible.
        assertEquals(listOf(SourceRange(0, 8)), viewModel.projectionVisibleRanges())
        assertTrue(viewModel.undo())
        assertEquals(text, viewModel.text())
    }

    @Test
    fun cutDropsAPreviousTargetedRevealOfTheRemovedSubtree() = runTest {
        val (viewModel, _, _) = loaded()
        viewModel.orgMatchSparseTree("Beta")
        advanceUntilIdle()
        viewModel.jumpToLine(5) // Gamma + body gamma become revealed
        advanceUntilIdle()

        assertEquals(OrgSubtreeResult.OK, viewModel.orgCutSubtree(lines[4]))
        advanceUntilIdle()

        assertEquals(
            listOf(SourceRange(0, 8), SourceRange(19, 27), SourceRange(37, 47)),
            viewModel.projectionVisibleRanges(),
        )
        assertEquals(alphaBlock + epsilonBlock, viewModel.text())
    }

    // --- copy ----------------------------------------------------------------

    @Test
    fun copyPutsTheCanonicalSubtreeOnTheKillRingAndChangesNothing() = runTest {
        val (viewModel, save, ring) = loaded()
        viewModel.orgCycle(lines[0]) // Alpha folded: its body and Beta are hidden
        advanceUntilIdle()

        assertEquals(OrgSubtreeResult.OK, viewModel.orgCopySubtree(lines[0]))

        // Every hidden byte, the «…» decoration never.
        assertEquals(alphaBlock, ring.head())
        assertEquals(text, viewModel.text())
        assertFalse(viewModel.isDirty)
        assertFalse(viewModel.historyState.value.canUndo)
        assertEquals(0, save.saves)
        // The fold survives the copy.
        advanceUntilIdle()
        assertTrue(viewModel.foldedHeadlineLineEnds().isNotEmpty())
    }

    @Test
    fun copyOnAStaleParseIsRefusedAndDoesNotPublish() = runTest {
        val io = HeldDispatcher()
        val (viewModel, _, ring) = loaded(ioDispatcher = io)
        assertTrue(viewModel.mxInsertText(lines[9], "!"))
        var result: OrgSubtreeResult? = null
        val command = launch { result = viewModel.orgCopySubtree(lines[1]) }
        runCurrent() // copy waits for the parse of that buffer

        assertTrue(viewModel.mxInsertText(lines[9], "?"))
        io.release()
        advanceUntilIdle()
        command.join()

        assertEquals(OrgSubtreeResult.STALE_PARSE, result)
        assertNull(ring.head())
        assertEquals(text.replaceRange(lines[9], lines[9], "?!"), viewModel.text())
    }

    // --- move ----------------------------------------------------------------

    @Test
    fun moveDownSwapsWithTheNextSibling_oneUndo_pointFollowsTheHeadline() = runTest {
        val (viewModel, save, _) = loaded()

        assertEquals(OrgSubtreeResult.OK, viewModel.orgMoveSubtree(lines[5], up = false))

        assertEquals(alphaBlock + epsilonBlock + gammaBlock, viewModel.text())
        assertTrue(viewModel.isDirty)
        assertEquals(0, save.saves)
        // The moved headline now starts where Epsilon's block ends.
        assertEquals(alphaBlock.length + epsilonBlock.length, viewModel.selectionRequest.value?.start)
        assertTrue(viewModel.undo())
        assertEquals(text, viewModel.text())
    }

    @Test
    fun moveUpSwapsWithThePreviousSibling() = runTest {
        val (viewModel, _, _) = loaded()

        // Gamma and Alpha are both roots: Gamma takes Alpha's place.
        assertEquals(OrgSubtreeResult.OK, viewModel.orgMoveSubtree(lines[4], up = true))

        assertEquals(gammaBlock + alphaBlock + epsilonBlock, viewModel.text())
        assertEquals(0, viewModel.selectionRequest.value?.start)
    }

    @Test
    fun moveRevealsTheMovedTarget_andOnlyIt() = runTest {
        val (viewModel, _, _) = loaded()
        viewModel.orgGlobalCycle() // Alpha, Gamma and Epsilon folded
        advanceUntilIdle()
        assertTrue(viewModel.foldedHeadlineLineEnds().isNotEmpty())

        assertEquals(OrgSubtreeResult.OK, viewModel.orgMoveSubtree(lines[4], up = false))

        // ADR-0027 §5: after a move the target is revealed — Gamma and the
        // sibling it passed; Alpha and its nested Beta, untouched by the edit, stay folded.
        assertEquals(listOf(7, 26), viewModel.foldedHeadlineLineEnds())
        assertEquals(
            listOf(SourceRange(0, 8), SourceRange(37, alphaBlock.length + epsilonBlock.length + gammaBlock.length)),
            viewModel.projectionVisibleRanges(),
        )
        assertEquals(alphaBlock + epsilonBlock + gammaBlock, viewModel.text())
        advanceUntilIdle()
        assertEquals(listOf(7, 26), viewModel.foldedHeadlineLineEnds())
    }

    @Test
    fun moveInsideSparseRevealsOnlyTheMovedHeadlineNotTheUnionOfBothSubtrees() = runTest {
        val (viewModel, save, _) = loaded()
        viewModel.orgMatchSparseTree("Beta")
        advanceUntilIdle()

        assertEquals(OrgSubtreeResult.OK, viewModel.orgMoveSubtree(lines[4], up = false))
        advanceUntilIdle()

        val movedStart = (alphaBlock + epsilonBlock).length
        assertEquals(
            listOf(
                SourceRange(0, 8),
                SourceRange(19, 27),
                SourceRange(movedStart, movedStart + "* Gamma\n".length),
            ),
            viewModel.projectionVisibleRanges(),
        )
        assertEquals(alphaBlock + epsilonBlock + gammaBlock, viewModel.text())
        assertEquals(0, save.saves)
        assertTrue(viewModel.undo())
        assertEquals(text, viewModel.text())
    }

    @Test
    fun moveOfAMatchedParentMovesSparseLinesWithTheirContent() = runTest {
        val (viewModel, _, _) = loaded()
        viewModel.orgMatchSparseTree("Beta")
        advanceUntilIdle()

        assertEquals(OrgSubtreeResult.OK, viewModel.orgMoveSubtree(lines[0], up = false))
        advanceUntilIdle()

        assertEquals(gammaBlock + alphaBlock + epsilonBlock, viewModel.text())
        val alphaStart = gammaBlock.length
        val betaStart = alphaStart + lines[2]
        assertEquals(
            listOf(SourceRange(alphaStart, alphaStart + 8), SourceRange(betaStart, betaStart + 8)),
            viewModel.projectionVisibleRanges(),
        )
    }

    @Test
    fun moveLastSiblingUpWithoutFinalNewlineKeepsTwoHeadlinesAndNoFinalNewline() = runTest {
        val (viewModel, save, _) = loaded("* A\n* B")

        assertEquals(OrgSubtreeResult.OK, viewModel.orgMoveSubtree(point = 4, up = true))
        advanceUntilIdle()

        assertEquals("* B\n* A", viewModel.text())
        assertTrue(viewModel.undo())
        assertEquals("* A\n* B", viewModel.text())
        assertEquals(0, save.saves)
    }

    @Test
    fun moveLastSiblingUpPreservesCrlfAndTheMissingFinalNewline() = runTest {
        val original = "* A\r\n* B"
        val (viewModel, _, _) = loaded(original)

        assertEquals(OrgSubtreeResult.OK, viewModel.orgMoveSubtree(point = 4, up = true))
        advanceUntilIdle()

        assertArrayEquals("* B\r\n* A".toByteArray(), viewModel.buffer().toBytes())
        assertTrue(viewModel.undo())
        assertArrayEquals(original.toByteArray(), viewModel.buffer().toBytes())
    }

    @Test
    fun moveWithoutASiblingChangesNothing() = runTest {
        val (viewModel, _, _) = loaded()

        assertEquals(OrgSubtreeResult.NO_SIBLING, viewModel.orgMoveSubtree(lines[1], up = true))
        assertEquals(OrgSubtreeResult.NO_SIBLING, viewModel.orgMoveSubtree(lines[8], up = false))
        // A leaf has no sibling to swap with inside its parent.
        assertEquals(OrgSubtreeResult.NO_SIBLING, viewModel.orgMoveSubtree(lines[2], up = false))

        assertEquals(text, viewModel.text())
        assertFalse(viewModel.isDirty)
        val (plain, _, _) = loaded("plain text\nno headline here\n")
        assertEquals(OrgSubtreeResult.NO_HEADLINE, plain.orgMoveSubtree(3, up = true))
    }

    @Test
    fun sparseAnswerFromAnOlderBufferIsNotApplied() = runTest {
        val io = HeldDispatcher()
        val (viewModel, _, _) = loaded(ioDispatcher = io)
        assertTrue(viewModel.mxInsertText(0, "one\n")) // B
        viewModel.orgMatchSparseTree("Beta")
        runCurrent() // parse B is held

        assertTrue(viewModel.mxInsertText(0, "two\n")) // C; sparse was not yet active
        io.release()
        runCurrent()

        val current = "two\none\n" + text
        assertEquals(current, viewModel.text())
        // The stale command is rejected: no line indices of B become a mask for C.
        assertEquals(listOf(SourceRange(0, current.length)), viewModel.projectionVisibleRanges())
    }

    @Test
    fun occurParseFromAnOlderBufferPublishesNeitherPointNorReveal() = runTest {
        val io = HeldDispatcher()
        val (viewModel, _, _) = loaded(ioDispatcher = io)
        viewModel.orgMatchSparseTree("Beta")
        io.release()
        advanceUntilIdle()
        assertTrue(viewModel.mxInsertText(lines[9], "!")) // B
        viewModel.jumpToLine(5)
        runCurrent() // held parse of B

        assertTrue(viewModel.mxInsertText(lines[9], "?")) // C before B completed
        // Isolate the occur publication from the selection produced by typing.
        val selectionAfterEdits = viewModel.selectionRequest.value
        val foldingAfterEdits = viewModel.foldingVersion.value
        io.release()
        runCurrent() // deliberately before the 300 ms refresh

        assertEquals(selectionAfterEdits, viewModel.selectionRequest.value)
        assertEquals(foldingAfterEdits, viewModel.foldingVersion.value)
        assertEquals(text.replaceRange(lines[9], lines[9], "?!"), viewModel.text())
    }

    @Test
    fun cycleGlobalAndHideAllDiscardAHeldParseWhenTheBufferMoves() = runTest {
        for (operation in listOf("cycle", "global", "hide")) {
            val io = HeldDispatcher()
            val (viewModel, _, _) = loaded(ioDispatcher = io)
            assertTrue(viewModel.mxInsertText(lines[9], "!")) // B
            when (operation) {
                "cycle" -> viewModel.orgCycle(lines[0])
                "global" -> viewModel.orgGlobalCycle()
                else -> viewModel.orgHideSubAll()
            }
            runCurrent()
            assertTrue(viewModel.mxInsertText(lines[9], "?")) // C
            val selection = viewModel.selectionRequest.value
            val version = viewModel.foldingVersion.value
            io.release()
            runCurrent()

            assertEquals(operation, selection, viewModel.selectionRequest.value)
            assertEquals(operation, version, viewModel.foldingVersion.value)
            assertEquals(operation, text.replaceRange(lines[9], lines[9], "?!"), viewModel.text())
        }
    }

    @Test
    fun debouncedAnchorRefreshDoesNotApplyAHeldOlderParse() = runTest {
        val io = HeldDispatcher()
        val (viewModel, _, _) = loaded(ioDispatcher = io)
        viewModel.orgCycle(lines[0])
        runCurrent()
        io.release()
        advanceUntilIdle()
        assertTrue(viewModel.foldedHeadlineLineEnds().isNotEmpty())

        assertTrue(viewModel.mxInsertText(lines[9], "!")) // B; refresh is due
        advanceTimeBy(300)
        runCurrent() // parse B is held
        assertTrue(viewModel.mxInsertText(lines[9], "?")) // C cancels/replaces it
        val selection = viewModel.selectionRequest.value
        val version = viewModel.foldingVersion.value
        io.release()
        runCurrent()

        assertEquals(selection, viewModel.selectionRequest.value)
        assertEquals(version, viewModel.foldingVersion.value)
    }

    @Test
    fun initialFoldingDoesNotApplyAHeldParseAfterTheBufferMoves() = runTest {
        val io = HeldDispatcher()
        val startup = "#+STARTUP: overview\n" + text
        val viewModel = EditorViewModel(
            relativePath = "structural.org",
            repository = FakeRepository(startup),
            saveRepository = FakeSaveRepository(),
            ioDispatcher = io,
        )
        viewModel.load()
        runCurrent()
        // Stop immediately after Loaded, with the initial Org parse still held.
        var steps = 0
        while (steps++ < 10) {
            if (viewModel.state.value is EditorState.Loaded && io.pending > 0) break
            io.releaseOne()
            runCurrent()
        }
        assertTrue(viewModel.state.value is EditorState.Loaded)
        assertTrue(io.pending > 0)
        assertTrue(viewModel.mxInsertText(0, "new\n"))
        val version = viewModel.foldingVersion.value

        io.release()
        runCurrent()

        assertEquals(version, viewModel.foldingVersion.value)
        assertEquals("new\n" + startup, viewModel.text())
    }

    @Test
    fun localLinkResolutionFromAnOlderBufferIsRejected() = runTest {
        val io = HeldDispatcher()
        val source = "* Alpha\nbody\n[[*Alpha]]\n"
        val (viewModel, _, _) = loaded(source, ioDispatcher = io)
        assertTrue(viewModel.mxInsertText(source.length, "!")) // B
        var result: OrgOpenTarget? = null
        val command = launch {
            result = viewModel.resolveOpenAtPoint(source.indexOf("[[") + 2)
        }
        runCurrent()
        assertTrue(viewModel.mxInsertText(source.length, "?")) // C
        io.release()
        advanceUntilIdle()
        command.join()

        assertEquals(OrgOpenTarget.HeadingNotFound, result)
        assertTrue(viewModel.isDirty)
    }

    @Test
    fun ordinaryDeleteAfterRevealDropsRemovedSparseLinesAndKeepsOnlyTheCaretTarget() = runTest {
        val (viewModel, _, _) = loaded()
        viewModel.orgMatchSparseTree("Beta")
        advanceUntilIdle()
        val selection = ProjectionSelection(lines[0], lines[4]) // Alpha+Beta, not Gamma

        viewModel.projectionReveal(viewModel.projectionVisibleRanges(), selection)
        assertTrue(viewModel.onProjectionEdit(EditorBuffer.RangeEdit(lines[0], lines[4], "")))
        runCurrent()

        assertEquals(gammaBlock + epsilonBlock, viewModel.text())
        // The deleted retained/revealed lines cannot transfer to Delta or other
        // survivors. Only NEW line 0 (Gamma under the caret) remains visible.
        assertEquals(listOf(SourceRange(0, 8)), viewModel.projectionVisibleRanges())
        advanceUntilIdle()
        assertEquals(listOf(SourceRange(0, 8)), viewModel.projectionVisibleRanges())
    }

    @Test
    fun newlineInsideAFoldedHeadlineRevealsItImmediately() = runTest {
        val (viewModel, _, _) = loaded("* Alpha\nbody\n* Beta\n")
        viewModel.orgCycle(0)
        advanceUntilIdle()

        assertTrue(viewModel.onProjectionEdit(EditorBuffer.RangeEdit(4, 4, "\n")))
        runCurrent() // before the 300 ms parse

        val current = viewModel.text()
        assertEquals("* Al\npha\nbody\n* Beta\n", current)
        assertEquals(listOf(SourceRange(0, current.length)), viewModel.projectionVisibleRanges())
        advanceUntilIdle()
        assertEquals(listOf(SourceRange(0, current.length)), viewModel.projectionVisibleRanges())
    }

    // --- properties ----------------------------------------------------------

    @Test
    fun setPropertyEditsTheLiveBuffer_oneUndo_dirtyAllowed() = runTest {
        val (viewModel, save, _) = loaded()
        // The buffer is already dirty when the command runs.
        val dirty = text.replaceRange(lines[9], lines[9], "!")
        assertTrue(viewModel.mxInsertText(lines[9], "!"))
        assertEquals(dirty, viewModel.text())

        assertEquals(MxSetPropertyResult.OK, viewModel.mxSetProperty(lines[1], "Effort", "2:00"))

        val expected = "* Alpha\n:PROPERTIES:\n:Effort: 2:00\n:END:\nbody alpha\n" +
            "** Beta\nbody beta\n" + gammaBlock + "* Epsilon\n!body epsilon\n"
        assertEquals(expected, viewModel.text())
        assertTrue(viewModel.isDirty)
        assertEquals(0, save.saves)
        // Two buffer changes so far: two undo steps, the property one on top.
        assertTrue(viewModel.undo())
        assertEquals(dirty, viewModel.text())
    }

    @Test
    fun propertyInsideAFoldDoesNotExposeItsBodyBeforeOrAfterTheParse() = runTest {
        val (viewModel, _, _) = loaded()
        viewModel.orgCycle(lines[0])
        advanceUntilIdle()
        fun visibleText() = viewModel.projectionVisibleRanges().joinToString("") { range ->
            viewModel.buffer().editableTextView().subSequence(range.start, range.endExclusive).toString()
        }
        val before = visibleText()

        assertEquals(MxSetPropertyResult.OK, viewModel.mxSetProperty(lines[0], "Effort", "2:00"))
        runCurrent() // deliberately NOT advancing the 300 ms anchor debounce
        assertEquals(before, visibleText())

        advanceUntilIdle()
        assertEquals(before, visibleText())
    }

    @Test
    fun propertyAboveAFoldedChildMovesTheFoldWithItsOldAnchor() = runTest {
        val (viewModel, _, _) = loaded()
        viewModel.orgCycle(lines[2]) // Beta folded; Alpha stays expanded
        advanceUntilIdle()
        assertEquals(listOf(SourceRange(0, 27), SourceRange(37, 99)), viewModel.projectionVisibleRanges())

        assertEquals(MxSetPropertyResult.OK, viewModel.mxSetProperty(lines[0], "Effort", "2:00"))
        runCurrent()

        val drawer = ":PROPERTIES:\n:Effort: 2:00\n:END:\n"
        val expected = listOf(
            SourceRange(0, lines[3] + drawer.length),
            SourceRange(lines[4] + drawer.length, text.length + drawer.length),
        )
        assertEquals(expected, viewModel.projectionVisibleRanges())
        advanceUntilIdle()
        assertEquals(expected, viewModel.projectionVisibleRanges())
    }

    @Test
    fun propertyAboveASparseMatchShiftsTheOldLineIdentity() = runTest {
        val (viewModel, _, _) = loaded()
        viewModel.orgMatchSparseTree("Beta")
        advanceUntilIdle()

        assertEquals(MxSetPropertyResult.OK, viewModel.mxSetProperty(lines[0], "Effort", "2:00"))
        runCurrent()

        val drawerLength = ":PROPERTIES:\n:Effort: 2:00\n:END:\n".length
        val expected = listOf(SourceRange(0, 8), SourceRange(lines[2] + drawerLength, lines[3] + drawerLength))
        assertEquals(expected, viewModel.projectionVisibleRanges())
        advanceUntilIdle()
        assertEquals(expected, viewModel.projectionVisibleRanges())
    }

    @Test
    fun setPropertyRefusalsLeaveTheBufferUntouched() = runTest {
        val (viewModel, _, _) = loaded()

        assertEquals(MxSetPropertyResult.INVALID_KEY, viewModel.mxSetProperty(lines[1], "a b", "x"))
        assertEquals(MxSetPropertyResult.INVALID_VALUE, viewModel.mxSetProperty(lines[1], "Effort", "x\ny"))
        assertEquals(text, viewModel.text())
        assertFalse(viewModel.isDirty)
        val (plain, _, _) = loaded("plain text\nno headline here\n")
        assertEquals(MxSetPropertyResult.NO_HEADLINE, plain.mxSetProperty(3, "Effort", "x"))
    }
}
