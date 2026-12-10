package com.example.andromacs.core.keys

/**
 * Таблица раскладок (S-060 FR-4): нелатинский коммит переводится в позицию
 * QWERTY-клавиши для поиска команды (полный алфавит — не пять букв, долг
 * `imeCommandChar` из T-310/P-005 §2.1); вставка текста остаётся самим
 * символом. Регистр не влияет на позицию.
 */
object Layouts {

    private val CYR_TO_LAT: Map<Char, KeyCode> = buildMap {
        // Верхний ряд: Й Ц У К Е Н Г Ш Щ З Х Ъ
        put('й', KeyCode.Q)
        put('ц', KeyCode.W)
        put('у', KeyCode.E)
        put('к', KeyCode.R)
        put('е', KeyCode.T)
        put('н', KeyCode.Y)
        put('г', KeyCode.U)
        put('ш', KeyCode.I)
        put('щ', KeyCode.O)
        put('з', KeyCode.P)
        put('х', KeyCode.LEFT_BRACKET)
        put('ъ', KeyCode.RIGHT_BRACKET)
        // Домашний ряд: Ф Ы В А П Р О Л Д Ж Э
        put('ф', KeyCode.A)
        put('ы', KeyCode.S)
        put('в', KeyCode.D)
        put('а', KeyCode.F)
        put('п', KeyCode.G)
        put('р', KeyCode.H)
        put('о', KeyCode.J)
        put('л', KeyCode.K)
        put('д', KeyCode.L)
        put('ж', KeyCode.SEMICOLON)
        put('э', KeyCode.APOSTROPHE)
        // Нижний ряд: Я Ч С М И Т Ь Б Ю
        put('я', KeyCode.Z)
        put('ч', KeyCode.X)
        put('с', KeyCode.C)
        put('м', KeyCode.V)
        put('и', KeyCode.B)
        put('т', KeyCode.N)
        put('ь', KeyCode.M)
        put('б', KeyCode.COMMA)
        put('ю', KeyCode.PERIOD)
        put('ё', KeyCode.GRAVE)
    }

    /**
     * Позиция клавиши для поиска команды: ЙЦУКЕН → QWERTY, латиница и
     * цифры — сами; Enter экранных клавиатур приходит коммитом `'\n'`
     * (T-293) и маппится в ENTER; неизвестное — null.
     */
    fun keyFor(char: Char): KeyCode? {
        val lower = char.lowercaseChar()
        CYR_TO_LAT[lower]?.let { return it }
        return when (lower) {
            in 'a'..'z' -> KeyCode.entries.firstOrNull { it.name == lower.uppercaseChar().toString() }
            in '0'..'9' -> KeyCode.entries.firstOrNull { it.name == "DIGIT$lower" }
            ' ' -> KeyCode.SPACE
            '\n', '\r' -> KeyCode.ENTER
            else -> null
        }
    }

    /**
     * Печатный символ key-события для self-insert (S-065 FR-3, T-367):
     * обратная сторона [keyFor] для аппаратных клавиш без Ctrl/Alt — US-раскладка,
     * Shift даёт верхний регистр/символ. Непечатные клавиши (стрелки, Enter,
     * Tab, модификаторы…) — `null` (текст не вставляется). Коммиты IME несут
     * символ сами ([KeyInput.char]) и эту таблицу не используют.
     */
    fun charFor(key: KeyCode, shift: Boolean): Char? {
        if (key >= KeyCode.A && key <= KeyCode.Z) {
            val ch = 'a' + (key.ordinal - KeyCode.A.ordinal)
            return if (shift) ch.uppercaseChar() else ch
        }
        if (key >= KeyCode.DIGIT0 && key <= KeyCode.DIGIT9) {
            val digit = key.ordinal - KeyCode.DIGIT0.ordinal
            return if (shift) ")!@#$%^&*("[digit] else '0' + digit
        }
        return when (key) {
            KeyCode.SPACE -> ' '
            KeyCode.COMMA -> if (shift) '<' else ','
            KeyCode.PERIOD -> if (shift) '>' else '.'
            KeyCode.SLASH -> if (shift) '?' else '/'
            KeyCode.SEMICOLON -> if (shift) ':' else ';'
            KeyCode.APOSTROPHE -> if (shift) '"' else '\''
            KeyCode.LEFT_BRACKET -> if (shift) '{' else '['
            KeyCode.RIGHT_BRACKET -> if (shift) '}' else ']'
            KeyCode.BACKSLASH -> if (shift) '|' else '\\'
            KeyCode.GRAVE -> if (shift) '~' else '`'
            KeyCode.MINUS -> if (shift) '_' else '-'
            KeyCode.EQUAL -> if (shift) '+' else '='
            else -> null
        }
    }
}
