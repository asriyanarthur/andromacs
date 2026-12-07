package com.example.andromacs.core.keys

/**
 * Окно хорды (S-060 FR-3). Факты спайка T-325 на устройстве владельца:
 *
 *  - латиница/аппаратная несут модификатор прямо в metaState key-события
 *    (`DOWN 113 meta=0x3000 → DOWN 34 meta=0x3000 → UP → UP`) — окно им
 *    не нужно, модификатор читается из события;
 *  - ЙЦУКЕН деградирует до коммита: `DOWN Ctrl → commitText[а] → UP Ctrl` —
 *    коммит приходит ВНУТРИ окна DOWN→UP (гипотеза P-005 §2.2 подтверждена).
 *
 * Машина держит окно только для привязки коммитов; смена экрана/панели
 * сбрасывает её (reset() вызывает хост).
 */
class ModifierMachine {

    private val down = mutableSetOf<KeyCode>()

    /** Key-событие модификатора; автоповтор DOWN игнорируется.
     *  Shift окном не tracked — для коммитов его несёт регистр символа. */
    fun onKeyEvent(key: KeyCode, action: KeyAction, repeat: Int) {
        if (key != KeyCode.CTRL && key != KeyCode.ALT && key != KeyCode.META) return
        when (action) {
            KeyAction.DOWN -> if (repeat == 0) down += key
            KeyAction.UP -> down -= key
        }
    }

    /** Модификаторы, удерживаемые сейчас (Ctrl/Alt/Meta; Shift коммита
     *  несёт регистр символа — см. [KeyNormalizer]). */
    fun currentMods(): Mods = Mods(
        ctrl = KeyCode.CTRL in down,
        alt = KeyCode.ALT in down,
        meta = KeyCode.META in down,
    )

    /** Окно «залипло» (IME умер на DOWN и т.п.)? Хост сбрасывает по
     *  смене экрана/открытию панели — как MetaPrefix (T-313). */
    val isEmpty: Boolean get() = down.isEmpty()

    fun reset() {
        down.clear()
    }
}
