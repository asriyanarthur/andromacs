package com.example.andromacs.feature.editor.spike

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val STATE_SCROLL_SPIKE_TAG = "state-scroll-projection-spike-field"

internal data class StateScrollAnchor(
    val sourceOffset: Int,
    val offsetWithinLine: Float,
)

private data class PendingStateScrollShift(
    val anchor: StateScrollAnchor,
    val targetStartLine: Int,
    val direction: Int,
    val automaticCounterScroll: Boolean = false,
)

/** Deterministic chunk controller over the public State/ScrollState feasibility harness. */
internal class StateScrollProjectionSpikeController(
    fullSource: String,
    visibleSource: String,
    private val windowLineCount: Int = 24,
    private val chunkLineCount: Int = 6,
) {
    private val lineStarts = buildList {
        add(0)
        visibleSource.forEachIndexed { index, char -> if (char == '\n') add(index + 1) }
    }
    private val totalLineCount = lineStarts.size - 1
    private var windowStartLine = 0
    private var windowEndLine = windowLineCount
    private var pendingShift: PendingStateScrollShift? = null
    private var deferredShift: PendingStateScrollShift? = null
    private var lastSyncedComposition: TextRange? = null

    internal val tokenController = StateTokenProjectionSpikeController(
        initialSource = fullSource,
        initialRanges = listOf(0 to lineStarts[windowEndLine]),
    )
    val scrollState = ScrollState(0)
    var layoutResult: TextLayoutResult? = null
        private set
    private var viewportHeightPx = 0f

    val state get() = tokenController.state
    val source get() = tokenController.source
    val dirty get() = tokenController.dirty
    val undoCount get() = tokenController.undoCount
    var shiftCount = 0
        private set
    var forwardShiftCount = 0
        private set
    var backwardShiftCount = 0
        private set
    var singleFlightRejectCount = 0
        private set
    var deferredShiftCount = 0
        private set
    var counterScrollCount = 0
        private set
    var selectionShiftRejectCount = 0
        private set

    init {
        require(fullSource.startsWith(visibleSource))
        require(totalLineCount > windowLineCount * 2)
        require(chunkLineCount in 1 until windowLineCount)
    }

    fun onTextLayout(density: Density, result: TextLayoutResult) {
        viewportHeightPx = with(density) { 220.dp.toPx() }
        layoutResult = result
        // The saved deferred reissue is completed by its own new layout, not another poll.
        if (pendingShift?.automaticCounterScroll == true) applyPendingCounterScroll()
    }

    fun syncPublicState() {
        tokenController.syncPublicState()
        val compositionAfter = state.composition
        if (lastSyncedComposition != null && compositionAfter == null) {
            deferredShift?.let {
                deferredShift = null
                beginShift(it.copy(automaticCounterScroll = true))
            }
        }
        lastSyncedComposition = compositionAfter
    }

    fun currentAnchor(): StateScrollAnchor? {
        val layout = usableLayout() ?: return null
        val topLine = topLine(layout)
        val visibleOffset = layout.getLineStart(topLine).coerceIn(0, state.text.length)
        val sourceOffset = tokenController.visibleToSource(visibleOffset) ?: return null
        return StateScrollAnchor(
            sourceOffset = sourceOffset,
            offsetWithinLine = scrollState.value.toFloat() - layout.getLineTop(topLine),
        )
    }

    fun visibleOffsetNearViewport(lineDelta: Int = 2): Int {
        val layout = usableLayout() ?: error("No current layout")
        val line = (topLine(layout) + lineDelta).coerceIn(0, layout.lineCount - 1)
        return (layout.getLineStart(line) + 2).coerceAtMost(layout.getLineEnd(line))
    }

    fun tryShiftWindow(): Boolean {
        if (pendingShift != null) {
            singleFlightRejectCount++
            return false
        }
        val layout = usableLayout() ?: return false
        val lastLine = layout.lineCount - 1
        val atForwardThreshold = windowEndLine < totalLineCount &&
            scrollState.value + viewportHeightPx >= layout.getLineBottom(lastLine) - 2f
        val atBackwardThreshold = windowStartLine > 0 && scrollState.value <= 1
        val direction = when {
            atForwardThreshold -> 1
            atBackwardThreshold -> -1
            else -> return false
        }
        val anchor = currentAnchor() ?: return false
        val targetStart = if (direction > 0) {
            (windowStartLine + chunkLineCount).coerceAtMost(totalLineCount - windowLineCount)
        } else {
            (windowStartLine - chunkLineCount).coerceAtLeast(0)
        }
        check(targetStart != windowStartLine)
        val request = PendingStateScrollShift(anchor, targetStart, direction)
        if (state.composition != null) {
            if (deferredShift == null) {
                deferredShift = request
                deferredShiftCount++
            }
            return false
        }
        return beginShift(request)
    }

    private fun beginShift(request: PendingStateScrollShift): Boolean {
        val targetStart = request.targetStartLine
        val targetEnd = (targetStart + windowLineCount).coerceAtMost(totalLineCount)
        val sourceStart = lineStarts[targetStart]
        val sourceEnd = lineStarts[targetEnd]
        val retainedAbsolute = tokenController.absoluteSelection
        if (retainedAbsolute.start !in sourceStart..sourceEnd ||
            retainedAbsolute.end !in sourceStart..sourceEnd
        ) {
            // Fail closed instead of coercing a selection to an unrelated window edge and
            // redirecting the next IME edit there. The caller may explicitly place/reveal point.
            selectionShiftRejectCount++
            return false
        }
        pendingShift = request
        windowStartLine = targetStart
        windowEndLine = targetEnd
        shiftCount++
        if (request.direction > 0) forwardShiftCount++ else backwardShiftCount++
        val localStart = retainedAbsolute.start - sourceStart
        val localEnd = retainedAbsolute.end - sourceStart
        val selection = TextRange(localStart, localEnd)
        tokenController.reissueVisibleWindow(
            ranges = listOf(sourceStart to sourceEnd),
            selection = selection,
        )
        return true
    }

    fun applyPendingCounterScroll(): Boolean {
        val pending = pendingShift ?: return false
        val layout = usableLayout() ?: return false
        val visibleOffset = tokenController.sourceToVisible(pending.anchor.sourceOffset)
            ?: error("Anchor ${pending.anchor.sourceOffset} is hidden after chunk shift")
        val line = layout.getLineForOffset(visibleOffset.coerceIn(0, state.text.length))
        val target = layout.getLineTop(line) + pending.anchor.offsetWithinLine
        scrollState.dispatchRawDelta(target - scrollState.value)
        pendingShift = null
        counterScrollCount++
        return true
    }

    private fun usableLayout(): TextLayoutResult? = layoutResult?.takeIf {
        viewportHeightPx > 0f && it.layoutInput.text.text == state.text.toString()
    }

    private fun topLine(layout: TextLayoutResult): Int {
        val scroll = scrollState.value.toFloat().coerceAtLeast(0f)
        var line = 0
        while (line < layout.lineCount - 1 && layout.getLineTop(line + 1) <= scroll + 0.5f) line++
        return line
    }
}

@Composable
internal fun StateScrollProjectionSpikeContent(controller: StateScrollProjectionSpikeController) {
    BasicTextField(
        state = controller.state,
        inputTransformation = controller.tokenController.inputTransformation,
        scrollState = controller.scrollState,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = true),
        modifier = Modifier
            .fillMaxWidth()
            .height(220.dp)
            .testTag(STATE_SCROLL_SPIKE_TAG),
        onTextLayout = { layout ->
            layout()?.let { controller.onTextLayout(this, it) }
        },
    )
}

@RunWith(AndroidJUnit4::class)
class StateScrollProjectionSpikeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var controller: StateScrollProjectionSpikeController

    @After
    fun closeSoftKeyboard() {
        runCatching { androidx.test.espresso.Espresso.closeSoftKeyboard() }
    }

    private fun show(): String {
        val visible = (0 until 180).joinToString("") { "* Visible $it ${"x".repeat(12)}\n" } +
            "* Giant\n"
        val source = visible + "HIDDEN body line 1234567890\n".repeat(50_000)
        assertTrue(source.toByteArray().size >= 1024 * 1024)
        controller = StateScrollProjectionSpikeController(source, visible)
        composeRule.setContent { StateScrollProjectionSpikeContent(controller) }
        composeRule.waitForIdle()
        return source
    }

    private fun inputConnection(): InputConnection {
        composeRule.onNodeWithTag(STATE_SCROLL_SPIKE_TAG).performClick()
        composeRule.waitForIdle()
        controller.syncPublicState()
        return composeRule.runOnUiThread {
            val view = composeRule.activity.currentFocus
                ?: composeRule.activity.window.decorView.findFocus()
            val created = view?.onCreateInputConnection(EditorInfo())
            assertNotNull("No real AndroidComposeView InputConnection; focus=$view", created)
            created!!
        }
    }

    private fun tryShiftAndAssertAnchor(prepareRetainedCaret: Boolean = false): Boolean {
        if (prepareRetainedCaret) {
            val retained = controller.visibleOffsetNearViewport(6)
            composeRule.runOnUiThread {
                controller.state.edit { selection = TextRange(retained) }
                controller.syncPublicState()
            }
        }
        val before = controller.currentAnchor()
        val counterScrollsBefore = controller.counterScrollCount
        if (!controller.tryShiftWindow()) return false
        assertNotNull(before)
        assertFalse("second in-flight shift must be rejected", controller.tryShiftWindow())
        composeRule.waitForIdle()
        assertTrue("new layout must accept counter-scroll", controller.applyPendingCounterScroll())
        composeRule.waitForIdle()
        assertEquals(
            "counter-scroll must run once",
            counterScrollsBefore + 1,
            controller.counterScrollCount,
        )
        val after = controller.currentAnchor()
        assertNotNull(after)
        assertEquals(before!!.sourceOffset, after!!.sourceOffset)
        assertEquals(before.offsetWithinLine, after.offsetWithinLine, 2f)
        return true
    }

    private fun scrollBy(dy: Float) {
        var result = false
        composeRule.onNodeWithTag(STATE_SCROLL_SPIKE_TAG).performSemanticsAction(
            SemanticsActions.ScrollBy,
        ) { action ->
            result = action(0f, dy)
        }
        assertTrue(result)
        composeRule.waitForIdle()
    }

    private fun charCenter(offset: Int): Offset {
        val contentCenter = controller.layoutResult!!.getBoundingBox(offset).center
        return contentCenter - Offset(0f, controller.scrollState.value.toFloat())
    }

    private fun dragGlobal(start: Offset, end: Offset) {
        val node = composeRule.onNodeWithTag(STATE_SCROLL_SPIKE_TAG).fetchSemanticsNode()
        val location = IntArray(2)
        composeRule.activity.window.decorView.getLocationOnScreen(location)
        val textOrigin = Offset(
            location[0] + node.boundsInRoot.left,
            location[1] + node.boundsInRoot.top,
        )
        val downAt = textOrigin + start
        val upAt = textOrigin + end
        val command = "input touchscreen swipe ${downAt.x.toInt()} ${downAt.y.toInt()} " +
            "${upAt.x.toInt()} ${upAt.y.toInt()} 500"
        ParcelFileDescriptor.AutoCloseInputStream(
            InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command),
        ).use { it.readBytes() }
    }

    private fun assertRealHandleDrag(label: String) {
        androidx.test.espresso.Espresso.closeSoftKeyboard()
        SystemClock.sleep(300)
        val target = controller.visibleOffsetNearViewport(6)
        composeRule.onNodeWithTag(STATE_SCROLL_SPIKE_TAG).performTouchInput {
            longClick(charCenter(target))
        }
        composeRule.waitForIdle()
        SystemClock.sleep(200)
        val beforeSelection = controller.state.selection
        assertFalse("$label: long-click did not create selection", beforeSelection.collapsed)
        val cursor = controller.layoutResult!!.getCursorRect(beforeSelection.end)
        val handleOffset = composeRule.density.run { 2.dp.toPx() }
        val handle = Offset(
            cursor.center.x + handleOffset,
            cursor.bottom - controller.scrollState.value + handleOffset,
        )
        val selectionLine = controller.layoutResult!!.getLineForOffset(beforeSelection.end)
        val dragTargetOffset = (beforeSelection.end + 8).coerceAtMost(
            controller.layoutResult!!.getLineEnd(selectionLine),
        )
        dragGlobal(handle, charCenter(dragTargetOffset))
        composeRule.waitForIdle()
        composeRule.runOnUiThread { controller.syncPublicState() }
        val afterSelection = controller.state.selection
        assertNotEquals("$label: real handle drag did not change selection", beforeSelection, afterSelection)
        assertFalse("$label: drag collapsed selection", afterSelection.collapsed)
        assertEquals("$label: fixed selection edge moved", beforeSelection.start, afterSelection.start)
        // Long-click starts word-selection mode, so Compose snaps the dragged edge to
        // the target word boundary rather than an arbitrary intra-word caret.
        val expectedDraggedEdge = controller.layoutResult!!.getWordBoundary(dragTargetOffset).end
        assertEquals("$label: wrong dragged visible edge", expectedDraggedEdge, afterSelection.end)
        val expectedAbsoluteStart = controller.tokenController.visibleToSource(
            afterSelection.start,
            SpikeAffinity.START,
        )
        val expectedAbsoluteEnd = controller.tokenController.visibleToSource(
            afterSelection.end,
            SpikeAffinity.END,
        )
        assertNotNull(expectedAbsoluteStart)
        assertNotNull(expectedAbsoluteEnd)
        assertEquals(
            "$label: wrong canonical source selection",
            TextRange(expectedAbsoluteStart!!, expectedAbsoluteEnd!!),
            controller.tokenController.absoluteSelection,
        )
        assertEquals(
            "$label: visible/source selection text differs",
            controller.state.text.substring(afterSelection.min, afterSelection.max),
            controller.source.substring(
                controller.tokenController.absoluteSelection.min,
                controller.tokenController.absoluteSelection.max,
            ),
        )
    }

    private fun assertRetainedSelectionAcrossShifts(reversed: Boolean) {
        fun range(start: Int) = if (reversed) TextRange(start + 2, start) else TextRange(start, start + 2)
        fun assertDirection(selection: TextRange) {
            assertFalse(selection.collapsed)
            if (reversed) assertTrue(selection.start > selection.end) else assertTrue(selection.start < selection.end)
        }
        show()
        val connection = inputConnection()
        val start = controller.visibleOffsetNearViewport(6)
        composeRule.runOnUiThread {
            controller.state.edit { selection = range(start) }
            controller.syncPublicState()
        }
        scrollBy(10_000f)
        val beforeForward = controller.tokenController.absoluteSelection
        assertDirection(beforeForward)
        assertTrue(tryShiftAndAssertAnchor())
        assertEquals(beforeForward, controller.tokenController.absoluteSelection)

        val backwardStart = controller.visibleOffsetNearViewport(6)
        composeRule.runOnUiThread {
            controller.state.edit { selection = range(backwardStart) }
            controller.syncPublicState()
        }
        scrollBy(-10_000f)
        val beforeBackward = controller.tokenController.absoluteSelection
        assertDirection(beforeBackward)
        assertTrue(tryShiftAndAssertAnchor())
        assertEquals(beforeBackward, controller.tokenController.absoluteSelection)

        scrollBy(10_000f)
        val deferredStart = controller.visibleOffsetNearViewport(6)
        composeRule.runOnUiThread {
            controller.state.edit { selection = range(deferredStart) }
            controller.syncPublicState()
            assertTrue(connection.setComposingRegion(0, 1))
            controller.syncPublicState()
        }
        val beforeDeferred = controller.tokenController.absoluteSelection
        assertDirection(beforeDeferred)
        val shiftsBefore = controller.shiftCount
        assertFalse(controller.tryShiftWindow())
        composeRule.runOnUiThread {
            assertTrue(connection.finishComposingText())
            controller.syncPublicState()
        }
        composeRule.waitForIdle()
        assertEquals(shiftsBefore + 1, controller.shiftCount)
        assertEquals(beforeDeferred, controller.tokenController.absoluteSelection)
    }

    @Test
    fun stateChunkShifts_preserveForwardSelectionAcrossForwardBackwardAndDeferred() {
        assertRetainedSelectionAcrossShifts(reversed = false)
    }

    @Test
    fun stateChunkShifts_preserveReversedSelectionAcrossForwardBackwardAndDeferred() {
        assertRetainedSelectionAcrossShifts(reversed = true)
    }

    private fun assertOutsideChunkSelection_rejectsShiftInsteadOfRedirectingEdit(collapsed: Boolean) {
        show()
        val connection = inputConnection()
        val requested = if (collapsed) TextRange.Zero else TextRange(0, 2)
        composeRule.runOnUiThread {
            controller.state.edit { selection = requested }
            controller.syncPublicState()
        }
        scrollBy(10_000f)
        val beforeSource = controller.source
        val beforeAbsolute = controller.tokenController.absoluteSelection
        assertFalse(controller.tryShiftWindow())
        assertEquals(1, controller.selectionShiftRejectCount)
        assertEquals(0, controller.shiftCount)
        assertEquals(requested, controller.state.selection)
        assertEquals(beforeAbsolute, controller.tokenController.absoluteSelection)
        composeRule.runOnUiThread {
            assertTrue(connection.commitText("X", 1))
            controller.syncPublicState()
        }
        composeRule.waitForIdle()
        val expected = if (collapsed) "X" + beforeSource else "X" + beforeSource.substring(2)
        assertEquals(expected, controller.source)
        assertEquals(1, controller.undoCount)
        assertTrue(controller.source.contains("HIDDEN body line"))
    }

    @Test
    fun stateCollapsedSelectionOutsideNextChunk_shiftIsRejectedBeforeEditRedirection() {
        assertOutsideChunkSelection_rejectsShiftInsteadOfRedirectingEdit(collapsed = true)
    }

    @Test
    fun stateRegionOutsideNextChunk_shiftIsRejectedBeforeEditRedirection() {
        assertOutsideChunkSelection_rejectsShiftInsteadOfRedirectingEdit(collapsed = false)
    }

    @Test
    fun stateInternalScroll_chunkShiftThenRealHandleDrag_preservesProjectionAndAnchor() {
        val source = show()
        val connection = inputConnection()
        assertRealHandleDrag("initial positive control")
        composeRule.runOnUiThread {
            controller.state.edit { selection = TextRange.Zero }
            controller.syncPublicState()
        }
        composeRule.waitForIdle()
        val traceCountBeforeScroll = controller.tokenController.traces.count {
            it.base.text != it.candidate.text
        }
        var attempts = 0
        while (controller.forwardShiftCount < 3 && attempts++ < 60) {
            composeRule.onNodeWithTag(STATE_SCROLL_SPIKE_TAG).performTouchInput {
                swipeUp(durationMillis = 200)
            }
            composeRule.waitForIdle()
            tryShiftAndAssertAnchor(prepareRetainedCaret = true)
        }
        assertTrue("real swipes did not cross chunks: $controller", controller.forwardShiftCount >= 3)
        assertTrue(controller.singleFlightRejectCount >= 3)
        assertEquals(3, controller.counterScrollCount)

        scrollBy(10_000f)
        val retainedBeforeDefer = controller.visibleOffsetNearViewport(6)
        composeRule.runOnUiThread {
            controller.state.edit { selection = TextRange(retainedBeforeDefer) }
            controller.syncPublicState()
            assertTrue(connection.setComposingRegion(0, 1))
            controller.syncPublicState()
        }
        val shiftsBeforeDefer = controller.shiftCount
        val counterScrollsBeforeDefer = controller.counterScrollCount
        val anchorBeforeDefer = controller.currentAnchor()
        assertNotNull(anchorBeforeDefer)
        assertFalse(controller.tryShiftWindow())
        assertEquals(shiftsBeforeDefer, controller.shiftCount)
        assertEquals(1, controller.deferredShiftCount)
        composeRule.runOnUiThread {
            assertTrue(connection.finishComposingText())
            controller.syncPublicState()
        }
        composeRule.waitForIdle()
        assertEquals("saved deferred request must resume once", shiftsBeforeDefer + 1, controller.shiftCount)
        assertEquals(
            "deferred request must counter-scroll on its new layout",
            counterScrollsBeforeDefer + 1,
            controller.counterScrollCount,
        )
        val anchorAfterDefer = controller.currentAnchor()
        assertNotNull(anchorAfterDefer)
        assertEquals(anchorBeforeDefer!!.sourceOffset, anchorAfterDefer!!.sourceOffset)
        assertEquals(anchorBeforeDefer.offsetWithinLine, anchorAfterDefer.offsetWithinLine, 2f)

        attempts = 0
        while (controller.backwardShiftCount < 1 && attempts++ < 60) {
            composeRule.onNodeWithTag(STATE_SCROLL_SPIKE_TAG).performTouchInput {
                swipeDown(durationMillis = 200)
            }
            composeRule.waitForIdle()
            tryShiftAndAssertAnchor(prepareRetainedCaret = true)
        }
        assertEquals(1, controller.backwardShiftCount)
        assertEquals(source, controller.source)
        assertFalse(controller.dirty)
        assertEquals(0, controller.undoCount)

        assertRealHandleDrag("after chunk shifts")
        assertEquals(source, controller.source)
        assertFalse(controller.dirty)
        assertEquals(0, controller.undoCount)

        val node = composeRule.onNodeWithTag(STATE_SCROLL_SPIKE_TAG).fetchSemanticsNode()
        val inputText = node.config[SemanticsProperties.InputText].text
        assertEquals(controller.state.text.toString(), inputText)
        assertEquals(inputText, node.config[SemanticsProperties.FillableData].textValue?.toString())
        assertFalse(inputText.contains("HIDDEN body line"))
        assertTrue(controller.source.contains("HIDDEN body line"))
        assertEquals(
            "view-only reissue must not create user edits",
            traceCountBeforeScroll,
            controller.tokenController.traces.count { it.base.text != it.candidate.text },
        )
    }
}
