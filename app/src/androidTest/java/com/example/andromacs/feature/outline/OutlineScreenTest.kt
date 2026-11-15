package com.example.andromacs.feature.outline

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.R
import com.example.andromacs.core.parser.FoldingState
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgParseConfig
import com.example.andromacs.core.parser.OutlineEntry
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.core.parser.OutlineSelection
import com.example.andromacs.core.parser.OutlineTree
import com.example.andromacs.core.parser.RustOrgParserEngine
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
 * S-036 (T-199) moved the visible rows and the selected row into the
 * ViewModel, so every `OutlineScreen(...)` call of this file supplies `rows`
 * (the flatten result the VM would compute) and `selection`.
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
        selection: Int? = null,
        onToggleFolding: (Headline) -> Unit = {},
        onToggleFocus: (Headline) -> Unit = {},
        onCollapseAll: () -> Unit = {},
        onExpandAll: () -> Unit = {},
        onClockOut: (() -> Unit)? = null,
        clockTotals: Map<Int, Duration> = emptyMap(),
        onEdit: (() -> Unit)? = null,
        onSearch: (() -> Unit)? = null,
        onKeybarMove: (Int) -> Unit = {},
        onKeybarCycle: () -> Unit = {},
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
                onEdit = onEdit,
                onSearch = onSearch,
                initialStartLine = null,
                rows = rowsOf(document, folding),
                selection = selection,
                onKeybarMove = onKeybarMove,
                onKeybarCycle = onKeybarCycle,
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
    // Tab-folding of S-036 (TC-7, TC-8)
    // ------------------------------------------------------------------

    @Test
    fun tappingParent_foldsItsSubtree() {
        composeRule.setContent {
            var folding by remember { mutableStateOf(FoldingState()) }
            LoadedOutline(
                folding = folding,
                // FR-B2: the first visible row is selected on open.
                selection = document.roots[0].startLine,
                onToggleFolding = { headline -> folding = folding.toggle(headline) },
                onKeybarCycle = { folding = folding.toggle(document.roots[0]) },
            )
        }

        composeRule.onNodeWithTag("outline-body-$childLine", useUnmergedTree = true)
            .assertIsDisplayed()
        // S-036 FR-A3: the per-row chevron is gone; Tab folds the selected row.
        composeRule.onNodeWithTag("outline-keybar-tab").performClick()
        composeRule.onNodeWithTag("outline-body-$childLine", useUnmergedTree = true)
            .assertDoesNotExist()
        composeRule.onNodeWithTag("outline-body-0", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun keybarTab_foldsAndUnfoldsTheSelectedSubtree() {
        composeRule.setContent {
            var folding by remember { mutableStateOf(FoldingState()) }
            LoadedOutline(
                folding = folding,
                selection = document.roots[0].startLine,
                onToggleFolding = { headline -> folding = folding.toggle(headline) },
                onKeybarCycle = { folding = folding.toggle(document.roots[0]) },
            )
        }

        composeRule.onNodeWithTag("outline-body-$childLine", useUnmergedTree = true)
            .assertIsDisplayed()

        composeRule.onNodeWithTag("outline-keybar-tab").performClick()
        composeRule.onNodeWithTag("outline-body-$childLine", useUnmergedTree = true)
            .assertDoesNotExist()
        // FR-D1: the folded headline carries «…» at the end of its first line.
        composeRule.onNodeWithTag("outline-body-0", useUnmergedTree = true)
            .assertTextContains("…", substring = true)

        composeRule.onNodeWithTag("outline-keybar-tab").performClick()
        composeRule.onNodeWithTag("outline-body-$childLine", useUnmergedTree = true)
            .assertIsDisplayed()
        assertFalse("the unfolded headline has no «…»", bodyText(0).contains("…"))
    }

    @Test
    fun keybarDown_movesTheSelection() {
        // Two top-level rows: the first has no children, the second one has —
        // so «↓ then Tab» folds the SECOND row only when ↓ really moved.
        val lines = listOf(
            "* Первый",
            "* Второй",
            "** Ребёнок второго",
        )
        val doc = parseDocument(lines)
        composeRule.setContent {
            var folding by remember { mutableStateOf(FoldingState()) }
            var selection by remember { mutableStateOf<Int?>(doc.roots[0].startLine) }
            val rows = rowsOf(doc, folding)
            LoadedOutline(
                document = doc,
                rawText = lines.joinToString("\n"),
                folding = folding,
                selection = selection,
                onToggleFolding = { headline -> folding = folding.toggle(headline) },
                onKeybarMove = { delta ->
                    selection = OutlineSelection.move(rows, selection, delta)
                },
                // Tab of the panel acts on the selected row, as the VM does.
                onKeybarCycle = {
                    val selected = rows.firstOrNull { row -> row.headline.startLine == selection }
                    if (selected != null && selected.hasChildren) {
                        folding = folding.toggle(selected.headline)
                    }
                },
            )
        }

        // TC-7: ↓ moves the highlight to the second row → Tab folds that one.
        composeRule.onNodeWithTag("outline-keybar-down").performClick()
        composeRule.onNodeWithTag("outline-keybar-tab").performClick()

        composeRule.onNodeWithTag("outline-body-0", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("outline-body-1", useUnmergedTree = true)
            .assertTextContains("…", substring = true)
        composeRule.onNodeWithTag("outline-body-2", useUnmergedTree = true)
            .assertDoesNotExist()
    }

    @Test
    fun foldMenu_foldsTheSubtreeWithoutNarrowing() {
        var folded: Headline? = null
        var focused: Headline? = null
        composeRule.setContent {
            var folding by remember { mutableStateOf(FoldingState()) }
            LoadedOutline(
                folding = folding,
                selection = document.roots[0].startLine,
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

        // FR-A3: the 18 dp chevron column is gone; only the menu item remains.
        composeRule.onNodeWithTag("outline-fold-0").assertDoesNotExist()
        composeRule.onNodeWithTag("outline-keybar").assertIsDisplayed()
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
        // FR-E3: no rows — no key bar in the error state either.
        composeRule.onNodeWithTag("outline-keybar").assertDoesNotExist()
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

    private class FakeOutlineRepository(
        private val document: OrgDocument,
        private val rawText: String,
    ) : OutlineDocumentRepository {

        override suspend fun load(relativePath: String): OutlineLoadResult =
            OutlineLoadResult.Loaded(document, rawText)
    }
}
