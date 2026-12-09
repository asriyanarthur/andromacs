package com.example.andromacs.feature.agenda

import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.core.keys.KeyInput
import com.example.andromacs.core.keys.Keymaps
import com.example.andromacs.core.keys.Mods
import com.example.andromacs.core.keys.PendingPrefix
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
    fun orgAgendaWeekAndMotionKeys() {
        assertEquals("next-week", command(KeyCode.F))
        assertEquals("previous-week", command(KeyCode.B))
        // S-061 (T-352): n/p — строка буфера, C-f/C-b — символ.
        assertEquals("next-line", command(KeyCode.N))
        assertEquals("previous-line", command(KeyCode.P))
        assertEquals("forward-char", command(KeyCode.F, ctrl = true))
        assertEquals("backward-char", command(KeyCode.B, ctrl = true))
        assertEquals("next-line", command(KeyCode.N, ctrl = true))
        assertEquals("previous-line", command(KeyCode.P, ctrl = true))
        assertEquals("beginning-of-line", command(KeyCode.A, ctrl = true))
        assertEquals("end-of-line", command(KeyCode.E, ctrl = true))
        assertEquals("forward-word", command(KeyCode.F, alt = true))
        assertEquals("backward-word", command(KeyCode.B, alt = true))
    }

    @Test
    fun todoRetAndRecenter() {
        assertEquals("org-todo", command(KeyCode.T))
        // `C-t` is a different (non-v1) command.
        assertEquals(null, command(KeyCode.T, ctrl = true))
        // S-062 FR-2 (T-356): RET — имя реестра M-x (прежнее `ret`).
        assertEquals("org-agenda-open", command(KeyCode.ENTER))
        assertEquals("recenter", command(KeyCode.L, ctrl = true))
        assertEquals(null, command(KeyCode.L))
    }

    @Test
    fun scheduleDeadlineAndCuRet() {
        // S-062 FR-1 (T-355): s/d — планирование строки под point.
        assertEquals("org-agenda-schedule", command(KeyCode.S))
        assertEquals("org-agenda-deadline", command(KeyCode.D))
        // C-s/C-d не переопределены: C-s — isearch (root), C-d свободна.
        assertEquals("isearch-forward", command(KeyCode.S, ctrl = true))
        assertEquals(null, command(KeyCode.D, ctrl = true))
        // S-062 FR-2 (T-356): C-u — префикс, RET после него — сужение.
        val prefix = map.resolve(KeyInput.key(KeyCode.U, Mods(ctrl = true)))
        assertTrue(prefix is Resolution.Prefix)
        val pending = PendingPrefix((prefix as Resolution.Prefix).map, 0L)
        assertEquals(
            "org-narrow-to-subtree",
            (map.resolve(KeyInput.key(KeyCode.ENTER), pending, now = 0L) as? Resolution.Command)?.name,
        )
        // Прочие клавиши после C-u — «undefined key» (v1: только RET).
        assertTrue(map.resolve(KeyInput.key(KeyCode.N), pending, now = 0L) is Resolution.Unbound)
        // Таймаут префикса — RET снова org-agenda-open.
        assertEquals(
            "org-agenda-open",
            (map.resolve(
                KeyInput.key(KeyCode.ENTER),
                pending,
                now = Keymaps.PREFIX_TIMEOUT_MS + 1,
            ) as? Resolution.Command)?.name,
        )
        // Голые u/s/d вне команд не связаны: u инертна.
        assertEquals(null, command(KeyCode.U))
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
        assertEquals("next-line", imeCommand('т'))
        assertEquals("previous-line", imeCommand('з'))
        assertEquals("org-todo", imeCommand('е'))
        // S-062 (T-355): ЙЦУКЕН-позиции s/d — те же команды планирования.
        assertEquals("org-agenda-schedule", imeCommand('ы'))
        assertEquals("org-agenda-deadline", imeCommand('в'))
        assertEquals(
            "org-agenda-open",
            map.resolve(KeyInput.key(KeyCode.ENTER)).let { (it as? Resolution.Command)?.name },
        )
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
