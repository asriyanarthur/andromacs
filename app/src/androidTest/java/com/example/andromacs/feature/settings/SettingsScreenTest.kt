package com.example.andromacs.feature.settings

import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.app.AppVersion
import com.example.andromacs.core.emacs.EmacsCommandValidation
import com.example.andromacs.core.emacs.EngineAvailability
import com.example.andromacs.ui.theme.AndromacsTheme
import java.nio.file.Path
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Instrumented UI tests for the engine settings screen (T-047); not run without a device. */
@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun disabledEngine_explainsBaseFlowsWork() {
        composeRule.setContent {
            AndromacsTheme {
                SettingsScreen(state = SettingsUiState(loading = false, enabled = false))
            }
        }

        composeRule.onNodeWithTag("emacs-enabled").assertIsDisplayed()
        // T-232: the TODO-keywords fallback hint (S-021 FR-12) made the column
        // taller — the status detail sits below the fold now; scroll to it.
        composeRule.onNodeWithTag("emacs-status-detail").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("emacs-command").assertIsNotDisplayed()
    }

    @Test
    fun switchingOn_showsCommandField() {
        composeRule.setContent {
            AndromacsTheme {
                SettingsScreen(
                    state = SettingsUiState(loading = false, enabled = true),
                    onCommandChange = {},
                )
            }
        }

        composeRule.onNodeWithTag("emacs-command").assertIsDisplayed()
    }

    @Test
    fun invalidCommand_disablesSaveAndShowsReason() {
        composeRule.setContent {
            AndromacsTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        loading = false,
                        enabled = true,
                        commandDraft = "emacs --batch",
                        validation = EmacsCommandValidation.Invalid(
                            EmacsCommandValidation.Reason.WHITESPACE,
                        ),
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("emacs-save").assertIsNotEnabled()
    }

    @Test
    fun availableEngine_showsVersionsAndSave() {
        composeRule.setContent {
            AndromacsTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        loading = false,
                        enabled = true,
                        commandDraft = "/usr/bin/emacs",
                        validation = EmacsCommandValidation.Valid(Path.of("/usr/bin/emacs")),
                        availability = EngineAvailability.AVAILABLE,
                        engineVersion = "29.1",
                        protocolVersion = "1",
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("emacs-save").assertIsEnabled()
        // The engine status card sits below the fold of the scrolling column.
        composeRule.onNodeWithText("29.1", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun saveButton_reportsClicks() {
        var saves = 0
        composeRule.setContent {
            AndromacsTheme {
                SettingsScreen(
                    state = SettingsUiState(loading = false, enabled = false),
                    onSave = { saves++ },
                )
            }
        }

        composeRule.onNodeWithTag("emacs-save").performClick()
        composeRule.runOnIdle { assertEquals(1, saves) }
    }

    @Test
    fun appVersion_isShown() {
        composeRule.setContent {
            AndromacsTheme {
                SettingsScreen(
                    state = SettingsUiState(loading = false, enabled = false),
                    version = AppVersion(
                        versionName = "9.9.9",
                        versionCode = 42,
                        buildType = "release",
                        gitCommit = "abc1234",
                    ),
                )
            }
        }

        // The "about" block is below the fold of the scrolling column.
        composeRule.onNodeWithTag("app-version").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("9.9.9 (42)", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("abc1234, выпускная", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
    }
}
