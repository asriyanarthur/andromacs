package com.example.andromacs.feature.editor

import android.view.inputmethod.EditorInfo
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.LogRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * T-393: the journal of a typing session in the production editor route. The
 * records are what the owner's next log shows: what a typed character cost on
 * the device the complaint comes from.
 */
@RunWith(AndroidJUnit4::class)
class EditorKeystrokeDiagnosticsTest : EditorScreenTestBase() {

    private fun records(name: String): List<LogRecord> =
        AppLog.log.recentRecords().filter { it.name == name }

    private fun LogRecord.number(attribute: String): Long = attributes.getValue(attribute).toLong()

    private fun type(ch: Char) {
        composeRule.onNodeWithTag("editor-text").performTextInput(ch.toString())
        composeRule.waitForIdle()
    }

    @Test
    fun typedCharactersAreSampledAsAKeystrokeRecordAndItsFrames() {
        setRouteContent("* TODO Task\nBody\n")
        emacsFocusAndHome()
        AppLog.log.clearRecent()

        repeat(20) { index -> type('a' + index) }
        // The frames of a keystroke are rendered after its sync: they reach the
        // meter a little later. Type on until a record carries some.
        composeRule.waitUntil(15_000) {
            if (records(EditorKeystrokeDiagnostics.PERF_FRAMES).any { it.number(EditorKeystrokeDiagnostics.ATTR_FRAMES) >= 1 }) {
                true
            } else {
                type('x')
                false
            }
        }

        val keystrokes = records(EditorKeystrokeDiagnostics.PERF_KEYSTROKE)
        val frames = records(EditorKeystrokeDiagnostics.PERF_FRAMES)
        // 20 commits at one record in five: the 1st, 6th, 11th and 16th at least.
        assertTrue("keystroke records: ${keystrokes.size}", keystrokes.size >= 4)
        assertEquals(keystrokes.size, frames.size)
        // Every keystroke record is followed by the frames since the previous one.
        val recent = AppLog.log.recentRecords()
        keystrokes.zip(frames).forEach { (keystroke, frame) ->
            assertEquals(
                recent.indexOfFirst { it === keystroke } + 1,
                recent.indexOfFirst { it === frame },
            )
        }
        val first = keystrokes.first() as LogRecord.Timing
        assertEquals(2L, first.number(EditorKeystrokeDiagnostics.ATTR_LINES))
        // The empty line after the final newline is a line of the field too.
        assertEquals(3L, first.number(EditorKeystrokeDiagnostics.ATTR_WINDOW_LINES))
        assertEquals("false", first.attributes.getValue(EditorKeystrokeDiagnostics.ATTR_COMPOSING))
        keystrokes.filterIsInstance<LogRecord.Timing>().forEach { record ->
            assertTrue(record.number(EditorKeystrokeDiagnostics.ATTR_EDIT_MS) <= record.durationMillis)
        }
        composeRule.onNodeWithTag("editor-text").assertTextContains("abcdefghijklmnopqrst", substring = true)
    }

    /**
     * T-393, круг 3: журнал знает, сколько клавиш дошло до поля и сколько
     * команд поле принесло, и на что кадры потратили время.
     */
    @Test
    fun hardwareKeysCommandsAndFramePhasesReachTheJournal() {
        setRouteContent("* TODO Task\nBody\n")
        emacsFocusAndHome()
        AppLog.log.clearRecent()

        // 12 букв аппаратной клавиатуры: каждая — клавиша экрана и одна команда поля.
        repeat(12) { index -> pressKey(android.view.KeyEvent.KEYCODE_A + index % 26) }
        composeRule.waitForIdle()

        val keystrokes = records(EditorKeystrokeDiagnostics.PERF_KEYSTROKE).filterIsInstance<LogRecord.Timing>()
        assertTrue(keystrokes.isNotEmpty())
        keystrokes.forEach { record ->
            val keys = record.number(EditorKeystrokeDiagnostics.ATTR_KEYS)
            // M-< (emacs-команда) клавишей печати не считается.
            assertTrue("keys=$keys", keys >= 1)
            assertEquals(keys, record.number(EditorKeystrokeDiagnostics.ATTR_COMMANDS))
            assertEquals(0L, record.number(EditorKeystrokeDiagnostics.ATTR_STALE))
            assertEquals(0L, record.number(EditorKeystrokeDiagnostics.ATTR_REWRITES))
        }
        assertTrue(keystrokes.last().number(EditorKeystrokeDiagnostics.ATTR_KEYS) >= 11)
        val frames = records(EditorKeystrokeDiagnostics.PERF_FRAMES)
        assertTrue(frames.isNotEmpty())
        frames.forEach { record ->
            val phases = listOf(
                EditorKeystrokeDiagnostics.ATTR_INPUT_MS,
                EditorKeystrokeDiagnostics.ATTR_ANIM_MS,
                EditorKeystrokeDiagnostics.ATTR_LAYOUT_MS,
                EditorKeystrokeDiagnostics.ATTR_DRAW_MS,
                EditorKeystrokeDiagnostics.ATTR_SYNC_MS,
                EditorKeystrokeDiagnostics.ATTR_CMD_MS,
                EditorKeystrokeDiagnostics.ATTR_SWAP_MS,
                EditorKeystrokeDiagnostics.ATTR_WAIT_MS,
                EditorKeystrokeDiagnostics.ATTR_OTHER_MS,
            ).sumOf { record.number(it) }
            // Каждый атрибут обрезается до целых миллисекунд отдельно.
            assertTrue(
                "phases=$phases frame_ms=${record.number(EditorKeystrokeDiagnostics.ATTR_FRAME_MS)}",
                phases <= record.number(EditorKeystrokeDiagnostics.ATTR_FRAME_MS) + record.number(EditorKeystrokeDiagnostics.ATTR_FRAMES),
            )
        }
        composeRule.onNodeWithTag("editor-text").assertTextContains("abcdefghijkl", substring = true)
    }

    @Test
    fun composingUpdatesAreSampledAndTheirCommitIsAKeystrokeThatEndedThem() {
        setRouteContent("* TODO Task\nBody\n")
        emacsFocusAndHome()
        AppLog.log.clearRecent()

        // An IME sequence through the real connection of the focused field, as the
        // platform delivers it. Whether a composition survives until the field
        // is observed or is finished before, depends on the IME of the device:
        // either way some of these updates are observed while composing.
        val connection = composeRule.runOnUiThread {
            val activity = (composeRule as AndroidComposeTestRule<*, *>).activity
            checkNotNull(activity.currentFocus).onCreateInputConnection(EditorInfo())
        }
        var updates = 0
        fun composeNext() {
            updates++
            composeRule.runOnUiThread { connection.setComposingText("ww", 2) }
            composeRule.waitForIdle()
        }
        repeat(10) { composeNext() }
        composeRule.runOnUiThread { connection.finishComposingText() }
        composeRule.waitForIdle()
        composeRule.waitUntil(15_000) {
            if (records(EditorKeystrokeDiagnostics.PERF_COMPOSE).isNotEmpty()) {
                true
            } else {
                composeNext()
                false
            }
        }

        val composed = records(EditorKeystrokeDiagnostics.PERF_COMPOSE)
        assertTrue(composed.all { it is LogRecord.Timing && it.attributes.keys == setOf(EditorKeystrokeDiagnostics.ATTR_LINES, EditorKeystrokeDiagnostics.ATTR_WINDOW_LINES) })
        val keystrokes = records(EditorKeystrokeDiagnostics.PERF_KEYSTROKE)
        assertTrue("keystroke records: ${keystrokes.size} after $updates composing updates", keystrokes.isNotEmpty())
        // Every edit of this test ended a composition, also one that began and
        // ended between two observations of the field.
        assertTrue(keystrokes.all { it.attributes.getValue(EditorKeystrokeDiagnostics.ATTR_COMPOSING) == "true" })
        composeRule.onNodeWithTag("editor-text").assertTextContains("ww", substring = true)
    }
}
