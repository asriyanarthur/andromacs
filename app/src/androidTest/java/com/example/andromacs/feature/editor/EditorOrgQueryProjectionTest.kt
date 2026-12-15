package com.example.andromacs.feature.editor

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.example.andromacs.R
import com.example.andromacs.core.emacs.FakeEmacsEngine
import com.example.andromacs.core.emacs.OutlineItem
import com.example.andromacs.core.emacs.OutlineQueryResult
import org.junit.Assert.assertEquals
import org.junit.Test

/** Real-field coverage of `M-x org-query` → Emacs MATCH → the editable sparse projection. */
class EditorOrgQueryProjectionTest : EditorRouteImeTestBase() {

    private val cleanFlags = "-UUU:----F1"
    private val source = "* Alpha\nbody\n** Beta\nbody beta\n** Gamma\nbody gamma\n* Delta\nbody delta\n"

    @Test
    fun orgQueryShowsTheEngineSourceThenProjectsMatchesWithoutAnEdit() {
        val engine = FakeEmacsEngine()
        engine.enqueueSuccess(
            OutlineQueryResult(listOf(OutlineItem(startLine = 2, level = 2, title = "Beta"))),
        )
        setRouteContent(source, engine = { engine })

        runMx("org-query")
        composeRule.onNodeWithTag("editor-org-query-dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("editor-org-query-input").performTextInput("LEVEL=2")
        composeRule.onNodeWithTag("editor-org-query-run").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("editor-org-query-source").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-org-query-source").assertIsDisplayed()
        composeRule.onNodeWithTag("editor-org-query-close").performClick()

        waitText("* Alpha\n** Beta\n")
        assertFlags(cleanFlags)
        composeRule.onNodeWithTag("editor-undo").assertIsNotEnabled()
        assertEquals(1, engine.outlineQueryCalls)
        assertEquals("LEVEL=2", engine.lastOutlineQueryRequest?.query)
    }

    @Test
    fun orgQueryOnADirtyBufferExplainsSaveFirstWithoutCallingTheEngine() {
        val engine = FakeEmacsEngine()
        setRouteContent(source, engine = { engine })
        composeRule.onNodeWithTag("editor-text").performClick()
        pressKey(AndroidKeyEvent.KEYCODE_MOVE_END)
        ime { commitText("x", 1) }
        waitText(source + "x\n")

        runMx("org-query")

        composeRule.onNodeWithTag("editor-mx-message")
            .assertTextEquals(context.getString(R.string.editor_mx_save_first))
        composeRule.onNodeWithTag("editor-org-query-dialog").assertDoesNotExist()
        assertEquals(0, engine.outlineQueryCalls)
    }
}
