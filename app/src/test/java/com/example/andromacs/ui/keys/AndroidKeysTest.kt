package com.example.andromacs.ui.keys

import android.view.KeyEvent
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.core.keys.ContextActionId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Адаптер Android → :core:keys (T-327 AC-2): keyCode/metaState/context —
 * формы из журнала спайка T-325 (0x3000 = Ctrl, 0x12 = Alt).
 */
class AndroidKeysTest {

    @Test
    fun keyCodesMap() {
        assertEquals(KeyCode.A, AndroidKeys.toKeyCode(KeyEvent.KEYCODE_A))
        assertEquals(KeyCode.F, AndroidKeys.toKeyCode(KeyEvent.KEYCODE_F))
        assertEquals(KeyCode.X, AndroidKeys.toKeyCode(KeyEvent.KEYCODE_X))
        assertEquals(KeyCode.DIGIT2, AndroidKeys.toKeyCode(KeyEvent.KEYCODE_2))
        assertEquals(KeyCode.SPACE, AndroidKeys.toKeyCode(KeyEvent.KEYCODE_SPACE))
        assertEquals(KeyCode.ENTER, AndroidKeys.toKeyCode(KeyEvent.KEYCODE_ENTER))
        assertEquals(KeyCode.BACKSPACE, AndroidKeys.toKeyCode(KeyEvent.KEYCODE_DEL))
        assertEquals(KeyCode.DELETE, AndroidKeys.toKeyCode(KeyEvent.KEYCODE_FORWARD_DEL))
        assertEquals(KeyCode.COMMA, AndroidKeys.toKeyCode(KeyEvent.KEYCODE_COMMA))
        assertEquals(KeyCode.PAGE_DOWN, AndroidKeys.toKeyCode(KeyEvent.KEYCODE_PAGE_DOWN))
        assertEquals(KeyCode.HOME, AndroidKeys.toKeyCode(KeyEvent.KEYCODE_MOVE_HOME))
    }

    @Test
    fun modifiersCollapseBySide() {
        // Журнал владельца: 113 = CTRL_LEFT, 57 = ALT_LEFT.
        assertEquals(KeyCode.CTRL, AndroidKeys.toKeyCode(KeyEvent.KEYCODE_CTRL_LEFT))
        assertEquals(KeyCode.CTRL, AndroidKeys.toKeyCode(KeyEvent.KEYCODE_CTRL_RIGHT))
        assertEquals(KeyCode.ALT, AndroidKeys.toKeyCode(KeyEvent.KEYCODE_ALT_LEFT))
        assertEquals(KeyCode.ALT, AndroidKeys.toKeyCode(KeyEvent.KEYCODE_ALT_RIGHT))
    }

    @Test
    fun unknownKeyCodeIsNull() {
        assertNull(AndroidKeys.toKeyCode(KeyEvent.KEYCODE_UNKNOWN))
        assertNull(AndroidKeys.toKeyCode(0xdeadbeef.toInt()))
    }

    @Test
    fun modsFromSpikeMetaStates() {
        // 0x3000 = META_CTRL_ON | META_CTRL_LEFT_ON (хорда C-f владельца).
        val ctrl = AndroidKeys.toMods(KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
        assertTrue(ctrl.ctrl)
        assertFalse(ctrl.alt)

        // 0x12 = META_ALT_ON | META_ALT_LEFT_ON (M-x владельца).
        val alt = AndroidKeys.toMods(KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON)
        assertTrue(alt.alt)
        assertFalse(alt.ctrl)

        assertTrue(AndroidKeys.toMods(0).ctrl.not() && AndroidKeys.toMods(0).alt.not())
        assertFalse(AndroidKeys.toMods(0).any)
    }

    @Test
    fun modsCombine() {
        val mods = AndroidKeys.toMods(KeyEvent.META_CTRL_ON or KeyEvent.META_ALT_ON or KeyEvent.META_SHIFT_ON)
        assertTrue(mods.ctrl && mods.alt && mods.shift)
    }

    @Test
    fun contextActionsMap() {
        assertEquals(ContextActionId.COPY, AndroidKeys.toContextAction(android.R.id.copy))
        assertEquals(ContextActionId.PASTE, AndroidKeys.toContextAction(android.R.id.paste))
        assertEquals(ContextActionId.SELECT_ALL, AndroidKeys.toContextAction(android.R.id.selectAll))
        assertEquals(ContextActionId.SELECT_TEXT_MODE, AndroidKeys.toContextAction(android.R.id.selectTextMode))
        assertEquals(ContextActionId.UNKNOWN, AndroidKeys.toContextAction(0))
    }
}
