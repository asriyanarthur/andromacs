package com.example.andromacs.feature.agenda

import androidx.compose.ui.input.key.Key

/**
 * Letter keys of the editable agenda (S-053 FR-2/FR-3, T-289).
 *
 * Emacs `org-agenda` semantics:
 * - `f` / `b` — `org-agenda-later` / `org-agenda-earlier`: move the displayed
 *   period one week forward/backward;
 * - `n` / `p` (and `C-n` / `C-p`) — next/previous agenda line;
 * - `t` — `org-agenda-todo` on the line at point.
 *
 * Separate from the editor's `EmacsKey`/`EmacsMotion`: the agenda navigates
 * weeks and rows, not characters.
 */
enum class AgendaKey(val logName: String) {
    NEXT_WEEK("next-week"),
    PREVIOUS_WEEK("previous-week"),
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
         * `f`/`b` — week ±1 (unmodified, as in org-agenda); `n`/`p` and
         * `C-f`/`C-b`/`C-n`/`C-p` — row step; `t` — TODO. Alt/Meta
         * combinations are never consumed (system/Latin input).
         */
        fun forHardwareKey(
            key: Key,
            ctrl: Boolean,
            alt: Boolean,
        ): AgendaKey? {
            if (alt) return null
            return when (key) {
                // Unmodified f/b shift the period (org-agenda-later/earlier);
                // with Ctrl they keep the familiar "move by one row" meaning.
                Key.F -> if (ctrl) NEXT_ROW else NEXT_WEEK
                Key.B -> if (ctrl) PREVIOUS_ROW else PREVIOUS_WEEK
                Key.N -> NEXT_ROW
                Key.P -> PREVIOUS_ROW
                Key.T -> if (ctrl) null else TODO
                else -> null
            }
        }
    }
}
