package com.example.andromacs.feature.editor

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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Паритет keymap ↔ реестр M-x редактора (S-064 FR-8, T-363 AC-2 / T-364;
 * паттерн S-062 AgendaKeymapParityTest).
 *
 * Множество клавиатурных команд строится ПОЛНЫМ перебором аккордов EDITOR и
 * MC (все клавиши × модификаторы + вторые клавиши префиксов). Движения и
 * фундаментальные команды редактирования вне реестра классифицируются
 * whitelist'ом (НЕ вакуумным пересечением — M-1 ревью M84): новое имя без
 * записи реестра ломает страж.
 */
class EditorKeymapParityTest {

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
     * Имена ВНЕ класса команд палитры: движения (logName EmacsMotion),
     * скролл/recenter, фундаментальное редактирование mc-режима (S-064 FR-3,
     * паритет-whitelist как движения), служебные root-команды. `isearch-forward`
     * и `occur` в реестре есть — их whitelist НЕ гасит.
     */
    private val nonRegistryNames: Set<String> = buildSet {
        EmacsMotion.Command.entries.forEach { add(it.logName) }
        addAll(
            listOf(
                EDITOR_CMD_RECENTER,
                EDITOR_CMD_DELETE_BACKWARD,
                EDITOR_CMD_DELETE_CHAR,
                EDITOR_CMD_NEWLINE,
                Keymaps.CMD_MX,
                Keymaps.CMD_KEYBOARD_QUIT,
                Keymaps.CMD_ISEARCH_BACKWARD,
                Keymaps.CMD_SCROLL_UP,
                Keymaps.CMD_SCROLL_DOWN,
            ),
        )
    }

    private fun assertKeymapParity(map: Keymap) {
        val names = allCommandNames(map)
        val editorIds = MxCommands.forEditor().map { it.id }.toSet()
        names.filter { it !in nonRegistryNames }.forEach { name ->
            assertTrue(
                "клавиатурная команда $name вне реестра EDITOR (S-064 FR-8)",
                name in editorIds,
            )
        }
    }

    @Test
    fun everyEditorKeymapCommandHasARegistryEntry() {
        assertKeymapParity(editorKeymap(occurAvailable = true))
        assertKeymapParity(mcKeymap(occurAvailable = true))
    }

    @Test
    fun unregisteredCommandIsCaughtByTheParityCheck() {
        // Мутационный контроль: имя вне реестра обязано ломать страж.
        val mutated = editorKeymap(occurAvailable = true).apply {
            bind(Chord(KeyCode.K, ctrl = true, shift = true), Binding.Command("mc/bogus-command"))
        }
        val failure = runCatching { assertKeymapParity(mutated) }.exceptionOrNull()
        assertTrue(
            "страж паритета не поймал команду вне реестра: $failure",
            failure is AssertionError,
        )
    }

    @Test
    fun registryEntryWithoutBindingIsCaughtByTheMcCheck() {
        // Мутационный контроль обратной стороны: mc-команда реестра без
        // биндинга (и не mxOnly) ломает проверку канонических биндингов.
        val names = allCommandNames(mcKeymap(occurAvailable = true))
        val bound = MxCommands.forEditor()
            .filter { it.id.startsWith("mc/") || it.id == MxCommands.MC_MODE }
            .filter { !it.mxOnly }
        bound.forEach { command ->
            assertTrue("команда ${command.id} не mxOnly, но клавиши нет", command.id in names)
        }
        // Мутированная карта без C-> ловится тем же предикатом.
        val mutated = mcKeymap(occurAvailable = true).apply {
            bind(Chord(KeyCode.PERIOD, ctrl = true, shift = true), Binding.Absorb)
        }
        val mutatedNames = allCommandNames(mutated)
        assertTrue(MxCommands.MC_MARK_NEXT !in mutatedNames)
    }

    @Test
    fun canonicalMcBindingsResolve() {
        val km = editorKeymap(occurAvailable = true)
        val mc = mcKeymap(occurAvailable = true)
        val names = allCommandNames(km)
        assertTrue(MxCommands.MC_EDIT_LINES in names) // C-S-c C-S-c
        assertTrue(MxCommands.MC_MARK_NEXT in names) // C->
        assertTrue(MxCommands.MC_MARK_PREVIOUS in names) // C-<
        assertTrue(MxCommands.MC_MARK_ALL in names) // C-c C-<
        val mcNames = allCommandNames(mc)
        assertTrue(MxCommands.MC_KEYBOARD_QUIT in mcNames) // C-g
        assertTrue(MxCommands.MC_MODE in mcNames) // RET
        assertTrue(EDITOR_CMD_DELETE_BACKWARD in mcNames) // DEL
        assertTrue(EDITOR_CMD_DELETE_CHAR in mcNames) // C-d
        assertTrue(EDITOR_CMD_NEWLINE in mcNames) // C-j
    }

    @Test
    fun mxOnlyMcCommandsHaveNoKey() {
        val names = allCommandNames(editorKeymap(occurAvailable = true)) +
            allCommandNames(mcKeymap(occurAvailable = true))
        assertTrue(MxCommands.MC_MARK_NEXT_LINES !in names)
        assertTrue(MxCommands.MC_MARK_PREVIOUS_LINES !in names)
    }

    @Test
    fun mcModeIsNotBoundOutsideEditor() {
        // FR-9: списковые поверхности не наследуют mc (паритет T-363 AC-3).
        val agendaNames = allCommandNames(com.example.andromacs.feature.agenda.agendaKeymap())
        assertTrue(agendaNames.none { it.startsWith("mc/") || it == MxCommands.MC_MODE })
    }
}