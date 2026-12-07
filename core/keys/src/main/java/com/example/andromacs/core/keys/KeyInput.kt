package com.example.andromacs.core.keys

/** Состояние модификаторов ввода (S-060 FR-2). */
data class Mods(
    val ctrl: Boolean = false,
    val alt: Boolean = false,
    val shift: Boolean = false,
    val meta: Boolean = false,
) {
    val any: Boolean get() = ctrl || alt || shift || meta

    companion object {
        val NONE = Mods()
    }
}

/** Откуда пришло событие — для журнала `source=hardware|ime` (S-060 FR-9). */
enum class InputSource { HARDWARE, IME, CONTEXT }

/**
 * Единица ввода: один из источников (key-событие, IME-коммит, удаление,
 * контекстное действие) приведён к одному виду (S-060 FR-2).
 * `key` и `char` взаимно дополняют: key-событие даёт клавишу, коммит —
 * символ; оба не бывают null.
 */
data class KeyInput(
    val key: KeyCode?,
    val char: Char?,
    val mods: Mods,
    val source: InputSource,
) {
    init {
        require(key != null || char != null) { "KeyInput требует key или char" }
    }

    companion object {
        fun key(key: KeyCode, mods: Mods = Mods.NONE, source: InputSource = InputSource.HARDWARE) =
            KeyInput(key = key, char = null, mods = mods, source = source)

        fun commit(char: Char, mods: Mods = Mods.NONE) =
            KeyInput(key = null, char = char, mods = mods, source = InputSource.IME)
    }
}
