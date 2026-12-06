package com.example.andromacs.feature.editor

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.input.TextFieldValue
import com.example.andromacs.core.editor.EmacsMotion

/**
 * The 16 Emacs key commands of the editor (S-047 FR-1, T-268; S-057 adds
 * `C-l`): 12 point motions executed by the VM plus 4 screen-level commands
 * (isearch through the find panel, keyboard-quit, recenter-top-bottom).
 *
 * [logName] is the `ui.editor.emacs_key` journal value; [motion] is the VM
 * command (`null` for screen-level commands).
 */
enum class EmacsKey(val logName: String, val motion: EmacsMotion.Command?) {
    FORWARD_CHAR("forward-char", EmacsMotion.Command.FORWARD_CHAR),
    BACKWARD_CHAR("backward-char", EmacsMotion.Command.BACKWARD_CHAR),
    NEXT_LINE("next-line", EmacsMotion.Command.NEXT_LINE),
    PREVIOUS_LINE("previous-line", EmacsMotion.Command.PREVIOUS_LINE),
    BEGINNING_OF_LINE("beginning-of-line", EmacsMotion.Command.BEGINNING_OF_LINE),
    END_OF_LINE("end-of-line", EmacsMotion.Command.END_OF_LINE),
    FORWARD_WORD("forward-word", EmacsMotion.Command.FORWARD_WORD),
    BACKWARD_WORD("backward-word", EmacsMotion.Command.BACKWARD_WORD),
    SCROLL_UP("scroll-up-command", EmacsMotion.Command.SCROLL_UP),
    SCROLL_DOWN("scroll-down-command", EmacsMotion.Command.SCROLL_DOWN),
    BEGINNING_OF_BUFFER("beginning-of-buffer", EmacsMotion.Command.BEGINNING_OF_BUFFER),
    END_OF_BUFFER("end-of-buffer", EmacsMotion.Command.END_OF_BUFFER),
    ISEARCH_FORWARD("isearch-forward", null),
    ISEARCH_BACKWARD("isearch-backward", null),
    KEYBOARD_QUIT("keyboard-quit", null),

    /**
     * `C-l` — `recenter-top-bottom` (S-057, T-309): put the visual line at
     * point to center / top / bottom of the window. Point does not move.
     */
    RECENTER("recenter-top-bottom", null),

    /**
     * `C-SPC` (`C-@` alias) — `set-mark-command` (S-059 FR-2, T-314): mark =
     * point; the following motions extend the region.
     */
    SET_MARK("set-mark-command", null),

    /** `M-w` — `kill-ring-save` (S-059 FR-4, T-314): region → clipboard + ring. */
    KILL_RING_SAVE("kill-ring-save", null),

    /** `C-y` — `yank` (S-059 FR-5, T-314): insert the ring head at point. */
    YANK("yank", null),

    /** `M-y` — `yank-pop` (S-059 FR-6, T-314): replace the last yank with an older one. */
    YANK_POP("yank-pop", null),

    /** `M-x` — `execute-extended-command` (S-058 FR-4, T-310): opens the palette. */
    MX("execute-extended-command", null),
    ;

    companion object {
        /**
         * Maps a typed character + modifiers to a command (S-047 FR-2/FR-3):
         * `Ctrl` → `C-<char>`, `Alt`/Meta → `M-<char>`; case-insensitive.
         * With both modifiers active `Ctrl` wins (only it is consumed).
         * `null` — the character is not bound (the input passes through).
         */
        fun forChar(char: Char, ctrl: Boolean, alt: Boolean): EmacsKey? {
            val lower = char.lowercaseChar()
            return if (ctrl) {
                when (lower) {
                    'f' -> FORWARD_CHAR
                    'b' -> BACKWARD_CHAR
                    'n' -> NEXT_LINE
                    'p' -> PREVIOUS_LINE
                    'a' -> BEGINNING_OF_LINE
                    'e' -> END_OF_LINE
                    'v' -> SCROLL_UP
                    's' -> ISEARCH_FORWARD
                    'r' -> ISEARCH_BACKWARD
                    'g' -> KEYBOARD_QUIT
                    'l' -> RECENTER
                    'y' -> YANK
                    // C-SPC: on Android/Compose the space key reports `' '` with
                    // Ctrl held; `C-@` (Emacs' alias of the same command, S-059
                    // FR-2) arrives as the `'@'` character. НЕ маппим NUL:
                    // модификатор, нажатый ОТДЕЛЬНО (Ctrl/Shift/Alt без буквы),
                    // тоже приходит сюда с `utf16CodePoint == 0` — так одиночный
                    // Ctrl включал mark (регресс, круг 2 T-317). Физический
                    // `C-@`/`C-2` ловится в [forHardwareKey] по `Key.Two`.
                    ' ', '@' -> SET_MARK
                    else -> null
                }
            } else if (alt) {
                when (lower) {
                    'f' -> FORWARD_WORD
                    'b' -> BACKWARD_WORD
                    'v' -> SCROLL_DOWN
                    '<' -> BEGINNING_OF_BUFFER
                    '>' -> END_OF_BUFFER
                    'w' -> KILL_RING_SAVE
                    'y' -> YANK_POP
                    'x' -> MX
                    else -> null
                }
            } else {
                null
            }
        }

        /**
         * Hardware path (S-047 FR-3): maps the **physical** key (Compose [Key])
         * + modifiers, like Emacs binds key events rather than characters.
         * Android's `utf16CodePoint` is 0 while Ctrl is held, so the character
         * mapping of [forChar] cannot serve the hardware path; [shift] selects
         * `M-<`/`M->` on the comma/period keys (US layout; the screen also
         * falls back to [forChar] for layouts that emit `<`/`>` directly).
         */
        fun forHardwareKey(key: Key, shift: Boolean, ctrl: Boolean, alt: Boolean): EmacsKey? =
            if (ctrl) {
                when (key) {
                    Key.F -> FORWARD_CHAR
                    Key.B -> BACKWARD_CHAR
                    Key.N -> NEXT_LINE
                    Key.P -> PREVIOUS_LINE
                    Key.A -> BEGINNING_OF_LINE
                    Key.E -> END_OF_LINE
                    Key.V -> SCROLL_UP
                    Key.S -> ISEARCH_FORWARD
                    Key.R -> ISEARCH_BACKWARD
                    Key.G -> KEYBOARD_QUIT
                    Key.L -> RECENTER
                    Key.Y -> YANK
                    // Ctrl+Space / Ctrl+2 (US `@`) — `C-SPC`/`C-@` (S-059 FR-2).
                    Key.Spacebar, Key.Two -> SET_MARK
                    else -> null
                }
            } else if (alt) {
                when {
                    key == Key.F -> FORWARD_WORD
                    key == Key.B -> BACKWARD_WORD
                    key == Key.V -> SCROLL_DOWN
                    key == Key.Comma && shift -> BEGINNING_OF_BUFFER
                    key == Key.Period && shift -> END_OF_BUFFER
                    key == Key.W -> KILL_RING_SAVE
                    key == Key.Y -> YANK_POP
                    key == Key.X -> MX
                    else -> null
                }
            } else {
                null
            }

        /**
         * The single character inserted at the cursor of [old] to produce
         * [new], or `null` when the change is anything else (S-047 FR-2/FR-2a,
         * T-268): multi-char insertions (autocorrect/swipe/clipboard),
         * deletions, replacements of a selection, composition input and
         * edits away from the cursor all pass through untouched.
         *
         * Pure and allocation-free apart from the length checks — this runs
         * on the keystroke path.
         */
        fun insertedChar(old: TextFieldValue, new: TextFieldValue): Char? {
            if (new.composition != null || old.composition != null) return null
            if (!old.selection.collapsed) return null
            if (new.text.length != old.text.length + 1) return null
            val at = old.selection.start
            if (at < 0 || at > old.text.length) return null
            if (!new.text.regionMatches(0, old.text, 0, at)) return null
            if (!new.text.regionMatches(at + 1, old.text, at, old.text.length - at)) return null
            return new.text[at]
        }
    }
}
