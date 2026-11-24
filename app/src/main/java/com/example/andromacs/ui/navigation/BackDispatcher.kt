package com.example.andromacs.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Контекст верхнего экрана для диспетчера «Назад» (S-026 FR-3, T-146).
 *
 * Экраны с собственным контекстным «Назад» (editor — dirty-диалог, outline —
 * снятие сужения) регистрируют здесь:
 * - [active] — обработает ли экран «Назад» сам ([BackSignals.editorDirty],
 *   [BackSignals.outlineNarrowingActive]);
 * - [requestBack] — что вызвать, если [BackRouting] решил
 *   [BackOutcome.HandledByScreen].
 *
 * Сам `BackHandler` живёт только в корневой композиции: экран больше не
 * перехватывает системную кнопку, а отдаёт диспетчеру контекст (ADR-0019).
 */
@Stable
class ScreenBackGuard {

    /** `true` — у экрана есть контекстное действие «Назад». */
    var active by mutableStateOf(false)

    /** Действие «Назад», если диспетчер оставил нажатие экрану. */
    var requestBack: () -> Unit = {}
}

/**
 * Единственный обработчик системной «Назад» (S-026 FR-3, ADR-0019).
 *
 * Приоритет — чистая функция [BackRouting]: правая панель фильтров (S-039) →
 * правая быстрая панель-меню outline (S-038 ред. T-228) → файловая панель →
 * inplace-панель «Найти» (S-043 ред. T-254) → контекст экрана → pop → выход.
 * Выход не перехватывается: при [BackOutcome.ExitApp] обработчик выключен, и
 * «Назад» уходит системе (OQ-041).
 */
@Composable
fun NavigationBackHandler(
    navState: NavState,
    signals: BackSignals,
    onCloseDrawer: () -> Unit,
    onHandledByScreen: (Screen) -> Unit,
    onPop: () -> Unit,
    /** Закрыть правую панель фильтров повестки (S-039 FR-C5). */
    onCloseFilterPanel: () -> Unit = {},
    /** Закрыть правую быструю панель-меню outline (S-038 FR-G3 ред. T-228). */
    onCloseQuickPanel: () -> Unit = {},
    /** Закрыть inplace-панель «Найти» (S-043 FR-5, T-254). */
    onCloseFindPanel: () -> Unit = {},
) {
    val outcome = BackRouting.route(navState, signals)
    BackHandler(enabled = outcome != BackOutcome.ExitApp) {
        when (outcome) {
            BackOutcome.CloseFilterPanel -> onCloseFilterPanel()
            BackOutcome.CloseQuickPanel -> onCloseQuickPanel()
            BackOutcome.CloseDrawer -> onCloseDrawer()
            BackOutcome.CloseFindPanel -> onCloseFindPanel()
            BackOutcome.HandledByScreen -> onHandledByScreen(navState.top)
            BackOutcome.Pop -> onPop()
            // Обработчик в этом состоянии выключен (см. enabled выше).
            BackOutcome.ExitApp -> Unit
        }
    }
}
