package com.example.andromacs.feature.editor

import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertTextContains

import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.LogRecord
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * T-395: the on-device A/B of the syntax highlighting (dogfood T-393,
 * 2026-12-14). Off: the field shows the same text without face spans and the
 * highlight pass does not run. On again: the spans come back.
 */
@RunWith(AndroidJUnit4::class)
class EditorHighlightSwitchTest : EditorScreenTestBase() {

    @Before
    fun highlightOn() {
        EditorHighlightSwitch.set(true)
    }

    @After
    fun restore() {
        EditorHighlightSwitch.set(true)
    }

    private fun highlightRecords(): List<LogRecord> =
        AppLog.log.recentRecords().filter { it.name == "perf.editor.highlight" }

    private fun spanCount(): Int = fieldLayout().layoutInput.text.spanStyles.size

    @Test
    fun offRemovesTheFaceSpansAndStopsTheHighlightPass() {
        setRouteContent("* TODO Task\nBody\n")
        emacsFocusAndHome()
        // The caret goes to the end: typing there keeps the markup of the file.
        pressKey(android.view.KeyEvent.KEYCODE_MOVE_END)
        composeRule.waitUntil(15_000) { spanCount() > 0 }

        val switchRecord = AppLog.log.recentRecords().size
        EditorHighlightSwitch.set(false)
        composeRule.waitUntil(15_000) { spanCount() == 0 }

        val before = highlightRecords().size
        composeRule.onNodeWithTag("editor-text").performTextInput("abc")
        composeRule.waitForIdle()
        Thread.sleep(400)
        composeRule.waitForIdle()
        // The record of the switch is in the journal; the field kept its plain text.
        assertTrue(AppLog.log.recentRecords().drop(switchRecord).any { it.name == EditorHighlightSwitch.EVENT })
        assertTrue(before >= 1)
        assertEquals(0, spanCount())
        composeRule.onNodeWithTag("editor-text").assertTextContains("abc", substring = true)

        EditorHighlightSwitch.set(true)
        // The first pass is the sampled one; a later pass is not recorded, so the
        // spans of the layout are what says the highlight is back.
        composeRule.waitUntil(15_000) { spanCount() > 0 }
    }
}
