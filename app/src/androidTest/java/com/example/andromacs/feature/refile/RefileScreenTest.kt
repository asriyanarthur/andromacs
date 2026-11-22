package com.example.andromacs.feature.refile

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
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Instrumented UI tests for the refile picker (T-050); not run without a device. */
@RunWith(AndroidJUnit4::class)
class RefileScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun fileList_isShownFirst() {
        var selected: String? = null
        composeRule.setContent {
            AndromacsTheme {
                RefileScreen(
                    state = RefileUiState(
                        loadingFiles = false,
                        files = listOf("notes/a.org", "notes/b.org"),
                    ),
                    sourcePath = "notes/source.org",
                    onFileSelected = { selected = it },
                )
            }
        }

        composeRule.onNodeWithTag("refile-file-notes/b.org").performClick()
        composeRule.runOnIdle { assertEquals("notes/b.org", selected) }
        composeRule.onNodeWithText(context.getString(R.string.refile_choose_file))
            .assertIsDisplayed()
    }

    @Test
    fun confirm_isDisabledWithoutTarget() {
        composeRule.setContent {
            AndromacsTheme {
                RefileScreen(
                    state = RefileUiState(
                        loadingFiles = false,
                        files = listOf("notes/b.org"),
                        selectedFile = "notes/b.org",
                        document = document(),
                    ),
                    sourcePath = "notes/source.org",
                )
            }
        }

        composeRule.onNodeWithTag("refile-confirm").assertIsNotEnabled()
    }

    @Test
    fun selectingHeadline_enablesConfirm() {
        composeRule.setContent {
            AndromacsTheme {
                RefileScreen(
                    state = RefileUiState(
                        loadingFiles = false,
                        selectedFile = "notes/b.org",
                        document = document(),
                        selectedTargetStartLine = 1,
                        selectedTargetLevel = 1,
                    ),
                    sourcePath = "notes/source.org",
                )
            }
        }

        composeRule.onNodeWithTag("refile-confirm").assertIsEnabled()
        composeRule.onNodeWithTag("refile-target-1").assertIsDisplayed()
    }

    @Test
    fun failure_isExplained() {
        composeRule.setContent {
            AndromacsTheme {
                RefileScreen(
                    state = RefileUiState(
                        loadingFiles = false,
                        selectedFile = "notes/b.org",
                        document = document(),
                        failure = RefileFailure.CONFLICT,
                    ),
                    sourcePath = "notes/source.org",
                )
            }
        }

        composeRule.onNodeWithTag("refile-error").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.refile_error_conflict))
            .assertIsDisplayed()
    }

    @Test
    fun emacsChip_isDisabledWithExplanationWhenEngineOff() {
        composeRule.setContent {
            AndromacsTheme {
                RefileScreen(
                    state = RefileUiState(loadingFiles = false, files = listOf("notes/b.org")),
                    sourcePath = "notes/source.org",
                    emacsModeAvailable = false,
                )
            }
        }

        composeRule.onNodeWithTag("refile-mode-emacs").assertIsNotEnabled()
        composeRule.onNodeWithTag("refile-emacs-required").assertIsDisplayed()
        // The native path stays usable.
        composeRule.onNodeWithTag("refile-mode-native").assertIsEnabled()
    }

    private fun document(): OrgDocument = OrgDocument(
        path = "notes/b.org",
        lines = 3,
        roots = listOf(
            Headline(level = 1, title = "Target", startLine = 1, endLine = 3),
        ),
    )
}
