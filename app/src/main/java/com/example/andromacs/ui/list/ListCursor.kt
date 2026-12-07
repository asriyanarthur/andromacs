package com.example.andromacs.ui.list

import com.example.andromacs.ui.edit.Regions

/**
 * Общий курсор списковых поверхностей (S-059 FR-3, T-315).
 *
 * Повестка выращивала эту механику первой (S-053: `cursorKey`, `n`/`p`,
 * `C-l`, автоскролл по строкам). T-315 выносит **позицию в списке** и
 * **навигацию** в одну чистую модель, чтобы outline, `*Occur*`,
 * `*Clocktable*` и результаты поиска получили тот же курсор, что повестка, а
 * не четыре разных копии.
 *
 * Все функции — чистые: [items] — список ключей строк в ПОРЯДКЕ ОТОБРАЖЕНИЯ
 * (без заголовков/часовых линий: ключи только для настоящих строк). Курсор
 * хранится **ключом**, а не индексом, потому что ключи переживают пересборку
 * списка (S-053 FR-8), а индексы — нет.
 */
object ListCursor {

    /**
     * Смещение позиции курсора по строкам.
     *
     * [PAGE] — страница (`C-v`/`M-v`): экран передаёт реальную высоту
     * viewport в строках, модель её только передаёт наверх
     * ([moveByPage]); сама модель не знает про пиксели. [BUFFER_END] —
     * `M->`, [BUFFER_START] — `M-<`.
     */
    enum class Step(val rows: Int) {
        PREVIOUS(-1),
        NEXT(+1),
        PAGE_UP(0),
        PAGE_DOWN(0),
        START(0),
        END(0),
    }

    /** Итог [move]: новый ключ (может совпасть со старым на границе) и факт упора. */
    data class MoveResult(val key: String?, val boundary: Boolean)

    /**
     * Ставит курсор, если ключ есть в списке; `null`/неизвестный — первый
     * ключ (или `null` для пустого списка). Тап по строке идёт через эту
     * функцию (S-059 FR-3: тап ставит point).
     */
    fun place(items: List<String>, key: String?): String? {
        if (items.isEmpty()) return null
        return key?.takeIf { it in items } ?: items.first()
    }

    /**
     * Двигает курсор на [delta] строк (S-053 FR-2: без заворота, упор в
     * границах). `currentKey == null`/неизвестный → первый (delta ≥ 0) или
     * последний (delta < 0) — вход «с краю» в направлении движения.
     */
    fun moveBy(items: List<String>, currentKey: String?, delta: Int): MoveResult {
        if (items.isEmpty()) return MoveResult(key = null, boundary = true)
        val index = currentKey?.let { items.indexOf(it) }?.takeIf { it >= 0 }
            ?: return MoveResult(
                key = if (delta < 0) items.last() else items.first(),
                boundary = false,
            )
        if (delta == 0) return MoveResult(key = items[index], boundary = false)
        val target = index + delta
        val clamped = target.coerceIn(0, items.lastIndex)
        return MoveResult(key = items[clamped], boundary = clamped != target)
    }

    /**
     * Страница: `C-v`/`M-v` сдвигают на [pageRows] строк, но всегда хотя бы на
     * одну (защита от вырожденного viewport); границы — как у [moveBy]
     * (S-059 FR-3).
     */
    fun moveByPage(
        items: List<String>,
        currentKey: String?,
        pageRows: Int,
        down: Boolean,
    ): MoveResult {
        val step = pageRows.coerceAtLeast(1).let { if (down) it else -it }
        return moveBy(items, currentKey, step)
    }

    /** `M-<`: первая строка; `M->`: последняя (S-059 §7). */
    fun start(items: List<String>): MoveResult =
        MoveResult(key = items.firstOrNull(), boundary = items.isEmpty())

    fun end(items: List<String>): MoveResult =
        MoveResult(key = items.lastOrNull(), boundary = items.isEmpty())

    /**
     * Смещение строк для [step] без знания viewport: страницы возвращают
     * `null` — их считает экран по своей высоте ([moveByPage]), клавиши
     * строк/границ — целым смещением или `null` (граница — отдельный вызов
     * [start]/[end]).
     */
    fun deltaOf(step: Step): Int? = when (step) {
        Step.PREVIOUS -> -1
        Step.NEXT -> +1
        Step.PAGE_UP, Step.PAGE_DOWN, Step.START, Step.END -> null
    }

    /**
     * Индекс [key] в [items], либо `-1`. Экран использует его для прокрутки
     * (`LazyListState.scrollToItem`) и для отрисовки подсветки.
     */
    fun indexOf(items: List<String>, key: String?): Int {
        if (key == null) return -1
        return items.indexOf(key)
    }

    /**
     * Диапазон строк региона (S-059 FR-3/FR-4): mark-строка и point-строка
     * INCLUSIVE, порядок нормализован. Ключи на краях, которых больше нет в
     * [items] (пересборка), прижимаются к ближайшему существующему — модель
     * не бросает и не теряет регион целиком (S-059 §8, edge «смена экрана»).
     */
    fun regionRows(items: List<String>, markKey: String?, pointKey: String?): IntRange? {
        if (items.isEmpty()) return null
        val markIndex = indexOf(items, markKey).takeIf { it >= 0 }
            ?: indexOf(items, pointKey).takeIf { it >= 0 }
            ?: 0
        val pointIndex = indexOf(items, pointKey).takeIf { it >= 0 } ?: markIndex
        return Regions.rowRange(markIndex, pointIndex)
    }

    /**
     * Текст региона строк (S-059 FR-4): строка на запись, `\n` между ними.
     * [textOf] достаёт ДИСПЛЕЙНЫЙ текст строки из модели, а не из Compose
     * (S-059 NFR-1: копия за пределами viewport). `null` — пустой список.
     */
    fun regionText(
        items: List<String>,
        markKey: String?,
        pointKey: String?,
        textOf: (String) -> String,
    ): String? {
        val rows = regionRows(items, markKey, pointKey) ?: return null
        return rows.map { index -> textOf(items[index]) }.joinToString("\n")
    }
}
