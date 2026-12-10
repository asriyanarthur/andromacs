package com.example.andromacs.feature.editor

import com.example.andromacs.core.keys.Binding
import com.example.andromacs.core.keys.Chord
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.core.keys.KeyInput
import com.example.andromacs.core.keys.KeyMode
import com.example.andromacs.core.keys.Keymaps
import com.example.andromacs.core.keys.Mods
import com.example.andromacs.core.keys.PendingPrefix
import com.example.andromacs.core.keys.Resolution
import com.example.andromacs.feature.agenda.agendaKeymap
import com.example.andromacs.feature.mx.MxCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S-064 FR-3/FR-9 (T-363): биндинги multiple-cursors в EDITOR и режим MC.
 * Четыре аккорда пакета (key-события CTRL|SHIFT и ctrl-коммиты), режим MC
 * (C-g/RET/DEL/C-d/C-j/C-s), `C-c`-префикс только EDITOR.
 */
class EditorMcKeysTest {

    private val km = editorKeymap(occurAvailable = true)
    private val mc = mcKeymap(occurAvailable = true)

    private fun command(name: String) = Resolution.Command(name)

    @Test
    fun mcModeIsChildOfEditor() {
        assertEquals(KeyMode.MC, mc.mode)
        // Наследует движения EDITOR.
        assertEquals(
            command("forward-char"),
            mc.resolve(KeyInput.key(KeyCode.F, Mods(ctrl = true))),
        )
    }

    @Test
    fun editLinesChordResolvesFromKeyEvents() {
        val first = km.resolve(KeyInput.key(KeyCode.C, Mods(ctrl = true, shift = true)))
        assertTrue(first is Resolution.Prefix)
        val pending = PendingPrefix((first as Resolution.Prefix).map, 0L)
        assertEquals(
            command(MxCommands.MC_EDIT_LINES),
            km.resolve(KeyInput.key(KeyCode.C, Mods(ctrl = true, shift = true)), pending, now = 0L),
        )
    }

    @Test
    fun markNextAndPreviousChordsResolve() {
        assertEquals(
            command(MxCommands.MC_MARK_NEXT),
            km.resolve(KeyInput.key(KeyCode.PERIOD, Mods(ctrl = true, shift = true))),
        )
        assertEquals(
            command(MxCommands.MC_MARK_PREVIOUS),
            km.resolve(KeyInput.key(KeyCode.COMMA, Mods(ctrl = true, shift = true))),
        )
    }

    @Test
    fun markAllChordResolvesViaCtrlCPrefix() {
        val first = km.resolve(KeyInput.key(KeyCode.C, Mods(ctrl = true)))
        assertTrue(first is Resolution.Prefix)
        val pending = PendingPrefix((first as Resolution.Prefix).map, 0L)
        assertEquals(
            command(MxCommands.MC_MARK_ALL),
            km.resolve(KeyInput.key(KeyCode.COMMA, Mods(ctrl = true, shift = true)), pending, now = 0L),
        )
    }

    @Test
    fun ctrlCommitsResolveTheSameMarkingCommands() {
        // UK коммиты в окне Ctrl (спайк T-361): '>'/'<'/'Ю'.
        assertEquals(
            command(MxCommands.MC_MARK_NEXT),
            km.resolve(KeyInput.commit('>', Mods(ctrl = true))),
        )
        assertEquals(
            command(MxCommands.MC_MARK_PREVIOUS),
            km.resolve(KeyInput.commit('<', Mods(ctrl = true))),
        )
        assertEquals(
            command(MxCommands.MC_MARK_NEXT),
            km.resolve(KeyInput.commit('Ю', Mods(ctrl = true))),
        )
    }

    @Test
    fun mcModeBindsQuitRetDeleteAndNewline() {
        assertEquals(command(MxCommands.MC_KEYBOARD_QUIT), mc.resolve(KeyInput.key(KeyCode.G, Mods(ctrl = true))))
        assertEquals(command(MxCommands.MC_MODE), mc.resolve(KeyInput.key(KeyCode.ENTER)))
        assertEquals(command(EDITOR_CMD_DELETE_BACKWARD), mc.resolve(KeyInput.key(KeyCode.BACKSPACE)))
        assertEquals(command(EDITOR_CMD_DELETE_CHAR), mc.resolve(KeyInput.key(KeyCode.D, Mods(ctrl = true))))
        assertEquals(command(EDITOR_CMD_NEWLINE), mc.resolve(KeyInput.key(KeyCode.J, Mods(ctrl = true))))
    }

    @Test
    fun mcModeAbsorbsIsearch() {
        assertEquals(Resolution.Unbound, mc.resolve(KeyInput.key(KeyCode.S, Mods(ctrl = true))))
        assertEquals(Resolution.Unbound, mc.resolve(KeyInput.key(KeyCode.R, Mods(ctrl = true))))
    }

    @Test
    fun ctrlCPrefixIsEditorOnly() {
        // AC-3: root/AGENDA не биндят C-c (поведение вне EDITOR не меняется).
        assertEquals(Resolution.Unbound, Keymaps.root().resolve(KeyInput.key(KeyCode.C, Mods(ctrl = true))))
        assertEquals(Resolution.Unbound, agendaKeymap().resolve(KeyInput.key(KeyCode.C, Mods(ctrl = true))))
        // В EDITOR C-c — префикс.
        assertTrue(km.resolve(KeyInput.key(KeyCode.C, Mods(ctrl = true))) is Resolution.Prefix)
    }

    @Test
    fun mcMarkingCommandsAreNotBoundOutsideEditor() {
        // FR-9: на списковых поверхностях mc-хорды не биндятся.
        val agenda = agendaKeymap()
        assertEquals(
            Resolution.Unbound,
            agenda.resolve(KeyInput.key(KeyCode.PERIOD, Mods(ctrl = true, shift = true))),
        )
    }
}