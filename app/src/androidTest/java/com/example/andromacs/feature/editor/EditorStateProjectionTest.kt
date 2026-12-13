package com.example.andromacs.feature.editor

import android.util.Log
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.ProjectionSelection
import com.example.andromacs.core.editor.SourceRange
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * T-387: the text field adapter on a real Compose text field — the probes of
 * the integration plan (iteration 2, step 0), each one a guard from now on.
 *
 * The composition paths need a real IME connection: the tests take the
 * `InputConnection` of the focused field and drive it like an IME does. The
 * field is wired the way `EditorScreen` is going to be: the public state, the
 * transformation, the internal scroll state and the observer of the field.
 */
@RunWith(AndroidJUnit4::class)
class EditorStateProjectionTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @After
    fun closeSoftKeyboard() {
        runCatching { androidx.test.espresso.Espresso.closeSoftKeyboard() }
    }

    private class TestHost(initial: String) : StateProjectionHost {
        var buffer = EditorBuffer.fromText(initial)
        var window: List<SourceRange>? = null
        val applied = mutableListOf<EditorBuffer.RangeEdit>()
        var reveals = 0

        override val source: CharSequence get() = buffer.editableText()
        override var editCount: Long = 0
        override val visibleRanges: List<SourceRange>
            get() = window ?: listOf(SourceRange(0, source.length))
        override var selection: ProjectionSelection = ProjectionSelection.point(0)
        override fun applySourceEdit(edit: EditorBuffer.RangeEdit) {
            buffer = buffer.replaceRanges(listOf(edit))
            editCount++
            applied += edit
        }

        override val fanOutActive = false
        override fun applyFanOut(edit: EditorBuffer.RangeEdit, selectionBefore: ProjectionSelection) = Unit
        override fun rangesToReveal(visible: List<SourceRange>, selection: ProjectionSelection): List<SourceRange> {
            reveals++
            window = null
            return visibleRanges
        }

        override fun onSelectionChanged(start: Int, end: Int) {
            selection = ProjectionSelection(start, end)
        }
    }

    /** How many commands the IME brought through the input transformation. */
    private var transformationCalls = 0
    private var layout: TextLayoutResult? = null
    private var hScrollMax = 0
    private lateinit var host: TestHost
    private lateinit var adapter: StateVisibleProjectionAdapter

    private fun point(offset: Int) = ProjectionSelection.point(offset)

    private fun show(
        text: String,
        initialSelection: ProjectionSelection = point(0),
        height: Dp = 240.dp,
        bottomPad: Dp = 0.dp,
        truncateLines: Boolean = false,
    ) {
        host = TestHost(text)
        adapter = StateVisibleProjectionAdapter(host, "probe", host.visibleRanges, initialSelection)
        // Every command the platform brings through the transformation reaches the
        // adapter's admission: count them there.
        adapter.commandInterceptor = { _, _ ->
            transformationCalls++
            false
        }
        composeRule.setContent {
            val hScroll = remember { ScrollState(0) }
            // The observer of the public state of the field.
            LaunchedEffect(adapter) {
                snapshotFlow { adapter.observation }.collect { adapter.sync() }
            }
            BasicTextField(
                state = adapter.state,
                inputTransformation = adapter.inputTransformation,
                scrollState = adapter.scrollState,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height)
                    .then(if (truncateLines) Modifier.horizontalScroll(hScroll) else Modifier)
                    .testTag(TAG),
                decorator = { inner ->
                    Box(
                        Modifier
                            .padding(
                                start = PAD,
                                top = PAD,
                                end = PAD,
                                bottom = PAD + bottomPad,
                            ),
                    ) {
                        inner()
                    }
                },
                onTextLayout = { layout = it() },
            )
            LaunchedEffect(hScroll.maxValue) { hScrollMax = hScroll.maxValue }
        }
        composeRule.waitForIdle()
    }

    /** The real connection of the focused field; the caret is where the adapter has it. */
    private fun inputConnection(): InputConnection {
        val requested = adapter.selection
        composeRule.onNodeWithTag(TAG).performClick()
        composeRule.waitForIdle()
        val connection = composeRule.runOnUiThread {
            val view = composeRule.activity.currentFocus
                ?: composeRule.activity.window.decorView.findFocus()
            val created = view?.onCreateInputConnection(EditorInfo())
            checkNotNull(created) { "no InputConnection of the text field; focus=$view" }
        }
        composeRule.runOnUiThread {
            connection.setSelection(requested.start, requested.end)
            adapter.sync()
        }
        composeRule.waitForIdle()
        return connection
    }

    private fun onUiThread(block: () -> Unit) {
        composeRule.runOnUiThread { block() }
        composeRule.waitForIdle()
    }

    /**
     * An IME sequence, delivered as the platform does and observed at once:
     * every call and the observation of the field run on the main thread, in
     * one task. A composition is asserted only inside the block — with a real
     * IME attached, the platform may end a composition while the field is idle.
     */
    private fun ime(block: InputConnection.() -> Unit) {
        val connection = checkNotNull(
            composeRule.runOnUiThread {
                composeRule.activity.currentFocus?.onCreateInputConnection(EditorInfo())
            },
        ) { "no InputConnection of the text field" }
        composeRule.runOnUiThread {
            connection.block()
        }
        composeRule.waitForIdle()
    }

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

    // --- selection and semantics ---------------------------------------------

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
        const val TAG = "editor-state-projection-test"
        val PAD = 16.dp
    }
}
