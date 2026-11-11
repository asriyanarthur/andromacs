package com.example.andromacs.feature.editor

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.R
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.EditorWindow
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.ConflictResolution
import com.example.andromacs.core.io.save.SaveConflict
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertEquals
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
                    onBackRequested = {},
                )
            }
        }

        composeRule.onNodeWithText("todo.org").assertIsDisplayed()
        composeRule.onNodeWithTag("editor-text").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.editor_save))
            .assertIsNotEnabled()
    }

    @Test
    fun dirty_showsUnsavedMarker() {
        val dirty = buffer.withEditableText("* TODO Task\nChanged\n")
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(dirty),
                    onBackRequested = {},
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.editor_unsaved_marker))
            .assertIsDisplayed()
    }

    @Test
    fun dirty_enablesSaveButton() {
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer.withEditableText("changed\n")),
                    onBackRequested = {},
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.editor_save)).assertIsEnabled()
    }

    @Test
    fun saveError_showsBanner() {
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer.withEditableText("changed\n")),
                    saveState = EditorSaveState.Error(SaveErrorCode.PROVIDER_ERROR),
                    onBackRequested = {},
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
                    onBackRequested = {},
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
                    onBackRequested = {},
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
                    onBackRequested = {},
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
    fun narrowed_showsBannerAndShowAllAction() {
        var shownAll = false
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                    onBackRequested = {},
                    narrowing = EditorNarrowingState(
                        window = EditorWindow(startLine = 0, endExclusive = 1),
                        title = "Task",
                    ),
                    onShowWholeFile = { shownAll = true },
                )
            }
        }

        composeRule.onNodeWithTag("editor-narrow-banner").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.editor_narrow_banner, "Task"))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("editor-narrow-show-all").performClick()
        composeRule.runOnIdle { assertTrue(shownAll) }
    }

    @Test
    fun notNarrowed_hasNoBanner() {
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "todo.org",
                    state = EditorState.Loaded(buffer),
                    onBackRequested = {},
                )
            }
        }

        composeRule.onNodeWithTag("editor-narrow-banner").assertDoesNotExist()
    }

    @Test
    fun error_showsRetryAction() {        var retried = false
        composeRule.setContent {
            AndromacsTheme {
                EditorScreen(
                    relativePath = "missing.org",
                    state = EditorState.Error(EditorErrorReason.NOT_IN_MIRROR),
                    onBackRequested = {},
                    onRetry = { retried = true },
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.editor_error_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.editor_retry)).performClick()
        composeRule.runOnIdle { assertTrue(retried) }
    }
}
