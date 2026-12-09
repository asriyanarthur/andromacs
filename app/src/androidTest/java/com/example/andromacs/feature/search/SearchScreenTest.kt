package com.example.andromacs.feature.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.performTouchInput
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
import com.example.andromacs.ui.edit.KillRing
import com.example.andromacs.ui.keys.assertHostFocused
import com.example.andromacs.ui.keys.performKeyInput
import com.example.andromacs.ui.keys.verticalScrollValue
import com.example.andromacs.ui.theme.AndromacsTheme
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    fun result_doubleClickOpensFileAtLine() {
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

        // S-061 (T-353): одиночный тап ставит point, открытие — двойной.
        composeRule.onNodeWithTag("search-result-todo.org-2").performTouchInput { doubleClick() }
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
    fun contentResult_doubleClickOpensTheOwnerHeadline() {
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

        // S-061 (T-353): открытие — двойной тап (одиночный ставит point).
        composeRule.onNodeWithTag("search-content-result-a.org-3").performTouchInput { doubleClick() }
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

    // ------------------------------------------------------------------
    // S-061 (T-353): буферная модель — point/mark/регион, тап, FR-6
    // ------------------------------------------------------------------

    private fun result2() = SearchResult(
        filePath = "todo.org",
        startLine = 5,
        headline = "Another door task",
        todoKeyword = "TODO",
        context = "",
        matchKind = SearchMatchKind.SUBSTRING,
    )

    private fun twoResults() = SearchUiState(
        query = "door",
        results = listOf(result(), result2()),
    )

    @Test
    fun resultTap_placesPointWithoutOpening() {
        var opened: Pair<String, Int>? = null
        composeRule.setContent {
            AndromacsTheme {
                SearchScreen(state = twoResults(), onOpen = { f, l -> opened = f to l })
            }
        }
        // Одиночный тап по ВТОРОЙ строке ставит point (не открывает).
        // onClick отложен double-tap timeout (урок T-352) — waitUntil.
        composeRule.onNodeWithTag("search-result-todo.org-5").performClick()
        // Ревью D-6: возврат фокуса хосту — МГНОВЕННЫЙ (тап-down, D-1),
        // не после отложенного onClick (~300 мс): waitForIdle здесь — один
        // кадр, раньше double-tap timeout.
        composeRule.waitForIdle()
        composeRule.assertHostFocused("search-key-host")
        composeRule.waitUntil(5_000) {
            composeRule.onNodeWithTag("search-result-todo.org-5").fetchSemanticsNode()
                .config.getOrElse(SemanticsProperties.Selected) { false }
        }
        composeRule.runOnIdle { assertNull(opened) }
        composeRule.onNodeWithTag("search-result-todo.org-2").assertIsNotSelected()
    }

    @Test
    fun motionKeys_movePointAcrossResults() {
        composeRule.setContent {
            AndromacsTheme { SearchScreen(state = twoResults()) }
        }
        composeRule.onNodeWithTag("search-result-todo.org-2").assertIsSelected()
        performKeyInput(KeyCode.N)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search-result-todo.org-5").assertIsSelected()
        performKeyInput(KeyCode.P)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search-result-todo.org-2").assertIsSelected()
    }

    @Test
    fun queryFocus_lettersDoNotMovePoint() {
        // TC-5 (S-061 FR-6): пока фокус в поле запроса, буквы не перехватываются
        // поверхностью (panelOwned → карта PANEL, урок T-315 ч.2 п.3).
        composeRule.setContent {
            AndromacsTheme { SearchScreen(state = twoResults()) }
        }
        composeRule.onNodeWithTag("search-input").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search-input").assertIsFocused()
        performKeyInput(KeyCode.N)
        performKeyInput(KeyCode.F, ctrl = true)
        composeRule.waitForIdle()
        // point не сдвинулся: строка 0 выбрана, строка 1 — нет.
        composeRule.onNodeWithTag("search-result-todo.org-2").assertIsSelected()
        composeRule.onNodeWithTag("search-result-todo.org-5").assertIsNotSelected()
    }

    @Test
    fun ctrlG_leavesTheQueryField_thenMotionsWork() {
        composeRule.setContent {
            AndromacsTheme { SearchScreen(state = twoResults()) }
        }
        performKeyInput(KeyCode.S, ctrl = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search-input").assertIsFocused()
        performKeyInput(KeyCode.G, ctrl = true)
        composeRule.waitForIdle()
        composeRule.assertHostFocused("search-key-host")
        performKeyInput(KeyCode.N)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search-result-todo.org-5").assertIsSelected()
    }

    @Test
    fun ret_opensTheResultUnderPoint() {
        var opened: Pair<String, Int>? = null
        composeRule.setContent {
            AndromacsTheme {
                SearchScreen(state = twoResults(), onOpen = { f, l -> opened = f to l })
            }
        }
        performKeyInput(KeyCode.N)
        composeRule.waitForIdle()
        performKeyInput(KeyCode.ENTER)
        composeRule.runOnIdle { assertEquals("todo.org" to 5, opened) }
    }

    @Test
    fun markRegionCopy_putsCharacterFragmentInTheSharedKillRing() {
        val ring = KillRing()
        composeRule.setContent {
            AndromacsTheme { SearchScreen(state = twoResults(), killRing = ring) }
        }
        // «Fix the door handle»: C-SPC + 4×C-f → регион «Fix » (4 СИМВОЛА).
        performKeyInput(KeyCode.SPACE, ctrl = true)
        repeat(4) { performKeyInput(KeyCode.F, ctrl = true) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search-mark-modeline").assertIsDisplayed()
        composeRule.onNodeWithTag("search-mark-modeline")
            .assertTextContains("4", substring = true)
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals("Fix ", ring.head()) }
        composeRule.onNodeWithTag("search-mark-modeline").assertDoesNotExist()
        // M-w без mark — баннер, копии нет.
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search-no-mark").assertIsDisplayed()
    }

    @Test
    fun contentScope_bufferIsTheHitText_markCopyWorks() {
        val ring = KillRing()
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
                    killRing = ring,
                )
            }
        }
        // C-SPC + 3×C-f → «buy»; M-w кладёт фрагмент в ring.
        performKeyInput(KeyCode.SPACE, ctrl = true)
        repeat(3) { performKeyInput(KeyCode.F, ctrl = true) }
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals("buy", ring.head()) }
    }

    @Test
    fun emptyRegion_mwIsNoOp() {
        // S-059 §8: mark == point — M-w no-op (копии нет, баннер).
        val ring = KillRing()
        composeRule.setContent {
            AndromacsTheme { SearchScreen(state = twoResults(), killRing = ring) }
        }
        performKeyInput(KeyCode.SPACE, ctrl = true)
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search-no-mark").assertIsDisplayed()
        composeRule.runOnIdle { assertNull(ring.head()) }
    }

    @Test
    fun pageClamp_pointFollowsVisibleRowsAndKeepsColumn() {
        // Ревью D-6: страницы клампят point к видимой строке (S-058 FR-3),
        // колонка сохраняется — страж через копию региона после C-v.
        val ring = KillRing()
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
                SearchScreen(
                    state = SearchUiState(query = "result", results = results),
                    killRing = ring,
                )
            }
        }
        composeRule.waitForIdle()
        repeat(5) { performKeyInput(KeyCode.F, ctrl = true) }
        repeat(2) { performKeyInput(KeyCode.V, ctrl = true) }
        composeRule.waitForIdle()
        // point уехал с первой строки (кламп вниз к видимой); строка 0 за
        // viewport — LazyColumn не composing, отсутствие узла сильнее.
        composeRule.onNodeWithTag("search-result-f0.org-1").assertDoesNotExist()
        // C-SPC + C-e + M-w: регион от сохранённой колонки 5 до конца строки
        // point = «t $k» заголовка «Result $k», k > 0.
        performKeyInput(KeyCode.SPACE, ctrl = true)
        performKeyInput(KeyCode.E, ctrl = true)
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            val copied = ring.head()
            assertTrue("кламп страницы + колонка: $copied", copied != null && copied.startsWith("t ") && copied != "t 0")
        }
    }

    @Test
    fun reverseRegionCopy_leavesPointAtCopyEnd() {
        // Ревью D-6: зеркало occur reverseRegionCopy для поиска.
        val ring = KillRing()
        composeRule.setContent {
            AndromacsTheme { SearchScreen(state = twoResults(), killRing = ring) }
        }
        repeat(4) { performKeyInput(KeyCode.F, ctrl = true) }
        performKeyInput(KeyCode.SPACE, ctrl = true)
        repeat(4) { performKeyInput(KeyCode.B, ctrl = true) }
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals("Fix ", ring.head()) }
        // point = конец копии (4): следующий символ — «t» («Fix the…»).
        performKeyInput(KeyCode.SPACE, ctrl = true)
        performKeyInput(KeyCode.F, ctrl = true)
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals("t", ring.head()) }
    }
}
