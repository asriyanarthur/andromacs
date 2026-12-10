package com.example.andromacs.feature.occur

import com.example.andromacs.core.keys.Binding
import com.example.andromacs.core.keys.Chord
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.core.keys.KeyInput
import com.example.andromacs.core.keys.KeyMode
import com.example.andromacs.core.keys.Keymap
import com.example.andromacs.core.keys.Keymaps
import com.example.andromacs.core.keys.Mods
import com.example.andromacs.core.keys.PendingPrefix
import com.example.andromacs.core.keys.Resolution
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S-065 FR-1/FR-3, TC-3 (T-367): резолв режима OCCUR_EDIT и read-only OCCUR.
 * Голые символы в edit — НЕ команды (self-insert через hook несвязанного
 * ввода), движения-хорды наследуются, `C-c C-c`/`C-c C-k` — выходы, прочие
 * хорды — Unbound (ред. F-7). Read-only: `e` — вход, `C-c C-c` — прыжок,
 * `C-c C-k` — «undefined key» (префикс умирает, T-313).
 */
class OccurEditKeysTest {

    private val readOnly = occurKeymap()
    private val edit = occurEditKeymap()

    private fun command(name: String) = Resolution.Command(name)

    private fun prefixOf(map: Keymap, input: KeyInput): PendingPrefix {
        val resolution = map.resolve(input)
        assertTrue("ожидался префикс, было $resolution", resolution is Resolution.Prefix)
        return PendingPrefix((resolution as Resolution.Prefix).map, 0L)
    }

    // --- режим и наследование ------------------------------------------------

    @Test
    fun editModeIsRootChild_notOccurChild() {
        assertEquals(KeyMode.OCCUR_EDIT, edit.mode)
        // Голые n/p/e/r — текст (Unbound → self-insert hook), НЕ движения.
        assertEquals(Resolution.Unbound, edit.resolve(KeyInput.key(KeyCode.N)))
        assertEquals(Resolution.Unbound, edit.resolve(KeyInput.key(KeyCode.P)))
        assertEquals(Resolution.Unbound, edit.resolve(KeyInput.key(KeyCode.E)))
        assertEquals(Resolution.Unbound, edit.resolve(KeyInput.key(KeyCode.R)))
        // Коммиты голых символов (UK) — тоже текст.
        assertEquals(Resolution.Unbound, edit.resolve(KeyInput.commit('n')))
        assertEquals(Resolution.Unbound, edit.resolve(KeyInput.commit('т')))
        assertEquals(Resolution.Unbound, edit.resolve(KeyInput.commit('A')))
        assertEquals(Resolution.Unbound, edit.resolve(KeyInput.commit(' ')))
        assertEquals(Resolution.Unbound, edit.resolve(KeyInput.commit('5')))
    }

    @Test
    fun motionChordsAreInherited() {
        assertEquals(command("forward-char"), edit.resolve(KeyInput.key(KeyCode.F, Mods(ctrl = true))))
        assertEquals(command("backward-char"), edit.resolve(KeyInput.key(KeyCode.B, Mods(ctrl = true))))
        assertEquals(command("next-line"), edit.resolve(KeyInput.key(KeyCode.N, Mods(ctrl = true))))
        assertEquals(command("previous-line"), edit.resolve(KeyInput.key(KeyCode.P, Mods(ctrl = true))))
        assertEquals(command("beginning-of-line"), edit.resolve(KeyInput.key(KeyCode.A, Mods(ctrl = true))))
        assertEquals(command("end-of-line"), edit.resolve(KeyInput.key(KeyCode.E, Mods(ctrl = true))))
        assertEquals(command("forward-word"), edit.resolve(KeyInput.key(KeyCode.F, Mods(alt = true))))
        assertEquals(command("backward-word"), edit.resolve(KeyInput.key(KeyCode.B, Mods(alt = true))))
        assertEquals(
            command("beginning-of-buffer"),
            edit.resolve(KeyInput.key(KeyCode.COMMA, Mods(alt = true, shift = true))),
        )
        assertEquals(
            command("end-of-buffer"),
            edit.resolve(KeyInput.key(KeyCode.PERIOD, Mods(alt = true, shift = true))),
        )
        // Страницы/isearch/C-g/M-x — от root.
        assertEquals(command(Keymaps.CMD_SCROLL_UP), edit.resolve(KeyInput.key(KeyCode.V, Mods(ctrl = true))))
        assertEquals(command(Keymaps.CMD_SCROLL_DOWN), edit.resolve(KeyInput.key(KeyCode.V, Mods(alt = true))))
        assertEquals(command(Keymaps.CMD_ISEARCH_FORWARD), edit.resolve(KeyInput.key(KeyCode.S, Mods(ctrl = true))))
        assertEquals(command(Keymaps.CMD_ISEARCH_BACKWARD), edit.resolve(KeyInput.key(KeyCode.R, Mods(ctrl = true))))
        assertEquals(command(Keymaps.CMD_KEYBOARD_QUIT), edit.resolve(KeyInput.key(KeyCode.G, Mods(ctrl = true))))
        assertEquals(command(Keymaps.CMD_MX), edit.resolve(KeyInput.key(KeyCode.X, Mods(alt = true))))
    }

    @Test
    fun markAndCopyAreBound() {
        assertEquals(command("set-mark-command"), edit.resolve(KeyInput.key(KeyCode.SPACE, Mods(ctrl = true))))
        assertEquals(command("set-mark-command"), edit.resolve(KeyInput.key(KeyCode.DIGIT2, Mods(ctrl = true))))
        assertEquals(command("kill-ring-save"), edit.resolve(KeyInput.key(KeyCode.W, Mods(alt = true))))
    }

    // --- выходы и ввод -------------------------------------------------------

    @Test
    fun ctrlCPrefixResolvesCeaseAndAbort() {
        val pending = prefixOf(edit, KeyInput.key(KeyCode.C, Mods(ctrl = true)))
        assertEquals(
            command(OCCUR_CMD_CEASE_EDIT),
            edit.resolve(KeyInput.key(KeyCode.C, Mods(ctrl = true)), pending, now = 0L),
        )
        val pending2 = prefixOf(edit, KeyInput.key(KeyCode.C, Mods(ctrl = true)))
        assertEquals(
            command(OCCUR_CMD_ABORT_EDIT),
            edit.resolve(KeyInput.key(KeyCode.K, Mods(ctrl = true)), pending2, now = 0L),
        )
        // ЙЦУКЕН-коммиты в окне Ctrl (спайк T-361): 'с' → C, 'л' → K.
        val pending3 = prefixOf(edit, KeyInput.commit('с', Mods(ctrl = true)))
        assertEquals(
            command(OCCUR_CMD_CEASE_EDIT),
            edit.resolve(KeyInput.commit('с', Mods(ctrl = true)), pending3, now = 0L),
        )
    }

    @Test
    fun retIsNewlineTruncation_delIsDeleteBackward() {
        assertEquals(command("newline"), edit.resolve(KeyInput.key(KeyCode.ENTER)))
        // Коммит '\n' экранных клавиатур (T-293) — тот же newline.
        assertEquals(command("newline"), edit.resolve(KeyInput.commit('\n')))
        assertEquals(command("delete-backward-char"), edit.resolve(KeyInput.key(KeyCode.BACKSPACE)))
    }

    @Test
    fun otherChordsAreUnbound() {
        // Ред. F-7: C-k/C-y/C-w/M-d/C-//Delete и т.п. не биндятся.
        assertEquals(Resolution.Unbound, edit.resolve(KeyInput.key(KeyCode.K, Mods(ctrl = true))))
        assertEquals(Resolution.Unbound, edit.resolve(KeyInput.key(KeyCode.Y, Mods(ctrl = true))))
        assertEquals(Resolution.Unbound, edit.resolve(KeyInput.key(KeyCode.W, Mods(ctrl = true))))
        assertEquals(Resolution.Unbound, edit.resolve(KeyInput.key(KeyCode.D, Mods(alt = true))))
        assertEquals(Resolution.Unbound, edit.resolve(KeyInput.key(KeyCode.SLASH, Mods(ctrl = true))))
        assertEquals(Resolution.Unbound, edit.resolve(KeyInput.key(KeyCode.DELETE)))
        assertEquals(Resolution.Unbound, edit.resolve(KeyInput.key(KeyCode.D, Mods(ctrl = true))))
        assertEquals(Resolution.Unbound, edit.resolve(KeyInput.key(KeyCode.J, Mods(ctrl = true))))
        // M-s поглощён (паритет read-only occur).
        assertEquals(Resolution.Unbound, edit.resolve(KeyInput.key(KeyCode.S, Mods(alt = true))))
    }

    @Test
    fun ctrlGInsidePrefixStillQuits() {
        // C-g глобален и обходит префикс (Keymap.resolveChord).
        val pending = prefixOf(edit, KeyInput.key(KeyCode.C, Mods(ctrl = true)))
        assertEquals(
            command(Keymaps.CMD_KEYBOARD_QUIT),
            edit.resolve(KeyInput.key(KeyCode.G, Mods(ctrl = true)), pending, now = 0L),
        )
    }

    // --- read-only OCCUR -----------------------------------------------------

    @Test
    fun readOnly_eEntersEditMode() {
        assertEquals(command(OCCUR_CMD_EDIT_MODE), readOnly.resolve(KeyInput.key(KeyCode.E)))
        assertEquals(command(OCCUR_CMD_EDIT_MODE), readOnly.resolve(KeyInput.commit('e')))
    }

    @Test
    fun readOnly_ctrlCCtrlCJumps_ctrlCUndefinedKeyDies() {
        val pending = prefixOf(readOnly, KeyInput.key(KeyCode.C, Mods(ctrl = true)))
        assertEquals(
            command(OCCUR_CMD_GOTO_OCCURRENCE),
            readOnly.resolve(KeyInput.key(KeyCode.C, Mods(ctrl = true)), pending, now = 0L),
        )
        // C-c C-k в read-only — «undefined key» (префикс умирает, T-313).
        val pending2 = prefixOf(readOnly, KeyInput.key(KeyCode.C, Mods(ctrl = true)))
        assertEquals(
            Resolution.Unbound,
            readOnly.resolve(KeyInput.key(KeyCode.K, Mods(ctrl = true)), pending2, now = 0L),
        )
    }

    @Test
    fun readOnlyPreviousBindingsUntouched() {
        // Регресс S-061/S-059: голые n/p — движения, RET — прыжок.
        assertEquals(command("next-line"), readOnly.resolve(KeyInput.key(KeyCode.N)))
        assertEquals(command("previous-line"), readOnly.resolve(KeyInput.key(KeyCode.P)))
        assertEquals(command("ret"), readOnly.resolve(KeyInput.key(KeyCode.ENTER)))
        assertEquals(command("set-mark-command"), readOnly.resolve(KeyInput.key(KeyCode.SPACE, Mods(ctrl = true))))
        assertEquals(command("kill-ring-save"), readOnly.resolve(KeyInput.key(KeyCode.W, Mods(alt = true))))
        assertEquals(Resolution.Unbound, readOnly.resolve(KeyInput.key(KeyCode.S, Mods(alt = true))))
    }

    // --- selfInsertChar (фильтр голых символов, FR-3) -------------------------

    @Test
    fun selfInsertChar_bareCommitsAndKeys() {
        assertEquals('n', selfInsertChar(KeyInput.commit('n')))
        assertEquals('т', selfInsertChar(KeyInput.commit('т')))
        assertEquals('A', selfInsertChar(KeyInput.commit('A')))
        assertEquals(' ', selfInsertChar(KeyInput.commit(' ')))
        assertEquals('n', selfInsertChar(KeyInput.key(KeyCode.N)))
        assertEquals('N', selfInsertChar(KeyInput.key(KeyCode.N, Mods(shift = true))))
        assertEquals('>', selfInsertChar(KeyInput.key(KeyCode.PERIOD, Mods(shift = true))))
        assertEquals('5', selfInsertChar(KeyInput.key(KeyCode.DIGIT5)))
    }

    @Test
    fun selfInsertChar_modifierKeysAreNotText() {
        assertNull(selfInsertChar(KeyInput.commit('n', Mods(ctrl = true))))
        assertNull(selfInsertChar(KeyInput.commit('л', Mods(ctrl = true))))
        assertNull(selfInsertChar(KeyInput.key(KeyCode.N, Mods(alt = true))))
        assertNull(selfInsertChar(KeyInput.key(KeyCode.N, Mods(ctrl = true))))
        assertNull(selfInsertChar(KeyInput.key(KeyCode.N, Mods(meta = true))))
        assertNull(selfInsertChar(KeyInput.key(KeyCode.ENTER)))
        assertNull(selfInsertChar(KeyInput.key(KeyCode.BACKSPACE)))
        assertNull(selfInsertChar(KeyInput.key(KeyCode.ARROW_LEFT)))
        assertNull(selfInsertChar(KeyInput.key(KeyCode.TAB)))
    }

    // --- мутационный контроль ------------------------------------------------

    @Test
    fun mutation_bareNBoundAsCommandIsCaught() {
        // Мутация: голый N в edit-карте связан командой (регресс self-insert).
        val mutated = occurEditKeymap().apply {
            bind(Chord(KeyCode.N), Binding.Command("next-line"))
        }
        assertEquals(Resolution.Unbound, edit.resolve(KeyInput.key(KeyCode.N)))
        assertTrue(
            "мутация должна ломать self-insert голого n",
            mutated.resolve(KeyInput.key(KeyCode.N)) is Resolution.Command,
        )
    }

    @Test
    fun mutation_ceaseUnboundIsCaught() {
        // Мутация: C-c C-c не связан — страж ловит потерю выхода.
        val mutated = Keymaps.mode(KeyMode.OCCUR_EDIT)
        val pending = prefixOf(edit, KeyInput.key(KeyCode.C, Mods(ctrl = true)))
        assertEquals(
            command(OCCUR_CMD_CEASE_EDIT),
            edit.resolve(KeyInput.key(KeyCode.C, Mods(ctrl = true)), pending, now = 0L),
        )
        assertTrue(
            mutated.resolve(KeyInput.key(KeyCode.C, Mods(ctrl = true))) is Resolution.Unbound,
        )
    }
}