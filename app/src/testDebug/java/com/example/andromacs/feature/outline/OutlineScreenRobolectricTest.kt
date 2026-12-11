/*
 * T-343 (P-007 B4): ПИЛОТ переноса семантических Compose-тестов на Robolectric.
 * Механическая копия androidTest OutlineScreenTest (T-337 AC-1-паттерн): тела
 * тестов дословны, отличия — имя класса, @Config(sdk=[34]) (конвенция проекта,
 * docs/13) и @GraphicsMode(NATIVE) (RNG — рендер Compose на JVM). Runner
 * AndroidJUnit4 на JVM делегирует RobolectricTestRunner. Нативный парсер —
 * host-библиотека через andromacs.native.lib (механизм unit-тестов, ADR-0017).
 * Instrumented-класс НЕ удаляется до вердикта о масштабировании (AC задачи).
 */
package com.example.andromacs.feature.outline

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.input.key.Key
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.ui.keys.KeyHostRegistry
import com.example.andromacs.ui.keys.performImeText
import com.example.andromacs.ui.keys.performKeyInput
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.R
import com.example.andromacs.core.editor.PlanningDate
import com.example.andromacs.ui.edit.KillRing
import com.example.andromacs.core.parser.FoldingState
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgParseConfig
import com.example.andromacs.core.parser.OutlineEntry
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.core.parser.OutlineNarrowing
import com.example.andromacs.core.parser.OutlineTree
import com.example.andromacs.core.parser.RustOrgParserEngine
import com.example.andromacs.feature.links.IdLinkRepository
import com.example.andromacs.feature.links.IdResolution
import com.example.andromacs.feature.mx.MxCommands
import com.example.andromacs.feature.properties.PropertiesFailure
import com.example.andromacs.feature.properties.PropertiesLoad
import com.example.andromacs.feature.properties.PropertiesRepository
import com.example.andromacs.feature.properties.PropertiesSave
import com.example.andromacs.feature.properties.PropertyRow
import com.example.andromacs.feature.todo.TodoFailure
import com.example.andromacs.ui.navigation.BackSignals
import com.example.andromacs.ui.navigation.NavState
import com.example.andromacs.ui.navigation.NavigationBackHandler
import com.example.andromacs.ui.navigation.Screen
import com.example.andromacs.ui.navigation.ScreenBackGuard
import com.example.andromacs.ui.theme.AndromacsTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented UI tests for the outline screen (T-025).
 *
 * S-036 (T-199) moved the visible rows into the ViewModel, so every
 * `OutlineScreen(...)` call of this file supplies `rows` (the flatten result
 * the VM would compute). The selection layer of M43 is reverted (S-037 FR-R,
 * T-202): no key bar, no selected row, no hardware keys.
 *
 * Executed on an emulator/device via `:app:connectedDebugAndroidTest` when one
 * is available (T-264 live-gate); the folding-persistence round-trip on real IO
 * is covered by [FoldingPersistenceInstrumentedTest] and `.maestro/fold_persist.yaml`.
 */
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
// Дисплей — паритет с AVD andromacs_test (1080x2400 @420dpi = 411x914dp):
// дефолтный дисплей Robolectric меньше, и пункты палитры M-x уезжают за фолд
// LazyColumn (узел не существует в semantics) — найдено пилотом T-343.
@Config(sdk = [34], qualifiers = "w411dp-h914dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OutlineScreenRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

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

    /** `startLine` of the child of the first headline (`** DONE …`). */
    private val childLine = 3

    private fun parseDocument(lines: List<String>, path: String = ""): OrgDocument =
        RustOrgParserEngine.parseText(
            text = lines.joinToString("\n"),
            path = path,
            config = OrgParseConfig.DEFAULT,
        )

    /**
     * The rows the ViewModel computes for [document] with [folding]
     * (S-036 FR-B1/NFR-1): narrowing first, folding second.
     */
    @Composable
    private fun rowsOf(document: OrgDocument, folding: FoldingState = FoldingState()): List<OutlineEntry> =
        remember(document, folding) { OutlineTree.flatten(document.roots, folding.collapsed) }

    /** The raw text of the row body at [startLine] (S-033 FR-D2). */
    private fun bodyText(startLine: Int): String =
        composeRule.onNodeWithTag("outline-body-$startLine", useUnmergedTree = true)
            .fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .joinToString("\n") { text -> text.text }

    /**
     * The screen with a loaded [document], the rows of [folding] and only the
     * callbacks the test cares about (S-036 T-199 wiring).
     */
    @Composable
    private fun LoadedOutline(
        document: OrgDocument = this@OutlineScreenRobolectricTest.document,
        rawText: String = documentRaw,
        /** D-4 (гейт T-354): состояние экрана для reload-стража (Loading→Loaded). */
        stateOverride: OutlineState? = null,
        relativePath: String = "todo.org",
        folding: FoldingState = FoldingState(),
        onToggleFolding: (Headline) -> Unit = {},
        onToggleFocus: (Headline) -> Unit = {},
        onCollapseAll: () -> Unit = {},
        onExpandAll: () -> Unit = {},
        onClockOut: (() -> Unit)? = null,
        clockTotals: Map<Int, Duration> = emptyMap(),
        todoFailure: TodoFailure? = null,
        onCycleTodo: ((Headline) -> Unit)? = null,
        onSetPlanning: ((Headline, PlanningDate.Type, java.time.LocalDate?) -> Unit)? = null,
        onEdit: (() -> Unit)? = null,
        onSearch: (() -> Unit)? = null,
        pendingCommandId: String? = null,
        onSetPendingCommand: (String?) -> Unit = {},
        onOpenAgenda: (() -> Unit)? = null,
        onOpenCapture: (() -> Unit)? = null,
        onOpenDrawer: (() -> Unit)? = null,
        quickPanelOpen: Boolean = false,
        onOpenQuickPanel: () -> Unit = {},
        onCloseQuickPanel: () -> Unit = {},
        onOccur: (() -> Unit)? = null,
        onSwitchToBuffer: (() -> Unit)? = null,
        onKillBuffer: (() -> Unit)? = null,
        onProjectReplace: ((Boolean) -> Unit)? = null,
        onReplaceFromOutline: ((startLine: Int, regex: Boolean) -> Unit)? = null,
        /** S-044 FR-R4: list state — верхняя видимая строка для входа replace. */
        listState: LazyListState = rememberLazyListState(),
        narrowing: OutlineNarrowing = OutlineNarrowing(),
        onClearNarrowing: () -> Unit = {},
        onOpenVersions: (() -> Unit)? = null,
        truncateLinesEnabled: Boolean = false,
        onToggleTruncateLines: () -> Unit = {},
        killRing: KillRing? = null,
    ) {
        AndromacsTheme {
            // S-043 FR-5 (T-254): открытость панели поиска hoisted (паттерн
            // AppRoot); helper владеет состоянием для прямых вызовов.
            var findPanelOpen by remember { mutableStateOf(false) }
            OutlineScreen(
                relativePath = relativePath,
                state = stateOverride ?: OutlineState.Loaded(document, rawText),
                folding = folding,
                onToggleFolding = onToggleFolding,
                onCollapseAll = onCollapseAll,
                onExpandAll = onExpandAll,
                onToggleFocus = onToggleFocus,
                onClockOut = onClockOut,
                clockTotals = clockTotals,
                todoFailure = todoFailure,
                onCycleTodo = onCycleTodo,
                onSetPlanning = onSetPlanning,
                onEdit = onEdit,
                onSearch = onSearch,
                initialStartLine = null,
                // D-4 (гейт T-354): rows пусты в Loading — как в VM
                // (visibleRows), иначе reload-страж вакуумный.
                rows = if ((stateOverride ?: OutlineState.Loaded(document, rawText))
                    is OutlineState.Loaded
                ) {
                    rowsOf(document, folding)
                } else {
                    emptyList()
                },
                pendingCommandId = pendingCommandId,
                onSetPendingCommand = onSetPendingCommand,
                onOpenAgenda = onOpenAgenda,
                onOpenCapture = onOpenCapture,
                onOpenDrawer = onOpenDrawer,
                quickPanelOpen = quickPanelOpen,
                onOpenQuickPanel = onOpenQuickPanel,
                onCloseQuickPanel = onCloseQuickPanel,
                findPanelOpen = findPanelOpen,
                onOpenFindPanel = { findPanelOpen = true },
                onCloseFindPanel = { findPanelOpen = false },
                onOccur = onOccur,
                onSwitchToBuffer = onSwitchToBuffer,
                onKillBuffer = onKillBuffer,
                onProjectReplace = onProjectReplace,
                onReplaceFromOutline = onReplaceFromOutline,
                listState = listState,
                narrowing = narrowing,
                onClearNarrowing = onClearNarrowing,
                onOpenVersions = onOpenVersions,
                truncateLinesEnabled = truncateLinesEnabled,
                onToggleTruncateLines = onToggleTruncateLines,
                killRing = killRing,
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

    @Test
    fun externalLinkDialog_offersCopy() {
        var copied: String? = null
        composeRule.setContent {
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "todo.org",
                    state = OutlineState.Loaded(document, documentRaw),
                    rows = rowsOf(document),
                    linkDialog = OutlineLinkDialog(
                        message = context.getString(R.string.outline_link_external),
                        copyText = "https://example.com",
                    ),
                    onCopyLink = { copied = it },
                )
            }
        }

        composeRule.onNodeWithTag("outline-link-copy").performClick()
        composeRule.runOnIdle { assertTrue(copied == "https://example.com") }
    }

    @Test
    fun clockTotal_isShownInTheRow() {
        composeRule.setContent {
            LoadedOutline(
                clockTotals = mapOf(document.roots[0].startLine to Duration.ofMinutes(90)),
            )
        }

        // The tag lives inside a Column under the row's combinedClickable, so
        // it is merged away in the merged tree — look it up unmerged.
        composeRule.onNodeWithTag(
            "outline-clock-${document.roots[0].startLine}",
            useUnmergedTree = true,
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.outline_clock_total, "1h 30m"),
        ).assertIsDisplayed()
    }

    @Test
    fun clockOutCommand_reportsClick() {
        // S-043 FR-9/FR-10 (T-255): ⋮-меню убрано — org-clock-out через M-x.
        var stopped = 0
        composeRule.setContent {
            LoadedOutline(onClockOut = { stopped++ })
        }

        openMxCommand("org-clock-out")
        composeRule.onNodeWithTag("mx-item-org-clock-out", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertTrue(stopped == 1) }
    }

    @Test
    fun loaded_showsTitleTodoPriorityTagsAndPlanning() {
        composeRule.setContent { LoadedOutline() }

        composeRule.onNodeWithTag("outline-status-text").assertTextContains("todo.org", substring = true)
        // S-033 FR-D2: everything is one raw monospaced Text per row, so the
        // parts are matched as substrings of that text.
        composeRule.onAllNodesWithText("TODO", substring = true)[0].assertIsDisplayed()
        composeRule.onAllNodesWithText("Fix the door handle", substring = true)[0].assertIsDisplayed()
        composeRule.onAllNodesWithText("[#A]", substring = true)[0].assertIsDisplayed()
        composeRule.onAllNodesWithText(":home:", substring = true)[0].assertIsDisplayed()
        composeRule.onAllNodesWithText(":chore:", substring = true)[0].assertIsDisplayed()
        composeRule.onAllNodesWithText("SCHEDULED: <2026-03-01 Sun>", substring = true)[0]
            .assertIsDisplayed()
    }

    @Test
    fun loaded_showsTheBodyNextToTheHeading() {
        composeRule.setContent { LoadedOutline() }

        composeRule.onAllNodesWithText("The handle keeps falling off.", substring = true)[0]
            .assertIsDisplayed()
    }

    @Test
    fun aLongBody_isShownInFullWithoutAnExpandButton() {
        val longLines = listOf(
            "* Task",
            "line one",
            "line two",
            "line three",
            "line four",
        )
        val longDocument = parseDocument(longLines)
        composeRule.setContent {
            LoadedOutline(
                document = longDocument,
                rawText = longLines.joinToString("\n"),
                relativePath = "long.org",
            )
        }

        // S-033 FR-D2/D4: no preview and no "expand" button — the raw row is
        // the whole note at once. The body is part of a single Text node, so
        // match it by tag; the row's combinedClickable merges it away in the
        // merged tree, hence the unmerged one (same as the clock tag).
        composeRule.onNodeWithTag(
            "outline-body-${longDocument.roots[0].startLine}",
            useUnmergedTree = true,
        )
            .assertTextContains("line four", substring = true)
            .assertIsDisplayed()
    }

    @Test
    fun initialStartLine_scrollsToHeadline() {
        val longLines = (0 until 30).map { index -> "* Task $index" }
        val longDocument = parseDocument(longLines)
        composeRule.setContent {
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "long.org",
                    state = OutlineState.Loaded(longDocument, longLines.joinToString("\n")),
                    initialStartLine = 20,
                    rows = rowsOf(longDocument),
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-row-20").assertIsDisplayed()
    }

    @Test
    fun emptyDocument_showsEmptyState() {
        val empty = parseDocument(emptyList())
        composeRule.setContent {
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "empty.org",
                    state = OutlineState.Loaded(empty, ""),
                    rows = remember { emptyList<OutlineEntry>() },
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.outline_empty_title))
            .assertIsDisplayed()
    }

    // ------------------------------------------------------------------
    // Folding through the row menu (S-032 FR-C3, S-037 FR-R6)
    // ------------------------------------------------------------------

    @Test
    fun foldMenu_togglesTheEllipsisOfACollapsedSubtree() {
        composeRule.setContent {
            var folding by remember { mutableStateOf(FoldingState()) }
            LoadedOutline(
                folding = folding,
                onToggleFolding = { headline -> folding = folding.toggle(headline) },
            )
        }

        composeRule.onNodeWithTag("outline-body-$childLine", useUnmergedTree = true)
            .assertIsDisplayed()

        // S-037 FR-R6: folding stays reachable through the row menu (the M43
        // key bar is gone).
        composeRule.onNodeWithTag("outline-row-0").performTouchInput { doubleClick() }
        composeRule.onNodeWithTag("outline-fold-menu-0").performClick()
        composeRule.onNodeWithTag("outline-body-$childLine", useUnmergedTree = true)
            .assertDoesNotExist()
        // FR-D1: the folded headline carries «…» at the end of its first line.
        composeRule.onNodeWithTag("outline-body-0", useUnmergedTree = true)
            .assertTextContains("…", substring = true)

        composeRule.onNodeWithTag("outline-row-0").performTouchInput { doubleClick() }
        composeRule.onNodeWithTag("outline-fold-menu-0").performClick()
        composeRule.onNodeWithTag("outline-body-$childLine", useUnmergedTree = true)
            .assertIsDisplayed()
        assertFalse("the unfolded headline has no «…»", bodyText(0).contains("…"))
    }

    @Test
    fun foldMenu_foldsTheSubtreeWithoutNarrowing() {
        var folded: Headline? = null
        var focused: Headline? = null
        composeRule.setContent {
            var folding by remember { mutableStateOf(FoldingState()) }
            LoadedOutline(
                folding = folding,
                onToggleFolding = { headline ->
                    folded = headline
                    folding = folding.toggle(headline)
                },
                onToggleFocus = { headline -> focused = headline },
            )
        }

        // S-032 FR-C3 / S-036 FR-A3: the row menu is the touch path.
        composeRule.onNodeWithTag("outline-row-0").performTouchInput { doubleClick() }
        composeRule.onNodeWithTag("outline-fold-menu-0").performClick()

        composeRule.runOnIdle {
            assertEquals("Fix the door handle", folded?.title)
            // The menu item is a control of its own: the row must not narrow.
            assertNull(focused)
        }
        composeRule.onNodeWithTag("outline-body-$childLine").assertDoesNotExist()
    }

    @Test
    fun rowHasNoChevron() {
        composeRule.setContent { LoadedOutline() }

        // FR-A3/FR-R6: the 18 dp chevron column is gone; folding lives in the
        // row menu only (S-037 FR-R1 removed the M43 key bar as well).
        // S-036 §17 (T-378, круг 2): шеврон-кнопка предлагалась и отменена
        // владельцем (визуальный шум) — свёртка: меню + кнопка Tab (FR-G6).
        composeRule.onNodeWithTag("outline-fold-0").assertDoesNotExist()
        composeRule.onNodeWithTag("outline-body-0", useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test
    fun longTappingRow_narrowsToThatHeadline() {
        var focused: Headline? = null
        composeRule.setContent {
            LoadedOutline(onToggleFocus = { headline -> focused = headline })
        }

        // S-032 FR-C1: a long tap (not a short one) is the narrowing gesture —
        // the row's combinedClickable.onLongClick calls onToggleFocus, while a
        // short tap opens the row menu. Stale short-tap expectation fixed in
        // T-201 (T-200 gate report). Same pattern as AgendaScreenTest's
        // longPress test.
        composeRule.onNodeWithTag("outline-row-0").performTouchInput { longClick() }
        composeRule.runOnIdle {
            assertEquals("Fix the door handle", focused?.title)
        }
    }

    @Test
    fun collapseAllCommand_hidesAllSubtrees() {
        // S-043 FR-9/FR-10 (T-255): «Свернуть все» из ⋮ → M-x outline-hide-suball.
        composeRule.setContent {
            var folding by remember { mutableStateOf(FoldingState()) }
            LoadedOutline(
                folding = folding,
                onToggleFolding = { headline -> folding = folding.toggle(headline) },
                onCollapseAll = { folding = folding.collapseAll(document) },
                onExpandAll = { folding = folding.expandAll() },
            )
        }

        openMxCommand("outline-hide-suball")
        composeRule.onNodeWithTag("mx-item-outline-hide-suball", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-body-$childLine").assertDoesNotExist()
    }

    @Test
    fun editAction_callsCallback() {
        // P-010 (T-380): «Редактировать» — иконка ✎ в нижней status line
        // (testTag outline-edit-action), не текстовая кнопка шапки.
        var edited = false
        composeRule.setContent { LoadedOutline(onEdit = { edited = true }) }

        composeRule.onNodeWithTag("outline-edit-action")
            .assertContentDescriptionEquals(context.getString(R.string.outline_edit))
        composeRule.onNodeWithTag("outline-edit-action").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertTrue(edited) }
    }

    @Test
    fun noTopChrome_statusLineShowsFileModeAndActions() {
        // P-010 (T-380): TopAppBar и отдельного action-row больше нет;
        // файл/режим/позиция и прежние действия собраны в нижней mode line.
        composeRule.setContent {
            LoadedOutline(onSearch = {}, onEdit = {}, onOpenDrawer = {})
        }

        composeRule.onNodeWithTag("outline-back").assertDoesNotExist()
        composeRule.onNodeWithTag("drawer-open").assertDoesNotExist()
        composeRule.onNodeWithTag("outline-action-row").assertDoesNotExist()
        composeRule.onNodeWithTag("outline-search").assertDoesNotExist()
        composeRule.onNodeWithText("⋮").assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.outline_edit)).assertDoesNotExist()
        composeRule.onNodeWithTag("outline-status").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-status-text")
            .assertTextEquals("todo.org (Outline) 0%")
        composeRule.onNodeWithTag("outline-keyboard-action").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-edit-action").assertIsDisplayed()
    }

    @Test
    fun statusLine_loadingHasNoPositionOrActions() {
        composeRule.setContent {
            LoadedOutline(stateOverride = OutlineState.Loading, onEdit = {})
        }

        composeRule.onNodeWithTag("outline-status").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-status-text")
            .assertTextEquals("загрузка… todo.org (Outline)")
        composeRule.onNodeWithTag("outline-keyboard-action").assertDoesNotExist()
        composeRule.onNodeWithTag("outline-edit-action").assertDoesNotExist()
    }

    @Test
    fun statusLine_errorHasNoPositionOrActions() {
        composeRule.setContent {
            LoadedOutline(
                stateOverride = OutlineState.Error(OutlineErrorReason.NOT_IN_MIRROR),
                onEdit = {},
            )
        }

        composeRule.onNodeWithTag("outline-status").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-status-text")
            .assertTextEquals("todo.org (Outline)")
        composeRule.onNodeWithTag("outline-keyboard-action").assertDoesNotExist()
        composeRule.onNodeWithTag("outline-edit-action").assertDoesNotExist()
    }

    @Test
    fun statusLine_isBelowList_andActionBoundsStayInsideIt() {
        composeRule.setContent { LoadedOutline(onEdit = {}) }
        composeRule.waitForIdle()

        val list = composeRule.onNodeWithTag("outline-list").fetchSemanticsNode().boundsInRoot
        val status = composeRule.onNodeWithTag("outline-status").fetchSemanticsNode().boundsInRoot
        assertTrue("status line ниже списка", status.top >= list.bottom - 0.5f)
        val minTargetPx = 48f * composeRule.density.density
        listOf("outline-keyboard-action", "outline-edit-action").forEach { tag ->
            val action = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            assertTrue(
                "$tag: touch-target 48dp по ширине (${action.width}px < ${minTargetPx}px)",
                action.width >= minTargetPx - 0.5f,
            )
            assertTrue(
                "$tag: touch-target 48dp по высоте (${action.height}px < ${minTargetPx}px)",
                action.height >= minTargetPx - 0.5f,
            )
            assertTrue("$tag: внутри status line по вертикали", action.top >= status.top - 0.5f)
            assertTrue("$tag: внутри status line по вертикали", action.bottom <= status.bottom + 0.5f)
            assertTrue("$tag: внутри status line по горизонтали", action.left >= status.left - 0.5f)
            assertTrue("$tag: внутри status line по горизонтали", action.right <= status.right + 0.5f)
        }
    }

    @Test
    fun statusPosition_followsPoint_firstMiddleAndBot() {
        val lines = listOf("* First", "* Middle", "* Last")
        val doc = parseDocument(lines, "long.org")
        composeRule.setContent {
            LoadedOutline(
                document = doc,
                rawText = lines.joinToString("\n"),
                relativePath = "long.org",
            )
        }

        composeRule.onNodeWithTag("outline-status-text")
            .assertTextEquals("long.org (Outline) 0%")
        composeRule.onNodeWithTag("outline-row-1").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onNodeWithTag("outline-row-1").fetchSemanticsNode()
                .config[SemanticsProperties.Selected] == true
        }
        composeRule.onNodeWithTag("outline-status-text")
            .assertTextEquals("long.org (Outline) 50%")
        composeRule.onNodeWithTag("outline-row-2").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onNodeWithTag("outline-row-2").fetchSemanticsNode()
                .config[SemanticsProperties.Selected] == true
        }
        composeRule.onNodeWithTag("outline-status-text")
            .assertTextEquals("long.org (Outline) Bot")
    }

    @Test
    fun statusLine_longFileAndNarrowingDoNotHideActions() {
        val focus = OutlineFocus(
            title = "Очень длинный заголовок сужения, который не должен вытеснить кнопки",
            level = 1,
            startLine = 0,
        )
        composeRule.setContent {
            LoadedOutline(
                relativePath = "this-is-a-very-long-outline-file-name-that-must-be-ellipsized.org",
                narrowing = OutlineNarrowing(focus = focus),
                onEdit = {},
            )
        }

        composeRule.onNodeWithTag("outline-status").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-status-text").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-narrow-banner").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-keyboard-action").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-edit-action").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-narrow-show-all").assertIsDisplayed()
        val status = composeRule.onNodeWithTag("outline-status").fetchSemanticsNode().boundsInRoot
        listOf(
            "outline-keyboard-action",
            "outline-edit-action",
            "outline-narrow-show-all",
        ).forEach { tag ->
            val action = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            assertTrue("$tag: длинный basename не вытесняет действие", action.right <= status.right + 0.5f)
            assertTrue("$tag: действие остаётся в status line", action.left >= status.left - 0.5f)
            assertTrue("$tag: действие остаётся в status line", action.bottom <= status.bottom + 0.5f)
        }
    }

    @Test
    fun editAction_isVisibleWithoutNarrowing() {
        // FR-9 ред. P-010: ✎ видна в Loaded без сужения, в нижней status line.
        composeRule.setContent { LoadedOutline(onEdit = {}) }

        composeRule.onNodeWithTag("outline-edit-action").assertIsDisplayed()
        // ⤢ «Показать весь файл» без сужения НЕ показывается.
        composeRule.onNodeWithTag("outline-narrow-show-all").assertDoesNotExist()
    }

    @Test
    fun editAction_isVisibleForAnEmptyDocument() {
        // FR-9 ред. P-010: ✎ доступна и для пустого файла (status line вне списка).
        val empty = parseDocument(emptyList())
        composeRule.setContent {
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "empty.org",
                    state = OutlineState.Loaded(empty, ""),
                    rows = remember { emptyList<OutlineEntry>() },
                    onEdit = {},
                )
            }
        }

        composeRule.onNodeWithTag("outline-edit-action").assertIsDisplayed()
    }

    @Test
    fun widenAction_appearsOnlyWithNarrowing_andClearsIt() {
        // FR-9 ред. P-010: ⤢ рядом с ✎ внизу только при сужении; тап снимает его.
        var cleared = 0
        val focus = OutlineFocus(title = "Fix the door handle", level = 1, startLine = 0)
        composeRule.setContent {
            LoadedOutline(
                onEdit = {},
                narrowing = OutlineNarrowing(focus = focus),
                onClearNarrowing = { cleared++ },
            )
        }

        composeRule.onNodeWithTag("outline-edit-action").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-narrow-show-all").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-narrow-show-all")
            .assertContentDescriptionEquals(context.getString(R.string.outline_narrow_show_all))
        composeRule.onNodeWithTag("outline-narrow-show-all").performClick()
        composeRule.runOnIdle { assertTrue(cleared == 1) }
    }

    @Test
    fun mxVersions_callsCallback_andIsHiddenWithoutIt() {
        // S-043 FR-9/FR-10 (T-255): «История версий» из ⋮ → M-x org-version-history;
        // без колбэка истории команда скрыта (FR-T5, S-035 FR-E).
        var opened = 0
        composeRule.setContent { LoadedOutline(onOpenVersions = { opened++ }) }

        openMxCommand("org-version-history")
        composeRule.onNodeWithTag("mx-item-org-version-history", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertTrue(opened == 1) }
    }

    @Test
    fun mxVersions_withoutHistory_isHiddenFromThePalette() {
        composeRule.setContent { LoadedOutline(onOpenVersions = null) }

        openMxCommand("org-version-history")
        composeRule.onNodeWithTag("mx-item-org-version-history", useUnmergedTree = true)
            .assertDoesNotExist()
    }

    // ------------------------------------------------------------------
    // TODO/DONE cycle (S-037 FR-T1/FR-T5, T-204)
    // ------------------------------------------------------------------

    @Test
    fun todoCycleMenu_isOnEveryRowAndCallsBackWithTheHeadline() {
        var cycled: Headline? = null
        composeRule.setContent {
            LoadedOutline(onCycleTodo = { headline -> cycled = headline })
        }

        // FR-T1: the item is after the fold toggle and always visible — even on
        // a row without children and without a keyword.
        composeRule.onNodeWithTag("outline-row-0").performTouchInput { doubleClick() }
        composeRule.onNodeWithTag("outline-todo-cycle-0").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-todo-cycle-0").performClick()

        composeRule.runOnIdle {
            assertEquals("Fix the door handle", cycled?.title)
            assertEquals(0, cycled?.startLine)
        }

        composeRule.onNodeWithTag("outline-row-${document.roots[1].startLine}").performTouchInput { doubleClick() }
        composeRule.onNodeWithTag("outline-todo-cycle-${document.roots[1].startLine}")
            .assertIsDisplayed()
    }

    @Test
    fun todoError_isShownInTheBanner() {
        composeRule.setContent {
            LoadedOutline(todoFailure = TodoFailure.NOT_FOUND)
        }

        composeRule.onNodeWithTag("outline-todo-error", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.todo_error_not_found),
            useUnmergedTree = true,
        ).assertIsDisplayed()
    }

    @Test
    fun error_showsRetryAction() {
        var retried = false
        composeRule.setContent {
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "missing.org",
                    state = OutlineState.Error(OutlineErrorReason.NOT_IN_MIRROR),
                    onRetry = { retried = true },
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.outline_error_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.outline_retry)).performClick()
        composeRule.runOnIdle { assertTrue(retried) }
    }

    @Test
    fun systemBack_cancelsTheNarrowingAndOnlyThenLeavesTheFile() {
        val session = NarrowingSession()
        // The narrowing is set before the screen appears: the system Back
        // cancels it and stays in the file (S-019 FR-7).
        session.setFocus(
            "todo.org",
            OutlineFocus(title = "Fix the door handle", level = 1, startLine = 0),
            0..2,
        )
        var left = 0
        val guard = ScreenBackGuard()
        val navState = NavState.of(Screen.Agenda).push(Screen.Outline("todo.org"))
        composeRule.setContent {
            AndromacsTheme {
                // Единственный диспетчер «Назад» — как в MainActivity (S-026
                // FR-3): сужение экран снимает сам, затем стек снимает экран.
                NavigationBackHandler(
                    navState = navState,
                    signals = BackSignals(outlineNarrowingActive = guard.active),
                    onCloseDrawer = {},
                    onHandledByScreen = { guard.requestBack() },
                    onPop = { left++ },
                )
                OutlineRoute(
                    relativePath = "todo.org",
                    repository = FakeOutlineRepository(document, documentRaw),
                    narrowingSession = session,
                    backGuard = guard,
                    onBack = { left++ },
                    onEdit = {},
                )
            }
        }
        composeRule.waitForIdle()

        // First Back: the narrowing is cancelled, the file stays open.
        Espresso.pressBack()
        composeRule.waitForIdle()

        assertFalse(session.current("todo.org").isActive)
        assertEquals(0, left)

        // Second Back: nothing left to cancel — the file is left.
        Espresso.pressBack()
        composeRule.waitForIdle()

        assertEquals(1, left)
    }

    @Test
    fun systemBack_cancelsTheTapARowModeBeforeLeavingTheFile() {
        // S-038 FR-T3/§8 (T-209): with an active «tap a row» mode and no
        // narrowing, Back clears the pending command instead of leaving the
        // file — the second Back leaves.
        val session = NarrowingSession()
        var left = 0
        val guard = ScreenBackGuard()
        val navState = NavState.of(Screen.Agenda).push(Screen.Outline("todo.org"))
        composeRule.setContent {
            AndromacsTheme {
                NavigationBackHandler(
                    navState = navState,
                    signals = BackSignals(outlineNarrowingActive = guard.active),
                    onCloseDrawer = {},
                    onHandledByScreen = { guard.requestBack() },
                    onPop = { left++ },
                )
                OutlineRoute(
                    relativePath = "todo.org",
                    repository = FakeOutlineRepository(document, documentRaw),
                    narrowingSession = session,
                    backGuard = guard,
                    onBack = { left++ },
                    onEdit = {},
                )
            }
        }
        composeRule.waitForIdle()

        // A heading command without a narrowing focus enters the mode.
        composeRule.onNodeWithTag("outline-mx-fab").performClick()
        composeRule.waitForIdle()
        // T-213: the palette list is long (16 commands) and `org-todo` is the
        // 8th, so it is reached through the fuzzy filter (real-use path;
        // T-229 — the list is no longer a fixed 360 dp box).
        composeRule.onNodeWithTag("mx-input").performTextInput("todo")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-item-org-todo", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-mx-target-banner").assertIsDisplayed()

        // First Back: the pending command is dropped, the file stays open.
        Espresso.pressBack()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("outline-mx-target-banner").assertDoesNotExist()
        assertFalse(session.current("todo.org").isActive)
        assertEquals(0, left)

        // Second Back: nothing left to cancel — the file is left.
        Espresso.pressBack()
        composeRule.waitForIdle()

        assertEquals(1, left)
    }

    // ------------------------------------------------------------------
    // Inplace-поиск (S-037 FR-S1/S4, T-205)
    // ------------------------------------------------------------------

    /** M-x → isearch-forward: the panel is the screen's state (S-043 FR-5/FR-9,
     * T-254/T-255 — ⋮-меню убрано, вход в поиск только через M-x). */
    private fun openFindPanel() {
        composeRule.onNodeWithTag("outline-mx-fab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-input").performTextInput("isearch")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-item-isearch-forward", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun findMenu_opensThePanel() {
        composeRule.setContent { LoadedOutline() }

        composeRule.onNodeWithTag("outline-find-bar").assertDoesNotExist()
        openFindPanel()
        composeRule.onNodeWithTag("outline-find-bar").assertIsDisplayed()
    }

    @Test
    fun findTyping_showsTheCounterOfMatches() {
        composeRule.setContent { LoadedOutline() }
        openFindPanel()

        // «home» meets twice in the visible rows: `:home:chore:` of the first
        // headline and `:home:` of the child (S-037 TC-6).
        composeRule.onNodeWithTag("outline-find-input").performTextInput("home")
        composeRule.onNodeWithTag("outline-find-count")
            .assertTextEquals("1/2")
    }

    @Test
    fun findNext_cyclesToTheNextMatch() {
        composeRule.setContent { LoadedOutline() }
        openFindPanel()

        composeRule.onNodeWithTag("outline-find-input").performTextInput("home")
        composeRule.onNodeWithTag("outline-find-next").performClick()
        composeRule.onNodeWithTag("outline-find-count")
            .assertTextEquals("2/2")
        // Cyclic (S-037 FR-S4): 2/2 → 1/2.
        composeRule.onNodeWithTag("outline-find-next").performClick()
        composeRule.onNodeWithTag("outline-find-count")
            .assertTextEquals("1/2")
    }

    @Test
    fun findClose_hidesThePanelAndClearsTheQuery() {
        // S-043 FR-5 (T-254): ✕ убран — панель закрывает системная «Назад»
        // (BackOutcome.CloseFindPanel единственного диспетчера, S-026 FR-3).
        composeRule.setContent {
            val findOpen = remember { mutableStateOf(false) }
            NavigationBackHandler(
                navState = NavState.of(Screen.Agenda).push(Screen.Outline("todo.org")),
                signals = BackSignals(findPanelOpen = findOpen.value),
                onCloseDrawer = {},
                onHandledByScreen = {},
                onPop = {},
                onCloseFindPanel = { findOpen.value = false },
            )
            LoadedOutlineWithFind(
                findPanelOpen = findOpen.value,
                onOpenFindPanel = { findOpen.value = true },
                onCloseFindPanel = { findOpen.value = false },
            )
        }
        openFindPanel()
        composeRule.onNodeWithTag("outline-find-input").performTextInput("home")
        composeRule.onNodeWithTag("outline-find-count").assertTextEquals("1/2")

        // «Назад» закрывает панель (экран остаётся), подсветка убрана. Сначала
        // гасим IME (он потребляет первый системный «Назад»), затем — панель.
        Espresso.closeSoftKeyboard()
        Espresso.pressBack()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-find-bar").assertDoesNotExist()

        // Reopening starts from an empty query (FR-S5).
        openFindPanel()
        composeRule.onNodeWithTag("outline-find-count").assertTextEquals("0/0")
    }

    /**
     * The [LoadedOutline] wiring with an EXTERNALLY hoisted find-panel state
     * (S-043 FR-5, T-254): the Back-close tests drive the single root
     * dispatcher, so the openness lives in the test composition (AppRoot
     * pattern), not in the helper.
     */
    @Composable
    private fun LoadedOutlineWithFind(
        findPanelOpen: Boolean,
        onOpenFindPanel: () -> Unit,
        onCloseFindPanel: () -> Unit,
    ) {
        AndromacsTheme {
            OutlineScreen(
                relativePath = "todo.org",
                state = OutlineState.Loaded(document, documentRaw),
                rows = rowsOf(document),
                findPanelOpen = findPanelOpen,
                onOpenFindPanel = onOpenFindPanel,
                onCloseFindPanel = onCloseFindPanel,
            )
        }
    }

    @Test
    fun findRegexMode_togglesAndMatches() {
        // S-043 FR-5 (T-254): тумблер подстрока/regex; regex «h[ao]me» находит
        // те же два вхождения «home» (теги :home:).
        composeRule.setContent { LoadedOutline() }
        openFindPanel()
        composeRule.onNodeWithTag("outline-find-input").performTextInput("h[ao]me")
        // Подстрока «h[ao]me» буквально не встречается → 0/0.
        composeRule.onNodeWithTag("outline-find-count").assertTextEquals("0/0")
        composeRule.onNodeWithTag("outline-find-mode").performClick()
        composeRule.waitForIdle()
        // Regex-режим: два совпадения.
        composeRule.onNodeWithTag("outline-find-count").assertTextEquals("1/2")
        // Обратно в подстроку — снова 0/0.
        composeRule.onNodeWithTag("outline-find-mode").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-find-count").assertTextEquals("0/0")
    }

    @Test
    fun findRegexError_shownInPanel_counterZero() {
        // S-043 FR-5 (T-254): ошибка компиляции regex — в панель, счётчик 0/0,
        // текст не меняется.
        composeRule.setContent { LoadedOutline() }
        openFindPanel()
        composeRule.onNodeWithTag("outline-find-mode").performClick()
        composeRule.onNodeWithTag("outline-find-input").performTextInput("[unclosed")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-find-error").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-find-count").assertTextEquals("0/0")
        // Строки списка целы (текст не изменён). Клавиатуру гасим: с открытым
        // IME окно панорамируется вверх (adjustPan) и верх списка физически
        // уходит за пределы видимой области окна — проверка строки не про IME
        // (testing-flaky: found в прогоне T-262, 2026-11-24).
        Espresso.closeSoftKeyboard()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-row-0").assertIsDisplayed()
    }

    @Test
    fun findBack_closesPanelBeforeNarrowing() {
        // S-043 FR-5 (T-254): панель поиска приоритетнее сужения — первый
        // «Назад» закрывает панель, второй снимает сужение (матрица S-026).
        val session = NarrowingSession()
        session.setFocus(
            "todo.org",
            OutlineFocus(title = "Fix the door handle", level = 1, startLine = 0),
            0..2,
        )
        var left = 0
        val guard = ScreenBackGuard()
        val navState = NavState.of(Screen.Agenda).push(Screen.Outline("todo.org"))
        composeRule.setContent {
            val findOpen = remember { mutableStateOf(true) }
            AndromacsTheme {
                NavigationBackHandler(
                    navState = navState,
                    signals = BackSignals(
                        findPanelOpen = findOpen.value,
                        outlineNarrowingActive = guard.active,
                    ),
                    onCloseDrawer = {},
                    onHandledByScreen = { guard.requestBack() },
                    onPop = { left++ },
                    onCloseFindPanel = { findOpen.value = false },
                )
                OutlineRoute(
                    relativePath = "todo.org",
                    repository = FakeOutlineRepository(document, documentRaw),
                    narrowingSession = session,
                    backGuard = guard,
                    onBack = { left++ },
                    onEdit = {},
                    findPanelOpen = findOpen.value,
                    onOpenFindPanel = { findOpen.value = true },
                    onCloseFindPanel = { findOpen.value = false },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-find-bar").assertIsDisplayed()

        // Первый «Назад»: панель закрыта, сужение и файл остались.
        Espresso.pressBack()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-find-bar").assertDoesNotExist()
        assertTrue(session.current("todo.org").isActive)
        assertEquals(0, left)

        // Второй «Назад»: сужение снято (guard экрана), файл остался.
        Espresso.pressBack()
        composeRule.waitForIdle()
        assertFalse(session.current("todo.org").isActive)
        assertEquals(0, left)
    }

    @Test
    fun findNext_positionsMatchNearTheTop() {
        // S-043 FR-5 (T-254): матч позиционируется ~10% от верха. Длинный
        // документ: «marker» только в последней строке — после ввода список
        // докручен к ней, и она в ВЕРХНЕЙ части экрана (не внизу/не за краем).
        val manyLines = (0 until 80).map { if (it == 30) "* marker target" else "* Task $it" }
        val manyDoc = parseDocument(manyLines, "many.org")
        composeRule.setContent {
            LoadedOutline(
                document = manyDoc,
                rawText = manyLines.joinToString("\n"),
                relativePath = "many.org",
            )
        }
        openFindPanel()
        composeRule.onNodeWithTag("outline-find-input").performTextInput("marker")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-find-count").assertTextEquals("1/1")

        val rootBounds = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val rowBounds = composeRule.onNodeWithTag("outline-row-30", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        // Строка матча видима и в верхней половине экрана (10% от верха списка).
        assertTrue("match row is displayed", rowBounds.top < rootBounds.bottom)
        assertTrue(
            "match row is positioned near the top (10%), not the bottom",
            rowBounds.top < rootBounds.height * 0.5f,
        )
    }

    @Test
    fun findNext_positionsEveryMatchNearTheTop() {
        // T-262 (dogfood M60): «10% верха» работает на КАЖДОМ матче, не только
        // на первом. Три матча идут подряд: первый (вне экрана) доводится
        // scrollToItem, второй/третий уже видимы — их двигает scrollBy
        // (прежний scrollToItem видимую строку не сдвигал).
        val manyLines = (0 until 80).map {
            when (it) {
                30 -> "* marker one"
                31 -> "* marker two"
                32 -> "* marker three"
                else -> "* Task $it"
            }
        }
        val manyDoc = parseDocument(manyLines, "many.org")
        composeRule.setContent {
            LoadedOutline(
                document = manyDoc,
                rawText = manyLines.joinToString("\n"),
                relativePath = "many.org",
            )
        }
        openFindPanel()
        composeRule.onNodeWithTag("outline-find-input").performTextInput("marker")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-find-count").assertTextEquals("1/3")

        val listBounds = composeRule.onNodeWithTag("outline-list").fetchSemanticsNode().boundsInRoot
        val gap = listBounds.height * 0.1f
        // «~10%»: допуск 3% высоты списка — заметно меньше высоты строки, но
        // покрывает contentPadding списка (8 dp).
        val tolerance = listBounds.height * 0.03f
        fun matchTop(line: Int): Float =
            composeRule.onNodeWithTag("outline-row-$line", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot.top - listBounds.top

        val first = matchTop(30)
        assertTrue(
            "первый матч на ~10% верха: $first при gap=$gap (list=$listBounds)",
            kotlin.math.abs(first - gap) <= tolerance,
        )

        composeRule.onNodeWithTag("outline-find-next").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-find-count").assertTextEquals("2/3")
        val second = matchTop(31)
        assertTrue(
            "второй матч тоже на ~10% верха: $second при gap=$gap",
            kotlin.math.abs(second - gap) <= tolerance,
        )
        assertTrue(
            "второй матч на той же высоте, что и первый: $second vs $first",
            kotlin.math.abs(second - first) <= tolerance,
        )

        composeRule.onNodeWithTag("outline-find-next").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-find-count").assertTextEquals("3/3")
        val third = matchTop(32)
        assertTrue(
            "третий матч тоже на ~10% верха: $third при gap=$gap",
            kotlin.math.abs(third - gap) <= tolerance,
        )
        // Оба видимы и оба выровнены scrollBy → отступ совпадает попиксельно.
        assertTrue(
            "третий матч на той же высоте, что и второй: $third vs $second",
            kotlin.math.abs(third - second) <= 1f,
        )
    }

    @Test
    fun findLastMatch_positionsItNearTheTop() {
        // T-262 круг 2 (dogfood): матч у КОНЦА списка тоже встаёт на ~10% верха.
        // При открытой панели поиска список получает нижний отступ ≈ viewport −
        // gap; без него скролл клампился последней строкой и матч оставался внизу.
        val manyLines = (0 until 60).map { if (it == 59) "* marker last" else "* Task $it" }
        val manyDoc = parseDocument(manyLines, "many.org")
        composeRule.setContent {
            LoadedOutline(
                document = manyDoc,
                rawText = manyLines.joinToString("\n"),
                relativePath = "many.org",
            )
        }
        openFindPanel()
        composeRule.onNodeWithTag("outline-find-input").performTextInput("marker")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-find-count").assertTextEquals("1/1")

        val listBounds = composeRule.onNodeWithTag("outline-list").fetchSemanticsNode().boundsInRoot
        val rowTop = composeRule.onNodeWithTag("outline-row-59", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.top - listBounds.top
        val gap = listBounds.height * 0.1f
        assertTrue(
            "последний матч на ~10% верха: $rowTop при gap=$gap (list=$listBounds)",
            kotlin.math.abs(rowTop - gap) <= listBounds.height * 0.03f,
        )
    }

    // ------------------------------------------------------------------
    // Командная панель M-x (S-038 FR-M1/FR-M2/FR-T2, ред. 2026-11-20, T-230)
    // ------------------------------------------------------------------

    @Test
    fun mxFab_isShownInTheLoadedOutline() {
        composeRule.setContent { LoadedOutline() }

        composeRule.onNodeWithTag("outline-mx-fab").assertIsDisplayed()
        // The old handle strip (ред. M47) and the 48 dp «M-x» button strip
        // are gone (ред. 2026-11-20, T-230).
        composeRule.onNodeWithTag("outline-mx-bar").assertDoesNotExist()
        composeRule.onNodeWithTag("outline-mx-open").assertDoesNotExist()
    }

    @Test
    fun mxFab_isHiddenOnError() {
        composeRule.setContent {
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "missing.org",
                    state = OutlineState.Error(OutlineErrorReason.NOT_IN_MIRROR),
                )
            }
        }

        composeRule.onNodeWithTag("outline-mx-fab").assertDoesNotExist()
    }

    @Test
    fun mxFab_isHiddenForAnEmptyDocument() {
        val empty = parseDocument(emptyList())
        composeRule.setContent {
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "empty.org",
                    state = OutlineState.Loaded(empty, ""),
                    rows = remember { emptyList<OutlineEntry>() },
                )
            }
        }

        composeRule.onNodeWithTag("outline-mx-fab").assertDoesNotExist()
    }

    @Test
    fun tappingTheMxFab_opensThePalette() {
        composeRule.setContent { LoadedOutline() }

        composeRule.onNodeWithTag("outline-mx-fab").performClick()

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-input").assertIsDisplayed()
        // FR-M3: an empty query lists every command in registry order. The
        // sheet scrolls (T-229: full height, no fixed 360 dp box), so the check
        // stays on the head of the list (T-213).
        composeRule.onNodeWithTag("mx-item-org-clock-in", useUnmergedTree = true)
            .assertIsDisplayed()
        // T-213: after T-210 `org-todo` is the 8th HEADING command and is not
        // composed without a query — filter it in as a user would.
        composeRule.onNodeWithTag("mx-input").performTextInput("todo")
        composeRule.onNodeWithTag("mx-item-org-todo", useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test
    fun typingInThePalette_findsTheTodoCommand() {
        composeRule.setContent { LoadedOutline() }

        composeRule.onNodeWithTag("outline-mx-fab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-input").performTextInput("todo")

        composeRule.onNodeWithTag("mx-item-org-todo", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-outline-hide-suball", useUnmergedTree = true)
            .assertDoesNotExist()
    }

    @Test
    fun headingCommandWithoutAFocus_waitsForARowAndRunsThere() {
        val pending = mutableStateOf<String?>(null)
        var cycled: Headline? = null
        composeRule.setContent {
            LoadedOutline(
                pendingCommandId = pending.value,
                onSetPendingCommand = { id -> pending.value = id },
                onCycleTodo = { headline -> cycled = headline },
            )
        }

        composeRule.onNodeWithTag("outline-mx-fab").performClick()
        composeRule.waitForIdle()
        // T-213: 16 commands and `org-todo` is the 8th — the fuzzy filter brings
        // it in (a real-use pattern that does not depend on the registry order;
        // T-229 — the list is full height now, the filter still keeps the check
        // deterministic).
        composeRule.onNodeWithTag("mx-input").performTextInput("todo")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-item-org-todo", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()

        // FR-T2: no focus → the «tap a row» banner, no command yet.
        composeRule.onNodeWithTag("outline-mx-target-banner").assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.mx_target_banner, "org-todo"),
        ).assertIsDisplayed()
        composeRule.runOnIdle {
            assertEquals("org-todo", pending.value)
            assertNull(cycled)
        }

        // A short tap on the row runs the command instead of the row menu.
        // S-061 (T-352): combinedClickable с onDoubleClick откладывает onClick
        // на double-tap timeout — ждём эффект команды (урок повестки, круг 2).
        composeRule.onNodeWithTag("outline-row-0").performClick()
        composeRule.waitUntil(5_000) { cycled != null }

        composeRule.runOnIdle {
            assertEquals("Fix the door handle", cycled?.title)
            assertNull(pending.value)
        }
        composeRule.onNodeWithTag("outline-mx-target-banner").assertDoesNotExist()
        composeRule.onNodeWithTag("outline-todo-cycle-0").assertDoesNotExist()
    }

    @Test
    fun cancelButton_leavesTheTapARowMode() {
        val pending = mutableStateOf<String?>("org-todo")
        composeRule.setContent {
            LoadedOutline(
                pendingCommandId = pending.value,
                onSetPendingCommand = { id -> pending.value = id },
                onCycleTodo = {},
            )
        }

        composeRule.onNodeWithTag("outline-mx-target-banner").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-mx-target-cancel").performClick()
        composeRule.waitForIdle()

        composeRule.runOnIdle { assertNull(pending.value) }
        composeRule.onNodeWithTag("outline-mx-target-banner").assertDoesNotExist()
    }

    @Test
    fun mxPalette_listsTheScheduleCommand() {
        composeRule.setContent { LoadedOutline() }

        composeRule.onNodeWithTag("outline-mx-fab").performClick()
        composeRule.waitForIdle()

        // S-038 FR-M3 (T-210): the 16-command registry includes org-schedule.
        composeRule.onNodeWithTag("mx-item-org-schedule", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-org-deadline", useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test
    fun scheduleCommandWithoutAFocus_opensTheDatePickerForTheTappedRow() {
        val pending = mutableStateOf<String?>(null)
        composeRule.setContent {
            LoadedOutline(
                pendingCommandId = pending.value,
                onSetPendingCommand = { id -> pending.value = id },
                onSetPlanning = { _, _, _ -> },
            )
        }

        composeRule.onNodeWithTag("outline-mx-fab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-item-org-schedule", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()

        // FR-T2: no focus → the «tap a row» banner, no dialog yet.
        composeRule.onNodeWithTag("outline-mx-target-banner").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-planning-dialog").assertDoesNotExist()

        // FR-P4: the tapped row opens the planning DatePicker.
        // S-061 (T-352): одиночный тап отложен double-tap timeout — ждём диалог.
        composeRule.onNodeWithTag("outline-row-0").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("outline-planning-dialog").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("outline-planning-dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-mx-target-banner").assertDoesNotExist()
    }

    @Test
    fun findPanel_isRenderedBelowTheList() {
        composeRule.setContent { LoadedOutline() }
        openFindPanel()

        val findTop = composeRule.onNodeWithTag("outline-find-bar")
            .fetchSemanticsNode().boundsInRoot.top
        val rowTop = composeRule.onNodeWithTag("outline-row-0")
            .fetchSemanticsNode().boundsInRoot.top
        val fabBounds = composeRule.onNodeWithTag("outline-mx-fab")
            .fetchSemanticsNode().boundsInRoot
        val rootBounds = composeRule.onRoot().fetchSemanticsNode().boundsInRoot

        // S-038 FR-F1 (ред. 2026-11-20, T-230): [список (в его области —
        // overlay FAB)] → [панель «Найти»]. Кнопка целиком выше панели
        // (FR-M1) и прижата к правому краю с отступом 16 dp.
        assertTrue("the find panel is below the list", findTop > rowTop)
        assertTrue("the M-x FAB is entirely above the find panel", fabBounds.bottom <= findTop)
        assertEquals(
            "the FAB right edge is 16 dp from the screen right edge",
            16f * composeRule.density.density,
            rootBounds.right - fabBounds.right,
            2f,
        )
    }

    // ------------------------------------------------------------------
    // Жесты M-x (S-038 FR-G, ред. 2026-11-20, T-230; правая панель — ред. T-228)
    // ------------------------------------------------------------------

    @Test
    fun leftSwipe_opensQuickPanel_tapIsearch_opensFindPanel() {
        // T-228: открытость панели hoisted (паттерн AppRoot/filterPanelOpen).
        composeRule.setContent {
            val panelOpen = remember { mutableStateOf(false) }
            LoadedOutline(
                quickPanelOpen = panelOpen.value,
                onOpenQuickPanel = { panelOpen.value = true },
                onCloseQuickPanel = { panelOpen.value = false },
            )
        }
        composeRule.onNodeWithTag("outline-find-bar").assertDoesNotExist()

        // Свайп справа налево по строке: корневой детектор ловит горизонталь
        // (строка её не консюмит) и открывает ПРАВУЮ панель (FR-G3 ред. T-228).
        composeRule.onNodeWithTag("outline-row-0").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-quick-panel").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-quick-item-isearch-forward", useUnmergedTree = true)
            .assertIsDisplayed()
        // AC-1: панель СПРАВА — лист прижат к правому краю и начинается сверху
        // (не bottom-sheet). Левый край листа НЕ правее центра экрана: ширина
        // min(320 dp, экран−48 dp) больше половины телефонного экрана (411 dp
        // на AVD) — механика agenda «один в один» (T-228: буквальное
        // left > centerX несовместимо с ней, проверяем якорь справа).
        val rootBounds = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val panelBounds = composeRule.onNodeWithTag("outline-quick-panel")
            .fetchSemanticsNode().boundsInRoot
        assertEquals(rootBounds.right, panelBounds.right, 1f)
        assertTrue("the panel does not span the whole screen", panelBounds.left > rootBounds.left)
        assertTrue("the panel starts at the top, not the bottom", panelBounds.top < rootBounds.height / 2f)
        composeRule.onNodeWithText(context.getString(R.string.mx_quick_panel_title))
            .assertIsDisplayed()

        composeRule.onNodeWithTag("outline-quick-item-isearch-forward", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()

        // Панель закрыта, панель «Найти» открыта внизу (FR-G3/FR-F1).
        composeRule.onNodeWithTag("outline-quick-panel").assertDoesNotExist()
        composeRule.onNodeWithTag("outline-find-bar").assertIsDisplayed()
    }

    @Test
    fun quickPanel_closesByScrimTap() {
        composeRule.setContent {
            val panelOpen = remember { mutableStateOf(true) }
            LoadedOutline(
                quickPanelOpen = panelOpen.value,
                onCloseQuickPanel = { panelOpen.value = false },
            )
        }
        composeRule.onNodeWithTag("outline-quick-panel").assertIsDisplayed()

        // Тап по scrim слева от листа закрывает панель (FR-G3, паттерн
        // agenda FR-C4): лист занимает правые min(320 dp, экран−48 dp).
        composeRule.onNodeWithTag("outline-quick-panel-scrim")
            .performTouchInput { click(percentOffset(0.05f, 0.5f)) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-quick-panel").assertDoesNotExist()
    }

    @Test
    fun quickPanel_closesByCloseButton() {
        composeRule.setContent {
            val panelOpen = remember { mutableStateOf(true) }
            LoadedOutline(
                quickPanelOpen = panelOpen.value,
                onCloseQuickPanel = { panelOpen.value = false },
            )
        }
        composeRule.onNodeWithTag("outline-quick-panel").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-quick-panel-close").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-quick-panel").assertDoesNotExist()
    }

    @Test
    fun rightSwipe_opensTheFileDrawer() {
        var drawerOpens = 0
        composeRule.setContent { LoadedOutline(onOpenDrawer = { drawerOpens += 1 }) }

        composeRule.onNodeWithTag("outline-row-0").performTouchInput { swipeRight() }
        composeRule.waitForIdle()

        composeRule.runOnIdle { assertEquals(1, drawerOpens) }
        // Быстрая панель правым свайпом не открывается.
        composeRule.onNodeWithTag("outline-quick-panel").assertDoesNotExist()
    }

    @Test
    fun rightSwipe_withOpenQuickPanel_closesPanel_notDrawer() {
        // FR-G4 ред. T-228 (паттерн agenda T-223): открытая панель + свайп
        // вправо закрывает панель, а не открывает левый drawer.
        var drawerOpens = 0
        composeRule.setContent {
            val panelOpen = remember { mutableStateOf(true) }
            LoadedOutline(
                quickPanelOpen = panelOpen.value,
                onCloseQuickPanel = { panelOpen.value = false },
                onOpenDrawer = { drawerOpens += 1 },
            )
        }
        composeRule.onNodeWithTag("outline-quick-panel").assertIsDisplayed()

        // Жест попадает на scrim поверх строки, но детектор корневого Box его
        // обрабатывает (дочерние узлы не консюмят горизонталь).
        composeRule.onNodeWithTag("outline-row-0").performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-quick-panel").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(0, drawerOpens) }
    }

    @Test
    fun rowTap_stillOpensRowMenu_afterHorizontalSwipes() {
        // Регресс: горизонтальный детектор не консюмит тапы — после свайпов
        // короткий тап по строке по-прежнему открывает меню строки. «Назад»
        // закрывает панель через единственный диспетчер корня (S-026 FR-3,
        // прецедент обёртки NavigationBackHandler выше).
        composeRule.setContent {
            val panelOpen = remember { mutableStateOf(false) }
            NavigationBackHandler(
                navState = NavState.of(Screen.Agenda).push(Screen.Outline("todo.org")),
                signals = BackSignals(outlineQuickPanelOpen = panelOpen.value),
                onCloseDrawer = {},
                onHandledByScreen = {},
                onPop = {},
                onCloseQuickPanel = { panelOpen.value = false },
            )
            LoadedOutline(
                quickPanelOpen = panelOpen.value,
                onOpenQuickPanel = { panelOpen.value = true },
                onCloseQuickPanel = { panelOpen.value = false },
            )
        }
        composeRule.onNodeWithTag("outline-row-0").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-quick-panel").assertIsDisplayed()
        // «Назад» закрывает быструю панель первой (CloseQuickPanel), экран остаётся.
        Espresso.pressBack()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-quick-panel").assertDoesNotExist()
        composeRule.onNodeWithTag("outline-row-0").performTouchInput { swipeRight() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("outline-row-0").performTouchInput { doubleClick() }
        // Пункт фокуса есть в меню каждой строки — меню открылось.
        composeRule.onNodeWithTag("outline-focus-0").assertIsDisplayed()
    }

    @Test
    fun systemBack_closesQuickPanelBeforeTheNarrowing() {
        // S-038 FR-G3 ред. T-228: панель открыта И сужение активно — «Назад»
        // сначала закрывает панель (CloseQuickPanel), второй снимает сужение
        // (guard экрана не тронут), файл остаётся.
        val session = NarrowingSession()
        session.setFocus(
            "todo.org",
            OutlineFocus(title = "Fix the door handle", level = 1, startLine = 0),
            0..2,
        )
        var left = 0
        val guard = ScreenBackGuard()
        val navState = NavState.of(Screen.Agenda).push(Screen.Outline("todo.org"))
        composeRule.setContent {
            val panelOpen = remember { mutableStateOf(true) }
            AndromacsTheme {
                NavigationBackHandler(
                    navState = navState,
                    signals = BackSignals(
                        outlineQuickPanelOpen = panelOpen.value,
                        outlineNarrowingActive = guard.active,
                    ),
                    onCloseDrawer = {},
                    onHandledByScreen = { guard.requestBack() },
                    onPop = { left++ },
                    onCloseQuickPanel = { panelOpen.value = false },
                )
                OutlineRoute(
                    relativePath = "todo.org",
                    repository = FakeOutlineRepository(document, documentRaw),
                    narrowingSession = session,
                    backGuard = guard,
                    onBack = { left++ },
                    onEdit = {},
                    quickPanelOpen = panelOpen.value,
                    onOpenQuickPanel = { panelOpen.value = true },
                    onCloseQuickPanel = { panelOpen.value = false },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-quick-panel").assertIsDisplayed()

        // Первый «Назад»: панель закрыта, сужение и файл остались.
        Espresso.pressBack()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-quick-panel").assertDoesNotExist()
        assertTrue(session.current("todo.org").isActive)
        assertEquals(0, left)

        // Второй «Назад»: сужение снято (guard экрана), файл остался.
        Espresso.pressBack()
        composeRule.waitForIdle()
        assertFalse(session.current("todo.org").isActive)
        assertEquals(0, left)
    }

    @Test
    fun verticalScroll_notBrokenByHorizontalSwipeDetector() {
        // AC-1: горизонтальный детектор на корне не перехватывает вертикальный
        // скролл списка (паттерн agenda, T-222). Длинный документ — список скроллится.
        val manyLines = (0 until 40).map { "* Task $it" }
        val manyDoc = parseDocument(manyLines, "many.org")
        composeRule.setContent {
            LoadedOutline(
                document = manyDoc,
                rawText = manyLines.joinToString("\n"),
                relativePath = "many.org",
            )
        }
        composeRule.onNodeWithTag("outline-row-0").assertIsDisplayed()

        // Вертикальный свайп по списку: LazyColumn консюмит vertical раньше
        // горизонтального детектора (тот копит только horizontal dragAmount).
        composeRule.onNodeWithTag("outline-row-0").performTouchInput {
            swipe(start = Offset(centerX, height - 2f), end = Offset(centerX, -600f), durationMillis = 400)
        }
        composeRule.waitForIdle()

        // Первая строка ушла за экран (LazyColumn убрал её из композиции),
        // быстрое меню НЕ открылось.
        composeRule.onNodeWithTag("outline-row-0").assertDoesNotExist()
        composeRule.onNodeWithTag("outline-quick-item-isearch-forward", useUnmergedTree = true)
            .assertDoesNotExist()
    }

    // ------------------------------------------------------------------
    // #+STARTUP: начальная свёртка при открытии (S-040 TC-4, T-231)
    // ------------------------------------------------------------------

    /** Файл с `#+STARTUP: overview` и вложенностью 1–3 (S-040 FR-1…FR-3). */
    private val startupLines = listOf(
        "#+STARTUP: overview",
        "* Проект :работа:",
        "Тело проекта.",
        "** Задача проекта",
        "*** Подзадача",
        "* Второй раздел",
    )

    @Test
    fun startupOverview_hidesChildrenAndKeepsTheMxFab() {
        val startupDocument = parseDocument(startupLines, "startup.org")
        composeRule.setContent {
            AndromacsTheme {
                OutlineRoute(
                    relativePath = "startup.org",
                    repository = FakeOutlineRepository(startupDocument, startupLines.joinToString("\n")),
                    narrowingSession = NarrowingSession(),
                    onBack = {},
                    onEdit = {},
                )
            }
        }
        composeRule.waitForIdle()

        // FR-2/FR-3: родители видимы, дети скрыты свёрткой overview.
        composeRule.onNodeWithTag("outline-row-1").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-row-5").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-row-3").assertDoesNotExist()
        composeRule.onNodeWithTag("outline-row-4").assertDoesNotExist()
        // S-036 FR-D1: свёрнутый родитель несёт «…» в конце первой строки.
        composeRule.onNodeWithTag("outline-body-1", useUnmergedTree = true)
            .assertTextContains("…", substring = true)

        // Регресс T-230: FAB на месте в свёрнутом дереве, тап открывает палитру.
        composeRule.onNodeWithTag("outline-mx-fab").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-input").assertIsDisplayed()
    }

    @Test
    fun startupOverview_showSuballThroughThePaletteExpandsTheTree() {
        val startupDocument = parseDocument(startupLines, "startup.org")
        composeRule.setContent {
            AndromacsTheme {
                OutlineRoute(
                    relativePath = "startup.org",
                    repository = FakeOutlineRepository(startupDocument, startupLines.joinToString("\n")),
                    narrowingSession = NarrowingSession(),
                    onBack = {},
                    onEdit = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-row-3").assertDoesNotExist()

        // Палитра → fuzzy «развернуть» → org-show-suball (паттерн флоу 39a).
        composeRule.onNodeWithTag("outline-mx-fab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-input").performTextInput("развернуть")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-item-org-show-suball", useUnmergedTree = true)
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        // FR-6: команды свёртки не менялись — дерево развёрнуто полностью.
        composeRule.onNodeWithTag("outline-row-3").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-row-4").assertIsDisplayed()
    }

    // ------------------------------------------------------------------
    // id-ссылки: резолв через индекс (S-009 §18 FR-ID5, TC-9, T-234)
    // ------------------------------------------------------------------

    /** The id-link source: a link in the BODY of the first headline. */
    private val idBodyLines = listOf(
        "* Источник",
        "Ссылка: [[id:abc-123][на цель]].",
    )

    /** The id-link source: a link in the HEADLINE line itself. */
    private val idTitleLines = listOf(
        "* Заголовок [[id:abc-123][на цель]]",
        "Тело.",
    )

    private class FakeIdLinkRepository(
        var resolution: IdResolution = IdResolution.NotFound,
    ) : IdLinkRepository {

        override suspend fun resolve(id: String): IdResolution = resolution
    }

    /**
     * Clicks the link whose annotation tag carries [targetPart] inside the
     * raw-row Text [bodyTag]: the exact glyph box comes from the text layout,
     * so the tap lands on the link annotation, not on the row around it.
     */
    private fun clickBodyLink(bodyTag: String, targetPart: String) {
        // Полный JVM-сьют: дождаться завершения async-load OutlineRoute, иначе
        // waitForIdle иногда пропускает кадр Loading и fetch падает до клика.
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag(bodyTag, useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        val node = composeRule.onNodeWithTag(bodyTag, useUnmergedTree = true)
        val results = mutableListOf<TextLayoutResult>()
        node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!
            .invoke(results)
        val layout = results.first()
        val text = layout.layoutInput.text
        // Compose 1.7+: links are LinkAnnotations, not plain string annotations.
        val annotation = text.getLinkAnnotations(0, text.length)
            .first { range ->
                val link = range.item
                link is LinkAnnotation.Clickable && link.tag.contains(targetPart)
            }
        val box = layout.getBoundingBox((annotation.start + annotation.end) / 2)
        node.performTouchInput { click(box.center) }
    }

    @Composable
    private fun IdLinkOutline(
        lines: List<String>,
        resolution: IdResolution,
        relativePath: String = "id-source.org",
        onOpenFileLink: (String, Int?) -> Unit = { _, _ -> },
    ) {
        val document = parseDocument(lines, relativePath)
        OutlineRoute(
            relativePath = relativePath,
            repository = FakeOutlineRepository(document, lines.joinToString("\n")),
            narrowingSession = NarrowingSession(),
            idLinkRepository = FakeIdLinkRepository(resolution),
            onBack = {},
            onEdit = {},
            onOpenFileLink = onOpenFileLink,
        )
    }

    @Test
    fun idLink_inBody_opensTheTargetFileAtTheHeadlineLine() {
        var opened: Pair<String, Int?>? = null
        composeRule.setContent {
            AndromacsTheme {
                IdLinkOutline(
                    lines = idBodyLines,
                    resolution = IdResolution.Found("id-target.org", 3),
                    onOpenFileLink = { path, line -> opened = path to line },
                )
            }
        }
        composeRule.waitForIdle()

        clickBodyLink("outline-body-0", "abc-123")
        composeRule.waitUntil(5_000) { opened != null }

        // FR-ID5: another file — the existing typed-navigation callback with
        // the headline line from the index (no navigation change, T-234).
        composeRule.runOnIdle { assertEquals("id-target.org" to 3, opened) }
    }

    @Test
    fun idLink_inHeadline_opensTheTargetFileAtTheHeadlineLine() {
        var opened: Pair<String, Int?>? = null
        composeRule.setContent {
            AndromacsTheme {
                IdLinkOutline(
                    lines = idTitleLines,
                    resolution = IdResolution.Found("id-target.org", 3),
                    onOpenFileLink = { path, line -> opened = path to line },
                )
            }
        }
        composeRule.waitForIdle()

        // AC-5: the headline surface is clickable too (the raw row draws it).
        clickBodyLink("outline-body-0", "abc-123")
        composeRule.waitUntil(5_000) { opened != null }

        composeRule.runOnIdle { assertEquals("id-target.org" to 3, opened) }
    }

    @Test
    fun idLink_inTheCurrentFile_scrollsToTheHeadline() {
        val lines = listOf(
            "* Task 0",
            "Ссылка: [[id:abc-123][на цель]].",
        ) + (1 until 30).map { "* Task $it" }
        composeRule.setContent {
            AndromacsTheme {
                IdLinkOutline(
                    lines = lines,
                    resolution = IdResolution.Found("todo.org", 25),
                    relativePath = "todo.org",
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-row-25").assertDoesNotExist()

        clickBodyLink("outline-body-0", "abc-123")
        composeRule.waitForIdle()

        // FR-ID5: the current file — the existing scroll mechanism.
        composeRule.onNodeWithTag("outline-row-25").assertIsDisplayed()
    }

    @Test
    fun idLink_notFound_showsTheDialogAndStaysInTheFile() {
        var opened = 0
        composeRule.setContent {
            AndromacsTheme {
                IdLinkOutline(
                    lines = idBodyLines,
                    resolution = IdResolution.NotFound,
                    onOpenFileLink = { _, _ -> opened++ },
                )
            }
        }
        composeRule.waitForIdle()

        clickBodyLink("outline-body-0", "abc-123")
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(
                context.getString(R.string.outline_link_id_not_found),
            ).fetchSemanticsNodes().isNotEmpty()
        }

        // FR-ID5: the explanation dialog, no navigation, no crash.
        composeRule.onNodeWithText(context.getString(R.string.outline_link_id_not_found))
            .assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(0, opened) }

        composeRule.onNodeWithText(context.getString(R.string.outline_link_close)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.outline_link_id_not_found))
            .assertDoesNotExist()
        composeRule.onNodeWithTag("outline-row-0").assertIsDisplayed()
    }

    // ------------------------------------------------------------------
    // org-id-get-create (S-009 §18 FR-ID7, T-236)
    // ------------------------------------------------------------------

    /** Fake PropertiesRepository: load/save без зеркала (паттерн FakeIdLinkRepository). */
    private class FakePropertiesRepository(
        var loadResult: PropertiesLoad,
        var saveResult: PropertiesSave = PropertiesSave.Saved,
    ) : PropertiesRepository {

        var saves: Int = 0
            private set
        var lastSaveProperties: List<PropertyRow>? = null
            private set

        override suspend fun load(relativePath: String, startLine: Int): PropertiesLoad = loadResult

        override suspend fun save(
            relativePath: String,
            startLine: Int,
            raw: ByteArray,
            properties: List<PropertyRow>,
        ): PropertiesSave {
            saves++
            lastSaveProperties = properties
            return saveResult
        }
    }

    /** OutlineRoute с fake-репозиториями: реальный VM createId, как в проде. */
    @Composable
    private fun IdCreateOutline(lines: List<String>, properties: PropertiesRepository?) {
        val document = parseDocument(lines, "todo.org")
        OutlineRoute(
            relativePath = "todo.org",
            repository = FakeOutlineRepository(document, lines.joinToString("\n")),
            narrowingSession = NarrowingSession(),
            propertiesRepository = properties,
            onBack = {},
            onEdit = {},
        )
    }

    private fun openIdCreateCommand() {
        // Как и clickBodyLink: FAB появляется только после Loaded, не Loading.
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("outline-mx-fab").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("outline-mx-fab").performClick()
        composeRule.waitForIdle()
        // «org-id» — однозначный префикс id команды (латиница: ввод в
        // instrumented-тесте детерминирован, русские алиасы покрыты JVM-тестом).
        composeRule.onNodeWithTag("mx-input").performTextInput("org-id")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-item-org-id-get-create", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun idGetCreate_pendingTap_writesTheIdThroughTheRepository() {
        val lines = listOf("* Task", "Body")
        val properties = FakePropertiesRepository(
            loadResult = PropertiesLoad.Loaded(
                title = "Task",
                properties = emptyList(),
                raw = lines.joinToString("\n").toByteArray(),
            ),
        )
        composeRule.setContent { AndromacsTheme { IdCreateOutline(lines, properties) } }
        composeRule.waitForIdle()

        openIdCreateCommand()

        // FR-T2: фокуса нет → баннер «тапните строку», команда ещё не выполнена.
        composeRule.onNodeWithTag("outline-mx-target-banner").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(0, properties.saves) }

        // Короткий тап по строке запускает команду на её заголовке.
        composeRule.onNodeWithTag("outline-row-0").performClick()
        composeRule.waitUntil(5_000) { properties.saves == 1 }

        // FR-ID7: записана строка с ключом ID и UUID-значением.
        val idRow = properties.lastSaveProperties?.single { row -> row.key == "ID" }
        assertTrue(
            "the saved value is a UUID",
            idRow != null &&
                Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
                    .matches(idRow.value),
        )
        composeRule.onNodeWithTag("outline-mx-target-banner").assertDoesNotExist()
    }

    @Test
    fun idGetCreate_existingId_showsMessageAndDoesNotSave() {
        val lines = listOf("* Task", ":PROPERTIES:", ":ID: existing", ":END:")
        val properties = FakePropertiesRepository(
            loadResult = PropertiesLoad.Loaded(
                title = "Task",
                properties = listOf(PropertyRow("ID", "existing")),
                raw = lines.joinToString("\n").toByteArray(),
            ),
        )
        composeRule.setContent { AndromacsTheme { IdCreateOutline(lines, properties) } }
        composeRule.waitForIdle()

        openIdCreateCommand()
        composeRule.onNodeWithTag("outline-row-0").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("outline-id-exists").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText(context.getString(R.string.outline_id_exists))
            .assertIsDisplayed()
        composeRule.runOnIdle { assertEquals("the existing ID is never overwritten", 0, properties.saves) }
    }

    @Test
    fun idGetCreate_saveFailure_showsTheErrorBanner() {
        val lines = listOf("* Task", "Body")
        val properties = FakePropertiesRepository(
            loadResult = PropertiesLoad.Loaded(
                title = "Task",
                properties = emptyList(),
                raw = lines.joinToString("\n").toByteArray(),
            ),
            saveResult = PropertiesSave.Failed(PropertiesFailure.CONFLICT),
        )
        composeRule.setContent { AndromacsTheme { IdCreateOutline(lines, properties) } }
        composeRule.waitForIdle()

        openIdCreateCommand()
        composeRule.onNodeWithTag("outline-row-0").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("outline-id-create-error").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText(
            context.getString(R.string.outline_id_create_error, "CONFLICT"),
        ).assertIsDisplayed()
    }

    @Test
    fun idGetCreate_withoutRepository_isHiddenFromThePalette() {
        // null-репозиторий → команды нет в палитре (паттерн onOpenAgenda=null).
        composeRule.setContent { LoadedOutline() }

        composeRule.onNodeWithTag("outline-mx-fab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-input").performTextInput("org-id")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("mx-item-org-id-get-create", useUnmergedTree = true)
            .assertDoesNotExist()
    }

    // ------------------------------------------------------------------
    // M-x buffer commands (S-041 FR-M1/M2/M3, T-240)
    // ------------------------------------------------------------------

    /** Opens the palette and filters it down to one command by its id. */
    private fun openMxCommand(id: String) {
        composeRule.onNodeWithTag("outline-mx-fab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-input").performTextInput(id)
        composeRule.waitForIdle()
    }

    @Test
    fun mxPalette_showsTheBufferCommands_andOccurWithAController() {
        composeRule.setContent {
            LoadedOutline(
                onOccur = {},
                onOpenDrawer = {},
                onSwitchToBuffer = {},
                onKillBuffer = {},
            )
        }

        // FR-M1: «буфер» находит все три команды управления буферами
        // (алиасы FR-M1); occur — по id. Фильтр — паттерн реального
        // использования (testing-flaky.md п.2).
        composeRule.onNodeWithTag("outline-mx-fab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-input").performTextInput("буфер")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-item-list-buffers", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-switch-to-buffer", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-kill-buffer", useUnmergedTree = true)
            .assertIsDisplayed()

        composeRule.onNodeWithTag("mx-input").performTextClearance()
        composeRule.onNodeWithTag("mx-input").performTextInput("occur")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-item-occur", useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test
    fun mxPalette_withoutOccurController_hidesOccur_butKeepsBufferCommands() {
        // FR-T5 для occur (нет контроллера — нет команды); FR-M3 для команд
        // буферов: видны всегда, null-колбэк — no-op.
        composeRule.setContent { LoadedOutline() }

        composeRule.onNodeWithTag("outline-mx-fab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-input").performTextInput("occur")
        composeRule.waitForIdle()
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
        composeRule.setContent { LoadedOutline(onOccur = { occurs++ }) }

        openMxCommand("occur")
        composeRule.onNodeWithTag("mx-item-occur", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("mx-sheet").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, occurs) }
    }

    @Test
    fun mxListBuffers_opensTheDrawer() {
        var drawers = 0
        composeRule.setContent { LoadedOutline(onOpenDrawer = { drawers++ }) }

        openMxCommand("list-buffers")
        composeRule.onNodeWithTag("mx-item-list-buffers", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("mx-sheet").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, drawers) }
    }

    @Test
    fun mxListBuffers_withoutDrawer_isANoOp() {
        // Широкий экран: onOpenDrawer = null — команда видна, но no-op
        // (контракт T-240); приложение не падает.
        composeRule.setContent { LoadedOutline(onOpenDrawer = null) }

        openMxCommand("list-buffers")
        composeRule.onNodeWithTag("mx-item-list-buffers", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("mx-sheet").assertDoesNotExist()
        composeRule.onNodeWithTag("outline-row-0").assertIsDisplayed()
    }

    @Test
    fun mxSwitchToBuffer_opensTheBufferSheet() {
        var sheets = 0
        composeRule.setContent { LoadedOutline(onSwitchToBuffer = { sheets++ }) }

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
        composeRule.setContent { LoadedOutline(onKillBuffer = { kills++ }) }

        openMxCommand("kill-buffer")
        composeRule.onNodeWithTag("mx-item-kill-buffer", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("mx-sheet").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, kills) }
    }

    // ------------------------------------------------------------------
    // Query-replace из режима просмотра (S-044 FR-R4, T-265)
    // ------------------------------------------------------------------

    @Test
    fun mxPalette_showsBothReplacePairsWithLiveCallbacks() {
        composeRule.setContent {
            LoadedOutline(
                onProjectReplace = {},
                onReplaceFromOutline = { _, _ -> },
            )
        }

        composeRule.onNodeWithTag("outline-mx-fab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-input").performTextInput("replace")
        composeRule.waitForIdle()
        // AC-1: запрос «replace» видит все четыре команды замены — проектную
        // и буферную пары (FR-T5: обе по живым колбэкам).
        listOf(
            "mx-item-project-query-replace-regexp",
            "mx-item-project-replace",
            "mx-item-query-replace",
            "mx-item-query-replace-regexp",
        ).forEach { tag ->
            composeRule.onNodeWithTag(tag, useUnmergedTree = true).assertIsDisplayed()
        }
        // Русский алиас «замена» тоже находит буферную пару (FR-M5).
        composeRule.onNodeWithTag("mx-input").performTextClearance()
        composeRule.onNodeWithTag("mx-input").performTextInput("замена")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-item-query-replace", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-query-replace-regexp", useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test
    fun mxPalette_withoutReplaceCallback_hidesTheBufferPair() {
        // FR-T5: без живого перехода в редактор команда была бы мёртвой.
        composeRule.setContent { LoadedOutline() }

        openMxCommand("query-replace")
        composeRule.onNodeWithTag("mx-item-query-replace", useUnmergedTree = true)
            .assertDoesNotExist()
        composeRule.onNodeWithTag("mx-item-query-replace-regexp", useUnmergedTree = true)
            .assertDoesNotExist()
    }

    @Test
    fun mxQueryReplace_passesTopVisibleLineAndLiteralMode_thenRegexpMode() {
        var line = -1
        var regex: Boolean? = null
        // Документ выше viewport: список прокручивается вручную, верхняя
        // видимая строка — не нулевая (проверяем «строку в момент тапа»).
        val longLines = (1..40).map { index -> "* Заголовок $index" }
        val longDocument = parseDocument(longLines, "long.org")
        val rows = OutlineTree.flatten(longDocument.roots, emptySet())
        val listState = LazyListState()
        composeRule.setContent {
            LoadedOutline(
                document = longDocument,
                rawText = longLines.joinToString("\n"),
                listState = listState,
                onReplaceFromOutline = { startLine, isRegex ->
                    line = startLine
                    regex = isRegex
                },
            )
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("outline-list").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("outline-list").performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        val topIndex = composeRule.runOnIdle { listState.firstVisibleItemIndex }
        assertTrue("список прокручен: index=$topIndex", topIndex > 0)

        openMxCommand("query-replace")
        composeRule.onNodeWithTag("mx-item-query-replace", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-sheet").assertDoesNotExist()
        composeRule.runOnIdle {
            assertEquals(rows[topIndex].headline.startLine, line)
            assertEquals(false, regex)
        }

        openMxCommand("query-replace-regexp")
        composeRule.onNodeWithTag("mx-item-query-replace-regexp", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertEquals(rows[topIndex].headline.startLine, line)
            assertEquals(true, regex)
        }
    }

    private class FakeOutlineRepository(
        private val document: OrgDocument,
        private val rawText: String,
    ) : OutlineDocumentRepository {

        override suspend fun load(relativePath: String): OutlineLoadResult =
            OutlineLoadResult.Loaded(document, rawText)
    }

    // ------------------------------------------------------------------
    // truncate-lines в outline (S-048 FR-8, T-281)
    // ------------------------------------------------------------------

    /** Semantics-ось horizontalScroll строки outline; `null` — скролла нет. */
    private fun outlineRowHorizontalAxis(startLine: Int): ScrollAxisRange? {
        val config = composeRule
            .onNodeWithTag("outline-body-$startLine", useUnmergedTree = true)
            .fetchSemanticsNode()
            .config
        return if (config.contains(SemanticsProperties.HorizontalScrollAxisRange)) {
            config[SemanticsProperties.HorizontalScrollAxisRange]
        } else {
            null
        }
    }

    @Test
    fun outlineTruncate_on_longLine_hasHorizontalScroll() {
        val long = "A".repeat(300)
        val lines = listOf("* $long", "* short")
        val document = parseDocument(lines, "long.org")
        val raw = lines.joinToString("\n")
        composeRule.setContent {
            LoadedOutline(
                document = document,
                rawText = raw,
                truncateLinesEnabled = true,
            )
        }
        composeRule.waitForIdle()

        val axis = outlineRowHorizontalAxis(0)
        assertNotNull("truncate ON must expose horizontal scroll", axis)
        assertTrue(
            "long row must be wider than the viewport (max=${axis!!.maxValue()})",
            axis.maxValue() > 0f,
        )
    }

    @Test
    fun outlineTruncate_off_keepsWrapWithoutHorizontalScroll() {
        val long = "A".repeat(300)
        val lines = listOf("* $long", "* short")
        val document = parseDocument(lines, "long.org")
        val raw = lines.joinToString("\n")
        composeRule.setContent {
            LoadedOutline(
                document = document,
                rawText = raw,
                truncateLinesEnabled = false,
            )
        }
        composeRule.waitForIdle()

        assertNull("wrap mode must not expose horizontal scroll", outlineRowHorizontalAxis(0))
    }

    @Test
    fun mxToggleTruncateLines_dispatchesFromOutline() {
        var toggles = 0
        composeRule.setContent {
            LoadedOutline(onToggleTruncateLines = { toggles++ })
        }
        openMxCommand("truncate")
        composeRule.onNodeWithTag(
            "mx-item-${MxCommands.TOGGLE_TRUNCATE_LINES}",
            useUnmergedTree = true,
        ).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("mx-sheet").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, toggles) }
    }

    // ------------------------------------------------------------------
    // S-058 FR-3 (T-311): C-v/M-v — страницы outline
    // ------------------------------------------------------------------

    @Test
    fun ctrlV_scrollsAPage_withTwoRowsOfOverlap_altVBack_clampsAtTheEnd() {
        // 60 заголовков — список в несколько экранов.
        val lines = (0 until 60).flatMap { listOf("* Headline $it", "body $it") }
        val longDocument = parseDocument(lines, "todo.org")
        val listState = LazyListState()
        composeRule.setContent {
            LoadedOutline(
                document = longDocument,
                rawText = lines.joinToString("\n"),
                listState = listState,
            )
        }
        composeRule.waitForIdle()
        // S-060 (T-329): хост берёт фокус на входе — тапа/фокуса не нужно;
        // клавиши идут через хук инъекции (FR-11).
        val visible = listState.layoutInfo.visibleItemsInfo.size
        assertTrue("длинный список не влезает целиком: visible=$visible", visible in 4..59)
        assertEquals(0, listState.firstVisibleItemIndex)
        // Третья с конца видимая строка остаётся на экране после страницы
        // (перекрытие — 2 строки).
        val overlapRow = listState.layoutInfo.visibleItemsInfo[visible - 3].index
        assertTrue(overlapRow > 0)

        performKeyInput(KeyCode.V, ctrl = true)
        composeRule.waitForIdle()
        val first = listState.firstVisibleItemIndex
        assertTrue("C-v листает вниз: first=$first", first > 0)
        assertTrue(
            "перекрытие 2 строки: строка $overlapRow остаётся видимой (first=$first)",
            first <= overlapRow,
        )
        composeRule.onNodeWithTag("outline-row-${overlapRow * 2}").assertExists()
        // Одна страница — меньше целого списка (60 заголовков → flatten = 60
        // строк: заголовок и тело в одной строке).
        val totalRows = listState.layoutInfo.totalItemsCount
        assertTrue("не весь список за одну страницу: $first из $totalRows", first < totalRows - visible)

        // Две страницы назад — начало списка; выше начала окно не едет
        // (клампинг). Экранная клавиатура не поднимается (инъекция), так
        // что шаги страниц между нажатиями стабильны.
        performKeyInput(KeyCode.V, alt = true)
        composeRule.waitForIdle()
        performKeyInput(KeyCode.V, alt = true)
        composeRule.waitForIdle()
        assertEquals("M-v возвращает к началу (клампинг сверху)", 0, listState.firstVisibleItemIndex)

        repeat(15) {
            performKeyInput(KeyCode.V, ctrl = true)
            composeRule.waitForIdle()
        }
        val end = listState.firstVisibleItemIndex
        val endVisible = listState.layoutInfo.visibleItemsInfo.size
        // Конец списка: последняя строка в окне (viewport без IME —
        // инъекция его не поднимает, потому граница — total − visible,
        // прежняя калибровка «> 50» была под ужатый IME viewport).
        assertTrue(
            "страницы доходят до конца списка: first=$end, visible=$endVisible, total=$totalRows",
            end + endVisible >= totalRows,
        )
        performKeyInput(KeyCode.V, ctrl = true)
        composeRule.waitForIdle()
        assertEquals("за последней строкей список не едет", end, listState.firstVisibleItemIndex)

        performKeyInput(KeyCode.V, alt = true)
        composeRule.waitForIdle()
        assertTrue("M-v с конца листает вверх", listState.firstVisibleItemIndex < end)
    }
    @Test
    fun ctrlV_singlePresses_strictlyForward_burstNeverReturns() {
        // T-377 (dogfood: «C-v прыгает и обратно возвращается, только дважды
        // подряд помогает»): одиночные нажатия с settle обязаны продвигать
        // окно СТРОГО вперёд; burst без settle — net вперёд, без отката ниже
        // старта (stale-layout доводка страницы откатывала окно на страницу).
        // T-379 круг 2: страница = полные строки − 2; фикстура 120 строк
        // (было 80): 6 одиночных + burst НЕ упираются в конец списка —
        // иначе burst находился бы у края и «продвинуть дальше» невозможно.
        val lines = (0 until 120).flatMap { listOf("* Headline $it", "body $it") }
        val longDocument = parseDocument(lines, "todo.org")
        val listState = LazyListState()
        composeRule.setContent {
            LoadedOutline(
                document = longDocument,
                rawText = lines.joinToString("\n"),
                listState = listState,
            )
        }
        composeRule.waitForIdle()
        var prev = listState.firstVisibleItemIndex
        repeat(6) { i ->
            performKeyInput(KeyCode.V, ctrl = true)
            composeRule.waitForIdle()
            val first = listState.firstVisibleItemIndex
            assertTrue("C-v откатил окно (step $i): $prev -> $first", first > prev)
            prev = first
        }
        val beforeBurst = listState.firstVisibleItemIndex
        repeat(4) { performKeyInput(KeyCode.V, ctrl = true) }
        composeRule.waitForIdle()
        val afterBurst = listState.firstVisibleItemIndex
        assertTrue(
            "burst откатил окно ниже старта: $beforeBurst -> $afterBurst",
            afterBurst >= beforeBurst,
        )
        assertTrue("burst продвинул окно: $beforeBurst -> $afterBurst", afterBurst > beforeBurst)
    }

    @Test
    fun ctrlS_opensTheFindPanel_ctrlGCloses() {
        // S-058 FR-5 (T-312): C-s открывает панель «Найти», C-g закрывает.
        composeRule.setContent { LoadedOutline() }
        composeRule.waitForIdle()
        performKeyInput(KeyCode.S, ctrl = true)
        composeRule.onNodeWithTag("outline-find-bar").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-find-input").performTextInput("door")
        composeRule.onNodeWithTag("outline-find-count").assertTextEquals("1/1")
        // C-g при фокусе в поле панели — Compose-путь: пересылается
        // `panelKeysForward` корня (S-060 FR-6, как у реального Ctrl+G).
        composeRule.onNodeWithTag("outline-find-input").performKeyInput {
            keyDown(Key.CtrlLeft)
            keyDown(Key.G)
            keyUp(Key.G)
            keyUp(Key.CtrlLeft)
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("outline-find-bar").fetchSemanticsNodes().apply {
            assertTrue("C-g закрывает панель", isEmpty())
        }
        // Панель закрылась — фокус возвращается хосту (T-329): клавиши
        // работают без повторного тапа (d10-сценарий).
        composeRule.waitForIdle()
        performKeyInput(KeyCode.S, ctrl = true)
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("outline-find-bar").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithTag("outline-find-bar").fetchSemanticsNodes().apply {
            assertTrue("C-s после C-g снова открывает панель", isNotEmpty())
        }
    }
    @Test
    fun metaS_o_opensOccur_onBothKeyPaths_andMetaSOtherIsAbsorbed() {
        // S-058 FR-6 (T-313): `M-s o` — тот же occur, что M-x; опечатка после
        // `M-s` поглощается; M-x occur продолжает работать.
        var occurs = 0
        composeRule.setContent { LoadedOutline(onOccur = { occurs++ }) }
        composeRule.waitForIdle()

        // Аппаратная клавиатура: Alt+s и `o` — key-события (хук инъекции,
        // S-060 FR-11; нормализатор/окно покрыты KeyHostTest).
        performKeyInput(KeyCode.S, alt = true)
        composeRule.runOnIdle { assertEquals("один M-s — ничего не открывает", 0, occurs) }
        performKeyInput(KeyCode.O)
        composeRule.runOnIdle { assertEquals(1, occurs) }

        // Unexpected Keyboard: Alt+s — key-событие, `o` — IME-коммит
        // через настоящий View-хост (offerCommit).
        performKeyInput(KeyCode.S, alt = true)
        performImeText("o")
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals(2, occurs) }

        // M-s x — «undefined key»: символ поглощён, префикс сброшен.
        performKeyInput(KeyCode.S, alt = true)
        performKeyInput(KeyCode.X)
        performKeyInput(KeyCode.O)
        composeRule.runOnIdle { assertEquals("после M-s x строка o — обычная клавиша", 2, occurs) }

        // M-x occur — прежний вход (запрет задачи).
        composeRule.onNodeWithTag("outline-mx-fab").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("mx-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mx-item-occur", useUnmergedTree = true).performClick()
        composeRule.runOnIdle { assertEquals(3, occurs) }
    }

    // ------------------------------------------------------------------
    // S-061 (T-352): буферная модель outline — point/mark, тап, RET, M-w
    // ------------------------------------------------------------------

    @Test
    fun singleTap_doesNotOpenMenu_doubleTapOpens() {
        composeRule.setContent { LoadedOutline() }
        composeRule.waitForIdle()
        // AC-3: одиночный тап ставит point, меню НЕ открывает.
        composeRule.onNodeWithTag("outline-row-0").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-focus-0").assertDoesNotExist()
        // Двойной тап открывает меню строки.
        composeRule.onNodeWithTag("outline-row-0").performTouchInput { doubleClick() }
        composeRule.onNodeWithTag("outline-focus-0").assertIsDisplayed()
    }

    @Test
    fun singleTap_movesPointToTheTappedRow_andRetOpensIt() {
        composeRule.setContent { LoadedOutline() }
        composeRule.waitForIdle()
        val row1 = document.roots[1].startLine
        // Тап по второй строке переносит point туда (selected-семантика строки).
        composeRule.onNodeWithTag("outline-row-$row1").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onNodeWithTag("outline-row-$row1").fetchSemanticsNode()
                .config[SemanticsProperties.Selected] == true
        }
        // Одиночный тап не открыл меню.
        composeRule.onNodeWithTag("outline-focus-$row1").assertDoesNotExist()
        // RET открывает меню строки под point (второй, не первой).
        performKeyInput(KeyCode.ENTER)
        composeRule.onNodeWithTag("outline-focus-$row1").assertIsDisplayed()
    }

    @Test
    fun ret_opensTheMenuOfTheRowUnderPoint() {
        composeRule.setContent { LoadedOutline() }
        composeRule.waitForIdle()
        // point стартует на первой строке — RET открывает её меню.
        performKeyInput(KeyCode.ENTER)
        composeRule.onNodeWithTag("outline-focus-0").assertIsDisplayed()
    }

    @Test
    fun markRegionCopy_putsCharacterFragmentInTheSharedKillRing() {
        val ring = KillRing()
        composeRule.setContent { LoadedOutline(killRing = ring) }
        composeRule.waitForIdle()
        // C-SPC ставит mark в point (начало буфера первой строки).
        performKeyInput(KeyCode.SPACE, ctrl = true)
        composeRule.waitForIdle()
        // C-f ×5 — регион [0,5) = "* TOD" (символы, не строки).
        repeat(5) { performKeyInput(KeyCode.F, ctrl = true) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-mark-modeline")
            .assertTextEquals(context.getString(R.string.outline_mark_region, 5))
        val status = composeRule.onNodeWithTag("outline-status").fetchSemanticsNode().boundsInRoot
        val mark = composeRule.onNodeWithTag("outline-mark-modeline").fetchSemanticsNode().boundsInRoot
        assertTrue("mark — сегмент нижней status line", mark.top >= status.top - 0.5f)
        assertTrue("mark — сегмент нижней status line", mark.bottom <= status.bottom + 0.5f)
        // M-w кладёт символьный фрагмент в общий kill-ring.
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals("* TOD", ring.head()) }
        // mark снят — баннер региона исчез.
        composeRule.onAllNodesWithTag("outline-mark-modeline").fetchSemanticsNodes().apply {
            assertTrue("mark снимается после M-w", isEmpty())
        }
    }

    @Test
    fun killRingSave_withoutMark_showsNoMarkBanner() {
        val ring = KillRing()
        composeRule.setContent { LoadedOutline(killRing = ring) }
        composeRule.waitForIdle()
        performKeyInput(KeyCode.W, alt = true)
        composeRule.onNodeWithTag("outline-no-mark").assertIsDisplayed()
        composeRule.runOnIdle { assertTrue("без mark копия не кладётся в ring", ring.isEmpty()) }
    }

    @Test
    fun emptyRegion_mwIsNoOp() {
        // S-059 §8 (F-1 ревью M83): mark == point — M-w no-op: копии нет,
        // баннер, mark НЕ снимается (канон T-353 ×3 / версии T-316).
        val ring = KillRing()
        composeRule.setContent { LoadedOutline(killRing = ring) }
        composeRule.waitForIdle()
        performKeyInput(KeyCode.SPACE, ctrl = true)
        // idle МЕЖДУ клавишами: иначе stale remember-проекция (F-2) маскирует
        // F-1 (bounds=null → баннер вместо копии пустого региона).
        composeRule.waitForIdle()
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-no-mark").assertIsDisplayed()
        composeRule.runOnIdle { assertTrue("копии нет", ring.isEmpty()) }
        composeRule.onNodeWithTag("outline-mark-modeline").assertIsDisplayed()
    }

    @Test
    fun burstCopy_readsLiveMarkPointNotRememberProjection() {
        // F-2 (ревью M83): C-SPC + 5×C-f + M-w БЕЗ waitForIdle — копия живого
        // региона [0,5); stale remember-проекция дала бы null → копии нет.
        val ring = KillRing()
        composeRule.setContent { LoadedOutline(killRing = ring) }
        composeRule.waitForIdle()
        performKeyInput(KeyCode.SPACE, ctrl = true)
        repeat(5) { performKeyInput(KeyCode.F, ctrl = true) }
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals("* TOD", ring.head()) }
    }

    @Test
    fun reload_preservesPointRow_notResetToFirst() {
        // D-4 (гейт T-354): reload (Loading→Loaded) размонтирует OutlineContent;
        // point переживает remount (S-061 §8 — кламп в ближайшую валидную
        // позицию, не сброс на первую строку). Регресс hoisting T-352:
        // remember внутри OutlineContent терялся на ветке Loading.
        var state by mutableStateOf<OutlineState>(
            OutlineState.Loaded(document, documentRaw),
        )
        composeRule.setContent { LoadedOutline(stateOverride = state) }
        composeRule.waitForIdle()
        // point на вторую строку (тап ставит point, S-061 FR-4; tag = startLine).
        val row1 = document.roots[1].startLine
        composeRule.onNodeWithTag("outline-row-$row1").performClick()
        // point ставится отложенным onClick (double-tap timeout, D-7 T-352).
        composeRule.waitUntil(5_000) {
            composeRule.onNodeWithTag("outline-row-$row1").fetchSemanticsNode()
                .config[SemanticsProperties.Selected] == true
        }
        // reload: Loading → Loaded (тот же документ).
        state = OutlineState.Loading
        composeRule.waitForIdle()
        state = OutlineState.Loaded(document, documentRaw)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-row-$row1").assertIsSelected()
    }

    @Test
    fun rowMenu_closesWhenOwnerRowShiftsOnReload() {
        // Ревью T-352 D-10: identity владельца меню — содержимое slice, а не
        // startLine: после вставки строки выше прежний номер занимает ДРУГАЯ
        // строка — меню не должно «переехать» на неё.
        val lines = listOf("* Headline 0", "body 0", "* Headline 1", "body 1")
        var raw by mutableStateOf(lines.joinToString("\n"))
        var document by mutableStateOf(parseDocument(lines, "todo.org"))
        composeRule.setContent {
            LoadedOutline(document = document, rawText = raw)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-row-0").performTouchInput { doubleClick() }
        composeRule.waitForIdle()
        // focus-пункт меню есть у каждой строки (fold-пункт — только с детьми).
        composeRule.onNodeWithTag("outline-focus-0").assertExists()
        // Вставка выше: startLine=0 теперь занимает чужой заголовок.
        val shifted = listOf("* Inserted", "* Headline 0", "body 0", "* Headline 1", "body 1")
        raw = shifted.joinToString("\n")
        document = parseDocument(shifted, "todo.org")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-focus-0").assertDoesNotExist()
    }

    // --- S-036 §17 (T-378): аппаратный Tab (org-cycle) + кнопка клавиатуры ---
    // Круг 3: шевроны строк и кнопка Tab отменены владельцем (визуальный шум/
    // «лишняя»); свёртка — аппаратный Tab (FR-G6) и меню строки; быстрая
    // панель — прежняя (FR-G4 отменён).

    @Test
    fun hardwareTab_togglesFoldingOfRowUnderPoint() {
        var toggled: Headline? = null
        composeRule.setContent { LoadedOutline(onToggleFolding = { toggled = it }) }
        composeRule.waitForIdle()
        performKeyInput(KeyCode.TAB)
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals(0, toggled?.startLine) }
    }

    @Test
    fun hardwareTab_onLeafRow_isNoOp() {
        var toggled: Headline? = null
        composeRule.setContent { LoadedOutline(onToggleFolding = { toggled = it }) }
        composeRule.waitForIdle()
        // point на лист «Проект» (второй корень, детей нет).
        val row1 = document.roots[1].startLine
        composeRule.onNodeWithTag("outline-row-$row1").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onNodeWithTag("outline-row-$row1").fetchSemanticsNode()
                .config[SemanticsProperties.Selected] == true
        }
        performKeyInput(KeyCode.TAB)
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertNull("Tab на листе — no-op", toggled) }
        // point не сдвинут.
        composeRule.onNodeWithTag("outline-row-$row1").assertIsSelected()
    }

    @Test
    fun hardwareTab_collapseThenExpand_roundTrip() {
        // Сквозной цикл через hoisted folding: свернуть → «…», дети скрыты;
        // развернуть → дети снова видны. point на родителе (line 0).
        var folding by mutableStateOf(FoldingState())
        composeRule.setContent {
            LoadedOutline(
                folding = folding,
                onToggleFolding = { headline -> folding = folding.toggle(headline) },
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-row-$childLine").assertIsDisplayed()
        performKeyInput(KeyCode.TAB)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-row-$childLine").assertDoesNotExist()
        composeRule.onNodeWithTag("outline-body-0", useUnmergedTree = true)
            .assertTextContains("…", substring = true)
        performKeyInput(KeyCode.TAB)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-row-$childLine").assertIsDisplayed()
    }

    @Test
    fun keyboardButton_raisesKeyboardViaHost() {
        composeRule.setContent { LoadedOutline() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-keyboard-action").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-keyboard-action").assertContentDescriptionEquals(
            context.getString(R.string.outline_keyboard),
        )
        composeRule.onNodeWithTag("outline-keyboard-action").performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            val host = KeyHostRegistry.current()
            assertNotNull("хост outline скомпозирован", host)
            assertTrue("клавиатура поднята по тапу (P-003)", host!!.keyboardShownByTap)
        }
    }

    @Test
    fun quickPanel_staysIsearchOnly() {
        // S-036 §17 FR-G4 (T-378 круг 3): пара глобальной свёртки отменена
        // владельцем («пока свайпы не нужны для сворачивания») — панель прежняя.
        composeRule.setContent { LoadedOutline(quickPanelOpen = true) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-quick-item-isearch-forward", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("outline-quick-item-org-show-suball", useUnmergedTree = true)
            .assertDoesNotExist()
        composeRule.onNodeWithTag("outline-quick-item-outline-hide-suball", useUnmergedTree = true)
            .assertDoesNotExist()
    }

    @Test
    fun pageDown_neverSticks_reachesEndOfLongList() {
        // T-379 (dogfood: C-v залипает на overview): 25 одиночных C-v на 150
        // заголовках — окно монотонно вперёд и достигает конца списка.
        // Stale-snap-back прежнего кода возвращал окно назад (залипание).
        val lines = List(150) { index -> "* H$index" }
        val doc = parseDocument(lines, "long.org")
        val listState = LazyListState()
        composeRule.setContent {
            LoadedOutline(
                document = doc,
                rawText = lines.joinToString("\n"),
                listState = listState,
            )
        }
        composeRule.waitForIdle()
        var lastIndex = 0
        repeat(25) { step ->
            performKeyInput(KeyCode.V, ctrl = true)
            composeRule.waitForIdle()
            val current = listState.firstVisibleItemIndex
            assertTrue("шаг $step: окно не откатилось ($current < $lastIndex)", current >= lastIndex)
            lastIndex = current
        }
        assertTrue("25 страниц достигают конца 150 строк, залипания нет", lastIndex > 100)
    }
}
