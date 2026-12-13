package com.example.andromacs.feature.editor

import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.ProjectedValue
import com.example.andromacs.core.editor.ProjectionSelection
import com.example.andromacs.core.editor.SourceRange
import org.junit.After
import org.junit.Rule
import org.junit.runner.RunWith

internal const val EDITOR_STATE_PROJECTION_TEST_TAG = "editor-state-projection-test"
internal const val EDITOR_STATE_PROJECTION_OTHER_FOCUS_TAG = "editor-state-projection-other-focus"
internal val EDITOR_STATE_PROJECTION_TEST_PAD = 16.dp

/** Test-only owner of a real [EditorBuffer] and its arbitrary visible ranges. */
class ProjectionTestHost(initial: String) : StateProjectionHost {
    var buffer = EditorBuffer.fromText(initial)
    var window: List<SourceRange>? = null
    val applied = mutableListOf<EditorBuffer.RangeEdit>()
    var reveals = 0

    override val source: CharSequence get() = buffer.editableTextView()
    override var editCount: Long = 0
    override val visibleRanges: List<SourceRange>
        get() = window ?: listOf(SourceRange(0, source.length))
    override var selection: ProjectionSelection = ProjectionSelection.point(0)
    override val fanOutActive = false

    override fun applySourceEdit(edit: EditorBuffer.RangeEdit) {
        buffer = buffer.replaceRanges(listOf(edit))
        editCount++
        applied += edit
    }

    override fun applyFanOut(edit: EditorBuffer.RangeEdit, selectionBefore: ProjectionSelection) = Unit

    override fun rangesToReveal(
        visible: List<SourceRange>,
        selection: ProjectionSelection,
    ): List<SourceRange> {
        reveals++
        window = null
        return visibleRanges
    }

    override fun onSelectionChanged(start: Int, end: Int) {
        selection = ProjectionSelection(start, end)
    }
}

/**
 * Production [StateVisibleProjectionAdapter] on a real public State text field.
 * Only the owner and the content scaffold are test code; admission, projection,
 * compilation and all field effects are production code.
 */
@Composable
internal fun EditorStateProjectionTestContent(
    adapter: StateVisibleProjectionAdapter,
    height: Dp = 240.dp,
    bottomPad: Dp = 0.dp,
    truncateLines: Boolean = false,
    onTextLayout: (TextLayoutResult?) -> Unit = {},
    onHorizontalScrollMax: (Int) -> Unit = {},
) {
    val hScroll = remember(adapter) { ScrollState(0) }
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
            .testTag(EDITOR_STATE_PROJECTION_TEST_TAG),
        decorator = { inner ->
            Box(
                Modifier.padding(
                    start = EDITOR_STATE_PROJECTION_TEST_PAD,
                    top = EDITOR_STATE_PROJECTION_TEST_PAD,
                    end = EDITOR_STATE_PROJECTION_TEST_PAD,
                    bottom = EDITOR_STATE_PROJECTION_TEST_PAD + bottomPad,
                ),
            ) {
                inner()
            }
        },
        onTextLayout = { onTextLayout(it()) },
    )
    LaunchedEffect(hScroll.maxValue) { onHorizontalScrollMax(hScroll.maxValue) }
}

/** Shared scaffold of the production State adapter tests (T-387, iteration 3). */
@RunWith(AndroidJUnit4::class)
abstract class EditorStateProjectionTestBase {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    protected var transformationCalls = 0
    protected var layout: TextLayoutResult? = null
    protected var hScrollMax = 0
    protected lateinit var host: ProjectionTestHost
    protected lateinit var adapter: StateVisibleProjectionAdapter

    protected fun projectionReady(): Boolean = ::adapter.isInitialized

    @After
    fun closeProjectionSoftKeyboard() {
        runCatching { Espresso.closeSoftKeyboard() }
        // Detach the State field while the test owner is still controlled; the
        // Activity teardown must not race a live text-field observer.
        runCatching { composeRule.setContent {} }
        composeRule.waitForIdle()
    }

    protected fun point(offset: Int) = ProjectionSelection.point(offset)

    protected fun show(
        text: String,
        initialSelection: ProjectionSelection = point(0),
        initialRanges: List<SourceRange>? = null,
        height: Dp = 240.dp,
        bottomPad: Dp = 0.dp,
        truncateLines: Boolean = false,
        withFocusTarget: Boolean = false,
    ) {
        host = ProjectionTestHost(text)
        host.window = initialRanges
        adapter = StateVisibleProjectionAdapter(host, "probe", host.visibleRanges, initialSelection)
        transformationCalls = 0
        layout = null
        hScrollMax = 0
        // Every command the platform brings through the transformation reaches the
        // adapter's admission: count them there.
        adapter.commandInterceptor = { _, _ ->
            transformationCalls++
            false
        }
        composeRule.setContent {
            if (withFocusTarget) {
                Column {
                    EditorStateProjectionTestContent(
                        adapter = adapter,
                        height = height,
                        bottomPad = bottomPad,
                        truncateLines = truncateLines,
                        onTextLayout = { layout = it },
                        onHorizontalScrollMax = { hScrollMax = it },
                    )
                    BasicTextField(
                        state = remember { TextFieldState("other") },
                        modifier = Modifier.testTag(EDITOR_STATE_PROJECTION_OTHER_FOCUS_TAG),
                    )
                }
            } else {
                EditorStateProjectionTestContent(
                    adapter = adapter,
                    height = height,
                    bottomPad = bottomPad,
                    truncateLines = truncateLines,
                    onTextLayout = { layout = it },
                    onHorizontalScrollMax = { hScrollMax = it },
                )
            }
        }
        composeRule.waitForIdle()
    }

    /** The real connection of the focused field; the caret is where the adapter has it. */
    protected fun inputConnection(): InputConnection {
        val requested = adapter.selection
        composeRule.onNodeWithTag(EDITOR_STATE_PROJECTION_TEST_TAG).performClick()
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

    protected fun onUiThread(block: () -> Unit) {
        composeRule.runOnUiThread { block() }
        composeRule.waitForIdle()
    }

    /**
     * An IME sequence, delivered as the platform does and observed at once:
     * every call and the observation of the field run on the main thread, in
     * one task. A composition is asserted only inside the block — with a real
     * IME attached, the platform may end a composition while the field is idle.
     */
    protected fun ime(block: InputConnection.() -> Unit) {
        val connection = checkNotNull(
            composeRule.runOnUiThread {
                composeRule.activity.currentFocus?.onCreateInputConnection(EditorInfo())
            },
        ) { "no InputConnection of the text field" }
        composeRule.runOnUiThread { connection.block() }
        composeRule.waitForIdle()
    }

    protected fun selectVisible(selection: TextRange) {
        onUiThread {
            // An explicit user/test selection is not an echo of an editor rewrite.
            adapter.forgetEchoes()
            adapter.state.edit { this.selection = selection }
            adapter.sync()
        }
    }

    protected fun requestVisibility(ranges: List<SourceRange>) {
        onUiThread {
            host.window = ranges
            adapter.syncVm()
        }
    }

    /** A candidate with no live InputTransformation origin: it must be rejected as stale. */
    protected fun precomputeCandidate(replacement: String): Pair<ProjectedValue, ProjectedValue> =
        composeRule.runOnUiThread {
            val base = ProjectedValue(adapter.text, ProjectionSelection(adapter.selection.start, adapter.selection.end))
            val selection = adapter.selection
            val candidate = ProjectedValue(
                adapter.text.replaceRange(selection.min, selection.max, replacement),
                ProjectionSelection.point(selection.min + replacement.length),
            )
            base to candidate
        }

    protected fun deliverPrecomputed(candidate: Pair<ProjectedValue, ProjectedValue>): Boolean =
        composeRule.runOnUiThread {
            adapter.admit(candidate.first, candidate.second)
        }
}
