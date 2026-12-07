package com.example.andromacs.ui.keys

import com.example.andromacs.core.keys.Keymaps
import com.example.andromacs.feature.mx.MxCommands
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * S-060 FR-5 / T-326 AC-3: имена команд Keymap, которые есть в реестре
 * M-x (S-049), обязаны совпадать с его идентификаторами — иначе команды
 * журнала и палитры разъедутся.
 */
class KeymapRegistryNamesTest {

    @Test
    fun registryBoundCommandNamesMatchMxCommands() {
        assertEquals(MxCommands.ISEARCH_FORWARD, Keymaps.CMD_ISEARCH_FORWARD)
        assertEquals(MxCommands.OCCUR, Keymaps.CMD_OCCUR)
    }
}
