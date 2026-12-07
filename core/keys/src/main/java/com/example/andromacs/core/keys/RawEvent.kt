package com.example.andromacs.core.keys

/** Что хост подаёт в нормализатор (T-327 адаптирует Android-события к этому). */
enum class KeyAction { DOWN, UP }

/** Идентификаторы `android.R.id.*` контекстных действий IME. */
enum class ContextActionId { COPY, PASTE, SELECT_ALL, SELECT_TEXT_MODE, UNKNOWN }

/**
 * Сырые события одного окна ввода — все каналы Android (S-060 FR-1):
 * key DOWN/UP, `commitText`, `deleteSurroundingText`,
 * `performContextMenuAction`.
 */
sealed interface RawEvent {

    /** Key-событие (аппаратная клавиатура или `InputConnection.sendKeyEvent`
     *  экранной — Unexpected Keyboard шлёт хорды латиницы именно так,
     *  спайк T-325: `DOWN Ctrl(meta) → DOWN F(meta) → UP → UP`). */
    data class KeyEvent(
        val key: KeyCode,
        val action: KeyAction,
        val mods: Mods,
        val repeat: Int = 0,
        val source: InputSource = InputSource.HARDWARE,
    ) : RawEvent

    /** `commitText` — буква без модификатора или нелатинская хорда
     *  (ЙЦУКЕН: коммит приходит ВНУТРИ окна модификатора, спайк T-325). */
    data class Commit(val text: CharSequence) : RawEvent

    /** `deleteSurroundingText` — Backspace/Delete. */
    data class DeleteSurrounding(val beforeLength: Int, val afterLength: Int) : RawEvent

    /** `performContextMenuAction`. */
    data class ContextAction(val id: ContextActionId) : RawEvent
}
