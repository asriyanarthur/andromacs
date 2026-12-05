package com.example.andromacs.feature.agenda

import androidx.compose.ui.input.key.Key

/**
 * Letter keys of the editable agenda (S-053 FR-2/FR-3, T-289).
 *
 * Emacs `org-agenda` semantics:
 * - `f` / `b` — `org-agenda-later` / `org-agenda-earlier`: move the displayed
 *   period one week forward/backward;
 * - `n` / `p` (and `C-n` / `C-p`) — next/previous agenda line;
 * - `t` — `org-agenda-todo` on the line at point;
 * - `RET` — `org-agenda-switch-to`: open the line at point (FR-11, T-293),
 *   exactly like a short tap;
 * - `C-l` — `recenter-top-bottom` (S-057, T-308): the line at point moves to
 *   center / top / bottom of the window, the cursor stays put.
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
    OPEN("ret"),

    /**
     * `C-l` — `recenter-top-bottom` (S-057, T-308): move the current line to
     * center / top / bottom of the window. The cursor does not move.
     */
    RECENTER("recenter"),
    ;

    companion object {

        /**
         * Maps a physical key + modifiers to a command (hardware path, like
         * S-047 FR-3): Android reports no `utf16CodePoint` while Ctrl is held,
         * so the Compose [Key] is the reliable source.
         *
         * `f`/`b` — week ±1 (unmodified, as in org-agenda); `n`/`p` and
         * `C-f`/`C-b`/`C-n`/`C-p` — row step; `t` — TODO; `RET`/`Enter` —
         * open the row (FR-11, T-293: `org-agenda-switch-to`, like a tap).
         * Alt/Meta combinations are never consumed (system/Latin input).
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
                // S-057: Emacs `recenter-top-bottom`, cursor stays put.
                Key.L -> if (ctrl) RECENTER else null
                // FR-11: Enter opens the row under the cursor, exactly like a
                // short tap. `C-Enter`/`M-Enter` stay unbound (no v1 command).
                Key.Enter, Key.NumPadEnter -> if (ctrl) null else OPEN
                else -> null
            }
        }

        /**
         * Normalizes a character committed by the software keyboard to the
         * command letter of its PHYSICAL QWERTY position (S-053 FR-10,
         * dogfood-ревизия 2026-12-03 ночи).
         *
         * The IME commits layout characters, not key codes: on the Russian
         * ЙЦУКЕН layout the f/b/n/p/t positions arrive as «а/и/т/з/е», and an
         * ASCII-only mapping silently dropped them — the week keys looked
         * dead on the owner's Unexpected Keyboard (verified on-device). The
         * agenda has no text input: every letter is a command bound to the
         * physical position, like org-agenda, so both layouts must work.
         * Unmapped characters pass through lowercased and stay inert.
         *
         * Enter (FR-11, T-293) is committed as `'\n'` (or `'\r'` from some
         * keyboards) and keeps that shape: [imeCommandChar] is an identity
         * map for whitespace-free commands, and `runImeText` reads the line
         * break as the `ret` command.
         */
        fun imeCommandChar(char: Char): Char = when (char) {
            '\n', '\r' -> '\n'
            else -> when (val lower = char.lowercaseChar()) {
                'а' -> 'f'
                'и' -> 'b'
                'т' -> 'n'
                'з' -> 'p'
                'е' -> 't'
                else -> lower
            }
        }
    }
}
