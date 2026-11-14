package com.example.andromacs.ui.navigation

/**
 * Что должен сделать единственный `BackHandler` (S-026 FR-3).
 *
 * Возможные исходы упорядочены по приоритету роутинга:
 * [CloseDrawer] → [HandledByScreen] → [Pop] → [ExitApp].
 */
enum class BackOutcome {

    /** Открыта панель слева — сначала закрыть её (S-020 FR-A5, M24). */
    CloseDrawer,

    /**
     * Верхний экран обработал «Назад» сам: editor показал диалог dirty-guard
     * или outline снял сужение (S-019 FR-7, M21). Остаёмся на месте.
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
 * @param drawerOpen открыта ли панель слева
 * @param editorDirty есть ли в редакторе несохранённые изменения
 * @param outlineNarrowingActive активно ли сужение в outline
 */
data class BackSignals(
    val drawerOpen: Boolean = false,
    val editorDirty: Boolean = false,
    val outlineNarrowingActive: Boolean = false,
)

/**
 * Чистая функция приоритета системной «Назад» (S-026 FR-3/§8).
 *
 * Порядок — как в текущем поведении приложения:
 * 1. открытая панель → [BackOutcome.CloseDrawer] (M24);
 * 2. контекстное действие верхнего экрана → [BackOutcome.HandledByScreen]:
 *    editor с несохранёнными изменениями, outline с активным сужением (M21);
 * 3. стек глубже одной цели → [BackOutcome.Pop];
 * 4. корень → [BackOutcome.ExitApp] (OQ-041).
 *
 * Проверяется JVM-тестом на всей матрице S-026 §8 — без Compose и Android.
 */
object BackRouting {

    fun route(state: NavState, signals: BackSignals = BackSignals()): BackOutcome {
        if (signals.drawerOpen) return BackOutcome.CloseDrawer

        when (state.top) {
            is Screen.Editor ->
                if (signals.editorDirty) return BackOutcome.HandledByScreen

            is Screen.Outline ->
                if (signals.outlineNarrowingActive) return BackOutcome.HandledByScreen

            else -> Unit
        }

        return if (state.canPop) BackOutcome.Pop else BackOutcome.ExitApp
    }
}
