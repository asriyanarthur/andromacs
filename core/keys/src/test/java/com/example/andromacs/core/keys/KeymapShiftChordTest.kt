package com.example.andromacs.core.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TC-4 (S-064 §14, T-363): двухступенчатый резолв ctrl-коммита — shift-вариант
 * первым (символьная таблица `'>'`/`'<'` + заглавная буква), fallback без Shift
 * при Unbound (Caps Lock/автозаглавные). Вердикт спайка T-361: ЙЦУКЕН коммитит
 * заглавный `'Ю'` в окне Ctrl+Shift. Без Ctrl поведение не меняется.
 */
class KeymapShiftChordTest {

    /** Карта с mc-хордами: C-S-c (префикс), C->, C-<, C-c (префикс), C-f. */
    private val map = Keymaps.mode(KeyMode.EDITOR).apply {
        bind(Chord(KeyCode.F, ctrl = true), Binding.Command("forward-char"))
        bind(
            Chord(KeyCode.C, ctrl = true, shift = true),
            Binding.Prefix(
                PrefixMap("C-S-c", mapOf(Chord(KeyCode.C, ctrl = true, shift = true) to Binding.Command("mc/edit-lines"))),
            ),
        )
        bind(Chord(KeyCode.PERIOD, ctrl = true, shift = true), Binding.Command("mc/mark-next-like-this"))
        bind(Chord(KeyCode.COMMA, ctrl = true, shift = true), Binding.Command("mc/mark-previous-like-this"))
        bind(
            Chord(KeyCode.C, ctrl = true),
            Binding.Prefix(
                PrefixMap("C-c", mapOf(Chord(KeyCode.COMMA, ctrl = true, shift = true) to Binding.Command("mc/mark-all-like-this"))),
            ),
        )
    }

    private fun command(input: KeyInput, pending: PendingPrefix? = null): String? =
        (map.resolve(input, pending, now = 0L) as? Resolution.Command)?.name

    @Test
    fun ctrlCommitGreaterThanResolvesMarkNext() {
        assertEquals("mc/mark-next-like-this", command(KeyInput.commit('>', Mods(ctrl = true))))
    }

    @Test
    fun ctrlCommitLessThanResolvesMarkPrevious() {
        assertEquals("mc/mark-previous-like-this", command(KeyInput.commit('<', Mods(ctrl = true))))
    }

    @Test
    fun uppercaseCtrlCommitResolvesShiftChord() {
        // 'C' в окне Ctrl → C-S-c (префикс).
        val res = map.resolve(KeyInput.commit('C', Mods(ctrl = true)))
        assertTrue(res is Resolution.Prefix)
    }

    @Test
    fun lowercaseCtrlCommitResolvesPlainChord() {
        val res = map.resolve(KeyInput.commit('c', Mods(ctrl = true)))
        assertTrue(res is Resolution.Prefix)
        assertEquals("C-c", (res as Resolution.Prefix).map.id)
    }

    @Test
    fun cyrillicUppercaseYuResolvesMarkNext() {
        // Спайк T-361: ЙЦУКЕН 'Ю' (shift+ю = '>') в окне Ctrl+Shift.
        assertEquals("mc/mark-next-like-this", command(KeyInput.commit('Ю', Mods(ctrl = true))))
    }

    @Test
    fun capsLockUppercaseFallsBackToPlainCtrlCommand() {
        // Caps Lock: коммит 'F' под Ctrl → C-S-f не связан → fallback C-f.
        assertEquals("forward-char", command(KeyInput.commit('F', Mods(ctrl = true))))
        assertEquals("forward-char", command(KeyInput.commit('f', Mods(ctrl = true))))
    }

    @Test
    fun cyrillicCapsLockFallsBackToPlainCtrlCommand() {
        // ЙЦУКЕН caps: 'А' (позиция F) → C-S-f не связан → fallback C-f.
        assertEquals("forward-char", command(KeyInput.commit('А', Mods(ctrl = true))))
    }

    @Test
    fun hardwareKeyEventsWithMetaStateResolve() {
        assertEquals(
            "mc/mark-next-like-this",
            command(KeyInput.key(KeyCode.PERIOD, Mods(ctrl = true, shift = true))),
        )
        assertEquals(
            "mc/mark-previous-like-this",
            command(KeyInput.key(KeyCode.COMMA, Mods(ctrl = true, shift = true))),
        )
    }

    @Test
    fun withoutCtrlShiftVariantIsNotTried() {
        // Без Ctrl регистр — шум раскладки: 'F' не даёт shift-хорду.
        val res = map.resolve(KeyInput.commit('F', Mods.NONE))
        assertTrue(res is Resolution.Unbound)
    }

    @Test
    fun prefixSecondKeyResolvesViaShiftVariantCommit() {
        val prefix = map.resolve(KeyInput.commit('C', Mods(ctrl = true))) as Resolution.Prefix
        val pending = PendingPrefix(prefix.map, 0L)
        // Вторая клавиша C-S-c коммитом 'C' → mc/edit-lines.
        assertEquals("mc/edit-lines", command(KeyInput.commit('C', Mods(ctrl = true)), pending))
    }

    @Test
    fun prefixTimeoutAndQuitBypassUnchanged() {
        val prefix = map.resolve(KeyInput.key(KeyCode.C, Mods(ctrl = true))) as Resolution.Prefix
        val stale = PendingPrefix(prefix.map, 0L)
        // Таймаут: вторая клавиша после 2 с — не префикс.
        val late = map.resolve(KeyInput.key(KeyCode.COMMA, Mods(ctrl = true, shift = true)), stale, now = Keymaps.PREFIX_TIMEOUT_MS + 1)
        assertEquals("mc/mark-previous-like-this", (late as Resolution.Command).name)
        // C-g обходит префикс (root keyboard-quit).
        val quit = map.resolve(KeyInput.key(KeyCode.G, Mods(ctrl = true)), PendingPrefix(prefix.map, 0L), now = 0L)
        assertEquals(Keymaps.CMD_KEYBOARD_QUIT, (quit as Resolution.Command).name)
    }
}