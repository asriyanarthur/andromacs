package com.example.andromacs.feature.editor

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.input.key.KeyEvent
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.text.TextRange
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.emacs.EmacsEngine
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.ui.navigation.BackSignals
import com.example.andromacs.ui.navigation.NavState
import com.example.andromacs.ui.navigation.NavigationBackHandler
import com.example.andromacs.ui.navigation.Screen
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.After
import org.junit.Rule
import org.junit.runner.RunWith

/**
 * Общая база UI-тестов редактора (T-337, 2026-12-08): Compose-rule,
 * fake-репозитории маршрута и хелперы, которые нужны ДВУМ и более зоновым
 * классам сплита; хелперы с единственным потребителем живут в своём классе.
 * До T-337 всё лежало в монолитном `EditorScreenTest` (89 тестов, T-028).
 */
@RunWith(AndroidJUnit4::class)
abstract class EditorScreenTestBase(
    /**
     * The rule of the class. Tests that drive the real `InputConnection`
     * (T-388) pass an activity-hosted rule through [EditorRouteImeTestBase];
     * everything else keeps `createComposeRule()` exactly as before.
     */
    ruleFactory: () -> ComposeContentTestRule = { createComposeRule() },
) {
    @get:Rule
    val composeRule: ComposeContentTestRule = ruleFactory()

    protected val context = InstrumentationRegistry.getInstrumentation().targetContext
    protected val buffer = EditorBuffer.fromText("* TODO Task\nBody\n")

    /** Fake mirror: один файл с заданным содержимым (паттерн JVM-тестов VM). */
    protected class FakeRouteRepository(private val text: String) : EditorDocumentRepository {
        override suspend fun load(relativePath: String): EditorLoadResult =
            EditorLoadResult.Loaded(EditorBuffer.fromText(text))
    }

    protected class FakeRouteSaveRepository : EditorSaveRepository {
        var calls: Int = 0
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome {
            calls++
            return SaveOutcome.Error(SaveErrorCode.PROVIDER_ERROR)
        }
    }

    /** EditorRoute с fake-репозиториями: реальный VM + экран, как в проде. */
    protected fun setRouteContent(
        text: String,
        saveRepository: FakeRouteSaveRepository = FakeRouteSaveRepository(),
        initialStartLine: Int? = null,
        initialReplaceRegex: Boolean? = null,
        truncateLinesEnabled: Boolean = false,
        onToggleTruncateLines: () -> Unit = {},
        onOpenAgenda: (() -> Unit)? = null,
        engine: (() -> EmacsEngine)? = null,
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
                    engine = engine,
                )
            }
        }
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @After
    fun disposeEditorContent() {
        // Dispose the State field before the Activity/rule teardown, while the
        // Compose test owner still serializes measure and draw.
        runCatching { composeRule.setContent {} }
        composeRule.waitForIdle()
    }

    protected fun openPalette() {
        composeRule.onNodeWithTag("editor-mx-fab").performClick()
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("mx-sheet").fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * EditorRoute с hoisted-панелью поиска и единственным диспетчером «Назад»
     * (паттерн AppRoot): M-x isearch-forward открывает панель, «Назад» закрывает.
     */
    protected fun setFindRouteContent(text: String) {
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

    /** M-x → диалог ввода replace (тег пункта палитры mx-item-<id>). */
    protected fun openReplaceViaMx(query: String, itemTag: String) {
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

    protected fun fillReplaceDialog(pattern: String, replacement: String) {
        composeRule.onNodeWithTag("replace-input").performClick()
        composeRule.onNodeWithTag("replace-input").performTextInput(pattern)
        composeRule.onNodeWithTag("replace-with").performClick()
        composeRule.onNodeWithTag("replace-with").performTextInput(replacement)
        composeRule.onNodeWithTag("replace-run").performClick()
        Espresso.closeSoftKeyboard()
    }

    protected fun pressKey(code: Int, metaState: Int = 0) {
        composeRule.onNodeWithTag("editor-text").performKeyPress(
            KeyEvent(
                AndroidKeyEvent(0L, 0L, AndroidKeyEvent.ACTION_DOWN, code, 0, metaState),
            ),
        )
        composeRule.waitForIdle()
    }

    protected fun emacsFocusAndHome() {
        composeRule.onNodeWithTag("editor-text").performClick()
        composeRule.waitForIdle()
        // M-< (Alt+Shift+,): point в начало буфера — детерминированная база.
        pressKey(
            AndroidKeyEvent.KEYCODE_COMMA,
            AndroidKeyEvent.META_ALT_ON or AndroidKeyEvent.META_SHIFT_ON,
        )
    }

    /**
     * T-387: позиция в ТЕКСТЕ поля (координаты `TextLayoutResult`) как
     * позиция касания в узле `editor-text`. Узел покрывает и отступы
     * `decorator`, а текст скроллится внутри него; до T-387 тег стоял внутри
     * отступов, и координаты совпадали.
     */
    protected fun fieldTouchPosition(textPosition: Offset): Offset {
        val node = composeRule.onNodeWithTag("editor-text").fetchSemanticsNode()
        val scroll = node.config[SemanticsProperties.VerticalScrollAxisRange].value()
        val padding = with(composeRule.density) { EditorContentPadding.toPx() }
        return Offset(textPosition.x + padding, textPosition.y + padding - scroll)
    }

    /**
     * Current field layout, always read on main. State-based GetTextLayoutResult
     * observes snapshot reads; invoking it from the test thread poisons the
     * Compose owner and can crash a later measure/detach (T-387 iteration 3).
     * Node lookup stays on the test thread because it synchronizes with main.
     */
    protected fun fieldLayout(): androidx.compose.ui.text.TextLayoutResult {
        var result: androidx.compose.ui.text.TextLayoutResult? = null
        composeRule.onNodeWithTag("editor-text").performSemanticsAction(
            SemanticsActions.GetTextLayoutResult,
        ) { action ->
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            action(layouts)
            result = layouts.first()
        }
        return checkNotNull(result)
    }

    /** Текущий layout поля, прокрутка и высота видимой области. */
    protected data class FieldGeometry(
        val scroll: Float,
        val lineTop: Int,
        val lineBottom: Int,
        val viewport: Float,
        val selection: TextRange,
        val text: String,
        /** Номер визуальной строки курсора внутри текста поля (с 0). */
        val line: Int,
    )

    protected fun fieldGeometry(): FieldGeometry {
        val node = composeRule.onNodeWithTag("editor-text").fetchSemanticsNode()
        val layout = fieldLayout()
        val scroll = node.config[SemanticsProperties.VerticalScrollAxisRange].value()
        val plain = layout.layoutInput.text.text
        val selection = if (node.config.contains(SemanticsProperties.TextSelectionRange)) {
            node.config[SemanticsProperties.TextSelectionRange]
        } else {
            TextRange.Zero
        }
        // Курсор в самом конце текста (за финальным `\n`) стоит на последней
        // пустой строке layout'а; getLineForOffset для него клампится к
        // финальному `\n` и давал бы предыдущую строку (T-337: шаги ходьбы
        // сверяются по номерам строк).
        val line = if (selection.start < plain.length) {
            layout.getLineForOffset(selection.start)
        } else {
            layout.lineCount - 1
        }
        return FieldGeometry(
            scroll = scroll,
            // Координаты строки в видимой области поля (не в тексте).
            lineTop = (layout.getLineTop(line) - scroll).toInt(),
            lineBottom = (layout.getLineBottom(line) - scroll).toInt(),
            viewport = node.boundsInRoot.height,
            selection = selection,
            text = plain,
            line = line,
        )
    }
}
