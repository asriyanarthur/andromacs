package com.example.andromacs.feature.versions

import com.example.andromacs.ui.edit.Region
import com.example.andromacs.ui.edit.Regions

/**
 * point/mark read-only текста снимка версии (S-059 FR-1…FR-8, T-316).
 *
 * Emacs-семантика — как в редакторе (T-314): `C-SPC` ставит mark в point,
 * движение расширяет регион `[mark, point]`, `M-w` копирует регион и снимает
 * mark, оставляя point на конце копии (`kill-ring-save`). Неизменяемый
 * объект: экран хранит один экземпляр в `mutableStateOf`, каждая команда —
 * новая копия. Текст снимка не редактируется: модели достаточно offset-ов.
 */
data class VersionCursor(val point: Int = 0, val mark: Int? = null) {

    /** Вписывает point/mark в текст длины [length] (устаревшие границы). */
    fun clampTo(length: Int): VersionCursor =
        copy(point = point.coerceIn(0, length), mark = mark?.coerceIn(0, length))

    /**
     * `C-SPC`: mark = point (регион пуст). Повторный при активном регионе
     * **снимает** его (Emacs `deactivate-mark`, dogfood T-314 круг 2).
     */
    fun setMark(): VersionCursor = if (mark != null) copy(mark = null) else copy(mark = point)

    /** `C-g`, тап, смена снимка — регион снят, point на месте. */
    fun clearMark(): VersionCursor = copy(mark = null)

    /** Движение: point = [newPoint], mark остаётся — регион растягивается. */
    fun moved(newPoint: Int, length: Int): VersionCursor =
        copy(point = newPoint.coerceIn(0, length))

    /**
     * После `M-w` (Emacs `kill-ring-save`): mark снят, point — на конце
     * копии, чтобы следующее движение шло оттуда (dogfood T-314 круг 2).
     * Без региона — курсор не меняется.
     */
    fun afterCopy(): VersionCursor {
        val end = region()?.endExclusive ?: return this
        return VersionCursor(point = end)
    }

    /** Регион `[mark, point]` (границы отсортированы) или `null` — mark нет. */
    fun region(): Region? = mark?.let { Regions.of(it, point) }

    /**
     * Текст региона для `M-w`: `null` — mark нет или регион пуст (Emacs:
     * пустой регион не копируется, S-059 §8). Границы вписываются в текст.
     */
    fun regionText(text: String): String? {
        val region = region()?.takeIf { !it.isEmpty } ?: return null
        return region.clampTo(text.length).text(text)
    }

    companion object {

        /**
         * Визуально-строчное движение `C-n`/`C-p` (паритет редактора T-273:
         * шаг по ЭКРАННЫМ строкам при переносе, с goal column).
         *
         * @param currentLineStart/[currentLineEnd] границы текущей визуальной
         *   строки ([currentLineEnd] — видимый конец, без `\n`)
         * @param targetLineStart/[targetLineEnd] — строки назначения
         * @param goalColumn колонка от предыдущего вертикального шага;
         *   `null` — установить из текущей позиции (Emacs)
         * @return `(point назначения, goal column)`
         */
        fun verticalTarget(
            currentLineStart: Int,
            currentLineEnd: Int,
            targetLineStart: Int,
            targetLineEnd: Int,
            point: Int,
            goalColumn: Int?,
        ): Pair<Int, Int> {
            val goal = goalColumn
                ?: (point - currentLineStart).coerceIn(0, (currentLineEnd - currentLineStart).coerceAtLeast(0))
            val target = targetLineStart + minOf(goal, (targetLineEnd - targetLineStart).coerceAtLeast(0))
            return target to goal
        }
    }
}

/**
 * Видимость строк снимка после страницы (S-058 FR-3 + FR-8): point остаётся
 * на своей строке, пока она видна; уехал за viewport — прижимается к первой
 * (страница вниз) или последней (вверх) ЦЕЛИКОМ видимой строке.
 *
 * Функции чистые: границы строк передаёт экран (`onTextLayout`), поиск —
 * двоичный: снимок бывает длинным (тысячи строк), линейный проход на каждую
 * страницу не нужен.
 */
object VersionViewport {

    /** Первая ЦЕЛИКОМ видимая строка: наименьшая `l` с `top(l) ≥ scrollTop`. */
    fun firstFullyVisibleLine(lineCount: Int, topOf: (Int) -> Int, scrollTop: Int): Int? {
        var low = 0
        var high = lineCount - 1
        var found: Int? = null
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (topOf(mid) >= scrollTop) {
                found = mid
                high = mid - 1
            } else {
                low = mid + 1
            }
        }
        return found
    }

    /** Последняя ЦЕЛИКОМ видимая строка: наибольшая `l` с `bottom(l) ≤ viewportBottom`. */
    fun lastFullyVisibleLine(lineCount: Int, bottomOf: (Int) -> Int, viewportBottom: Int): Int? {
        var low = 0
        var high = lineCount - 1
        var found: Int? = null
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (bottomOf(mid) <= viewportBottom) {
                found = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return found
    }

    /** Строка целиком внутри `[scrollTop, viewportBottom]`. */
    fun lineVisible(top: Int, bottom: Int, scrollTop: Int, viewportBottom: Int): Boolean =
        top >= scrollTop && bottom <= viewportBottom

    /**
     * Куда прижать point после страницы: `null` — строка point видна (не
     * двигаем); иначе первая/последняя целиком видимая строка (если есть).
     */
    fun clampLine(
        pointLineVisible: Boolean,
        firstFullyVisible: () -> Int?,
        lastFullyVisible: () -> Int?,
        down: Boolean,
    ): Int? {
        if (pointLineVisible) return null
        return if (down) firstFullyVisible() else lastFullyVisible()
    }
}
