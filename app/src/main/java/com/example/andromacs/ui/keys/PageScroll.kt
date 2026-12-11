package com.example.andromacs.ui.keys

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.withFrameNanos
import com.example.andromacs.core.logging.AppLog
import kotlin.math.max

/**
 * Страница `C-v`/`M-v` — `scroll-up-command`/`scroll-down-command` (S-058 FR-3,
 * T-311; ред. T-379).
 *
 * Emacs: едет **окно**, а не курсор — почти на весь экран с перекрытием в
 * [OVERLAP_ROWS] строки (`next-screen-context-lines` = 2), чтобы контекст не
 * рвался. Чистая арифметика живёт здесь (JVM-тест); прокрутка — [LazyListState]
 * через [animateScrollPage] (списки) или [ScrollState] через
 * [animateScrollPage] (текст снимка версии, отчёт `*Clocktable*`).
 *
 * В редакторе страницы остались прежними (S-047: там едет point) — задача
 * T-311 их не трогает.
 */
object PageScroll {

    /** Перекрытие страницы: сколько строк остаётся от предыдущего экрана. */
    const val OVERLAP_ROWS = 2

    /**
     * Сколько строк едет окно при [visibleRows] видимых строках: минимум одна
     * (вырожденный viewport — не ноль, иначе страница «мёртвая»).
     */
    fun pageRows(visibleRows: Int): Int = max(1, visibleRows - OVERLAP_ROWS)

    /**
     * Смещение окна для моноширинного текста с известной высотой строки:
     * `viewport − OVERLAP × lineHeight`. `0f` — в viewport меньше [OVERLAP_ROWS]
     * строк (страница инертна).
     */
    fun textDistancePx(viewportPx: Int, lineHeightPx: Float): Float {
        if (viewportPx <= 0 || lineHeightPx <= 0f) return 0f
        return (viewportPx - OVERLAP_ROWS * lineHeightPx).coerceAtLeast(0f)
    }

    /**
     * Какие видимые строки годятся для клампинга курсора. Вниз: все видимые.
     * Вверх: только ЦЕЛИКОМ видимые — нижняя строка может быть срезана
     * (как в Emacs), курсор на «одном пикселе строки» не ставим.
     * (T-379: доводки/snap больше нет — верхняя строка тоже может быть
     * срезанной, это осознанная цена, S-058 шапка.)
     */
    fun visibleRowIndices(
        visible: List<LazyListItemInfo>,
        viewportEndOffset: Int,
        down: Boolean,
    ): List<Int> = visible
        .filter { down || it.offset + it.size <= viewportEndOffset }
        .map { it.index }

    /**
     * Клампинг курсора после страницы (S-058 FR-3, Emacs `scroll-up-command`):
     * курсор остаётся на своей строке, пока она видна; уехал за viewport —
     * прижимается к первой (страница вниз) или последней (вверх) видимой
     * строке.
     *
     * @param cursorIndex индекс строки курсора в списке элементов (`-1` —
     *   курсора нет)
     * @param visibleRowIndices индексы видимых строк (без заголовков/часовых
     *   линий), в порядке отображения
     * @return индекс строки, куда поставить курсор, или `null` — курсор и так
     *   виден (двигать не нужно) / его нет / видимых строк нет
     */
    fun clampIndex(
        cursorIndex: Int,
        visibleRowIndices: List<Int>,
        down: Boolean,
    ): Int? {
        if (cursorIndex < 0) return null
        if (visibleRowIndices.any { it == cursorIndex }) return null
        return if (down) visibleRowIndices.firstOrNull() else visibleRowIndices.lastOrNull()
    }
}

/**
 * Страница списка (outline, `*Occur*`, повестка, результаты поиска): окно едет
 * на страницу **короткой прямой анимацией** (100 мс, линейная) — всегда в
 * нужную сторону, БЕЗ snap-back (T-379 круг 2, решение владельца: «сделай
 * чтобы анимация не была такая странная; в Emacs он всегда вниз уходит
 * и всё»).
 *
 * Прежние варианты (spring animateScrollBy + доводка по layoutInfo) читали
 * stale-проекцию и откатывали окно назад (T-377 → T-379: C-v залипал).
 * Теперь доводки нет вовсе; верхняя строка может остаться срезанной — как
 * нижняя в Emacs. Страница — по ЦЕЛИКОМ видимым строкам (window-height):
 * `средняя высота строки × (полные строки − 2)`. [isRow] отделяет настоящие
 * строки от заголовков/часовых линий повестки. Мгновенный scrollToItem
 * отклонён: краш «performMeasureAndLayout during measure layout» при вызове
 * внутри кадра.
 */
suspend fun LazyListState.animateScrollPage(
    down: Boolean,
    isRow: (LazyListItemInfo) -> Boolean = { true },
) {
    val info = layoutInfo
    val rows = info.visibleItemsInfo.filter(isRow)
    if (rows.isEmpty()) return
    // Страница — по ЦЕЛИКОМ видимым строкам (window-height в Emacs — полные
    // строки): срезанная снизу строка страницу не увеличивает.
    val fullRows = rows.count {
        it.offset >= info.viewportStartOffset && it.offset + it.size <= info.viewportEndOffset
    }
    val average = rows.sumOf { it.size }.toFloat() / rows.size
    val distance = average * PageScroll.pageRows(fullRows)
    if (distance <= 0f) return
    val beforeIndex = firstVisibleItemIndex
    val beforeOffset = firstVisibleItemScrollOffset
    // T-379 (круг 2, решение владельца): страница — короткая ПРЯМАЯ анимация
    // вперёд/назад (100 мс, линейная), БЕЗ snap-back и доводки по layoutInfo:
    // «сделай чтобы анимация не была такая странная; в Emacs он всегда вниз
    // уходит и всё». Прежние animateScrollBy(spring) + snapPageEdge читали
    // stale-проекцию и откатывали окно (T-377 → T-379: C-v залипал, «вниз,
    // потом вверх»). Теперь возврата нет конструктивно; верхняя строка может
    // остаться срезанной — как нижняя в Emacs. Мгновенный scrollToItem НЕ
    // используем: он падает «performMeasureAndLayout during measure layout»,
    // если вызван внутри кадра (instrumented-репродьюсер поймал).
    animateScrollBy(
        if (down) distance else -distance,
        animationSpec = tween(durationMillis = 100, easing = LinearEasing),
    )
    // T-379 debug (временно, снять после dogfood): факт каждой страницы.
    val after = "$firstVisibleItemIndex/$firstVisibleItemScrollOffset"
    android.util.Log.i(
        "T379",
        "down=$down distance=${distance.toInt()} before=$beforeIndex/$beforeOffset after=$after",
    )
    AppLog.event(
        "ui.page.debug",
        attributes = mapOf(
            "down" to down.toString(),
            "distance" to distance.toInt().toString(),
            "before" to "$beforeIndex/$beforeOffset",
            "after" to after,
        ),
    )
    // T-377: свежая проекция на выходе — pageCursor клампит point по видимым
    // строкам сразу после страницы.
    withFrameNanos { }
}

/**
 * Страница текста в обычном вертикальном скролле (просмотр версии — снимок
 * целиком в одном поле, отчёт `*Clocktable*`): `viewport − 2 строки`, с
 * доводкой до границы строки (строки одной высоты — она известна).
 *
 * @param viewportPx высота видимой области (её знает только разметка —
 *   `onSizeChanged`/`viewportSize`); [lineHeightPx] — высота строки текста
 *   (`onTextLayout`); [originPx] — смещение первой строки в скролле (отступ
 *   контента), по нему выравнивается верхний край.
 */
suspend fun ScrollState.animateScrollPage(
    down: Boolean,
    viewportPx: Int,
    lineHeightPx: Float,
    originPx: Float = 0f,
) {
    val distance = PageScroll.textDistancePx(viewportPx, lineHeightPx)
    if (distance <= 0f) return
    val before = value
    animateScrollBy(if (down) distance else -distance)
    if (value == before) return
    // Emacs листает целыми строками: верхний край — с ЦЕЛОЙ строки; срезанную
    // сверху строку докручиваем обратно (страница от этого чуть короче).
    // [originPx] — где в скролле начинается первая строка (отступ контента).
    val cut = ((value - originPx) % lineHeightPx).coerceAtLeast(0f)
    if (cut > 0.5f) animateScrollBy(-cut)
}
