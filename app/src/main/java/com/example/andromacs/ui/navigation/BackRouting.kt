package com.example.andromacs.ui.navigation

/**
 * Что должен сделать единственный `BackHandler` (S-026 FR-3).
 *
 * Возможные исходы упорядочены по приоритету роутинга:
 * [CloseFilterPanel] → [CloseQuickPanel] → [CloseDrawer] → [CloseFindPanel] →
 * [HandledByScreen] → [Pop] → [ExitApp].
 */
enum class BackOutcome {

    /**
     * Открыта правая панель фильтров повестки — сначала закрыть её
     * (S-039 FR-C5, M46): «Назад» не выходит из приложения и не трогает стек.
     */
    CloseFilterPanel,

    /**
     * Открыта правая быстрая панель-меню outline — сначала закрыть её
     * (S-038 FR-G3 ред. T-228, M47): приоритет после панели фильтров и до
     * левого drawer/контекста экрана (панели разных экранов, одновременно
     * не открыты).
     */
    CloseQuickPanel,

    /** Открыта панель слева — сначала закрыть её (S-020 FR-A5, M24). */
    CloseDrawer,

    /**
     * Открыта inplace-панель «Найти» (outline/occur/editor) — сначала закрыть
     * её (S-043 FR-5, T-254): приоритет выше контекста экрана (сужение/undo/
     * конфликт) и навигации, но ниже overlay-панелей (drawer/quick/filter),
     * которые рисуются ПОВЕРХ панели поиска и закрываются первыми (матрица
     * S-026 §8: drawer остаётся первым среди overlay). «Назад» не снимает
     * экран и не трогает стек, пока панель открыта.
     */
    CloseFindPanel,

    /**
     * Верхний экран обработал «Назад» сам: editor удерживает неразрешённый
     * диалог конфликта сохранения (T-030; dirty-диалог убран — S-041 FR-B7,
     * ред. M54), outline снял сужение (S-019 FR-7, M21) или повестка отменила
     * активный запрос/фильтр (S-039 FR-C7, M46). Остаёмся на месте.
     */
    HandledByScreen,

    /** Снять верхнюю цель стека. */
    Pop,

    /** Стек в корне и экран ничего не перехватил — выход из приложения (OQ-041). */
    ExitApp,
}

/**
 * Данные о текущем контексте «Назад» (не Compose-объекты, S-026 FR-3).
 *
 * @param filterPanelOpen открыта ли правая панель фильтров повестки (S-039)
 * @param outlineQuickPanelOpen открыта ли правая быстрая панель-меню outline
 *   (S-038 FR-G3 ред. T-228); AppRoot скоупит сигнал `top is Screen.Outline`
 * @param drawerOpen открыта ли панель слева
 * @param editorDirty есть ли в редакторе несохранённые изменения.
 *   **S-041 FR-B7 (ред. M54, T-238): dirty БОЛЬШЕ НЕ перехватывает «Назад»** —
 *   буфер остаётся жив (Emacs bury-buffer), правки доступны через панель;
 *   диалог выброса — только при явном kill. Сигнал сохранён в матрице для
 *   документации, роутинг его игнорирует.
 * @param editorSaveConflict открыт ли неразрешённый диалог конфликта
 *   сохранения редактора (T-030): «Назад» не снимает экран под диалогом —
 *   требуется явный выбор (S-041 FR-N2, T-238)
 * @param outlineNarrowingActive активно ли сужение в outline
 * @param agendaFilterUndoActive активен ли запрос/фильтр повестки — «Назад»
 *   отменяет его (S-039 FR-C7, T-224)
 * @param findPanelOpen открыта ли inplace-панель «Найти» верхнего буферного
 *   экрана (outline/occur/editor) — «Назад» закрывает её первой среди
 *   контекстных действий (S-043 FR-5, T-254). AppRoot скоупит сигнал верхним
 *   экраном (паттерн outlineQuickPanelOpen): hoisted-флаг переживает навигацию,
 *   чужие экраны «Назад» не перехватываются.
 */
data class BackSignals(
    val filterPanelOpen: Boolean = false,
    val outlineQuickPanelOpen: Boolean = false,
    val drawerOpen: Boolean = false,
    val editorDirty: Boolean = false,
    val editorSaveConflict: Boolean = false,
    val outlineNarrowingActive: Boolean = false,
    val agendaFilterUndoActive: Boolean = false,
    val findPanelOpen: Boolean = false,
)

/**
 * Чистая функция приоритета системной «Назад» (S-026 FR-3/§8).
 *
 * Порядок — как в текущем поведении приложения:
 * 1. открытая правая панель фильтров → [BackOutcome.CloseFilterPanel] (M46);
 * 2. открытая правая быстрая панель-меню outline → [BackOutcome.CloseQuickPanel]
 *    (S-038 FR-G3 ред. T-228, M47; сигнал скоуплен AppRoot на верхний outline);
 * 3. открытая панель слева → [BackOutcome.CloseDrawer] (M24);
 * 4. открытая inplace-панель «Найти» → [BackOutcome.CloseFindPanel]
 *    (S-043 FR-5, T-254; сигнал скоуплен AppRoot на верхний outline/occur/editor;
 *    ниже overlay-панелей, выше контекста экрана и навигации);
 * 5. контекстное действие верхнего экрана → [BackOutcome.HandledByScreen]:
 *    editor с неразрешённым конфликтом сохранения (T-030; dirty при живом
 *    буфере БОЛЬШЕ НЕ перехватывает «Назад» — S-041 FR-B7, ред. M54),
 *    outline с активным сужением (M21), повестка с активным запросом/фильтром
 *    — undo (S-039 FR-C7, M46);
 * 6. стек глубже одной цели → [BackOutcome.Pop];
 * 7. корень → [BackOutcome.ExitApp] (OQ-041).
 *
 * Проверяется JVM-тестом на всей матрице S-026 §8 (ред. M54: строка
 * dirty-редактора — Pop без диалога) — без Compose и Android.
 */
object BackRouting {

    fun route(state: NavState, signals: BackSignals = BackSignals()): BackOutcome {
        if (signals.filterPanelOpen) return BackOutcome.CloseFilterPanel
        if (signals.outlineQuickPanelOpen) return BackOutcome.CloseQuickPanel
        if (signals.drawerOpen) return BackOutcome.CloseDrawer
        if (signals.findPanelOpen) return BackOutcome.CloseFindPanel

        when (state.top) {
            is Screen.Editor ->
                // S-041 FR-B7 (T-238): dirty-буфер жив — «Назад» снимает экран
                // без диалога выброса; перехват только при конфликте сохранения.
                if (signals.editorSaveConflict) return BackOutcome.HandledByScreen

            is Screen.Outline ->
                if (signals.outlineNarrowingActive) return BackOutcome.HandledByScreen

            is Screen.Agenda ->
                if (signals.agendaFilterUndoActive) return BackOutcome.HandledByScreen

            else -> Unit
        }

        return if (state.canPop) BackOutcome.Pop else BackOutcome.ExitApp
    }
}
