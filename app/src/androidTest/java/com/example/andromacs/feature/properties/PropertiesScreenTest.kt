package com.example.andromacs.feature.properties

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
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Instrumented UI tests for the properties editor (T-051); not run without a device. */
@RunWith(AndroidJUnit4::class)
class PropertiesScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun rows_areShownAndEditable() {
        composeRule.setContent {
            AndromacsTheme {
                PropertiesScreen(
                    state = PropertiesUiState(
                        loading = false,
                        title = "Project Alpha",
                        rows = listOf(PropertyRow("ID", "x"), PropertyRow("Effort", "2h")),
                        originalRows = listOf(PropertyRow("ID", "x"), PropertyRow("Effort", "2h")),
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("properties-key-0").assertIsDisplayed()
        composeRule.onNodeWithTag("properties-value-1").assertIsDisplayed()
        composeRule.onNodeWithTag("properties-save").assertIsNotEnabled()
    }

    @Test
    fun dirtyForm_enablesSave() {
        composeRule.setContent {
            AndromacsTheme {
                PropertiesScreen(
                    state = PropertiesUiState(
                        loading = false,
                        title = "H",
                        rows = listOf(PropertyRow("ID", "changed")),
                        originalRows = listOf(PropertyRow("ID", "x")),
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("properties-save").assertIsEnabled()
    }

    @Test
    fun invalidKey_blocksSaveAndShowsError() {
        composeRule.setContent {
            AndromacsTheme {
                PropertiesScreen(
                    state = PropertiesUiState(
                        loading = false,
                        title = "H",
                        rows = listOf(PropertyRow("A B", "x")),
                        originalRows = listOf(PropertyRow("ID", "x")),
                        invalidRows = setOf(0),
                        failure = PropertiesFailure.INVALID_KEY,
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("properties-save").assertIsNotEnabled()
        composeRule.onNodeWithTag("properties-error").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.properties_error_invalid_key))
            .assertIsDisplayed()
    }

    @Test
    fun addButton_reportsClick() {
        var added = 0
        composeRule.setContent {
            AndromacsTheme {
                PropertiesScreen(
                    state = PropertiesUiState(
                        loading = false,
                        title = "H",
                        rows = listOf(PropertyRow("ID", "x")),
                        originalRows = listOf(PropertyRow("ID", "x")),
                    ),
                    onAdd = { added++ },
                )
            }
        }

        composeRule.onNodeWithTag("properties-add").performClick()
        composeRule.runOnIdle { assertEquals(1, added) }
    }
}
