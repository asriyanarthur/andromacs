package com.example.andromacs.ui.keys

import androidx.compose.ui.input.key.Key

/**
 * Префикс `M-s` (Emacs `search-map`) — `M-s o` = occur (S-058 FR-6, T-313).
 *
 * `M-s` — не одиночная клавиша, а префикс + вторая клавиша. На экранной
 * клавиатуре (Unexpected Keyboard) `Alt+s` приходит key-событием, а `o` —
 * обычным IME-коммитом, поэтому состояние живёт между источниками ввода:
 * [arm] взводит, [take] разбирает следующую клавишу.
 *
 * Семантика:
 * - второй символ `o` — [Take.Occur];
 * - любой другой символ поглощается (Emacs: «M-s x is undefined») и префикс
 *   сбрасывается — в текст ничего не вставляется;
 * - таймаут [TIMEOUT_MS] — страховка от «забытого» префикса: опоздавший
 *   символ обычный ([Take.Pass]), сам `M-s` в текст не попадает никогда;
 * - смена экрана убивает состояние вместе с композицией.
 *
 * Без Compose-зависимостей (кроме [Key] в предикате) — тестируется на JVM.
 */
class MetaPrefix(private val timeoutMs: Long = TIMEOUT_MS) {

    private var armedAtMs: Long? = null

    /** Взведён ли префикс (для подсказки; таймаут проверяет [take]). */
    val isArmed: Boolean get() = armedAtMs != null

    /** `M-s` нажат: взводит (перевзводит) префикс. */
    fun arm(nowMs: Long = System.currentTimeMillis()) {
        armedAtMs = nowMs
    }

    /** Сброс: открытие панели/диалога, экран ушёл. */
    fun reset() {
        armedAtMs = null
    }

    /** Итог следующей клавиши после `M-s`. */
    enum class Take {
        /** Префикса не было (или истёк) — клавиша обычная. */
        PASS,

        /** Символ поглощён, в текст не попадает. */
        ABSORBED,

        /** `M-s o` — occur. */
        OCCUR,
    }

    /**
     * Разбирает клавишу, пришедшую после `M-s`. Префикс снимается в любом
     * случае. [char] — символ (`null` у служебной клавиши: поглощается).
     */
    fun take(char: Char?, nowMs: Long = System.currentTimeMillis()): Take {
        val armedAt = armedAtMs ?: return Take.PASS
        armedAtMs = null
        if (nowMs < armedAt || nowMs - armedAt > timeoutMs) return Take.PASS
        return if (char == 'o') Take.OCCUR else Take.ABSORBED
    }

    companion object {
        /** Страховочный таймаут префикса (S-058 FR-6). */
        const val TIMEOUT_MS = 2_000L

        /** Это `M-s`? Alt/Meta + физическая `S` или символ `s` (без Ctrl). */
        fun isMetaS(key: Key?, char: Char?, ctrl: Boolean, alt: Boolean): Boolean =
            alt && !ctrl && (key == Key.S || char?.lowercaseChar() == 's')
    }
}
