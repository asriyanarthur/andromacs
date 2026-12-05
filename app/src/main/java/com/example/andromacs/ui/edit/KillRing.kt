package com.example.andromacs.ui.edit

/**
 * Внутренний kill-ring редактора (S-059 FR-5/FR-6, T-314).
 *
 * Emacs-семантика: [push] кладёт текст в голову (подряд идущие дубликаты НЕ
 * схлопываются — Emacs так делает), [head] — то, что вставит `C-y`,
 * [older] — следующий более старый элемент для `M-y` (yank-pop); после
 * самого старого цикл возвращается к голове. Ring живёт в памяти процесса,
 * системный буфер обмена сюда не импортируется (S-059 §3).
 *
 * Операции O(1) на `ArrayDeque`; размер ограничен [capacity] (по умолчанию 20,
 * Emacs `kill-ring-max` = 60, спека требует 20).
 */
class KillRing(val capacity: Int = DEFAULT_CAPACITY) {

    init {
        require(capacity > 0) { "capacity must be positive: $capacity" }
    }

    private val items = ArrayDeque<String>()

    /** Индекс текущего элемента для [older] (0 — голова после [push]). */
    private var olderIndex = 0

    val size: Int get() = items.size

    fun isEmpty(): Boolean = items.isEmpty()

    /** Голова ring — текст для вставки; `null` для пустого ring. */
    fun head(): String? = items.firstOrNull()

    /**
     * Кладёт [text] в голову ring. Пустой текст не кладётся (пустой регион —
     * не «kill», S-059 §8). Вытеснение — самый старый элемент.
     */
    fun push(text: String) {
        if (text.isEmpty()) return
        items.addFirst(text)
        while (items.size > capacity) items.removeLast()
        olderIndex = 0
    }

    /**
     * Следующий более старый элемент для yank-pop; после самого старого
     * возвращается к голове (Emacs `yank-pop` ходит по кругу). `null` — ring
     * пуст.
     */
    fun older(): String? {
        if (items.isEmpty()) return null
        olderIndex = (olderIndex + 1) % items.size
        return items[olderIndex]
    }

    /** Начинает цикл `M-y` заново с головы (после нового kill/yank). */
    fun resetCycle() {
        olderIndex = 0
    }

    fun clear() {
        items.clear()
        olderIndex = 0
    }

    companion object {
        /** Размер ring по S-059 FR-6. */
        const val DEFAULT_CAPACITY = 20
    }
}

/**
 * Полуоткрытый диапазон `[start, endExclusive)` в координатах LF-текста
 * редактора (S-059 FR-1, T-314). Отличается от [IntRange] явной границей:
 * пустой регион — `start == endExclusive` (Emacs: mark == point).
 */
data class Region(val start: Int, val endExclusive: Int) {

    val isEmpty: Boolean get() = endExclusive <= start

    val length: Int get() = (endExclusive - start).coerceAtLeast(0)

    /** Текст региона; сам регион должен быть уже приведён к границам текста. */
    fun text(full: String): String =
        full.substring(start.coerceIn(0, full.length), endExclusive.coerceIn(0, full.length))

    /** Тот же регион, вписанный в текст длины [limit] (сортированные границы). */
    fun clampTo(limit: Int): Region {
        val from = minOf(start, endExclusive).coerceIn(0, limit)
        val to = maxOf(start, endExclusive).coerceIn(0, limit)
        return Region(from, to)
    }
}

/**
 * Чистые помощники mark/region (S-059 FR-1, T-314).
 *
 * Текстовые поверхности (редактор, просмотр версии) работают с LF-offset-ами
 * через [of]/[Region.text]; списочные поверхности (повестка, outline, occur,
 * clocktable, поиск) — с идентификаторами строк через [rowRange] (T-315).
 */
object Regions {

    /** Регион между mark и point: границы отсортированы, пустой допускается. */
    fun of(mark: Int, point: Int): Region =
        Region(minOf(mark, point), maxOf(mark, point))

    /** Регион между mark и point, вписанный в текст длины [limit]. */
    fun of(mark: Int, point: Int, limit: Int): Region = of(mark, point).clampTo(limit)

    /** Текст между mark и point (для `M-w` в текстовых поверхностях). */
    fun text(full: String, mark: Int, point: Int): String =
        of(mark, point).clampTo(full.length).text(full)

    /**
     * Строки между mark-строкой и point-строкой, INCLUSIVE (списочные
     * поверхности): `C-SPC` на строке 3, `n` дважды → строки 3..5.
     */
    fun rowRange(markRow: Int, pointRow: Int): IntRange =
        minOf(markRow, pointRow)..maxOf(markRow, pointRow)
}
