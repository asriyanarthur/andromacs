package com.example.andromacs.core.keys

/**
 * Физическая/синтетическая клавиша без Android-зависимостей (S-060 FR-2):
 * маппинг `android.view.KeyEvent.keyCode` → [KeyCode] делает хост в `:app`
 * (T-327). Модификаторы схлопнуты по сторонам — семантика команд левый
 * Ctrl от правого не отличает.
 */
enum class KeyCode {
    A, B, C, D, E, F, G, H, I, J, K, L, M,
    N, O, P, Q, R, S, T, U, V, W, X, Y, Z,
    DIGIT0, DIGIT1, DIGIT2, DIGIT3, DIGIT4,
    DIGIT5, DIGIT6, DIGIT7, DIGIT8, DIGIT9,

    SPACE, ENTER, TAB, BACKSPACE, DELETE, ESCAPE,

    COMMA, PERIOD, SLASH, SEMICOLON, APOSTROPHE,
    LEFT_BRACKET, RIGHT_BRACKET, BACKSLASH, GRAVE, MINUS, EQUAL,

    ARROW_UP, ARROW_DOWN, ARROW_LEFT, ARROW_RIGHT,
    PAGE_UP, PAGE_DOWN, HOME, END,

    CTRL, ALT, SHIFT, META,

    /** Синтетика контекстных действий IME (`performContextMenuAction`). */
    CONTEXT_COPY, CONTEXT_PASTE, CONTEXT_SELECT_ALL, CONTEXT_SELECT_TEXT_MODE,
    ;

    val isModifier: Boolean
        get() = this == CTRL || this == ALT || this == SHIFT || this == META
}
