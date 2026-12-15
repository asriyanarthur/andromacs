package com.example.andromacs.feature.agenda

import com.example.andromacs.core.editor.EmacsMotion
import com.example.andromacs.core.keys.Binding
import com.example.andromacs.core.keys.Chord
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.core.keys.KeyInput
import com.example.andromacs.core.keys.Keymap
import com.example.andromacs.core.keys.Keymaps
import com.example.andromacs.core.keys.Mods
import com.example.andromacs.core.keys.PendingPrefix
import com.example.andromacs.core.keys.Resolution
import com.example.andromacs.feature.mx.MxCommand
import com.example.andromacs.feature.mx.MxCommands
import com.example.andromacs.feature.mx.MxMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Паритет keymap ↔ реестр M-x повестки (S-062 FR-4/TC-3, T-356).
 *
 * Класс паритета — команды редактирования/открытия строки: HEADING-команды
 * палитры AGENDA + `org-agenda-open` (RET). Движения/навигация вне реестра
 * (решение владельца OQ-S053-3: отдельных M-x-команд движения не нужно;
 * имена движений = logName EmacsMotion). Команды без клавиши помечены
 * `mxOnly` в реестре — паритет их исключает.
 *
 * Множество клавиатурных команд строится ПОЛНЫМ перебором аккордов карты
 * (все клавиши × модификаторы + вторые клавиши префиксов) — новая команда
 * редактирования без записи реестра (или наоборот) ломает тест, а не
 * молча расходится.
 */
class AgendaKeymapParityTest {

    private val modCombos = listOf(
        Mods(),
        Mods(ctrl = true),
        Mods(alt = true),
        Mods(shift = true),
        Mods(ctrl = true, alt = true),
        Mods(ctrl = true, shift = true),
        Mods(alt = true, shift = true),
        Mods(ctrl = true, alt = true, shift = true),
    )

    /** Все имена команд карты: прямые биндинги + вторые клавиши префиксов. */
    private fun allCommandNames(map: Keymap): Set<String> {
        val names = mutableSetOf<String>()
        for (key in KeyCode.entries) {
            for (mods in modCombos) {
                when (val resolution = map.resolve(KeyInput.key(key, mods))) {
                    is Resolution.Command -> names += resolution.name
                    is Resolution.Prefix -> {
                        val pending = PendingPrefix(resolution.map, 0L)
                        for (key2 in KeyCode.entries) {
                            for (mods2 in modCombos) {
                                val second = map.resolve(KeyInput.key(key2, mods2), pending, now = 0L)
                                if (second is Resolution.Command) names += second.name
                            }
                        }
                    }
                    Resolution.Unbound -> Unit
                }
            }
        }
        return names
    }

    /**
     * Имена ВНЕ класса редактирования/открытия строки: движения (logName
     * EmacsMotion), навигация повестки и служебные root/IME-команды. Паритет
     * FR-4 их не требует (OQ-S053-3: M-x-команд движения не нужны); всё
     * ПРОЧЕЕ, связанное клавишей, обязано быть в палитре AGENDA.
     */
    private val nonEditNames: Set<String> = buildSet {
        EmacsMotion.Command.entries.forEach { add(it.logName) }
        addAll(
            listOf(
                "next-week", "previous-week", "recenter",
                "set-mark-command", "kill-ring-save",
                "ime-set-mark", "ime-kill-ring-save", "ime-keyboard-quit",
                Keymaps.CMD_MX,
                Keymaps.CMD_ISEARCH_FORWARD, Keymaps.CMD_ISEARCH_BACKWARD,
                Keymaps.CMD_KEYBOARD_QUIT,
                Keymaps.CMD_SCROLL_UP, Keymaps.CMD_SCROLL_DOWN,
                Keymaps.CMD_OCCUR,
            ),
        )
    }

    /**
     * M-1 (ревью M84): классификация перебором, НЕ пересечением с реестром —
     * новое имя editing-класса без записи M-x обязано ломать проверку
     * (пересечение `names ∩ registry` пропускало такие имена вакуумно).
     */
    private fun assertKeymapParity(map: Keymap) {
        val names = allCommandNames(map)
        val agendaIds = MxCommands.forMode(MxMode.AGENDA).map { it.id }.toSet()
        names.filter { it !in nonEditNames }.forEach { name ->
            assertTrue(
                "клавиатурная команда $name вне реестра AGENDA (S-062 FR-4)",
                name in agendaIds,
            )
        }
    }

    @Test
    fun everyKeymapEditCommandHasARegistryEntry() {
        assertKeymapParity(agendaKeymap())
        val names = allCommandNames(agendaKeymap())
        // Канонические биндинги S-062 (FR-1/FR-2).
        assertTrue(MxCommands.ORG_TODO in names) // t
        assertTrue(MxCommands.ORG_AGENDA_SCHEDULE in names) // s
        assertTrue(MxCommands.ORG_AGENDA_DEADLINE in names) // d
        assertTrue(MxCommands.ORG_AGENDA_OPEN in names) // RET
        assertTrue(MxCommands.ORG_NARROW_TO_SUBTREE in names) // C-u RET
    }

    @Test
    fun unregisteredEditCommandIsCaughtByTheParityCheck() {
        // Мутационный контроль M-1: имя вне реестра S-049 (запрещённая зона
        // T-356) обязано ломать страж, а не проходить молча.
        val mutated = agendaKeymap().apply {
            bind(Chord(KeyCode.R), Binding.Command("org-agenda-redo"))
        }
        val failure = runCatching { assertKeymapParity(mutated) }.exceptionOrNull()
        assertTrue(
            "страж паритета не поймал команду вне реестра: $failure",
            failure is AssertionError,
        )
    }

    @Test
    fun everyNonMxOnlyAgendaEditCommandIsBoundToAKey() {
        val names = allCommandNames(agendaKeymap())
        val editCommands = MxCommands.forMode(MxMode.AGENDA).filter { command ->
            command.kind == MxCommand.Kind.HEADING || command.id == MxCommands.ORG_AGENDA_OPEN
        }
        editCommands.filter { !it.mxOnly }.forEach { command ->
            assertTrue(
                "команда ${command.id} не mxOnly, но клавиши нет",
                command.id in names,
            )
        }
    }

    @Test
    fun mxOnlyCommandsHaveNoKey() {
        val names = allCommandNames(agendaKeymap())
        MxCommands.forMode(MxMode.AGENDA).filter { it.mxOnly }.forEach { command ->
            assertTrue(
                "команда ${command.id} помечена mxOnly, но связана клавишей",
                command.id !in names,
            )
        }
    }

    @Test
    fun mxOnlyMarksExactlyThePendingRowCommandsWithoutKeys() {
        // S-062 FR-4: «только M-x» — pending-row команды без клавиш. org-todo
        // (t), org-narrow-to-subtree (C-u RET) и org-agenda-* клавиши имеют.
        // S-064 FR-8 (T-363/T-364): +mc/mark-next/previous-lines (только M-x).
        // T-388 (S-066 FR-13): +4 команды поддерева (только M-x).
        assertEquals(
            setOf(
                MxCommands.ORG_SCHEDULE,
                MxCommands.ORG_DEADLINE,
                MxCommands.ORG_CLOCK_IN,
                MxCommands.ORG_ID_GET_CREATE,
                MxCommands.ORG_REFILE,
                MxCommands.ORG_SET_PROPERTY,
                MxCommands.ORG_CUT_SUBTREE,
                MxCommands.ORG_COPY_SUBTREE,
                MxCommands.ORG_MOVE_SUBTREE_UP,
                MxCommands.ORG_MOVE_SUBTREE_DOWN,
                MxCommands.MC_MARK_NEXT_LINES,
                MxCommands.MC_MARK_PREVIOUS_LINES,
            ),
            MxCommands.REGISTRY.filter { it.mxOnly }.map { it.id }.toSet(),
        )
    }

    @Test
    fun imeLayerResolvesTheSameEditCommands() {
        // Простые клавиатуры коммитят буквы (T-328): s/d/t — те же команды.
        val ime = agendaImeKeymap()
        fun commit(char: Char): String? =
            (ime.resolve(KeyInput.commit(char)) as? Resolution.Command)?.name
        assertEquals(MxCommands.ORG_AGENDA_SCHEDULE, commit('s'))
        assertEquals(MxCommands.ORG_AGENDA_DEADLINE, commit('d'))
        assertEquals(MxCommands.ORG_TODO, commit('t'))
        assertEquals(MxCommands.ORG_AGENDA_OPEN, commit('\n'))
    }
}