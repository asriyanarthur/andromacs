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
import com.example.andromacs.core.parser.SearchMode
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

        // T-213: tapping the field first guarantees focus/input session on a
        // headless AVD — `performTextInput` alone sometimes delivers nothing
        // there (expected:<door> but was:<>). Same order a user follows.
        composeRule.onNodeWithTag("search-input").performClick()
        composeRule.onNodeWithTag("search-input").performTextInput("door")
        composeRule.runOnIdle { assertEquals("door", query) }
    }

    @Test
    fun modeAndScopeToggles_areVisible_andReportChanges() {
        var mode: SearchMode? = null
        var scope: SearchScope? = null
        composeRule.setContent {
            AndromacsTheme {
                SearchScreen(
                    state = SearchUiState(),
                    onModeChanged = { mode = it },
                    onScopeChanged = { scope = it },
                )
            }
        }

        composeRule.onNodeWithTag("search-mode-text").assertIsDisplayed()
        composeRule.onNodeWithTag("search-mode-regex").assertIsDisplayed()
        composeRule.onNodeWithTag("search-scope-headlines").assertIsDisplayed()
        composeRule.onNodeWithTag("search-scope-all-files").assertIsDisplayed()
        composeRule.onNodeWithTag("search-scope-current-file").assertIsDisplayed()

        composeRule.onNodeWithTag("search-mode-regex").performClick()
        composeRule.onNodeWithTag("search-scope-all-files").performClick()
        composeRule.runOnIdle {
            assertEquals(SearchMode.REGEX, mode)
            assertEquals(SearchScope.ALL_FILES, scope)
        }
    }

    @Test
    fun regexError_isShownNextToTheInput() {
        composeRule.setContent {
            AndromacsTheme {
                SearchScreen(
                    state = SearchUiState(
                        query = "milk[",
                        mode = SearchMode.REGEX,
                        regexError = "Unclosed character class",
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("search-regex-error").assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.search_regex_error, "Unclosed character class"),
        ).assertIsDisplayed()
    }

    @Test
    fun contentResult_clickOpensTheOwnerHeadline() {
        var opened: Pair<String, Int>? = null
        composeRule.setContent {
            AndromacsTheme {
                SearchScreen(
                    state = SearchUiState(
                        query = "milk",
                        scope = SearchScope.ALL_FILES,
                        contentResults = listOf(
                            ContentSearchHitUi(
                                filePath = "a.org",
                                line = 3,
                                openAtLine = 1,
                                text = "buy milk",
                            ),
                        ),
                        matchCount = 1,
                    ),
                    onOpen = { file, line -> opened = file to line },
                )
            }
        }

        composeRule.onNodeWithTag("search-content-result-a.org-3").performClick()
        composeRule.runOnIdle {
            assertEquals("a.org" to 1, opened)
        }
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
