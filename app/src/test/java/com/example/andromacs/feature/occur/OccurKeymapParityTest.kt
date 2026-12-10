package com.example.andromacs.feature.occur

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
import com.example.andromacs.feature.mx.MxCommands
import com.example.andromacs.feature.mx.MxMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Паритет keymap ↔ реестр M-x поверхности `*Occur*` (S-065 FR-1, T-368;
 * паттерн [com.example.andromacs.feature.agenda.AgendaKeymapParityTest]
 * и M-1 ревью M84: классификация перебором, НЕ пересечением с реестром).
 *
 * Класс паритета — команды occur-edit: `occur-edit-mode` (`e`),
 * `occur-cease-edit` (`C-c C-c` в edit), `occur-abort-edit` (`C-c C-k` в
 * edit), `occur-mode-goto-occurrence` (`C-c C-c` в read-only — аккорд
 * mode-зависимый, ред. F-8: оба имени обязаны быть в реестре). Движения,
 * фундаментальные команды ввода и служебные root/IME-команды вне реестра
 * (OQ-S053-3). Множество клавиатурных команд строится ПОЛНЫМ перебором
 * аккордов обеих карт: новая команда occur-edit без записи реестра (или
 * наоборот) ломает тест, а не молча расходится.
 */
class OccurKeymapParityTest {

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

    /** Имена ВНЕ класса команд occur-edit (в реестре их быть не должно). */
    private val nonOccurEditNames: Set<String> = buildSet {
        EmacsMotion.Command.entries.forEach { add(it.logName) }
        addAll(
            listOf(
                // Прыжок под point (S-061 FR-4) и ввод OCCUR_EDIT (T-367).
                "ret", "newline", "delete-backward-char",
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

    private val quartet = setOf(
        MxCommands.OCCUR_EDIT_MODE,
        MxCommands.OCCUR_CEASE_EDIT,
        MxCommands.OCCUR_ABORT_EDIT,
        MxCommands.OCCUR_MODE_GOTO_OCCURRENCE,
    )

    private fun assertKeymapParity(map: Keymap) {
        val names = allCommandNames(map)
        val occurIds = MxCommands.forMode(MxMode.OCCUR).map { it.id }.toSet()
        names.filter { it !in nonOccurEditNames }.forEach { name ->
            assertTrue(
                "клавиатурная команда $name вне реестра OCCUR (S-065 FR-1)",
                name in occurIds,
            )
        }
    }

    @Test
    fun everyKeyboardCommandOfBothMapsHasARegistryEntry() {
        assertKeymapParity(occurKeymap())
        assertKeymapParity(occurEditKeymap())
    }

    @Test
    fun keymapConstantsAreTheRegistryIds() {
        // Журнал клавиши и журнала M-x говорят одними именами (S-049).
        assertEquals(MxCommands.OCCUR_EDIT_MODE, OCCUR_CMD_EDIT_MODE)
        assertEquals(MxCommands.OCCUR_CEASE_EDIT, OCCUR_CMD_CEASE_EDIT)
        assertEquals(MxCommands.OCCUR_ABORT_EDIT, OCCUR_CMD_ABORT_EDIT)
        assertEquals(MxCommands.OCCUR_MODE_GOTO_OCCURRENCE, OCCUR_CMD_GOTO_OCCURRENCE)
        assertEquals(quartet, MxCommands.OCCUR_FILE.map { it.id }.toSet())
    }

    @Test
    fun everyOccurEditCommandIsBoundToAKeyInItsOwnMode() {
        val readOnly = allCommandNames(occurKeymap())
        val edit = allCommandNames(occurEditKeymap())
        // e / C-c C-c (goto) — read-only; C-c C-c (cease) / C-c C-k — edit.
        assertEquals(
            setOf(MxCommands.OCCUR_EDIT_MODE, MxCommands.OCCUR_MODE_GOTO_OCCURRENCE),
            readOnly.intersect(quartet),
        )
        assertEquals(
            setOf(MxCommands.OCCUR_CEASE_EDIT, MxCommands.OCCUR_ABORT_EDIT),
            edit.intersect(quartet),
        )
        assertEquals(quartet, readOnly.union(edit).intersect(quartet))
    }

    @Test
    fun ctrlCCtrlCIsModeDependent_andBothNamesAreRegistered() {
        // Ред. F-8: один аккорд — две команды; страж не требует одного имени.
        val second = KeyInput.key(KeyCode.C, Mods(ctrl = true))
        fun resolve(map: Keymap): String? {
            val first = map.resolve(second)
            return (map.resolve(second, PendingPrefix((first as Resolution.Prefix).map, 0L), now = 0L)
                as? Resolution.Command)?.name
        }
        assertEquals(MxCommands.OCCUR_MODE_GOTO_OCCURRENCE, resolve(occurKeymap()))
        assertEquals(MxCommands.OCCUR_CEASE_EDIT, resolve(occurEditKeymap()))
    }

    @Test
    fun unregisteredOccurEditCommandIsCaughtByTheParityCheck() {
        // Мутационный контроль (M-1 ревью M84): имя класса editing без записи
        // в реестре обязано ломать страж, а не проходить вакуумно.
        val mutated = occurEditKeymap().apply {
            bind(Chord(KeyCode.R, ctrl = true), Binding.Command("occur-refuse-edit"))
        }
        val failure = runCatching { assertKeymapParity(mutated) }.exceptionOrNull()
        assertTrue(
            "страж паритета не поймал команду вне реестра: $failure",
            failure is AssertionError,
        )
    }

    @Test
    fun aRegisteredCommandWithoutAnyKeyIsCaught() {
        // Обратная сторона: каждая запись OCCUR-only обязана иметь клавишу
        // хотя бы в одной из карт (иначе мёртвый пункт палитры).
        val bound = allCommandNames(occurKeymap()).union(allCommandNames(occurEditKeymap()))
        MxCommands.OCCUR_FILE.forEach { command ->
            assertTrue("команда ${command.id} не связана клавишей", command.id in bound)
        }
    }
}
