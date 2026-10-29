package com.example.andromacs.feature.capture

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.R
import com.example.andromacs.core.editor.CaptureTemplate
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Instrumented UI tests for capture-lite (T-032); not run without a device. */
@RunWith(AndroidJUnit4::class)
class CaptureScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun templatesAreShownAndSelectable() {
        var selected: String? = null
        composeRule.setContent {
            AndromacsTheme {
                CaptureScreen(
                    state = CaptureUiState(
                        templates = listOf(
                            CaptureTemplate(
                                id = "inbox",
                                name = "Inbox",
                                targetFile = "inbox.org",
                                headline = "%t",
                            ),
                            CaptureTemplate(
                                id = "idea",
                                name = "Idea",
                                targetFile = "ideas.org",
                                headline = "Idea %T",
                            ),
                        ),
                        selectedTemplateId = "inbox",
                    ),
                    onTemplateSelected = { selected = it },
                )
            }
        }

        composeRule.onNodeWithTag("capture-template-idea").performClick()
        composeRule.runOnIdle { assertEquals("idea", selected) }
    }

    @Test
    fun emptyInput_disablesSave() {
        composeRule.setContent {
            AndromacsTheme {
                CaptureScreen(state = CaptureUiState())
            }
        }

        composeRule.onNodeWithTag("capture-text").assertIsDisplayed()
        composeRule.onNodeWithTag("capture-save").assertIsNotEnabled()
    }

    @Test
    fun typedNote_canBeSaved() {
        var saved = 0
        composeRule.setContent {
            AndromacsTheme {
                CaptureScreen(
                    state = CaptureUiState(text = "buy milk"),
                    onSave = { saved++ },
                )
            }
        }

        composeRule.onNodeWithTag("capture-save").performClick()
        composeRule.runOnIdle { assertEquals(1, saved) }
    }

    @Test
    fun errorState_showsActionableMessage() {
        composeRule.setContent {
            AndromacsTheme {
                CaptureScreen(
                    state = CaptureUiState(
                        text = "note",
                        errorCode = SaveErrorCode.PERMISSION_DENIED,
                        errorMessage = "denied",
                    ),
                )
            }
        }

        composeRule.onNodeWithText(
            context.getString(R.string.capture_error_permission),
            substring = true,
        ).assertIsDisplayed()
    }
}
