package com.example.andromacs.feature.editor

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.example.andromacs.core.editor.EmacsMotion
import com.example.andromacs.core.keys.Chord
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.core.keys.KeyInput
import com.example.andromacs.core.keys.Keymaps
import com.example.andromacs.core.keys.Mods
import com.example.andromacs.core.keys.PendingPrefix
import com.example.andromacs.core.keys.Resolution
import com.example.andromacs.feature.mx.MxCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Карта клавиш EDITOR-режима и детектор одиночной вставки (S-060 FR-7,
 * T-330): миграция `EmacsKeysTest` — прежние таблицы `forChar`/
 * `forHardwareKey` покрыты резолвом Keymap (физические аккорды и коммиты
 * через позицию раскладки, Layouts).
 *
 * Сознательные изменения модели (против `forChar`, история T-330): аккорды
 * точные (`C-S-f`/`C-M-f` не псевдонимы `C-f` — паритет мигрированных
 * поверхностей T-328/T-329); коммит не несёт Shift-аккорд (`M-<` — только
 * key-событием, S-060 FR-4/FR-5).
 */
class EditorKeysTest {

    private val km = editorKeymap(occurAvailable = true)

    private fun key(key: KeyCode, ctrl: Boolean = false, alt: Boolean = false, shift: Boolean = false) =
        KeyInput.key(key, Mods(ctrl = ctrl, alt = alt, shift = shift))

    private fun commit(char: Char, ctrl: Boolean = false, alt: Boolean = false) =
        KeyInput.commit(char, Mods(ctrl = ctrl, alt = alt))

    private fun command(name: String) = Resolution.Command(name)

    // --- движения (S-047 FR-1) ----------------------------------------------

    @Test
    fun ctrlChordsResolveMotionsByRegistryNames() {
        assertEquals(command("forward-char"), km.resolve(key(KeyCode.F, ctrl = true)))
        assertEquals(command("backward-char"), km.resolve(key(KeyCode.B, ctrl = true)))
        assertEquals(command("next-line"), km.resolve(key(KeyCode.N, ctrl = true)))
        assertEquals(command("previous-line"), km.resolve(key(KeyCode.P, ctrl = true)))
        assertEquals(command("beginning-of-line"), km.resolve(key(KeyCode.A, ctrl = true)))
        assertEquals(command("end-of-line"), km.resolve(key(KeyCode.E, ctrl = true)))
    }

    @Test
    fun altChordsResolveWordMotionsAndBufferEdges() {
        assertEquals(command("forward-word"), km.resolve(key(KeyCode.F, alt = true)))
        assertEquals(command("backward-word"), km.resolve(key(KeyCode.B, alt = true)))
        assertEquals(command("beginning-of-buffer"), km.resolve(key(KeyCode.COMMA, alt = true, shift = true)))
        assertEquals(command("end-of-buffer"), km.resolve(key(KeyCode.PERIOD, alt = true, shift = true)))
        // Без Shift запятая/точка не связаны — как в прежней таблице.
        assertEquals(Resolution.Unbound, km.resolve(key(KeyCode.COMMA, alt = true)))
        assertEquals(Resolution.Unbound, km.resolve(key(KeyCode.PERIOD, alt = true)))
    }

    @Test
    fun pageChordsInheritRootAndMatchVmMotionNames() {
        // C-v/M-v — наследованный root; имя совпадает с logName движения VM —
        // диспетчер редактора листает документ тем же путём, что и раньше.
        assertEquals(command("scroll-up-command"), km.resolve(key(KeyCode.V, ctrl = true)))
        assertEquals(command("scroll-down-command"), km.resolve(key(KeyCode.V, alt = true)))
        assertEquals(EmacsMotion.Command.SCROLL_UP.logName, "scroll-up-command")
        assertEquals(EmacsMotion.Command.SCROLL_DOWN.logName, "scroll-down-command")
    }

    @Test
    fun motionNamesResolveBackToVmCommands() {
        assertEquals(EmacsMotion.Command.FORWARD_CHAR, motionFor("forward-char"))
        assertEquals(EmacsMotion.Command.BACKWARD_WORD, motionFor("backward-word"))
        assertEquals(EmacsMotion.Command.BEGINNING_OF_BUFFER, motionFor("beginning-of-buffer"))
        assertEquals(EmacsMotion.Command.SCROLL_UP, motionFor("scroll-up-command"))
        assertNull(motionFor("isearch-forward"))
        assertNull(motionFor("recenter-top-bottom"))
    }

    @Test
    fun layoutCommitResolvesByPosition() {
        // FR-4: нелатинский коммит переводится в позицию QWERTY — хорда
        // ЙЦУКЕН (спайк T-325): `а` на позиции F, `ы` на позиции S (C-s —
        // isearch наследованным root-биндингом).
        assertEquals(command("forward-char"), km.resolve(commit('а', ctrl = true)))
        assertEquals(command("isearch-forward"), km.resolve(commit('ы', ctrl = true)))
        assertEquals(command("recenter-top-bottom"), km.resolve(commit('д', ctrl = true)))
    }

    // --- экранные/прочие команды ----------------------------------------------

    @Test
    fun ctrlLResolvesRecenterOnlyWithCtrl() {
        assertEquals(command("recenter-top-bottom"), km.resolve(key(KeyCode.L, ctrl = true)))
        assertEquals(Resolution.Unbound, km.resolve(key(KeyCode.L)))
        assertEquals(Resolution.Unbound, km.resolve(key(KeyCode.L, alt = true)))
    }

    @Test
    fun altXResolvesPaletteRootBinding() {
        // M-x — корневой биндинг; журнал палитры — ui.mx.open (S-058 FR-4).
        assertEquals(command(Keymaps.CMD_MX), km.resolve(key(KeyCode.X, alt = true)))
        // C-x — корневой префикс (S-060 сценарий 4), не буква поля.
        assertTrue(km.resolve(key(KeyCode.X, ctrl = true)) is Resolution.Prefix)
    }

    @Test
    fun isearchAndQuitInheritRoot() {
        assertEquals(command(Keymaps.CMD_ISEARCH_FORWARD), km.resolve(key(KeyCode.S, ctrl = true)))
        assertEquals(command(Keymaps.CMD_ISEARCH_BACKWARD), km.resolve(key(KeyCode.R, ctrl = true)))
        assertEquals(command(Keymaps.CMD_KEYBOARD_QUIT), km.resolve(key(KeyCode.G, ctrl = true)))
    }

    @Test
    fun registryCommandNamesMatchMxCommands() {
        // AC-1 (T-330): имена mark/kill-ring — реестр M-x (S-049).
        assertEquals(command(MxCommands.SET_MARK_COMMAND), km.resolve(key(KeyCode.SPACE, ctrl = true)))
        assertEquals(command(MxCommands.KILL_RING_SAVE), km.resolve(key(KeyCode.W, alt = true)))
        assertEquals(command(MxCommands.YANK), km.resolve(key(KeyCode.Y, ctrl = true)))
        assertEquals(command(MxCommands.YANK_POP), km.resolve(key(KeyCode.Y, alt = true)))
        assertEquals(MxCommands.ISEARCH_FORWARD, Keymaps.CMD_ISEARCH_FORWARD)
        assertEquals(MxCommands.OCCUR, Keymaps.CMD_OCCUR)
    }

    @Test
    fun markKeysMapOnBothPaths() {
        // C-SPC: физическая Space, `2` и `@` (Shift+2, US) — S-059 FR-2.
        assertEquals(command(MxCommands.SET_MARK_COMMAND), km.resolve(key(KeyCode.SPACE, ctrl = true)))
        assertEquals(command(MxCommands.SET_MARK_COMMAND), km.resolve(key(KeyCode.DIGIT2, ctrl = true)))
        assertEquals(command(MxCommands.SET_MARK_COMMAND), km.resolve(key(KeyCode.DIGIT2, ctrl = true, shift = true)))
        // Коммит пробела с Ctrl — та же позиция (Layouts → SPACE).
        assertEquals(command(MxCommands.SET_MARK_COMMAND), km.resolve(commit(' ', ctrl = true)))
        // '@' коммитом не переводится (в раскладке нет позиции) — реальный
        // C-@ приходит физической `2` (паритет прежнего forHardwareKey).
        assertEquals(Resolution.Unbound, km.resolve(commit('@', ctrl = true)))
        assertEquals(Resolution.Unbound, km.resolve(key(KeyCode.SPACE)))
    }

    // --- незнакомые аккорды проходят в поле -----------------------------------

    @Test
    fun unboundChordsStayUnbound() {
        assertEquals(Resolution.Unbound, km.resolve(key(KeyCode.J, ctrl = true)))
        assertEquals(Resolution.Unbound, km.resolve(key(KeyCode.F)))
        assertEquals(Resolution.Unbound, km.resolve(commit('f')))
    }

    @Test
    fun bothModifiersIsExactChordNotCtrlWins() {
        // Модель FR-5: точные аккорды — `C-M-f` не псевдоним `C-f`
        // (прежде forChar давал Ctrl-приоритет; паритет T-328/T-329).
        assertEquals(Resolution.Unbound, km.resolve(key(KeyCode.F, ctrl = true, alt = true)))
        assertEquals(Resolution.Unbound, km.resolve(key(KeyCode.N, ctrl = true, alt = true)))
    }

    @Test
    fun loneModifierAndNulCharAreUnbound() {
        // Регресс T-317: одиночный модификатор (utf16CodePoint == 0) не
        // включает mark; адаптер не строит char-инпут для unicodeChar == 0.
        assertEquals(Resolution.Unbound, km.resolve(key(KeyCode.CTRL, ctrl = true)))
        assertEquals(Resolution.Unbound, km.resolve(key(KeyCode.SHIFT, shift = true)))
        assertEquals(Resolution.Unbound, km.resolve(commit('\u0000', ctrl = true)))
    }

    // --- префикс M-s (T-313, замена MetaPrefix) --------------------------------

    @Test
    fun metaSArmsPrefixAndOResolvesOccur() {
        val armed = km.resolve(key(KeyCode.S, alt = true))
        assertTrue(armed is Resolution.Prefix)
        val pending = PendingPrefix((armed as Resolution.Prefix).map, startedAtMs = 0L)
        assertEquals(command(Keymaps.CMD_OCCUR), km.resolve(key(KeyCode.O), pending, now = 1L))
        // ЙЦУКЕН: вторая клавиша — позиция `o` (`щ`) — occur (FR-4).
        assertEquals(command(Keymaps.CMD_OCCUR), km.resolve(commit('щ'), pending, now = 1L))
    }

    @Test
    fun metaSPrefixSwallowsUndefinedKey() {
        val armed = km.resolve(key(KeyCode.S, alt = true)) as Resolution.Prefix
        val pending = PendingPrefix(armed.map, startedAtMs = 0L)
        assertEquals(Resolution.Unbound, km.resolve(key(KeyCode.X), pending, now = 1L))
        // «undefined key»: префикс умирает, следующая клавиша обычная.
        assertEquals(Resolution.Unbound, km.resolve(key(KeyCode.X), now = 2L))
    }

    @Test
    fun metaSPrefixTimesOut() {
        val armed = km.resolve(key(KeyCode.S, alt = true)) as Resolution.Prefix
        val stale = PendingPrefix(armed.map, startedAtMs = 0L)
        assertEquals(Resolution.Unbound, km.resolve(key(KeyCode.O), stale, now = Keymaps.PREFIX_TIMEOUT_MS + 1L))
    }

    @Test
    fun ctrlGIsGlobalInsidePrefix() {
        // Keymap: C-g обходит префикс — keyboard-quit (прежде MetaPrefix
        // глотал её как «undefined key»; паритет Emacs/T-313).
        val armed = km.resolve(key(KeyCode.S, alt = true)) as Resolution.Prefix
        val pending = PendingPrefix(armed.map, startedAtMs = 0L)
        assertEquals(command(Keymaps.CMD_KEYBOARD_QUIT), km.resolve(key(KeyCode.G, ctrl = true), pending, now = 1L))
    }

    @Test
    fun withoutOccurMetaSIsAbsorbedNotArmed() {
        val noOccur = editorKeymap(occurAvailable = false)
        assertEquals(Resolution.Unbound, noOccur.resolve(key(KeyCode.S, alt = true)))
    }

    // --- префиксы `C-x n` и `C-c C-o` (T-388, S-066 FR-4/FR-6) ----------------

    @Test
    fun ctrlXNarrowPrefixResolvesNarrowAndWiden() {
        val cx = km.resolve(key(KeyCode.X, ctrl = true)) as Resolution.Prefix
        // `C-x C-s` stays where it was.
        assertEquals(
            command(MxCommands.SAVE_BUFFER),
            km.resolve(key(KeyCode.S, ctrl = true), PendingPrefix(cx.map, 0L), now = 1L),
        )
        val armed = km.resolve(key(KeyCode.N), PendingPrefix(cx.map, 0L), now = 1L)
        assertTrue(armed is Resolution.Prefix)
        val pending = PendingPrefix((armed as Resolution.Prefix).map, startedAtMs = 0L)
        assertEquals(command(MxCommands.ORG_NARROW_TO_SUBTREE), km.resolve(key(KeyCode.S), pending, now = 1L))
        assertEquals(command(MxCommands.WIDEN), km.resolve(key(KeyCode.W), pending, now = 1L))
        // A soft-keyboard commit resolves by layout position, like `M-s o` (ЙЦУКЕН `ц` = `w`).
        assertEquals(command(MxCommands.WIDEN), km.resolve(commit('ц'), pending, now = 1L))
        // «undefined key» inside `C-x n`.
        assertEquals(Resolution.Unbound, km.resolve(key(KeyCode.Z), pending, now = 1L))
    }

    @Test
    fun ctrlCCtrlOOpensTheLinkAtPoint() {
        val cc = km.resolve(key(KeyCode.C, ctrl = true)) as Resolution.Prefix
        assertEquals(
            command(MxCommands.ORG_OPEN_AT_POINT),
            km.resolve(key(KeyCode.O, ctrl = true), PendingPrefix(cc.map, 0L), now = 1L),
        )
        // `C-c C-<` (mark-all) stays where it was.
        assertEquals(
            command(MxCommands.MC_MARK_ALL),
            km.resolve(key(KeyCode.COMMA, ctrl = true, shift = true), PendingPrefix(cc.map, 0L), now = 1L),
        )
    }

    // --- insertedChar (перенос из EmacsKeysTest без изменений) ----------------

    private fun value(text: String, cursor: Int) = TextFieldValue(text, TextRange(cursor))

    @Test
    fun singleCharInsertionAtCursorIsDetected() {
        assertEquals('f', insertedChar(value("ab", 2), value("abf", 3)))
        assertEquals('f', insertedChar(value("ab", 0), value("fab", 1)))
        assertEquals('f', insertedChar(value("ab", 1), value("afb", 2)))
        assertEquals('x', insertedChar(value("", 0), value("x", 1)))
        assertEquals('<', insertedChar(value("ab", 1), value("a<b", 2)))
    }

    @Test
    fun multiCharInsertionPassesThrough() {
        assertNull(insertedChar(value("ab", 2), value("abfoo", 5)))
        assertNull(insertedChar(value("", 0), value("abc", 3)))
    }

    @Test
    fun deletionAndReplacementPassThrough() {
        assertNull(insertedChar(value("abc", 3), value("ab", 2)))
        assertNull(insertedChar(value("teh", 3), value("the ", 4)))
    }

    @Test
    fun selectionReplacementPassesThrough() {
        val old = TextFieldValue("abc", TextRange(0, 3))
        assertNull(insertedChar(old, value("x", 1)))
    }

    // --- replacedRegionChar (M-4 ревью M85, T-365) ---------------------------

    @Test
    fun singleCharRegionReplacementIsDetected() {
        // Коммит хорды в окне Ctrl с активным регионом: commitText заменяет
        // регион одним символом, курсор — за символом.
        val old = TextFieldValue("foo bar", TextRange(0, 3))
        assertEquals('Ю', replacedRegionChar(old, value("Ю bar", 1)))
        // Реверсивный регион — тот же детект.
        val rev = TextFieldValue("foo bar", TextRange(3, 0))
        assertEquals('Ю', replacedRegionChar(rev, value("Ю bar", 1)))
    }

    @Test
    fun regionReplacementOfOtherShapePassesThrough() {
        val old = TextFieldValue("foo bar", TextRange(0, 3))
        // Multi-char замена (автокоррекция региона) — не хорда.
        assertNull(replacedRegionChar(old, value("XY bar", 2)))
        // Удаление региона — не хорда.
        assertNull(replacedRegionChar(old, value(" bar", 0)))
        // Схлопнутый old — путь insertedChar, не этот детектор.
        assertNull(replacedRegionChar(value("foo bar", 3), value("fooX bar", 4)))
        // Курсор не за символом — не коммит.
        assertNull(replacedRegionChar(old, TextFieldValue("Ю bar", TextRange(0))))
    }

    @Test
    fun compositionPassesThrough() {
        val composing = TextFieldValue("ab", TextRange(2), composition = TextRange(1, 2))
        assertNull(insertedChar(composing, value("abc", 3)))
        val newComposing = TextFieldValue("abc", TextRange(3), composition = TextRange(2, 3))
        assertNull(insertedChar(value("ab", 2), newComposing))
    }

    @Test
    fun insertionAwayFromCursorPassesThrough() {
        assertNull(insertedChar(value("ab", 0), value("abf", 3)))
    }

    // --- T-370: C-x C-s = save-buffer (dogfood M85 п.7) -----------------------

    @Test
    fun ctrlXCtrlSResolvesSaveBufferInEditorAndMc() {
        val mc = mcKeymap(occurAvailable = true)
        for (map in listOf(km, mc)) {
            val first = map.resolve(key(KeyCode.X, ctrl = true))
            assertTrue("C-x — префикс", first is Resolution.Prefix)
            val pending = PendingPrefix((first as Resolution.Prefix).map, 0L)
            assertEquals(
                command(MxCommands.SAVE_BUFFER),
                map.resolve(key(KeyCode.S, ctrl = true), pending, now = 0L),
            )
            // Прочие C-x — «undefined key» (префикс умирает, T-313).
            val first2 = map.resolve(key(KeyCode.X, ctrl = true)) as Resolution.Prefix
            assertEquals(
                Resolution.Unbound,
                map.resolve(key(KeyCode.F, ctrl = true), PendingPrefix(first2.map, 0L), now = 0L),
            )
        }
    }

    @Test
    fun ctrlXCtrlSResolvesFromYtsukenCommits() {
        // ЙЦУКЕН в окне Ctrl: 'ч' → позиция X, 'ы' → позиция S (Layouts).
        val first = km.resolve(commit('ч', ctrl = true))
        assertTrue(first is Resolution.Prefix)
        val pending = PendingPrefix((first as Resolution.Prefix).map, 0L)
        assertEquals(
            command(MxCommands.SAVE_BUFFER),
            km.resolve(commit('ы', ctrl = true), pending, now = 0L),
        )
    }
}
