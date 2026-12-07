package com.example.andromacs.ui.keys

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.example.andromacs.core.keys.Chord
import com.example.andromacs.core.keys.InputSource
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.core.keys.KeyInput
import com.example.andromacs.core.keys.KeyMode
import com.example.andromacs.core.keys.Keymap
import com.example.andromacs.core.keys.Keymaps
import com.example.andromacs.core.keys.Binding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * KeyHost (S-060 FR-1/FR-11, T-327 AC-2): инъекция резолвится командой;
 * View-пути (key-события, коммиты окна ЙЦУКЕН) дают тот же результат, что
 * инъекция; панель глушит всё, кроме экранных `C-s`/`C-r`/`C-g`;
 * Back не потребляется (OQ-S060-2).
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class KeyHostTest {

    @get:Rule
    val rule = createComposeRule()

    private val commands = mutableListOf<Pair<String, InputSource>>()

    private fun host(
        keymap: Keymap = Keymaps.root(),
        panelOwned: Boolean = false,
    ) {
        rule.setContent {
            val controller = androidx.compose.runtime.remember { KeyHostController("testhost", keymap) }
            KeyHost(
                controller = controller,
                keymap = keymap,
                onCommand = { name, source -> commands.add(name to source) },
                panelOwned = panelOwned,
            )
        }
        rule.waitForIdle()
    }

    private fun controller(): KeyHostController =
        KeyHostRegistry.current() ?: error("хост не скомпозирован")

    @Test
    fun injectedChordResolvesRootCommand() {
        host()
        controller().inject(KeyInput.key(KeyCode.V, com.example.andromacs.core.keys.Mods(ctrl = true)))
        assertEquals(listOf(Keymaps.CMD_SCROLL_UP to InputSource.HARDWARE), commands)
    }

    @Test
    fun cyrillicCommitChord_resolvesAsLatin() {
        host()
        // Хорда владельца из журнала спайка: `м` под Ctrl = C-v.
        controller().inject(KeyInput.commit('м', com.example.andromacs.core.keys.Mods(ctrl = true)))
        assertEquals(listOf(Keymaps.CMD_SCROLL_UP to InputSource.IME), commands)
    }

    @Test
    fun metaSPrefix_occurAndUndefinedAbsorb() {
        host()
        controller().inject(KeyInput.key(KeyCode.S, com.example.andromacs.core.keys.Mods(alt = true)))
        assertTrue("префикс ждёт вторую клавишу — команда не пришла", commands.isEmpty())

        controller().inject(KeyInput.key(KeyCode.O))
        assertEquals(listOf(Keymaps.CMD_OCCUR to InputSource.HARDWARE), commands)

        // «undefined key»: M-s x поглощается, префикс умирает.
        commands.clear()
        controller().inject(KeyInput.key(KeyCode.S, com.example.andromacs.core.keys.Mods(alt = true)))
        controller().inject(KeyInput.key(KeyCode.X))
        assertTrue(commands.isEmpty())
        // следующий символ — обычный, не в префиксе: 'x' в root не забиндина.
        controller().inject(KeyInput.key(KeyCode.O))
        assertTrue(commands.isEmpty())
    }

    @Test
    fun ctrlG_cancelsPrefixAndRunsQuit() {
        host()
        controller().inject(KeyInput.key(KeyCode.S, com.example.andromacs.core.keys.Mods(alt = true)))
        controller().inject(KeyInput.key(KeyCode.G, com.example.andromacs.core.keys.Mods(ctrl = true)))
        assertEquals(listOf(Keymaps.CMD_KEYBOARD_QUIT to InputSource.HARDWARE), commands)
    }

    @Test
    fun viewKeyEventPath_sameResultAsInjection() {
        host()
        val view = controller().view ?: error("View не создан")
        // Форма спайка: C-f аппаратной — key-событие с metaState.
        rule.runOnUiThread {
            view.offerKeyEvent(
                android.view.KeyEvent.KEYCODE_F,
                com.example.andromacs.core.keys.KeyAction.DOWN,
                android.view.KeyEvent.META_CTRL_ON or android.view.KeyEvent.META_CTRL_LEFT_ON,
                0,
                InputSource.HARDWARE,
            )
        }
        // root не биндит C-f — проверяем на забинденном C-v.
        rule.runOnUiThread {
            view.offerKeyEvent(
                android.view.KeyEvent.KEYCODE_V,
                com.example.andromacs.core.keys.KeyAction.DOWN,
                android.view.KeyEvent.META_CTRL_ON or android.view.KeyEvent.META_CTRL_LEFT_ON,
                0,
                InputSource.HARDWARE,
            )
        }
        assertEquals(listOf(Keymaps.CMD_SCROLL_UP to InputSource.HARDWARE), commands)
    }

    @Test
    fun viewCyrillicWindowPath_ownerSpikeShape() {
        host()
        val view = controller().view ?: error("View не создан")
        rule.runOnUiThread {
            // Журнал владельца, 12:26:10: DOWN Ctrl → commitText[а] → UP Ctrl.
            view.offerKeyEvent(
                android.view.KeyEvent.KEYCODE_CTRL_LEFT,
                com.example.andromacs.core.keys.KeyAction.DOWN,
                0,
                0,
                InputSource.IME,
            )
            view.offerCommit("а")   // позиция F → C-f; в root — не забиндина
            view.offerKeyEvent(
                android.view.KeyEvent.KEYCODE_CTRL_LEFT,
                com.example.andromacs.core.keys.KeyAction.UP,
                0,
                0,
                InputSource.IME,
            )
            // окно закрыто: тот же коммит — обычная буква
            view.offerCommit("а")
        }
        assertTrue("C-f не забиндина в root, обычная 'а' тоже — тишина", commands.isEmpty())

        // А забинденная позиция в окне — команда: C-v по ЙЦУКЕН = 'м'.
        rule.runOnUiThread {
            view.offerKeyEvent(
                android.view.KeyEvent.KEYCODE_CTRL_LEFT,
                com.example.andromacs.core.keys.KeyAction.DOWN,
                0,
                0,
                InputSource.IME,
            )
            view.offerCommit("м")
            view.offerKeyEvent(
                android.view.KeyEvent.KEYCODE_CTRL_LEFT,
                com.example.andromacs.core.keys.KeyAction.UP,
                0,
                0,
                InputSource.IME,
            )
        }
        assertEquals(listOf(Keymaps.CMD_SCROLL_UP to InputSource.IME), commands)
    }

    @Test
    fun panelModeGatesEverythingExceptScreenKeys() {
        val agenda = Keymaps.mode(KeyMode.AGENDA).apply {
            bind(Chord(KeyCode.T), Binding.Command("agenda-next-line"))
        }
        host(keymap = agenda)

        controller().inject(KeyInput.key(KeyCode.T))
        assertEquals("режим: своя команда работает", listOf("agenda-next-line" to InputSource.HARDWARE), commands)

        commands.clear()
        rule.runOnUiThread { controller().onPanelOwnershipChanged(true) }
        controller().inject(KeyInput.key(KeyCode.T))
        assertTrue("панель глушит буквы", commands.isEmpty())

        controller().inject(
            KeyInput.key(KeyCode.S, com.example.andromacs.core.keys.Mods(ctrl = true)),
        )
        assertEquals(
            "экранный C-s форвардится и в панели",
            listOf(Keymaps.CMD_ISEARCH_FORWARD to InputSource.HARDWARE),
            commands,
        )
    }

    @Test
    fun backIsNotConsumed() {
        host()
        val view = controller().view ?: error("View не создан")
        rule.runOnUiThread {
            val down = view.onKeyDown(
                android.view.KeyEvent.KEYCODE_BACK,
                android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_BACK),
            )
            val up = view.onKeyUp(
                android.view.KeyEvent.KEYCODE_BACK,
                android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_BACK),
            )
            assertFalse("Back не потребляется (OQ-S060-2)", down)
            assertFalse("Back не потребляется на UP", up)
        }
    }

    @Test
    fun injectionHelperFromScreenKeyTestSupport() {
        host()
        performKeyInput(KeyCode.V, ctrl = true)
        assertEquals(listOf(Keymaps.CMD_SCROLL_UP to InputSource.HARDWARE), commands)
    }

    @Test
    fun cyrillicChordHelper_ownerShape() {
        host()
        performCyrillicChord('м', ctrl = true)
        assertEquals(listOf(Keymaps.CMD_SCROLL_UP to InputSource.IME), commands)
    }
}
