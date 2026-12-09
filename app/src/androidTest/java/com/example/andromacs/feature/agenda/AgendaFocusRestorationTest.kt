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
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.ui.keys.assertHostFocused
import com.example.andromacs.ui.keys.performImeText
import com.example.andromacs.ui.keys.performKeyInput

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

    // ---- Buffer projection helpers (S-061, T-352) ------------------------

    private fun bufferOf(state: AgendaUiState): com.example.andromacs.core.editor.ListBuffer =
        com.example.andromacs.core.editor.ListBuffer(
            AgendaBufferText.lines(AgendaLayout.items(state), state),
        )

    private fun pointRowKey(state: AgendaUiState): String? {
        val line = bufferOf(state).rowOf(state.point)
        return AgendaLayout.items(state).getOrNull(line)?.key
    }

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
        composeRule.assertHostFocused("agenda-key-host")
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
        composeRule.assertHostFocused("agenda-key-host")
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
        composeRule.assertHostFocused("agenda-key-host")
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
        composeRule.assertHostFocused("agenda-key-host")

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
        composeRule.assertHostFocused("agenda-key-host")

        performImeText("f")
        composeRule.waitForIdle()
        assertEquals(1, nextWeeks)
    }

    @Test
    fun keysWorkAfterReturningToTheAgendaScreen() {
        var onAgenda by mutableStateOf(false)
        var point by mutableStateOf(0)
        val base = AgendaUiState(groups = groups(), loading = false, today = today)
        composeRule.setContent {
            AndromacsTheme {
                if (onAgenda) {
                    AgendaScreen(
                        state = base.copy(point = point),
                        onMove = { cmd, _ ->
                            point = com.example.andromacs.core.editor.EmacsMotion.move(
                                bufferOf(base.copy(point = point)),
                                point,
                                cmd,
                            ).offset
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

        composeRule.assertHostFocused("agenda-key-host")
        performKeyInput(KeyCode.N)
        composeRule.waitForIdle()
        assertEquals("dates-$today-a.org:1", pointRowKey(base.copy(point = point)))

        // Back to the other screen and to the agenda again.
        composeRule.runOnUiThread { onAgenda = false }
        composeRule.waitForIdle()
        composeRule.runOnUiThread { onAgenda = true }
        composeRule.waitForIdle()
        composeRule.assertHostFocused("agenda-key-host")
        performKeyInput(KeyCode.N)
        composeRule.waitForIdle()
        assertEquals("dates-$today-a.org:2", pointRowKey(base.copy(point = point)))
    }

    @Test
    fun emptyAgendaKeepsTheFocusSoKeysDoNotCrash() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(state = AgendaUiState(groups = AgendaGroups(), loading = false))
            }
        }
        composeRule.waitForIdle()
        composeRule.assertHostFocused("agenda-key-host")
        performKeyInput(KeyCode.N)
        composeRule.waitForIdle()
        // No crash is the assertion; the list is absent.
        composeRule.onAllNodesWithTag("agenda-list").fetchSemanticsNodes().isEmpty()
    }
}
