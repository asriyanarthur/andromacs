package com.example.andromacs.feature.editor

import android.content.ClipData
import android.content.ClipboardManager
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
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.R
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.ui.theme.AndromacsTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * T-388 AC-5 (S-066 FR-4/FR-5/FR-6/FR-13, ADR-0027 §5) on the real field:
 * the region commands use the canonical source range, an ordinary delete
 * that meets hidden bytes reveals and is refused, the explicit Org commands
 * are the only way to delete or move a subtree, properties edit the live
 * buffer, and `org-open-at-point` reaches a folded target.
 */
@RunWith(AndroidJUnit4::class)
class EditorStructuralEditTest : EditorRouteImeTestBase() {

    private val cleanFlags = "-UUU:----F1"
    private val dirtyFlags = "*UUU:----F1"

    /** Lines 0–6; Alpha [0, 5) owns the SECRET line and the child Beta. */
    private val text = "* Alpha\nbody alpha\nSECRET LINE\n** Beta\nbody beta\n* Gamma\nbody gamma\n"
    private val alphaFolded = "* Alpha\n* Gamma\nbody gamma\n"

    private fun clipboardText(): String? {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip ?: return null
        if (clip.itemCount == 0) return null
        return clip.getItemAt(0).coerceToText(context).toString()
    }

    private fun setClipboard(value: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("test", value))
    }

    private fun clearClipboard() = setClipboard("")

    /** The caret on the given visible line start: click, M-<, then C-n per line. */
    private fun caretOnLine(line: Int) {
        composeRule.onNodeWithTag("editor-text").performClick()
        composeRule.waitForIdle()
        emacsFocusAndHome()
        repeat(line) { pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON) }
    }

    private fun ctrlChord(key: Int) = pressKey(key, AndroidKeyEvent.META_CTRL_ON)

    @Test
    fun canonicalCopyThroughTheFoldJoint_copiesTheHiddenBytesAndNothingElse() {
        clearClipboard()
        setRouteContent(text)
        caretOnLine(0)
        pressKey(AndroidKeyEvent.KEYCODE_TAB)
        waitText(alphaFolded)

        // Region from the start of the headline to the start of "* Gamma":
        // what the field shows spans the fold joint.
        pressKey(AndroidKeyEvent.KEYCODE_SPACE, AndroidKeyEvent.META_CTRL_ON) // C-SPC: mark
        pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON) // point: "* Gamma"
        pressKey(AndroidKeyEvent.KEYCODE_W, AndroidKeyEvent.META_ALT_ON) // M-w

        // Byte for byte the canonical source range: the hidden SECRET line and
        // the child included, the «…» decoration never (ADR-0027 §5).
        assertEquals("* Alpha\nbody alpha\nSECRET LINE\n** Beta\nbody beta\n", clipboardText())
        // The copy itself changed nothing: no edit, no undo, the fold stands.
        waitText(alphaFolded)
        assertFlags(cleanFlags)
        composeRule.onNodeWithTag("editor-undo").assertIsNotEnabled()
    }

    @Test
    fun deleteAcrossTheFoldJoint_revealsAndIsRefused_thenTheRetryWorks() {
        setRouteContent(text)
        caretOnLine(0)
        pressKey(AndroidKeyEvent.KEYCODE_TAB)
        waitText(alphaFolded)

        // From inside "* Alpha" into "* Gamma": a non-empty range that meets hidden bytes.
        composeRule.onNodeWithTag("editor-text").performSemanticsAction(SemanticsActions.SetSelection) {
            it(5, 11, false)
        }
        composeRule.waitForIdle()
        // A cut of that selection, as the IME brings it (an empty commit replaces the selection).
        ime { commitText("", 1) }

        // Refused before any mutation: the source is exactly what it was (the
        // fold is revealed so the user sees what the selection really covers),
        // and the canonical selection is kept for the retry.
        waitText(text)
        assertEquals(TextRange(5, 52), editorSelection())
        assertFlags(cleanFlags)
        composeRule.onNodeWithTag("editor-undo").assertIsNotEnabled()

        // The explicit retry edits the now visible canonical range: the text
        // before source offset 5 ("* Alp") and from "* G|amma" on.
        ime { commitText("", 1) }
        waitText("* Alpamma\nbody gamma\n")
        assertFlags(dirtyFlags)
    }

    @Test
    fun ctrlXNarrowAndWiden_areThePaletteCommands() {
        setRouteContent(text)
        caretOnLine(0)

        // `C-x n s`: narrow to the subtree of Alpha.
        ctrlChord(AndroidKeyEvent.KEYCODE_X)
        pressKey(AndroidKeyEvent.KEYCODE_N)
        pressKey(AndroidKeyEvent.KEYCODE_S)
        waitText("* Alpha\nbody alpha\nSECRET LINE\n** Beta\nbody beta\n")
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("editor-narrow-banner", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }

        // `C-x n w`: back to the whole file.
        ctrlChord(AndroidKeyEvent.KEYCODE_X)
        pressKey(AndroidKeyEvent.KEYCODE_N)
        pressKey(AndroidKeyEvent.KEYCODE_W)
        waitText(text)
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("editor-narrow-banner", useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        }
        assertFlags(cleanFlags)
    }

    @Test
    fun orgSetProperty_editsTheLiveBuffer_oneUndo_dirtyAllowed() {
        setRouteContent(text)
        caretOnLine(1) // the body of Alpha
        // The buffer is dirty when the command runs.
        ime { commitText("!", 1) }
        val dirty = text.replace("body alpha", "!body alpha")
        waitText(dirty)

        runMx("org-set-property")
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("property-key").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("property-key").performTextInput("Effort")
        composeRule.onNodeWithTag("property-value").performTextInput("2:00")
        composeRule.onNodeWithTag("property-run").performClick()

        val withDrawer = dirty.replace("* Alpha\n", "* Alpha\n:PROPERTIES:\n:Effort: 2:00\n:END:\n")
        waitText(withDrawer)
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("property-key").fetchSemanticsNodes().isEmpty()
        }
        assertFlags(dirtyFlags)
        // ONE undo step: the drawer goes, the earlier dirty edit stays.
        composeRule.onNodeWithTag("editor-undo").performClick()
        waitText(dirty)
        assertFlags(dirtyFlags)
    }

    @Test
    fun orgSetProperty_aRefusalIsInline_andTheBufferStays() {
        setRouteContent(text)
        caretOnLine(1)

        runMx("org-set-property")
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("property-key").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("property-key").performTextInput("not a key")
        composeRule.onNodeWithTag("property-value").performTextInput("x")
        composeRule.onNodeWithTag("property-run").performClick()

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("property-error").fetchSemanticsNodes().isNotEmpty()
        }
        assertFlags(cleanFlags)
        composeRule.onNodeWithTag("property-cancel").performClick()
        waitText(text)
    }

    @Test
    fun orgCopySubtree_publishesTheKill_soYankDoesNotImportStaleClipboardText() {
        setRouteContent(text)
        setClipboard("STALE INTERPROGRAM TEXT")
        caretOnLine(3) // "** Beta"

        runMx("org-copy-subtree")

        // Like M-w, explicit Org copy publishes its canonical kill to the
        // system clipboard; otherwise C-y would import the stale external text.
        assertEquals("** Beta\nbody beta\n", clipboardText())

        runMx("yank")
        waitText(
            "* Alpha\nbody alpha\nSECRET LINE\n" +
                "** Beta\nbody beta\n** Beta\nbody beta\n* Gamma\nbody gamma\n",
        )
        assertFlags(dirtyFlags)
        composeRule.onNodeWithTag("editor-undo").performClick()
        waitText(text)
    }

    @Test
    fun staleCopyResultDoesNotReplaceTheSystemClipboard() {
        val gate = CompletableDeferred<Unit>()
        val binding = OrgStructuralBinding(
            cut = { OrgSubtreeResult.NO_HEADLINE },
            copy = {
                gate.await()
                OrgSubtreeResult.STALE_PARSE
            },
            move = { _, _ -> OrgSubtreeResult.NO_SIBLING },
            setProperty = { _, _, _ -> MxSetPropertyResult.NO_HEADLINE },
            killRingHead = { "NEW KILL" },
        )
        setClipboard("STALE")
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(EditorBuffer.fromText(text)),
                    orgStructural = binding,
                )
            }
        }

        runMx("org-copy-subtree")
        gate.complete(Unit)

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("editor-mx-message").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-mx-message")
            .assertTextEquals(context.getString(R.string.editor_org_stale_parse))
        assertEquals("STALE", clipboardText())
        waitText(text)
    }

    @Test
    fun orgCutSubtree_onAFoldedHeadline_oneUndo_thePointOnTheNextHeadline() {
        clearClipboard()
        setRouteContent(text)
        caretOnLine(0)
        pressKey(AndroidKeyEvent.KEYCODE_TAB)
        waitText(alphaFolded)

        runMx("org-cut-subtree")

        assertEquals("* Alpha\nbody alpha\nSECRET LINE\n** Beta\nbody beta\n", clipboardText())
        waitText("* Gamma\nbody gamma\n")
        assertFlags(dirtyFlags)
        // Point: the next surviving headline took the place of the cut one.
        assertEquals(TextRange(0, 0), editorSelection())
        // One undo returns the subtree — unfolded, the fold is no undo step.
        composeRule.onNodeWithTag("editor-undo").performClick()
        waitText(text)
    }

    @Test
    fun orgMoveSubtree_swapsWithTheSibling_thePointFollows() {
        val roots = "* One\nbody one\n* Two\nbody two\n* Three\nbody three\n"
        setRouteContent(roots)
        caretOnLine(2) // "* Two"

        runMx("org-move-subtree-down")

        val moved = "* One\nbody one\n* Three\nbody three\n* Two\nbody two\n"
        waitText(moved)
        assertEquals("* One\nbody one\n* Three\nbody three\n".length, editorSelection().start)
        assertFlags(dirtyFlags)
        composeRule.onNodeWithTag("editor-undo").performClick()
        waitText(roots)

        // Nothing to swap with at the bottom edge: explained, nothing changes.
        caretOnLine(4)
        runMx("org-move-subtree-down")
        composeRule.onNodeWithTag("editor-mx-message").assertExists()
        waitText(roots)
        assertFlags(cleanFlags)
    }

    @Test
    fun orgOpenAtPoint_toAFoldedHeadline_revealsItAndMovesThePoint() {
        val linked = "* Alpha\nsee [[*Delta]]\n* Gamma\nbody gamma\n** Delta\nbody delta\n"
        setRouteContent(linked)
        // Fold Gamma (Delta is hidden), then put the caret inside the link.
        caretOnLine(2)
        pressKey(AndroidKeyEvent.KEYCODE_TAB)
        waitText("* Alpha\nsee [[*Delta]]\n* Gamma\n")
        caretOnLine(1)
        repeat(6) { ctrlChord(AndroidKeyEvent.KEYCODE_F) } // line 1 starts at 8: "see [[*|Delta]]"
        assertEquals(TextRange(14, 14), editorSelection())

        runMx("org-open-at-point")

        // The targeted reveal: the whole chain to the target is visible, the
        // point is on the headline the link names ("** Delta" starts at 8 +
        // 15 + 8 + 11); no edit.
        waitText(linked)
        assertEquals(42, editorSelection().start)
        assertFlags(cleanFlags)
        composeRule.onNodeWithTag("editor-undo").assertIsNotEnabled()
    }

    @Test
    fun orgOpenAtPoint_anExternalLink_isShownAndCopied_neverOpened() {
        clearClipboard()
        val linked = "* Alpha\nsee [[https://example.com/x][site]]\n"
        setRouteContent(linked)
        caretOnLine(1)
        repeat(6) { ctrlChord(AndroidKeyEvent.KEYCODE_F) } // "see [[h|ttps…"

        runMx("org-open-at-point")

        // The dialog explains and offers the address; no navigation, no edit.
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("editor-link-copy").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-link-copy").performClick()
        composeRule.waitUntil(5_000) { clipboardText() == "https://example.com/x" }
        waitText(linked)
        assertFlags(cleanFlags)
        composeRule.onNodeWithTag("editor-undo").assertIsNotEnabled()
    }

    @Test
    fun orgOpenAtPoint_withoutALink_explainsAndChangesNothing() {
        clearClipboard()
        val linked = "* Alpha\nsee [[https://example.com/x][site]]\n"
        setRouteContent(linked)
        caretOnLine(0) // the headline: no link here

        runMx("org-open-at-point")

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("editor-link-dialog").fetchSemanticsNodes().isNotEmpty()
        }
        // An explanation has nothing to copy.
        assertTrue(composeRule.onAllNodesWithTag("editor-link-copy").fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag("editor-link-close").performClick()
        waitText(linked)
        assertFlags(cleanFlags)
    }
}
