package com.example.andromacs.feature.agenda

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.ui.theme.AndromacsTheme
import java.time.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Focus ownership of the agenda keyboard layer (S-053 FR-4, US-5/T-289 AC-3):
 * the screen takes the keyboard itself (no tap), gives it to the M-x sheet and
 * the filter panel, and takes it back when they close.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class AgendaFocusRestorationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.of(2026, 3, 10)

    /**
     * FR-9 поднимает системную клавиатуру при входе на повестку; в тестовом
     * хосте IME-инсеты не приходят, и открытая клавиатура перекрывает низ
     * экрана следующего теста (флейк `mx-*`/`mxFab_*`). Гасим после каждого
     * теста — клавиатура системный ресурс на весь процесс.
     */
    @After
    fun closeSoftKeyboard() {
        runCatching { Espresso.closeSoftKeyboard() }
        runCatching { composeRule.waitForIdle() }
    }

    private fun entry(title: String, line: Int) = AgendaEntry(
        headline = title,
        filePath = "a.org",
        startLine = line,
        dueDate = today,
        todoKeyword = "TODO",
        isOverdue = false,
        isToday = true,
        isThisWeek = true,
    )

    private fun groups() = AgendaGroups(today = listOf(entry("One", 1), entry("Two", 2)))

    @Test
    fun rootIsFocusedOnEntry() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(groups = groups(), loading = false, today = today),
                )
            }
        }
        composeRule.waitForIdle()
        // FR-9: на непустом списке ввод держит невидимое поле (оно поднимает
        // клавиатуру); корень принимает фокус, когда списка нет.
        composeRule.onNodeWithTag("agenda-ime-field").assertIsFocused()
    }

    @Test
    fun focusReturnsAfterTheMxSheetCloses() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(groups = groups(), loading = false, today = today),
                    onOpenCapture = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-mx-fab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-sheet").assertIsDisplayed()

        Espresso.pressBack()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-sheet").assertDoesNotExist()
        // T-292 (S-053 FR-9 ред.): после закрытия диалога ввод возвращается
        // держателю, а не корню — иначе клавиатура пропадает.
        composeRule.onNodeWithTag("agenda-ime-field").assertIsFocused()
    }

    @Test
    fun focusReturnsAfterTheFilterPanelCloses() {
        composeRule.setContent {
            AndromacsTheme {
                var open by androidx.compose.runtime.remember { mutableStateOf(false) }
                AgendaScreen(
                    state = AgendaUiState(groups = groups(), loading = false, today = today),
                    filterPanelOpen = open,
                    onOpenFilterPanel = { open = true },
                    onCloseFilterPanel = { open = false },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-filter-panel-button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-filter-panel").assertIsDisplayed()

        composeRule.onNodeWithTag("agenda-filter-panel-close").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-filter-panel").assertDoesNotExist()
        // T-292: клавиатура остаётся включённой — фокус у держателя ввода.
        composeRule.onNodeWithTag("agenda-ime-field").assertIsFocused()
    }

    @Test
    fun tagFilterKeepsTheKeyboardAfterClosingThePanel() {
        // Dogfood 2026-12-04 (T-292): тег-фильтр панель не закрывает
        // (S-039 FR-C3); после её закрытия `f`/`b` должны снова набираться с
        // экранной клавиатуры, а не теряться вместе с фокусом.
        var state by mutableStateOf(
            AgendaUiState(
                groups = groups(),
                loading = false,
                today = today,
                availableTags = listOf("work"),
            ),
        )
        var open by mutableStateOf(false)
        var nextWeeks = 0
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    filterPanelOpen = open,
                    onOpenFilterPanel = { open = true },
                    onCloseFilterPanel = { open = false },
                    onToggleTag = { tag ->
                        state = state.copy(
                            filter = state.filter.copy(tags = state.filter.tags + tag),
                        )
                    },
                    onNextWeek = { nextWeeks++ },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-ime-field").assertIsFocused()

        composeRule.onNodeWithTag("agenda-filter-panel-button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-filter-panel").assertIsDisplayed()

        composeRule.onNodeWithTag("agenda-filter-tag-work").performClick()
        composeRule.waitForIdle()
        // Панель остаётся открытой (её закрывает отдельное действие).
        composeRule.onNodeWithTag("agenda-filter-panel").assertIsDisplayed()

        composeRule.onNodeWithTag("agenda-filter-panel-close").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-filter-panel").assertDoesNotExist()
        composeRule.onNodeWithTag("agenda-ime-field").assertIsFocused()

        composeRule.onNodeWithTag("agenda-ime-field").performTextInput("f")
        composeRule.waitForIdle()
        assertEquals(1, nextWeeks)
    }

    @Test
    fun keysWorkAfterReturningToTheAgendaScreen() {
        var onAgenda by mutableStateOf(false)
        var cursor by mutableStateOf<String?>(null)
        composeRule.setContent {
            AndromacsTheme {
                if (onAgenda) {
                    AgendaScreen(
                        state = AgendaUiState(
                            groups = groups(),
                            loading = false,
                            today = today,
                            cursorKey = cursor,
                        ),
                        onCursorMove = { delta, _ ->
                            cursor = AgendaCursor.move(
                                AgendaLayout.items(
                                    AgendaUiState(
                                        groups = groups(),
                                        loading = false,
                                        today = today,
                                        cursorKey = cursor,
                                    ),
                                ),
                                cursor,
                                delta,
                            ).key
                        },
                    )
                } else {
                    // «Другой экран»: ничего не фокусирует.
                    androidx.compose.material3.Text("other screen")
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnUiThread { onAgenda = true }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("agenda-ime-field").assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.N) }
        composeRule.waitForIdle()
        assertEquals("dates-$today-a.org:1", cursor)

        // Back to the other screen and to the agenda again.
        composeRule.runOnUiThread { onAgenda = false }
        composeRule.waitForIdle()
        composeRule.runOnUiThread { onAgenda = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-ime-field").assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.N) }
        composeRule.waitForIdle()
        assertEquals("dates-$today-a.org:2", cursor)
    }

    @Test
    fun emptyAgendaKeepsTheFocusSoKeysDoNotCrash() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(state = AgendaUiState(groups = AgendaGroups(), loading = false))
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-keyboard-root").assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.N) }
        composeRule.waitForIdle()
        // No crash is the assertion; the list is absent.
        composeRule.onAllNodesWithTag("agenda-list").fetchSemanticsNodes().isEmpty()
    }
}
