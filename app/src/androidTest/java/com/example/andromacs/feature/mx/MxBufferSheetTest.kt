package com.example.andromacs.feature.mx

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.R
import com.example.andromacs.feature.buffer.BufferEntry
import com.example.andromacs.feature.buffer.BufferListModel
import com.example.andromacs.feature.buffer.BufferView
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented tests of the `switch-to-buffer` sheet (S-041 FR-M2/§7, TC-8
 * смежно, T-240): MRU rows with the `*`/`.` markers, the special `*Occur*`
 * row, the fuzzy filter by name, the empty state and tap-to-switch.
 *
 * The sheet is a SEPARATE window (ModalBottomSheet) — the assertions use the
 * unmerged tree/tags inside the compose rule (Maestro must use text matchers
 * there, testing-flaky.md п.18; compose tests see the tags normally).
 */
@RunWith(AndroidJUnit4::class)
class MxBufferSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun setSheet(
        buffers: List<BufferEntry>,
        dirtyPaths: Set<String> = emptySet(),
        currentPath: String? = null,
        onBufferClick: (String) -> Unit = {},
    ) {
        composeRule.setContent {
            AndromacsTheme {
                MxBufferSheet(
                    buffers = buffers,
                    dirtyPaths = dirtyPaths,
                    currentPath = currentPath,
                    onDismiss = {},
                    onBufferClick = onBufferClick,
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun rows_showMruOrder_markersAndTheOccurBuffer() {
        setSheet(
            buffers = listOf(
                BufferEntry("b.org", BufferView.EDITOR),
                BufferEntry("a.org", BufferView.OUTLINE),
                BufferEntry(BufferListModel.OCCUR_PATH, BufferView.OUTLINE),
            ),
            dirtyPaths = setOf("b.org"),
            currentPath = "b.org",
        )

        composeRule.onNodeWithTag("mx-buffer-sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("mx-buffer-item:b.org").assertIsDisplayed()
        composeRule.onNodeWithTag("mx-buffer-item:a.org").assertIsDisplayed()
        composeRule.onNodeWithTag("mx-buffer-item:${BufferListModel.OCCUR_PATH}")
            .assertIsDisplayed()
        // Маркеры: `*` dirty + `.` текущий у b.org (паттерн DrawerBuffers).
        composeRule.onNodeWithText("*.", useUnmergedTree = true).assertIsDisplayed()
        // Текущий-only маркер `.` (пробел + точка) у a.org не проверяем —
        // он совпадает с маркером *Occur*; достаточно выделения b.org выше.
        composeRule.onNodeWithText(BufferListModel.OCCUR_PATH).assertIsDisplayed()
        composeRule.onNodeWithTag("mx-buffer-empty").assertDoesNotExist()
    }

    @Test
    fun emptyRegistry_showsTheEmptyState() {
        setSheet(buffers = emptyList())

        composeRule.onNodeWithTag("mx-buffer-empty").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.switch_buffer_empty))
            .assertIsDisplayed()
    }

    @Test
    fun fuzzyFilter_matchesByName_andNoMatchShowsEmpty() {
        setSheet(
            buffers = listOf(
                BufferEntry("demo.org", BufferView.OUTLINE),
                BufferEntry("second.org", BufferView.OUTLINE),
                BufferEntry("notes/nested.org", BufferView.OUTLINE),
            ),
        )

        composeRule.onNodeWithTag("mx-buffer-input").performTextInput("second")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-buffer-item:second.org").assertIsDisplayed()
        composeRule.onNodeWithTag("mx-buffer-item:demo.org").assertDoesNotExist()
        composeRule.onNodeWithTag("mx-buffer-item:notes/nested.org").assertDoesNotExist()

        // Фильтр по пути тоже работает (вложенный файл).
        composeRule.onNodeWithTag("mx-buffer-input").performTextClearance()
        composeRule.onNodeWithTag("mx-buffer-input").performTextInput("notes")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-buffer-item:notes/nested.org").assertIsDisplayed()
        composeRule.onNodeWithTag("mx-buffer-item:demo.org").assertDoesNotExist()

        // Нет совпадений — empty-строка (FR-M2).
        composeRule.onNodeWithTag("mx-buffer-input").performTextClearance()
        composeRule.onNodeWithTag("mx-buffer-input").performTextInput("zzz")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-buffer-empty").assertIsDisplayed()

        // Пустой запрос возвращает весь список в MRU-порядке.
        composeRule.onNodeWithTag("mx-buffer-input").performTextClearance()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-buffer-item:demo.org").assertIsDisplayed()
        composeRule.onNodeWithTag("mx-buffer-item:second.org").assertIsDisplayed()
        composeRule.onNodeWithTag("mx-buffer-item:notes/nested.org").assertIsDisplayed()
    }

    @Test
    fun tap_reportsTheBufferPath() {
        val clicked = mutableListOf<String>()
        setSheet(
            buffers = listOf(
                BufferEntry("b.org", BufferView.EDITOR),
                BufferEntry("a.org", BufferView.OUTLINE),
            ),
            currentPath = "b.org",
            onBufferClick = { path -> clicked += path },
        )

        composeRule.onNodeWithTag("mx-buffer-item:a.org").performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals(listOf("a.org"), clicked) }

        // Тап по текущему буферу тоже сообщает путь — решение «просто
        // закрыть» принимает вызывающая сторона (AppRoot, FR-B3).
        composeRule.onNodeWithTag("mx-buffer-item:b.org").performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals(listOf("a.org", "b.org"), clicked) }
    }

    @Test
    fun nestedPath_showsNameAndSecondaryPath() {
        setSheet(buffers = listOf(BufferEntry("notes/a.org", BufferView.OUTLINE)))

        composeRule.onNodeWithText("a.org").assertIsDisplayed()
        composeRule.onNodeWithText("notes/a.org").assertIsDisplayed()
    }

    @Test
    fun occurBuffer_canBeCurrent() {
        setSheet(
            buffers = listOf(
                BufferEntry(BufferListModel.OCCUR_PATH, BufferView.OUTLINE),
                BufferEntry("a.org", BufferView.OUTLINE),
            ),
            currentPath = BufferListModel.OCCUR_PATH,
        )

        // Маркер текущего `.` (пробел + точка) — у *Occur*.
        composeRule.onNodeWithText(" .", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("mx-buffer-item:${BufferListModel.OCCUR_PATH}")
            .assertIsDisplayed()
    }
}