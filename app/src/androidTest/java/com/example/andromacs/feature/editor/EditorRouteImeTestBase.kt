package com.example.andromacs.feature.editor

import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.LogFormatter
import org.junit.runner.RunWith

/**
 * [EditorScreenTestBase] on a hosting Activity (T-388): for the tests that
 * drive the real `InputConnection` of the editor field — composing sessions
 * and same-frame commands, the mandatory order of ADR-0027 §4 (finish
 * composing → leave MC → apply visibility). The IME helpers mirror
 * `EditorStateProjectionTestBase`; the route helpers come from the base.
 */
@RunWith(AndroidJUnit4::class)
abstract class EditorRouteImeTestBase :
    EditorScreenTestBase(ruleFactory = { createAndroidComposeRule<ComponentActivity>() }) {

    private val activityRule: AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>
        get() = composeRule as AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>

    protected val activity: ComponentActivity get() = activityRule.activity

    /** The live connection of the focused field; the caret is where the adapter has it. */
    protected fun inputConnection(): InputConnection = composeRule.runOnUiThread {
        checkNotNull(activity.currentFocus ?: activity.window.decorView.findFocus())
            .onCreateInputConnection(EditorInfo())
    }

    /**
     * An IME sequence, delivered as the platform does: every call and the
     * observation of the field run on the main thread. A composition is
     * asserted only inside the block — with a real IME attached, the platform
     * may end a composition while the field is idle.
     */
    protected fun ime(block: InputConnection.() -> Unit) {
        val connection = inputConnection()
        composeRule.runOnUiThread { connection.block() }
        composeRule.waitForIdle()
    }

    /** Puts the caret of the field on the visible [offset] (field coordinates). */
    protected fun InputConnection.caret(offset: Int) {
        composeRule.runOnUiThread { setSelection(offset, offset) }
        composeRule.waitForIdle()
    }

    /** The text the field shows: the visible projection, never the hidden source bytes. */
    protected fun editorText(): String {
        val config = composeRule.onNodeWithTag("editor-text").fetchSemanticsNode().config
        return if (config.contains(SemanticsProperties.Text)) {
            config[SemanticsProperties.Text].joinToString("\n") { it.text }
        } else {
            config.getOrElse(SemanticsProperties.EditableText) { AnnotatedString("") }.text
        }
    }

    /** Caret/selection of the field in field coordinates. */
    protected fun editorSelection(): TextRange =
        composeRule.onNodeWithTag("editor-text").fetchSemanticsNode()
            .config[SemanticsProperties.TextSelectionRange]

    /** Waits for a field state; a timeout names the actual text, selection and flags. */
    protected fun awaitField(description: String, condition: () -> Boolean) {
        try {
            composeRule.waitUntil(timeoutMillis = 5_000, conditionDescription = description, condition = condition)
        } catch (timeout: ComposeTimeoutException) {
            // The actual field state names the defect: no second run to see it.
            val flags = composeRule.onAllNodesWithTag("editor-status-flags", useUnmergedTree = true)
                .fetchSemanticsNodes().firstOrNull()
                ?.config?.getOrElse(SemanticsProperties.Text) { emptyList() }?.joinToString { it.text }
            val journal = AppLog.log.recentRecords().takeLast(30).joinToString(" | ") { LogFormatter.format(it) }
            throw AssertionError(
                "$description did not hold; actual field text ${editorText().escapeForLog()}, " +
                    "selection ${editorSelection()}, flags $flags; journal: $journal",
                timeout,
            )
        }
    }

    protected fun waitText(expected: String) {
        awaitField("field text == ${expected.escapeForLog()}") { editorText() == expected }
        composeRule.onNodeWithTag("editor-text").assertTextEquals(expected)
    }

    /** The text comes to contain [fragment] (a caret position the test does not pin). */
    protected fun waitTextContains(fragment: String) {
        awaitField("field text contains ${fragment.escapeForLog()}") { fragment in editorText() }
    }

    /** The status flags line of the editor: first char `*` = dirty, `-` = clean. */
    protected fun assertFlags(expected: String) {
        composeRule.onNodeWithTag("editor-status-flags", useUnmergedTree = true).assertTextEquals(expected)
    }

    private fun String.escapeForLog(): String = replace("\n", "\\n")

    /** M-x → the command by id (the palette filters as the user types). */
    protected fun runMx(id: String) {
        composeRule.onNodeWithTag("editor-mx-fab").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("mx-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mx-input").performTextInput(id)
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("mx-item-$id", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mx-item-$id", useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("mx-sheet").fetchSemanticsNodes().isEmpty()
        }
    }
}
