package com.example.andromacs.feature.projectreplace

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.core.io.ContentSearchHit
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented tests of the project-replace UI (S-044 FR-R2, T-257): the
 * confirmation panel (tags/buttons/busy), the dry-run preview (hits + honest
 * truncated) and the done summary. The dialogs are separate windows — the
 * compose rule sees the tags normally (Maestro uses text, testing-flaky п.18).
 */
@RunWith(AndroidJUnit4::class)
class ProjectReplaceUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun traversalState(
        busy: Boolean = false,
        replacedTotal: Int = 0,
    ) = ProjectReplaceState(
        phase = ProjectReplacePhase.TRAVERSING,
        pattern = "x",
        replacement = "y",
        plan = ProjectReplacePlan(
            files = listOf(
                ProjectReplaceFilePlan("a.org", 2, 0),
                ProjectReplaceFilePlan("b.org", 1, 3),
            ),
            hits = listOf(
                ContentSearchHit("a.org", 0, "x x", emptyList()),
                ContentSearchHit("b.org", 3, "x", emptyList()),
            ),
            truncated = false,
            filesScanned = 2,
            skippedFiles = 0,
        ),
        fileIndex = 0,
        currentPath = "a.org",
        currentLine = 0,
        replacedTotal = replacedTotal,
        busy = busy,
    )

    @Test
    fun confirmPanel_showsProgressAndDispatchesTheFourActions() {
        var confirm = 0
        var skip = 0
        var allFile = 0
        var stop = 0
        composeRule.setContent {
            AndromacsTheme {
                ProjectReplaceConfirmPanel(
                    state = traversalState(replacedTotal = 1),
                    onConfirm = { confirm++ },
                    onSkip = { skip++ },
                    onAllFile = { allFile++ },
                    onStop = { stop++ },
                )
            }
        }
        composeRule.onNodeWithTag("project-replace-bar").assertIsDisplayed()
        composeRule.onNodeWithTag("project-replace-info").assertIsDisplayed()
        composeRule.onNodeWithTag("project-replace-confirm").performClick()
        composeRule.onNodeWithTag("project-replace-skip").performClick()
        composeRule.onNodeWithTag("project-replace-all-file").performClick()
        composeRule.onNodeWithTag("project-replace-stop").performClick()
        assertEquals(1, confirm)
        assertEquals(1, skip)
        assertEquals(1, allFile)
        assertEquals(1, stop)
    }

    @Test
    fun confirmPanel_busyDisablesEverythingExceptStop() {
        composeRule.setContent {
            AndromacsTheme {
                ProjectReplaceConfirmPanel(
                    state = traversalState(busy = true),
                    onConfirm = {},
                    onSkip = {},
                    onAllFile = {},
                    onStop = {},
                )
            }
        }
        composeRule.onNodeWithTag("project-replace-confirm").assertIsNotEnabled()
        composeRule.onNodeWithTag("project-replace-skip").assertIsNotEnabled()
        composeRule.onNodeWithTag("project-replace-all-file").assertIsNotEnabled()
        // «Стоп» доступен всегда — он сохраняет применённое (FR-R2.4).
        composeRule.onNodeWithTag("project-replace-stop").assertIsEnabled()
    }

    @Test
    fun previewDialog_listsHitsAndTheHonestTruncatedMark() {
        val plan = ProjectReplacePlan(
            files = listOf(ProjectReplaceFilePlan("a.org", 200, 0)),
            hits = List(200) { index ->
                ContentSearchHit("a.org", index, "match $index", emptyList())
            },
            truncated = true,
            filesScanned = 500,
            skippedFiles = 0,
        )
        var started = 0
        composeRule.setContent {
            AndromacsTheme {
                ProjectReplacePreviewDialog(
                    plan = plan,
                    onStart = { started++ },
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithTag("project-replace-preview-summary").assertIsDisplayed()
        composeRule.onNodeWithTag("project-replace-truncated").assertIsDisplayed()
        composeRule.onNodeWithTag("project-replace-preview").assertIsDisplayed()
        composeRule.onNodeWithText("a.org:1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("project-replace-start").performClick()
        assertEquals(1, started)
    }

    @Test
    fun doneDialog_showsTheCountAndTheSkippedNotes() {
        val state = traversalState(replacedTotal = 3).copy(
            phase = ProjectReplacePhase.DONE,
            currentPath = null,
            skippedFiles = listOf(ProjectReplaceSkip("b.org", "conflict")),
        )
        composeRule.setContent {
            AndromacsTheme {
                ProjectReplaceDoneDialog(state = state, onDismiss = {})
            }
        }
        composeRule.onNodeWithTag("project-replace-done").assertIsDisplayed()
        composeRule.onNodeWithTag("project-replace-done-summary").assertIsDisplayed()
        composeRule.onNodeWithTag("project-replace-done-skipped").assertIsDisplayed()
        composeRule.onNodeWithText("b.org: изменён снаружи — матч пропущен", useUnmergedTree = true)
            .assertIsDisplayed()
    }
}
