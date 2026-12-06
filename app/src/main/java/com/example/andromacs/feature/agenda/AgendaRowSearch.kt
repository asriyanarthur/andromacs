package com.example.andromacs.feature.agenda

/**
 * Литеральный isearch повестки (S-058 FR-5, T-312): поиск по **отображаемому**
 * тексту строк (заголовок, категория, лидер) — не org-query, не regex.
 *
 * Чистые функции: строки передаёт экран в порядке списка (только настоящие
 * строки — заголовки дней, сетка часов и линия `now` не матчатся, P-003 §2.1).
 * Регистр не важен; пустой/пробельный запрос не даёт матчей (счётчик `0/0`).
 */
object AgendaRowSearch {

    /**
     * Порядковые номера строк (среди настоящих строк), чей текст содержит
     * [query], в порядке списка. O(строк × длина запроса) — на каждый ввод
     * символа, без regex.
     */
    fun matchRows(rowTexts: List<String>, query: String): List<Int> {
        if (query.isBlank()) return emptyList()
        val needle = query.trim()
        return rowTexts.indices.filter { index -> rowTexts[index].contains(needle, ignoreCase = true) }
    }

    /**
     * Следующий/предыдущий матч с заворотом по кругу (Emacs isearch
     * `wrap-around`): [current] — 0-based индекс текущего матча. Пустой список
     * матчей — `0`.
     */
    fun step(current: Int, size: Int, forward: Boolean): Int {
        if (size <= 0) return 0
        val base = current.coerceIn(0, size - 1)
        return if (forward) (base + 1) % size else (base - 1 + size) % size
    }
}
