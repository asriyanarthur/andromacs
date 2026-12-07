package com.example.andromacs.core.keys

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Keymap: режимы, наследование, префиксы `C-x`/`M-s` с таймаутом и
 * глобальным `C-g` (S-060 FR-5, AC-1 T-326; семантика T-313).
 */
class KeymapTest {

    private val root = Keymaps.root()

    private fun resolve(
        map: Keymap,
        input: KeyInput,
        pending: PendingPrefix? = null,
        now: Long = 0L,
    ) = map.resolve(input, pending, now)

    @Test
    fun rootResolvesPagesIsearchQuitAndMx() {
        assertEquals(
            Keymaps.CMD_SCROLL_UP,
            (resolve(root, KeyInput.key(KeyCode.V, Mods(ctrl = true))) as Resolution.Command).name,
        )
        assertEquals(
            Keymaps.CMD_SCROLL_DOWN,
            (resolve(root, KeyInput.key(KeyCode.V, Mods(alt = true))) as Resolution.Command).name,
        )
        assertEquals(
            Keymaps.CMD_ISEARCH_FORWARD,
            (resolve(root, KeyInput.key(KeyCode.S, Mods(ctrl = true))) as Resolution.Command).name,
        )
        assertEquals(
            Keymaps.CMD_KEYBOARD_QUIT,
            (resolve(root, KeyInput.key(KeyCode.G, Mods(ctrl = true))) as Resolution.Command).name,
        )
        assertEquals(
            Keymaps.CMD_MX,
            (resolve(root, KeyInput.key(KeyCode.X, Mods(alt = true))) as Resolution.Command).name,
        )
    }

    @Test
    fun modeInheritsRoot() {
        val agenda = Keymaps.mode(KeyMode.AGENDA)
        assertEquals(
            Keymaps.CMD_SCROLL_UP,
            (resolve(agenda, KeyInput.key(KeyCode.V, Mods(ctrl = true))) as Resolution.Command).name,
        )
    }

    @Test
    fun modeOverridesParent() {
        val editor = Keymaps.mode(KeyMode.EDITOR).apply {
            bind(Chord(KeyCode.S, ctrl = true), Binding.Command("editor-isearch"))
        }
        assertEquals(
            "editor-isearch",
            (resolve(editor, KeyInput.key(KeyCode.S, Mods(ctrl = true))) as Resolution.Command).name,
        )
    }

    @Test
    fun cyrillicChordResolvesLikeLatin() {
        // Хорды из журнала владельца (T-325): ЙЦУКЕН-коммит в окне Ctrl.
        val ctrl = Mods(ctrl = true)
        assertEquals(
            Keymaps.CMD_SCROLL_UP,
            (resolve(root, KeyInput.commit('м', ctrl)) as Resolution.Command).name,
        )
        assertEquals(
            Keymaps.CMD_MX,
            (resolve(root, KeyInput.commit('ч', Mods(alt = true))) as Resolution.Command).name,
        )
        assertEquals(
            Keymaps.CMD_ISEARCH_FORWARD,
            (resolve(root, KeyInput.commit('ы', ctrl)) as Resolution.Command).name,
        )
    }

    @Test
    fun metaSPrefixResolvesOccurAndAbsorbsUndefined() {
        val pendingStart = resolve(root, KeyInput.key(KeyCode.S, Mods(alt = true)))
        val prefix = (pendingStart as Resolution.Prefix).map
        assertEquals(Keymaps.PREFIX_M_S, prefix.id)

        val occur = resolve(root, KeyInput.key(KeyCode.O), PendingPrefix(prefix, 100L), now = 200L)
        assertEquals(Keymaps.CMD_OCCUR, (occur as Resolution.Command).name)

        // M-s x — «undefined key»: поглощается (Unbound), префикс умирает.
        val swallowed = resolve(root, KeyInput.key(KeyCode.X), PendingPrefix(prefix, 100L), now = 200L)
        assertEquals(Resolution.Unbound, swallowed)
    }

    @Test
    fun prefixTimeoutBoundaryIsInclusive() {
        val prefix = (resolve(root, KeyInput.key(KeyCode.S, Mods(alt = true))) as Resolution.Prefix).map
        val pending = PendingPrefix(prefix, startedAtMs = 0L)

        // граница 2000 мс — префикс ещё активен (T-313)
        val atBoundary = resolve(root, KeyInput.key(KeyCode.O), pending, now = 2000L)
        assertEquals(Keymaps.CMD_OCCUR, (atBoundary as Resolution.Command).name)

        // опоздавший символ — обычный: 'o' в root не забиндина → Unbound
        val late = resolve(root, KeyInput.key(KeyCode.O), pending, now = 2001L)
        assertEquals(Resolution.Unbound, late)
    }

    @Test
    fun ctrlGIsGlobalQuitInsidePrefix() {
        val prefix = (resolve(root, KeyInput.key(KeyCode.S, Mods(alt = true))) as Resolution.Prefix).map
        val quit = resolve(
            root,
            KeyInput.key(KeyCode.G, Mods(ctrl = true)),
            PendingPrefix(prefix, startedAtMs = 0L),
            now = 100L,
        )
        assertEquals(Keymaps.CMD_KEYBOARD_QUIT, (quit as Resolution.Command).name)
    }

    @Test
    fun cXPrefixExistsAndAbsorbsEverything() {
        val prefix = (resolve(root, KeyInput.key(KeyCode.X, Mods(ctrl = true))) as Resolution.Prefix).map
        assertEquals(Keymaps.PREFIX_C_X, prefix.id)
        assertEquals(Resolution.Unbound, resolve(root, KeyInput.key(KeyCode.F), PendingPrefix(prefix, 0L), 100L))
    }

    @Test
    fun panelModeForwardsOnlyScreenLevelKeys() {
        val panel = Keymaps.mode(KeyMode.PANEL)
        assertEquals(
            Keymaps.CMD_ISEARCH_FORWARD,
            (resolve(panel, KeyInput.key(KeyCode.S, Mods(ctrl = true))) as Resolution.Command).name,
        )
        assertEquals(
            Keymaps.CMD_KEYBOARD_QUIT,
            (resolve(panel, KeyInput.key(KeyCode.G, Mods(ctrl = true))) as Resolution.Command).name,
        )
        assertEquals(Resolution.Unbound, resolve(panel, KeyInput.key(KeyCode.T)))
    }

    @Test
    fun unboundKeyIsUnbound() {
        assertEquals(Resolution.Unbound, resolve(root, KeyInput.key(KeyCode.T)))
        assertEquals(Resolution.Unbound, resolve(root, KeyInput.commit('ь')))
    }

    @Test
    fun unknownCommitCharIsUnbound() {
        assertEquals(Resolution.Unbound, resolve(root, KeyInput.commit('!')))
    }
}
