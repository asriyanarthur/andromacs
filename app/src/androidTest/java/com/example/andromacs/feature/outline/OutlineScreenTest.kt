package com.example.andromacs.feature.outline

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.R
import com.example.andromacs.core.editor.PlanningDate
import com.example.andromacs.core.parser.FoldingState
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgParseConfig
import com.example.andromacs.core.parser.OutlineEntry
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.core.parser.OutlineTree
import com.example.andromacs.core.parser.RustOrgParserEngine
import com.example.andromacs.feature.todo.TodoFailure
import com.example.andromacs.ui.navigation.BackSignals
import com.example.andromacs.ui.navigation.NavState
import com.example.andromacs.ui.navigation.NavigationBackHandler
import com.example.andromacs.ui.navigation.Screen
import com.example.andromacs.ui.navigation.ScreenBackGuard
import com.example.andromacs.ui.theme.AndromacsTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * Not executed in the current no-SDK environment (no emulator/device).
 */
@RunWith(AndroidJUnit4::class)
class OutlineScreenTest {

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
        document: OrgDocument = this@OutlineScreenTest.document,
        rawText: String = documentRaw,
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
    ) {
        AndromacsTheme {
            OutlineScreen(
                relativePath = relativePath,
                state = OutlineState.Loaded(document, rawText),
                onBack = {},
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
                rows = rowsOf(document, folding),
                pendingCommandId = pendingCommandId,
                onSetPendingCommand = onSetPendingCommand,
                onOpenAgenda = onOpenAgenda,
                onOpenCapture = onOpenCapture,
            )
        }
    }

    @Test
    fun externalLinkDialog_offersCopy() {
        var copied: String? = null
        composeRule.setContent {
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "todo.org",
                    state = OutlineState.Loaded(document, documentRaw),
                    onBack = {},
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
    fun clockOutMenu_reportsClick() {
        var stopped = 0
        composeRule.setContent {
            LoadedOutline(onClockOut = { stopped++ })
        }

        composeRule.onNodeWithText("⋮").performClick()
        composeRule.onNodeWithTag("outline-clock-out").performClick()
        composeRule.runOnIdle { assertTrue(stopped == 1) }
    }

    @Test
    fun loaded_showsTitleTodoPriorityTagsAndPlanning() {
        composeRule.setContent { LoadedOutline() }

        composeRule.onNodeWithText("todo.org").assertIsDisplayed()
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
                    onBack = {},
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
                    onBack = {},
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
        composeRule.onNodeWithTag("outline-row-0").performClick()
        composeRule.onNodeWithTag("outline-fold-menu-0").performClick()
        composeRule.onNodeWithTag("outline-body-$childLine", useUnmergedTree = true)
            .assertDoesNotExist()
        // FR-D1: the folded headline carries «…» at the end of its first line.
        composeRule.onNodeWithTag("outline-body-0", useUnmergedTree = true)
            .assertTextContains("…", substring = true)

        composeRule.onNodeWithTag("outline-row-0").performClick()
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
        composeRule.onNodeWithTag("outline-row-0").performClick()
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
    fun collapseAllMenu_hidesAllSubtrees() {
        composeRule.setContent {
            var folding by remember { mutableStateOf(FoldingState()) }
            LoadedOutline(
                folding = folding,
                onToggleFolding = { headline -> folding = folding.toggle(headline) },
                onCollapseAll = { folding = folding.collapseAll(document) },
                onExpandAll = { folding = folding.expandAll() },
            )
        }

        composeRule.onNodeWithText("⋮").performClick()
        composeRule.onNodeWithText(context.getString(R.string.outline_collapse_all))
            .performClick()
        composeRule.onNodeWithTag("outline-body-$childLine").assertDoesNotExist()
    }

    @Test
    fun editAction_callsCallback() {
        var edited = false
        composeRule.setContent { LoadedOutline(onEdit = { edited = true }) }

        composeRule.onNodeWithText(context.getString(R.string.outline_edit)).performClick()
        composeRule.runOnIdle { assertTrue(edited) }
    }

    @Test
    fun searchAction_isInTheHeaderAndCallsBack() {
        var searched = false
        composeRule.setContent { LoadedOutline(onSearch = { searched = true }) }

        composeRule.onNodeWithTag("outline-search").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertTrue(searched) }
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
        composeRule.onNodeWithTag("outline-row-0").performClick()
        composeRule.onNodeWithTag("outline-todo-cycle-0").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-todo-cycle-0").performClick()

        composeRule.runOnIdle {
            assertEquals("Fix the door handle", cycled?.title)
            assertEquals(0, cycled?.startLine)
        }

        composeRule.onNodeWithTag("outline-row-${document.roots[1].startLine}").performClick()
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
                    onBack = {},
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
        composeRule.onNodeWithTag("outline-mx-open").performClick()
        composeRule.waitForIdle()
        // T-213: the palette list is a 360 dp LazyColumn; `org-todo` is the 8th
        // command and is composed only after the fuzzy filter (real-use path).
        composeRule.onNodeWithTag("outline-mx-input").performTextInput("todo")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-mx-item-org-todo", useUnmergedTree = true)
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

    /** ⋮ → «Найти»: the panel is the screen's state (S-037 FR-S1). */
    private fun openFindPanel() {
        composeRule.onNodeWithText("⋮").performClick()
        composeRule.onNodeWithTag("outline-find-open").performClick()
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
        composeRule.setContent { LoadedOutline() }
        openFindPanel()

        composeRule.onNodeWithTag("outline-find-input").performTextInput("home")
        composeRule.onNodeWithTag("outline-find-close").performClick()
        composeRule.onNodeWithTag("outline-find-bar").assertDoesNotExist()

        // Reopening starts from an empty query (FR-S5).
        openFindPanel()
        composeRule.onNodeWithTag("outline-find-count").assertTextEquals("0/0")
    }

    // ------------------------------------------------------------------
    // Командная панель M-x (S-038 FR-M1/FR-M2/FR-T2, T-209)
    // ------------------------------------------------------------------

    @Test
    fun mxBar_isShownInTheLoadedOutline() {
        composeRule.setContent { LoadedOutline() }

        composeRule.onNodeWithTag("outline-mx-bar").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-mx-open").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.mx_bar_hint)).assertIsDisplayed()
    }

    @Test
    fun mxBar_isHiddenOnError() {
        composeRule.setContent {
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "missing.org",
                    state = OutlineState.Error(OutlineErrorReason.NOT_IN_MIRROR),
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("outline-mx-bar").assertDoesNotExist()
    }

    @Test
    fun mxBar_isHiddenForAnEmptyDocument() {
        val empty = parseDocument(emptyList())
        composeRule.setContent {
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "empty.org",
                    state = OutlineState.Loaded(empty, ""),
                    onBack = {},
                    rows = remember { emptyList<OutlineEntry>() },
                )
            }
        }

        composeRule.onNodeWithTag("outline-mx-bar").assertDoesNotExist()
    }

    @Test
    fun tappingTheMxBar_opensThePalette() {
        composeRule.setContent { LoadedOutline() }

        composeRule.onNodeWithTag("outline-mx-open").performClick()

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-mx-input").assertIsDisplayed()
        // FR-M3: an empty query lists every command in registry order. Only the
        // first rows fit the 360 dp LazyColumn, so the check stays on the head
        // of the list (T-213).
        composeRule.onNodeWithTag("outline-mx-item-org-clock-in", useUnmergedTree = true)
            .assertIsDisplayed()
        // T-213: after T-210 `org-todo` is the 8th HEADING command and is not
        // composed without a query — filter it in as a user would.
        composeRule.onNodeWithTag("outline-mx-input").performTextInput("todo")
        composeRule.onNodeWithTag("outline-mx-item-org-todo", useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test
    fun typingInThePalette_findsTheTodoCommand() {
        composeRule.setContent { LoadedOutline() }

        composeRule.onNodeWithTag("outline-mx-open").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-mx-input").performTextInput("todo")

        composeRule.onNodeWithTag("outline-mx-item-org-todo", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("outline-mx-item-outline-hide-suball", useUnmergedTree = true)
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

        composeRule.onNodeWithTag("outline-mx-open").performClick()
        composeRule.waitForIdle()
        // T-213: 16 commands, only the first rows fit the 360 dp LazyColumn and
        // `org-todo` is the 8th — the fuzzy filter brings it in (a real-use
        // pattern that does not depend on the registry order).
        composeRule.onNodeWithTag("outline-mx-input").performTextInput("todo")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-mx-item-org-todo", useUnmergedTree = true)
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
        composeRule.onNodeWithTag("outline-row-0").performClick()
        composeRule.waitForIdle()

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

        composeRule.onNodeWithTag("outline-mx-open").performClick()
        composeRule.waitForIdle()

        // S-038 FR-M3 (T-210): the 16-command registry includes org-schedule.
        composeRule.onNodeWithTag("outline-mx-item-org-schedule", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("outline-mx-item-org-deadline", useUnmergedTree = true)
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

        composeRule.onNodeWithTag("outline-mx-open").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("outline-mx-item-org-schedule", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()

        // FR-T2: no focus → the «tap a row» banner, no dialog yet.
        composeRule.onNodeWithTag("outline-mx-target-banner").assertIsDisplayed()
        composeRule.onNodeWithTag("outline-planning-dialog").assertDoesNotExist()

        // FR-P4: the tapped row opens the planning DatePicker.
        composeRule.onNodeWithTag("outline-row-0").performClick()
        composeRule.waitForIdle()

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
        val barTop = composeRule.onNodeWithTag("outline-mx-bar")
            .fetchSemanticsNode().boundsInRoot.top

        // S-038 FR-F1: [список] → [панель «Найти»] → [полоса M-x].
        assertTrue("the find panel is below the list", findTop > rowTop)
        assertTrue("the find panel is above the M-x bar", findTop < barTop)
    }

    private class FakeOutlineRepository(
        private val document: OrgDocument,
        private val rawText: String,
    ) : OutlineDocumentRepository {

        override suspend fun load(relativePath: String): OutlineLoadResult =
            OutlineLoadResult.Loaded(document, rawText)
    }
}
