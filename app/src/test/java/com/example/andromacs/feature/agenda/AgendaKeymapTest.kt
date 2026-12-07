package com.example.andromacs.feature.agenda

import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.core.keys.KeyInput
import com.example.andromacs.core.keys.Keymaps
import com.example.andromacs.core.keys.Mods
import com.example.andromacs.core.keys.Resolution
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Карта клавиш повестки (S-060, T-328): контракт бывших таблиц
 * AgendaKey/ListKey (S-053/S-058/S-059) в биндингах Keymap; покрывает
 * удалённый AgendaKeysTest и ListKey-секцию ListCursorTest.
 */
class AgendaKeymapTest {

    private val map = agendaKeymap()

    private fun command(
        key: KeyCode,
        ctrl: Boolean = false,
        alt: Boolean = false,
        shift: Boolean = false,
    ): String? = (map.resolve(KeyInput.key(key, Mods(ctrl, alt, shift))) as? Resolution.Command)?.name

    private fun imeCommand(char: Char): String? =
        (map.resolve(KeyInput.commit(char)) as? Resolution.Command)?.name

    @Test
    fun orgAgendaWeekAndRowKeys() {
        assertEquals("next-week", command(KeyCode.F))
        assertEquals("previous-week", command(KeyCode.B))
        assertEquals("next-row", command(KeyCode.N))
        assertEquals("previous-row", command(KeyCode.P))
        // Ctrl keeps the "one row" alias (S-053 FR-2).
        assertEquals("next-row", command(KeyCode.F, ctrl = true))
        assertEquals("previous-row", command(KeyCode.B, ctrl = true))
        assertEquals("next-row", command(KeyCode.N, ctrl = true))
        assertEquals("previous-row", command(KeyCode.P, ctrl = true))
    }

    @Test
    fun todoRetAndRecenter() {
        assertEquals("org-todo", command(KeyCode.T))
        // `C-t` is a different (non-v1) command.
        assertEquals(null, command(KeyCode.T, ctrl = true))
        assertEquals("ret", command(KeyCode.ENTER))
        assertEquals("recenter", command(KeyCode.L, ctrl = true))
        assertEquals(null, command(KeyCode.L))
    }

    @Test
    fun markEdgesCopyAndPagesInheritFromRoot() {
        assertEquals("set-mark-command", command(KeyCode.SPACE, ctrl = true))
        // C-2 = C-@ — аппаратная альтернатива C-SPC (S-059).
        assertEquals("set-mark-command", command(KeyCode.DIGIT2, ctrl = true))
        assertEquals("beginning-of-buffer", command(KeyCode.COMMA, alt = true, shift = true))
        assertEquals("end-of-buffer", command(KeyCode.PERIOD, alt = true, shift = true))
        assertEquals("kill-ring-save", command(KeyCode.W, alt = true))
        // Страницы/isearch/C-g/M-x — из общего root (S-058/S-060).
        assertEquals("scroll-up-command", command(KeyCode.V, ctrl = true))
        assertEquals("scroll-down-command", command(KeyCode.V, alt = true))
        assertEquals("isearch-forward", command(KeyCode.S, ctrl = true))
        assertEquals("isearch-backward", command(KeyCode.R, ctrl = true))
        assertEquals("keyboard-quit", command(KeyCode.G, ctrl = true))
        assertEquals(Keymaps.CMD_MX, command(KeyCode.X, alt = true))
    }

    @Test
    fun cyrillicCommitsResolveLikeTheirQwertyPositions() {
        // Догфуд-ревизия 2026-12-03: ЙЦУКЕН на позициях f/b/n/p/t — те же
        // команды; теперь — через Layouts (спайк T-325: окно DOWN→коммит→UP).
        assertEquals("next-week", imeCommand('а'))
        assertEquals("previous-week", imeCommand('и'))
        assertEquals("next-row", imeCommand('т'))
        assertEquals("previous-row", imeCommand('з'))
        assertEquals("org-todo", imeCommand('е'))
        assertEquals("ret", map.resolve(KeyInput.key(KeyCode.ENTER)).let { (it as? Resolution.Command)?.name })
    }

    @Test
    fun metaSIsAbsorbedAndLegacyImeAliasesStay() {
        // M-s повестке не принадлежал (T-313 — outline/редактор): гасим
        // наследованный биндинг root, поведение не добавляем.
        assertTrue(map.resolve(KeyInput.key(KeyCode.S, Mods(alt = true))) is Resolution.Unbound)
        // Аппаратные голые пробел/w/g — инертны, как раньше.
        assertEquals(null, command(KeyCode.SPACE))
        assertEquals(null, command(KeyCode.W))
        assertEquals(null, command(KeyCode.G))
        // Легаси-псевдонимы живут ТОЛЬКО в IME-слое (T-328): коммиты простых
        // клавиатур, key-события с metaState их не видят.
        val ime = agendaImeKeymap()
        assertEquals(
            "ime-set-mark",
            (ime.resolve(KeyInput.commit(' ')) as? Resolution.Command)?.name,
        )
        assertEquals(
            "ime-kill-ring-save",
            (ime.resolve(KeyInput.commit('w')) as? Resolution.Command)?.name,
        )
        assertEquals(
            "ime-keyboard-quit",
            (ime.resolve(KeyInput.commit('g')) as? Resolution.Command)?.name,
        )
    }

    @Test
    fun unboundKeysStayNull() {
        assertEquals(null, command(KeyCode.X))
        assertEquals(null, command(KeyCode.Z))
        assertEquals(null, command(KeyCode.K))
    }
}
