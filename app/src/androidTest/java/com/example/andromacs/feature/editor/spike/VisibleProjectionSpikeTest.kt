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
import androidx.compose.ui.text.input.TextFieldValue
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
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VisibleProjectionSpikeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @After
    fun closeSoftKeyboard() {
        runCatching { androidx.test.espresso.Espresso.closeSoftKeyboard() }
    }

    private lateinit var controller: VisibleProjectionSpikeController

    private fun foldedController() = VisibleProjectionSpikeController(
        initialSource = "* Head\nSECRET\nbody\n* Tail\n",
        initialRanges = listOf(0 to 7, 14 to 26),
    )

    private fun show(initial: VisibleProjectionSpikeController = foldedController()) {
        controller = initial
        composeRule.setContent { VisibleProjectionSpikeContent(controller) }
        composeRule.waitForIdle()
    }

    private fun select(selection: TextRange, affinity: SpikeAffinity = SpikeAffinity.START) {
        composeRule.runOnIdle { controller.selectVisible(selection, affinity) }
    }

    private fun inputConnection(): InputConnection {
        val requestedSelection = controller.field.selection
        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performClick()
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
        }
        composeRule.waitForIdle()
        return connection
    }

    private fun assertRejected(before: String) {
        composeRule.waitForIdle()
        assertEquals(before, controller.source)
        assertEquals(1, controller.rejectCount)
        assertEquals(1, controller.revealCount)
        assertFalse(controller.dirty)
        assertEquals(0, controller.undoCount)
        assertEquals(before, controller.field.text)
    }

    private fun charCenter(offset: Int): Offset {
        val layout = controller.layoutResult ?: error("layout missing")
        return layout.getBoundingBox(offset).center
    }

    private fun directEdit(
        source: String,
        ranges: List<Pair<Int, Int>>,
        selection: TextRange,
        insertion: String,
        affinity: SpikeAffinity = SpikeAffinity.START,
    ): VisibleProjectionSpikeController {
        val c = VisibleProjectionSpikeController(source, ranges)
        c.selectVisible(selection, affinity)
        val replacement = c.field.text.replaceRange(selection.min, selection.max, insertion)
        c.onFieldChange(TextFieldValue(replacement, TextRange(selection.min + insertion.length)))
        return c
    }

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
            relativePath = "spike-save.org",
            repository = object : EditorDocumentRepository {
                override suspend fun load(relativePath: String): EditorLoadResult =
                    EditorLoadResult.Loaded(EditorBuffer.fromText(initialSource))
            },
            saveRepository = save,
        )
        viewModel.load()
        composeRule.waitUntil(10_000) { viewModel.state.value is EditorState.Loaded }
        // EditorBuffer's editableText excludes BOM; save re-adds the original BOM.
        viewModel.onTextChanged(if (initialSource.startsWith("\uFEFF")) editedSource.removePrefix("\uFEFF") else editedSource)
        viewModel.save()
        composeRule.waitUntil(10_000) { save.lastBytes != null }
        return save.lastBytes!!
    }

    @Test
    fun replaceAcrossFoldJoint_revealsAndRejectsWithoutSourceMutation() {
        show()
        val before = controller.source
        select(TextRange(6, 12))
        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performTextInput("X")
        assertRejected(before)
    }

    @Test
    fun backspaceAtFoldJoint_revealsAndRejectsBeforeHiddenMutation() {
        show()
        val before = controller.source
        select(TextRange(7))
        val connection = inputConnection()
        composeRule.runOnUiThread { connection.deleteSurroundingText(1, 0) }
        assertRejected(before)
    }

    @Test
    fun deleteAtFoldJoint_revealsAndRejectsBeforeHiddenMutation() {
        show()
        val before = controller.source
        select(TextRange(7))
        val connection = inputConnection()
        composeRule.runOnUiThread { connection.deleteSurroundingText(0, 1) }
        assertRejected(before)
    }

    @Test
    fun insertAtFoldJoint_usesExplicitAffinityOnBothSides() {
        show()
        select(TextRange(7), SpikeAffinity.START)
        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performTextInput("X")
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nXbody\n* Tail\n", controller.source)
        assertEquals("X", controller.projection.runs[1].let { controller.source.substring(it.sourceStart, it.sourceStart + 1) })
    }

    @Test
    fun insertAtFoldJoint_endAffinityInsertsBeforeHiddenRun() {
        val c = foldedController()
        c.selectVisible(TextRange(7), SpikeAffinity.END)
        val text = c.field.text.replaceRange(7, 7, "X")
        c.onFieldChange(TextFieldValue(text, TextRange(8)))
        assertEquals("* Head\nXSECRET\nbody\n* Tail\n", c.source)
        assertEquals("* Head\nXbody\n* Tail\n", c.field.text)
        assertTrue(c.source.contains("SECRET"))
    }

    @Test
    fun replacementTouchingEitherFoldJointEdge_isRejected() {
        listOf(TextRange(7, 8), TextRange(6, 7)).forEach { selection ->
            val before = "* Head\nSECRET\nbody\n* Tail\n"
            val c = directEdit(before, listOf(0 to 7, 14 to 26), selection, "X")
            assertEquals(before, c.source)
            assertEquals(1, c.rejectCount)
            assertEquals(0, c.undoCount)
            assertFalse(c.dirty)
        }
    }

    @Test
    fun secondEditAfterReveal_changesOnlyTheNowVisibleRun() {
        show()
        select(TextRange(6, 12))
        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performTextInput("X")
        assertRejected(controller.source)
        select(TextRange(15))
        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performTextInput("Z")
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbZody\n* Tail\n", controller.source)
        assertEquals(1, controller.undoCount)
    }

    @Test
    fun collapsedForwardBackwardSelectionAndUnicode_stayInsideSourceRun() {
        show()
        select(TextRange(8))
        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performTextInput("😀e\u0301א")
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nb😀e\u0301אody\n* Tail\n", controller.source)
        assertEquals(1, controller.undoCount)

        select(TextRange(13, 10))
        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performTextInput("R")
        composeRule.waitForIdle()
        assertTrue(controller.source.contains("b😀Rody"))
        assertTrue(controller.source.contains("SECRET"))
        assertEquals(2, controller.undoCount)
    }

    @Test
    fun semanticsExposeOnlyProjection_andLayoutUsesVisibleOffsets() {
        show()
        val node = composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).fetchSemanticsNode()
        assertEquals(controller.projection.visibleText, node.config[SemanticsProperties.EditableText].text)
        assertEquals(controller.projection.visibleText, node.config[SemanticsProperties.InputText].text)
        assertEquals(
            controller.projection.visibleText,
            node.config[SemanticsProperties.FillableData].textValue?.toString(),
        )
        assertFalse(node.config[SemanticsProperties.EditableText].text.contains("SECRET"))
        assertEquals(controller.projection.visibleText, controller.layoutResult?.layoutInput?.text?.text)
        assertEquals("body", controller.layoutResult?.layoutInput?.text?.text?.substring(7, 11))
    }

    @Test
    fun semanticsSetSelection_forwardAndBackwardMapWithoutTextReissue() {
        show()
        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performSemanticsAction(SemanticsActions.SetSelection) {
            it(7, 12, false)
        }
        composeRule.waitForIdle()
        assertEquals(TextRange(14, 19), controller.absoluteSelection)
        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performSemanticsAction(SemanticsActions.SetSelection) {
            it(12, 7, false)
        }
        composeRule.waitForIdle()
        assertEquals(TextRange(19, 14), controller.absoluteSelection)
        assertEquals(0, controller.editCount)
        assertEquals(0, controller.contentReissueCount)
        assertFalse(controller.dirty)
    }

    @Test
    fun visibleSelectionEndingAtJoint_hasCanonicalRangeWithoutHiddenExpansion() {
        val c = foldedController()
        c.selectVisible(TextRange(0, 7), SpikeAffinity.START)
        assertEquals(TextRange(0, 7), c.absoluteSelection)
        assertEquals(
            c.field.text.substring(0, 7),
            c.source.substring(c.absoluteSelection.min, c.absoluteSelection.max),
        )
        c.selectVisible(TextRange(7, 0), SpikeAffinity.END)
        assertEquals(TextRange(7, 0), c.absoluteSelection)
        assertEquals(
            c.field.text.substring(0, 7),
            c.source.substring(c.absoluteSelection.min, c.absoluteSelection.max),
        )
    }

    @Test
    fun deleteInCodePointsAtFoldJoint_revealsAndRejects() {
        val source = "* Head\nSECRET\n😀body\n"
        val secondRun = source.indexOf("😀")
        show(VisibleProjectionSpikeController(source, listOf(0 to 7, secondRun to source.length)))
        select(TextRange(7))
        val connection = inputConnection()
        composeRule.runOnUiThread { connection.deleteSurroundingTextInCodePoints(0, 1) }
        assertRejected(source)
    }

    @Test
    fun deleteInCodePointsAfterEmoji_removesWholeEmojiOnly() {
        val source = "* Head\nSECRET\n😀body\n"
        val secondRun = source.indexOf("😀")
        show(VisibleProjectionSpikeController(source, listOf(0 to 7, secondRun to source.length)))
        select(TextRange(9))
        val connection = inputConnection()
        composeRule.runOnUiThread { connection.deleteSurroundingTextInCodePoints(1, 0) }
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbody\n", controller.source)
        assertFalse(controller.source.contains("😀"))
        assertTrue(controller.source.contains("SECRET"))
    }

    @Test
    fun semanticsSetTextAcrossFoldJoint_isRejectedThenWorksAfterReveal() {
        show()
        val before = controller.source
        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString("replacement"))
        }
        assertRejected(before)
        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString("replacement"))
        }
        composeRule.waitForIdle()
        assertEquals("replacement", controller.source)
        assertEquals(1, controller.undoCount)
    }

    @Test
    fun realInputConnection_seesOnlyVisibleTextAndSupportsCompositionCommit() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            assertFalse(connection.getTextBeforeCursor(100, 0)?.toString()?.contains("SECRET") == true)
            assertFalse(connection.getTextAfterCursor(100, 0)?.toString()?.contains("SECRET") == true)
            assertTrue(connection.setComposingText("e", 1))
            assertEquals("* Head\nSECRET\nbody\n* Tail\n", controller.source)
            assertNotNull(controller.field.composition)
            controller.requestVisibility(listOf(0 to 7))
            assertNotNull(controller.pendingVisibility)
            assertTrue(connection.setComposingText("e\u0301", 1))
            assertTrue(connection.commitText("é", 1))
        }
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbéody\n* Tail\n", controller.source)
        assertNull(controller.field.composition)
        assertNull(controller.pendingVisibility)
        assertEquals("* Head\n", controller.field.text)
        assertEquals(1, controller.undoCount)
    }

    @Test
    fun compositionCancel_restoresBaseAndAppliesDeferredVisibilityWithoutEdit() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            connection.setComposingText("draft", 1)
            assertNotNull(controller.field.composition)
            controller.requestVisibility(listOf(0 to 7))
            connection.closeConnection()
            controller.cancelComposition()
        }
        composeRule.waitForIdle()
        assertEquals(controller.callbackLog.toString(), "* Head\nSECRET\nbody\n* Tail\n", controller.source)
        assertEquals("* Head\n", controller.field.text)
        assertNull(controller.field.composition)
        assertEquals(0, controller.editCount)
        assertFalse(controller.dirty)
    }

    @Test
    fun lateCompositionCallbacksAfterCancelWithoutVisibilityChange_areRejected() {
        val c = foldedController()
        c.selectVisible(TextRange(8))
        val issued = c.projection
        val composing = TextFieldValue(
            c.field.text.replaceRange(8, 8, "X"),
            TextRange(9),
            TextRange(8, 9),
        )
        c.onVersionedFieldChange(issued.bufferIdentity, issued.editCount, issued.version, composing)
        c.cancelComposition() // no pending visibility
        val before = c.source
        c.onVersionedFieldChange(
            issued.bufferIdentity, issued.editCount, issued.version,
            TextFieldValue(composing.text, composing.selection),
        )
        c.onVersionedFieldChange(issued.bufferIdentity, issued.editCount, issued.version, composing)
        assertEquals(before, c.source)
        assertEquals(2, c.staleCount)
        assertEquals(0, c.undoCount)
        assertNull(c.field.composition)
    }

    @Test
    fun stalePreRevealCallbackAfterAcceptedEdit_cannotDeleteHiddenSource() {
        val c = foldedController()
        c.selectVisible(TextRange(8))
        c.onFieldChange(TextFieldValue(c.field.text.replaceRange(8, 8, "A"), TextRange(9)))
        val issued = c.projection
        val late = TextFieldValue(c.field.text, c.field.selection)
        val before = c.source
        c.revealAllForTest()
        c.onVersionedFieldChange(issued.bufferIdentity, issued.editCount, issued.version, late)
        assertEquals(1, c.staleCount)
        assertEquals(before, c.source)
        assertTrue(c.source.contains("SECRET"))
    }

    @Test
    fun lateCallbackAfterCancelFollowingAcceptedEdit_isRejected() {
        val c = foldedController()
        c.selectVisible(TextRange(8))
        c.onFieldChange(TextFieldValue(c.field.text.replaceRange(8, 8, "A"), TextRange(9)))
        val issued = c.projection
        val composing = TextFieldValue(
            c.field.text.replaceRange(9, 9, "X"),
            TextRange(10),
            TextRange(9, 10),
        )
        c.onVersionedFieldChange(issued.bufferIdentity, issued.editCount, issued.version, composing)
        c.cancelComposition()
        val before = c.source
        c.onVersionedFieldChange(
            issued.bufferIdentity,
            issued.editCount,
            issued.version,
            TextFieldValue(composing.text, composing.selection),
        )
        assertEquals(before, c.source)
        assertEquals(1, c.staleCount)
        assertEquals(1, c.undoCount)
    }

    @Test
    fun lateCallbackAfterCancelWithDeferredVisibility_isRejected() {
        val c = foldedController()
        c.selectVisible(TextRange(8))
        val issued = c.projection
        val composing = TextFieldValue(
            c.field.text.replaceRange(8, 8, "X"),
            TextRange(9),
            TextRange(8, 9),
        )
        c.onVersionedFieldChange(issued.bufferIdentity, issued.editCount, issued.version, composing)
        c.requestVisibility(listOf(0 to 7))
        c.cancelComposition()
        val before = c.source
        c.onVersionedFieldChange(
            issued.bufferIdentity, issued.editCount, issued.version,
            TextFieldValue(composing.text, composing.selection),
        )
        assertEquals(before, c.source)
        assertEquals(1, c.staleCount)
        assertEquals(0, c.undoCount)
    }

    @Test
    fun compositionWithNoNetText_doesNotCreateDirtyOrUndo() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            connection.setComposingText("", 1)
            connection.finishComposingText()
        }
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbody\n* Tail\n", controller.source)
        assertEquals(0, controller.editCount)
        assertEquals(0, controller.undoCount)
        assertFalse(controller.dirty)
        assertNull(controller.field.composition)
    }

    @Test
    fun setComposingRegionWithoutTextChange_defersVisibilityAndFinishAppliesIt() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            assertTrue(connection.setComposingRegion(7, 11))
            assertNotNull(controller.field.composition)
            controller.requestVisibility(listOf(0 to 7))
            assertNotNull(controller.pendingVisibility)
            connection.finishComposingText()
        }
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbody\n* Tail\n", controller.source)
        assertEquals("* Head\n", controller.field.text)
        assertNull(controller.field.composition)
        assertEquals(0, controller.undoCount)
        assertFalse(controller.dirty)
    }

    @Test
    fun lateCallbackAfterNoNetFinish_isRejected() {
        val c = foldedController()
        c.selectVisible(TextRange(8))
        val issued = c.projection
        val before = c.source
        val composing = TextFieldValue(c.field.text, c.field.selection, TextRange(7, 11))
        c.onVersionedFieldChange(issued.bufferIdentity, issued.editCount, issued.version, composing)
        c.onVersionedFieldChange(
            issued.bufferIdentity,
            issued.editCount,
            issued.version,
            TextFieldValue(composing.text, composing.selection),
        )
        assertEquals(0, c.editCount)
        val late = TextFieldValue(composing.text.replaceRange(8, 8, "X"), TextRange(9))
        c.onVersionedFieldChange(issued.bufferIdentity, issued.editCount, issued.version, late)
        assertEquals(1, c.staleCount)
        assertEquals(before, c.source)
        assertEquals(0, c.undoCount)
    }

    @Test
    fun backspaceAtSecondRunStart_afterEndAffinity_doesNotDeleteHiddenSource() {
        show()
        val connection = inputConnection()
        var failure: Throwable? = null
        composeRule.runOnUiThread {
            controller.selectVisible(TextRange(7), SpikeAffinity.END)
            assertTrue(connection.setSelection(8, 8))
            failure = runCatching {
                assertTrue(connection.deleteSurroundingText(1, 0))
            }.exceptionOrNull()
        }
        composeRule.waitForIdle()
        assertEquals(controller.callbackLog.toString(), "* Head\nSECRET\nody\n* Tail\n", controller.source)
        assertNull(failure)
        assertEquals(1, controller.undoCount)
        assertTrue(controller.source.contains("SECRET"))
    }

    @Test
    fun hardwareBackspace_insideRunPreservesHiddenBytes() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            connection.sendKeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_DEL))
            connection.sendKeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_UP, AndroidKeyEvent.KEYCODE_DEL))
        }
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nody\n* Tail\n", controller.source)
        assertEquals(1, controller.undoCount)
        assertTrue(controller.source.contains("SECRET"))
    }

    @Test
    fun hardwareForwardDelete_insideRunPreservesHiddenBytes() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            connection.sendKeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_FORWARD_DEL))
            connection.sendKeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_UP, AndroidKeyEvent.KEYCODE_FORWARD_DEL))
        }
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbdy\n* Tail\n", controller.source)
        assertEquals(1, controller.undoCount)
        assertTrue(controller.source.contains("SECRET"))
    }

    @Test
    fun tapLongPressAndDrag_useVisibleCoordinates() {
        show()
        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performTouchInput { click(charCenter(8)) }
        composeRule.waitForIdle()
        assertEquals(8, controller.field.selection.start)
        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performTouchInput { longClick(charCenter(8)) }
        composeRule.waitForIdle()
        assertFalse(controller.field.selection.collapsed)
        assertTrue(controller.absoluteSelection.start >= 14)
        assertTrue(controller.absoluteSelection.end <= 19)
        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performTouchInput {
            down(charCenter(7))
            moveTo(charCenter(10))
            up()
        }
        composeRule.waitForIdle()
        assertFalse(controller.source.contains("…"))
        assertFalse(controller.field.text.contains("SECRET"))
    }

    @Test
    fun copySelection_clipboardContainsOnlyVisibleText() {
        show()
        val clipboard = InstrumentationRegistry.getInstrumentation().targetContext
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        composeRule.runOnUiThread { clipboard.setPrimaryClip(ClipData.newPlainText("spike", "EMPTY")) }
        select(TextRange(6, 12))
        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performSemanticsAction(SemanticsActions.CopyText)
        composeRule.waitForIdle()
        // System clipboard read is deliberately the last action (testing-flaky §24).
        val copied = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
        assertEquals("\nbody\n", copied)
        assertFalse(copied!!.contains("SECRET"))
    }

    @Test
    fun cutAcrossFoldJoint_rejectsAndPasteAfterRevealUsesVisibleClipboardText() {
        show()
        val clipboard = InstrumentationRegistry.getInstrumentation().targetContext
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        composeRule.runOnUiThread {
            clipboard.setPrimaryClip(ClipData.newPlainText("spike", "CUT-SENTINEL"))
        }
        select(TextRange(6, 12))
        val before = controller.source
        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performSemanticsAction(SemanticsActions.CutText)
        assertRejected(before)
        select(TextRange(15))
        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performSemanticsAction(SemanticsActions.PasteText)
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nb\nbody\nody\n* Tail\n", controller.source)
        assertEquals(1, controller.undoCount)
        // Clipboard read stays last (testing-flaky §24) and proves exact cut text.
        assertEquals("\nbody\n", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
    }

    @Test
    fun staleCallbackAndSelectionEcho_cannotWriteOrRestartContent() {
        show()
        select(TextRange(8))
        val identity = controller.projection.bufferIdentity
        val editCount = controller.editCount
        val version = controller.projection.version
        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performTextInput("A")
        composeRule.waitForIdle()
        val accepted = controller.source
        val staleBefore = controller.staleCount
        composeRule.runOnIdle {
            controller.onVersionedFieldChange(identity, editCount, version, TextFieldValue("STALE"))
            controller.onFieldChange(controller.field.copy(selection = TextRange(9)))
        }
        composeRule.waitForIdle()
        assertEquals(accepted, controller.source)
        assertEquals(staleBefore + 1, controller.staleCount)
        assertEquals(1, controller.contentReissueCount)
        assertEquals(1, controller.undoCount)
    }

    @Test
    fun foldUnfoldWindowShiftAndHiddenReveal_areViewOnly() {
        show()
        val before = controller.source
        composeRule.runOnIdle {
            controller.requestVisibility(listOf(0 to 7))
            controller.requestVisibility(listOf(14 to 26))
            controller.revealAllForTest()
        }
        composeRule.waitForIdle()
        assertEquals(before, controller.source)
        assertEquals(0, controller.editCount)
        assertEquals(0, controller.undoCount)
        assertFalse(controller.dirty)
        assertTrue(controller.field.text.contains("SECRET"))
    }

    @Test
    fun narrowingBegvEgv_editCannotChangeOutsideText() {
        val source = "outside\n* N\ninside\noutside\n"
        val begin = source.indexOf("* N")
        val end = source.indexOf("outside\n", begin)
        val c = directEdit(source, listOf(begin to end), TextRange(4), "X")
        assertEquals("outside\n* N\nXinside\noutside\n", c.source)
        assertEquals("* N\nXinside\n", c.field.text)
    }

    @Test
    fun narrowingBegvAndEgv_insertionsUseExplicitAffinityWithoutOutsideMutation() {
        val source = "outside\n* N\ninside\noutside\n"
        val begin = source.indexOf("* N")
        val end = source.indexOf("outside\n", begin)
        val atBegin = directEdit(source, listOf(begin to end), TextRange(0), "X")
        assertEquals("outside\nX* N\ninside\noutside\n", atBegin.source)
        val atEnd = directEdit(source, listOf(begin to end), TextRange(end - begin), "Y", SpikeAffinity.END)
        assertEquals("outside\n* N\ninside\nYoutside\n", atEnd.source)
        assertTrue(atEnd.source.endsWith("outside\n"))
    }

    @Test
    fun targetedHiddenMatchReveal_doesNotRevealSecondHiddenRange() {
        val source = "* A\nH1\na\n* B\nH2\nb\n"
        val c = VisibleProjectionSpikeController(source, listOf(0 to 4, 7 to 13, 16 to 18))
        val before = c.source
        assertFalse(c.field.text.contains("H1"))
        assertFalse(c.field.text.contains("H2"))
        c.revealRangeForTest(4 to 7)
        assertEquals(before, c.source)
        assertTrue(c.field.text.contains("H1"))
        assertFalse(c.field.text.contains("H2"))
        assertFalse(c.dirty)
        assertEquals(0, c.undoCount)
    }

    @Test
    fun bomCrlfEofEmptyAndAllHidden_keepExactSourceOutsideEdit() {
        val crlf = "\uFEFF* H\r\nSECRET\r\nbody"
        val bodyStart = crlf.indexOf("body")
        val c = directEdit(crlf, listOf(0 to 6, bodyStart to crlf.length), TextRange(6), "X")
        val expected = "\uFEFF* H\r\nSECRET\r\nXbody"
        assertEquals(expected, c.source)
        assertArrayEquals(
            expected.toByteArray(Charsets.UTF_8),
            saveThroughExistingViewModel(crlf, c.source),
        )

        val finalNewline = directEdit("* H\nS\nb\n", listOf(0 to 4, 6 to 8), TextRange(4), "X")
        assertEquals("* H\nS\nXb\n", finalNewline.source)
        assertArrayEquals(
            "* H\nS\nXb\n".toByteArray(),
            saveThroughExistingViewModel("* H\nS\nb\n", finalNewline.source),
        )
        val empty = directEdit("", listOf(0 to 0), TextRange(0), "X")
        assertEquals("X", empty.source)
        val allHidden = directEdit("SECRET", listOf(0 to 0), TextRange(0), "X")
        assertEquals("XSECRET", allHidden.source)
    }

    @Test
    fun large400kFixture_giantFoldedSubtree_hasSmallFieldAndEditableSource() {
        val text = File("/data/local/tmp/andromacs-t385-large-400k.org").readText()
        val headingEnd = text.indexOf('\n') + 1
        assertTrue(headingEnd > 0)
        assertTrue(text.toByteArray().size >= 399 * 1024)
        show(VisibleProjectionSpikeController(text, listOf(0 to headingEnd)))
        assertEquals(headingEnd, controller.field.text.length)
        val heapBefore = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()
        select(TextRange((headingEnd - 1).coerceAtLeast(0)))
        val samples = mutableListOf<Long>()
        repeat(5) {
            val start = SystemClock.elapsedRealtime()
            composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performTextInput("X")
            composeRule.waitForIdle()
            samples += SystemClock.elapsedRealtime() - start
        }
        assertTrue("400k warmed samples=$samples", samples.drop(1).max() <= 300)
        val serialized = saveThroughExistingViewModel(text, controller.source)
        assertEquals(text.toByteArray().size + 5, serialized.size)
        assertArrayEquals(controller.source.toByteArray(), serialized)
        assertEquals(5, controller.undoCount)
        val afterEdits = controller.source
        composeRule.runOnIdle {
            controller.requestVisibility(listOf(0 to headingEnd + 200))
            controller.requestVisibility(listOf(0 to headingEnd + 5))
        }
        composeRule.waitForIdle()
        assertEquals(afterEdits, controller.source)
        assertEquals(5, controller.undoCount)
        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performSemanticsAction(SemanticsActions.SetSelection) {
            it(0, 5, false)
        }
        composeRule.waitForIdle()
        val node = composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).fetchSemanticsNode()
        assertEquals(controller.field.text, node.config[SemanticsProperties.InputText].text)
        val heapAfter = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()
        println("PROBE T385 large400k samples=$samples heapDelta=${heapAfter - heapBefore} fieldChars=${controller.field.text.length}")
    }

    @Test
    fun syntheticMegabyte_giantFoldedSubtree_noBinderOverflowAndNoHiddenSemantics() {
        val visiblePrefix = (0 until 80).joinToString("") { "* Visible $it\n" }
        val giantHeader = "* Giant\n"
        val text = visiblePrefix + giantHeader + "body line 1234567890\n".repeat(55_000)
        val foldedEnd = visiblePrefix.length + giantHeader.length
        assertTrue(text.toByteArray().size >= 1024 * 1024)
        show(VisibleProjectionSpikeController(text, listOf(0 to foldedEnd)))
        select(TextRange(7))
        val start = SystemClock.elapsedRealtime()
        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performTextInput("😀")
        composeRule.waitForIdle()
        val elapsed = SystemClock.elapsedRealtime() - start
        assertEquals(controller.callbackLog.toString(), foldedEnd + 2, controller.field.text.length)
        val warmSamples = mutableListOf<Long>()
        repeat(5) {
            val warmStart = SystemClock.elapsedRealtime()
            composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performTextInput("x")
            composeRule.waitForIdle()
            warmSamples += SystemClock.elapsedRealtime() - warmStart
        }
        assertTrue("1M warmed samples=$warmSamples", warmSamples.max() <= 300)
        assertEquals(controller.callbackLog.toString(), foldedEnd + 7, controller.field.text.length)

        val connection = inputConnection()
        composeRule.runOnUiThread {
            connection.setComposingText("w", 1)
            controller.requestVisibility(listOf(0 to foldedEnd + 7))
            assertNotNull(controller.pendingVisibility)
            connection.commitText("w", 1)
        }
        composeRule.waitForIdle()
        assertNull(controller.pendingVisibility)
        assertEquals(7, controller.undoCount)
        assertEquals(foldedEnd + 8, controller.field.text.length)
        androidx.test.espresso.Espresso.closeSoftKeyboard()

        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        var scrolled = false
        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performSemanticsAction(
            SemanticsActions.ScrollBy,
        ) { action ->
            scrolled = action(0f, 1000f)
        }
        assertTrue(scrolled)
        composeRule.waitForIdle()
        val node = composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).fetchSemanticsNode()
        assertEquals(controller.field.text, node.config[SemanticsProperties.InputText].text)
        assertEquals(controller.field.text, node.config[SemanticsProperties.FillableData].textValue?.toString())
        assertFalse(node.config[SemanticsProperties.InputText].text.contains("body line"))

        val afterEdits = controller.source
        composeRule.runOnIdle {
            controller.requestVisibility(listOf(0 to foldedEnd + 203))
            controller.requestVisibility(listOf(0 to foldedEnd + 8))
        }
        composeRule.waitForIdle()
        assertEquals(afterEdits, controller.source)
        assertEquals(7, controller.undoCount)
        val saved = saveThroughExistingViewModel(text, afterEdits)
        assertEquals(text.toByteArray().size + 10, saved.size)
        assertArrayEquals(afterEdits.toByteArray(), saved)
        println("PROBE T385 giant1m coldMs=$elapsed warm=$warmSamples fieldChars=${controller.field.text.length} sourceBytes=${saved.size}")
    }
}
