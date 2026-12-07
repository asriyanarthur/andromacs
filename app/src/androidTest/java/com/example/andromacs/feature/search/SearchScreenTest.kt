package com.example.andromacs.feature.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.R
import com.example.andromacs.core.index.IndexStatus
import com.example.andromacs.core.parser.SearchMatchKind
import com.example.andromacs.core.parser.SearchMode
import com.example.andromacs.core.parser.SearchResult
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.ui.keys.performKeyInput
import com.example.andromacs.ui.keys.verticalScrollValue
import com.example.andromacs.ui.theme.AndromacsTheme
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Instrumented UI tests for the search screen (T-036); not run without a device. */
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class SearchScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /**
     * S-058 (T-311): тесты клавиатурного слоя фокусируют скрытое IME-поле —
     * в тестовом хосте IME-инсеты не приходят, и системная клавиатура
     * остаётся поверх низа экрана СЛЕДУЮЩЕГО класса (testing-flaky п.22/23).
     */
    @After
    fun closeSoftKeyboard() {
        runCatching { Espresso.closeSoftKeyboard() }
        runCatching { composeRule.waitForIdle() }
    }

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
            // T-214: the field is fully controlled, so the value has to come
            // back into the state (SearchRoute does the same through the VM).
            // A constant `SearchUiState()` drops the typed text on the next
            // recomposition with the TextFieldState-based field of the current
            // Compose BOM.
            var state by remember { mutableStateOf(SearchUiState()) }
            AndromacsTheme {
                SearchScreen(
                    state = state,
                    onQueryChanged = { text ->
                        query = text
                        state = state.copy(query = text)
                    },
                )
            }
        }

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

    // ------------------------------------------------------------------
    // S-058 FR-3 (T-311): C-v/M-v — страницы результатов поиска
    // ------------------------------------------------------------------

    @Test
    fun ctrlV_scrollsTheResultsPage_altVBack_clampsAtBothEnds() {
        // 80 результатов — список в несколько экранов.
        val results = (0 until 80).map { index ->
            SearchResult(
                filePath = "f$index.org",
                startLine = index + 1,
                headline = "Result $index",
                todoKeyword = "TODO",
                context = "",
                matchKind = SearchMatchKind.SUBSTRING,
            )
        }
        composeRule.setContent {
            AndromacsTheme {
                SearchScreen(state = SearchUiState(query = "result", results = results))
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search-result-f0.org-1").assertIsDisplayed()
        assertEquals("список в начале", 0f, composeRule.verticalScrollValue("search-results"), 0.001f)

        performKeyInput(KeyCode.V, ctrl = true)
        composeRule.waitForIdle()
        val afterFirst = composeRule.verticalScrollValue("search-results")
        assertTrue("C-v листает вниз: $afterFirst", afterFirst > 0.5f)
        composeRule.onNodeWithTag("search-result-f0.org-1").assertDoesNotExist()

        performKeyInput(KeyCode.V, alt = true)
        composeRule.waitForIdle()
        assertTrue("M-v возвращает к началу", composeRule.verticalScrollValue("search-results") < 0.01f)

        repeat(20) {
            performKeyInput(KeyCode.V, ctrl = true)
            composeRule.waitForIdle()
        }
        val end = composeRule.verticalScrollValue("search-results")
        composeRule.onNodeWithTag("search-result-f79.org-80").assertIsDisplayed()
        performKeyInput(KeyCode.V, ctrl = true)
        composeRule.waitForIdle()
        val beyond = composeRule.verticalScrollValue("search-results")
        assertTrue("за последней строкей список не едет: $end → $beyond", abs(end - beyond) < 0.01f)

        performKeyInput(KeyCode.V, alt = true)
        composeRule.waitForIdle()
        assertTrue("M-v с конца листает вверх", composeRule.verticalScrollValue("search-results") < end)
    }
    @Test
    fun ctrlS_focusesTheQueryField() {
        // S-058 FR-5 (T-312): результаты поиска — сам экран isearch: C-s
        // ставит фокус в поле запроса, не открывая вторую панель.
        composeRule.setContent {
            AndromacsTheme {
                SearchScreen(state = SearchUiState(query = "a", results = listOf(result())))
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search-input").assertIsNotFocused()
        performKeyInput(KeyCode.S, ctrl = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search-input").assertIsFocused()

        // C-r — тот же фокус в поле запроса (P-003 §3.4); C-g снимает фокус.
        performKeyInput(KeyCode.G, ctrl = true)
        composeRule.waitForIdle()
    }
}
