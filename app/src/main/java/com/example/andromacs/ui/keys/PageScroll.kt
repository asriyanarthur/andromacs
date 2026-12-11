package com.example.andromacs.ui.keys

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.withFrameNanos
import kotlin.math.abs
import kotlin.math.max

/**
 * Страница `C-v`/`M-v` — `scroll-up-command`/`scroll-down-command` (S-058 FR-3,
 * T-311).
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
     * Смещение окна в пикселях для списка: `viewport × pageRows / visibleRows`
     * — то же, что `viewport − OVERLAP × (средняя высота видимой строки)`.
     * `0f` — листать нечего (пустой viewport или ни одной видимой строки:
     * пустой/ещё не разложенный список — страницы инертны, без ошибок).
     */
    fun distancePx(viewportPx: Int, visibleRows: Int): Float {
        if (viewportPx <= 0 || visibleRows <= 0) return 0f
        return viewportPx * pageRows(visibleRows) / visibleRows.toFloat()
    }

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
     * Смещение окна по строкам: `(visible − 2) × средняя высота видимой
     * строки`. Отличие от [distancePx]: заголовки дней, часовые линии и прочие
     * некстрочные элементы viewport не крадут перекрытие — на экране остаётся
     * ровно две строки контекста. `0f` — видимых строк нет.
     *
     * @param visibleRowHeights высоты видимых строк (только настоящие строки)
     */
    fun rowsDistancePx(visibleRowHeights: List<Int>): Float {
        if (visibleRowHeights.isEmpty()) return 0f
        val total = visibleRowHeights.sum()
        if (total <= 0) return 0f
        val average = total.toFloat() / visibleRowHeights.size
        return average * pageRows(visibleRowHeights.size)
    }

    /**
     * Какие видимые строки годятся для клампинга курсора. Вниз: все видимые —
     * верхний край выровнен по строке ([snapPageEdge]). Вверх: только ЦЕЛИКОМ
     * видимые — нижняя строка может быть срезана (как в Emacs), курсор на
     * «одном пикселе строки» не ставим.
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
 * Страница списка (outline, `*Occur*`, повестка, результаты поиска): окно
 * едет на страницу ([PageScroll.rowsDistancePx] — по средней высоте видимых
 * строк), у границ `LazyList` сам клампит смещение (без «прыжка»). [isRow]
 * отделяет настоящие строки от заголовков/часовых линий повестки — перекрытие
 * считается по строкам.
 *
 * Emacs листает целыми строками: пиксельная прокрутка может срезать верхнюю
 * строку, поэтому окно доводится до её границы ([snapPageEdge], несколько px).
 */
suspend fun LazyListState.animateScrollPage(
    down: Boolean,
    isRow: (LazyListItemInfo) -> Boolean = { true },
) {
    val info = layoutInfo
    val rows = info.visibleItemsInfo.filter(isRow)
    val byRows = PageScroll.rowsDistancePx(rows.map { it.size })
    val distance = if (byRows > 0f) {
        byRows
    } else {
        PageScroll.distancePx(info.viewportEndOffset - info.viewportStartOffset, rows.size)
    }
    if (distance <= 0f) return
    val before = firstVisibleItemIndex to firstVisibleItemScrollOffset
    animateScrollBy(if (down) distance else -distance)
    val after = firstVisibleItemIndex to firstVisibleItemScrollOffset
    // Край списка: окно не сдвинулось — доводить нечего (иначе M-v у начала
    // списка «подталкивал» бы список вниз).
    if (after == before) return
    snapPageEdge()
    // T-377: гарантируем свежую проекцию на выходе — pageCursor клампит point
    // по видимым строкам сразу после страницы.
    withFrameNanos { }
}

/**
 * Доводка окна до границы строки после страницы (Emacs листает строками):
 * верхний край окна всегда начинается с ЦЕЛОЙ строки — срезанная строка
 * сверху докручивается обратно (несколько px). Нижняя строка может остаться
 * срезанной — как в Emacs (там её подрезает mode line).
 */
private suspend fun LazyListState.snapPageEdge() {
    // T-377 (dogfood: C-v «прыгает и обратно возвращается»): layoutInfo может
    // отставать от завершённой анимации на кадр (нагрузка IME/рекомпозиций на
    // устройстве). Stale-проекция даёт first.offset строки ПРЕДЫДУЩЕЙ страницы
    // → cut ≈ высоте страницы → «доводка» откатывала окно на страницу назад;
    // второе нажатие подряд отменяло snap-back (отсюда «дважды помогает»).
    // Ждём свежий кадр и не доводим больше высоты срезанной строки.
    withFrameNanos { }
    val info = layoutInfo
    val first = info.visibleItemsInfo.firstOrNull() ?: return
    // Верхний видимый край — `viewportStartOffset` (он равен −contentPadding.top:
    // контент в зоне верхнего отступа остаётся видимым — документация Compose
    // LazyListLayoutInfo). offset 0 — это позиция ПЕРВОЙ строки списка у
    // начала, а не край: доводка по нему оставляла бы над первой целой строкой
    // 8 dp «хвоста» предыдущей. Разбор — в отчёте ревью (D-9, не дефект).
    val cut = info.viewportStartOffset - first.offset
    if (cut > 0 && cut < first.size) animateScrollBy(-cut.toFloat())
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
