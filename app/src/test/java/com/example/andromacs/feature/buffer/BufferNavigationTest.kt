package com.example.andromacs.feature.buffer

import com.example.andromacs.ui.navigation.HomeScreen
import com.example.andromacs.ui.navigation.NavState
import com.example.andromacs.ui.navigation.Screen
import com.example.andromacs.ui.navigation.SearchOrigin
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * JVM tests of the pure buffer navigation rules (S-041 FR-B3/B4/FR-N3,
 * TC-6, T-238): replace/push on switch, next-MRU/home on kill of the current
 * buffer, no stack growth and no duplicates.
 */
class BufferNavigationTest {

    // --- switch (FR-B3) ------------------------------------------------------

    @Test
    fun `switch replaces the top outline screen`() {
        val state = NavState.of(Screen.Agenda).push(Screen.Outline("a.org"))

        val next = BufferNavigation.switchTo(state, BufferEntry("b.org", BufferView.OUTLINE))

        assertEquals(listOf(Screen.Agenda, Screen.Outline("b.org")), next.stack)
    }

    @Test
    fun `switch replaces the top editor screen`() {
        val state = NavState.of(Screen.Agenda)
            .push(Screen.Outline("a.org"))
            .push(Screen.Editor("a.org"))

        val next = BufferNavigation.switchTo(state, BufferEntry("b.org", BufferView.OUTLINE))

        assertEquals(
            listOf(Screen.Agenda, Screen.Outline("a.org"), Screen.Outline("b.org")),
            next.stack,
        )
    }

    @Test
    fun `switch replaces the top occur screen (FR-B3 ред M54)`() {
        // T-242: Occur — буферный экран; switch-to-buffer замещает вершину,
        // стек не растёт (снапшот *Occur* живёт в реестре).
        val state = NavState.of(Screen.Agenda)
            .push(Screen.Outline("a.org"))
            .push(Screen.Occur)

        val next = BufferNavigation.switchTo(state, BufferEntry("b.org", BufferView.OUTLINE))

        assertEquals(
            listOf(Screen.Agenda, Screen.Outline("a.org"), Screen.Outline("b.org")),
            next.stack,
        )
    }

    @Test
    fun `switch pushes from a non-file screen`() {
        val state = NavState.of(Screen.Agenda).push(Screen.Search(SearchOrigin.AGENDA))

        val next = BufferNavigation.switchTo(state, BufferEntry("b.org", BufferView.EDITOR))

        assertEquals(
            listOf(Screen.Agenda, Screen.Search(SearchOrigin.AGENDA), Screen.Editor("b.org")),
            next.stack,
        )
    }

    @Test
    fun `switch opens the last view of the buffer`() {
        assertEquals(
            Screen.Editor("a.org"),
            BufferNavigation.screenOf(BufferEntry("a.org", BufferView.EDITOR)),
        )
        assertEquals(
            Screen.Outline("a.org"),
            BufferNavigation.screenOf(BufferEntry("a.org", BufferView.OUTLINE)),
        )
    }

    @Test
    fun `repeated switches do not grow the stack (FR-N3)`() {
        var state = NavState.of(Screen.Agenda).push(Screen.Outline("a.org"))

        state = BufferNavigation.switchTo(state, BufferEntry("b.org", BufferView.OUTLINE))
        state = BufferNavigation.switchTo(state, BufferEntry("a.org", BufferView.OUTLINE))
        state = BufferNavigation.switchTo(state, BufferEntry("b.org", BufferView.EDITOR))

        assertEquals(2, state.size)
        assertEquals(Screen.Editor("b.org"), state.top)
    }

    // --- kill (FR-B4) --------------------------------------------------------

    @Test
    fun `killing the current buffer switches to the next MRU (replace)`() {
        val state = NavState.of(Screen.Agenda).push(Screen.Editor("b.org"))
        val remaining = listOf(
            BufferEntry("a.org", BufferView.OUTLINE),
            BufferEntry("c.org", BufferView.EDITOR),
        )

        val next = BufferNavigation.afterKill(state, "b.org", remaining, HomeScreen.AGENDA)

        assertEquals(listOf(Screen.Agenda, Screen.Outline("a.org")), next.stack)
    }

    @Test
    fun `killing the last buffer goes home`() {
        val state = NavState.of(Screen.Agenda)
            .push(Screen.Outline("a.org"))
            .push(Screen.Editor("a.org"))

        val next = BufferNavigation.afterKill(state, "a.org", emptyList(), HomeScreen.AGENDA)

        assertEquals(NavState.of(Screen.Agenda), next)
    }

    @Test
    fun `killing the last buffer goes to the files home when the folder is broken`() {
        val state = NavState.of(Screen.Files).push(Screen.Outline("a.org"))

        val next = BufferNavigation.afterKill(state, "a.org", emptyList(), HomeScreen.FILES)

        assertEquals(NavState.of(Screen.Files), next)
    }

    @Test
    fun `killing a non-current buffer keeps the stack`() {
        val state = NavState.of(Screen.Agenda).push(Screen.Outline("a.org"))
        val remaining = listOf(BufferEntry("a.org", BufferView.OUTLINE))

        val next = BufferNavigation.afterKill(state, "b.org", remaining, HomeScreen.AGENDA)

        assertEquals(state, next)
    }

    @Test
    fun `the occur entry is never a kill fallback`() {
        val state = NavState.of(Screen.Agenda).push(Screen.Outline("a.org"))
        val remaining = listOf(
            BufferEntry(BufferListModel.OCCUR_PATH, BufferView.OUTLINE),
            BufferEntry("b.org", BufferView.OUTLINE),
        )

        val next = BufferNavigation.afterKill(state, "a.org", remaining, HomeScreen.AGENDA)

        assertEquals(Screen.Outline("b.org"), next.top)
    }

    @Test
    fun `only occur left after kill goes home`() {
        val state = NavState.of(Screen.Agenda).push(Screen.Outline("a.org"))
        val remaining = listOf(BufferEntry(BufferListModel.OCCUR_PATH, BufferView.OUTLINE))

        val next = BufferNavigation.afterKill(state, "a.org", remaining, HomeScreen.AGENDA)

        assertEquals(NavState.of(Screen.Agenda), next)
    }

    // --- *Clocktable* (S-045 FR-C2.2, T-258) ---------------------------------

    @Test
    fun `the clocktable entry opens the clocktable screen`() {
        assertEquals(
            Screen.Clocktable,
            BufferNavigation.screenOf(BufferEntry(BufferListModel.CLOCKTABLE_PATH, BufferView.OUTLINE)),
        )
    }

    @Test
    fun `switch replaces the top clocktable screen`() {
        val state = NavState.of(Screen.Agenda)
            .push(Screen.Outline("a.org"))
            .push(Screen.Clocktable)

        val next = BufferNavigation.switchTo(state, BufferEntry("b.org", BufferView.OUTLINE))

        assertEquals(
            listOf(Screen.Agenda, Screen.Outline("a.org"), Screen.Outline("b.org")),
            next.stack,
        )
    }

    @Test
    fun `switch to clocktable replaces the top file screen`() {
        val state = NavState.of(Screen.Agenda).push(Screen.Outline("a.org"))

        val next = BufferNavigation.switchTo(
            state,
            BufferEntry(BufferListModel.CLOCKTABLE_PATH, BufferView.OUTLINE),
        )

        assertEquals(listOf(Screen.Agenda, Screen.Clocktable), next.stack)
    }

    @Test
    fun `killing clocktable while its screen is on top pops`() {
        val state = NavState.of(Screen.Agenda)
            .push(Screen.Outline("a.org"))
            .push(Screen.Clocktable)

        val next = BufferNavigation.afterKill(
            state,
            BufferListModel.CLOCKTABLE_PATH,
            listOf(BufferEntry("a.org", BufferView.OUTLINE)),
            HomeScreen.AGENDA,
        )

        assertEquals(listOf(Screen.Agenda, Screen.Outline("a.org")), next.stack)
    }

    @Test
    fun `killing clocktable off top keeps the stack`() {
        val state = NavState.of(Screen.Agenda)
            .push(Screen.Clocktable)
            .push(Screen.Outline("a.org"))

        val next = BufferNavigation.afterKill(
            state,
            BufferListModel.CLOCKTABLE_PATH,
            listOf(BufferEntry("a.org", BufferView.OUTLINE)),
            HomeScreen.AGENDA,
        )

        assertEquals(state, next)
    }

    @Test
    fun `the clocktable entry is never a kill fallback`() {
        val state = NavState.of(Screen.Agenda).push(Screen.Outline("a.org"))
        val remaining = listOf(
            BufferEntry(BufferListModel.CLOCKTABLE_PATH, BufferView.OUTLINE),
            BufferEntry("b.org", BufferView.OUTLINE),
        )

        val next = BufferNavigation.afterKill(state, "a.org", remaining, HomeScreen.AGENDA)

        assertEquals(Screen.Outline("b.org"), next.top)
    }
}