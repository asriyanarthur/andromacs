package com.example.andromacs.feature.editor

import androidx.compose.ui.text.TextRange
import com.example.andromacs.core.editor.EmacsMotion
import com.example.andromacs.core.editor.ProjectionSelection
import com.example.andromacs.core.editor.SourceRange
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.ui.edit.KillRing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * T-388 AC-2: sparse tree is a visibility projection of the one EditorBuffer,
 * and navigation to a hidden target does a targeted reveal — never a source
 * edit, dirty change or undo step.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelSparseTest {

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

    private val text = "* Alpha\nbody\n** Beta\nbody beta\n** Gamma\nbody gamma\n* Delta\nbody delta\n"

    private class FakeRepository(private val text: String) : EditorDocumentRepository {
        override suspend fun load(relativePath: String): EditorLoadResult =
            EditorLoadResult.Loaded(EditorBuffer.fromText(text))

        override suspend fun revision(relativePath: String): Long? = 7L
    }

    private class FakeSaveRepository : EditorSaveRepository {
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome =
            SaveOutcome.Saved(SaveSuccess(relativePath, FileFingerprint.of(bytes), 8L, false))
    }

    private fun TestScope.loaded(source: String = text, killRing: KillRing = KillRing()): EditorViewModel {
        val viewModel = EditorViewModel(
            relativePath = "sparse.org",
            repository = FakeRepository(source),
            saveRepository = FakeSaveRepository(),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            killRing = killRing,
        )
        viewModel.load()
        advanceUntilIdle()
        return viewModel
    }

    @Test
    fun sparseTreeChangesOnlyTheVisibleProjection() = runTest {
        val viewModel = loaded()
        val sourceBefore = viewModel.buffer().editableText()
        val dirtyBefore = viewModel.isDirty

        viewModel.orgMatchSparseTree("Beta")
        advanceUntilIdle()

        assertEquals(
            listOf(SourceRange(0, 8), SourceRange(13, 21)),
            viewModel.projectionVisibleRanges(),
        )
        assertEquals(sourceBefore, viewModel.buffer().editableText())
        assertEquals(dirtyBefore, viewModel.isDirty)
    }

    @Test
    fun jumpToHiddenLineAddsOneTargetedLineAndItsAncestors() = runTest {
        val viewModel = loaded()
        viewModel.orgMatchSparseTree("Beta")
        advanceUntilIdle()

        viewModel.jumpToLine(5)
        advanceUntilIdle()

        assertEquals(
            listOf(
                SourceRange(0, 8),
                SourceRange(13, 21),
                SourceRange(31, 51),
            ),
            viewModel.projectionVisibleRanges(),
        )
        assertFalse(viewModel.isDirty)
    }

    @Test
    fun orgCycleOnSparseMatchRevealsAndFoldsOnlyThatSubtree() = runTest {
        val viewModel = loaded()
        viewModel.orgMatchSparseTree("Beta")
        advanceUntilIdle()
        val sparse = listOf(SourceRange(0, 8), SourceRange(13, 21))

        viewModel.orgCycle(point = 15) // "** Beta"
        advanceUntilIdle()

        assertEquals(listOf(SourceRange(0, 8), SourceRange(13, 31)), viewModel.projectionVisibleRanges())
        assertFalse(viewModel.isDirty)

        viewModel.orgCycle(point = 15)
        advanceUntilIdle()

        assertEquals(sparse, viewModel.projectionVisibleRanges())
        assertEquals(text, viewModel.buffer().editableText())
        assertFalse(viewModel.isDirty)
    }

    @Test
    fun orgCycleAfterPartialTargetedRevealRevealsTheWholeEntryThenFoldsToItsHeadline() = runTest {
        val source = "* Alpha\nbody alpha\n** Beta\nbody beta\n" +
            "* Gamma\nbody gamma one\nbody gamma two\n* Delta\nbody delta\n"
        val viewModel = loaded(source)
        viewModel.orgMatchSparseTree("Beta")
        advanceUntilIdle()
        viewModel.jumpToLine(5) // Gamma + "body gamma one"; its second body line stays hidden.
        advanceUntilIdle()
        assertEquals(
            listOf(SourceRange(0, 8), SourceRange(19, 27), SourceRange(37, 60)),
            viewModel.projectionVisibleRanges(),
        )

        viewModel.orgCycle(point = 39) // "* Gamma"
        advanceUntilIdle()

        assertEquals(
            listOf(SourceRange(0, 8), SourceRange(19, 27), SourceRange(37, 75)),
            viewModel.projectionVisibleRanges(),
        )

        viewModel.orgCycle(point = 39)
        advanceUntilIdle()

        assertEquals(
            listOf(SourceRange(0, 8), SourceRange(19, 27), SourceRange(37, 45)),
            viewModel.projectionVisibleRanges(),
        )
        assertEquals(source, viewModel.buffer().editableText())
        assertFalse(viewModel.isDirty)
    }

    @Test
    fun blankQueryClearsSparseVisibility() = runTest {
        val viewModel = loaded()
        viewModel.orgMatchSparseTree("Beta")
        advanceUntilIdle()

        viewModel.orgMatchSparseTree(" ")
        advanceUntilIdle()

        assertEquals(
            listOf(SourceRange(0, text.length)),
            viewModel.projectionVisibleRanges(),
        )
        assertFalse(viewModel.isDirty)
    }

    @Test
    fun noMatchSparsePublishesOneShotNotice() = runTest {
        val viewModel = loaded()

        viewModel.orgMatchSparseTree("missing")
        advanceUntilIdle()

        assertTrue(viewModel.sparseNotice.value?.noMatches == true)
        assertEquals(1L, viewModel.sparseNotice.value?.token)
    }

    @Test
    fun theFieldShowsTheSparseProjection_theEmptyOneIncluded() = runTest {
        val viewModel = loaded()
        // The caret of a freshly opened whole-file field: the end of the text.
        viewModel.onSelectionChanged(text.length, text.length)
        // The real owner host and the production adapter, as the screen wires them.
        val host = EditorProjectionHost(viewModel)
        val adapter = StateVisibleProjectionAdapter(host, "probe", host.visibleRanges, host.selection)
        adapter.sync()
        assertEquals(text, adapter.text)

        // A match: the next external sync shows exactly the projection.
        viewModel.orgMatchSparseTree("Beta")
        advanceUntilIdle()
        adapter.syncVm()
        assertEquals("* Alpha\n** Beta\n", adapter.text)

        // No match: the command moves the hidden point onto the one visible
        // position and publishes it; the sync shows that and nothing else.
        viewModel.onSelectionChanged(19, 19) // a hidden line again
        viewModel.orgMatchSparseTree("missing")
        advanceUntilIdle()
        assertEquals(listOf(SourceRange(0, 0)), viewModel.projectionVisibleRanges())
        val request = viewModel.selectionRequest.value
        adapter.syncVm(request?.let { ProjectionSelection(it.start, it.end) })
        assertEquals("", adapter.text)
        assertEquals(TextRange(0, 0), adapter.selection)
    }

    @Test
    fun sparseCannotCreateHiddenMcTargetsOrFanOutIntoThem() = runTest {
        val source = "* Alpha\nAlpha\n* Beta\nAlpha\n"
        val viewModel = loaded(source)
        viewModel.orgMatchSparseTree("Alpha")
        advanceUntilIdle()
        assertEquals(listOf(SourceRange(0, 8)), viewModel.projectionVisibleRanges())

        // Only the headline Alpha is visible; both other occurrences are hidden.
        viewModel.setMark(2)
        viewModel.movePointTo(2, 7, "hardware", "test-setup")
        assertTrue(viewModel.mcMarkAll(7))

        assertFalse(viewModel.mcState.value.active)
        assertFalse(viewModel.mcInsert("X"))
        assertEquals(source, viewModel.buffer().editableText().toString())
    }

    @Test
    fun ordinaryYankAcrossSparseGapRevealsAndRejectsBeforeMutation() = runTest {
        val source = "* Same\nbody one\n* Same\nbody two\n"
        val viewModel = loaded(source)
        assertEquals(OrgSubtreeResult.OK, viewModel.orgCopySubtree(0))
        viewModel.orgMatchSparseTree("Same")
        advanceUntilIdle()
        viewModel.setMark(2)
        viewModel.movePointTo(2, 14, "hardware", "test-setup")

        assertNull(viewModel.yank(14))

        assertEquals(source, viewModel.buffer().editableText().toString())
        assertFalse(viewModel.isDirty)
        assertTrue(viewModel.projectionVisibleRanges().any { it.start <= 2 && it.endExclusive >= 14 })
    }

    @Test
    fun collapsedYankInsideSparseGapRevealsAndRejects() = runTest {
        val source = "* Same\nbody one\n* Same\nbody two\n"
        val viewModel = loaded(source, KillRing().apply { push("X") })
        viewModel.orgMatchSparseTree("Same")
        advanceUntilIdle()

        assertNull(viewModel.yank(10))

        assertEquals(source, viewModel.buffer().editableText())
        assertFalse(viewModel.isDirty)
        assertFalse(viewModel.historyState.value.canUndo)
        assertTrue(viewModel.projectionVisibleRanges().any { 10 >= it.start && 10 < it.endExclusive })
    }

    @Test
    fun collapsedProjectionEditInsideSparseGapRevealsAndRejects() = runTest {
        val source = "* Same\nbody one\n* Same\nbody two\n"
        val viewModel = loaded(source)
        viewModel.orgMatchSparseTree("Same")
        advanceUntilIdle()

        assertFalse(viewModel.onProjectionEdit(EditorBuffer.RangeEdit(10, 10, "Y")))

        assertEquals(source, viewModel.buffer().editableText())
        assertFalse(viewModel.isDirty)
        assertFalse(viewModel.historyState.value.canUndo)
        assertTrue(viewModel.projectionVisibleRanges().any { 10 >= it.start && 10 < it.endExclusive })
    }

    @Test
    fun markingDoesNotActivateHiddenMasterAndMark() = runTest {
        val viewModel = loaded("* Same\nbody Same\n* Same\nbody two\n")
        viewModel.orgMatchSparseTree("Same")
        advanceUntilIdle()
        val source = viewModel.buffer().editableText()

        viewModel.setMark(12)
        assertTrue(viewModel.mcMarkAll(16))

        assertFalse(viewModel.mcState.value.active)
        assertNull(viewModel.markState.value.mark)
        assertEquals(source, viewModel.buffer().editableText())
        assertTrue(viewModel.projectionVisibleRanges().any { 16 >= it.start && 16 < it.endExclusive })
    }

    @Test
    fun allMarkingCommandsRejectAHiddenMasterBeforePublishing() = runTest {
        val commands = listOf<(EditorViewModel) -> Unit>(
            { it.mcMarkNext(16) },
            { it.mcMarkPrevious(16) },
            { it.mcMarkNextLines(16) },
            { it.mcMarkPreviousLines(16) },
            { it.mcEditLines(16) },
        )
        for (command in commands) {
            val viewModel = loaded("* Same\nbody Same\n* Same\nbody two\n")
            viewModel.orgMatchSparseTree("Same")
            advanceUntilIdle()
            viewModel.setMark(12)

            command(viewModel)

            assertFalse(viewModel.mcState.value.active)
            assertNull(viewModel.markState.value.mark)
            assertFalse(viewModel.isDirty)
            assertFalse(viewModel.historyState.value.canUndo)
        }
    }

    @Test
    fun sparseMcMotionNeverPublishesHiddenActiveTargets() = runTest {
        val source = "* Same\nbody one\n* Same\nbody two\n"
        val viewModel = loaded(source)
        viewModel.orgMatchSparseTree("Same")
        advanceUntilIdle()

        viewModel.setMark(2)
        viewModel.movePointTo(2, 6, "hardware", "test-setup")
        assertTrue(viewModel.mcMarkAll(6))
        assertTrue(viewModel.mcState.value.active)
        assertTrue(viewModel.mcKeyboardQuit())

        viewModel.mcMove(EmacsMotion.Command.NEXT_LINE, 40, "test")

        val state = viewModel.mcState.value
        val visible = viewModel.projectionVisibleRanges()
        fun isVisible(point: Int) = visible.any { point >= it.start && point < it.endExclusive }
        assertTrue(isVisible(state.masterPoint))
        assertTrue(state.cursors.all { cursor ->
            isVisible(cursor.point) && (cursor.mark?.let(::isVisible) != false)
        })
    }

    @Test
    fun mcMoveRejectsHiddenMasterMark() = runTest {
        val viewModel = mcWithHiddenMasterMark()
        val source = viewModel.buffer().editableText()

        viewModel.mcMove(EmacsMotion.Command.END_OF_LINE, 40, "test")

        assertFalse(viewModel.mcState.value.active)
        assertNull(viewModel.markState.value.mark)
        assertEquals(source, viewModel.buffer().editableText())
    }

    @Test
    fun fanOutRejectsNewHiddenMasterMarkBeforeSourceMutation() = runTest {
        val viewModel = mcWithHiddenMasterMark()
        val source = viewModel.buffer().editableText()

        viewModel.mcImeEdit(McImeEdit.Fallback(6, 6, "!"))

        assertFalse(viewModel.mcState.value.active)
        assertNull(viewModel.markState.value.mark)
        assertEquals(source, viewModel.buffer().editableText())
        assertFalse(viewModel.isDirty)
        assertFalse(viewModel.historyState.value.canUndo)
    }

    /** A visible MC result with a canonical master mark inside the sparse gap. */
    private fun TestScope.mcWithHiddenMasterMark(): EditorViewModel {
        val viewModel = loaded("* Same\nbody one\n* Same\nbody two\n")
        viewModel.orgMatchSparseTree("Same")
        advanceUntilIdle()
        viewModel.setMark(2)
        viewModel.movePointTo(2, 6, "hardware", "test-setup")
        assertTrue(viewModel.mcMarkAll(6))
        assertTrue(viewModel.mcState.value.active)
        // Public set-mark path: first call deactivates the old mark, the second
        // installs a canonical mark in the hidden body without leaving MC.
        viewModel.setMark(7)
        viewModel.setMark(7)
        assertEquals(7, viewModel.markState.value.mark)
        assertTrue(viewModel.mcState.value.active)
        return viewModel
    }

    @Test
    fun sparseMcInsertAtVisibleLineEndIsNotRejectedAgainstOldRanges() = runTest {
        val source = "* Same\nbody one\n* Same\nbody two\n"
        val viewModel = loaded(source)
        viewModel.orgMatchSparseTree("Same")
        advanceUntilIdle()
        viewModel.setMark(2)
        viewModel.movePointTo(2, 6, "hardware", "test-setup")
        assertTrue(viewModel.mcMarkAll(6))
        assertTrue(viewModel.mcKeyboardQuit())

        assertTrue(viewModel.mcInsert("X"))

        assertEquals("* SameX\nbody one\n* SameX\nbody two\n", viewModel.buffer().editableText().toString())
        assertTrue(viewModel.mcState.value.active)
    }

    @Test
    fun sparseMcDeleteYankAndImeUseTheSameNewCoordinateRemap() = runTest {
        val source = "* Same\nbody one\n* Same\nbody two\n"
        val viewModel = loaded(source, KillRing().apply { push("Y") })
        viewModel.orgMatchSparseTree("Same")
        advanceUntilIdle()
        viewModel.setMark(2)
        viewModel.movePointTo(2, 6, "hardware", "test-setup")
        assertTrue(viewModel.mcMarkAll(6))
        assertTrue(viewModel.mcKeyboardQuit())

        assertTrue(viewModel.mcInsert("X"))
        assertTrue(viewModel.mcDeleteBackward())
        assertEquals(source, viewModel.buffer().editableText().toString())
        assertTrue(viewModel.mcYank() != null)
        assertEquals("* SameY\nbody one\n* SameY\nbody two\n", viewModel.buffer().editableText().toString())
        assertTrue(
            viewModel.projectionFanOut(
                EditorBuffer.RangeEdit(7, 7, "!"),
                ProjectionSelection.point(7),
            ),
        )

        assertEquals("* SameY!\nbody one\n* SameY!\nbody two\n", viewModel.buffer().editableText().toString())
        assertTrue(viewModel.mcState.value.active)
        val visible = viewModel.projectionVisibleRanges()
        assertTrue(viewModel.mcState.value.cursors.all { cursor ->
            visible.any { cursor.point >= it.start && cursor.point < it.endExclusive }
        })
    }

    @Test
    fun paletteInsertStrictlyInsideSparseGapIsRejectedBeforeMutation() = runTest {
        val source = "* Same\nbody one\n* Same\nbody two\n"
        val viewModel = loaded(source)
        viewModel.orgMatchSparseTree("Same")
        advanceUntilIdle()

        // Offset 10 lies strictly inside the hidden "body one", not a joint.
        assertFalse(viewModel.mxInsertText(10, "X"))

        // Reveal+reject BEFORE any source/history/dirty mutation (C-1,
        // ADR-0027 §5; T-398 round 3 M-2).
        assertEquals(source, viewModel.buffer().editableText().toString())
        assertFalse(viewModel.isDirty)
        assertFalse(viewModel.historyState.value.canUndo)

        // The reveal opened the hidden line: the palette retry applies.
        assertTrue(viewModel.mxInsertText(10, "R"))
        assertEquals("* Same\nbodRy one\n* Same\nbody two\n", viewModel.buffer().editableText().toString())
    }

    private fun EditorViewModel.buffer() = (state.value as EditorState.Loaded).buffer
}
