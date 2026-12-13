package com.example.andromacs.feature.editor

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import android.view.KeyEvent as AndroidKeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.ProjectionSelection
import com.example.andromacs.core.editor.SourceRange
import com.example.andromacs.ui.theme.AndromacsTheme
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Mark/region и kill-ring (S-059): C-SPC, M-w, C-y/M-y по Emacs,
 * системный буфер обмена (interprogram-paste).
 *
 * Выделен из монолитного `EditorScreenTest` (T-337, 2026-12-08): тела
 * тестов перенесены дословно.
 */
@RunWith(AndroidJUnit4::class)
class EditorMarkKillRingTest : EditorScreenTestBase() {
    private var copiedRange: ProjectionSelection? = null
    private lateinit var copyHost: ProjectionTestHost
    // ------------------------------------------------------------------
    // Mark/region + kill-ring (S-059, T-314): аппаратный путь C-SPC/M-w/
    // C-y/M-y. Текст поля — источник правды; буфер обмена — через ClipboardManager.
    // ------------------------------------------------------------------

    private fun clipboardText(): String? {
        val manager = InstrumentationRegistry.getInstrumentation().targetContext
            .getSystemService(android.content.ClipboardManager::class.java)
        val clip = manager.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        return clip.getItemAt(0).coerceToText(InstrumentationRegistry.getInstrumentation().targetContext)
            .toString()
    }

    private fun clearClipboard() {
        val manager = InstrumentationRegistry.getInstrumentation().targetContext
            .getSystemService(android.content.ClipboardManager::class.java)
        manager.setPrimaryClip(
            android.content.ClipData.newPlainText("test", ""),
        )
    }

    private fun installFoldedCopyField(selection: ProjectionSelection) {
        copyHost = ProjectionTestHost("* Head\nSECRET\nbody\n* Tail\n").apply {
            window = listOf(SourceRange(0, 7), SourceRange(14, 26))
        }
        copiedRange = null
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "folded-copy.org",
                    state = EditorState.Loaded(copyHost.buffer),
                    projection = copyHost,
                    onKillRingSave = { start, end ->
                        copiedRange = ProjectionSelection(start, end)
                        copyHost.source.subSequence(start, end).toString()
                    },
                )
            }
        }
        composeRule.onNodeWithTag("editor-text").assertIsDisplayed()
        composeRule.onNodeWithTag("editor-text").performClick()
        composeRule.onNodeWithTag("editor-text").performSemanticsAction(SemanticsActions.SetSelection) {
            it(selection.start, selection.end, false)
        }
        composeRule.waitForIdle()
    }

    private fun assertCanonicalFoldCopy() {
        assertEquals(ProjectionSelection(6, 16), copiedRange)
        assertEquals("* Head\nSECRET\nbody\n* Tail\n", copyHost.source.toString())
        assertEquals(listOf(SourceRange(0, 7), SourceRange(14, 26)), copyHost.window)

        // The copy itself is non-mutating; the next live edit proves the exact
        // canonical point left by kill-ring-save (end of the copied region).
        composeRule.onNodeWithTag("editor-text").performTextInput("Z")
        composeRule.waitForIdle()
        assertEquals(
            listOf(EditorBuffer.RangeEdit(16, 16, "Z")),
            copyHost.applied,
        )
        assertEquals("* Head\nSECRET\nboZdy\n* Tail\n", copyHost.source.toString())
        // Clipboard read stays after every UI wait (testing-flaky §24).
        assertEquals("\nSECRET\nbo", clipboardText())
    }

    /** Системный буфер с внешней копией (T-324: interprogram-paste). */
    private fun setClipboard(text: String) {
        val manager = InstrumentationRegistry.getInstrumentation().targetContext
            .getSystemService(android.content.ClipboardManager::class.java)
        manager.setPrimaryClip(
            android.content.ClipData.newPlainText("test", text),
        )
    }

    @Test
    fun emacsCtrlAlone_doesNotSetMark() {
        // Регресс круга 2 T-317: одиночное нажатие Ctrl приходит в превью
        // с `utf16CodePoint == 0`; до фикса это включало mark (и «Mark» горел
        // без C-SPC на экранной клавиатуре Unexpected Keyboard).
        setRouteContent("hello world\n")
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_CTRL_LEFT, AndroidKeyEvent.META_CTRL_ON)
        pressKey(AndroidKeyEvent.KEYCODE_CTRL_LEFT)
        composeRule.onNodeWithTag("editor-mark-modeline", useUnmergedTree = true)
            .assertDoesNotExist()
    }

    @Test
    fun emacsMark_ctrlSpaceWordForward_killRingSave_copiesRegion() {
        clearClipboard()
        setRouteContent("hello world\n")
        emacsFocusAndHome()
        // C-SPC → M-f → M-w: mark в 0, point после «hello», копия региону.
        pressKey(AndroidKeyEvent.KEYCODE_SPACE, AndroidKeyEvent.META_CTRL_ON)
        pressKey(AndroidKeyEvent.KEYCODE_F, AndroidKeyEvent.META_ALT_ON)
        pressKey(AndroidKeyEvent.KEYCODE_W, AndroidKeyEvent.META_ALT_ON)
        composeRule.waitForIdle()
        assertEquals("hello", clipboardText())
        // Копия не меняет буфер.
        composeRule.onNodeWithTag("editor-text").assertTextContains("hello world", substring = true)
        // S-059 FR-4 / dogfood 2026-12-06: M-w снимает регион (Emacs
        // kill-ring-save деактивирует mark) — modeline исчезает.
        composeRule.onNodeWithTag("editor-mark-modeline").assertDoesNotExist()
    }

    @Test
    fun emacsMark_copyThenYank_insertsAfterTheCopiedText() {
        // Сценарий владельца: C-SPC, M-f, M-w, затем прыжок вниз и C-y —
        // вставка НЕ заменяет регион (он уже снят) и идёт от нового курсора.
        setRouteContent("hello world\n")
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_SPACE, AndroidKeyEvent.META_CTRL_ON)
        pressKey(AndroidKeyEvent.KEYCODE_F, AndroidKeyEvent.META_ALT_ON)
        pressKey(AndroidKeyEvent.KEYCODE_W, AndroidKeyEvent.META_ALT_ON)
        // C-n — строка ниже; C-y вставляет «hello» в начало той строки.
        pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON)
        pressKey(AndroidKeyEvent.KEYCODE_Y, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("hello world\nhello", substring = true)
    }

    @Test
    fun emacsKillRingSave_withoutMark_showsBanner() {
        clearClipboard()
        setRouteContent("hello world\n")
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_W, AndroidKeyEvent.META_ALT_ON)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-no-mark").assertIsDisplayed()
        assertEquals("", clipboardText())
    }

    @Test
    fun emacsYank_insertsTheCopiedRegion() {
        clearClipboard()
        setRouteContent("hello world\n")
        emacsFocusAndHome()
        // Копируем «hello» и вставляем в точку 0 (начало буфера).
        pressKey(AndroidKeyEvent.KEYCODE_SPACE, AndroidKeyEvent.META_CTRL_ON)
        pressKey(AndroidKeyEvent.KEYCODE_F, AndroidKeyEvent.META_ALT_ON)
        pressKey(AndroidKeyEvent.KEYCODE_W, AndroidKeyEvent.META_ALT_ON)
        pressKey(AndroidKeyEvent.KEYCODE_COMMA, AndroidKeyEvent.META_ALT_ON or AndroidKeyEvent.META_SHIFT_ON)
        pressKey(AndroidKeyEvent.KEYCODE_Y, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("hellohello world", substring = true)
    }

    @Test
    fun emacsYankPop_replacesTheLastYankWithAnOlderRingItem() {
        clearClipboard()
        setRouteContent("one two\n")
        emacsFocusAndHome()
        // Два kill-а: «one» (mark 0 → M-f), затем «two» (mark 7 → M-b);
        // C-g между ними снимает регион — M-w оставляет mark активным.
        pressKey(AndroidKeyEvent.KEYCODE_SPACE, AndroidKeyEvent.META_CTRL_ON)
        pressKey(AndroidKeyEvent.KEYCODE_F, AndroidKeyEvent.META_ALT_ON)
        pressKey(AndroidKeyEvent.KEYCODE_W, AndroidKeyEvent.META_ALT_ON)
        pressKey(AndroidKeyEvent.KEYCODE_G, AndroidKeyEvent.META_CTRL_ON)
        pressKey(AndroidKeyEvent.KEYCODE_COMMA, AndroidKeyEvent.META_ALT_ON or AndroidKeyEvent.META_SHIFT_ON)
        pressKey(AndroidKeyEvent.KEYCODE_F, AndroidKeyEvent.META_ALT_ON)
        pressKey(AndroidKeyEvent.KEYCODE_F, AndroidKeyEvent.META_ALT_ON)
        pressKey(AndroidKeyEvent.KEYCODE_SPACE, AndroidKeyEvent.META_CTRL_ON)
        pressKey(AndroidKeyEvent.KEYCODE_B, AndroidKeyEvent.META_ALT_ON)
        pressKey(AndroidKeyEvent.KEYCODE_W, AndroidKeyEvent.META_ALT_ON)
        // В конец буфера (M-> = точка 8, ЗА финальным `\n`): C-y добавляет
        // новую строку «two», M-y заменяет её более старым kill-ом «one».
        pressKey(AndroidKeyEvent.KEYCODE_PERIOD, AndroidKeyEvent.META_ALT_ON or AndroidKeyEvent.META_SHIFT_ON)
        pressKey(AndroidKeyEvent.KEYCODE_Y, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").assertTextContains("one two\ntwo", substring = true)
        pressKey(AndroidKeyEvent.KEYCODE_Y, AndroidKeyEvent.META_ALT_ON)
        composeRule.onNodeWithTag("editor-text").assertTextContains("one two\none", substring = true)
    }

    @Test
    fun emacsYank_importsTheSystemClipboard_whenTheRingDoesNotHoldIt() {
        // T-324 (Emacs interprogram-paste, dogfood 2026-12-07: «вставка из
        // буфера работает, C-y — нет»): внешняя копия в системном буфере
        // (например, после перезапуска приложения — ring в памяти пуст) →
        // C-y импортирует её в голову ring и вставляет.
        setClipboard("external paste 324")
        setRouteContent("hello world\n")
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_Y, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("external paste 324hello world", substring = true)
        // Импорт вошёл в историю: M-y от вставки листает к предыдущим
        // внутренним kill-ам (или повторяет её, если ring был пуст).
        pressKey(AndroidKeyEvent.KEYCODE_Y, AndroidKeyEvent.META_ALT_ON)
        composeRule.onNodeWithTag("editor-text").assertIsDisplayed()
    }

    @Test
    fun emacsCtrlG_clearsTheMarkRegion() {
        setRouteContent("hello world\n")
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_SPACE, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-mark-modeline").assertIsDisplayed()
        pressKey(AndroidKeyEvent.KEYCODE_G, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-mark-modeline").assertDoesNotExist()
    }

    @Test
    fun mxKillRingSave_acrossFoldJoint_usesCanonicalSourceRange() {
        installFoldedCopyField(ProjectionSelection(6, 9))
        openPalette()
        composeRule.onNodeWithTag("mx-input").performTextInput("kill-ring-save")
        composeRule.onNodeWithTag("mx-item-kill-ring-save", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        assertCanonicalFoldCopy()
    }

    @Test
    fun hardwareKillRingSave_acrossFoldJoint_usesCanonicalSourceRange() {
        installFoldedCopyField(ProjectionSelection(6, 9))
        pressKey(AndroidKeyEvent.KEYCODE_W, AndroidKeyEvent.META_ALT_ON)
        composeRule.waitForIdle()
        assertCanonicalFoldCopy()
    }

    @Test
    fun reversedKillRingSave_acrossFoldJoint_keepsCanonicalBounds() {
        installFoldedCopyField(ProjectionSelection(9, 6))
        pressKey(AndroidKeyEvent.KEYCODE_W, AndroidKeyEvent.META_ALT_ON)
        composeRule.waitForIdle()
        assertCanonicalFoldCopy()
    }
}
