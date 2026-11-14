package com.example.andromacs.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * Переходы навигации, которые раньше были флагами `MainActivity`
 * (S-026, матрица §8; T-146).
 */
class NavTransitionsTest {

    private fun state(root: Screen, vararg rest: Screen) =
        NavState(listOf(root) + rest)

    // S-026 §8: «Назад» на домашней повестке выходит из приложения —
    // повторная «Повестка» не добавляет дубль.
    @Test
    fun agendaFromHome_isNoOp() {
        val state = NavState.of(Screen.Agenda)

        assertSame(state, state.openAgenda())
        assertEquals(1, state.openAgenda().size)
    }

    // §8, строка 3: повестка, открытая с экрана файлов, — «Назад» на файлы.
    @Test
    fun agendaOverFiles_pushesAndBackReturnsToFiles() {
        val state = state(Screen.Agenda, Screen.Files)

        val next = state.openAgenda()

        assertEquals(listOf(Screen.Agenda, Screen.Files, Screen.Agenda), next.stack)
        assertEquals(Screen.Files, next.pop().top)
    }

    @Test
    fun agendaOverOutline_pushesAndBackReturnsToOutline() {
        val state = state(Screen.Agenda, Screen.Outline("inbox.org"))

        val next = state.openAgenda()

        assertEquals(Screen.Agenda, next.top)
        assertEquals(Screen.Outline("inbox.org"), next.pop().top)
    }

    @Test
    fun agendaOverEditor_pushesAndBackReturnsToEditor() {
        val state = state(
            Screen.Agenda,
            Screen.Outline("inbox.org"),
            Screen.Editor("inbox.org"),
        )

        val next = state.openAgenda()

        assertEquals(Screen.Editor("inbox.org"), next.pop().top)
    }

    // Поиск снимается (прежний `searching = false`), затем повестка встаёт
    // над экраном файлов.
    @Test
    fun agendaOverSearchOnFiles_dropsSearchAndReturnsToFiles() {
        val state = state(Screen.Agenda, Screen.Files, Screen.Search(SearchOrigin.FILES))

        val next = state.openAgenda()

        assertEquals(listOf(Screen.Agenda, Screen.Files, Screen.Agenda), next.stack)
        assertEquals(Screen.Files, next.pop().top)
    }

    @Test
    fun agendaOverSearchOnOutline_dropsSearchAndReturnsToOutline() {
        val state = state(
            Screen.Agenda,
            Screen.Outline("inbox.org"),
            Screen.Search(SearchOrigin.FILE, returnPath = "inbox.org"),
        )

        val next = state.openAgenda()

        assertEquals(Screen.Outline("inbox.org"), next.pop().top)
    }

    // Поиск открыт с повестки: после снятия поиска повестка уже наверху —
    // дубля нет, «Назад» по-прежнему выходит из приложения.
    @Test
    fun agendaOverSearchOnAgenda_dropsSearchWithoutDuplicate() {
        val state = state(Screen.Agenda, Screen.Search(SearchOrigin.AGENDA))

        val next = state.openAgenda()

        assertEquals(listOf(Screen.Agenda), next.stack)
    }

    @Test
    fun repeatedAgenda_doesNotDuplicate() {
        val once = state(Screen.Agenda, Screen.Files).openAgenda()
        val twice = once.openAgenda()

        assertEquals(once, twice)
    }
}
