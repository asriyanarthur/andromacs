package com.example.andromacs.ui.keys

import android.view.KeyEvent
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.core.keys.ContextActionId
import com.example.andromacs.core.keys.Mods

/**
 * Адаптер Android → `:core:keys` (S-060 FR-1/FR-2, T-327): keyCode и
 * metaState не входят в ядро — маппинг живёт в `:app`. Модификаторы
 * схлопнуты по сторонам (левый Ctrl = правый Ctrl).
 */
object AndroidKeys {

    fun toKeyCode(keyCode: Int): KeyCode? = when (keyCode) {
        KeyEvent.KEYCODE_A -> KeyCode.A
        KeyEvent.KEYCODE_B -> KeyCode.B
        KeyEvent.KEYCODE_C -> KeyCode.C
        KeyEvent.KEYCODE_D -> KeyCode.D
        KeyEvent.KEYCODE_E -> KeyCode.E
        KeyEvent.KEYCODE_F -> KeyCode.F
        KeyEvent.KEYCODE_G -> KeyCode.G
        KeyEvent.KEYCODE_H -> KeyCode.H
        KeyEvent.KEYCODE_I -> KeyCode.I
        KeyEvent.KEYCODE_J -> KeyCode.J
        KeyEvent.KEYCODE_K -> KeyCode.K
        KeyEvent.KEYCODE_L -> KeyCode.L
        KeyEvent.KEYCODE_M -> KeyCode.M
        KeyEvent.KEYCODE_N -> KeyCode.N
        KeyEvent.KEYCODE_O -> KeyCode.O
        KeyEvent.KEYCODE_P -> KeyCode.P
        KeyEvent.KEYCODE_Q -> KeyCode.Q
        KeyEvent.KEYCODE_R -> KeyCode.R
        KeyEvent.KEYCODE_S -> KeyCode.S
        KeyEvent.KEYCODE_T -> KeyCode.T
        KeyEvent.KEYCODE_U -> KeyCode.U
        KeyEvent.KEYCODE_V -> KeyCode.V
        KeyEvent.KEYCODE_W -> KeyCode.W
        KeyEvent.KEYCODE_X -> KeyCode.X
        KeyEvent.KEYCODE_Y -> KeyCode.Y
        KeyEvent.KEYCODE_Z -> KeyCode.Z
        KeyEvent.KEYCODE_0 -> KeyCode.DIGIT0
        KeyEvent.KEYCODE_1 -> KeyCode.DIGIT1
        KeyEvent.KEYCODE_2 -> KeyCode.DIGIT2
        KeyEvent.KEYCODE_3 -> KeyCode.DIGIT3
        KeyEvent.KEYCODE_4 -> KeyCode.DIGIT4
        KeyEvent.KEYCODE_5 -> KeyCode.DIGIT5
        KeyEvent.KEYCODE_6 -> KeyCode.DIGIT6
        KeyEvent.KEYCODE_7 -> KeyCode.DIGIT7
        KeyEvent.KEYCODE_8 -> KeyCode.DIGIT8
        KeyEvent.KEYCODE_9 -> KeyCode.DIGIT9
        KeyEvent.KEYCODE_SPACE -> KeyCode.SPACE
        KeyEvent.KEYCODE_ENTER -> KeyCode.ENTER
        KeyEvent.KEYCODE_TAB -> KeyCode.TAB
        KeyEvent.KEYCODE_DEL -> KeyCode.BACKSPACE
        KeyEvent.KEYCODE_FORWARD_DEL -> KeyCode.DELETE
        KeyEvent.KEYCODE_ESCAPE -> KeyCode.ESCAPE
        KeyEvent.KEYCODE_COMMA -> KeyCode.COMMA
        KeyEvent.KEYCODE_PERIOD -> KeyCode.PERIOD
        KeyEvent.KEYCODE_SLASH -> KeyCode.SLASH
        KeyEvent.KEYCODE_SEMICOLON -> KeyCode.SEMICOLON
        KeyEvent.KEYCODE_APOSTROPHE -> KeyCode.APOSTROPHE
        KeyEvent.KEYCODE_LEFT_BRACKET -> KeyCode.LEFT_BRACKET
        KeyEvent.KEYCODE_RIGHT_BRACKET -> KeyCode.RIGHT_BRACKET
        KeyEvent.KEYCODE_BACKSLASH -> KeyCode.BACKSLASH
        KeyEvent.KEYCODE_GRAVE -> KeyCode.GRAVE
        KeyEvent.KEYCODE_MINUS -> KeyCode.MINUS
        KeyEvent.KEYCODE_EQUALS -> KeyCode.EQUAL
        KeyEvent.KEYCODE_DPAD_UP -> KeyCode.ARROW_UP
        KeyEvent.KEYCODE_DPAD_DOWN -> KeyCode.ARROW_DOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> KeyCode.ARROW_LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> KeyCode.ARROW_RIGHT
        KeyEvent.KEYCODE_PAGE_UP -> KeyCode.PAGE_UP
        KeyEvent.KEYCODE_PAGE_DOWN -> KeyCode.PAGE_DOWN
        KeyEvent.KEYCODE_MOVE_HOME -> KeyCode.HOME
        KeyEvent.KEYCODE_MOVE_END -> KeyCode.END
        KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT -> KeyCode.CTRL
        KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT -> KeyCode.ALT
        KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> KeyCode.SHIFT
        KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_META_RIGHT -> KeyCode.META
        else -> null
    }

    /** metaState → Mods; форма из журнала спайка T-325: 0x3000 = Ctrl, 0x12 = Alt. */
    fun toMods(metaState: Int): Mods = Mods(
        ctrl = (metaState and KeyEvent.META_CTRL_MASK) != 0,
        alt = (metaState and KeyEvent.META_ALT_MASK) != 0,
        shift = (metaState and KeyEvent.META_SHIFT_MASK) != 0,
        meta = (metaState and KeyEvent.META_META_MASK) != 0,
    )

    /** `performContextMenuAction` → контекстные действия ядра. */
    fun toContextAction(id: Int): ContextActionId = when (id) {
        android.R.id.copy -> ContextActionId.COPY
        android.R.id.paste -> ContextActionId.PASTE
        android.R.id.selectAll -> ContextActionId.SELECT_ALL
        android.R.id.selectTextMode -> ContextActionId.SELECT_TEXT_MODE
        else -> ContextActionId.UNKNOWN
    }
}
