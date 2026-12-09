package com.example.andromacs.feature.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.app.AppVersion
import com.example.andromacs.core.emacs.EngineAvailability
import com.example.andromacs.core.settings.FontSize
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Instrumented UI tests for the engine settings screen (T-047); not run without a device. */
@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun engineSection_showsStatusAndRestartOnly() {
        // S-063 FR-4 / TC-7 (T-349): the off-switch, the command field, «Сохранить»
        // and «Остановить» are gone; only the status and «Перезапустить» remain.
        composeRule.setContent {
            AndromacsTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        loading = false,
                        availability = EngineAvailability.AVAILABLE,
                        engineVersion = "31.1",
                        protocolVersion = "1",
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("emacs-status-detail").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("emacs-retry").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("31.1", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("emacs-enabled").assertDoesNotExist()
        composeRule.onNodeWithTag("emacs-command").assertDoesNotExist()
        composeRule.onNodeWithTag("emacs-save").assertDoesNotExist()
        composeRule.onNodeWithTag("emacs-shutdown").assertDoesNotExist()
    }

    @Test
    fun unavailableEngine_showsTheExplanationAndRestart() {
        composeRule.setContent {
            AndromacsTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        loading = false,
                        availability = EngineAvailability.UNAVAILABLE,
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("emacs-status-detail").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("emacs-retry").performScrollTo().assertIsEnabled()
    }

    @Test
    fun retryButton_reportsClicks() {
        var retries = 0
        composeRule.setContent {
            AndromacsTheme {
                SettingsScreen(
                    state = SettingsUiState(loading = false),
                    onRetry = { retries++ },
                )
            }
        }

        composeRule.onNodeWithTag("emacs-retry").performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals(1, retries) }
    }

    @Test
    fun appVersion_isShown() {
        composeRule.setContent {
            AndromacsTheme {
                SettingsScreen(
                    state = SettingsUiState(loading = false),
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

    // S-043 FR-1 (T-251): the appearance section and the live font scale.

    @Test
    fun fontSizeSection_showsAllFourOptions() {
        composeRule.setContent {
            AndromacsTheme {
                SettingsScreen(state = SettingsUiState(loading = false))
            }
        }

        // The section is at the top of the scrolling column.
        FontSize.entries.forEach { size ->
            composeRule.onNodeWithTag("settings-font-size-${size.storageName}")
                .assertIsDisplayed()
        }
    }

    @Test
    fun fontSizeOption_reportsSelection() {
        var selected: FontSize? = null
        composeRule.setContent {
            AndromacsTheme {
                SettingsScreen(
                    state = SettingsUiState(loading = false),
                    onFontSizeChange = { selected = it },
                )
            }
        }

        composeRule.onNodeWithTag("settings-font-size-l").performClick()
        composeRule.runOnIdle { assertEquals(FontSize.L, selected) }

        composeRule.onNodeWithTag("settings-font-size-xs").performClick()
        composeRule.runOnIdle { assertEquals(FontSize.XS, selected) }
    }

    @Test
    fun storedFontSize_marksTheMatchingOptionSelected() {
        composeRule.setContent {
            AndromacsTheme {
                SettingsScreen(
                    state = SettingsUiState(loading = false, fontSize = FontSize.S),
                )
            }
        }

        composeRule.onNodeWithTag("settings-font-size-s").assertIsSelected()
        composeRule.onNodeWithTag("settings-font-size-m").assertIsNotSelected()
    }

    @Test
    fun tagsExclude_sectionShowsTheCurrentListAndSaves() {
        var draft by mutableStateOf("")
        var saved = 0
        composeRule.setContent {
            AndromacsTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        loading = false,
                        tagsExcludeDraft = draft,
                        currentTagsExclude = "ARCHIVE",
                    ),
                    onTagsExcludeChange = { draft = it },
                    onSaveTagsExclude = { saved++ },
                )
            }
        }

        // S-054 FR-3 (T-300): the section is below the TODO keywords; the
        // «Сейчас: …» hint names the current effective list.
        composeRule.onNodeWithTag(TAGS_EXCLUDE_INPUT_TAG).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(TAGS_EXCLUDE_SAVE_TAG).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(TAGS_EXCLUDE_RESET_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("Сейчас: ARCHIVE (умолчание)").assertIsDisplayed()

        composeRule.onNodeWithTag(TAGS_EXCLUDE_INPUT_TAG)
            .performTextInput("ARCHIVE project")
        composeRule.onNodeWithTag(TAGS_EXCLUDE_SAVE_TAG).performClick()

        composeRule.runOnIdle {
            assertEquals("ARCHIVE project", draft)
            assertEquals(1, saved)
        }
    }

    @Test
    fun tagsExclude_invalidDraftShowsTheReasonAndDisablesSave() {
        composeRule.setContent {
            AndromacsTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        loading = false,
                        tagsExcludeDraft = "bad:tag",
                        tagsExcludeError =
                            com.example.andromacs.core.parser.TagsExclusionError.INVALID_CHAR,
                    ),
                )
            }
        }

        composeRule.onNodeWithTag(TAGS_EXCLUDE_INPUT_TAG).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(TAGS_EXCLUDE_SAVE_TAG).assertIsNotEnabled()
    }

    @Test
    fun themeFontSize_rescalesRenderedTextLive() {
        var size by mutableStateOf(FontSize.XS)
        composeRule.setContent {
            AndromacsTheme(fontSize = size) {
                Text(
                    text = "Agenda 0123",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.testTag("font-probe"),
                )
            }
        }

        val xsBounds = composeRule.onNodeWithTag("font-probe").getBoundsInRoot()
        val xsHeight = xsBounds.bottom - xsBounds.top
        // A settings change applies without recreating the screen (AC-1).
        composeRule.runOnIdle { size = FontSize.L }
        val lBounds = composeRule.onNodeWithTag("font-probe").getBoundsInRoot()
        val lHeight = lBounds.bottom - lBounds.top
        assertTrue("L text ($lHeight) must be taller than XS ($xsHeight)", lHeight > xsHeight)
    }
}
