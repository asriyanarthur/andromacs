package com.example.andromacs.ui.navigation

/**
 * Переходы между целями, которые раньше были экранными флагами `MainActivity`
 * (S-026). Чистые функции над [NavState] — тестируются на JVM.
 */

/**
 * Пункт «Повестка» в панели (S-022 FR-B2, матрица S-026 §8).
 *
 * - повторный вызов при `top == Agenda` — no-op (никаких дублей в стеке);
 * - открытый поиск снимается (прежний флаг `searching = false`), после чего
 *   действует правило по новому верхнему экрану;
 * - повестка поверх открытого файла (Outline/Editor) — «Назад» возвращает в
 *   файл (`agendaBack = FILE`);
 * - повестка поверх экрана файлов — «Назад» возвращает на «Файлы .org»
 *   (M24: «повестка, открытая с экрана файлов → экран файлов»);
 * - иначе повестка просто становится верхушкой стека.
 */
internal fun NavState.openAgenda(): NavState {
    var state = this
    while (state.canPop && state.top is Screen.Search) state = state.pop()
    if (state.top is Screen.Agenda) return state
    return state.push(Screen.Agenda)
}
