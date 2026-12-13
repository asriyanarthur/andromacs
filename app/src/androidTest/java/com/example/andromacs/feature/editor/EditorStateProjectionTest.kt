package com.example.andromacs.feature.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.ProjectionSelection
import com.example.andromacs.core.editor.SourceRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * T-387: the production text field adapter on a real Compose text field — the
 * probes of the integration plan (iteration 2, step 0), each one a guard from now on.
 */
@RunWith(AndroidJUnit4::class)
class EditorStateProjectionTest : EditorStateProjectionTestBase() {

    // --- composition: tentative until it ends --------------------------------

    @Test
    fun composingTextIsTentative_andTheEditorEndsTheCompositionWithAPublicEdit() {
        show("ab\ncd\n")
        inputConnection()
        ime {
            setComposingText("du", 1)
            adapter.sync()
            assertTrue(adapter.composing)
            assertEquals("duab\ncd\n", adapter.text)
            assertTrue("nothing of a composition reaches the buffer", host.applied.isEmpty())

            adapter.finishComposition()
            assertFalse(adapter.composing)
        }
        assertEquals("duab\ncd\n", adapter.text)
        assertEquals(listOf(EditorBuffer.RangeEdit(0, 0, "du")), host.applied)
        assertEquals("duab\ncd\n", host.source.toString())

        // The commit after it is a new edit, at the caret.
        ime {
            commitText("x", 1)
            adapter.sync()
        }
        assertEquals(
            listOf(EditorBuffer.RangeEdit(0, 0, "du"), EditorBuffer.RangeEdit(2, 2, "x")),
            host.applied,
        )
    }

    @Test
    fun finishComposingText_isOneEdit_andCancelRestoresTheBase() {
        show("ab\n")
        inputConnection()
        ime {
            setSelection(2, 2)
            adapter.sync()
            setComposingText("d", 1)
            adapter.sync()
            assertTrue(adapter.composing)
            setComposingText("du", 1)
            adapter.sync()
            assertTrue(adapter.composing)
            assertEquals("abdu\n", adapter.text)
            assertTrue(host.applied.isEmpty())
            assertTrue(finishComposingText())
            adapter.sync()
        }
        assertEquals(listOf(EditorBuffer.RangeEdit(2, 2, "du")), host.applied)
        assertEquals("abdu\n", host.source.toString())

        ime {
            setComposingText("zz", 1)
            adapter.sync()
            assertTrue(adapter.composing)
            adapter.cancelComposition()
            assertFalse(adapter.composing)
        }
        assertEquals("abdu\n", adapter.text)
        assertEquals("abdu\n", host.source.toString())
        assertEquals(1, host.applied.size)
    }

    @Test
    fun aVisibilityRequestDuringAComposition_waitsForItAndIsAppliedOnce() {
        show("ab\ncd\nef\n")
        host.window = listOf(SourceRange(0, 3))
        onUiThread { adapter.syncVm() }
        assertEquals("ab\n", adapter.text)
        inputConnection()
        ime {
            setSelection(3, 3)
            adapter.sync()
            setComposingText("X", 1)
            assertEquals("ab\nX", adapter.text)

            // The window moves in the same frame: the composition is in the
            // field, the observer has not seen it yet. Nothing is applied.
            host.window = listOf(SourceRange(3, 7))
            adapter.syncVm()
            assertEquals("ab\nX", adapter.text)
            assertTrue(host.applied.isEmpty())

            assertTrue(finishComposingText())
            adapter.sync()
        }
        assertEquals(listOf(EditorBuffer.RangeEdit(3, 3, "X")), host.applied)
        assertEquals("ab\nXcd\nef\n", host.source.toString())
        // The committed edit, then the deferred window: both, each once. The
        // range the owner asked for, "cd|ne", moved over the committed character.
        assertEquals("Xcd\ne", adapter.text)
        assertEquals(TextRange(1), adapter.selection)
    }

    @Test
    fun deferredWindowThenCollapsedSelection_usesTheNewProjectionBeforeTheNextEdit() {
        show(
            "ab\ncd\nef\ngh\n",
            initialSelection = point(4),
            initialRanges = listOf(SourceRange(0, 7)),
        )
        inputConnection()
        ime {
            setComposingText("X", 1)
            adapter.sync()
            host.window = listOf(SourceRange(3, 12))
            adapter.syncVm(point(1))
        }
        assertEquals("explicit selection after deferred reissue", point(1), adapter.absoluteSelection)

        ime {
            commitText("Q", 1)
            adapter.sync()
        }
        assertEquals("aQb\ncXd\nef\ngh\n", host.source.toString())
    }

    @Test
    fun deferredWindowThenReversedSelection_mapsBothEndpointsOnTheNewProjection() {
        show(
            "ab\ncd\nef\ngh\n",
            initialSelection = point(4),
            initialRanges = listOf(SourceRange(0, 7)),
        )
        inputConnection()
        ime {
            setComposingText("X", 1)
            adapter.sync()
            host.window = listOf(SourceRange(3, 12))
            adapter.syncVm(ProjectionSelection(6, 4))
        }
        assertEquals(ProjectionSelection(6, 4), adapter.absoluteSelection)
    }

    // --- selection and semantics ---------------------------------------------

    @Test
    fun cutAcrossFoldJoint_rejectThenRetryAndPaste_haveExactSourceAndPoint() {
        val source = "* Head\nSECRET\nbody\n* Tail\n"
        show(source, initialRanges = listOf(SourceRange(0, 7), SourceRange(14, 26)))
        inputConnection()
        val clipboard = InstrumentationRegistry.getInstrumentation().targetContext
            .getSystemService(ClipboardManager::class.java)
        composeRule.runOnUiThread {
            clipboard.setPrimaryClip(ClipData.newPlainText("projection", "CUT-SENTINEL"))
        }
        selectVisible(TextRange(6, 12))

        composeRule.onNodeWithTag(TAG).performSemanticsAction(SemanticsActions.CutText)
        composeRule.waitForIdle()
        assertEquals("first cross-run cut must be rejected", source, host.source.toString())
        assertEquals(emptyList<EditorBuffer.RangeEdit>(), host.applied)
        assertEquals(1, adapter.revealRejectCount)
        assertEquals(1, host.reveals)
        assertEquals(source, adapter.text)
        assertEquals(ProjectionSelection(6, 19), adapter.absoluteSelection)
        assertFalse(host.buffer.isDirty)

        // Retry the same canonical selection now that reveal has completed.
        selectVisible(TextRange(6, 19))
        composeRule.onNodeWithTag(TAG).performSemanticsAction(SemanticsActions.CutText)
        composeRule.waitForIdle()
        assertEquals("* Head* Tail\n", host.source.toString())
        assertEquals(listOf(EditorBuffer.RangeEdit(6, 19, "")), host.applied)
        assertEquals(point(6), adapter.absoluteSelection)
        assertEquals(1, adapter.revealRejectCount)

        composeRule.onNodeWithTag(TAG).performSemanticsAction(SemanticsActions.PasteText)
        composeRule.waitForIdle()
        assertEquals(source, host.source.toString())
        assertEquals(
            listOf(
                EditorBuffer.RangeEdit(6, 19, ""),
                EditorBuffer.RangeEdit(6, 6, "\nSECRET\nbody\n"),
            ),
            host.applied,
        )
        assertEquals(point(19), adapter.absoluteSelection)
        // Clipboard read stays last (testing-flaky §24).
        assertEquals("\nSECRET\nbody\n", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
    }

    @Test
    fun anImeSelectionEcho_isDropped() {
        show("abcdef\n")
        inputConnection()
        onUiThread { adapter.syncVm(point(2)) }
        assertEquals(TextRange(2), adapter.selection)
        val before = transformationCalls
        ime { setSelection(0, 0) }
        assertEquals(TextRange(2), adapter.selection)
        Log.i(TAG, "setSelection through the transformation: ${transformationCalls != before}")
    }

    @Test
    fun anImeEchoOfTheSelectionBeforeAWindowShift_isDropped() {
        show("abcdef\n", initialSelection = point(2))
        inputConnection()
        // The caret is on "c" (2); the window moves to "cd": the field shows
        // the caret at its start now.
        host.window = listOf(SourceRange(2, 4))
        onUiThread { adapter.syncVm() }
        assertEquals("cd", adapter.text)
        assertEquals(TextRange(0), adapter.selection)

        // The IME repeats where the caret was before the rewrite.
        ime { setSelection(2, 2) }
        assertEquals(TextRange(0), adapter.selection)
    }

    @Test
    fun semanticsSetText_neverLeavesTheFieldOffTheProjection() {
        show("ab\ncd\n")
        inputConnection()
        val before = transformationCalls
        composeRule.onNodeWithTag(TAG).performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString("zz"))
        }
        composeRule.waitForIdle()
        // Either the text went through the session and is the source, or it
        // had no live origin and the field is back on the projection.
        val range = host.visibleRanges.single()
        assertEquals(host.source.subSequence(range.start, range.endExclusive).toString(), adapter.text)
        val through = transformationCalls != before
        val applied = host.applied.isNotEmpty()
        Log.i(TAG, "SetText: applied=$applied, through the transformation: $through")
    }

    // --- internal scroll and the decorator -----------------------------------

    @Test
    fun theInternalScroll_scrollsTheTextInsideTheDecoratorPadding() {
        val bottomPad = 96.dp
        show((1..120).joinToString("\n") { "line $it" }, bottomPad = bottomPad)
        val scroll = adapter.scrollState
        assertTrue(scroll.maxValue > 0)
        val fieldPx = with(composeRule.density) { 240.dp.roundToPx() }
        val padPx = with(composeRule.density) { PAD.roundToPx() }
        val padBottomPx = with(composeRule.density) { (PAD + bottomPad).roundToPx() }
        // The padding of the decorator does not scroll with the text: it is
        // taken out of the field, the viewport is what remains.
        assertEquals(fieldPx - padPx - padBottomPx, scroll.viewportSize)
        val calls = transformationCalls
        composeRule.onNodeWithTag(TAG).performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        assertTrue("a swipe scrolled the field: ${scroll.value}", scroll.value > 0)
        assertEquals("scrolling is not a command", calls, transformationCalls)

        composeRule.runOnUiThread { scroll.dispatchRawDelta(scroll.maxValue.toFloat()) }
        composeRule.waitForIdle()
        assertEquals(scroll.maxValue, scroll.value)
        val text = checkNotNull(layout)
        val lastLineBottom = text.getLineBottom(text.lineCount - 1)
        // At the end of the scroll the last line sits on the bottom edge of the
        // padded area: there is no scrollable space after the text.
        assertEquals(lastLineBottom, (scroll.value + scroll.viewportSize).toFloat(), 1f)
    }

    @Test
    fun truncateLines_scrollHorizontallyOutside_andVerticallyInside() {
        show(
            (1..3).joinToString("\n") { "line $it ${"x".repeat(200)}" },
            height = 60.dp,
            truncateLines = true,
        )
        assertEquals("one line per paragraph", 3, checkNotNull(layout).lineCount)
        assertTrue("the long lines scroll horizontally", hScrollMax > 0)
        val scroll = adapter.scrollState
        assertTrue(scroll.maxValue > 0)
        composeRule.onNodeWithTag(TAG).performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        assertTrue(scroll.value > 0)
    }

    private companion object {
        const val TAG = EDITOR_STATE_PROJECTION_TEST_TAG
        val PAD = EDITOR_STATE_PROJECTION_TEST_PAD
    }
}
