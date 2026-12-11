package com.example.andromacs.feature.outline

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.core.parser.FoldingState
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgParseConfig
import com.example.andromacs.core.parser.OutlineEntry
import com.example.andromacs.core.parser.OutlineTree
import com.example.andromacs.core.parser.RustOrgParserEngine
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.core.keys.KeyInput
import com.example.andromacs.core.keys.Mods
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.ui.keys.KeyHostRegistry
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.occur.OccurController
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented UI tests for the outline screen — **только IME-смежные сценарии**
 * (T-343, решение владельца 2026-12-09).
 *
 * T-343 перенёс 79 из 81 теста на JVM (Robolectric,
 * `app/src/testDebug/.../OutlineScreenRobolectricTest.kt`) — они быстрее в
 * 10–14 раз и стали каноном. Два сценария Robolectric не воспроизводит:
 * открытие occur-панели и диалога `org-query` входят в бесконечный
 * composition-loop при viewport-паритете с AVD (IME/insets-эффекты продукта
 * под RNG без реального IME). Они остаются здесь и проверяются на реальном
 * рендере эмулятора.
 *
 * Остальные сценарии outline-экрана см. в Robolectric-классе (79) и в
 * JVM-тестах ViewModel.
 */
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class OutlineScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    // В instrumented-прогоне нативная библиотека есть в APK — документы
    // собирает Rust-ядро, единственный парсер после T-098 (ADR-0017).
    private val documentLines = listOf(
        "* TODO Fix the door handle [#A] :home:chore:",
        "SCHEDULED: <2026-03-01 Sun>",
        "The handle keeps falling off.",
        "** DONE Measure the screw size :home:",
        "M4 x 30 mm.",
        "* Проект :работа:",
    )

    private val document by lazy { parseDocument(documentLines, "todo.org") }

    /** The raw file text of [document] (S-033 FR-D1): the rows slice it. */
    private val documentRaw = documentLines.joinToString("\n")

    private fun parseDocument(lines: List<String>, path: String = ""): OrgDocument =
        RustOrgParserEngine.parseText(
            text = lines.joinToString("\n"),
            path = path,
            config = OrgParseConfig.DEFAULT,
        )

    @Composable
    private fun rowsOf(document: OrgDocument, folding: FoldingState = FoldingState()): List<OutlineEntry> =
        remember(document, folding) { OutlineTree.flatten(document.roots, folding.collapsed) }

    /** Минимальная проводка экрана: только M-x (org-query) путь. */
    @Composable
    private fun LoadedOutline() {
        AndromacsTheme {
            OutlineScreen(
                relativePath = "todo.org",
                state = OutlineState.Loaded(document, documentRaw),
                onBack = {},
                rows = rowsOf(document),
            )
        }
    }

    /**
     * S-058 (T-311): тесты клавиатурного слоя фокусируют скрытое IME-поле —
     * в тестовом хосте IME-инсеты не приходят, и системная клавиатура
     * остаётся поверх низа экрана СЛЕДУЮЩЕГО класса (testing-flaky п.22/23).
     */
    @After
    fun closeSoftKeyboard() {
        runCatching { Espresso.closeSoftKeyboard() }
        runCatching { composeRule.waitForIdle() }
    }

    /** Opens the palette and filters it down to one command by its id. */
    private fun openMxCommand(id: String) {
        composeRule.onNodeWithTag("outline-mx-fab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-input").performTextInput(id)
        composeRule.waitForIdle()
    }

    @Test
    fun mxOrgQuery_opensTheEngineDialog() {
        // S-043 FR-9/FR-10 (T-255): «Emacs-запрос…» из ⋮ → M-x org-query.
        composeRule.setContent { LoadedOutline() }

        openMxCommand("org-query")
        composeRule.onNodeWithTag("mx-item-org-query", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-query-dialog").assertIsDisplayed()
    }

    // ------------------------------------------------------------------
    // Occur launch hook (S-041 FR-O2, T-239)
    // ------------------------------------------------------------------

    @Test
    fun occurScan_includesCollapsedBodies() {
        // #+STARTUP: overview сворачивает тела; occur сканирует ПОЛНЫЙ
        // rawText — свёртка НЕ ограничивает корпус (FR-O2, AC-1).
        val lines = listOf("#+STARTUP: overview", "* Head", "hidden body match")
        val document = parseDocument(lines, "todo.org")
        val raw = lines.joinToString("\n")
        val registry = BufferRegistry()
        val controller = OccurController()
        composeRule.setContent {
            AndromacsTheme {
                OutlineRoute(
                    relativePath = "todo.org",
                    repository = FakeOutlineRepository(document, raw),
                    narrowingSession = NarrowingSession(),
                    bufferRegistry = registry,
                    onBack = {},
                    onEdit = {},
                    occurController = controller,
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("outline-row-1").fetchSemanticsNodes().isNotEmpty()
        }
        // Тело свёрнуто (overview): строки тела в дереве нет.
        composeRule.onNodeWithTag("outline-body-1").assertDoesNotExist()

        composeRule.runOnUiThread { controller.open() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-input").performTextInput("hidden")
        composeRule.onNodeWithTag("occur-run").performClick()
        composeRule.waitUntil(5_000) { registry.occur.value != null }

        assertEquals(listOf(2), registry.occur.value?.matches?.map { it.line })
    }

    @Test
    fun pageDown_realRender_series() {
        // T-379 debug: серия позиций на РЕАЛЬНОМ рендере (устройство/эмулятор,
        // не Robolectric): 8 одиночных C-v, замеры каждые 150 мс — видно,
        // куда едет окно и где его возвращает. Замеры — в logcat (T379) и
        // AppLog (ui.page.series + ui.page.debug в PageScroll).
        val lines = List(200) { index -> "* H$index" }
        val doc = parseDocument(lines, "long.org")
        val raw = lines.joinToString("\n")
        val listState = androidx.compose.foundation.lazy.LazyListState()
        composeRule.setContent {
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "long.org",
                    state = OutlineState.Loaded(doc, raw),
                    onBack = {},
                    rows = OutlineTree.flatten(doc.roots, emptySet()),
                    listState = listState,
                )
            }
        }
        composeRule.waitForIdle()
        // Тест-клок Compose: Thread.sleep кадры НЕ двигает (первый прогон —
        // все анимации выполнились в конце теста). Шагаем кадры явно.
        composeRule.mainClock.autoAdvance = false
        var last = 0
        repeat(8) { step ->
            val host = KeyHostRegistry.current()
            val resolution = host?.inject(KeyInput.key(KeyCode.V, Mods(ctrl = true)))
            android.util.Log.i("T379", "step $step: host=${host != null} resolution=$resolution")
            val series = StringBuilder()
            repeat(8) {
                composeRule.mainClock.advanceTimeBy(150)
                series.append("[${listState.firstVisibleItemIndex}/${listState.firstVisibleItemScrollOffset}]")
            }
            android.util.Log.i("T379", "step $step: $series")
            AppLog.event(
                "ui.page.series",
                attributes = mapOf("step" to step.toString(), "series" to series.toString()),
            )
            assertTrue("шаг $step: окно продвинулось", listState.firstVisibleItemIndex >= last)
            last = listState.firstVisibleItemIndex
        }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertTrue("8 страниц продвигают окно", last > 10)
    }

    private class FakeOutlineRepository(
        private val document: OrgDocument,
        private val rawText: String,
    ) : OutlineDocumentRepository {

        override suspend fun load(relativePath: String): OutlineLoadResult =
            OutlineLoadResult.Loaded(document, rawText)
    }
}
