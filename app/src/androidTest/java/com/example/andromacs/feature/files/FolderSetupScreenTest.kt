package com.example.andromacs.feature.files

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.R
import com.example.andromacs.core.emacs.EngineAvailability
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.FolderAccessProblem
import com.example.andromacs.core.io.OrgFileSummary
import com.example.andromacs.core.io.ScanProgress
import com.example.andromacs.core.io.mirror.MirrorExternalChange
import com.example.andromacs.core.mirror.MirrorStatus
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented UI tests (emulator/device only) for the folder setup and file
 * list screen (T-011…T-014). The system SAF picker itself is not automated:
 * vendor pickers differ too much (risk noted in T-011/T-014).
 *
 * Not executed in the current CI environment because no Android SDK/emulator
 * is available.
 */
@RunWith(AndroidJUnit4::class)
class FolderSetupScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun folderPicker_showsTitleExplanationAndButton() {
        composeRule.setContent {
            AndromacsTheme {
                FolderSetupScreen(state = FolderSetupState.NoFolder(), onChooseFolder = {})
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.folder_picker_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.folder_picker_explanation))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.folder_picker_choose))
            .assertIsDisplayed()
    }

    @Test
    fun folderPicker_buttonTriggersCallback() {
        var clicked = false
        composeRule.setContent {
            AndromacsTheme {
                FolderSetupScreen(
                    state = FolderSetupState.NoFolder(),
                    onChooseFolder = { clicked = true },
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.folder_picker_choose))
            .performClick()

        assertTrue(clicked)
    }

    @Test
    fun accessFailure_isExplained() {
        composeRule.setContent {
            AndromacsTheme {
                FolderSetupScreen(
                    state = FolderSetupState.NoFolder(accessFailed = true),
                    onChooseFolder = {},
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.folder_access_failed))
            .assertIsDisplayed()
    }

    @Test
    fun filesList_searchButtonTriggersCallback() {
        var searched = false
        composeRule.setContent {
            AndromacsTheme {
                FolderSetupScreen(
                    state = FolderSetupState.Loaded(
                        folderUri = FOLDER_URI,
                        files = SAMPLE_FILES,
                        lastScanAtEpochMillis = null,
                    ),
                    onChooseFolder = {},
                    onSearch = { searched = true },
                )
            }
        }

        composeRule.onNodeWithTag("files-search").performClick()
        composeRule.runOnIdle { assertTrue(searched) }
    }

    @Test
    fun filesList_agendaButtonTriggersCallback() {
        var opened = false
        composeRule.setContent {
            AndromacsTheme {
                FolderSetupScreen(
                    state = FolderSetupState.Loaded(
                        folderUri = FOLDER_URI,
                        files = SAMPLE_FILES,
                        lastScanAtEpochMillis = null,
                    ),
                    onChooseFolder = {},
                    onAgenda = { opened = true },
                )
            }
        }

        composeRule.onNodeWithTag("files-agenda").performClick()
        composeRule.runOnIdle { assertTrue(opened) }
    }

    @Test
    fun filesList_showsEmacsUnavailableStatus() {
        composeRule.setContent {
            AndromacsTheme {
                FolderSetupScreen(
                    state = FolderSetupState.Loaded(
                        folderUri = FOLDER_URI,
                        files = SAMPLE_FILES,
                        lastScanAtEpochMillis = null,
                    ),
                    onChooseFolder = {},
                    emacsAvailability = EngineAvailability.UNAVAILABLE,
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.emacs_status_unavailable))
            .assertIsDisplayed()
    }

    @Test
    fun loadingState_showsScanProgress() {
        composeRule.setContent {
            AndromacsTheme {
                FolderSetupScreen(
                    state = FolderSetupState.Loading(
                        progress = ScanProgress(directoriesVisited = 3, filesFound = 7),
                    ),
                    onChooseFolder = {},
                )
            }
        }

        composeRule.onNodeWithText(
            context.getString(R.string.folder_scanning_progress, 3, 7),
        ).assertIsDisplayed()
    }

    @Test
    fun filesList_showsFilesAndCount() {
        composeRule.setContent {
            AndromacsTheme {
                FolderSetupScreen(
                    state = FolderSetupState.Loaded(
                        folderUri = FOLDER_URI,
                        files = SAMPLE_FILES,
                        lastScanAtEpochMillis = 1_700_000_000_000L,
                    ),
                    onChooseFolder = {},
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.files_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.files_count, 2))
            .assertIsDisplayed()
        composeRule.onNodeWithText("inbox.org").assertIsDisplayed()
        composeRule.onNodeWithText("projects/todo.org").assertIsDisplayed()
    }

    @Test
    fun filesList_clickInvokesCallback() {
        var clicked: OrgFileSummary? = null
        composeRule.setContent {
            AndromacsTheme {
                FolderSetupScreen(
                    state = FolderSetupState.Loaded(folderUri = FOLDER_URI, files = SAMPLE_FILES),
                    onChooseFolder = {},
                    onFileClick = { clicked = it },
                )
            }
        }

        composeRule.onNodeWithTag("file:projects/todo.org").performClick()

        assertEquals("projects/todo.org", clicked?.relativePath)
    }

    @Test
    fun emptyFolder_showsEmptyState() {
        composeRule.setContent {
            AndromacsTheme {
                FolderSetupScreen(
                    state = FolderSetupState.Loaded(folderUri = FOLDER_URI, files = emptyList()),
                    onChooseFolder = {},
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.files_empty_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.files_empty_explanation))
            .assertIsDisplayed()
    }

    @Test
    fun refreshButton_triggersRescan() {
        var refreshed = false
        composeRule.setContent {
            AndromacsTheme {
                FolderSetupScreen(
                    state = FolderSetupState.Loaded(folderUri = FOLDER_URI, files = SAMPLE_FILES),
                    onChooseFolder = {},
                    onRefresh = { refreshed = true },
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.files_refresh))
            .performClick()

        assertTrue(refreshed)
    }

    @Test
    fun errorState_isExplainedWithRetry() {
        var refreshed = false
        composeRule.setContent {
            AndromacsTheme {
                FolderSetupScreen(
                    state = FolderSetupState.Error(
                        folderUri = FOLDER_URI,
                        message = "root unreadable",
                    ),
                    onChooseFolder = {},
                    onRefresh = { refreshed = true },
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.folder_scan_error_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText("root unreadable").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.folder_scan_retry))
            .performClick()

        assertTrue(refreshed)
    }

    @Test
    fun unavailableState_showsExplanationAndRetry() {
        var refreshed = false
        composeRule.setContent {
            AndromacsTheme {
                FolderSetupScreen(
                    state = FolderSetupState.FolderUnavailable(
                        folderUri = FOLDER_URI,
                        problem = FolderAccessProblem.PERMISSION_DENIED,
                    ),
                    onChooseFolder = {},
                    onRefresh = { refreshed = true },
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.folder_unavailable_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.folder_unavailable_permission_denied),
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.folder_unavailable_retry))
            .performClick()

        assertTrue(refreshed)
    }

    @Test
    fun mirrorStatus_showsExternalChangeDetails() {
        val previous = FileFingerprint.of("old".toByteArray(), lastModifiedEpochMillis = 100L)
        val current = FileFingerprint.of("new".toByteArray(), lastModifiedEpochMillis = 200L)
        val external = MirrorExternalChange("inbox.org", previous, current)
        composeRule.setContent {
            AndromacsTheme {
                FolderSetupScreen(
                    state = FolderSetupState.Loaded(FOLDER_URI, files = SAMPLE_FILES),
                    onChooseFolder = {},
                    mirrorStatus = MirrorStatus(
                        copiedFiles = 2,
                        unchangedFiles = 3,
                        externalChanges = listOf(external),
                    ),
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.mirror_status_counts, 2, 3))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.mirror_status_external_show, 1))
            .performClick()
        // "inbox.org" appears twice: in the file list (inside the row tagged
        // "file:inbox.org") and in the external-change details. Scope to the
        // external-change node — the one without the file-row tag.
        composeRule.onNode(
            hasText("inbox.org") and hasTestTag("file:inbox.org").not(),
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.mirror_status_external_hide, 1),
        ).assertIsDisplayed()
    }

    private companion object {
        const val FOLDER_URI = "content://tree/primary%3AOrg"

        val SAMPLE_FILES = listOf(
            OrgFileSummary(
                relativePath = "inbox.org",
                displayName = "inbox.org",
                sizeBytes = 2_048L,
                lastModifiedEpochMillis = 1_700_000_000_000L,
            ),
            OrgFileSummary(
                relativePath = "projects/todo.org",
                displayName = "todo.org",
                sizeBytes = 42_000L,
                lastModifiedEpochMillis = 1_699_000_000_000L,
            ),
        )
    }
}
