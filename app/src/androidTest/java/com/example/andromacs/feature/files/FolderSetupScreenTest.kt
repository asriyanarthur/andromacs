package com.example.andromacs.feature.files

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.R
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented UI tests (emulator/device only) for the stateless folder setup
 * screen (T-011). The system SAF picker itself is not automated: vendor pickers
 * differ too much (risk noted in docs/tasks/T-011-saf-folder-picker.md).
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
    fun loadedState_showsPlaceholderInsteadOfPicker() {
        composeRule.setContent {
            AndromacsTheme {
                FolderSetupScreen(
                    state = FolderSetupState.Loaded("content://tree/primary%3AOrg"),
                    onChooseFolder = {},
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.folder_selected_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText("content://tree/primary%3AOrg")
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.folder_selected_choose_another))
            .assertIsDisplayed()
    }

    @Test
    fun loadedState_refreshButtonTriggersRescan() {
        var refreshed = false
        composeRule.setContent {
            AndromacsTheme {
                FolderSetupScreen(
                    state = FolderSetupState.Loaded("content://tree/primary%3AOrg"),
                    onChooseFolder = {},
                    onRefresh = { refreshed = true },
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.folder_selected_refresh))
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
                        folderUri = "content://tree/primary%3AOrg",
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
}
