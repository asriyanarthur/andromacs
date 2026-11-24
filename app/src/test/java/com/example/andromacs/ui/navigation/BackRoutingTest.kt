package com.example.andromacs.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Матрица приоритета «Назад» S-026 §8 (FR-3, TC-2; ред. M54/S-041 FR-B7:
 * dirty-редактор при живом буфере → Pop без диалога, перехват только при
 * конфликте сохранения) + правая панель фильтров S-039 FR-C5 (T-219) + undo
 * повестки S-039 FR-C7 (T-224) + правая быстрая панель-меню outline S-038
 * FR-G3 ред. T-228 (M47):
 * панель фильтров > быстрая панель > drawer > экран (undo/конфликт/сужение) >
 * pop > exit.
 */
class BackRoutingTest {

    private fun state(root: Screen, vararg rest: Screen) =
        NavState(listOf(root) + rest)

    private fun topAfterPop(state: NavState): Screen = state.pop().top

    // §8, строка 1 — «Назад» при открытой панели закрывает её (M24).
    @Test
    fun drawerOpen_closesDrawerFirst() {
        val state = state(Screen.Agenda, Screen.Outline("inbox.org"), Screen.Editor("inbox.org"))

        assertEquals(
            BackOutcome.CloseDrawer,
            BackRouting.route(
                state,
                BackSignals(
                    drawerOpen = true,
                    editorDirty = true,
                    outlineNarrowingActive = true,
                ),
            ),
        )
    }

    // S-039 FR-C5 (M46): правая панель фильтров приоритетнее левого drawer,
    // контекста экрана, pop и выхода — даже когда открыто всё сразу.
    @Test
    fun filterPanelOpen_closesPanelBeforeEverything() {
        val state = state(Screen.Agenda, Screen.Outline("inbox.org"), Screen.Editor("inbox.org"))

        assertEquals(
            BackOutcome.CloseFilterPanel,
            BackRouting.route(
                state,
                BackSignals(
                    filterPanelOpen = true,
                    drawerOpen = true,
                    editorDirty = true,
                    outlineNarrowingActive = true,
                ),
            ),
        )
    }

    // S-039 US-62: «Назад» при открытой панели на домашней повестке закрывает
    // панель, а не выходит из приложения (S-022).
    @Test
    fun filterPanelOpen_onRootAgenda_closesPanelNotExit() {
        assertEquals(
            BackOutcome.CloseFilterPanel,
            BackRouting.route(NavState.of(Screen.Agenda), BackSignals(filterPanelOpen = true)),
        )
    }

    // Панель закрыта — приоритет снова у левого drawer (M24).
    @Test
    fun filterPanelClosed_drawerOpen_closesDrawer() {
        assertEquals(
            BackOutcome.CloseDrawer,
            BackRouting.route(
                NavState.of(Screen.Agenda),
                BackSignals(filterPanelOpen = false, drawerOpen = true),
            ),
        )
    }

    // Оба drawer закрыты на корне — выход (OQ-041), панель не перехватывает.
    @Test
    fun filterPanelClosed_onRootAgenda_exitsApp() {
        assertEquals(
            BackOutcome.ExitApp,
            BackRouting.route(NavState.of(Screen.Agenda), BackSignals(filterPanelOpen = false)),
        )
    }

    // Панель фильтров глобальна (не экранный сигнал): закрывается и при
    // верхнем экране выше повестки — стек не трогается.
    @Test
    fun filterPanelOpen_withDeepStack_doesNotPop() {
        val state = state(Screen.Agenda, Screen.Outline("inbox.org"))

        assertEquals(
            BackOutcome.CloseFilterPanel,
            BackRouting.route(state, BackSignals(filterPanelOpen = true)),
        )
        assertEquals(Screen.Outline("inbox.org"), state.top)
    }

    // §8, строка 2 — «Назад» на домашней повестке выходит из приложения.
    @Test
    fun homeAgenda_exitsApp() {
        assertEquals(
            BackOutcome.ExitApp,
            BackRouting.route(NavState.of(Screen.Agenda)),
        )
    }

    // §8, строка 11 — папка недоступна: корень «Файлы .org», «Назад» выходит.
    @Test
    fun homeFiles_exitsApp() {
        assertEquals(
            BackOutcome.ExitApp,
            BackRouting.route(NavState.of(Screen.Files)),
        )
    }

    // §8, строка 3 — повестка, открытая с экрана файлов, возвращает на него.
    @Test
    fun agendaOpenedFromFiles_returnsToFiles() {
        val state = state(Screen.Files, Screen.Agenda)

        assertEquals(BackOutcome.Pop, BackRouting.route(state))
        assertEquals(Screen.Files, topAfterPop(state))
    }

    @Test
    fun agendaOpenedFromFile_returnsToOutline() {
        val state = state(Screen.Agenda, Screen.Outline("inbox.org"), Screen.Agenda)

        assertEquals(BackOutcome.Pop, BackRouting.route(state))
        assertEquals(Screen.Outline("inbox.org"), topAfterPop(state))
    }

    // §8, строка 4 — outline с активным сужением: снять сужение, остаться (M21).
    @Test
    fun outlineWithNarrowing_isHandledByScreen() {
        val state = state(Screen.Agenda, Screen.Outline("inbox.org"))

        assertEquals(
            BackOutcome.HandledByScreen,
            BackRouting.route(state, BackSignals(outlineNarrowingActive = true)),
        )
    }

    // §8, строка 5 — outline без сужения: выйти из файла.
    @Test
    fun outlineWithoutNarrowing_popsToAgenda() {
        val state = state(Screen.Agenda, Screen.Outline("inbox.org"))

        assertEquals(BackOutcome.Pop, BackRouting.route(state))
        assertEquals(Screen.Agenda, topAfterPop(state))
    }

    // §8, строка 6 (ред. M54, S-041 FR-B7/T-238): editor с dirty — Pop БЕЗ
    // диалога выброса: буфер остаётся жив (Emacs bury-buffer), правки доступны
    // через панель; диалог сохранения/выброса — только при явном kill.
    @Test
    fun editorDirty_popsWithoutDialog_bufferStaysAlive() {
        val state = state(Screen.Agenda, Screen.Outline("inbox.org"), Screen.Editor("inbox.org"))

        assertEquals(
            BackOutcome.Pop,
            BackRouting.route(state, BackSignals(editorDirty = true)),
        )
        assertEquals(Screen.Outline("inbox.org"), topAfterPop(state))
    }

    // S-041 FR-N2 (T-238): неразрешённый конфликт сохранения (T-030) по-прежнему
    // удерживает «Назад» — диалог требует явного выбора, экран под ним не снимается.
    @Test
    fun editorSaveConflict_isHandledByScreen() {
        val state = state(Screen.Agenda, Screen.Outline("inbox.org"), Screen.Editor("inbox.org"))

        assertEquals(
            BackOutcome.HandledByScreen,
            BackRouting.route(state, BackSignals(editorSaveConflict = true)),
        )
    }

    // Приоритеты не меняются (S-041 FR-N2): панель выше конфликта редактора.
    @Test
    fun editorSaveConflict_drawerOpen_closesDrawerFirst() {
        val state = state(Screen.Agenda, Screen.Editor("inbox.org"))

        assertEquals(
            BackOutcome.CloseDrawer,
            BackRouting.route(
                state,
                BackSignals(drawerOpen = true, editorSaveConflict = true, editorDirty = true),
            ),
        )
    }

    // Dirty + конфликт: перехватывает именно конфликт (dirty сам по себе — нет).
    @Test
    fun editorDirtyAndConflict_isHandledByScreen() {
        val state = state(Screen.Agenda, Screen.Editor("inbox.org"))

        assertEquals(
            BackOutcome.HandledByScreen,
            BackRouting.route(
                state,
                BackSignals(editorDirty = true, editorSaveConflict = true),
            ),
        )
    }

    // §8, строка 7 — editor без dirty: назад в outline.
    @Test
    fun editorClean_popsToOutline() {
        val state = state(Screen.Agenda, Screen.Outline("inbox.org"), Screen.Editor("inbox.org"))

        assertEquals(BackOutcome.Pop, BackRouting.route(state))
        assertEquals(Screen.Outline("inbox.org"), topAfterPop(state))
    }

    // §8, строка 8 — поиск: назад на экран-источник (M22) — повестка.
    @Test
    fun searchFromAgenda_popsToAgenda() {
        val state = state(Screen.Agenda, Screen.Search(SearchOrigin.AGENDA))

        assertEquals(BackOutcome.Pop, BackRouting.route(state))
        assertEquals(Screen.Agenda, topAfterPop(state))
    }

    @Test
    fun searchFromFiles_popsToFiles() {
        val state = state(Screen.Files, Screen.Search(SearchOrigin.FILES))

        assertEquals(BackOutcome.Pop, BackRouting.route(state))
        assertEquals(Screen.Files, topAfterPop(state))
    }

    @Test
    fun searchFromFile_popsToOutline() {
        val state = state(
            Screen.Agenda,
            Screen.Outline("inbox.org"),
            Screen.Search(SearchOrigin.FILE, returnPath = "inbox.org"),
        )

        assertEquals(BackOutcome.Pop, BackRouting.route(state))
        assertEquals(Screen.Outline("inbox.org"), topAfterPop(state))
    }

    // §8, строка 9 — настройки: назад на предыдущий экран.
    @Test
    fun settings_popsToPrevious() {
        val state = state(Screen.Agenda, Screen.Files, Screen.Settings)

        assertEquals(BackOutcome.Pop, BackRouting.route(state))
        assertEquals(Screen.Files, topAfterPop(state))
    }

    @Test
    fun diagnostics_popsToPrevious() {
        val state = state(Screen.Agenda, Screen.Settings, Screen.Diagnostics)

        assertEquals(BackOutcome.Pop, BackRouting.route(state))
        assertEquals(Screen.Settings, topAfterPop(state))
    }

    @Test
    fun capture_popsToPrevious() {
        val state = state(Screen.Agenda, Screen.Files, Screen.Capture(session = 1))

        assertEquals(BackOutcome.Pop, BackRouting.route(state))
        assertEquals(Screen.Files, topAfterPop(state))
    }

    @Test
    fun captureTemplatesPropertiesRefileAndAgendaHelp_pop() {
        val screens = listOf(
            Screen.CaptureTemplates,
            Screen.Properties("inbox.org", startLine = 1, session = 1),
            Screen.Refile("inbox.org", startLine = 1, session = 1),
            Screen.AgendaHelp,
        )

        for (screen in screens) {
            val state = state(Screen.Agenda, screen)
            assertEquals(screen.toString(), BackOutcome.Pop, BackRouting.route(state))
            assertEquals(screen.toString(), Screen.Agenda, topAfterPop(state))
        }
    }

    // Контекстные сигналы не применяются к чужому верхнему экрану.
    @Test
    fun narrowingSignal_ignoredWhenTopIsNotOutline() {
        val state = state(Screen.Agenda, Screen.Files)

        assertEquals(
            BackOutcome.Pop,
            BackRouting.route(state, BackSignals(outlineNarrowingActive = true)),
        )
    }

    @Test
    fun dirtySignal_ignoredWhenTopIsNotEditor() {
        val state = state(Screen.Agenda, Screen.Outline("inbox.org"))

        assertEquals(
            BackOutcome.Pop,
            BackRouting.route(state, BackSignals(editorDirty = true)),
        )
    }

    @Test
    fun dirtySignalOnAgendaRoot_stillExitsApp() {
        assertEquals(
            BackOutcome.ExitApp,
            BackRouting.route(NavState.of(Screen.Agenda), BackSignals(editorDirty = true)),
        )
    }

    @Test
    fun drawerClosed_onRootAgenda_exitsApp() {
        assertEquals(
            BackOutcome.ExitApp,
            BackRouting.route(NavState.of(Screen.Agenda), BackSignals(drawerOpen = false)),
        )
    }

    // --- S-039 FR-C7 (T-224): undo запроса/фильтра повестки ----------------

    // Активный запрос/фильтр на домашней повестке: «Назад» обрабатывает экран
    // (undo), а не выход (S-022).
    @Test
    fun agendaUndoActive_onRootAgenda_isHandledByScreen() {
        assertEquals(
            BackOutcome.HandledByScreen,
            BackRouting.route(
                NavState.of(Screen.Agenda),
                BackSignals(agendaFilterUndoActive = true),
            ),
        )
    }

    // Undo приоритетнее pop: повестка поверх глубокого стека остаётся на месте.
    @Test
    fun agendaUndoActive_withDeepStack_isHandledByScreenNotPop() {
        val state = state(Screen.Agenda, Screen.Outline("inbox.org"), Screen.Agenda)

        assertEquals(
            BackOutcome.HandledByScreen,
            BackRouting.route(state, BackSignals(agendaFilterUndoActive = true)),
        )
        assertEquals(Screen.Agenda, state.top)
    }

    // Правая панель приоритетнее undo (FR-C5 → FR-C7).
    @Test
    fun filterPanelOpen_beatsAgendaUndo() {
        assertEquals(
            BackOutcome.CloseFilterPanel,
            BackRouting.route(
                NavState.of(Screen.Agenda),
                BackSignals(filterPanelOpen = true, agendaFilterUndoActive = true),
            ),
        )
    }

    // Левый drawer приоритетнее undo.
    @Test
    fun drawerOpen_beatsAgendaUndo() {
        assertEquals(
            BackOutcome.CloseDrawer,
            BackRouting.route(
                NavState.of(Screen.Agenda),
                BackSignals(drawerOpen = true, agendaFilterUndoActive = true),
            ),
        )
    }

    // Чистая повестка (undo не активен) — выход (OQ-041).
    @Test
    fun agendaUndoInactive_onRootAgenda_exitsApp() {
        assertEquals(
            BackOutcome.ExitApp,
            BackRouting.route(
                NavState.of(Screen.Agenda),
                BackSignals(agendaFilterUndoActive = false),
            ),
        )
    }

    // Сигнал undo не применяется к чужому верхнему экрану.
    @Test
    fun agendaUndoSignal_ignoredWhenTopIsNotAgenda() {
        val state = state(Screen.Agenda, Screen.Outline("inbox.org"))

        assertEquals(
            BackOutcome.Pop,
            BackRouting.route(state, BackSignals(agendaFilterUndoActive = true)),
        )
    }

    @Test
    fun agendaUndoSignal_onEditorTop_doesNotInterceptEditorContext() {
        val state = state(Screen.Agenda, Screen.Outline("inbox.org"), Screen.Editor("inbox.org"))

        // Конфликт сохранения удерживает «Назад» (ред. M54: dirty — уже нет).
        assertEquals(
            BackOutcome.HandledByScreen,
            BackRouting.route(
                state,
                BackSignals(agendaFilterUndoActive = true, editorSaveConflict = true),
            ),
        )
        // Dirty-буфер жив: «Назад» снимает экран без диалога (S-041 FR-B7),
        // undo повестки не мешает.
        assertEquals(
            BackOutcome.Pop,
            BackRouting.route(
                state,
                BackSignals(agendaFilterUndoActive = true, editorDirty = true),
            ),
        )
        // Без контекста редактор снимается со стека.
        assertEquals(
            BackOutcome.Pop,
            BackRouting.route(state, BackSignals(agendaFilterUndoActive = true)),
        )
    }

    // --- S-038 FR-G3 ред. T-228 (M47): правая быстрая панель-меню outline ----

    // Матрица «всё открыто»: быстрая панель приоритетнее левого drawer,
    // контекста экрана (pending/narrowing), pop и выхода.
    @Test
    fun quickPanelOpen_closesPanelBeforeDrawerContextPopExit() {
        val state = state(Screen.Agenda, Screen.Outline("inbox.org"))

        assertEquals(
            BackOutcome.CloseQuickPanel,
            BackRouting.route(
                state,
                BackSignals(
                    outlineQuickPanelOpen = true,
                    drawerOpen = true,
                    outlineNarrowingActive = true,
                ),
            ),
        )
    }

    // Панель фильтров повестки выше быстрой панели (приоритет FR-C5 → FR-G3);
    // одновременно они не открыты — панели разных экранов.
    @Test
    fun filterPanelOpen_beatsQuickPanel() {
        assertEquals(
            BackOutcome.CloseFilterPanel,
            BackRouting.route(
                NavState.of(Screen.Outline("inbox.org")),
                BackSignals(filterPanelOpen = true, outlineQuickPanelOpen = true),
            ),
        )
    }

    // «Назад» при открытой панели на корне outline закрывает панель, а не
    // выходит из приложения (S-022-паттерн filterPanelOpen_onRootAgenda).
    @Test
    fun quickPanelOpen_onRootOutline_closesPanelNotExit() {
        assertEquals(
            BackOutcome.CloseQuickPanel,
            BackRouting.route(
                NavState.of(Screen.Outline("inbox.org")),
                BackSignals(outlineQuickPanelOpen = true),
            ),
        )
    }

    // Панель приоритетнее сужения/pending (guard экрана не тронут).
    @Test
    fun quickPanelOpen_beatsOutlineNarrowing() {
        val state = state(Screen.Agenda, Screen.Outline("inbox.org"))

        assertEquals(
            BackOutcome.CloseQuickPanel,
            BackRouting.route(
                state,
                BackSignals(outlineQuickPanelOpen = true, outlineNarrowingActive = true),
            ),
        )
    }

    // Панель глобальна как hoisted-флаг (скоупинг на outline делает AppRoot):
    // закрывается и при глубоком стеке — стек не трогается.
    @Test
    fun quickPanelOpen_withDeepStack_doesNotPop() {
        val state = state(Screen.Agenda, Screen.Outline("inbox.org"))

        assertEquals(
            BackOutcome.CloseQuickPanel,
            BackRouting.route(state, BackSignals(outlineQuickPanelOpen = true)),
        )
        assertEquals(Screen.Outline("inbox.org"), state.top)
    }

    // Панель закрыта — обычный приоритет: сужение обрабатывает экран.
    @Test
    fun quickPanelClosed_outlineWithNarrowing_isHandledByScreen() {
        val state = state(Screen.Agenda, Screen.Outline("inbox.org"))

        assertEquals(
            BackOutcome.HandledByScreen,
            BackRouting.route(
                state,
                BackSignals(outlineQuickPanelOpen = false, outlineNarrowingActive = true),
            ),
        )
    }

    // Панель закрыта — приоритет снова у левого drawer (M24).
    @Test
    fun quickPanelClosed_drawerOpen_closesDrawer() {
        assertEquals(
            BackOutcome.CloseDrawer,
            BackRouting.route(
                NavState.of(Screen.Outline("inbox.org")),
                BackSignals(outlineQuickPanelOpen = false, drawerOpen = true),
            ),
        )
    }

    // Панель закрыта, контекста нет — обычный pop/exit.
    @Test
    fun quickPanelClosed_onRootOutline_exitsApp() {
        assertEquals(
            BackOutcome.ExitApp,
            BackRouting.route(
                NavState.of(Screen.Outline("inbox.org")),
                BackSignals(outlineQuickPanelOpen = false),
            ),
        )
    }

    // --- S-043 FR-5 (T-254): inplace-панель «Найти» (outline/occur/editor) ----

    // Панель поиска приоритетнее контекста экрана (сужение/undo/конфликт),
    // pop и выхода — «Назад» закрывает её первой среди контекстных действий.
    @Test
    fun findPanelOpen_closesPanelBeforeContextPopExit() {
        val state = state(Screen.Agenda, Screen.Outline("inbox.org"))

        assertEquals(
            BackOutcome.CloseFindPanel,
            BackRouting.route(
                state,
                BackSignals(findPanelOpen = true, outlineNarrowingActive = true),
            ),
        )
        assertEquals(Screen.Outline("inbox.org"), state.top)
    }

    // Overlay-панели рисуются поверх поиска и закрываются первыми (матрица
    // S-026 §8: drawer первый среди overlay): drawer > find.
    @Test
    fun drawerOpen_beatsFindPanel() {
        assertEquals(
            BackOutcome.CloseDrawer,
            BackRouting.route(
                NavState.of(Screen.Outline("inbox.org")),
                BackSignals(drawerOpen = true, findPanelOpen = true),
            ),
        )
    }

    @Test
    fun quickPanelOpen_beatsFindPanel() {
        assertEquals(
            BackOutcome.CloseQuickPanel,
            BackRouting.route(
                NavState.of(Screen.Outline("inbox.org")),
                BackSignals(outlineQuickPanelOpen = true, findPanelOpen = true),
            ),
        )
    }

    @Test
    fun filterPanelOpen_beatsFindPanel() {
        assertEquals(
            BackOutcome.CloseFilterPanel,
            BackRouting.route(
                NavState.of(Screen.Outline("inbox.org")),
                BackSignals(filterPanelOpen = true, findPanelOpen = true),
            ),
        )
    }

    // «Назад» при открытой панели на корне outline закрывает панель, а не
    // выходит из приложения (S-022-паттерн quickPanelOpen_onRootOutline).
    @Test
    fun findPanelOpen_onRootOutline_closesPanelNotExit() {
        assertEquals(
            BackOutcome.CloseFindPanel,
            BackRouting.route(
                NavState.of(Screen.Outline("inbox.org")),
                BackSignals(findPanelOpen = true),
            ),
        )
    }

    // Панель поиска выше сужения: первый «Назад» — панель, второй — сужение.
    @Test
    fun findPanelOpen_beatsOutlineNarrowing() {
        val state = state(Screen.Agenda, Screen.Outline("inbox.org"))

        assertEquals(
            BackOutcome.CloseFindPanel,
            BackRouting.route(
                state,
                BackSignals(findPanelOpen = true, outlineNarrowingActive = true),
            ),
        )
        assertEquals(
            BackOutcome.HandledByScreen,
            BackRouting.route(
                state,
                BackSignals(findPanelOpen = false, outlineNarrowingActive = true),
            ),
        )
    }

    // Панель поиска выше конфликта сохранения редактора.
    @Test
    fun findPanelOpen_beatsEditorSaveConflict() {
        val state = state(Screen.Agenda, Screen.Editor("inbox.org"))

        assertEquals(
            BackOutcome.CloseFindPanel,
            BackRouting.route(
                state,
                BackSignals(findPanelOpen = true, editorSaveConflict = true),
            ),
        )
    }

    // Панель закрыта — обычный приоритет: сужение обрабатывает экран.
    @Test
    fun findPanelClosed_outlineWithNarrowing_isHandledByScreen() {
        val state = state(Screen.Agenda, Screen.Outline("inbox.org"))

        assertEquals(
            BackOutcome.HandledByScreen,
            BackRouting.route(
                state,
                BackSignals(findPanelOpen = false, outlineNarrowingActive = true),
            ),
        )
    }

    // Панель закрыта, контекста нет — обычный pop/exit.
    @Test
    fun findPanelClosed_onRootOutline_exitsApp() {
        assertEquals(
            BackOutcome.ExitApp,
            BackRouting.route(
                NavState.of(Screen.Outline("inbox.org")),
                BackSignals(findPanelOpen = false),
            ),
        )
    }
}
