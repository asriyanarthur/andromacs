package com.example.andromacs.feature.capture

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.R
import com.example.andromacs.core.editor.CaptureTemplate
import com.example.andromacs.core.editor.CaptureTemplateValidation
import com.example.andromacs.core.editor.CaptureTemplates
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Instrumented UI tests for the capture template manager (T-054). */
@RunWith(AndroidJUnit4::class)
class CaptureTemplatesScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private val custom = CaptureTemplate(
        id = "idea",
        name = "Idea",
        targetFile = "ideas.org",
        headline = "Idea %T",
    )

    @Test
    fun list_showsBuiltInAndCustomTemplates() {
        composeRule.setContent {
            AndromacsTheme {
                CaptureTemplatesScreen(
                    state = CaptureTemplatesUiState(
                        loading = false,
                        templates = listOf(CaptureTemplates.default(), custom),
                    ),
                )
            }
        }

        composeRule.onNodeWithText("Inbox").assertIsDisplayed()
        composeRule.onNodeWithText("Idea").assertIsDisplayed()
        composeRule.onNodeWithTag("ct-edit-idea").assertIsDisplayed()
        composeRule.onNodeWithTag("ct-add").assertIsDisplayed()
    }

    @Test
    fun createButton_isReported() {
        var created = 0
        composeRule.setContent {
            AndromacsTheme {
                CaptureTemplatesScreen(
                    state = CaptureTemplatesUiState(
                        loading = false,
                        templates = listOf(CaptureTemplates.default()),
                    ),
                    onCreate = { created++ },
                )
            }
        }

        composeRule.onNodeWithTag("ct-add").performClick()
        composeRule.runOnIdle { assertEquals(1, created) }
    }

    @Test
    fun form_showsValidationError() {
        composeRule.setContent {
            AndromacsTheme {
                CaptureTemplatesScreen(
                    state = CaptureTemplatesUiState(
                        loading = false,
                        templates = listOf(CaptureTemplates.default(), custom),
                        editing = custom.copy(targetFile = "../escape.org"),
                        isNew = false,
                        validation = CaptureTemplateValidation.Invalid(
                            CaptureTemplateValidation.Reason.UNSAFE_TARGET,
                        ),
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("ct-target").assertIsDisplayed()
        composeRule.onNodeWithTag("ct-error").assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.capture_templates_error_target),
        ).assertIsDisplayed()
    }
}
