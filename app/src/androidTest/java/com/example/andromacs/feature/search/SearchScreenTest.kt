package com.example.andromacs.feature.search

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.R
import com.example.andromacs.core.index.IndexStatus
import com.example.andromacs.core.parser.SearchMatchKind
import com.example.andromacs.core.parser.SearchResult
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Instrumented UI tests for the search screen (T-036); not run without a device. */
@RunWith(AndroidJUnit4::class)
class SearchScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun emptyQuery_showsPrompt() {
        composeRule.setContent {
            AndromacsTheme {
                SearchScreen(state = SearchUiState())
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.search_empty_query))
            .assertIsDisplayed()
    }

    @Test
    fun result_clickOpensFileAtLine() {
        var opened: Pair<String, Int>? = null
        composeRule.setContent {
            AndromacsTheme {
                SearchScreen(
                    state = SearchUiState(
                        query = "door",
                        results = listOf(result()),
                    ),
                    onOpen = { file, line -> opened = file to line },
                )
            }
        }

        composeRule.onNodeWithTag("search-result-todo.org-2").performClick()
        composeRule.runOnIdle {
            assertEquals("todo.org" to 2, opened)
        }
    }

    @Test
    fun staleBanner_invokesReindex() {
        var reindexed = 0
        composeRule.setContent {
            AndromacsTheme {
                SearchScreen(
                    state = SearchUiState(query = "door", indexStale = true),
                    onReindex = { reindexed++ },
                )
            }
        }

        composeRule.onNodeWithTag("search-stale").assertIsDisplayed()
        composeRule.onNodeWithTag("search-reindex").performClick()
        composeRule.runOnIdle { assertTrue(reindexed == 1) }
    }

    @Test
    fun indexStatus_isVisible() {
        composeRule.setContent {
            AndromacsTheme {
                SearchScreen(
                    state = SearchUiState(query = "door"),
                    indexStatus = IndexStatus(running = true, processed = 3, total = 7),
                )
            }
        }

        composeRule.onNodeWithText(
            context.getString(R.string.search_indexing, 3, 7),
        ).assertIsDisplayed()
    }

    @Test
    fun typing_sendsQuery() {
        var query = ""
        composeRule.setContent {
            AndromacsTheme {
                SearchScreen(
                    state = SearchUiState(),
                    onQueryChanged = { query = it },
                )
            }
        }

        composeRule.onNodeWithTag("search-input").performTextInput("door")
        composeRule.runOnIdle { assertEquals("door", query) }
    }

    private fun result() = SearchResult(
        filePath = "todo.org",
        startLine = 2,
        headline = "Fix the door handle",
        todoKeyword = "TODO",
        context = "",
        matchKind = SearchMatchKind.SUBSTRING,
    )
}
