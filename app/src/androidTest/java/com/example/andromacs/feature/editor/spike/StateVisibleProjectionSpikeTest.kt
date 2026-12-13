package com.example.andromacs.feature.editor.spike

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.SystemClock
import android.view.KeyEvent as AndroidKeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.feature.editor.EditorDocumentRepository
import com.example.andromacs.feature.editor.EditorLoadResult
import com.example.andromacs.feature.editor.EditorSaveRepository
import com.example.andromacs.feature.editor.EditorState
import com.example.andromacs.feature.editor.EditorViewModel
import java.io.File
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StateVisibleProjectionSpikeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @After
    fun closeSoftKeyboard() {
        runCatching { androidx.test.espresso.Espresso.closeSoftKeyboard() }
    }

    private lateinit var controller: StateVisibleProjectionSpikeController

    private fun foldedController() = StateVisibleProjectionSpikeController(
        initialSource = "* Head\nSECRET\nbody\n* Tail\n",
        initialRanges = listOf(0 to 7, 14 to 26),
    )

    private fun show(initial: StateVisibleProjectionSpikeController = foldedController()) {
        controller = initial
        composeRule.setContent { StateVisibleProjectionSpikeContent(controller) }
        composeRule.waitForIdle()
    }

    private fun select(selection: TextRange, affinity: SpikeAffinity = SpikeAffinity.START) {
        composeRule.runOnUiThread { controller.selectVisible(selection, affinity) }
        composeRule.waitForIdle()
    }

    private fun inputConnection(): InputConnection {
        val requestedSelection = controller.state.selection
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performClick()
        composeRule.waitForIdle()
        select(requestedSelection)
        val connection = composeRule.runOnUiThread {
            val view = composeRule.activity.currentFocus
                ?: composeRule.activity.window.decorView.findFocus()
            val created = view?.onCreateInputConnection(EditorInfo())
            assertNotNull("No real AndroidComposeView InputConnection; focus=$view", created)
            created!!
        }
        composeRule.runOnUiThread {
            connection.setSelection(requestedSelection.start, requestedSelection.end)
            controller.syncPublicState()
        }
        composeRule.waitForIdle()
        return connection
    }

    private fun assertRejected(before: String) {
        composeRule.waitForIdle()
        assertEquals(controller.traces.toString(), before, controller.source)
        assertEquals(1, controller.rejectCount)
        assertEquals(1, controller.revealCount)
        assertFalse(controller.dirty)
        assertEquals(0, controller.undoCount)
        assertEquals(before, controller.state.text.toString())
    }

    private fun charCenter(offset: Int): Offset =
        (controller.layoutResult ?: error("layout missing")).getBoundingBox(offset).center

    private class CapturingSaveRepository : EditorSaveRepository {
        var lastBytes: ByteArray? = null
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome {
            lastBytes = bytes
            return SaveOutcome.Saved(
                SaveSuccess(relativePath, FileFingerprint.of(bytes), revision = 1L, usedFallback = false),
            )
        }
    }

    private fun saveThroughExistingViewModel(initialSource: String, editedSource: String): ByteArray {
        val save = CapturingSaveRepository()
        val viewModel = EditorViewModel(
            relativePath = "state-spike-save.org",
            repository = object : EditorDocumentRepository {
                override suspend fun load(relativePath: String): EditorLoadResult =
                    EditorLoadResult.Loaded(EditorBuffer.fromText(initialSource))
            },
            saveRepository = save,
        )
        viewModel.load()
        composeRule.waitUntil(10_000) { viewModel.state.value is EditorState.Loaded }
        viewModel.onTextChanged(
            if (initialSource.startsWith("\uFEFF")) editedSource.removePrefix("\uFEFF") else editedSource,
        )
        viewModel.save()
        composeRule.waitUntil(10_000) { save.lastBytes != null }
        return save.lastBytes!!
    }

    @Test
    fun stateReplaceAcrossFoldJoint_revealsAndRejectsWithoutSourceMutation() {
        show()
        val before = controller.source
        select(TextRange(6, 12))
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTextInput("X")
        assertRejected(before)
    }

    @Test
    fun stateBackspaceAtFoldJoint_revealsAndRejectsBeforeHiddenMutation() {
        show()
        val before = controller.source
        select(TextRange(7))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            connection.deleteSurroundingText(1, 0)
            controller.syncPublicState()
        }
        assertRejected(before)
    }

    @Test
    fun stateDeleteAtFoldJoint_revealsAndRejectsBeforeHiddenMutation() {
        show()
        val before = controller.source
        select(TextRange(7))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            connection.deleteSurroundingText(0, 1)
            controller.syncPublicState()
        }
        assertRejected(before)
    }

    @Test
    fun stateInsertAtFoldJoint_usesExplicitStartAffinity() {
        show()
        select(TextRange(7), SpikeAffinity.START)
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTextInput("X")
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nXbody\n* Tail\n", controller.source)
        assertEquals("X", controller.projection.runs[1].let {
            controller.source.substring(it.sourceStart, it.sourceStart + 1)
        })
    }

    @Test
    fun stateInsertAtFoldJoint_endAffinityInsertsBeforeHiddenRun() {
        show()
        select(TextRange(7), SpikeAffinity.END)
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTextInput("X")
        composeRule.waitForIdle()
        assertEquals("* Head\nXSECRET\nbody\n* Tail\n", controller.source)
        assertEquals("* Head\nXbody\n* Tail\n", controller.state.text.toString())
        assertTrue(controller.source.contains("SECRET"))
    }

    @Test
    fun stateReplacementTouchingFoldJointStart_isRejected() {
        show()
        val before = controller.source
        select(TextRange(7, 8))
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTextInput("X")
        assertRejected(before)
    }

    @Test
    fun stateReplacementTouchingFoldJointEnd_isRejected() {
        show()
        val before = controller.source
        select(TextRange(6, 7))
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTextInput("X")
        assertRejected(before)
    }

    @Test
    fun stateSecondEditAfterReveal_changesOnlyTheNowVisibleRun() {
        show()
        select(TextRange(6, 12))
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTextInput("X")
        assertRejected(controller.source)
        select(TextRange(15))
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTextInput("Z")
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbZody\n* Tail\n", controller.source)
        assertEquals(1, controller.undoCount)
    }

    @Test
    fun stateCollapsedForwardBackwardSelectionAndUnicode_stayInsideSourceRun() {
        show()
        select(TextRange(8))
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTextInput("😀e\u0301א")
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nb😀e\u0301אody\n* Tail\n", controller.source)
        assertEquals(1, controller.undoCount)

        select(TextRange(13, 10))
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTextInput("R")
        composeRule.waitForIdle()
        assertTrue(controller.source.contains("b😀Rody"))
        assertTrue(controller.source.contains("SECRET"))
        assertEquals(2, controller.undoCount)
    }

    @Test
    fun stateSemanticsExposeOnlyProjection_andLayoutUsesVisibleOffsets() {
        show()
        val node = composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).fetchSemanticsNode()
        assertEquals(controller.visibleText, node.config[SemanticsProperties.EditableText].text)
        assertEquals(controller.visibleText, node.config[SemanticsProperties.InputText].text)
        assertEquals(
            controller.visibleText,
            node.config[SemanticsProperties.FillableData].textValue?.toString(),
        )
        assertFalse(node.config[SemanticsProperties.EditableText].text.contains("SECRET"))
        assertEquals(controller.visibleText, controller.layoutResult?.layoutInput?.text?.text)
        assertEquals("body", controller.layoutResult?.layoutInput?.text?.text?.substring(7, 11))
    }

    @Test
    fun stateSemanticsSetSelection_forwardAndBackwardMapWithoutTextReissue() {
        show()
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performSemanticsAction(SemanticsActions.SetSelection) {
            it(7, 12, false)
        }
        composeRule.waitForIdle()
        assertEquals(TextRange(14, 19), controller.absoluteSelection)
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performSemanticsAction(SemanticsActions.SetSelection) {
            it(12, 7, false)
        }
        composeRule.waitForIdle()
        assertEquals(TextRange(19, 14), controller.absoluteSelection)
        assertEquals(0, controller.editCount)
        assertEquals(0, controller.contentReissueCount)
        assertFalse(controller.dirty)
    }

    @Test
    fun stateVisibleSelectionEndingAtJoint_hasCanonicalRangeWithoutHiddenExpansion() {
        controller = foldedController()
        controller.selectVisible(TextRange(0, 7), SpikeAffinity.START)
        assertEquals(TextRange(0, 7), controller.absoluteSelection)
        assertEquals(
            controller.state.text.substring(0, 7),
            controller.source.substring(controller.absoluteSelection.min, controller.absoluteSelection.max),
        )
        controller.selectVisible(TextRange(7, 0), SpikeAffinity.END)
        assertEquals(TextRange(7, 0), controller.absoluteSelection)
        assertEquals(
            controller.state.text.substring(0, 7),
            controller.source.substring(controller.absoluteSelection.min, controller.absoluteSelection.max),
        )
    }

    @Test
    fun stateDeleteInCodePointsAtFoldJoint_revealsAndRejects() {
        val source = "* Head\nSECRET\n😀body\n"
        val secondRun = source.indexOf("😀")
        show(StateVisibleProjectionSpikeController(source, listOf(0 to 7, secondRun to source.length)))
        select(TextRange(7))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            connection.deleteSurroundingTextInCodePoints(0, 1)
            controller.syncPublicState()
        }
        assertRejected(source)
    }

    @Test
    fun stateDeleteInCodePointsAfterEmoji_removesWholeEmojiOnly() {
        val source = "* Head\nSECRET\n😀body\n"
        val secondRun = source.indexOf("😀")
        show(StateVisibleProjectionSpikeController(source, listOf(0 to 7, secondRun to source.length)))
        select(TextRange(9))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            connection.deleteSurroundingTextInCodePoints(1, 0)
            controller.syncPublicState()
        }
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbody\n", controller.source)
        assertFalse(controller.source.contains("😀"))
        assertTrue(controller.source.contains("SECRET"))
    }

    @Test
    fun stateSemanticsSetTextAcrossFoldJoint_isRejectedThenWorksAfterReveal() {
        show()
        val before = controller.source
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString("replacement"))
        }
        assertRejected(before)
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString("replacement"))
        }
        composeRule.waitForIdle()
        assertEquals("replacement", controller.source)
        assertEquals(1, controller.undoCount)
    }

    @Test
    fun stateRealInputConnection_compositionDefersSourceAndVisibilityUntilCommit() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            assertFalse(connection.getTextBeforeCursor(100, 0)?.toString()?.contains("SECRET") == true)
            assertFalse(connection.getTextAfterCursor(100, 0)?.toString()?.contains("SECRET") == true)
            assertTrue(connection.setComposingText("e", 1))
            controller.syncPublicState()
        }
        assertEquals("* Head\nSECRET\nbody\n* Tail\n", controller.source)
        assertNotNull(controller.state.composition)
        composeRule.runOnUiThread {
            controller.requestVisibility(listOf(0 to 7))
            assertNotNull(controller.pendingVisibility)
            assertTrue(connection.setComposingText("e\u0301", 1))
            controller.syncPublicState()
        }
        assertEquals(0, controller.undoCount)
        composeRule.runOnUiThread {
            assertTrue(connection.commitText("é", 1))
            controller.syncPublicState()
        }
        composeRule.waitForIdle()
        assertEquals(controller.traces.toString(), "* Head\nSECRET\nbéody\n* Tail\n", controller.source)
        assertNull(controller.state.composition)
        assertNull(controller.pendingVisibility)
        assertEquals("* Head\n", controller.state.text.toString())
        assertEquals(1, controller.undoCount)
    }

    @Test
    fun stateCompositionCancel_restoresBaseAndAppliesDeferredVisibilityWithoutEdit() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            connection.setComposingText("draft", 1)
            controller.syncPublicState()
            assertNotNull(controller.state.composition)
            controller.requestVisibility(listOf(0 to 7))
            connection.closeConnection()
            controller.cancelComposition()
        }
        composeRule.waitForIdle()
        assertEquals(controller.traces.toString(), "* Head\nSECRET\nbody\n* Tail\n", controller.source)
        assertEquals("* Head\n", controller.state.text.toString())
        assertNull(controller.state.composition)
        assertEquals(0, controller.editCount)
        assertFalse(controller.dirty)
    }

    @Test
    fun stateLateCandidateAfterCancel_isRejectedWithoutSourceMutation() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        lateinit var late: StateSpikeCandidate
        composeRule.runOnUiThread {
            connection.setComposingText("draft", 1)
            controller.syncPublicState()
            late = controller.precomputeCandidate("X")
            connection.closeConnection()
            controller.cancelComposition()
        }
        val before = controller.source
        composeRule.runOnUiThread {
            assertEquals(StateSpikeDecision.RejectStale, controller.deliverPrecomputed(late))
        }
        assertEquals(before, controller.source)
        assertEquals(0, controller.undoCount)
        assertEquals(1, controller.staleCount)
        assertNull(controller.state.composition)
    }

    @Test
    fun stateSetComposingRegion_noNetFinishDefersVisibilityWithoutDirtyOrUndo() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            assertTrue(connection.setComposingRegion(7, 11))
            controller.syncPublicState()
            assertNotNull(controller.state.composition)
            controller.requestVisibility(listOf(0 to 7))
            assertNotNull(controller.pendingVisibility)
            connection.finishComposingText()
            controller.syncPublicState()
        }
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbody\n* Tail\n", controller.source)
        assertEquals("* Head\n", controller.state.text.toString())
        assertNull(controller.state.composition)
        assertEquals(0, controller.undoCount)
        assertFalse(controller.dirty)
    }

    @Test
    fun stateSameFrameCommitsAndSelection_afterAcceptedEdits_areBothAccepted() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            assertTrue(connection.commitText("A", 1))
            assertTrue(connection.commitText("B", 1))
            assertTrue(connection.setSelection(8, 8))
            controller.syncPublicState()
        }
        composeRule.waitForIdle()
        assertEquals(controller.traces.toString(), "* Head\nSECRET\nbABody\n* Tail\n", controller.source)
        assertEquals(TextRange(8), controller.state.selection)
        assertEquals(TextRange(15), controller.absoluteSelection)
        assertEquals(2, controller.undoCount)
        assertEquals(0, controller.staleCount)
    }

    @Test
    fun statePrecomputedCandidate_afterNoNetFinish_isRejected() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        lateinit var precomputed: StateSpikeCandidate
        composeRule.runOnUiThread {
            assertTrue(connection.setComposingRegion(7, 11))
            controller.syncPublicState()
            precomputed = controller.precomputeCandidate("Z")
            assertTrue(connection.finishComposingText())
            controller.syncPublicState()
            assertEquals(StateSpikeDecision.RejectStale, controller.deliverPrecomputed(precomputed))
        }
        assertEquals("* Head\nSECRET\nbody\n* Tail\n", controller.source)
        assertEquals(1, controller.staleCount)
        assertEquals(0, controller.undoCount)
        assertFalse(controller.dirty)
    }

    @Test
    fun stateBackspaceAtSecondRunStart_afterEndAffinity_doesNotDeleteHiddenSource() {
        show()
        val connection = inputConnection()
        var failure: Throwable? = null
        composeRule.runOnUiThread {
            controller.selectVisible(TextRange(7), SpikeAffinity.END)
            assertTrue(connection.setSelection(8, 8))
            controller.syncPublicState()
            assertTrue(connection.deleteSurroundingText(1, 0))
            failure = runCatching { controller.syncPublicState() }.exceptionOrNull()
        }
        composeRule.waitForIdle()
        assertEquals(controller.traces.toString(), "* Head\nSECRET\nody\n* Tail\n", controller.source)
        assertNull(failure)
        assertEquals(1, controller.undoCount)
        assertTrue(controller.source.contains("SECRET"))
    }

    @Test
    fun stateHardwareBackspace_insideRunPreservesHiddenBytes() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            connection.sendKeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_DEL))
            connection.sendKeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_UP, AndroidKeyEvent.KEYCODE_DEL))
            controller.syncPublicState()
        }
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nody\n* Tail\n", controller.source)
        assertEquals(1, controller.undoCount)
        assertTrue(controller.source.contains("SECRET"))
    }

    @Test
    fun stateHardwareForwardDelete_insideRunPreservesHiddenBytes() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            connection.sendKeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_FORWARD_DEL))
            connection.sendKeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_UP, AndroidKeyEvent.KEYCODE_FORWARD_DEL))
            controller.syncPublicState()
        }
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbdy\n* Tail\n", controller.source)
        assertEquals(1, controller.undoCount)
        assertTrue(controller.source.contains("SECRET"))
    }

    @Test
    fun stateTapLongPressAndDrag_useVisibleCoordinates() {
        show()
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTouchInput { click(charCenter(8)) }
        composeRule.waitForIdle()
        assertEquals(8, controller.state.selection.start)
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTouchInput { longClick(charCenter(8)) }
        composeRule.waitForIdle()
        assertFalse(controller.state.selection.collapsed)
        assertTrue(controller.absoluteSelection.start >= 14)
        assertTrue(controller.absoluteSelection.end <= 19)
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTouchInput {
            down(charCenter(7))
            moveTo(charCenter(10))
            up()
        }
        composeRule.waitForIdle()
        assertFalse(controller.source.contains("…"))
        assertFalse(controller.state.text.contains("SECRET"))
    }

    @Test
    fun stateCopySelection_clipboardContainsOnlyVisibleText() {
        show()
        val clipboard = InstrumentationRegistry.getInstrumentation().targetContext
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        composeRule.runOnUiThread { clipboard.setPrimaryClip(ClipData.newPlainText("spike", "EMPTY")) }
        select(TextRange(6, 12))
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performSemanticsAction(SemanticsActions.CopyText)
        composeRule.waitForIdle()
        val copied = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
        assertEquals("\nbody\n", copied)
        assertFalse(copied!!.contains("SECRET"))
    }

    @Test
    fun stateCutAcrossFoldJoint_rejectsAndPasteAfterRevealUsesVisibleClipboardText() {
        show()
        val clipboard = InstrumentationRegistry.getInstrumentation().targetContext
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        composeRule.runOnUiThread {
            clipboard.setPrimaryClip(ClipData.newPlainText("spike", "CUT-SENTINEL"))
        }
        select(TextRange(6, 12))
        val before = controller.source
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performSemanticsAction(SemanticsActions.CutText)
        assertRejected(before)
        select(TextRange(15))
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performSemanticsAction(SemanticsActions.PasteText)
        composeRule.waitForIdle()
        assertEquals(controller.traces.toString(), "* Head\nSECRET\nb\nbody\nody\n* Tail\n", controller.source)
        assertEquals(1, controller.undoCount)
        assertEquals("\nbody\n", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
    }

    @Test
    fun stateStaleCandidateAfterAcceptedEditAndReveal_cannotWriteHiddenSource() {
        show()
        select(TextRange(8))
        lateinit var stale: StateSpikeCandidate
        composeRule.runOnUiThread { stale = controller.precomputeCandidate("STALE") }
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTextInput("A")
        composeRule.waitForIdle()
        val accepted = controller.source
        composeRule.runOnUiThread {
            controller.revealAllForTest()
            assertEquals(StateSpikeDecision.RejectStale, controller.deliverPrecomputed(stale))
        }
        composeRule.waitForIdle()
        assertEquals(accepted, controller.source)
        assertTrue(controller.source.contains("SECRET"))
        assertEquals(1, controller.staleCount)
        assertEquals(1, controller.undoCount)
    }

    @Test
    fun stateFoldUnfoldWindowShiftAndHiddenReveal_areViewOnly() {
        show()
        val before = controller.source
        composeRule.runOnUiThread {
            controller.requestVisibility(listOf(0 to 7))
            controller.requestVisibility(listOf(14 to 26))
            controller.revealAllForTest()
        }
        composeRule.waitForIdle()
        assertEquals(before, controller.source)
        assertEquals(0, controller.editCount)
        assertEquals(0, controller.undoCount)
        assertFalse(controller.dirty)
        assertTrue(controller.state.text.contains("SECRET"))
    }

    @Test
    fun stateNarrowingBegvEgv_editCannotChangeOutsideText() {
        val source = "outside\n* N\ninside\noutside\n"
        val begin = source.indexOf("* N")
        val end = source.indexOf("outside\n", begin)
        show(StateVisibleProjectionSpikeController(source, listOf(begin to end)))
        select(TextRange(4))
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTextInput("X")
        composeRule.waitForIdle()
        assertEquals("outside\n* N\nXinside\noutside\n", controller.source)
        assertEquals("* N\nXinside\n", controller.state.text.toString())
    }

    @Test
    fun stateNarrowingBegvAndEgv_insertionsUseExplicitAffinityWithoutOutsideMutation() {
        val source = "outside\n* N\ninside\noutside\n"
        val begin = source.indexOf("* N")
        val end = source.indexOf("outside\n", begin)
        show(StateVisibleProjectionSpikeController(source, listOf(begin to end)))
        select(TextRange(0))
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTextInput("X")
        composeRule.waitForIdle()
        assertEquals("outside\nX* N\ninside\noutside\n", controller.source)

        select(TextRange(controller.state.text.length), SpikeAffinity.END)
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTextInput("Y")
        composeRule.waitForIdle()
        assertEquals("outside\nX* N\ninside\nYoutside\n", controller.source)
        assertTrue(controller.source.endsWith("outside\n"))
    }

    @Test
    fun stateTargetedHiddenMatchReveal_doesNotRevealSecondHiddenRange() {
        val source = "* A\nH1\na\n* B\nH2\nb\n"
        controller = StateVisibleProjectionSpikeController(source, listOf(0 to 4, 7 to 13, 16 to 18))
        assertFalse(controller.state.text.contains("H1"))
        assertFalse(controller.state.text.contains("H2"))
        controller.revealRangeForTest(4 to 7)
        assertEquals(source, controller.source)
        assertTrue(controller.state.text.contains("H1"))
        assertFalse(controller.state.text.contains("H2"))
        assertFalse(controller.dirty)
        assertEquals(0, controller.undoCount)
    }

    @Test
    fun stateBomCrlfWithoutFinalNewline_roundTripsExactBytesThroughExistingSave() {
        val source = "\uFEFF* H\r\nSECRET\r\nbody"
        val bodyStart = source.indexOf("body")
        show(StateVisibleProjectionSpikeController(source, listOf(0 to 6, bodyStart to source.length)))
        select(TextRange(6))
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTextInput("X")
        composeRule.waitForIdle()
        val expected = "\uFEFF* H\r\nSECRET\r\nXbody"
        assertEquals(expected, controller.source)
        assertArrayEquals(expected.toByteArray(), saveThroughExistingViewModel(source, controller.source))
    }

    @Test
    fun stateFinalNewline_roundTripsExactBytesThroughExistingSave() {
        val source = "* H\nS\nb\n"
        show(StateVisibleProjectionSpikeController(source, listOf(0 to 4, 6 to 8)))
        select(TextRange(4))
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTextInput("X")
        composeRule.waitForIdle()
        assertEquals("* H\nS\nXb\n", controller.source)
        assertArrayEquals("* H\nS\nXb\n".toByteArray(), saveThroughExistingViewModel(source, controller.source))
    }

    @Test
    fun stateEmptyDocument_acceptsVisibleEdit() {
        show(StateVisibleProjectionSpikeController("", listOf(0 to 0)))
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTextInput("X")
        composeRule.waitForIdle()
        assertEquals("X", controller.source)
        assertEquals(1, controller.undoCount)
    }

    @Test
    fun stateAllHiddenDocument_insertionDoesNotSkipHiddenBytes() {
        show(StateVisibleProjectionSpikeController("SECRET", listOf(0 to 0)))
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTextInput("X")
        composeRule.waitForIdle()
        assertEquals("XSECRET", controller.source)
        assertEquals(1, controller.undoCount)
    }

    @Test
    fun stateSameFrameCompositionCommit_isSingleEditAndAppliesDeferredVisibility() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            assertTrue(connection.setComposingText("e", 1))
            controller.requestVisibility(listOf(0 to 7))
            assertNotNull(controller.pendingVisibility)
            assertTrue(connection.commitText("é", 1))
            controller.syncPublicState()
        }
        composeRule.waitForIdle()
        assertEquals(controller.traces.toString(), "* Head\nSECRET\nbéody\n* Tail\n", controller.source)
        assertEquals(1, controller.editCount)
        assertEquals(1, controller.undoCount)
        assertNull(controller.pendingVisibility)
        assertEquals("* Head\n", controller.state.text.toString())

        composeRule.runOnUiThread {
            val bodyStart = controller.source.indexOf("b", 14)
            val tailStart = controller.source.indexOf("* Tail", bodyStart)
            controller.requestVisibility(listOf(0 to 7, bodyStart to tailStart))
            controller.selectVisible(TextRange(8))
            assertTrue(connection.commitText("Z", 1))
            controller.syncPublicState()
        }
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbZéody\n* Tail\n", controller.source)
        assertEquals(2, controller.undoCount)
    }

    @Test
    fun stateSameFrameDirectEditThenCompositionCommit_preservesBothLogicalEdits() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            assertTrue(connection.commitText("A", 1))
            assertTrue(connection.setComposingText("e", 1))
            assertTrue(connection.commitText("é", 1))
            controller.syncPublicState()
        }
        composeRule.waitForIdle()
        assertEquals(controller.traces.toString(), "* Head\nSECRET\nbAéody\n* Tail\n", controller.source)
        assertEquals(2, controller.editCount)
        assertEquals(2, controller.undoCount)
        assertEquals(0, controller.staleCount)
        assertTrue(controller.source.contains("SECRET"))
    }

    @Test
    fun stateDirectPrefixBeforeObservedComposition_commitKeepsTwoLogicalEdits() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            assertTrue(connection.commitText("A", 1))
            assertTrue(connection.setComposingText("e", 1))
            controller.syncPublicState()
            assertNotNull(controller.state.composition)
            assertTrue(connection.commitText("é", 1))
            controller.syncPublicState()
        }
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbAéody\n* Tail\n", controller.source)
        assertEquals(2, controller.editCount)
        assertEquals(2, controller.undoCount)
        composeRule.runOnUiThread {
            assertTrue(connection.commitText("Z", 1))
            controller.syncPublicState()
        }
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbAéZody\n* Tail\n", controller.source)
        assertEquals(3, controller.undoCount)
    }

    @Test
    fun stateDirectPrefixBeforeObservedComposition_survivesCancel() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            assertTrue(connection.commitText("A", 1))
            assertTrue(connection.setComposingText("draft", 1))
            controller.syncPublicState()
            assertNotNull(controller.state.composition)
            connection.closeConnection()
            controller.cancelComposition()
        }
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbAody\n* Tail\n", controller.source)
        assertEquals("* Head\nbAody\n* Tail\n", controller.state.text.toString())
        assertEquals(1, controller.editCount)
        assertEquals(1, controller.undoCount)
        assertTrue(controller.source.contains("SECRET"))
        val nextConnection = inputConnection()
        composeRule.runOnUiThread {
            assertTrue(nextConnection.commitText("Z", 1))
            controller.syncPublicState()
        }
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbAZody\n* Tail\n", controller.source)
        assertEquals(2, controller.undoCount)
    }

    @Test
    fun stateSameFrameCompositionEmptyCommit_isCancelWithoutDirtyOrUndo() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            assertTrue(connection.setComposingText("draft", 1))
            controller.requestVisibility(listOf(0 to 7))
            assertTrue(connection.commitText("", 1))
            controller.syncPublicState()
        }
        composeRule.waitForIdle()
        assertEquals(controller.traces.toString(), "* Head\nSECRET\nbody\n* Tail\n", controller.source)
        assertEquals(0, controller.editCount)
        assertEquals(0, controller.undoCount)
        assertFalse(controller.dirty)
        assertNull(controller.pendingVisibility)
        assertEquals("* Head\n", controller.state.text.toString())
    }

    @Test
    fun stateProjectionMapping_roundTripsEveryRunBoundaryWithExplicitAffinity() {
        controller = foldedController()
        val projection = controller.projection
        projection.runs.forEach { run ->
            val visibleStart = projection.sourceToVisible(run.sourceStart, SpikeAffinity.START)
            val visibleEnd = projection.sourceToVisible(run.sourceEndExclusive, SpikeAffinity.END)
            assertNotNull("start ${run.sourceStart}", visibleStart)
            assertNotNull("end ${run.sourceEndExclusive}", visibleEnd)
            assertEquals(
                run.sourceStart,
                projection.visibleToSource(visibleStart!!, SpikeAffinity.START),
            )
            assertEquals(
                run.sourceEndExclusive,
                projection.visibleToSource(visibleEnd!!, SpikeAffinity.END),
            )
        }
        assertEquals(7, projection.sourceToVisible(7, SpikeAffinity.END))
        assertEquals(7, projection.visibleToSource(7, SpikeAffinity.END))
        assertEquals(14, projection.visibleToSource(7, SpikeAffinity.START))
        assertEquals(7, projection.sourceToVisible(14, SpikeAffinity.START))
        val eof = controller.source.length
        assertEquals(projection.visibleText.length, projection.sourceToVisible(eof, SpikeAffinity.END))
    }

    @Test
    fun stateSameProjectionReissue_preservesSelectionEndingAtNonLastRunEnd() {
        show()
        select(TextRange(0, 7), SpikeAffinity.START)
        composeRule.runOnUiThread { controller.requestVisibility(listOf(0 to 7, 14 to 26)) }
        composeRule.waitForIdle()
        assertEquals(TextRange(0, 7), controller.absoluteSelection)
        assertEquals(TextRange(0, 7), controller.state.selection)
        assertEquals(0, controller.editCount)
        assertEquals(0, controller.undoCount)

        select(TextRange(7, 0), SpikeAffinity.END)
        composeRule.runOnUiThread { controller.requestVisibility(listOf(0 to 7, 14 to 26)) }
        composeRule.waitForIdle()
        assertEquals(TextRange(7, 0), controller.absoluteSelection)
        assertEquals(TextRange(7, 0), controller.state.selection)
    }

    private fun assertStaleReissuePreservesSelection(selection: TextRange, affinity: SpikeAffinity) {
        show()
        select(selection, affinity)
        val connection = inputConnection()
        val beforeSource = controller.source
        val beforeAbsolute = controller.absoluteSelection
        composeRule.runOnUiThread {
            assertTrue(connection.commitText("A", 1))
            controller.requestVisibility(listOf(0 to 7, 14 to 26))
            controller.syncPublicState()
        }
        composeRule.waitForIdle()
        assertEquals(beforeSource, controller.source)
        assertEquals(0, controller.editCount)
        assertEquals(0, controller.undoCount)
        assertEquals(1, controller.staleCount)
        assertEquals(selection, controller.state.selection)
        assertEquals(beforeAbsolute, controller.absoluteSelection)
        assertEquals(
            controller.state.text.substring(selection.min, selection.max),
            controller.source.substring(beforeAbsolute.min, beforeAbsolute.max),
        )
    }

    @Test
    fun stateStaleReissue_preservesForwardSelectionAtNonLastRunEnd() {
        assertStaleReissuePreservesSelection(TextRange(0, 7), SpikeAffinity.START)
    }

    @Test
    fun stateStaleReissue_preservesReversedSelectionAtNonLastRunEnd() {
        assertStaleReissuePreservesSelection(TextRange(7, 0), SpikeAffinity.END)
    }

    @Test
    fun stateForwardSelectionInsideOneRun_replacesExactVisibleSourceRange() {
        show()
        select(TextRange(8, 11))
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTextInput("R")
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbR\n* Tail\n", controller.source)
        assertEquals("* Head\nbR\n* Tail\n", controller.state.text.toString())
        assertTrue(controller.source.contains("SECRET"))
        assertEquals(1, controller.undoCount)
        assertEquals(0, controller.rejectCount)
    }

    @Test
    fun statePendingCommit_beforeObserverThenProjectionReissue_isRejectedBeforeMutation() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        val before = controller.source
        var failure: Throwable? = null
        composeRule.runOnUiThread {
            assertTrue(connection.commitText("A", 1))
            controller.requestVisibility(listOf(0 to 7, 14 to 26))
            failure = runCatching { controller.syncPublicState() }.exceptionOrNull()
        }
        composeRule.waitForIdle()
        assertEquals("postFailure=$failure", before, controller.source)
        assertNull(failure)
        assertEquals(0, controller.editCount)
        assertEquals(0, controller.undoCount)
        assertFalse(controller.dirty)
        assertEquals(1, controller.staleCount)
        assertEquals("* Head\nbody\n* Tail\n", controller.state.text.toString())
    }

    @Test
    fun stateEditAfterVisibilityClamp_revealsAndRejectsInsteadOfRedirectingCaret() {
        show()
        select(TextRange(8))
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTextInput("A")
        composeRule.waitForIdle()
        val accepted = controller.source
        composeRule.runOnUiThread { controller.requestVisibility(listOf(0 to 7)) }
        composeRule.waitForIdle()
        assertEquals("* Head\n", controller.state.text.toString())
        assertEquals(TextRange(7), controller.state.selection)
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTextInput("B")
        composeRule.waitForIdle()
        assertEquals(accepted, controller.source)
        assertEquals(1, controller.undoCount)
        assertEquals(1, controller.rejectCount)
        assertEquals(1, controller.revealCount)
        assertEquals(accepted, controller.state.text.toString())
        assertFalse(controller.source.contains("AB"))
    }

    @Test
    fun stateLarge400kFixture_giantFoldedSubtree_hasSmallFieldAndExactSave() {
        val text = File("/data/local/tmp/andromacs-t385-large-400k.org").readText()
        val headingEnd = text.indexOf('\n') + 1
        assertTrue(headingEnd > 0)
        assertTrue(text.toByteArray().size >= 399 * 1024)
        show(StateVisibleProjectionSpikeController(text, listOf(0 to headingEnd)))
        assertEquals(headingEnd, controller.state.text.length)
        select(TextRange((headingEnd - 1).coerceAtLeast(0)))
        val samples = mutableListOf<Long>()
        repeat(5) {
            val start = SystemClock.elapsedRealtime()
            composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTextInput("X")
            composeRule.waitForIdle()
            samples += SystemClock.elapsedRealtime() - start
        }
        assertTrue("State 400k warmed samples=$samples", samples.drop(1).max() <= 300)
        val serialized = saveThroughExistingViewModel(text, controller.source)
        assertEquals(text.toByteArray().size + 5, serialized.size)
        assertArrayEquals(controller.source.toByteArray(), serialized)
        assertEquals(5, controller.undoCount)
        val afterEdits = controller.source
        composeRule.runOnUiThread {
            controller.requestVisibility(listOf(0 to headingEnd + 200))
            controller.requestVisibility(listOf(0 to headingEnd + 5))
        }
        composeRule.waitForIdle()
        assertEquals(afterEdits, controller.source)
        assertEquals(5, controller.undoCount)
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performSemanticsAction(SemanticsActions.SetSelection) {
            it(0, 5, false)
        }
        composeRule.waitForIdle()
        val node = composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).fetchSemanticsNode()
        assertEquals(controller.state.text.toString(), node.config[SemanticsProperties.InputText].text)
        println("PROBE T385 State large400k samples=$samples fieldChars=${controller.state.text.length}")
    }

    @Test
    fun stateSyntheticMegabyte_giantFoldedSubtree_noBinderOverflowAndExactSave() {
        val visiblePrefix = (0 until 80).joinToString("") { "* Visible $it\n" }
        val giantHeader = "* Giant\n"
        val text = visiblePrefix + giantHeader + "body line 1234567890\n".repeat(55_000)
        val foldedEnd = visiblePrefix.length + giantHeader.length
        assertTrue(text.toByteArray().size >= 1024 * 1024)
        show(StateVisibleProjectionSpikeController(text, listOf(0 to foldedEnd)))
        select(TextRange(7))
        val start = SystemClock.elapsedRealtime()
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTextInput("😀")
        composeRule.waitForIdle()
        val elapsed = SystemClock.elapsedRealtime() - start
        assertEquals(controller.traces.toString(), foldedEnd + 2, controller.state.text.length)
        val warmSamples = mutableListOf<Long>()
        repeat(5) {
            val warmStart = SystemClock.elapsedRealtime()
            composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTextInput("x")
            composeRule.waitForIdle()
            warmSamples += SystemClock.elapsedRealtime() - warmStart
        }
        assertTrue("State 1M warmed samples=$warmSamples", warmSamples.max() <= 300)
        assertEquals(controller.traces.toString(), foldedEnd + 7, controller.state.text.length)

        val connection = inputConnection()
        composeRule.runOnUiThread {
            connection.setComposingText("w", 1)
            controller.syncPublicState()
            controller.requestVisibility(listOf(0 to foldedEnd + 7))
            assertNotNull(controller.pendingVisibility)
            connection.commitText("w", 1)
            controller.syncPublicState()
        }
        composeRule.waitForIdle()
        assertNull(controller.pendingVisibility)
        assertEquals(7, controller.undoCount)
        assertEquals(foldedEnd + 8, controller.state.text.length)
        androidx.test.espresso.Espresso.closeSoftKeyboard()

        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        var scrolled = false
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performSemanticsAction(
            SemanticsActions.ScrollBy,
        ) { action ->
            scrolled = action(0f, 1000f)
        }
        assertTrue(scrolled)
        composeRule.waitForIdle()
        val node = composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).fetchSemanticsNode()
        assertEquals(controller.state.text.toString(), node.config[SemanticsProperties.InputText].text)
        assertEquals(controller.state.text.toString(), node.config[SemanticsProperties.FillableData].textValue?.toString())
        assertFalse(node.config[SemanticsProperties.InputText].text.contains("body line"))

        val afterEdits = controller.source
        composeRule.runOnUiThread {
            controller.requestVisibility(listOf(0 to foldedEnd + 203))
            controller.requestVisibility(listOf(0 to foldedEnd + 8))
        }
        composeRule.waitForIdle()
        assertEquals(afterEdits, controller.source)
        assertEquals(7, controller.undoCount)
        val saved = saveThroughExistingViewModel(text, afterEdits)
        assertEquals(text.toByteArray().size + 10, saved.size)
        assertArrayEquals(afterEdits.toByteArray(), saved)
        println("PROBE T385 State giant1m coldMs=$elapsed warm=$warmSamples fieldChars=${controller.state.text.length} sourceBytes=${saved.size}")
    }
}
