package com.example.andromacs.ui.keys

import com.example.andromacs.core.keys.InputSource
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.core.keys.KeyInput
import com.example.andromacs.core.keys.Keymaps
import com.example.andromacs.core.keys.Mods
import com.example.andromacs.core.keys.PendingPrefix
import com.example.andromacs.core.keys.Resolution
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.feature.occur.occurEditKeymap
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * S-065 FR-3 (T-367): hook несвязанного ввода [KeyHostController.onUnboundInput]
 * (self-insert OCCUR_EDIT). Вызов — только на Unbound ВНЕ активного префикса
 * и вне panelOwned; `null`-hook не меняет поведение прежних поверхностей.
 * Robolectric — SystemClock окна префикса (канон T-343).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KeyHostControllerUnboundTest {

    @Before
    fun setUp() {
        AppLog.reset()
    }

    @After
    fun tearDown() {
        AppLog.reset()
    }

    private fun controller() = KeyHostController("occur", occurEditKeymap())

    @Test
    fun bareCommitAndKeyEventsReachTheHook() {
        val controller = controller()
        val seen = mutableListOf<KeyInput>()
        controller.onUnboundInput = { seen += it }

        controller.inject(KeyInput.commit('n'))
        controller.inject(KeyInput.key(KeyCode.N))
        controller.inject(KeyInput.commit('A'))
        controller.inject(KeyInput.key(KeyCode.N, Mods(shift = true)))

        assertEquals(4, seen.size)
        assertEquals('n', seen[0].char)
        assertEquals(KeyCode.N, seen[1].key)
        assertEquals('A', seen[2].char)
        assertEquals(true, seen[3].mods.shift)
    }

    @Test
    fun boundCommandsDoNotReachTheHook() {
        val controller = controller()
        val seen = mutableListOf<KeyInput>()
        controller.onUnboundInput = { seen += it }
        val commands = mutableListOf<String>()
        controller.onCommand = { name, _ -> commands += name }

        controller.inject(KeyInput.key(KeyCode.F, Mods(ctrl = true)))
        controller.inject(KeyInput.key(KeyCode.BACKSPACE))
        controller.inject(KeyInput.key(KeyCode.ENTER))

        assertTrue(seen.isEmpty())
        assertEquals(listOf("forward-char", "delete-backward-char", "newline"), commands)
    }

    @Test
    fun unboundCtrlChordReachesHook_screenFilterRejectsIt() {
        val controller = controller()
        val seen = mutableListOf<KeyInput>()
        controller.onUnboundInput = { seen += it }

        // C-k не связан в OCCUR_EDIT (ред. F-7): hook вызван (контроллер
        // универсален), но selfInsertChar_ctrl_ отвергает — текст не вставляется.
        val resolution = controller.inject(KeyInput.key(KeyCode.K, Mods(ctrl = true)))
        assertEquals(Resolution.Unbound, resolution)
        assertEquals(1, seen.size)
        assertNull(com.example.andromacs.feature.occur.selfInsertChar(seen[0]))
        // Ctrl-коммит ЙЦУКЕН вне команды — тоже не текст.
        controller.inject(KeyInput.commit('л', Mods(ctrl = true)))
        assertEquals(2, seen.size)
        assertNull(com.example.andromacs.feature.occur.selfInsertChar(seen[1]))
    }

    @Test
    fun undefinedKeyInsidePrefixDoesNotInsertText() {
        val controller = controller()
        val seen = mutableListOf<KeyInput>()
        controller.onUnboundInput = { seen += it }

        // C-c (префикс) → голый 'a': «undefined key», префикс умирает,
        // self-insert НЕ срабатывает.
        controller.inject(KeyInput.key(KeyCode.C, Mods(ctrl = true)))
        controller.inject(KeyInput.key(KeyCode.A))
        assertTrue(seen.isEmpty())
        assertNull(controller.pending)
        // После смерти префикса голый 'a' снова текст.
        controller.inject(KeyInput.key(KeyCode.A))
        assertEquals(1, seen.size)
    }

    @Test
    fun expiredPrefixDoesNotBlockTheHook() {
        val controller = controller()
        val seen = mutableListOf<KeyInput>()
        controller.onUnboundInput = { seen += it }
        val prefix = (controller.inject(KeyInput.key(KeyCode.C, Mods(ctrl = true))) as Resolution.Prefix).map
        // Истёкший префикс (T-313: окно 2 с) не владеет вводом.
        controller.pending = PendingPrefix(
            prefix,
            android.os.SystemClock.elapsedRealtime() - Keymaps.PREFIX_TIMEOUT_MS - 1,
        )
        controller.inject(KeyInput.key(KeyCode.A))
        assertEquals(1, seen.size)
    }

    @Test
    fun panelOwnedInputDoesNotReachTheHook() {
        val controller = controller()
        val seen = mutableListOf<KeyInput>()
        controller.onUnboundInput = { seen += it }
        controller.onPanelOwnershipChanged(true)

        controller.inject(KeyInput.key(KeyCode.A))
        assertTrue(seen.isEmpty())
    }

    @Test
    fun nullHookKeepsLegacyBehavior() {
        val controller = controller()
        // Без hook Unbound просто гасится (прежние поверхности).
        assertEquals(Resolution.Unbound, controller.inject(KeyInput.key(KeyCode.N)))
        assertNull(controller.pending)
    }

    @Test
    fun rawCommitHookReceivesTheWholeCommit() {
        val controller = controller()
        val seen = mutableListOf<String>()
        controller.onCommitText = { seen += it }

        // T-367 FR-2: обрезка \n — на ЦЕЛОМ коммите (одна операция).
        assertTrue(controller.handleRawCommit("ab\ncd"))
        assertEquals(listOf("ab\ncd"), seen)
    }

    @Test
    fun rawCommitHookBlockedByPrefixPanelAndNullHandler() {
        val controller = controller()
        val seen = mutableListOf<String>()
        // Без hook — прежний путь (false).
        assertEquals(false, controller.handleRawCommit("x"))

        controller.onCommitText = { seen += it }
        // Активный префикс владеет вводом — коммит идёт в резолв.
        controller.inject(KeyInput.key(KeyCode.C, Mods(ctrl = true)))
        assertEquals(false, controller.handleRawCommit("a"))
        assertTrue(seen.isEmpty())
        // Панель владеет вводом.
        controller.pending = null
        controller.onPanelOwnershipChanged(true)
        assertEquals(false, controller.handleRawCommit("a"))
        assertTrue(seen.isEmpty())
        // Вне префикса/панели — hook вызван.
        controller.onPanelOwnershipChanged(false)
        assertTrue(controller.handleRawCommit("a"))
        assertEquals(listOf("a"), seen)
    }

    @Test
    fun imeSourceUsesImeKeymapWhenSet() {
        val controller = controller()
        val seen = mutableListOf<KeyInput>()
        controller.onUnboundInput = { seen += it }
        // Легаси-слой IME (T-328): псевдоним связан командой — hook не вызван.
        controller.imeKeymap = Keymaps.mode(com.example.andromacs.core.keys.KeyMode.PANEL).apply {
            bind(
                com.example.andromacs.core.keys.Chord(KeyCode.N),
                com.example.andromacs.core.keys.Binding.Command("next-line"),
            )
        }
        controller.inject(KeyInput.commit('n'))
        assertTrue(seen.isEmpty())
        // Key-событие аппаратным путём псевдонимов не видит — текст.
        controller.inject(KeyInput(key = KeyCode.N, char = null, mods = Mods.NONE, source = InputSource.HARDWARE))
        assertEquals(1, seen.size)
    }
}