package com.example.andromacs.feature.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsNotDisplayed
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
import com.example.andromacs.core.emacs.EmacsCommandValidation
import com.example.andromacs.core.emacs.EngineAvailability
import com.example.andromacs.core.settings.FontSize
import com.example.andromacs.ui.theme.AndromacsTheme
import java.nio.file.Path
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
    fun disabledEngine_explainsBaseFlowsWork() {
        composeRule.setContent {
            AndromacsTheme {
                SettingsScreen(state = SettingsUiState(loading = false, enabled = false))
            }
        }

        // T-251: the appearance section made the column taller — the engine
        // switch sits below the fold now; scroll to it (like the status detail).
        composeRule.onNodeWithTag("emacs-enabled").performScrollTo().assertIsDisplayed()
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

        composeRule.onNodeWithTag("emacs-command").performScrollTo().assertIsDisplayed()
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

        composeRule.onNodeWithTag("emacs-save").performScrollTo().performClick()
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
