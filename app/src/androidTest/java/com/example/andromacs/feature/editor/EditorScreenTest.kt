package com.example.andromacs.feature.editor

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.material3.MaterialTheme
import kotlin.math.abs
import androidx.compose.ui.input.key.KeyEvent
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.R
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.EditorWindow
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.ConflictResolution
import com.example.andromacs.core.io.save.SaveConflict
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.feature.outline.NarrowingSession
import com.example.andromacs.feature.mx.MxCommands
import com.example.andromacs.feature.occur.OccurController
import com.example.andromacs.ui.keys.performKeyInput
import com.example.andromacs.ui.navigation.BackSignals
import com.example.andromacs.ui.navigation.NavState
import com.example.andromacs.ui.navigation.NavigationBackHandler
import com.example.andromacs.ui.navigation.Screen
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented UI tests for the editor screen (T-028).
 *
 * Not executed in the current no-SDK environment (no emulator/device).
 */
@RunWith(AndroidJUnit4::class)
class EditorScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val buffer = EditorBuffer.fromText("* TODO Task\nBody\n")

    @Test
    fun loaded_showsFileNameTextFieldAndDisabledSave() {
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                )
            }
        }

        composeRule.onNodeWithTag("editor-status-text")
            .assertTextContains("todo.org (Org)", substring = true)
        composeRule.onNodeWithTag("editor-text").assertIsDisplayed()
        composeRule.onNodeWithTag("editor-save").assertIsNotEnabled()
    }

    @Test
    fun dirty_showsUnsavedMarker() {
        val dirty = buffer.withEditableText("* TODO Task\nChanged\n")
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(dirty),
                )
            }
        }

        composeRule.onNodeWithTag("editor-status-flags", useUnmergedTree = true)
            .assertTextEquals("*UUU:----F1")
    }

    @Test
    fun dirty_enablesSaveButton() {
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer.withEditableText("changed\n")),
                )
            }
        }

        composeRule.onNodeWithTag("editor-save").assertIsEnabled()
    }

    @Test
    fun saveError_showsBanner() {
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer.withEditableText("changed\n")),
                    saveState = EditorSaveState.Error(SaveErrorCode.PROVIDER_ERROR),
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.editor_save_provider_error))
            .assertIsDisplayed()
    }

    @Test
    fun undoRedo_buttonsReflectAvailability() {
        var undone = 0
        var redone = 0
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                    canUndo = true,
                    canRedo = false,
                    onUndo = { undone++ },
                    onRedo = { redone++ },
                )
            }
        }

        composeRule.onNodeWithTag("editor-undo").assertIsEnabled().performClick()
        composeRule.onNodeWithTag("editor-redo").assertIsNotEnabled()
        composeRule.runOnIdle { assertEquals(1, undone) }
        assertEquals(0, redone)
    }

    @Test
    fun conflictDialog_offersThreeActions() {
        val conflict = SaveConflict(
            relativePath = "todo.org",
            manifestFingerprint = FileFingerprint.of("old\n".toByteArray()),
            externalFingerprint = FileFingerprint.of("external\n".toByteArray()),
        )
        var selected: ConflictResolution? = null
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer.withEditableText("changed\n")),
                    saveState = EditorSaveState.Conflict(conflict),
                    onResolveConflict = { resolution -> selected = resolution },
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.editor_conflict_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.editor_conflict_use_mine))
            .performClick()
        composeRule.runOnIdle { assertEquals(ConflictResolution.USE_MINE, selected) }
    }

    @Test
    fun discardDialog_offersStayAndDiscard() {
        var stayed = false
        var discarded = false
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer.withEditableText("changed")),
                    confirmDiscard = true,
                    onStay = { stayed = true },
                    onDiscard = { discarded = true },
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.editor_discard_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.editor_stay)).performClick()
        composeRule.runOnIdle { assertTrue(stayed) }

        composeRule.onNodeWithText(context.getString(R.string.editor_discard_confirm)).performClick()
        composeRule.runOnIdle { assertTrue(discarded) }
    }

    @Test
    fun narrowed_showsTheSegmentInTheStatusLine_andTapWidens() {
        var shownAll = false
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                    narrowing = EditorNarrowingState(
                        window = EditorWindow(startLine = 0, endExclusive = 1),
                        title = "Task",
                    ),
                    onShowWholeFile = { shownAll = true },
                )
            }
        }

        composeRule.onNodeWithTag("editor-narrow-banner", useUnmergedTree = true)
            .assertTextEquals(context.getString(R.string.editor_narrow_banner, "Task"))
        // Кнопка верхнего баннера ушла: тап по строке статуса показывает файл.
        composeRule.onNodeWithTag("editor-status").performClick()
        composeRule.runOnIdle { assertTrue(shownAll) }
    }

    @Test
    fun notNarrowed_hasNoBannerAndNoWidenAction() {
        var widened = false
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                    onShowWholeFile = { widened = true },
                )
            }
        }

        composeRule.onNodeWithTag("editor-status-text")
            .assertTextContains("todo.org (Org)", substring = true)
        // D-4 ревью: тест должен проверять ОТСУТСТВИЕ баннера и действия, а не
        // повторять loaded-проверку строки статуса.
        composeRule.onAllNodesWithTag("editor-narrow-banner", useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onNodeWithTag("editor-status").performClick()
        composeRule.runOnIdle { assertFalse(widened) }
    }

    @Test
    fun focusLost_showsExplanationAndTapClearsIt() {
        // D-2/D-4 ревью: «фокус потерян» — единственное состояние, где window
        // уже null, но тап по строке обязан снимать объяснение и сужение.
        var shownAll = false
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                    narrowing = EditorNarrowingState(title = "Task", focusLost = true),
                    onShowWholeFile = { shownAll = true },
                )
            }
        }

        composeRule.onNodeWithTag("editor-narrow-focus-lost", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onAllNodesWithTag("editor-narrow-banner", useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onNodeWithTag("editor-status").performClick()
        composeRule.runOnIdle { assertTrue(shownAll) }
    }

    @Test
    fun statusLine_showsPercentThenBotAtTheEndOfTheBuffer() {
        // D-4 ревью: вывод `N%`/`Bot` строки статуса не был покрыт.
        setRouteContent("one\ntwo\nthree\nfour\n")
        emacsFocusAndHome()
        composeRule.onNodeWithTag("editor-status-text", useUnmergedTree = true)
            .assertTextContains("0%", substring = true)

        // M-> — конец буфера: последняя строка, значит Bot.
        pressKey(
            AndroidKeyEvent.KEYCODE_PERIOD,
            AndroidKeyEvent.META_ALT_ON or AndroidKeyEvent.META_SHIFT_ON,
        )
        composeRule.onNodeWithTag("editor-status-text", useUnmergedTree = true)
            .assertTextContains("Bot", substring = true)
    }

    @Test
    fun windowedFieldShowsOnlyTheWindowText() {
        // T-158/S-029: above the threshold the field holds the window range.
        val lines = (0 until 8000).map { "* line $it ${"x".repeat(20)}" }
        val large = EditorBuffer.fromText(lines.joinToString("\n", postfix = "\n"))
        val window = EditorWindow(startLine = 0, endExclusive = 400)
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "large.org",
                    state = EditorState.Loaded(large),
                    windowState = EditorWindowState(window = window, startOffset = 0),
                )
            }
        }

        composeRule.onNodeWithTag("editor-text").assertTextContains("* line 0 ", substring = true)
        composeRule.onNodeWithTag("editor-text").assertTextContains("* line 399 ", substring = true)
        // A line after the window is not part of the field text.
        composeRule.onAllNodesWithText("* line 500 ", substring = true).assertCountEquals(0)
    }

    @Test
    fun belowThresholdDocumentKeepsTheWholeFileField() {
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                    windowState = EditorWindowState(),
                )
            }
        }

        composeRule.onNodeWithTag("editor-text").assertTextContains("* TODO Task", substring = true)
    }

    @Test
    fun error_showsRetryAction() {        var retried = false
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "missing.org",
                    state = EditorState.Error(EditorErrorReason.NOT_IN_MIRROR),
                    onRetry = { retried = true },
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.editor_error_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.editor_retry)).performClick()
        composeRule.runOnIdle { assertTrue(retried) }
    }

    // ------------------------------------------------------------------
    // M-x редактора (S-038 TC-10, ред. M53, T-235)
    // ------------------------------------------------------------------

    /** Fake mirror: один файл с заданным содержимым (паттерн JVM-тестов VM). */
    private class FakeRouteRepository(private val text: String) : EditorDocumentRepository {
        override suspend fun load(relativePath: String): EditorLoadResult =
            EditorLoadResult.Loaded(EditorBuffer.fromText(text))
    }

    private class FakeRouteSaveRepository : EditorSaveRepository {
        var calls: Int = 0
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome {
            calls++
            return SaveOutcome.Error(SaveErrorCode.PROVIDER_ERROR)
        }
    }

    /** EditorRoute с fake-репозиториями: реальный VM + экран, как в проде. */
    private fun setRouteContent(
        text: String,
        saveRepository: FakeRouteSaveRepository = FakeRouteSaveRepository(),
        initialStartLine: Int? = null,
        initialReplaceRegex: Boolean? = null,
        truncateLinesEnabled: Boolean = false,
        onToggleTruncateLines: () -> Unit = {},
        onOpenAgenda: (() -> Unit)? = null,
    ) {
        composeRule.setContent {
            AndromacsTheme {
                EditorRoute(
                    relativePath = "todo.org",
                    repository = FakeRouteRepository(text),
                    saveRepository = saveRepository,
                    onBack = {},
                    initialStartLine = initialStartLine,
                    initialReplaceRegex = initialReplaceRegex,
                    truncateLinesEnabled = truncateLinesEnabled,
                    onToggleTruncateLines = onToggleTruncateLines,
                    onOpenAgenda = onOpenAgenda,
                )
            }
        }
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun openPalette() {
        composeRule.onNodeWithTag("editor-mx-fab").performClick()
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("mx-sheet").fetchSemanticsNodes().isNotEmpty()
        }
    }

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
    fun mxFab_opensPaletteWithTheFourteenEditorCommands() {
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
        val editorIds = listOf(
            "org-todo", "org-schedule", "org-deadline", "org-id-get-create",
            "isearch-forward", "kill-buffer", "list-buffers", "occur",
            "org-time-stamp", "save-buffer", "switch-to-buffer", "undo", "undo-redo", "widen",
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
        composeRule.onNodeWithTag("mx-item-org-query").assertDoesNotExist()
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
        setRouteContent("* Task\nBody\n")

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

        // Один шаг undo откатывает правку целиком; redo возвращает тот же UUID.
        composeRule.onNodeWithTag("editor-undo").performClick()
        composeRule.waitUntil(5000) { !editorText().contains(":ID:") }
        composeRule.onNodeWithTag("editor-redo").performClick()
        composeRule.waitUntil(5000) { editorText().contains(":ID: $uuid") }

        // Повтор команды: «уже есть», буфер не меняется (значение то же).
        openPalette()
        composeRule.onNodeWithTag("mx-item-org-id-get-create").performClick()
        composeRule.onNodeWithTag("editor-id-exists").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.editor_id_exists))
            .assertIsDisplayed()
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

    // ------------------------------------------------------------------
    // Occur launch hook (S-041 FR-O2, T-239)
    // ------------------------------------------------------------------

    @Test
    fun occurScan_includesUnsavedEdits() {
        // Occur ищет в БУФЕРЕ VM, не в файле: несохранённая правка попадает
        // в корпус (FR-O2, AC-2); dirty-скан хранит null-ревизию (FR-O6).
        val registry = BufferRegistry()
        val controller = OccurController()
        composeRule.setContent {
            AndromacsTheme {
                EditorRoute(
                    relativePath = "todo.org",
                    repository = FakeRouteRepository("* TODO Task\nBody\n"),
                    saveRepository = FakeRouteSaveRepository(),
                    bufferRegistry = registry,
                    onBack = {},
                    occurController = controller,
                )
            }
        }
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.runOnUiThread {
            registry.editor("todo.org")?.onTextChanged("* TODO Task\nzzfresh unsaved\n")
        }
        composeRule.waitForIdle()
        assertTrue(registry.editor("todo.org")?.isDirty == true)

        composeRule.runOnUiThread { controller.open() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-input").performTextInput("zzfresh")
        composeRule.onNodeWithTag("occur-run").performClick()
        composeRule.waitUntil(5000) { registry.occur.value != null }

        assertEquals(listOf(1), registry.occur.value?.matches?.map { it.line })
        assertNull(registry.occur.value?.sourceRevision)
    }

    // ------------------------------------------------------------------
    // Inplace-поиск буфера (S-043 FR-5, T-254)
    // ------------------------------------------------------------------

    /**
     * EditorRoute с hoisted-панелью поиска и единственным диспетчером «Назад»
     * (паттерн AppRoot): M-x isearch-forward открывает панель, «Назад» закрывает.
     */
    private fun setFindRouteContent(text: String) {
        composeRule.setContent {
            val findOpen = remember { mutableStateOf(false) }
            AndromacsTheme {
                NavigationBackHandler(
                    navState = NavState.of(Screen.Agenda).push(Screen.Editor("todo.org")),
                    signals = BackSignals(findPanelOpen = findOpen.value),
                    onCloseDrawer = {},
                    onHandledByScreen = {},
                    onPop = {},
                    onCloseFindPanel = { findOpen.value = false },
                )
                EditorRoute(
                    relativePath = "todo.org",
                    repository = FakeRouteRepository(text),
                    saveRepository = FakeRouteSaveRepository(),
                    onBack = {},
                    findPanelOpen = findOpen.value,
                    onOpenFindPanel = { findOpen.value = true },
                    onCloseFindPanel = { findOpen.value = false },
                )
            }
        }
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun openEditorFindViaMx() {
        openPalette()
        composeRule.onNodeWithTag("mx-input").performTextInput("isearch")
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("mx-item-isearch-forward", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mx-item-isearch-forward", useUnmergedTree = true).performClick()
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-find-bar").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun editorFind_mxIsearchOpensPanel_counterAndCyclicNavigation() {
        // «door» встречается дважды (регистронезависимо): заголовок и тело.
        setFindRouteContent("* TODO Door handle\nthe door falls\n")
        openEditorFindViaMx()
        composeRule.onNodeWithTag("editor-find-count").assertTextEquals("0/0")

        composeRule.onNodeWithTag("editor-find-input").performClick()
        composeRule.onNodeWithTag("editor-find-input").performTextInput("door")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-find-count").assertTextEquals("1/2")

        composeRule.onNodeWithTag("editor-find-next").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-find-count").assertTextEquals("2/2")
        // Циклически: 2/2 → 1/2.
        composeRule.onNodeWithTag("editor-find-next").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-find-count").assertTextEquals("1/2")
    }

    @Test
    fun editorFind_regexToggleAndError() {
        setFindRouteContent("* TODO Door handle\nthe door falls\n")
        openEditorFindViaMx()
        composeRule.onNodeWithTag("editor-find-input").performClick()
        composeRule.onNodeWithTag("editor-find-input").performTextInput("do+r")
        composeRule.waitForIdle()
        // Подстрока «do+r» буквально не встречается → 0/0.
        composeRule.onNodeWithTag("editor-find-count").assertTextEquals("0/0")
        // Regex-режим: «do+r» матчит «door» тела (регистрозависимо, Java) → 1/1.
        composeRule.onNodeWithTag("editor-find-mode").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-find-count").assertTextEquals("1/1")
        // Некорректный regex — ошибка в панель, счётчик 0/0, текст цел.
        composeRule.onNodeWithTag("editor-find-input").performTextClearance()
        composeRule.onNodeWithTag("editor-find-input").performTextInput("[unclosed")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-find-error").assertIsDisplayed()
        composeRule.onNodeWithTag("editor-find-count").assertTextEquals("0/0")
        composeRule.onNodeWithTag("editor-text").assertTextContains("Door handle", substring = true)
    }

    @Test
    fun editorFind_backClosesPanelFirst() {
        setFindRouteContent("* TODO Door handle\nthe door falls\n")
        openEditorFindViaMx()
        composeRule.onNodeWithTag("editor-find-input").performClick()
        composeRule.onNodeWithTag("editor-find-input").performTextInput("door")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-find-count").assertTextEquals("1/2")

        // «Назад» закрывает панель (CloseFindPanel), редактор остаётся. IME
        // потребляет первый «Назад» — гасим клавиатуру, затем закрываем панель.
        Espresso.closeSoftKeyboard()
        Espresso.pressBack()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-find-bar").assertDoesNotExist()
        composeRule.onNodeWithTag("editor-text").assertIsDisplayed()
    }

    @Test
    fun editorFind_dirtyBufferTextIsSearched() {
        // Корпус — живой буфер (editableText), dirty-правки входят в поиск.
        val dirty = buffer.withEditableText("* TODO Task\nzzfresh unsaved\n")
        composeRule.setContent {
            val findOpen = remember { mutableStateOf(true) }
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(dirty),
                    findPanelOpen = findOpen.value,
                    onOpenFindPanel = { findOpen.value = true },
                    onCloseFindPanel = { findOpen.value = false },
                )
            }
        }
        composeRule.onNodeWithTag("editor-find-input").performClick()
        composeRule.onNodeWithTag("editor-find-input").performTextInput("zzfresh")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-find-count").assertTextEquals("1/1")
    }

    @Test
    fun editorFind_matchOutsideWindow_shiftsWindowToMatch() {
        // S-029: буфер > 150 KiB → окно в начале файла; матч «marker» далеко
        // за окном — поиск сдвигает окно к строке матча (VM.jumpToLine).
        val text = buildString {
            for (i in 0 until 12000) append("filler line $i with extra padding text\n")
            append("* marker target\n")
        }
        setFindRouteContent(text)
        openEditorFindViaMx()
        composeRule.onNodeWithTag("editor-find-input").performClick()
        composeRule.onNodeWithTag("editor-find-input").performTextInput("marker")
        composeRule.waitForIdle()
        // Матч найден по всему буферу (счётчик 1/1) — до сдвига окна.
        composeRule.onNodeWithTag("editor-find-count").assertTextEquals("1/1")
        // Окно S-029 сдвинулось к строке матча — marker появился в поле.
        composeRule.waitUntil(15000) {
            composeRule.onAllNodesWithText("marker", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-text").assertTextContains("marker", substring = true)
    }

    @Test
    fun editorFind_lastMatchInTheDocumentSitsNearTheTop() {
        // T-262 круг 2 (dogfood): матч у КОНЦА документа тоже встаёт на ~10%
        // верха. Пока панель поиска открыта, поле получает нижний отступ
        // ≈ viewport − gap (без него scrollTo клампится maxValue и матч у
        // последней строки остаётся внизу).
        val lines = (0 until 120).map { if (it == 119) "last marker" else "* line $it" }
        setFindRouteContent(lines.joinToString("\n") + "\n")
        openEditorFindViaMx()
        composeRule.onNodeWithTag("editor-find-input").performClick()
        composeRule.onNodeWithTag("editor-find-input").performTextInput("marker")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-find-count").assertTextEquals("1/1")
        composeRule.waitForIdle()

        val node = composeRule.onNodeWithTag("editor-text").fetchSemanticsNode()
        // Геометрия поля в тесте непостоянна (IME панорамирует/меняет окно,
        // boundsInRoot обрезан видимой частью) — поэтому проверяем инварианты,
        // не зависящие от абсолютной высоты viewport:
        // 1) цель скролла НЕ клампится maxValue (без нижнего отступа панели
        //    поиска у последней строки scroll == maxValue);
        // 2) матч стоит в видимой области поля у верха (у прежнего клампинга
        //    он оставался внизу). Точные «10%» для редактора меряются в
        //    outline/occur-тестах (там геометрия стабильна): здесь окно
        //    прыгает под IME, и boundsInRoot поля обрезан.
        val visibleHeight = node.boundsInRoot.height
        val scrollRange = node.config[SemanticsProperties.VerticalScrollAxisRange]
        val scroll = scrollRange.value()
        val maxScroll = scrollRange.maxValue()
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        node.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult]
            .action?.invoke(layouts)
        val layout = layouts.first()
        val text = layout.layoutInput.text
        val matchLine = layout.getLineForOffset(text.lastIndexOf("marker").coerceAtLeast(0))
        val matchTopInField = layout.getLineTop(matchLine) - scroll
        assertTrue(
            "скролл не клампится maxValue (нижний отступ панели поиска): " +
                "scroll=$scroll, max=$maxScroll, lineTop=${layout.getLineTop(matchLine)}",
            scroll <= maxScroll - 1f,
        )
        assertTrue(
            "матч у конца документа в видимой части поля (не внизу и не под " +
                "клампингом): top=$matchTopInField, visible=$visibleHeight, scroll=$scroll",
            matchTopInField >= 0f && matchTopInField <= visibleHeight,
        )
    }

    // ------------------------------------------------------------------
    // Query-replace буфера (S-044 FR-R1, T-256)
    // ------------------------------------------------------------------

    /** M-x → диалог ввода replace (тег пункта палитры mx-item-<id>). */
    private fun openReplaceViaMx(query: String, itemTag: String) {
        openPalette()
        composeRule.onNodeWithTag("mx-input").performTextInput(query)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag(itemTag, useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(itemTag, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("replace-input").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun fillReplaceDialog(pattern: String, replacement: String) {
        composeRule.onNodeWithTag("replace-input").performClick()
        composeRule.onNodeWithTag("replace-input").performTextInput(pattern)
        composeRule.onNodeWithTag("replace-with").performClick()
        composeRule.onNodeWithTag("replace-with").performTextInput(replacement)
        composeRule.onNodeWithTag("replace-run").performClick()
        Espresso.closeSoftKeyboard()
    }

    @Test
    fun queryReplace_literalConfirm_replacesEachMatch_undoRestoresOneByOne() {
        // Курсор whole-file режима в конце текста → wrap к первому матчу.
        setRouteContent("* TODO door handle\nthe door falls\n")
        openReplaceViaMx("query-replace", "mx-item-query-replace")
        fillReplaceDialog("door", "window")
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("replace-confirm").fetchSemanticsNodes().isNotEmpty()
        }
        // Wrap-пометка и подсветка текущего матча; текст ещё не менялся.
        composeRule.onNodeWithTag("replace-info").assertTextContains("с начала буфера", substring = true)
        composeRule.onNodeWithTag("editor-text").assertTextContains("door handle", substring = true)

        composeRule.onNodeWithTag("replace-confirm").performClick()
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText("window handle", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-text").assertTextContains("the door falls", substring = true)

        composeRule.onNodeWithTag("replace-confirm").performClick()
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText("the window falls", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        // Обход исчерпан: панель ушла, отчёт «Заменено: 2».
        composeRule.onNodeWithTag("replace-confirm").assertDoesNotExist()
        composeRule.onNodeWithTag("replace-done").assertTextEquals("Заменено: 2")

        // Undo откатывает ПО ОДНОЙ замене (AC-2).
        composeRule.onNodeWithTag("editor-undo").performClick()
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText("the door falls", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-text").assertTextContains("window handle", substring = true)
        composeRule.onNodeWithTag("editor-undo").performClick()
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText("door handle", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-save").assertIsNotEnabled()
    }

    @Test
    fun queryReplace_regexpError_shownBeforeStart_textUntouched() {
        setRouteContent("* TODO Door handle\nthe door falls\n")
        openReplaceViaMx("query-replace-regexp", "mx-item-query-replace-regexp")
        fillReplaceDialog("[unclosed", "x")
        // Ошибка компиляции — В ДИАЛОГЕ до начала обхода (FR-R1.4): диалог
        // остаётся, панели подтверждения нет, текст не изменился.
        composeRule.onNodeWithTag("replace-error").assertIsDisplayed()
        composeRule.onNodeWithTag("replace-input").assertIsDisplayed()
        composeRule.onNodeWithTag("replace-confirm").assertDoesNotExist()
        composeRule.onNodeWithTag("editor-text").assertTextContains("Door handle", substring = true)
        composeRule.onNodeWithTag("editor-save").assertIsNotEnabled()
    }

    @Test
    fun queryReplace_skipAndStop_keepAppliedAndReportCount() {
        setRouteContent("cat cat cat\n")
        openReplaceViaMx("query-replace", "mx-item-query-replace")
        fillReplaceDialog("cat", "dog")
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("replace-confirm").fetchSemanticsNodes().isNotEmpty()
        }
        // Пропуск (n): первый матч (wrap от курсора в конце) не заменён.
        composeRule.onNodeWithTag("replace-skip").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("replace-info").assertTextContains("Заменено: 0", substring = true)
        composeRule.onNodeWithTag("editor-text").assertTextContains("cat cat cat", substring = true)

        composeRule.onNodeWithTag("replace-confirm").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("replace-info").assertTextContains("Заменено: 1", substring = true)
        // Стоп (q): применённое остаётся, сессия закрыта с отчётом.
        composeRule.onNodeWithTag("replace-stop").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("replace-confirm").assertDoesNotExist()
        composeRule.onNodeWithTag("replace-done").assertTextEquals("Заменено: 1")
        composeRule.onNodeWithTag("editor-text").assertTextContains("cat dog cat", substring = true)
    }

    @Test
    fun queryReplace_all_replacesRemainingWithoutConfirmations() {
        setRouteContent("cat cat\n")
        openReplaceViaMx("query-replace", "mx-item-query-replace")
        fillReplaceDialog("cat", "dog")
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("replace-all").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("replace-all").performClick()
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText("dog dog", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("replace-confirm").assertDoesNotExist()
        composeRule.onNodeWithTag("replace-done").assertTextEquals("Заменено: 2")
        // «Все» — серия undo-шагов: один undo возвращает один матч
        // (wrap-порядок: заменены 0, затем 4; undo откатывает последний).
        composeRule.onNodeWithTag("editor-undo").performClick()
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText("dog cat", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun queryReplace_matchOutsideWindow_shiftsWindowToMatch() {
        // S-029: буфер > 150 KiB; матч «marker» далеко за окном — сессия
        // сдвигает окно к строке матча (инфраструктура T-254).
        val text = buildString {
            for (i in 0 until 12000) append("filler line $i with extra padding text\n")
            append("* marker target\n")
        }
        setRouteContent(text)
        openReplaceViaMx("query-replace", "mx-item-query-replace")
        fillReplaceDialog("marker", "found")
        composeRule.waitUntil(15000) {
            composeRule.onAllNodesWithTag("replace-confirm").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitUntil(15000) {
            composeRule.onAllNodesWithText("marker", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-text").assertTextContains("marker", substring = true)
        composeRule.onNodeWithTag("replace-confirm").performClick()
        composeRule.waitUntil(15000) {
            composeRule.onAllNodesWithText("found target", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-text").assertTextContains("found target", substring = true)
    }

    // ------------------------------------------------------------------
    // Вход из outline: автодиалог замены (S-044 FR-R4, T-265)
    // ------------------------------------------------------------------

    @Test
    fun initialReplaceRegex_literal_opensDialogOnce_cancelKeepsText() {
        setRouteContent("door handle\nthe door falls\n", initialReplaceRegex = false)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("replace-input").fetchSemanticsNodes().isNotEmpty()
        }
        // Литеральный режим — заголовок диалога без «(regex)».
        composeRule.onNodeWithText(context.getString(R.string.replace_input_title))
            .assertIsDisplayed()

        // Отмена: редактор открыт, текст не изменён, буфер чист (без автосейва).
        composeRule.onNodeWithText(context.getString(R.string.editor_date_picker_cancel))
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("replace-input").assertDoesNotExist()
        composeRule.onNodeWithTag("editor-text").assertTextContains("the door falls", substring = true)
        composeRule.onNodeWithTag("editor-save").assertIsNotEnabled()

        // Одноразовый флаг: рекомпозиция не открывает диалог заново.
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("replace-input").assertDoesNotExist()
    }

    @Test
    fun initialReplaceRegex_regexp_opensRegexpDialog() {
        setRouteContent("door handle\n", initialReplaceRegex = true)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("replace-input").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(context.getString(R.string.replace_input_title_regex))
            .assertIsDisplayed()
    }

    @Test
    fun editorEntryWithoutInitialReplaceRegex_doesNotOpenDialog() {
        setRouteContent("door handle\n")
        composeRule.onNodeWithTag("editor-text").assertIsDisplayed()
        composeRule.onNodeWithTag("replace-input").assertDoesNotExist()
    }

    @Test
    fun initialStartLine_positionsCursorForTheReplaceTraversal() {
        // Курсор на строке 1 («bbb»): матч впереди — обход без wrap-пометки.
        // Если бы позиционирование не применилось (курсор в конце текста),
        // сессия нашла бы «bbb» только через wrap.
        setRouteContent("aaa\nbbb\nccc\n", initialStartLine = 1, initialReplaceRegex = false)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("replace-input").fetchSemanticsNodes().isNotEmpty()
        }
        fillReplaceDialog("bbb", "zzz")
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("replace-confirm").fetchSemanticsNodes().isNotEmpty()
        }
        val info = composeRule.onNodeWithTag("replace-info")
            .fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .joinToString("\n") { text -> text.text }
        assertTrue("нет wrap-пометки: $info", !info.contains("с начала буфера"))
        composeRule.onNodeWithTag("replace-confirm").performClick()
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText("aaa\nzzz\nccc", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    // ------------------------------------------------------------------
    // Emacs-клавиши (S-047, T-268): аппаратный путь (FR-3). Поведенческие
    // ассерты: после перемещения курсора ввод символа показывает, ГДЕ он
    // landed (текст — источник правды, без selection-semantics). Реальный VM
    // через setRouteContent. KeyBar-путь (FR-2) удалён вместе с панелью
    // (T-274, 2026-12-02).
    // ------------------------------------------------------------------

    private fun pressKey(code: Int, metaState: Int = 0) {
        composeRule.onNodeWithTag("editor-text").performKeyPress(
            KeyEvent(
                AndroidKeyEvent(0L, 0L, AndroidKeyEvent.ACTION_DOWN, code, 0, metaState),
            ),
        )
        composeRule.waitForIdle()
    }

    private fun emacsFocusAndHome() {
        composeRule.onNodeWithTag("editor-text").performClick()
        composeRule.waitForIdle()
        // M-< (Alt+Shift+,): point в начало буфера — детерминированная база.
        pressKey(
            AndroidKeyEvent.KEYCODE_COMMA,
            AndroidKeyEvent.META_ALT_ON or AndroidKeyEvent.META_SHIFT_ON,
        )
    }

    @Test
    fun emacsHardware_ctrlE_ctrlA_moveCursorToLineBounds() {
        setRouteContent("ab\ncd\n")
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_E, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("X")
        composeRule.onNodeWithTag("editor-text").assertTextContains("abX\ncd", substring = true)
        pressKey(AndroidKeyEvent.KEYCODE_A, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("Y")
        composeRule.onNodeWithTag("editor-text").assertTextContains("YabX\ncd", substring = true)
    }

    @Test
    fun emacsHardware_ctrlF_ctrlB_moveByChar() {
        setRouteContent("ab\ncd\n")
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_F, AndroidKeyEvent.META_CTRL_ON)
        pressKey(AndroidKeyEvent.KEYCODE_F, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("X")
        composeRule.onNodeWithTag("editor-text").assertTextContains("abX\ncd", substring = true)
        pressKey(AndroidKeyEvent.KEYCODE_B, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("Y")
        composeRule.onNodeWithTag("editor-text").assertTextContains("abYX\ncd", substring = true)
    }

    @Test
    fun emacsHardware_altF_movesByWord() {
        setRouteContent("hello world\n")
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_F, AndroidKeyEvent.META_ALT_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("X")
        composeRule.onNodeWithTag("editor-text").assertTextContains("helloX world", substring = true)
    }

    @Test
    fun emacsHardware_ctrlN_movesToNextLine() {
        setRouteContent("ab\ncd\n")
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("X")
        composeRule.onNodeWithTag("editor-text").assertTextContains("ab\nXcd", substring = true)
    }

    @Test
    fun emacsHardware_ctrlN_ctrlP_stepThroughEmptyLines() {
        // Ретест владельца (T-334, ee02cd1): курсор на ПУСТОЙ строке — C-n
        // обязан идти вниз (прежде визуальный шаг считал пустую строку
        // предыдущей и целился в неё же — no-op), C-p — на предыдущую, не
        // через одну.
        setRouteContent("first\n\n\nlast\n")
        emacsFocusAndHome()

        // C-n ×3: строка 0 → пустая 1 → пустая 2 → «last».
        repeat(3) { pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON) }
        composeRule.onNodeWithTag("editor-text").performTextInput("X")
        // При залипании на пустой строке X вставился бы в неё («first\n\nX…»).
        composeRule.onNodeWithTag("editor-text").assertTextContains("first\n\n\nXlast", substring = true)

        // C-p с «last» на пустую 2, затем с пустой 2 — на пустую 1 (не
        // через одну на строку 0).
        repeat(2) { pressKey(AndroidKeyEvent.KEYCODE_P, AndroidKeyEvent.META_CTRL_ON) }
        composeRule.onNodeWithTag("editor-text").performTextInput("Y")
        // Скачок через строку дал бы Y на строке 0 с goal-столбцом 1 («fYirst…»).
        composeRule.onNodeWithTag("editor-text").assertTextContains("first\nY\n\nXlast", substring = true)
    }

    @Test
    fun emacsHardware_ctrlL_onAnEmptyLine_centersTheEmptyLineItself() {
        // D4-1 ревью круга 4: C-l на пустой строке строит позицию по САМОЙ
        // пустой строке (прежде probe относил курсор к предыдущей — центр
        // строился по чужой строке). Фикстура — равные строки по 10 символов:
        // строка 90 (пустая) начинается ровно на offset 900.
        val text = buildString {
            repeat(90) { append("%09d\n".format(it)) }
            append("\n")
            repeat(90) { append("%09d\n".format(100 + it)) }
        }
        setRouteContent(text)
        emacsFocusAndHome()
        repeat(90) { pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON) }
        composeRule.waitForIdle()
        assertEquals("курсор на пустой строке 90", 900, fieldGeometry().selection.start)

        // C-l (центр): середина ПУСТОЙ строки — в середине видимой области;
        // центрирование предыдущей строки даёт сдвиг ровно на lineHeight.
        pressKey(AndroidKeyEvent.KEYCODE_L, AndroidKeyEvent.META_CTRL_ON)
        composeRule.waitForIdle()
        val g = fieldGeometry()
        val pad = 16f * composeRule.density.density
        val lineHeight = (g.lineBottom - g.lineTop).toFloat()
        val mid = (g.lineTop + g.lineBottom) / 2f + pad
        assertTrue(
            "центр по пустой строке: mid=$mid, viewport=${g.viewport}",
            kotlin.math.abs(mid - g.viewport / 2f) <= lineHeight * 0.75f,
        )
    }

    @Test
    fun emacsHardware_unboundCtrlJ_doesNotMovePoint() {
        setRouteContent("ab\ncd\n")
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_J, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("Z")
        // Point остался в 0: Z встал в начало, текст не искажён.
        composeRule.onNodeWithTag("editor-text").assertTextContains("Zab\ncd", substring = true)
    }

    @Test
    fun emacsHardware_altX_opensPalette_withoutInsertingTheLetter() {
        // S-058 FR-4 (T-310): Alt+x — палитра; буква `x` НЕ попадает в текст.
        setRouteContent("ab\ncd\n")
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_X, AndroidKeyEvent.META_ALT_ON)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("mx-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mx-sheet").assertIsDisplayed()
        // Буфер не тронут: Alt+x — команда, а не ввод.
        composeRule.onNodeWithTag("editor-text").assertTextContains("ab\ncd", substring = true)
        composeRule.onNodeWithTag("editor-text").assertTextContains("ab", substring = true)
        composeRule.onNodeWithTag("editor-text").assertTextContains("cd", substring = true)
    }

    @Test
    fun emacsHardware_ctrlG_stopsReplaceTraversal() {
        setRouteContent("cat cat\n")
        openReplaceViaMx("query-replace", "mx-item-query-replace")
        fillReplaceDialog("cat", "dog")
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("replace-confirm").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-text").performClick()
        pressKey(AndroidKeyEvent.KEYCODE_G, AndroidKeyEvent.META_CTRL_ON)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("replace-confirm").fetchSemanticsNodes().isEmpty()
        }
        // Обход остановлен ДО замен: буфер не тронут.
        composeRule.onNodeWithTag("editor-text").assertTextContains("cat cat", substring = true)
    }

    @Test
    fun emacsHardware_ctrlS_opensFindPanel_ctrlG_closesIt() {
        // Панель hoisted (паттерн AppRoot): C-s открывает, C-g закрывает.
        composeRule.setContent {
            AndromacsTheme {
                var findOpen by remember { mutableStateOf(false) }
                EditorRoute(
                    relativePath = "todo.org",
                    repository = FakeRouteRepository("ab\ncd\n"),
                    saveRepository = FakeRouteSaveRepository(),
                    onBack = {},
                    findPanelOpen = findOpen,
                    onOpenFindPanel = { findOpen = true },
                    onCloseFindPanel = { findOpen = false },
                )
            }
        }
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_S, AndroidKeyEvent.META_CTRL_ON)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-find-bar").fetchSemanticsNodes().isNotEmpty()
        }
        pressKey(AndroidKeyEvent.KEYCODE_G, AndroidKeyEvent.META_CTRL_ON)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-find-bar").fetchSemanticsNodes().isEmpty()
        }
        // Буфер не тронут клавишами.
        composeRule.onNodeWithTag("editor-text").assertTextContains("ab\ncd", substring = true)
    }

    // ------------------------------------------------------------------
    // Курсор-блок (S-047 FR-5, T-269)
    // ------------------------------------------------------------------

    @Test
    fun emacsCtrlN_atLineEndAndEmptyLine_stepsExactlyOneLine() {
        // Регресс T-273: курсор в конце строки (offset `\n`) и на пустой
        // строке — C-n обязан шагать РОВНО на одну строку (Compose относит
        // offset `\n` к следующей строке; getLineEnd(false) включает `\n`).
        setRouteContent("ab\n\ncd\n")
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_E, AndroidKeyEvent.META_CTRL_ON)
        pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("z")
        composeRule.onNodeWithTag("editor-text").assertTextContains("ab\nz\ncd", substring = true)
        pressKey(AndroidKeyEvent.KEYCODE_A, AndroidKeyEvent.META_CTRL_ON)
        pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("w")
        composeRule.onNodeWithTag("editor-text").assertTextContains("ab\nz\nwcd", substring = true)
    }

    @Test
    fun emacsCtrlN_stepsVisualLineInsideWrappedLogicalLine() {
        // T-273: длинная строка wrap-ится в несколько экранных; C-n обязан
        // шагнуть на следующую ЭКРАННУЮ строку той же логической строки
        // (паритет Emacs visual-line-mode), а не перепрыгнуть логическую.
        val long = "A".repeat(300)
        setRouteContent(long + "\nshort\n")
        emacsFocusAndHome()
        repeat(5) { pressKey(AndroidKeyEvent.KEYCODE_F, AndroidKeyEvent.META_CTRL_ON) }
        pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("z")
        val text = composeRule.onNodeWithTag("editor-text")
            .fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        val zi = text.indexOf('z')
        assertTrue("visual step must stay inside wrapped line 0: zi=$zi", zi in 21..299)
        assertTrue(text.contains("\nshort\n"))
        // Правка сбрасывает goal column (паритет Emacs): курсор после z = 6;
        // C-n/C-p без правок обязаны сохранить эту колонку (goal-пара).
        pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON)
        pressKey(AndroidKeyEvent.KEYCODE_P, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("w")
        val text2 = composeRule.onNodeWithTag("editor-text")
            .fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        assertEquals("goal column must survive the C-n/C-p pair", zi + 1, text2.indexOf('w'))
    }

    // ------------------------------------------------------------------
    // C-l recenter-top-bottom (S-057, T-309)
    // ------------------------------------------------------------------

    /** Текущий layout поля, прокрутка и высота видимой области. */
    private data class FieldGeometry(
        val scroll: Float,
        val lineTop: Int,
        val lineBottom: Int,
        val viewport: Float,
        val selection: TextRange,
        val text: String,
    )

    private fun fieldGeometry(): FieldGeometry {
        val node = composeRule.onNodeWithTag("editor-text").fetchSemanticsNode()
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        val layout = layouts.first()
        val scroll = node.config[SemanticsProperties.VerticalScrollAxisRange].value()
        val plain = layout.layoutInput.text.text
        val selection = if (node.config.contains(SemanticsProperties.TextSelectionRange)) {
            node.config[SemanticsProperties.TextSelectionRange]
        } else {
            TextRange.Zero
        }
        val line = layout.getLineForOffset(
            selection.start.coerceIn(0, maxOf(0, plain.length - 1)),
        )
        return FieldGeometry(
            scroll = scroll,
            // Координаты строки в видимой области поля (не в тексте).
            lineTop = (layout.getLineTop(line) - scroll).toInt(),
            lineBottom = (layout.getLineBottom(line) - scroll).toInt(),
            viewport = node.boundsInRoot.height,
            selection = selection,
            text = plain,
        )
    }

    @Test
    fun emacsHardware_ctrlL_cyclesCenterTopBottomWithoutMovingPoint() {
        // S-057: C-l ставит визуальную строку под point в центр → верх → низ;
        // point/selection/текст не меняются. 200 строк: после трёх C-v точка
        // в середине буфера, и все три стойки достижимы без клампинга.
        val text = buildString { for (i in 0 until 200) append("* line $i\n") }
        setRouteContent(text)
        emacsFocusAndHome()
        repeat(3) { pressKey(AndroidKeyEvent.KEYCODE_V, AndroidKeyEvent.META_CTRL_ON) }
        composeRule.waitForIdle()

        val before = fieldGeometry()
        // Текст поля начинается с верхнего padding 16 dp (см. обработчик).
        val pad = 16f * composeRule.density.density

        fun pressCtrlL() {
            pressKey(AndroidKeyEvent.KEYCODE_L, AndroidKeyEvent.META_CTRL_ON)
            composeRule.waitForIdle()
        }

        fun lineHeight(g: FieldGeometry) = (g.lineBottom - g.lineTop).toFloat()

        // 1) Центр: середина строки — на середине видимой области.
        pressCtrlL()
        val centered = fieldGeometry()
        assertTrue(
            "центр: строка ${centered.lineTop}..${centered.lineBottom}, " +
                "viewport=${centered.viewport}",
            kotlin.math.abs(
                (centered.lineTop + centered.lineBottom) / 2f + pad - centered.viewport / 2f,
            ) <= lineHeight(centered),
        )

        // 2) Верх: строка у верхнего края.
        pressCtrlL()
        val top = fieldGeometry()
        assertTrue(
            "верх: top=${top.lineTop}, viewport=${top.viewport}",
            kotlin.math.abs(top.lineTop + pad) <= lineHeight(top),
        )

        // 3) Низ: строка у нижнего края.
        pressCtrlL()
        val bottom = fieldGeometry()
        assertTrue(
            "низ: bottom=${bottom.lineBottom}, viewport=${bottom.viewport}",
            kotlin.math.abs(bottom.lineBottom + pad - bottom.viewport) <= lineHeight(bottom),
        )

        // Позиция не двигалась и текст не изменился.
        val after = fieldGeometry()
        assertEquals(before.selection, after.selection)
        assertEquals(before.text, after.text)
    }

    @Test
    fun emacsHardware_ctrlL_isInertWhileFindPanelIsOpen() {
        // S-057 FR-6 / §8: при открытой панели поиска C-l не перехватывается
        // (D-2 ревью S-057): фокус в поле запроса, поле редактора не едет.
        val text = buildString { for (i in 0 until 200) append("* line $i\n") }
        setFindRouteContent(text)
        emacsFocusAndHome()
        repeat(2) { pressKey(AndroidKeyEvent.KEYCODE_V, AndroidKeyEvent.META_CTRL_ON) }
        composeRule.waitForIdle()

        // C-s открывает панель поиска и уводит фокус в поле запроса.
        pressKey(AndroidKeyEvent.KEYCODE_S, AndroidKeyEvent.META_CTRL_ON)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-find-bar").fetchSemanticsNodes().isNotEmpty()
        }

        val before = fieldGeometry().scroll
        pressKey(AndroidKeyEvent.KEYCODE_L, AndroidKeyEvent.META_CTRL_ON)
        composeRule.waitForIdle()
        assertEquals(
            "C-l при открытой панели поиска не должен прокручивать поле",
            before,
            fieldGeometry().scroll,
            0.5f,
        )
    }

    @Test
    fun blockCursor_toggle_changesRender() {
        var block by mutableStateOf(true)
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(EditorBuffer.fromText("XXXX\n")),
                    blockCursorEnabled = block,
                )
            }
        }
        composeRule.waitForIdle()
        val on = composeRule.onNodeWithTag("editor-text").captureToImage().toPixelMap()
        block = false
        composeRule.waitForIdle()
        val off = composeRule.onNodeWithTag("editor-text").captureToImage().toPixelMap()
        assertEquals(on.width, off.width)
        assertEquals(on.height, off.height)
        var diff = 0
        for (x in 0 until on.width) {
            for (y in 0 until on.height) {
                if (on[x, y] != off[x, y]) diff++
            }
        }
        // Единственное отличие рендера — слой курсора (блок vs палочка).
        assertTrue("block cursor must change the render (diff=$diff)", diff > 0)
    }

    @Test
    fun blockCursor_emptyText_doesNotCrash() {
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(EditorBuffer.fromText("")),
                    blockCursorEnabled = true,
                )
            }
        }
        composeRule.onNodeWithTag("editor-text").assertIsDisplayed()
    }

    @Test
    fun blockCursor_cursorAtTextEnd_doesNotCrash() {
        // Курсор в конце текста (whole-file initial selection = length):
        // блок рисуется справа от последнего символа (прецедент T-235).
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(EditorBuffer.fromText("ab")),
                    blockCursorEnabled = true,
                )
            }
        }
        composeRule.onNodeWithTag("editor-text").assertIsDisplayed()
    }

    @Test
    fun blockCursor_atNewlinePosition_hasFullCellWidth() {
        // Курсор whole-file initial = length (за финальным \n): блок обязан
        // иметь ширину ячейки, а не 2 dp (иначе неотличим от палочки).
        var block by mutableStateOf(true)
        var expectedBlock by mutableStateOf(Color.Unspecified)
        composeRule.setContent {
            AndromacsTheme {
                expectedBlock = MaterialTheme.colorScheme.primary
                    .copy(alpha = 0.35f)
                    .compositeOver(MaterialTheme.colorScheme.surface)
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(EditorBuffer.fromText("XXXX\nYYYY\n")),
                    blockCursorEnabled = block,
                )
            }
        }
        composeRule.waitForIdle()
        val on = composeRule.onNodeWithTag("editor-text").captureToImage().toPixelMap()
        block = false
        composeRule.waitForIdle()
        val off = composeRule.onNodeWithTag("editor-text").captureToImage().toPixelMap()

        fun matches(c: Color): Boolean =
            abs(c.red - expectedBlock.red) < 0.03f &&
                abs(c.green - expectedBlock.green) < 0.03f &&
                abs(c.blue - expectedBlock.blue) < 0.03f

        fun maxRun(map: androidx.compose.ui.graphics.PixelMap): Int {
            var best = 0
            for (y in 0 until map.height) {
                var run = 0
                for (x in 0 until map.width) {
                    run = if (matches(map[x, y])) run + 1 else 0
                    if (run > best) best = run
                }
            }
            return best
        }

        val onRun = maxRun(on)
        val offRun = maxRun(off)
        assertTrue("block must span a full cell: on=$onRun off=$offRun", onRun >= 15)
        assertTrue("bar must stay thin: on=$onRun off=$offRun", onRun > offRun + 8)
    }

    // ------------------------------------------------------------------
    // truncate-lines (S-048 FR-2/FR-4/FR-7, T-280)
    // ------------------------------------------------------------------

    /** Semantics-ось horizontalScroll узла поля; `null` — скролла нет. */
    private fun horizontalScrollAxis(): ScrollAxisRange? {
        val config = composeRule.onNodeWithTag("editor-text").fetchSemanticsNode().config
        return if (config.contains(SemanticsProperties.HorizontalScrollAxisRange)) {
            config[SemanticsProperties.HorizontalScrollAxisRange]
        } else {
            null
        }
    }

    @Test
    fun truncateLines_on_longLine_hasHorizontalScroll() {
        val long = "A".repeat(300)
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(EditorBuffer.fromText(long + "\nshort\n")),
                    truncateLinesEnabled = true,
                )
            }
        }
        composeRule.waitForIdle()

        val axis = horizontalScrollAxis()
        assertNotNull("truncate ON must expose horizontal scroll", axis)
        assertTrue(
            "long line must be wider than the viewport (max=${axis!!.maxValue()})",
            axis.maxValue() > 0f,
        )
    }

    @Test
    fun truncateLines_off_keepsWrapWithoutHorizontalScroll() {
        val long = "A".repeat(300)
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(EditorBuffer.fromText(long + "\nshort\n")),
                    truncateLinesEnabled = false,
                )
            }
        }
        composeRule.waitForIdle()

        assertNull("wrap mode must not expose horizontal scroll", horizontalScrollAxis())
    }

    @Test
    fun truncateLines_cursorAtEnd_scrollsHorizontally() {
        // Whole-file: начальный курсор = text.length; строка без финального \n,
        // поэтому горизонтальная позиция у конца строки > viewport (FR-4).
        val long = "A".repeat(300)
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(EditorBuffer.fromText(long)),
                    truncateLinesEnabled = true,
                )
            }
        }
        composeRule.waitUntil(5000) {
            (horizontalScrollAxis()?.value() ?: 0f) > 0f
        }
        val axis = horizontalScrollAxis()
        assertNotNull(axis)
        assertTrue("cursor must be scrolled into view", axis!!.value() > 0f)
    }

    @Test
    fun truncateLines_cnCp_stepLogicalLines() {
        // С truncate ON переносов нет: C-n с конца длинной строки обязан
        // перейти на СЛЕДУЮЩУЮ ЛОГИЧЕСКУЮ строку (регресс T-273 наоборот).
        val long = "A".repeat(300)
        setRouteContent(long + "\nsecond\n", truncateLinesEnabled = true)
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_E, AndroidKeyEvent.META_CTRL_ON)
        pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("z")
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("\nsecondz\n", substring = true)
    }

    @Test
    fun mxToggleTruncateLines_dispatches() {
        var toggles = 0
        setRouteContent("text\n", onToggleTruncateLines = { toggles++ })
        openPalette()
        composeRule.onNodeWithTag("mx-input").performTextInput("truncate")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(
            "mx-item-${MxCommands.TOGGLE_TRUNCATE_LINES}",
            useUnmergedTree = true,
        ).performClick()

        composeRule.onNodeWithTag("mx-sheet").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, toggles) }
    }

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
    // ------------------------------------------------------------------
    // S-058 FR-6 (T-313): M-s o — occur из Emacs
    // ------------------------------------------------------------------

    private fun editorFieldText(): String =
        composeRule.onNodeWithTag("editor-text").fetchSemanticsNode()
            .config[SemanticsProperties.EditableText].text

    @Test
    fun metaS_o_opensOccur_hardwarePath_nothingIsInserted() {
        // Аппаратная клавиатура: Alt+s, затем `o` — оба key-события; диалог
        // occur открыт, буфер без `s`/`o`.
        val controller = OccurController()
        composeRule.setContent {
            AndromacsTheme {
                EditorRoute(
                    relativePath = "todo.org",
                    repository = FakeRouteRepository("ab\ncd\n"),
                    saveRepository = FakeRouteSaveRepository(),
                    bufferRegistry = BufferRegistry(),
                    onBack = {},
                    occurController = controller,
                )
            }
        }
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
        emacsFocusAndHome()

        pressKey(AndroidKeyEvent.KEYCODE_S, AndroidKeyEvent.META_ALT_ON)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("occur-input").fetchSemanticsNodes().apply {
            assertTrue("один M-s диалог не открывает", isEmpty())
        }
        assertEquals("ab\ncd\n", editorFieldText())

        pressKey(AndroidKeyEvent.KEYCODE_O)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("occur-input").fetchSemanticsNodes().isNotEmpty()
        }
        // Диалог закрываем контроллером (как «Назад»).
        composeRule.runOnUiThread { controller.close() }
        composeRule.waitForIdle()
        assertEquals("буквы префикса в буфер не попали", "ab\ncd\n", editorFieldText())
    }

    @Test
    fun metaS_otherKey_isAbsorbed_nothingIsInserted() {
        // M-s x — «undefined key»: символ поглощён, occur не открывается,
        // следующая буква — обычный ввод.
        composeRule.setContent {
            AndromacsTheme {
                EditorRoute(
                    relativePath = "todo.org",
                    repository = FakeRouteRepository("ab\ncd\n"),
                    saveRepository = FakeRouteSaveRepository(),
                    bufferRegistry = BufferRegistry(),
                    onBack = {},
                    occurController = OccurController(),
                )
            }
        }
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_S, AndroidKeyEvent.META_ALT_ON)
        pressKey(AndroidKeyEvent.KEYCODE_X)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("occur-input").fetchSemanticsNodes().apply {
            assertTrue("после M-s x occur не открывается", isEmpty())
        }
        assertEquals("ab\ncd\n", editorFieldText())
        pressKey(AndroidKeyEvent.KEYCODE_X)
        composeRule.waitForIdle()
        assertEquals("ввод снова обычный", "xab\ncd\n", editorFieldText())
    }

    @Test
    fun metaS_o_opensOccur_imePath_absorbedLetterDoesNotLinger() {
        // Unexpected Keyboard: Alt+s — key-событие, `o` — IME-коммит. Вторая
        // буква не вставляется и не «зависает» во внутреннем состоянии поля:
        // следующий ввод не приносит её с собой.
        val controller = OccurController()
        composeRule.setContent {
            AndromacsTheme {
                EditorRoute(
                    relativePath = "todo.org",
                    repository = FakeRouteRepository("ab\ncd\n"),
                    saveRepository = FakeRouteSaveRepository(),
                    bufferRegistry = BufferRegistry(),
                    onBack = {},
                    occurController = controller,
                )
            }
        }
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
        emacsFocusAndHome()

        pressKey(AndroidKeyEvent.KEYCODE_S, AndroidKeyEvent.META_ALT_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("o")
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("occur-input").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.runOnUiThread { controller.close() }
        composeRule.waitForIdle()
        assertEquals("ab\ncd\n", editorFieldText())

        // Поглощённый символ не «всплывает» со следующим вводом.
        pressKey(AndroidKeyEvent.KEYCODE_S, AndroidKeyEvent.META_ALT_ON)
        composeRule.onNodeWithTag("editor-text").performTextInput("x")
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("occur-input").fetchSemanticsNodes().apply {
            assertTrue(isEmpty())
        }
        assertEquals("ab\ncd\n", editorFieldText())
        composeRule.onNodeWithTag("editor-text").performTextInput("z")
        composeRule.waitForIdle()
        assertEquals("zab\ncd\n", editorFieldText())
    }

    @Test
    fun keyHostHook_performKeyInput_runsEditorCommand() {
        // S-060 FR-11 (T-330): редактор регистрирует контроллер в
        // KeyHostRegistry без KeyHostView (BasicTextField остаётся
        // владельцем ввода, FR-7); инъекция KeyInput — команда EDITOR-режима.
        setRouteContent("ab\ncd\n")
        emacsFocusAndHome()
        performKeyInput(KeyCode.F, ctrl = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-text").performTextInput("X")
        composeRule.onNodeWithTag("editor-text").assertTextContains("aXb\ncd", substring = true)
    }

    @Test
    fun metaS_ctrlG_runsKeyboardQuit_nextKeyIsNormalInput() {
        // T-330: C-g глобален — префикс M-s его обходит (прежде MetaPrefix
        // глотал её как «undefined key», паритет Emacs): после C-g
        // повторный `o` — обычный ввод, occur не открывается.
        composeRule.setContent {
            AndromacsTheme {
                EditorRoute(
                    relativePath = "todo.org",
                    repository = FakeRouteRepository("ab\ncd\n"),
                    saveRepository = FakeRouteSaveRepository(),
                    bufferRegistry = BufferRegistry(),
                    onBack = {},
                    occurController = OccurController(),
                )
            }
        }
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_S, AndroidKeyEvent.META_ALT_ON)
        pressKey(AndroidKeyEvent.KEYCODE_G, AndroidKeyEvent.META_CTRL_ON)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("occur-input").fetchSemanticsNodes().apply {
            assertTrue("C-g во время префикса не открывает occur", isEmpty())
        }
        pressKey(AndroidKeyEvent.KEYCODE_O)
        composeRule.waitForIdle()
        assertEquals("префикс умер — обычный ввод", "oab\ncd\n", editorFieldText())
    }

    // ------------------------------------------------------------------
    // T-334 (dogfood T-331 п.4): сужение из outline в большом файле
    // (windowed-режим) — движение C-n/C-p и org-подсветка.
    // ------------------------------------------------------------------

    /**
     * Крупный файл (>150 KiB → windowed): поддерево [subLine, subLine+subtreeLines).
     * [blankEvery] > 0 — каждая N-я строка листьев ПУСТАЯ (конфигурация
     * владельца: org-файлы с пустыми строками между записями; D4-2 ревью
     * круга 4) — общее число строк не меняется, арифметика границ окон
     * сохраняется.
     */
    private fun bigNarrowedText(subLine: Int, subtreeLines: Int, blankEvery: Int = 0): String =
        buildString {
            for (i in 0 until subLine) append("* filler $i ${"x".repeat(30)}\n")
            append("** Sub $subLine\n")
            for (j in 1 until subtreeLines) {
                if (blankEvery > 0 && j % blankEvery == 0) {
                    append("\n")
                } else {
                    append("*** leaf $j ${"y".repeat(20)}\n")
                }
            }
            for (i in 0 until 2000) append("* tail $i ${"x".repeat(30)}\n")
        }

    /** Сессия с сужением поддерева — паттерн handoff из outline (S-017 FR-3). */
    private fun seededNarrowingSession(subLine: Int, lastLine: Int): NarrowingSession =
        NarrowingSession().apply {
            setFocus(
                "todo.org",
                OutlineFocus(title = "Sub $subLine", level = 2, startLine = subLine),
                IntRange(subLine, lastLine),
            )
        }

    private fun setNarrowedRouteContent(
        text: String,
        session: NarrowingSession,
        initialStartLine: Int,
    ) {
        composeRule.setContent {
            AndromacsTheme {
                EditorRoute(
                    relativePath = "todo.org",
                    repository = FakeRouteRepository(text),
                    saveRepository = FakeRouteSaveRepository(),
                    onBack = {},
                    narrowingSession = session,
                    initialStartLine = initialStartLine,
                )
            }
        }
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * Число SpanStyle в разметке поля (layout ввода — преобразованный текст):
     * пока org-подсветка жива, их десятки (головы/TODO); смерть подсветки —
     * число падает к нулю.
     */
    private fun spanStylesCount(): Int {
        val node = composeRule.onNodeWithTag("editor-text").fetchSemanticsNode()
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        return layouts.firstOrNull()?.layoutInput?.text?.spanStyles?.size ?: 0
    }

    @Test
    fun narrowedWindowed_ctrlN_ctrlP_walkTheWholeNarrowing_noDeadPresses() {
        // Сценарий владельца (журнал 2026-12-08): сужение из outline в
        // большом файле — окно == сужению (115 строк); две правки внутри
        // (Enter ×2); затем C-n обязан доводить курсор до конца сужения без
        // «мёртвых» нажатий, C-p — до начала; org-подсветка жива на всём
        // пути. Каждая 10-я строка листьев ПУСТАЯ — конфигурация владельца
        // (D4-2 ревью круга 4): проход пересекает пустые строки, где до
        // probe-фикса C-n залипал.
        val subLine = 6000
        val text = bigNarrowedText(subLine, subtreeLines = 115, blankEvery = 10)
        setNarrowedRouteContent(
            text,
            seededNarrowingSession(subLine, subLine + 114),
            subLine,
        )

        // Окно == сужению: поле держит срез поддерева, хвост файла — за ним.
        composeRule.onNodeWithTag("editor-text").assertTextContains("** Sub 6000", substring = true)
        composeRule.onAllNodesWithText("* tail 0 ", substring = true).assertCountEquals(0)

        emacsFocusAndHome()
        // Правки внутри сужения — как в журнале владельца (2 × Enter).
        pressKey(AndroidKeyEvent.KEYCODE_ENTER, 0)
        pressKey(AndroidKeyEvent.KEYCODE_ENTER, 0)
        composeRule.waitForIdle()
        assertEquals(
            "срез вырос на две строки (сужение следует правкам)",
            117,
            fieldGeometry().text.count { it == '\n' },
        )

        // C-n до конца сужения: каждое нажатие — визуальная строка.
        var dead = 0
        var guard = 0
        while (guard++ < 200) {
            val before = fieldGeometry()
            if (before.selection.start >= before.text.length) break
            pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON)
            val after = fieldGeometry()
            if (after.selection.start == before.selection.start) dead++
        }
        val atEnd = fieldGeometry()
        assertEquals("C-n довёл курсор до конца сужения", atEnd.text.length, atEnd.selection.start)
        assertEquals("мёртвых C-n до конца сужения", 0, dead)

        // org-подсветка пережила правки и проход (цвета не потерялись).
        composeRule.waitUntil(5000) { spanStylesCount() > 20 }

        // C-p — обратно к началу, тоже без «мёртвых» нажатий.
        dead = 0
        guard = 0
        while (guard++ < 200) {
            val before = fieldGeometry()
            if (before.selection.start == 0) break
            pressKey(AndroidKeyEvent.KEYCODE_P, AndroidKeyEvent.META_CTRL_ON)
            val after = fieldGeometry()
            if (after.selection.start == before.selection.start) dead++
        }
        assertEquals("C-p вернул курсор к началу сужения", 0, fieldGeometry().selection.start)
        assertEquals("мёртвых C-p до начала сужения", 0, dead)
    }

    @Test
    fun narrowedWindowed_bigSubtree_jumpAndWalk_keepOrgColors() {
        // «Большое поддерево»: окно (400 строк) меньше сужения (2000) —
        // прыжок M-> И ходьба C-p пересекают границы edit-окна; сдвиг окна
        // при ходьбе обязаны происходить (ассерт по первой строке поля —
        // D-1 ревью круга 3: 250 нажатий границы не доставали), org-подсветка
        // возвращается на каждом новом окне. Каждая 50-я строка листьев
        // ПУСТАЯ (D4-2): ходьба через границу окна идёт и по пустым строкам.
        val subLine = 6000
        val text = bigNarrowedText(subLine, subtreeLines = 2000, blankEvery = 50)
        setNarrowedRouteContent(
            text,
            seededNarrowingSession(subLine, subLine + 1999),
            subLine,
        )

        composeRule.waitUntil(5000) { spanStylesCount() > 20 }

        emacsFocusAndHome()
        // M-> — прыжок к концу сужения: окно пересобирается (recenter-сдвиг).
        pressKey(
            AndroidKeyEvent.KEYCODE_PERIOD,
            AndroidKeyEvent.META_ALT_ON or AndroidKeyEvent.META_SHIFT_ON,
        )
        composeRule.waitForIdle()
        val atEnd = fieldGeometry()
        assertTrue(
            "курсор у конца сужения: sel=${atEnd.selection.start}, len=${atEnd.text.length}",
            atEnd.selection.start >= atEnd.text.length - 1,
        )
        composeRule.waitUntil(5000) { spanStylesCount() > 20 }

        // Ходьба от края: по политике окна (visible 40, margin 40, окно 400
        // строк) сдвиг при ходьбе от конца наступает после ~341 нажатия —
        // guard 450 гарантирует реальное пересечение границы. Текст всего
        // окна (а не первая строка: обе границы могут попасть на пустые
        // строки) меняет ТОЛЬКО сдвиг — ходьба текст не правит.
        val windowTextBefore = fieldGeometry().text
        var dead = 0
        var guard = 0
        while (guard++ < 450) {
            val before = fieldGeometry()
            if (before.selection.start == 0) break
            pressKey(AndroidKeyEvent.KEYCODE_P, AndroidKeyEvent.META_CTRL_ON)
            val after = fieldGeometry()
            if (after.selection.start == before.selection.start) dead++
        }
        assertTrue(
            "C-p от конца сдвинул курсор",
            fieldGeometry().selection.start < atEnd.selection.start,
        )
        assertEquals("мёртвых C-p при ходе от края (включая сдвиг окна)", 0, dead)
        // Сдвиг окна при ходьбе РЕАЛЬНО произошёл — поле показывает другой
        // диапазон (без этого ассерта тест проходил бы, ни разу не
        // пересекая границу, D-1 ревью круга 3).
        assertNotEquals(
            "окно обязано сдвинуться при ходьбе от края",
            windowTextBefore,
            fieldGeometry().text,
        )
        // org-подсветка жива на окне после ходьбы-сдвига.
        composeRule.waitUntil(5000) { spanStylesCount() > 20 }
    }
}
