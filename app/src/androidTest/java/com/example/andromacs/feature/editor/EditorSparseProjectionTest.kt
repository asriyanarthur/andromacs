package com.example.andromacs.feature.editor

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * T-388 AC-2 (S-066 FR-4/FR-14): the sparse tree is the visibility of the one
 * buffer, and navigation to a hidden target is a targeted reveal.
 *
 * The fixture (lines 0–9):
 * ```
 * * Alpha          retained as the ancestor of Beta
 * body alpha       hidden
 * ** Beta          the match
 * body beta        hidden
 * * Gamma          hidden — revealed by a jump to its body
 * body gamma       hidden — the jump target
 * * Delta          a second range: stays hidden
 * body delta
 * * Epsilon        stays hidden
 * body epsilon
 * ```
 */
@RunWith(AndroidJUnit4::class)
class EditorSparseProjectionTest : EditorRouteImeTestBase() {

    private val text = "* Alpha\nbody alpha\n** Beta\nbody beta\n" +
        "* Gamma\nbody gamma\n* Delta\nbody delta\n* Epsilon\nbody epsilon\n"
    private val betaSparse = "* Alpha\n** Beta\n"
    private val gammaRevealed = "* Alpha\n** Beta\n* Gamma\nbody gamma\n"
    private val cleanFlags = "-UUU:----F1"
    private val dirtyFlags = "*UUU:----F1"

    /** The route with a save repository the test reads back. */
    private class CapturingSave : EditorSaveRepository {
        var bytes: ByteArray? = null

        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome {
            this.bytes = bytes
            return SaveOutcome.Saved(SaveSuccess(relativePath, FileFingerprint.of(bytes), 8L, false))
        }
    }

    private fun setRouteContent(text: String, save: EditorSaveRepository) {
        composeRule.setContent {
            AndromacsTheme {
                EditorRoute(
                    relativePath = "sparse.org",
                    repository = FakeRouteRepository(text),
                    saveRepository = save,
                    onBack = {},
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** M-x `org-match-sparse-tree` → the dialog → the query → run. */
    private fun runSparseQuery(query: String) {
        runMx("org-match-sparse-tree")
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("sparse-input").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("sparse-input").performTextInput(query)
        composeRule.onNodeWithTag("sparse-run").performClick()
    }

    private fun scrollByPx(dy: Float): Boolean {
        var result = false
        composeRule.onNodeWithTag("editor-text").performSemanticsAction(SemanticsActions.ScrollBy) { action ->
            result = action(0f, dy)
        }
        return result
    }

    /** The caret on the given visible line start: M-< then C-n per line. */
    private fun caretOnLine(line: Int) {
        emacsFocusAndHome()
        repeat(line) { pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON) }
    }

    @Test
    fun sparseQuery_keepsMatchesAndAncestors_onlyTheVisibilityChanges() {
        setRouteContent(text)

        runSparseQuery("Beta")

        waitText(betaSparse)
        assertFlags(cleanFlags)
        composeRule.onNodeWithTag("editor-undo").assertIsNotEnabled()
    }

    @Test
    fun tabAfterSparseFromAFarHiddenPointCyclesTheVisibleMatchInsteadOfEditingItsBody() {
        setRouteContent(text)
        caretOnLine(9) // body epsilon: after the last visible run, not on its joint
        runSparseQuery("Beta")
        waitText(betaSparse)

        pressKey(AndroidKeyEvent.KEYCODE_TAB)

        waitText("* Alpha\n** Beta\nbody beta\n")
        assertFlags(cleanFlags)
        composeRule.onNodeWithTag("editor-undo").assertIsNotEnabled()
    }

    @Test
    fun tabOnSparseMatch_revealsAndFoldsItsBodyWithoutClearingSparse() {
        setRouteContent(text)
        caretOnLine(2) // "** Beta" in the expanded source
        pressKey(AndroidKeyEvent.KEYCODE_TAB) // an existing fold with the «…» decoration
        runSparseQuery("Beta")
        waitText(betaSparse)
        caretOnLine(1) // "** Beta"

        pressKey(AndroidKeyEvent.KEYCODE_TAB)
        waitText("* Alpha\n** Beta\nbody beta\n")
        assertFlags(cleanFlags)
        composeRule.onNodeWithTag("editor-undo").assertIsNotEnabled()

        pressKey(AndroidKeyEvent.KEYCODE_TAB)
        waitText(betaSparse)
        assertFlags(cleanFlags)
        composeRule.onNodeWithTag("editor-undo").assertIsNotEnabled()
    }

    @Test
    fun noMatchQuery_showsACaretOnlyProjectionAndTheNotice() {
        setRouteContent(text)

        runSparseQuery("zzz-no-such-headline")

        // The banner explains the empty field; it is published with the visibility.
        awaitField("the no-matches banner is shown") {
            composeRule.onAllNodesWithTag("editor-sparse-no-matches").fetchSemanticsNodes().isNotEmpty()
        }
        waitText("")
        assertFlags(cleanFlags)
    }

    @Test
    fun blankQuery_clearsTheSparseTree() {
        setRouteContent(text)
        runSparseQuery("Beta")
        waitText(betaSparse)

        runSparseQuery("")

        waitText(text)
        assertFlags(cleanFlags)
    }

    @Test
    fun findMatchInsideAHiddenRange_revealsThatRangeOnly() {
        setFindRouteContent(text)
        runSparseQuery("Beta")
        waitText(betaSparse)

        // The find panel scans the WHOLE buffer (folding and sparse never limit
        // the search); its match on a hidden line is reached through the jump.
        runMx("isearch-forward")
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("editor-find-bar").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-find-input").performTextInput("body gamma")
        composeRule.onNodeWithTag("editor-find-count").assertTextEquals("1/1")

        waitText(gammaRevealed)
        // The jump target and its ancestor chain are visible; the second range
        // (Delta, Epsilon) stays hidden — no wholesale widening.
        assertFalse(editorText().contains("Delta"))
        assertFlags(cleanFlags)
        composeRule.onNodeWithTag("editor-undo").assertIsNotEnabled()
    }

    @Test
    fun orgCycleAfterIsearchHeadlineReveal_cyclesThatEntryWithoutClearingSparse() {
        setFindRouteContent(text)
        runSparseQuery("Beta")
        waitText(betaSparse)
        runMx("isearch-forward")
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("editor-find-bar").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-find-input").performTextInput("Gamma")
        val revealedHeadline = "* Alpha\n** Beta\n* Gamma\n"
        waitText(revealedHeadline)

        runMx("org-cycle")
        waitText(gammaRevealed)

        runMx("org-cycle")
        waitText(revealedHeadline)
        assertFlags(cleanFlags)
        composeRule.onNodeWithTag("editor-undo").assertIsNotEnabled()
    }

    @Test
    fun sparseWhileComposing_finishesComposingThenApplies() {
        setRouteContent(text)
        composeRule.onNodeWithTag("editor-text").performClick()
        composeRule.waitForIdle()
        val connection = inputConnection()
        composeRule.runOnUiThread { connection.setSelection(2, 2) } // inside the word "Alpha"
        composeRule.waitForIdle()
        assertEquals(TextRange(2, 2), editorSelection())
        ime { setComposingText("X", 1) }
        composeRule.waitForIdle()

        runSparseQuery("Beta")

        // The composing text was committed first — it is the ONE edit of the
        // session — and the sparse tree was applied to the committed buffer.
        waitText("* XAlpha\n** Beta\n")
        assertFlags(dirtyFlags)
        composeRule.onNodeWithTag("editor-undo").performClick()
        waitText(betaSparse)
    }

    @Test
    fun sparseWithActiveMc_leavesMcBeforeTheVisibility_noHiddenTargetSurvives() {
        setRouteContent(text)
        composeRule.onNodeWithTag("editor-text").performClick()
        composeRule.waitForIdle()
        caretOnLine(1)
        runMx("mc/mark-next-lines")
        composeRule.onNodeWithTag("editor-mc-modeline").assertTextEquals("mc:2")

        runSparseQuery("Beta")

        waitText(betaSparse)
        assertTrue(
            "mc mode must be left before the sparse tree applies",
            composeRule.onAllNodesWithTag("editor-mc-modeline").fetchSemanticsNodes().isEmpty(),
        )
        assertFlags(cleanFlags)
        // The next live key after the sparse tree is ONE visible edit: no
        // cursor survived inside a hidden line.
        ime { commitText("Y", 1) }
        waitTextContains("Y")
        assertEquals(1, editorText().count { it == 'Y' })
        assertFlags(dirtyFlags)
    }

    @Test
    fun typingAfterSparse_editsVisibleBytesOnly_saveWritesTheHiddenBytesIntact() {
        val save = CapturingSave()
        setRouteContent(text, save)
        runSparseQuery("Beta")
        waitText(betaSparse)
        composeRule.onNodeWithTag("editor-text").performClick()
        composeRule.waitForIdle()
        // The caret inside the visible word "Beta", between "Be" and "ta":
        // "* Alpha\n" is 8 chars, "** Be" ends at field offset 13.
        val connection = inputConnection()
        composeRule.runOnUiThread { connection.setSelection(13, 13) }
        composeRule.waitForIdle()
        assertEquals(TextRange(13, 13), editorSelection())

        ime { commitText("!", 1) }
        waitText("* Alpha\n** Be!ta\n")

        // Explicit save writes the WHOLE source: the edited visible line and
        // every hidden byte around it, no decoration, nothing lost.
        pressKey(AndroidKeyEvent.KEYCODE_X, AndroidKeyEvent.META_CTRL_ON)
        pressKey(AndroidKeyEvent.KEYCODE_S, AndroidKeyEvent.META_CTRL_ON)
        composeRule.waitUntil(5_000) { save.bytes != null }
        assertEquals(
            "* Alpha\nbody alpha\n** Be!ta\nbody beta\n" +
                "* Gamma\nbody gamma\n* Delta\nbody delta\n* Epsilon\nbody epsilon\n",
            save.bytes!!.toString(Charsets.UTF_8),
        )
        assertFlags(cleanFlags)
        waitText("* Alpha\n** Be!ta\n") // the sparse tree survives the save
    }

    @Test
    fun windowedSparse_scrollsPastTheFirstSourceWindowToEof() {
        val source = buildString {
            append("* Top\n")
            repeat(100) { append("body $it ${"x".repeat(24)}\n") }
            append("* Next\n")
            repeat(8000) { append("* line $it ${"x".repeat(20)}\n") }
        }
        setRouteContent(source, CapturingSave())
        runSparseQuery("line")
        composeRule.waitUntil(5_000) { editorText().contains("* line 0 ") }

        var steps = 0
        while (!editorText().contains("* line 7999 ") && steps++ < 120) {
            if (!scrollByPx(20_000f)) break
            composeRule.waitForIdle()
        }

        assertTrue("sparse projection must scroll to EOF", editorText().contains("* line 7999 "))
        assertFlags(cleanFlags)
    }
}
