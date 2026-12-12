package com.example.andromacs.feature.editor.spike

import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val STATE_TOKEN_SPIKE_TAG = "state-token-projection-spike-field"

internal enum class StateSpikePublicOrigin {
    INPUT_TRANSFORMATION,
    EXTERNAL_OBSERVER,
}

internal enum class StateSpikeDecision {
    Accept,
    RejectStale,
    RevealReject,
}

internal data class StateSpikeToken(
    val bufferIdentity: String = "state-spike-buffer",
    val editCount: Int,
    val projectionVersion: Int,
)

internal data class StateSpikeValue(
    val text: String,
    val selection: TextRange,
)

internal data class StateSpikeCandidate(
    val issued: StateSpikeToken,
    val base: StateSpikeValue,
    val candidate: StateSpikeValue,
)

internal data class StateSpikeTrace(
    val issued: StateSpikeToken,
    val current: StateSpikeToken,
    val origin: StateSpikePublicOrigin,
    val base: StateSpikeValue,
    val candidate: StateSpikeValue,
    val decision: StateSpikeDecision,
)

/** Minimal public-origin feasibility model, deliberately not a full projection port. */
internal class StateTokenProjectionSpikeController(
    initialSource: String = "* Head\nSECRET\nbody\n* Tail\n",
    initialRanges: List<Pair<Int, Int>> = listOf(0 to 7, 14 to 26),
) {
    private var projection = projectionFor(initialSource, initialRanges)
    private var currentToken = StateSpikeToken(editCount = 0, projectionVersion = 0)
    private var previousComposition: TextRange? = null
    private var transformationDepth = 0

    val state = TextFieldState(projection.visibleText, TextRange.Zero)
    private var currentBase = StateSpikeValue(state.text.toString(), state.selection)

    var source: String = initialSource
        private set
    var editCount: Int = 0
        private set
    var dirty: Boolean = false
        private set
    var undoCount: Int = 0
        private set
    var staleCount: Int = 0
        private set
    var rejectCount: Int = 0
        private set
    var absoluteSelection: TextRange = TextRange.Zero
        private set
    val traces = mutableListOf<StateSpikeTrace>()

    val inputTransformation = InputTransformation {
        val base = StateSpikeValue(originalText.toString(), originalSelection)
        val candidate = StateSpikeValue(asCharSequence().toString(), selection)
        // State supplies the actual immediately preceding value for every command. Unlike
        // legacy onValueChange, no token is captured by a Composition-scoped lambda.
        val issued = if (base == currentBase) currentToken else INVALID_STATE_TOKEN
        transformationDepth++
        val decision = try {
            decide(issued, currentPublicOrigin(), base, candidate)
        } finally {
            transformationDepth--
        }
        if (decision != StateSpikeDecision.Accept) revertAllChanges()
    }

    fun precomputeCandidate(replacement: String): StateSpikeCandidate {
        val selection = currentBase.selection
        val text = currentBase.text.replaceRange(selection.min, selection.max, replacement)
        return StateSpikeCandidate(
            issued = currentToken,
            base = currentBase,
            candidate = StateSpikeValue(text, TextRange(selection.min + replacement.length)),
        )
    }

    fun deliverPrecomputed(precomputed: StateSpikeCandidate): StateSpikeDecision = decide(
        issued = precomputed.issued,
        origin = currentPublicOrigin(),
        base = precomputed.base,
        candidate = precomputed.candidate,
    )

    /** Reads only public TextFieldState properties; safe to call repeatedly in one UI batch. */
    fun syncPublicState() {
        val value = StateSpikeValue(state.text.toString(), state.selection)
        check(value.text == projection.visibleText) {
            "Unsupported external text mutation: ${value.text.length} vs ${projection.visibleText.length}"
        }
        val composition = state.composition
        if (previousComposition != null && composition == null) {
            currentToken = currentToken.copy(projectionVersion = currentToken.projectionVersion + 1)
            projection = projection.copy(version = currentToken.projectionVersion)
        }
        currentBase = value
        absoluteSelection = absoluteSelection(value.selection)
        previousComposition = composition
    }

    private fun currentPublicOrigin(): StateSpikePublicOrigin =
        if (transformationDepth > 0) {
            StateSpikePublicOrigin.INPUT_TRANSFORMATION
        } else {
            StateSpikePublicOrigin.EXTERNAL_OBSERVER
        }

    private fun decide(
        issued: StateSpikeToken,
        origin: StateSpikePublicOrigin,
        base: StateSpikeValue,
        candidate: StateSpikeValue,
    ): StateSpikeDecision {
        val decision = when {
            origin != StateSpikePublicOrigin.INPUT_TRANSFORMATION -> StateSpikeDecision.RejectStale
            issued != currentToken || base != currentBase -> StateSpikeDecision.RejectStale
            base.text != projection.visibleText -> StateSpikeDecision.RejectStale
            else -> compileVisibleEdit(base, candidate)
        }
        traces += StateSpikeTrace(issued, currentToken, origin, base, candidate, decision)
        when (decision) {
            StateSpikeDecision.Accept -> Unit
            StateSpikeDecision.RejectStale -> staleCount++
            StateSpikeDecision.RevealReject -> rejectCount++
        }
        return decision
    }

    private fun compileVisibleEdit(
        base: StateSpikeValue,
        candidate: StateSpikeValue,
    ): StateSpikeDecision {
        val oldText = base.text
        val newText = candidate.text
        val prefix = oldText.commonPrefixWith(newText).length
        val maxSuffix = minOf(oldText.length, newText.length) - prefix
        val suffix = oldText.commonSuffixWith(newText).length.coerceAtMost(maxSuffix)
        val oldStart = prefix
        val oldEnd = oldText.length - suffix
        if (oldStart == oldEnd && oldEnd == newText.length - suffix) {
            absoluteSelection = absoluteSelection(candidate.selection)
            currentBase = candidate
            return StateSpikeDecision.Accept
        }
        val editedRun = projection.sourceRunAtVisible(oldStart, SpikeAffinity.START)
            ?: return StateSpikeDecision.RevealReject
        if (oldStart < editedRun.visibleStart || oldEnd > editedRun.visibleEndExclusive) {
            return StateSpikeDecision.RevealReject
        }
        val sourceStart = projection.visibleToSource(oldStart, SpikeAffinity.START)
            ?: return StateSpikeDecision.RevealReject
        val sourceEnd = projection.visibleToSource(oldEnd, SpikeAffinity.END)
            ?: return StateSpikeDecision.RevealReject
        val replacement = newText.substring(prefix, newText.length - suffix)
        val delta = replacement.length - (oldEnd - oldStart)
        val nextRanges = projection.runs.map { run ->
            when {
                run.sourceStart == editedRun.sourceStart ->
                    run.sourceStart to run.sourceEndExclusive + delta
                run.sourceStart >= editedRun.sourceEndExclusive ->
                    run.sourceStart + delta to run.sourceEndExclusive + delta
                else -> run.sourceStart to run.sourceEndExclusive
            }
        }
        source = source.replaceRange(sourceStart, sourceEnd, replacement)
        editCount++
        dirty = true
        undoCount++
        currentToken = StateSpikeToken(
            editCount = editCount,
            projectionVersion = currentToken.projectionVersion + 1,
        )
        projection = projectionFor(
            source,
            nextRanges,
            editCount = editCount,
            version = currentToken.projectionVersion,
        )
        check(candidate.text == projection.visibleText)
        currentBase = candidate
        absoluteSelection = absoluteSelection(candidate.selection)
        return StateSpikeDecision.Accept
    }

    private fun absoluteSelection(selection: TextRange): TextRange {
        val start = projection.visibleToSource(selection.min, SpikeAffinity.START)
            ?: absoluteSelection.min
        val end = projection.visibleToSource(selection.max, SpikeAffinity.END)
            ?: absoluteSelection.max
        return if (selection.start > selection.end) TextRange(end, start) else TextRange(start, end)
    }

    private fun projectionFor(
        text: String,
        ranges: List<Pair<Int, Int>>,
        editCount: Int = this.editCount,
        version: Int = 0,
    ): SpikeProjection {
        var visible = 0
        val runs = ranges.sortedBy { it.first }.map { range ->
            require(range.first >= 0 && range.second >= range.first && range.second <= text.length)
            SpikeSourceRun(range.first, range.second, visible).also {
                visible += range.second - range.first
            }
        }
        return SpikeProjection("state-spike-buffer", editCount, version, text, runs)
    }

    val visibleText: String get() = projection.visibleText
    val projectionVersion: Int get() = currentToken.projectionVersion

    fun visibleToSource(offset: Int, affinity: SpikeAffinity = SpikeAffinity.START): Int? =
        projection.visibleToSource(offset, affinity)

    fun sourceToVisible(offset: Int, affinity: SpikeAffinity = SpikeAffinity.START): Int? =
        projection.sourceToVisible(offset, affinity)

    /** Public state.edit reissue: view-only, no InputTransformation/user origin. */
    fun reissueVisibleWindow(ranges: List<Pair<Int, Int>>, selection: TextRange) {
        check(state.composition == null) { "Window reissue during composition must be deferred" }
        currentToken = currentToken.copy(projectionVersion = currentToken.projectionVersion + 1)
        projection = projectionFor(
            source,
            ranges,
            editCount = editCount,
            version = currentToken.projectionVersion,
        )
        state.edit {
            replace(0, length, projection.visibleText)
            this.selection = selection
        }
        currentBase = StateSpikeValue(state.text.toString(), state.selection)
        absoluteSelection = absoluteSelection(state.selection)
        previousComposition = null
    }

    private companion object {
        val INVALID_STATE_TOKEN = StateSpikeToken("invalid", -1, -1)
    }
}

@Composable
internal fun StateTokenProjectionSpikeContent(controller: StateTokenProjectionSpikeController) {
    BasicTextField(
        state = controller.state,
        inputTransformation = controller.inputTransformation,
        scrollState = rememberScrollState(),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = true),
        modifier = Modifier
            .fillMaxWidth()
            .height(220.dp)
            .testTag(STATE_TOKEN_SPIKE_TAG),
    )
}

@RunWith(AndroidJUnit4::class)
class StateTokenFeasibilitySpikeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var controller: StateTokenProjectionSpikeController

    @After
    fun closeSoftKeyboard() {
        runCatching { androidx.test.espresso.Espresso.closeSoftKeyboard() }
    }

    private fun show() {
        controller = StateTokenProjectionSpikeController()
        composeRule.setContent { StateTokenProjectionSpikeContent(controller) }
        composeRule.waitForIdle()
    }

    private fun select(selection: TextRange) {
        composeRule.runOnUiThread {
            controller.state.edit { this.selection = selection }
            controller.syncPublicState()
        }
    }

    private fun inputConnection(): InputConnection {
        val requestedSelection = controller.state.selection
        composeRule.onNodeWithTag(STATE_TOKEN_SPIKE_TAG).performClick()
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            controller.state.edit { selection = requestedSelection }
            controller.syncPublicState()
        }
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
        return connection
    }

    @Test
    fun stateSameFrameCommits_afterAcceptedEdit_areBothAccepted() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            assertTrue(connection.commitText("A", 1))
            assertTrue(connection.commitText("B", 1))
            controller.syncPublicState()
        }
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbABody\n* Tail\n", controller.source)
        assertEquals("* Head\nbABody\n* Tail\n", controller.state.text.toString())
        assertEquals(TextRange(10), controller.state.selection)
        assertEquals(2, controller.undoCount)
        assertEquals(0, controller.staleCount)
        val textEditTraces = controller.traces.filter { it.base.text != it.candidate.text }
        assertEquals(
            controller.traces.toString(),
            listOf(StateSpikeDecision.Accept, StateSpikeDecision.Accept),
            textEditTraces.map { it.decision },
        )
        assertEquals("* Head\nbAody\n* Tail\n", textEditTraces[1].base.text)
        assertTrue(controller.source.contains("SECRET"))
    }

    @Test
    fun stateSameFrameSelection_afterAcceptedEdit_isNotLost() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            assertTrue(connection.commitText("A", 1))
            assertTrue(connection.setSelection(8, 8))
            controller.syncPublicState()
        }
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbAody\n* Tail\n", controller.source)
        assertEquals(TextRange(8), controller.state.selection)
        assertEquals(TextRange(15), controller.absoluteSelection)
        assertEquals(1, controller.undoCount)
        assertEquals(0, controller.staleCount)
    }

    @Test
    fun stateSameFrameCommit_afterNoNetFinish_isAccepted() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        composeRule.runOnUiThread {
            assertTrue(connection.setComposingRegion(7, 11))
            controller.syncPublicState()
            assertTrue(connection.finishComposingText())
            controller.syncPublicState()
            assertTrue(connection.commitText("Z", 1))
            controller.syncPublicState()
        }
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbZody\n* Tail\n", controller.source)
        assertEquals(TextRange(9), controller.state.selection)
        assertEquals(1, controller.undoCount)
        assertEquals(0, controller.staleCount)
        assertEquals(StateSpikeDecision.Accept, controller.traces.last().decision)
        assertEquals(StateSpikePublicOrigin.INPUT_TRANSFORMATION, controller.traces.last().origin)
    }

    @Test
    fun statePrecomputedCandidate_afterNoNetFinish_isRejectedWithoutSourceMutation() {
        show()
        select(TextRange(8))
        val connection = inputConnection()
        lateinit var precomputed: StateSpikeCandidate
        lateinit var decision: StateSpikeDecision
        composeRule.runOnUiThread {
            assertTrue(connection.setComposingRegion(7, 11))
            controller.syncPublicState()
            precomputed = controller.precomputeCandidate("Z")
            assertTrue(connection.finishComposingText())
            controller.syncPublicState()
            decision = controller.deliverPrecomputed(precomputed)
        }
        composeRule.waitForIdle()
        assertEquals("* Head\nbZody\n* Tail\n", precomputed.candidate.text)
        assertEquals(StateSpikeDecision.RejectStale, decision)
        assertEquals(StateSpikePublicOrigin.EXTERNAL_OBSERVER, controller.traces.last().origin)
        assertEquals("* Head\nSECRET\nbody\n* Tail\n", controller.source)
        assertEquals("* Head\nbody\n* Tail\n", controller.state.text.toString())
        assertEquals(1, controller.staleCount)
        assertEquals(0, controller.undoCount)
        assertFalse(controller.dirty)
        assertTrue(controller.source.contains("SECRET"))
    }
}
