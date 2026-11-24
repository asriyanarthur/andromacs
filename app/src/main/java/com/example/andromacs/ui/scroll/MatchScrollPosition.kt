package com.example.andromacs.ui.scroll

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import kotlin.math.roundToInt

/**
 * Позиционирование строки текущего матча поиска на ~10% высоты viewport
 * сверху (S-043 FR-5, ред. 2026-11-24, T-262).
 *
 * Почему не только `scrollToItem` (root-cause T-262): `LazyListState
 * .scrollToItem(index, offset)` доводит строку до нужного отступа, только
 * когда она НЕ видима. Уже видимая строка остаётся на месте — поэтому у
 * владельца «10% верха» работало лишь для первого вхождения, а следующие
 * (соседние, обычно уже видимые) не двигались.
 *
 * Правило (единое для outline и occur):
 * - строка видна ([LazyListState.layoutInfo] → `visibleItemsInfo`) →
 *   относительный `scrollBy(item.offset - topGap)`: контент всегда сдвигается
 *   на дельту, даже если строка уже на экране;
 * - строка не видна → `scrollToItem(index, -topGap)` (отрицательный offset
 *   ставит верх строки НИЖЕ верха viewport на этот зазор).
 *
 * Чистая математика ([MatchScrollPosition]) вынесена из Compose, чтобы
 * покрываться JVM-тестом (`MatchScrollPositionTest`).
 */
object MatchScrollPosition {

    /** Доля высоты viewport между верхом списка и верхом строки матча. */
    const val GAP_FRACTION: Float = 0.1f

    /**
     * Отступ строки матча от верха viewport в px; 0, пока высота неизвестна
     * (первый проход LaunchedEffect до layout).
     */
    fun topGap(viewportHeight: Int, fraction: Float = GAP_FRACTION): Int =
        if (viewportHeight > 0) (viewportHeight * fraction).roundToInt() else 0

    /**
     * Сдвиг контента в px для ВИДИМОЙ строки [index], чтобы её верх встал на
     * [topGap]: положительный — контент вперёд (строка поднимается), отрицательный
     * — назад. `null` — строки нет среди видимых (нужен `scrollToItem`).
     */
    fun visibleScrollDelta(
        visibleOffsets: Map<Int, Int>,
        index: Int,
        topGap: Int,
    ): Int? = visibleOffsets[index]?.let { offset -> offset - topGap }

    /**
     * Нижний отступ скроллируемого контента, пока открыта панель поиска
     * (S-043 FR-5, ред. T-262, круг 2): без него матч у КОНЦА списка/документа
     * не может подняться на [topGap] — скролл клампится последней строкой
     * (dogfood: «10% только у первого, остальные непонятно где»).
     *
     * Отступ ≈ высота viewport − [topGap]: этого достаточно, чтобы любая строка
     * (в т.ч. последняя) встала на ~10% верха. Панель закрыта → 0 (обычный
     * просмотр не меняется).
     */
    fun bottomPadding(
        viewportHeight: Int,
        findOpen: Boolean,
        fraction: Float = GAP_FRACTION,
    ): Int = if (!findOpen || viewportHeight <= 0) {
        0
    } else {
        (viewportHeight - topGap(viewportHeight, fraction)).coerceAtLeast(0)
    }
}

/**
 * Ставит строку [index] на ~[fraction] высоты viewport сверху — ВСЕГДА, в том
 * числе когда строка уже видна (см. [MatchScrollPosition]).
 */
suspend fun LazyListState.scrollRowToTopGap(
    index: Int,
    fraction: Float = MatchScrollPosition.GAP_FRACTION,
) {
    val gap = MatchScrollPosition.topGap(layoutInfo.viewportSize.height, fraction)
    val delta = MatchScrollPosition.visibleScrollDelta(
        visibleOffsets = layoutInfo.visibleItemsInfo.associate { item -> item.index to item.offset },
        index = index,
        topGap = gap,
    )
    if (delta != null) {
        // Видимая строка: только относительный сдвиг её двигает.
        scrollBy(delta.toFloat())
    } else {
        scrollToItem(index, -gap)
    }
}
