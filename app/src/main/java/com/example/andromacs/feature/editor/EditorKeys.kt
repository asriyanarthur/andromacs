package com.example.andromacs.feature.editor

import androidx.compose.ui.text.input.TextFieldValue
import com.example.andromacs.core.editor.EmacsMotion
import com.example.andromacs.core.keys.Binding
import com.example.andromacs.core.keys.Chord
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.core.keys.KeyMode
import com.example.andromacs.core.keys.Keymap
import com.example.andromacs.core.keys.Keymaps
import com.example.andromacs.core.keys.PrefixMap
import com.example.andromacs.feature.mx.MxCommands

/**
 * Клавиатурный слой редактора поверх общего Keymap (S-060 FR-7, T-330):
 * таблица `EmacsKeys.kt` и собственный `MetaPrefix` уступили место
 * биндингам режима [KeyMode.EDITOR] (страницы/isearch/C-g/M-x/M-s —
 * наследованный [Keymaps.root]).
 *
 * Имена команд — прежние журнальные `logName` (`ui.editor.emacs_key`,
 * S-047 FR-6); mark/kill-ring — константы реестра M-x (S-049, паритет
 * имён проверяет тест). `BasicTextField` остаётся владельцем ввода:
 * адаптер (`EditorScreen`) нормализует его key-события и коммиты в
 * `KeyInput`, KeyHostView здесь нет (FR-7).
 */

/** `C-l` — единственная команда редактора вне реестра M-x (S-057, T-309). */
internal const val EDITOR_CMD_RECENTER = "recenter-top-bottom"

/** Фундаментальные команды редактирования mc-режима вне реестра M-x
 *  (S-064 FR-3, T-363; паритет-whitelist, как движения EmacsMotion). */
internal const val EDITOR_CMD_DELETE_BACKWARD = "delete-backward-char"
internal const val EDITOR_CMD_DELETE_CHAR = "delete-char"
internal const val EDITOR_CMD_NEWLINE = "newline"

/**
 * Движения (S-047 FR-1) как биндинги EDITOR-режима; `logName`
 * `EmacsMotion.Command` — то же имя, что пишет журнал с T-267.
 * `C-v`/`M-v` не переопределяются: корневые
 * `scroll-up-command`/`scroll-down-command` — те же имена движений VM.
 */
private val MOTION_CHORDS: Map<Chord, EmacsMotion.Command> = linkedMapOf(
    Chord(KeyCode.F, ctrl = true) to EmacsMotion.Command.FORWARD_CHAR,
    Chord(KeyCode.B, ctrl = true) to EmacsMotion.Command.BACKWARD_CHAR,
    Chord(KeyCode.N, ctrl = true) to EmacsMotion.Command.NEXT_LINE,
    Chord(KeyCode.P, ctrl = true) to EmacsMotion.Command.PREVIOUS_LINE,
    Chord(KeyCode.A, ctrl = true) to EmacsMotion.Command.BEGINNING_OF_LINE,
    Chord(KeyCode.E, ctrl = true) to EmacsMotion.Command.END_OF_LINE,
    Chord(KeyCode.F, alt = true) to EmacsMotion.Command.FORWARD_WORD,
    Chord(KeyCode.B, alt = true) to EmacsMotion.Command.BACKWARD_WORD,
    // `M-<`/`M->` — Shift часть аккорда (FR-5); без Shift запятая/точка
    // не связаны, как и в прежней таблице (S-047 FR-3).
    Chord(KeyCode.COMMA, alt = true, shift = true) to EmacsMotion.Command.BEGINNING_OF_BUFFER,
    Chord(KeyCode.PERIOD, alt = true, shift = true) to EmacsMotion.Command.END_OF_BUFFER,
)

/**
 * Карта клавиш редактора (S-060 FR-7): режим EDITOR поверх root
 * (страницы/isearch/C-g/M-x и префиксы `C-x`/`M-s` — T-313). Без occur
 * (`occurAvailable = false`) наследованный `M-s` гасится — поверхность
 * не принимает префикс (паритет outline, T-329).
 */
internal fun editorKeymap(occurAvailable: Boolean): Keymap =
    Keymaps.mode(KeyMode.EDITOR).apply {
        MOTION_CHORDS.forEach { (chord, motion) ->
            bind(chord, Binding.Command(motion.logName))
        }
        bind(Chord(KeyCode.L, ctrl = true), Binding.Command(EDITOR_CMD_RECENTER))
        // T-388 (S-066 FR-3): Tab на заголовке — org-cycle; вне заголовка
        // диспетчер экрана сохраняет табличный/обычный ввод. Shift+Tab —
        // глобальный цикл (свернуть всё ↔ развернуть всё).
        bind(Chord(KeyCode.TAB), Binding.Command(MxCommands.ORG_CYCLE))
        bind(Chord(KeyCode.TAB, shift = true), Binding.Command(MxCommands.ORG_GLOBAL_CYCLE))
        // C-SPC: физическая Space и `2` (+Shift — US `@`), S-059 FR-2.
        bind(Chord(KeyCode.SPACE, ctrl = true), Binding.Command(MxCommands.SET_MARK_COMMAND))
        bind(Chord(KeyCode.DIGIT2, ctrl = true), Binding.Command(MxCommands.SET_MARK_COMMAND))
        bind(Chord(KeyCode.DIGIT2, ctrl = true, shift = true), Binding.Command(MxCommands.SET_MARK_COMMAND))
        bind(Chord(KeyCode.W, alt = true), Binding.Command(MxCommands.KILL_RING_SAVE))
        bind(Chord(KeyCode.Y, ctrl = true), Binding.Command(MxCommands.YANK))
        bind(Chord(KeyCode.Y, alt = true), Binding.Command(MxCommands.YANK_POP))
        // T-370 (dogfood M85 п.7): C-x C-s = save-buffer — взаимозаменяем с
        // кнопкой top bar и M-x (S-047 §3 фаза 2 закрыта запросом владельца).
        // Переопределяет пустой C-x-префикс root; прочие C-x — «undefined key».
        // T-388 (S-066 FR-4): `C-x n s` / `C-x n w` — те же команды, что M-x
        // org-narrow-to-subtree / widen (вложенный префикс `C-x n`).
        bind(
            Chord(KeyCode.X, ctrl = true),
            Binding.Prefix(
                PrefixMap(
                    id = Keymaps.PREFIX_C_X,
                    bindings = mapOf(
                        Chord(KeyCode.S, ctrl = true) to Binding.Command(MxCommands.SAVE_BUFFER),
                        Chord(KeyCode.N) to Binding.Prefix(
                            PrefixMap(
                                id = NARROW_PREFIX,
                                bindings = mapOf(
                                    Chord(KeyCode.S) to Binding.Command(MxCommands.ORG_NARROW_TO_SUBTREE),
                                    Chord(KeyCode.W) to Binding.Command(MxCommands.WIDEN),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )
        if (!occurAvailable) {
            bind(Chord(KeyCode.S, alt = true), Binding.Absorb)
        }
        // S-064 FR-3 (T-363): четыре биндинга multiple-cursors (P-009 §3.2).
        // `C-c` становится префиксом — hardware-copy Ctrl+C в редакторе
        // осознанно уступает Emacs-семантике (копирование — M-w, P-009 §3.2).
        bind(
            Chord(KeyCode.C, ctrl = true, shift = true),
            Binding.Prefix(
                PrefixMap(
                    id = "C-S-c",
                    bindings = mapOf(
                        Chord(KeyCode.C, ctrl = true, shift = true) to
                            Binding.Command(MxCommands.MC_EDIT_LINES),
                    ),
                ),
            ),
        )
        bind(Chord(KeyCode.PERIOD, ctrl = true, shift = true), Binding.Command(MxCommands.MC_MARK_NEXT))
        bind(Chord(KeyCode.COMMA, ctrl = true, shift = true), Binding.Command(MxCommands.MC_MARK_PREVIOUS))
        bind(
            Chord(KeyCode.C, ctrl = true),
            Binding.Prefix(
                PrefixMap(
                    id = "C-c",
                    bindings = mapOf(
                        Chord(KeyCode.COMMA, ctrl = true, shift = true) to
                            Binding.Command(MxCommands.MC_MARK_ALL),
                        // T-388 (S-066 FR-6): `C-c C-o` — org-open-at-point,
                        // клавиатурный двойник M-x (стандартная клавиша org).
                        Chord(KeyCode.O, ctrl = true) to
                            Binding.Command(MxCommands.ORG_OPEN_AT_POINT),
                    ),
                ),
            ),
        )
    }

/** id вложенного префикса `C-x n` (narrow/widen, T-388). */
private const val NARROW_PREFIX = "C-x n"

/**
 * Режим multiple-cursors (S-064 FR-3, T-363): потомок EDITOR. `C-g` —
 * двухступенчатый mc/keyboard-quit, `RET` — выход без вставки, `DEL`/`C-d`/
 * `C-j` — fan-out удаления/newline, `C-s`/`C-r` — Absorb (isearch несовместим).
 * Движения/`C-SPC`/`M-w`/`C-y`/`M-y` наследуются и получают fan-out-семантику
 * в VM (S-064 FR-7, T-364). Имена — журнальные `ui.editor.key command=…`.
 */
internal fun mcKeymap(occurAvailable: Boolean): Keymap =
    Keymaps.mode(KeyMode.MC, parent = editorKeymap(occurAvailable)).apply {
        bind(Chord(KeyCode.G, ctrl = true), Binding.Command(MxCommands.MC_KEYBOARD_QUIT))
        bind(Chord(KeyCode.ENTER), Binding.Command(MxCommands.MC_MODE))
        bind(Chord(KeyCode.BACKSPACE), Binding.Command(EDITOR_CMD_DELETE_BACKWARD))
        bind(Chord(KeyCode.D, ctrl = true), Binding.Command(EDITOR_CMD_DELETE_CHAR))
        bind(Chord(KeyCode.J, ctrl = true), Binding.Command(EDITOR_CMD_NEWLINE))
        bind(Chord(KeyCode.S, ctrl = true), Binding.Absorb)
        bind(Chord(KeyCode.R, ctrl = true), Binding.Absorb)
    }

/** Имя команды → движение VM (S-047; `null` — команда не движение). */
internal fun motionFor(name: String): EmacsMotion.Command? =
    EmacsMotion.Command.entries.firstOrNull { it.logName == name }

/**
 * The single character inserted at the cursor of [old] to produce
 * [new], or `null` when the change is anything else (S-047 FR-2/FR-2a,
 * T-268): multi-char insertions (autocorrect/swipe/clipboard),
 * deletions, replacements of a selection, composition input and
 * edits away from the cursor all pass through untouched.
 *
 * Чистая и без аллокаций (кроме проверок длин) — путь каждого нажатия.
 * Перенесена из `EmacsKeys.kt` без изменений (T-330).
 */
internal fun insertedChar(old: TextFieldValue, new: TextFieldValue): Char? {
    if (new.composition != null || old.composition != null) return null
    if (!old.selection.collapsed) return null
    if (new.text.length != old.text.length + 1) return null
    val at = old.selection.start
    if (at < 0 || at > old.text.length) return null
    if (!new.text.regionMatches(0, old.text, 0, at)) return null
    if (!new.text.regionMatches(at + 1, old.text, at, old.text.length - at)) return null
    return new.text[at]
}

/**
 * Single character that REPLACED the whole active selection of [old] to
 * produce [new] (M-4 review M85): IME commitText with a region replaces it,
 * so a chord commit in the Ctrl window (ЙЦУКЕН, OQ-S064-1) arrives as a
 * one-char region replacement, not an insertion. `null` for anything else.
 * Used ONLY inside the modifier window — ordinary region replacements
 * outside it keep the text flow.
 */
internal fun replacedRegionChar(old: TextFieldValue, new: TextFieldValue): Char? {
    if (new.composition != null || old.composition != null) return null
    if (old.selection.collapsed || !new.selection.collapsed) return null
    val s = minOf(old.selection.start, old.selection.end)
    val e = maxOf(old.selection.start, old.selection.end)
    if (new.text.length != old.text.length - (e - s) + 1) return null
    if (new.selection.start != s + 1) return null
    if (!new.text.regionMatches(0, old.text, 0, s)) return null
    if (!new.text.regionMatches(s + 1, old.text, e, old.text.length - e)) return null
    return new.text[s]
}
