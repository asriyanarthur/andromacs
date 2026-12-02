package com.example.andromacs.ui.navigation

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Стек навигации и его `Saver` (S-026 FR-2, TC-1/TC-3, AC-6).
 */
class NavStateTest {

    private val scope = object : SaverScope {
        override fun canBeSaved(value: Any): Boolean = true
    }

    private fun roundTrip(state: NavState): NavState? {
        val saved = NavStateSaver.run { scope.save(state) } ?: return null
        @Suppress("UNCHECKED_CAST")
        return NavStateSaver.restore(saved as List<Any>)
    }

    private fun allScreens(): List<Screen> = listOf(
        Screen.Agenda,
        Screen.Files,
        Screen.Outline("inbox.org", initialStartLine = 12),
        Screen.Outline("plain.org"),
        Screen.Outline("nofocus.org", initialStartLine = 12, initialFocus = false),
        Screen.Editor("inbox.org"),
        Screen.Editor("inbox.org", initialStartLine = 15),
        Screen.Search(SearchOrigin.AGENDA),
        Screen.Search(SearchOrigin.FILES),
        Screen.Search(SearchOrigin.FILE, returnPath = "inbox.org"),
        Screen.Settings,
        Screen.Diagnostics,
        Screen.CaptureTemplates,
        Screen.Capture(session = 3),
        Screen.Properties("inbox.org", startLine = 7, session = 2),
        Screen.Refile("inbox.org", startLine = 9, session = 1),
        Screen.AgendaHelp,
        Screen.FileVersions("inbox.org"),
        Screen.VersionView("inbox.org", "0123456789abcdef"),
        Screen.Occur,
        Screen.Clocktable,
    )

    @Test
    fun of_createsSingleRootStack() {
        val state = NavState.of(Screen.Agenda)

        assertEquals(1, state.size)
        assertEquals(Screen.Agenda, state.top)
        assertTrue(!state.canPop)
    }

    @Test
    fun push_appendsScreensInOrder() {
        val state = NavState.of(Screen.Agenda)
            .push(Screen.Outline("inbox.org"))
            .push(Screen.Editor("inbox.org"))

        assertEquals(
            listOf(
                Screen.Agenda,
                Screen.Outline("inbox.org"),
                Screen.Editor("inbox.org"),
            ),
            state.stack,
        )
        assertEquals(Screen.Editor("inbox.org"), state.top)
        assertTrue(state.canPop)
    }

    @Test
    fun pop_removesTopOnly() {
        val state = NavState.of(Screen.Agenda)
            .push(Screen.Outline("inbox.org"))
            .push(Screen.Editor("inbox.org"))

        val popped = state.pop()

        assertEquals(Screen.Outline("inbox.org"), popped.top)
        assertEquals(2, popped.size)
    }

    @Test
    fun pop_onRoot_isNoOp() {
        val root = NavState.of(Screen.Agenda)

        assertSame(root, root.pop())
    }

    @Test
    fun replace_swapsTopKeepingDepth() {
        val state = NavState.of(Screen.Agenda)
            .push(Screen.Search(SearchOrigin.AGENDA))

        val replaced = state.replace(Screen.Settings)

        assertEquals(2, replaced.size)
        assertEquals(Screen.Settings, replaced.top)
        assertEquals(Screen.Agenda, replaced.stack.first())
    }

    @Test
    fun replaceAll_resetsToSingleScreen() {
        val state = NavState.of(Screen.Agenda)
            .push(Screen.Outline("inbox.org"))
            .push(Screen.Editor("inbox.org"))

        val reset = state.replaceAll(Screen.Files)

        assertEquals(NavState.of(Screen.Files), reset)
    }

    @Test
    fun initial_mapsHomeScreenRule() {
        assertEquals(NavState.of(Screen.Agenda), NavState.initial(HomeScreen.AGENDA))
        assertEquals(NavState.of(Screen.Files), NavState.initial(HomeScreen.FILES))
    }

    @Test
    fun saver_roundTripsEveryScreenType() {
        val state = NavState(allScreens())

        assertEquals(state, roundTrip(state))
    }

    @Test
    fun saver_roundTripsMultiScreenStackWithParameters() {
        val state = NavState.of(Screen.Agenda)
            .push(Screen.Outline("2026.org", initialStartLine = 42))
            .push(Screen.Search(SearchOrigin.FILE, returnPath = "2026.org"))
            .push(Screen.Properties("2026.org", startLine = 42, session = 5))

        assertEquals(state, roundTrip(state))
    }

    @Test
    fun saver_restoresNullForCorruptedData() {
        assertNull(NavStateSaver.restore(listOf("bogus")))
    }

    @Test
    fun codec_encodesInitialFocusFlag() {
        assertEquals(
            arrayListOf<Any>("outline", "inbox.org", 12, 0),
            ScreenCodec.encode(Screen.Outline("inbox.org", initialStartLine = 12, initialFocus = false)),
        )
        assertEquals(
            arrayListOf<Any>("outline", "inbox.org", 12, 1),
            ScreenCodec.encode(Screen.Outline("inbox.org", initialStartLine = 12)),
        )
    }

    @Test
    fun codec_roundTripsOutlineWithoutFocus() {
        val screen = Screen.Outline("inbox.org", initialStartLine = 12, initialFocus = false)

        assertEquals(screen, ScreenCodec.decode(ScreenCodec.encode(screen)))
    }

    @Test
    fun codec_decodesLegacyOutlineAsFocus() {
        // S-032 FR-A1: старые 3-элементные списки (без флага) всегда сужали.
        assertEquals(
            Screen.Outline("inbox.org", initialStartLine = 12, initialFocus = true),
            ScreenCodec.decode(arrayListOf("outline", "inbox.org", 12)),
        )
    }

    @Test
    fun codec_dropsOneShotReplaceFlagOfEditor() {
        // T-265 (S-044 FR-R4.4): одноразовый флаг автодиалога замены не
        // кодируется — после смерти процесса открывается обычный редактор.
        listOf(false, true).forEach { regex ->
            val screen = Screen.Editor(
                path = "inbox.org",
                initialStartLine = 15,
                initialReplaceRegex = regex,
            )
            assertEquals(
                arrayListOf<Any>("editor", "inbox.org", 15),
                ScreenCodec.encode(screen),
            )
            assertEquals(
                Screen.Editor("inbox.org", initialStartLine = 15),
                ScreenCodec.decode(ScreenCodec.encode(screen)),
            )
        }
    }

    @Test
    fun saver_restoresNullForEmptyStack() {
        assertNull(NavStateSaver.restore(emptyList<Any>()))
    }

    @Test
    fun codec_roundTripsFileVersions() {
        val screen = Screen.FileVersions("2026.org")

        assertEquals(listOf<Any>("file_versions", "2026.org"), ScreenCodec.encode(screen))
        assertEquals(screen, ScreenCodec.decode(ScreenCodec.encode(screen)))
    }

    @Test
    fun codec_roundTripsVersionView() {
        val screen = Screen.VersionView("2026.org", "deadbeefdeadbeef")

        assertEquals(
            listOf<Any>("version_view", "2026.org", "deadbeefdeadbeef"),
            ScreenCodec.encode(screen),
        )
        assertEquals(screen, ScreenCodec.decode(ScreenCodec.encode(screen)))
    }

    @Test
    fun codec_rejectsVersionViewWithoutHash() {
        assertNull(ScreenCodec.decode(arrayListOf("version_view", "2026.org")))
    }

    // --- Screen.Occur (S-041 FR-N1, AC-D1, T-239) ---------------------------

    @Test
    fun codec_roundTripsOccur() {
        assertEquals(listOf<Any>("occur"), ScreenCodec.encode(Screen.Occur))
        assertEquals(Screen.Occur, ScreenCodec.decode(ScreenCodec.encode(Screen.Occur)))
    }

    @Test
    fun saver_roundTripsOccurStack_jumpAndBack() {
        // occur → прыжок в источник: стек восстанавливается после смерти
        // процесса; снапшот результатов при этом пуст (реестр его не
        // персистит) — экран показывает «результаты недоступны».
        val state = NavState.of(Screen.Agenda)
            .push(Screen.Outline("home.org"))
            .push(Screen.Occur)
            .push(Screen.Outline("home.org", initialStartLine = 42))
            .push(Screen.Occur)
            .push(Screen.Editor("home.org", initialStartLine = 42))

        assertEquals(state, roundTrip(state))
    }

    // --- Screen.Clocktable (S-045 FR-C2.2, T-258) ----------------------------

    @Test
    fun codec_roundTripsClocktable() {
        assertEquals(listOf<Any>("clocktable"), ScreenCodec.encode(Screen.Clocktable))
        assertEquals(Screen.Clocktable, ScreenCodec.decode(ScreenCodec.encode(Screen.Clocktable)))
    }

    @Test
    fun saver_roundTripsClocktableStack() {
        // The report slot is never persisted: after process death the screen
        // restores with an empty slot and explains the state (FR-B8).
        val state = NavState.of(Screen.Agenda)
            .push(Screen.Outline("home.org"))
            .push(Screen.Clocktable)

        assertEquals(state, roundTrip(state))
    }
}
