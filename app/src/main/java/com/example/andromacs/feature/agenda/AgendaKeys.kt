package com.example.andromacs.feature.agenda

import androidx.compose.ui.input.key.Key

/**
 * Letter keys of the editable agenda (S-053 FR-2/FR-3, T-289).
 *
 * Emacs `org-agenda` moves with `f`/`b` (and `n`/`p`) and switches the TODO
 * state of the current line with `t`. The mapping is intentionally tiny and
 * separate from the editor's `EmacsKey`/`EmacsMotion`: the agenda navigates
 * rows, not characters.
 */
enum class AgendaKey(val logName: String) {
    NEXT_ROW("next-row"),
    PREVIOUS_ROW("previous-row"),
    TODO("org-todo"),
    ;

    companion object {

        /**
         * Maps a physical key + modifiers to a command (hardware path, like
         * S-047 FR-3): Android reports no `utf16CodePoint` while Ctrl is held,
         * so the Compose [Key] is the reliable source.
         *
         * `f`/`C-f`/`n` — forward, `b`/`C-b`/`p` — backward, `t` — TODO.
         * Alt/Meta combinations are never consumed (system/Latin input).
         */
        fun forHardwareKey(
            key: Key,
            ctrl: Boolean,
            alt: Boolean,
        ): AgendaKey? {
            if (alt) return null
            return when (key) {
                Key.F, Key.N -> NEXT_ROW
                Key.B, Key.P -> PREVIOUS_ROW
                Key.T -> if (ctrl) null else TODO
                else -> null
            }
        }
    }
}
