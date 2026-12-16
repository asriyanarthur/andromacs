package com.example.andromacs.feature.editor

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.AnnotatedString
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.R
import com.example.andromacs.core.editor.EditorWindow
import com.example.andromacs.core.editor.EmacsMotion
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * M-x редактора (S-038 TC-10, S-041, S-043 FR-12, S-009 FR-ID7): FAB,
 * палитра, команды буферов, org-команды, org-id-get-create.
 *
 * Выделен из монолитного `EditorScreenTest` (T-337, 2026-12-08): тела
 * тестов перенесены дословно.
 */
@RunWith(AndroidJUnit4::class)
class EditorMxCommandsTest : EditorScreenTestBase() {
    // ------------------------------------------------------------------
    // M-x редактора (S-038 TC-10, ред. M53, T-235)
    // ------------------------------------------------------------------

    @Test
    fun mxFab_visibleInLoaded() {
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                )
            }
        }

        composeRule.onNodeWithTag("editor-mx-fab").assertIsDisplayed()
        composeRule.onNodeWithText("M-x").assertIsDisplayed()
    }

    @Test
    fun mxFab_hiddenInLoading() {
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loading,
                )
            }
        }

        composeRule.onNodeWithTag("editor-mx-fab").assertDoesNotExist()
    }

    @Test
    fun mxFab_hiddenInError() {
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Error(EditorErrorReason.NOT_IN_MIRROR),
                )
            }
        }

        composeRule.onNodeWithTag("editor-mx-fab").assertDoesNotExist()
    }

    @Test
    fun mxFab_paletteIncludesEditorOnlyCutoverCommands() {
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                    // Живой occur-колбэк: команда видна (FR-T5, T-240).
                    onOccur = {},
                )
            }
        }

        openPalette()

        // FR-E2 + S-041 FR-M1 (ред. M54, T-240) + S-043 FR-5/FR-12 (ред. M57,
        // T-254/T-255): ровно 14 команд редактора (+isearch-forward,
        // +org-time-stamp). Список полный, но 14 строк могут не влезть над IME —
        // каждый пункт проверяется fuzzy-фильтром по id (паттерн реального
        // использования, testing-flaky.md п.2); outline/agenda-команд нет вовсе.
        // T-399: +beginning-of-buffer/end-of-buffer (границы буфера через M-x).
        val editorIds = listOf(
            "org-todo", "org-schedule", "org-deadline", "org-id-get-create", "org-cycle",
            "isearch-forward", "kill-buffer", "list-buffers", "occur", "org-query",
            "org-match-sparse-tree", "org-show-suball", "outline-hide-suball",
            "org-time-stamp", "save-buffer", "switch-to-buffer", "undo", "undo-redo", "widen",
            "beginning-of-buffer", "end-of-buffer",
        )
        editorIds.forEach { id ->
            composeRule.onNodeWithTag("mx-input").performTextClearance()
            composeRule.onNodeWithTag("mx-input").performTextInput(id)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("mx-item-$id", useUnmergedTree = true)
                .assertIsDisplayed()
        }
        composeRule.onNodeWithTag("mx-input").performTextClearance()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-item-org-agenda-list").assertDoesNotExist()
        composeRule.onNodeWithTag("mx-item-org-capture").assertDoesNotExist()
        composeRule.onNodeWithTag("mx-item-org-refile").assertDoesNotExist()
    }

    @Test
    fun mxOrgTimeStamp_insertsAnActiveTimestampAtTheCursor() {
        // S-043 FR-12 (T-255): org-time-stamp передаёт VM-вставке активный
        // timestamp сегодня и абсолютную позицию курсора (whole-file: конец
        // текста — начальный курсор). Формат/день недели — OrgTimestamp.
        var inserted: Pair<Int, String>? = null
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                    onMxInsertText = { offset, text ->
                        inserted = offset to text
                        true
                    },
                )
            }
        }

        openMxCommand("org-time-stamp")
        composeRule.onNodeWithTag("mx-item-org-time-stamp", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            val capture = inserted
            assertTrue("org-time-stamp dispatched an insertion", capture != null)
            assertEquals(buffer.editableText().length, capture!!.first)
            assertEquals(OrgTimestamp.active(java.time.LocalDate.now()), capture.second)
            assertTrue(
                Regex("<\\d{4}-\\d{2}-\\d{2} (Mon|Tue|Wed|Thu|Fri|Sat|Sun)>")
                    .matches(capture.second),
            )
        }
    }

    // ------------------------------------------------------------------
    // M-x buffer commands (S-041 FR-M1/M2/M3, T-240)
    // ------------------------------------------------------------------

    /** Opens the palette and filters it down to one command by its id. */
    private fun openMxCommand(id: String) {
        openPalette()
        composeRule.onNodeWithTag("mx-input").performTextInput(id)
        composeRule.waitForIdle()
    }

    @Test
    fun mxBeginningOfBuffer_dispatchesTheSameMotionPathAsTheKey() {
        // T-399: M-x beginning-of-buffer идёт через onEmacsMotion с текущим
        // абсолютным курсором (тот же путь, что клавишный M-<), source=mx;
        // буфер и undo не меняются — движение уже покрыто тестами S-047/T-376.
        var motion: EmacsMotion.Command? = null
        var fromOffset: Int? = null
        var journalSource: String? = null
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                    onEmacsMotion = { command, current, _, source ->
                        motion = command
                        fromOffset = current
                        journalSource = source
                        0
                    },
                )
            }
        }

        openMxCommand("beginning-of-buffer")
        composeRule.onNodeWithTag("mx-item-beginning-of-buffer", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertEquals(EmacsMotion.Command.BEGINNING_OF_BUFFER, motion)
            // Whole-file: начальный курсор — конец текста (как org-time-stamp).
            assertEquals(buffer.editableText().length, fromOffset)
            assertEquals("mx", journalSource)
        }
    }

    @Test
    fun mxEndOfBuffer_dispatchesTheSameMotionPathAsTheKey() {
        // T-399: симметричная команда конца буфера — END_OF_BUFFER с текущим
        // абсолютным курсором; возвращённая цель публикуется выборкой поля.
        var motion: EmacsMotion.Command? = null
        var fromOffset: Int? = null
        var journalSource: String? = null
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                    onEmacsMotion = { command, current, _, source ->
                        motion = command
                        fromOffset = current
                        journalSource = source
                        current
                    },
                )
            }
        }

        openMxCommand("end-of-buffer")
        composeRule.onNodeWithTag("mx-item-end-of-buffer", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertEquals(EmacsMotion.Command.END_OF_BUFFER, motion)
            assertEquals(buffer.editableText().length, fromOffset)
            assertEquals("mx", journalSource)
        }
    }

    @Test
    fun mxPalette_withoutOccurCallback_hidesOccur_butKeepsBufferCommands() {
        // Standalone-экран без occur-контроллера: occur скрыта (FR-T5),
        // команды буферов видны всегда (FR-M3) — 11 пунктов.
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                )
            }
        }

        openMxCommand("occur")
        composeRule.onNodeWithTag("mx-item-occur", useUnmergedTree = true)
            .assertDoesNotExist()

        composeRule.onNodeWithTag("mx-input").performTextClearance()
        composeRule.onNodeWithTag("mx-input").performTextInput("list-buffers")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-item-list-buffers", useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test
    fun mxOccur_opensTheRegexDialogEntry() {
        var occurs = 0
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                    onOccur = { occurs++ },
                )
            }
        }

        openMxCommand("occur")
        composeRule.onNodeWithTag("mx-item-occur", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("mx-sheet").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, occurs) }
    }

    @Test
    fun mxListBuffers_opensTheDrawer() {
        var drawers = 0
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                    onOpenDrawer = { drawers++ },
                )
            }
        }

        openMxCommand("list-buffers")
        composeRule.onNodeWithTag("mx-item-list-buffers", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("mx-sheet").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, drawers) }
    }

    @Test
    fun mxSwitchToBuffer_opensTheBufferSheet() {
        var sheets = 0
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                    onSwitchToBuffer = { sheets++ },
                )
            }
        }

        openMxCommand("switch-to-buffer")
        composeRule.onNodeWithTag("mx-item-switch-to-buffer", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("mx-sheet").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, sheets) }
    }

    @Test
    fun mxKillBuffer_killsTheCurrentBuffer() {
        var kills = 0
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                    onKillBuffer = { kills++ },
                )
            }
        }

        openMxCommand("kill-buffer")
        composeRule.onNodeWithTag("mx-item-kill-buffer", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("mx-sheet").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, kills) }
    }

    @Test
    fun mxSaveBuffer_invokesSaveAndClosesTheSheet() {
        var saves = 0
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer.withEditableText("changed\n")),
                    onSave = { saves++ },
                )
            }
        }

        openPalette()
        // Ред. M54 (T-240): состав вырос до 11/12 — пункт фильтруется по id
        // (паттерн testing-flaky.md п.2), иначе он может быть ниже viewport.
        composeRule.onNodeWithTag("mx-input").performTextInput("save-buffer")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-item-save-buffer").performClick()

        composeRule.onNodeWithTag("mx-sheet").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, saves) }
    }

    @Test
    fun mxUndoAndRedo_invokeTheViewModelActions() {
        var undos = 0
        var redos = 0
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                    onUndo = { undos++ },
                    onRedo = { redos++ },
                )
            }
        }

        openPalette()
        // Ред. M54 (T-240): фильтр по id — undo/undo-redo ниже первых строк.
        composeRule.onNodeWithTag("mx-input").performTextInput("undo")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-item-undo").performClick()
        composeRule.onNodeWithTag("mx-sheet").assertDoesNotExist()
        openPalette()
        composeRule.onNodeWithTag("mx-input").performTextInput("undo-redo")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-item-undo-redo").performClick()

        composeRule.runOnIdle {
            assertEquals(1, undos)
            assertEquals(1, redos)
        }
    }

    @Test
    fun mxWiden_invokesShowWholeFile() {
        var widened = 0
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                    narrowing = EditorNarrowingState(
                        window = EditorWindow(startLine = 0, endExclusive = 1),
                        title = "Task",
                    ),
                    onShowWholeFile = { widened++ },
                )
            }
        }

        openPalette()
        // Ред. M54 (T-240): widen — последний пункт, фильтр по id.
        composeRule.onNodeWithTag("mx-input").performTextInput("widen")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-item-widen").performClick()

        composeRule.runOnIdle { assertEquals(1, widened) }
    }

    @Test
    fun mxNarrowToSubtree_narrowsTheEditorAndWidenRestoresIt() {
        // S-050 FR-2: локальная команда редактора — поддерево заголовка
        // под курсором; буфер не меняется, widen возвращает весь файл.
        setRouteContent("* A\none\n* B\ntwo\n")

        openMxCommand("org-narrow-to-subtree")
        composeRule.onNodeWithTag("mx-item-org-narrow-to-subtree", useUnmergedTree = true)
            .performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("editor-narrow-banner", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        // Курсор после загрузки — в конце текста, то есть в поддереве B.
        composeRule.onNodeWithTag("editor-text").assertTextContains("two", substring = true)

        openMxCommand("widen")
        composeRule.onNodeWithTag("mx-item-widen", useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("editor-narrow-banner", useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("editor-text").assertTextContains("one", substring = true)
    }

    @Test
    fun mxCycle_onHeadlineFoldsSubtreeWithoutChangingTheSource() {
        // S-066 FR-3 (T-388): the caret on the headline — M-< puts it at the
        // buffer start, whatever the field chose as its initial caret. The
        // headline owns a child: a fold hides the subtree (no body-only
        // hiding, S-040 §3).
        setRouteContent("* TODO Task\nBody\n** Sub\nsub body\n")
        emacsFocusAndHome()

        openMxCommand("org-cycle")
        composeRule.onNodeWithTag("mx-item-org-cycle", useUnmergedTree = true).performClick()

        composeRule.waitUntil(5_000) { editorText() == "* TODO Task\n" }
        composeRule.onNodeWithTag("editor-text").assertTextEquals("* TODO Task\n")
        // Folding is a visibility change only: the source stays clean and
        // there is no undo step for it (AC-1).
        composeRule.onNodeWithTag("editor-status-flags", useUnmergedTree = true)
            .assertTextEquals("-UUU:----F1")
        composeRule.onNodeWithTag("editor-undo").assertIsNotEnabled()
    }

    @Test
    fun mxCycle_outsideHeadline_reportsAndNeverEditsTheBuffer() {
        // The palette command is a fold only. The Tab key's ordinary-input
        // binding does not leak into it: outside a headline M-x org-cycle
        // shows the message and the buffer keeps every byte (AC-1).
        setRouteContent("* TODO Task\nBody\n") // the caret after load: the body line

        openMxCommand("org-cycle")
        composeRule.onNodeWithTag("mx-item-org-cycle", useUnmergedTree = true).performClick()

        composeRule.onNodeWithTag("editor-mx-no-headline").assertIsDisplayed()
        composeRule.onNodeWithTag("editor-text").assertTextEquals("* TODO Task\nBody\n")
        composeRule.onNodeWithTag("editor-status-flags", useUnmergedTree = true)
            .assertTextEquals("-UUU:----F1")
        composeRule.onNodeWithTag("editor-undo").assertIsNotEnabled()
    }

    @Test
    fun mxCrossScreenCommand_isBlockedWhileDirty_andRunsWhenClean() {
        // S-050 FR-3: agenda/capture/refile/properties/versions/export
        // выполняются только на чистом буфере; dirty показывает баннер.
        var opened = 0
        setRouteContent("* Task\nBody\n", onOpenAgenda = { opened += 1 })

        openMxCommand("org-agenda-list")
        composeRule.onNodeWithTag("mx-item-org-agenda-list", useUnmergedTree = true)
            .performClick()
        composeRule.runOnIdle { assertEquals(1, opened) }

        composeRule.onNodeWithTag("editor-text").performTextInput("x")
        composeRule.waitForIdle()

        openMxCommand("org-agenda-list")
        composeRule.onNodeWithTag("mx-item-org-agenda-list", useUnmergedTree = true)
            .performClick()
        composeRule.onNodeWithTag("editor-mx-message")
            .assertTextEquals(context.getString(R.string.editor_mx_save_first))
        composeRule.runOnIdle { assertEquals("dirty buffer is blocked", 1, opened) }
    }

    @Test
    fun mxOrgTodo_cyclesTheHeadlineUnderTheCursor() {
        // Курсор после загрузки — в конце текста (строка тела «Body»),
        // заголовок под курсором находится сканом вверх (FR-E3).
        setRouteContent("* TODO Task\nBody\n")

        openPalette()
        composeRule.onNodeWithTag("mx-item-org-todo").performClick()

        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText("* NEXT Task", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-text").assertTextContains("* NEXT Task", substring = true)
        // Правка — dirty, один шаг undo откатывает её (AC-19).
        composeRule.onNodeWithTag("editor-status-flags", useUnmergedTree = true)
            .assertTextEquals("*UUU:----F1")
        composeRule.onNodeWithTag("editor-undo").performClick()
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText("* TODO Task", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun mxOrgTodo_withoutHeadline_showsMessageAndKeepsTheBuffer() {
        setRouteContent("plain text\nmore text\n")

        openPalette()
        composeRule.onNodeWithTag("mx-item-org-todo").performClick()

        composeRule.onNodeWithTag("editor-mx-no-headline").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.editor_mx_no_headline))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("editor-text").assertTextContains("plain text", substring = true)
        composeRule.onNodeWithTag("editor-undo").assertIsNotEnabled()
    }

    @Test
    fun mxSchedule_insertsPlanningLineThroughDatePicker() {
        setRouteContent("* Task\nBody\n")

        openPalette()
        composeRule.onNodeWithTag("mx-item-org-schedule").performClick()

        // FR-E3/FR-P4: командный DatePicker (отдельный от S-024 FR-D),
        // записи нет → «Убрать дату» скрыта.
        composeRule.onNodeWithTag("editor-mx-date-picker").assertIsDisplayed()
        composeRule.onNodeWithTag("editor-mx-planning-remove").assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.editor_date_picker_ok)).performClick()

        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText("SCHEDULED: <", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("SCHEDULED: <", substring = true)
    }

    @Test
    fun mxSchedule_removeDeletesTheExistingPlanningEntry() {
        setRouteContent("* Task\nSCHEDULED: <2026-11-20 Fri>\nBody\n")

        openPalette()
        composeRule.onNodeWithTag("mx-item-org-schedule").performClick()

        // Запись есть → «Убрать дату» доступна; она удаляет planning-строку.
        composeRule.onNodeWithTag("editor-mx-date-picker").assertIsDisplayed()
        composeRule.onNodeWithTag("editor-mx-planning-remove").performClick()

        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText("SCHEDULED:", substring = true)
                .fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("editor-text").assertTextContains("Body", substring = true)
        composeRule.onNodeWithTag("editor-mx-date-picker").assertDoesNotExist()
    }

    // ------------------------------------------------------------------
    // org-id-get-create (S-009 §18 FR-ID7, T-236)
    // ------------------------------------------------------------------

    private fun editorText(): String {
        val config = composeRule.onNodeWithTag("editor-text").fetchSemanticsNode().config
        // BasicTextField отдаёт EditableText (Text может отсутствовать).
        return if (config.contains(SemanticsProperties.Text)) {
            config[SemanticsProperties.Text].joinToString("\n") { it.text }
        } else {
            config.getOrElse(SemanticsProperties.EditableText) { AnnotatedString("") }.text
        }
    }

    @Test
    fun mxIdGetCreate_createsUuidOnce_andRepeatReportsExisting() {
        // A title before the first headline makes a stale caret=0 observable.
        setRouteContent("#+TITLE: Demo\n\n* Task\nBody\n")

        openPalette()
        composeRule.onNodeWithTag("mx-item-org-id-get-create").performClick()

        // :ID: с UUID появился в тексте одним изменением буфера.
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText(":ID: ", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        val created = editorText()
        val uuid = Regex(
            ":ID: ([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})",
        ).find(created)?.groupValues?.get(1)
        assertTrue("a UUID was written", uuid != null)
        composeRule.onNodeWithTag("editor-status-flags", useUnmergedTree = true)
            .assertTextEquals("*UUU:----F1")

        // T-387: повтор ДО undo/redo — начальный caret поля обязан быть уже
        // известен VM; иначе rebase внешней M-x правки сбрасывает его на 0.
        openPalette()
        composeRule.onNodeWithTag("mx-item-org-id-get-create").performClick()
        composeRule.onNodeWithTag("editor-id-exists").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.editor_id_exists))
            .assertIsDisplayed()
        assertEquals(created, editorText())

        // Один шаг undo откатывает правку целиком; redo возвращает тот же UUID.
        composeRule.onNodeWithTag("editor-undo").performClick()
        composeRule.waitUntil(5000) { !editorText().contains(":ID:") }
        composeRule.onNodeWithTag("editor-redo").performClick()
        composeRule.waitUntil(5000) { editorText().contains(":ID: $uuid") }
        assertEquals(created, editorText())
    }

    @Test
    fun mxIdGetCreate_withoutHeadline_showsMessageAndKeepsTheBuffer() {
        setRouteContent("plain text\nmore text\n")

        openPalette()
        composeRule.onNodeWithTag("mx-item-org-id-get-create").performClick()

        composeRule.onNodeWithTag("editor-mx-no-headline").assertIsDisplayed()
        composeRule.onNodeWithTag("editor-text").assertTextContains("plain text", substring = true)
        composeRule.onNodeWithTag("editor-undo").assertIsNotEnabled()
    }
}
