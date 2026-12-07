package com.example.andromacs.feature.review

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.index.IndexStatusStore
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.mirror.MirrorStatusStore
import com.example.andromacs.core.parser.AgendaDateKind
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.feature.agenda.AgendaRepository
import com.example.andromacs.feature.agenda.AgendaRoute
import com.example.andromacs.feature.editor.EditorDocumentRepository
import com.example.andromacs.feature.editor.EditorLoadResult
import com.example.andromacs.feature.editor.EditorRoute
import com.example.andromacs.feature.editor.EditorSaveRepository
import com.example.andromacs.ui.edit.KillRing
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * Репро dogfood-шага владельца (T-322, 2026-12-07): «повестка M-w → редактор
 * C-y — ничего не вставляется, после 4–5 попыток приложение закрывается».
 *
 * Проходит пути ЦЕЛИКОМ на уровне маршрутов — как их вызывает AppRoot:
 * [AgendaRoute] и [EditorRoute] с одним инстансом [KillRing]
 * (= `container.killRing`), реальная agenda VM и реальный editor VM.
 * Изолированные куски (внутренний AgendaScreen с переданным ring; VM с
 * внедрённым ring) закрыты AgendaScreenTest/VersionViewScreenTest/
 * EditorViewModelMarkTest; здесь — проводка «повестка → редактор».
 */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalTestApi::class)
class SharedKillRingFlowTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val today: LocalDate = LocalDate.now()

    @After
    fun closeSoftKeyboard() {
        runCatching {
            val imm = InstrumentationRegistry.getInstrumentation().targetContext
                .getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(composeRule.activity.window.decorView.windowToken, 0)
        }
        runCatching { composeRule.waitForIdle() }
    }

    private fun entry(title: String, line: Int) = AgendaEntry(
        headline = title,
        filePath = "a.org",
        startLine = line,
        dueDate = today,
        todoKeyword = "TODO",
        isOverdue = false,
        isToday = true,
        isThisWeek = true,
        startTime = null,
        dateKind = AgendaDateKind.SCHEDULED,
    )

    private fun agendaRepository(groups: AgendaGroups) = object : AgendaRepository {
        override suspend fun load(today: LocalDate, weekEnd: LocalDate): AgendaGroups = groups
    }

    private class FakeEditorRepository(private val text: String) : EditorDocumentRepository {
        override suspend fun load(relativePath: String): EditorLoadResult =
            EditorLoadResult.Loaded(EditorBuffer.fromText(text))
    }

    private class FakeSaveRepository : EditorSaveRepository {
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome =
            SaveOutcome.Saved(
                SaveSuccess(relativePath, FileFingerprint.of(bytes), revision = 1L, usedFallback = false),
            )
    }

    /** Хорда повестки — как pressKeyWithModifier AgendaScreenTest (key-события). */
    private fun pressAgendaKey(key: Key, ctrl: Boolean = false, alt: Boolean = false) {
        composeRule.onNodeWithTag("agenda-keyboard-root").performKeyInput {
            if (ctrl) keyDown(Key.CtrlLeft)
            if (alt) keyDown(Key.AltLeft)
            keyDown(key)
            keyUp(key)
            if (alt) keyUp(Key.AltLeft)
            if (ctrl) keyUp(Key.CtrlLeft)
        }
        composeRule.waitForIdle()
    }

    /** Хорда редактора — как pressKey EditorScreenTest (KeyEvent на поле). */
    private fun pressEditorKey(code: Int, metaState: Int) {
        composeRule.onNodeWithTag("editor-text").performKeyPress(
            KeyEvent(
                android.view.KeyEvent(0L, 0L, android.view.KeyEvent.ACTION_DOWN, code, 0, metaState),
            ),
        )
        composeRule.waitForIdle()
    }

    @Test
    fun agendaCopy_editorYank_insertsTheAgendaRowsThroughTheSharedRing() {
        val ring = KillRing()
        val groups = AgendaGroups(
            today = listOf(entry("Row A", 0), entry("Row B", 1), entry("Row C", 2)),
        )
        // Оба маршрута в одном composition — смена экрана как в AppRoot.
        var showEditor by mutableStateOf(false)

        // 1) Повестка уровня маршрута (реальная VM) с общим ring.
        composeRule.setContent {
            AndromacsTheme {
                if (!showEditor) {
                    AgendaRoute(
                        repository = agendaRepository(groups),
                        indexStatusStore = IndexStatusStore(),
                        mirrorStatusStore = MirrorStatusStore(),
                        killRing = ring,
                        onBack = null,
                        onOpen = { _, _, _ -> },
                    )
                } else {
                    EditorRoute(
                        // Как вход из повестки: окно S-029 центрируется на
                        // строке — windowed-путь C-y непротестирован выше.
                        initialStartLine = 1,
                        relativePath = "shared-ring-flow.org",
                        repository = FakeEditorRepository("line zero\nline one\nline two\n"),
                        saveRepository = FakeSaveRepository(),
                        onBack = {},
                        killRing = ring,
                    )
                }
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("agenda-list").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("agenda-keyboard-root")
            .performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()

        // 2) C-SPC на первой строке, n — регион на две строки, M-w — копия.
        pressAgendaKey(Key.Spacebar, ctrl = true)
        composeRule.onNodeWithTag("agenda-mark-modeline").assertIsDisplayed()
        pressAgendaKey(Key.N)
        pressAgendaKey(Key.W, alt = true)
        composeRule.onNodeWithTag("agenda-mark-modeline").assertDoesNotExist()

        val copied = requireNotNull(ring.head()) {
            "M-w повестки не положил копию региона в общий ring (T-322)"
        }
        // Текст — реальный Emacs-формат строки повестки (категория + лидер +
        // заголовок, AgendaWeekText); проверяем состав, не точный формат.
        assertEquals(true, copied.contains("Row A") && copied.contains("Row B"))

        // 3) Смена экрана: редактор уровня маршрута с ТЕМ ЖЕ инстансом —
        //    как AppRoot передаёт container.killRing обоим маршрутам.
        showEditor = true
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }

        // 4) Фокус в начало (M-<) и C-y: вставляются строки повестки.
        composeRule.onNodeWithTag("editor-text").performClick()
        composeRule.waitForIdle()
        pressEditorKey(
            android.view.KeyEvent.KEYCODE_COMMA,
            android.view.KeyEvent.META_ALT_ON or android.view.KeyEvent.META_SHIFT_ON,
        )
        pressEditorKey(android.view.KeyEvent.KEYCODE_Y, android.view.KeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").assertTextContains(copied, substring = true)

        // 5) Повторные C-y (сценарий владельца «4–5 попыток») не ломают
        //    буфер и не валят приложение — каждая вставка своя правка.
        repeat(4) {
            pressEditorKey(android.view.KeyEvent.KEYCODE_Y, android.view.KeyEvent.META_CTRL_ON)
        }
        composeRule.onNodeWithTag("editor-text").assertTextContains(copied, substring = true)
    }
}
