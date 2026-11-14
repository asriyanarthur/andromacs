package com.example.andromacs.feature.outline

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.R
import com.example.andromacs.core.parser.FoldingState
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgParseConfig
import com.example.andromacs.core.parser.OutlineFocus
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
 * Not executed in the current no-SDK environment (no emulator/device).
 */
@RunWith(AndroidJUnit4::class)
class OutlineScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    // В instrumented-прогоне нативная библиотека есть в APK — документы
    // собирает Rust-ядро, единственный парсер после T-098 (ADR-0017).
    private val document by lazy { parseDocument(
        listOf(
            "* TODO Fix the door handle [#A] :home:chore:",
            "SCHEDULED: <2026-03-01 Sun>",
            "The handle keeps falling off.",
            "** DONE Measure the screw size :home:",
            "M4 x 30 mm.",
            "* Проект :работа:",
        ),
        "todo.org",
    ) }

    private fun parseDocument(lines: List<String>, path: String = ""): OrgDocument =
        RustOrgParserEngine.parseText(
            text = lines.joinToString("\n"),
            path = path,
            config = OrgParseConfig.DEFAULT,
        )

    @Test
    fun externalLinkDialog_offersCopy() {
        var copied: String? = null
        composeRule.setContent {
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "todo.org",
                    state = OutlineState.Loaded(document),
                    onBack = {},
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
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "todo.org",
                    state = OutlineState.Loaded(document),
                    onBack = {},
                    clockTotals = mapOf(document.roots[0].startLine to Duration.ofMinutes(90)),
                )
            }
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
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "todo.org",
                    state = OutlineState.Loaded(document),
                    onBack = {},
                    onClockOut = { stopped++ },
                )
            }
        }

        composeRule.onNodeWithText("⋮").performClick()
        composeRule.onNodeWithTag("outline-clock-out").performClick()
        composeRule.runOnIdle { assertTrue(stopped == 1) }
    }

    @Test
    fun loaded_showsTitleTodoPriorityTagsAndPlanning() {
        composeRule.setContent {
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "todo.org",
                    state = OutlineState.Loaded(document),
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("todo.org").assertIsDisplayed()
        composeRule.onNodeWithText("TODO").assertIsDisplayed()
        composeRule.onNodeWithText("Fix the door handle").assertIsDisplayed()
        composeRule.onNodeWithText("[#A]").assertIsDisplayed()
        composeRule.onAllNodesWithText(":home:")[0].assertIsDisplayed()
        composeRule.onNodeWithText(":chore:").assertIsDisplayed()
        composeRule.onNodeWithText("SCHEDULED: <2026-03-01 Sun>").assertIsDisplayed()
    }

    @Test
    fun loaded_showsTheBodyNextToTheHeading() {
        composeRule.setContent {
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "todo.org",
                    state = OutlineState.Loaded(document),
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("The handle keeps falling off.").assertIsDisplayed()
    }

    @Test
    fun aLongBody_canBeExpandedInPlace() {
        val longDocument = parseDocument(
            listOf(
                "* Task",
                "line one",
                "line two",
                "line three",
                "line four",
            ),
        )
        composeRule.setContent {
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "long.org",
                    state = OutlineState.Loaded(longDocument),
                    onBack = {},
                )
            }
        }

        // The body is shortened to a preview; the button opens it in full.
        composeRule.onNodeWithText("Показать целиком").performClick()
        // The whole body is a single Text node (its semantics text contains
        // newlines), so match it by tag and assert the tail of the note is
        // present once expanded — the text stays in place in the same row.
        // Same root-cause as the clock tag: the body Text sits inside the
        // row's combinedClickable subtree and is merged away in the merged
        // tree, so use the unmerged tree.
        composeRule.onNodeWithTag(
            "outline-body-${longDocument.roots[0].startLine}",
            useUnmergedTree = true,
        )
            .assertTextContains("line four", substring = true)
            .assertIsDisplayed()
    }

    @Test
    fun initialStartLine_scrollsToHeadline() {
        val longDocument = parseDocument((0 until 30).map { index -> "* Task $index" })
        composeRule.setContent {
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "long.org",
                    state = OutlineState.Loaded(longDocument),
                    onBack = {},
                    initialStartLine = 20,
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
                    state = OutlineState.Loaded(empty),
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.outline_empty_title))
            .assertIsDisplayed()
    }

    @Test
    fun tappingParent_foldsItsSubtree() {
        composeRule.setContent {
            var folding by remember { mutableStateOf(FoldingState()) }
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "todo.org",
                    state = OutlineState.Loaded(document),
                    onBack = {},
                    folding = folding,
                    onToggleFolding = { headline -> folding = folding.toggle(headline) },
                )
            }
        }

        composeRule.onNodeWithText("Measure the screw size").assertIsDisplayed()
        // После S-019 тап по строке сужает дерево; свёртка — только шеврон.
        composeRule.onNodeWithTag("outline-fold-0").performClick()
        composeRule.onNodeWithText("Measure the screw size").assertIsNotDisplayed()
    }

    @Test
    fun tappingRow_narrowsToThatHeadline() {
        var focused: Headline? = null
        composeRule.setContent {
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "todo.org",
                    state = OutlineState.Loaded(document),
                    onBack = {},
                    onToggleFocus = { headline -> focused = headline },
                )
            }
        }

        composeRule.onNodeWithTag("outline-row-0").performClick()
        composeRule.runOnIdle {
            assertEquals("Fix the door handle", focused?.title)
        }
    }

    @Test
    fun tappingChevron_foldsTheSubtreeWithoutNarrowing() {
        var folded: Headline? = null
        var focused: Headline? = null
        composeRule.setContent {
            var folding by remember { mutableStateOf(FoldingState()) }
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "todo.org",
                    state = OutlineState.Loaded(document),
                    onBack = {},
                    folding = folding,
                    onToggleFolding = { headline ->
                        folded = headline
                        folding = folding.toggle(headline)
                    },
                    onToggleFocus = { headline -> focused = headline },
                )
            }
        }

        composeRule.onNodeWithTag("outline-fold-0").performClick()
        composeRule.runOnIdle {
            assertEquals("Fix the door handle", folded?.title)
            // The chevron is its own control: the row must not narrow as well.
            assertNull(focused)
        }
        composeRule.onNodeWithText("Measure the screw size").assertIsNotDisplayed()
    }

    @Test
    fun collapseAllMenu_hidesAllSubtrees() {
        composeRule.setContent {
            var folding by remember { mutableStateOf(FoldingState()) }
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "todo.org",
                    state = OutlineState.Loaded(document),
                    onBack = {},
                    folding = folding,
                    onToggleFolding = { headline -> folding = folding.toggle(headline) },
                    onCollapseAll = { folding = folding.collapseAll(document) },
                    onExpandAll = { folding = folding.expandAll() },
                )
            }
        }

        composeRule.onNodeWithText("⋮").performClick()
        composeRule.onNodeWithText(context.getString(R.string.outline_collapse_all))
            .performClick()
        composeRule.onNodeWithText("Measure the screw size").assertIsNotDisplayed()
    }

    @Test
    fun editAction_callsCallback() {
        var edited = false
        composeRule.setContent {
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "todo.org",
                    state = OutlineState.Loaded(document),
                    onBack = {},
                    onEdit = { edited = true },
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.outline_edit)).performClick()
        composeRule.runOnIdle { assertTrue(edited) }
    }

    @Test
    fun searchAction_isInTheHeaderAndCallsBack() {
        var searched = false
        composeRule.setContent {
            AndromacsTheme {
                OutlineScreen(
                    relativePath = "todo.org",
                    state = OutlineState.Loaded(document),
                    onBack = {},
                    onSearch = { searched = true },
                )
            }
        }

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
                    repository = FakeOutlineRepository(document),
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
    ) : OutlineDocumentRepository {

        override suspend fun load(relativePath: String): OutlineLoadResult =
            OutlineLoadResult.Loaded(document)
    }
}
