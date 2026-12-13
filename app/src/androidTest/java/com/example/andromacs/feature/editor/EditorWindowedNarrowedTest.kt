package com.example.andromacs.feature.editor

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.feature.editor.NarrowingSession
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Сужение из outline в большом файле (windowed-режим, T-334):
 * движение C-n/C-p по окну и org-подсветка; зона «прогулок» —
 * прогоняется отдельно (R-INSTR).
 *
 * Выделен из монолитного `EditorScreenTest` (T-337, 2026-12-08): тела
 * тестов перенесены дословно.
 */
@RunWith(AndroidJUnit4::class)
class EditorWindowedNarrowedTest : EditorScreenTestBase() {
    // ------------------------------------------------------------------
    // T-334 (dogfood T-331 п.4): сужение из outline в большом файле
    // (windowed-режим) — движение C-n/C-p и org-подсветка.
    // ------------------------------------------------------------------

    /**
     * Крупный файл (>150 KiB → windowed): поддерево [subLine, subLine+subtreeLines).
     * [blankEvery] > 0 — каждая N-я строка листьев ПУСТАЯ (конфигурация
     * владельца: org-файлы с пустыми строками между записями; D4-2 ревью
     * круга 4) — общее число строк не меняется, арифметика границ окон
     * сохраняется.
     */
    private fun bigNarrowedText(subLine: Int, subtreeLines: Int, blankEvery: Int = 0): String =
        buildString {
            for (i in 0 until subLine) append("* filler $i ${"x".repeat(30)}\n")
            append("** Sub $subLine\n")
            for (j in 1 until subtreeLines) {
                if (blankEvery > 0 && j % blankEvery == 0) {
                    append("\n")
                } else {
                    append("*** leaf $j ${"y".repeat(20)}\n")
                }
            }
            for (i in 0 until 2000) append("* tail $i ${"x".repeat(30)}\n")
        }

    /** Сессия с сужением поддерева — паттерн handoff из outline (S-017 FR-3). */
    private fun seededNarrowingSession(subLine: Int, lastLine: Int): NarrowingSession =
        NarrowingSession().apply {
            setFocus(
                "todo.org",
                OutlineFocus(title = "Sub $subLine", level = 2, startLine = subLine),
                IntRange(subLine, lastLine),
            )
        }

    private fun setNarrowedRouteContent(
        text: String,
        session: NarrowingSession,
        initialStartLine: Int,
    ) {
        composeRule.setContent {
            AndromacsTheme {
                EditorRoute(
                    relativePath = "todo.org",
                    repository = FakeRouteRepository(text),
                    saveRepository = FakeRouteSaveRepository(),
                    onBack = {},
                    narrowingSession = session,
                    initialStartLine = initialStartLine,
                )
            }
        }
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * Число SpanStyle в разметке поля (layout ввода — преобразованный текст):
     * пока org-подсветка жива, их десятки (головы/TODO); смерть подсветки —
     * число падает к нулю.
     */
    /**
     * T-387: читается на UI-потоке. Действие `GetTextLayoutResult` State-поля
     * читает snapshot-состояние через наблюдателя узла; из `waitUntil` оно
     * вызывается с потока теста — параллельно с кадрами main это
     * «multithreaded access to SnapshotStateObserver» и «DepthSortedSet.add
     * called on an unattached node» в measure поля.
     */
    private fun spanStylesCount(): Int {
        // Узел ищется в потоке теста (синхронизация с main запрещена из main).
        val node = composeRule.onNodeWithTag("editor-text").fetchSemanticsNode()
        val action = node.config[SemanticsActions.GetTextLayoutResult].action ?: return 0
        var count = 0
        composeRule.runOnUiThread {
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            action(layouts)
            count = layouts.firstOrNull()?.layoutInput?.text?.spanStyles?.size ?: 0
        }
        return count
    }

    @Test
    fun narrowedWindowed_ctrlN_ctrlP_walkTheWholeNarrowing_noDeadPresses() {
        // Сценарий владельца (журнал 2026-12-08): сужение из outline в
        // большом файле — окно == сужению (115 строк); две правки внутри
        // (Enter ×2); затем C-n обязан доводить курсор до конца сужения без
        // «мёртвых» нажатий, C-p — до начала; org-подсветка жива на всём
        // пути. Каждая 10-я строка листьев ПУСТАЯ — конфигурация владельца
        // (D4-2 ревью круга 4): проход пересекает пустые строки, где до
        // probe-фикса C-n залипал.
        val subLine = 6000
        val text = bigNarrowedText(subLine, subtreeLines = 115, blankEvery = 10)
        setNarrowedRouteContent(
            text,
            seededNarrowingSession(subLine, subLine + 114),
            subLine,
        )

        // Окно == сужению: поле держит срез поддерева, хвост файла — за ним.
        composeRule.onNodeWithTag("editor-text").assertTextContains("** Sub 6000", substring = true)
        composeRule.onAllNodesWithText("* tail 0 ", substring = true).assertCountEquals(0)

        emacsFocusAndHome()
        // Правки внутри сужения — как в журнале владельца (2 × Enter).
        pressKey(AndroidKeyEvent.KEYCODE_ENTER, 0)
        pressKey(AndroidKeyEvent.KEYCODE_ENTER, 0)
        composeRule.waitForIdle()
        assertEquals(
            "срез вырос на две строки (сужение следует правкам)",
            117,
            fieldGeometry().text.count { it == '\n' },
        )

        // C-n до конца сужения: каждое нажатие — визуальная строка. Геометрия
        // читается один раз на шаг («после» шага — «до» следующего); кадр
        // после КАЖДОГО нажатия обязателен (pressKey, см. bigSubtree).
        // Кроме «мёртвых», каждый шаг (вниз и вверх) — РОВНО одна визуальная
        // строка: C-p с пустой строки не должен перешагивать её соседку
        // (T-334: C-p «не через одну»).
        var dead = 0
        val oddSteps = mutableListOf<String>()
        var guard = 0
        var cursor = fieldGeometry()
        while (guard++ < 200) {
            if (cursor.selection.start >= cursor.text.length) break
            pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON)
            val after = fieldGeometry()
            if (after.selection.start == cursor.selection.start) dead++
            if (after.text == cursor.text && after.line != cursor.line + 1) oddSteps += step(cursor, after)
            cursor = after
        }
        assertEquals("C-n довёл курсор до конца сужения", cursor.text.length, cursor.selection.start)
        assertEquals("мёртвых C-n до конца сужения", 0, dead)
        assertEquals("C-n шагает ровно по строке (через пустые — не через одну): $oddSteps", 0, oddSteps.size)

        // org-подсветка пережила правки и проход (цвета не потерялись).
        composeRule.waitUntil(5000) { spanStylesCount() > 20 }

        // C-p — обратно к началу, тоже без «мёртвых» нажатий.
        dead = 0
        oddSteps.clear()
        guard = 0
        while (guard++ < 200) {
            if (cursor.selection.start == 0) break
            // Шаг из конца текста (курсор за финальным `\n`) — особый: продукт
            // считает эту позицию стоящей на последней строке среза, C-p
            // уходит ещё на одну выше; проверяется только «не мёртвый».
            val fromEnd = cursor.selection.start >= cursor.text.length
            pressKey(AndroidKeyEvent.KEYCODE_P, AndroidKeyEvent.META_CTRL_ON)
            val after = fieldGeometry()
            if (after.selection.start == cursor.selection.start) dead++
            if (!fromEnd && after.text == cursor.text && after.line != cursor.line - 1) {
                oddSteps += step(cursor, after)
            }
            cursor = after
        }
        assertEquals("C-p вернул курсор к началу сужения", 0, cursor.selection.start)
        assertEquals("мёртвых C-p до начала сужения", 0, dead)
        assertEquals("C-p шагает ровно по строке (через пустые — не через одну): $oddSteps", 0, oddSteps.size)
    }

    @Test
    fun narrowedWindowed_bigSubtree_jumpAndWalk_keepOrgColors() {
        // «Большое поддерево»: окно (400 строк) меньше сужения (2000) —
        // прыжок M-> И ходьба C-p пересекают границы edit-окна; сдвиг окна
        // при ходьбе обязан происходить (ассерт по тексту всего окна —
        // D-1 ревью круга 3: 250 нажатий границы не доставали), org-подсветка
        // возвращается на каждом новом окне. Каждая 50-я строка листьев
        // ПУСТАЯ (D4-2): ходьба через границу окна идёт и по пустым строкам.
        // До T-337 прогулка шла 450 нажатиями от края сужения; теперь до
        // границы окна курсор ведётся страницами (M-v), а границу пересекает
        // та же ходьба C-p. Ассерты прежние; добавлен контроль «шаг = ровно
        // одна строка» (мутация T-334: C-p с пустой строки перешагивал
        // соседку — счётчик «мёртвых» этого не видел).
        val subLine = 6000
        val text = bigNarrowedText(subLine, subtreeLines = 2000, blankEvery = 50)
        setNarrowedRouteContent(
            text,
            seededNarrowingSession(subLine, subLine + 1999),
            subLine,
        )

        composeRule.waitUntil(5000) { spanStylesCount() > 20 }

        emacsFocusAndHome()
        // M-> — прыжок к концу сужения: окно пересобирается (recenter-сдвиг).
        pressKey(
            AndroidKeyEvent.KEYCODE_PERIOD,
            AndroidKeyEvent.META_ALT_ON or AndroidKeyEvent.META_SHIFT_ON,
        )
        composeRule.waitForIdle()
        val atEnd = fieldGeometry()
        assertTrue(
            "курсор у конца сужения: sel=${atEnd.selection.start}, len=${atEnd.text.length}",
            atEnd.selection.start >= atEnd.text.length - 1,
        )
        composeRule.waitUntil(5000) { spanStylesCount() > 20 }
        val windowTextAtEnd = atEnd.text

        // До границы окна — страницами: от конца сужения до сдвига окна по
        // политике (visible 40, margin 40, окно 400 строк) ~360 нажатий C-p.
        // Первая страница (M-v) измеряет размер страницы в визуальных строках
        // (зависит от экрана); дальше — страницами, пока следующая не заведёт
        // курсор в окрестность margin. M-v окно не сдвигает: сдвигает только
        // ходьба (ассерт ниже).
        var cursor = atEnd
        pressKey(AndroidKeyEvent.KEYCODE_V, AndroidKeyEvent.META_ALT_ON)
        cursor = fieldGeometry()
        val page = (atEnd.line - cursor.line).coerceAtLeast(1)
        // Стоп-строка: после ещё одной страницы курсор останется минимум на
        // PAGE_SLACK строк ниже margin (страница может оказаться длиннее
        // измеренной — на числе переносов длинных строк; запас это покрывает).
        val stopLine = WALK_MARGIN_LINES + page + PAGE_SLACK
        var pages = 1
        while (pages < PAGE_GUARD && cursor.line > stopLine) {
            val fromLine = cursor.line
            pressKey(AndroidKeyEvent.KEYCODE_V, AndroidKeyEvent.META_ALT_ON)
            cursor = fieldGeometry()
            pages++
            // Страница не ведёт курсор вверх — дальше крутить бессмысленно:
            // упадёт ассерт зоны приземления.
            if (cursor.line >= fromLine) break
        }
        assertEquals("страничные прыжки (M-v) окно не сдвигают", windowTextAtEnd, cursor.text)
        assertTrue(
            "курсор выше margin перед ходьбой: line=${cursor.line}, " +
                "ожидалось ${WALK_MARGIN_LINES}..$stopLine, pages=$pages",
            cursor.line in WALK_MARGIN_LINES..stopLine,
        )

        // Ходьба C-p до сдвига окна — кадр после каждого нажатия (пакетная
        // инъекция клавиш невозможна: обработчику нужен кадр между нажатиями,
        // иначе в windowed-режиме курсор прыгает; эксперимент T-337). Каждое
        // нажатие обязано двигать курсор. Текст всего окна (а не первая
        // строка: обе границы могут попасть на пустые строки) меняет ТОЛЬКО
        // сдвиг — ходьба текст не правит. Guard с запасом: от строки
        // ≤ stopLine до границы margin — не больше page + PAGE_SLACK + 1
        // нажатий.
        // Каждый шаг до сдвига — ровно одна строка вверх (C-p с пустой строки
        // не перешагивает соседку: T-334 «не через одну»).
        var dead = 0
        val oddSteps = mutableListOf<String>()
        var guard = 0
        val walkGuard = page + PAGE_SLACK + 20
        while (guard++ < walkGuard && cursor.text == windowTextAtEnd) {
            pressKey(AndroidKeyEvent.KEYCODE_P, AndroidKeyEvent.META_CTRL_ON)
            val after = fieldGeometry()
            if (after.selection.start == cursor.selection.start) dead++
            if (after.text == cursor.text && after.line != cursor.line - 1) oddSteps += step(cursor, after)
            cursor = after
        }
        assertEquals("C-p до границы окна шагает ровно по строке: $oddSteps", 0, oddSteps.size)
        assertTrue(
            "C-p от конца сдвинул курсор",
            cursor.selection.start < atEnd.selection.start,
        )
        assertEquals("мёртвых C-p при ходе от края (включая сдвиг окна)", 0, dead)
        // Сдвиг окна при ходьбе РЕАЛЬНО произошёл — поле показывает другой
        // диапазон (без этого ассерта тест проходил бы, ни разу не
        // пересекая границу, D-1 ревью круга 3).
        assertNotEquals(
            "окно обязано сдвинуться при ходьбе от края",
            windowTextAtEnd,
            cursor.text,
        )

        // По новому окну — ещё WALK_AFTER_SHIFT нажатий: сдвиг не «убил»
        // ходьбу (пустые строки каждые 50 листьев — на пути). Счётчики свои:
        // при падении видно, какая фаза сломалась.
        dead = 0
        oddSteps.clear()
        repeat(WALK_AFTER_SHIFT) {
            pressKey(AndroidKeyEvent.KEYCODE_P, AndroidKeyEvent.META_CTRL_ON)
            val after = fieldGeometry()
            if (after.selection.start == cursor.selection.start) dead++
            if (after.text == cursor.text && after.line != cursor.line - 1) oddSteps += step(cursor, after)
            cursor = after
        }
        assertEquals("мёртвых C-p после сдвига окна", 0, dead)
        assertEquals("C-p после сдвига окна шагает ровно по строке: $oddSteps", 0, oddSteps.size)
        // org-подсветка жива на окне после ходьбы-сдвига.
        composeRule.waitUntil(5000) { spanStylesCount() > 20 }
    }

    /** Диагностика шага мимо одной строки: строки/смещения до и после нажатия. */
    private fun step(before: FieldGeometry, after: FieldGeometry): String =
        "line ${before.line}->${after.line}, sel ${before.selection.start}->${after.selection.start}"

    private companion object {
        /** marginLines политики окна (EditWindowPolicy по умолчанию). */
        const val WALK_MARGIN_LINES = 40

        /**
         * Запас (в строках) между стоп-строкой страниц и margin: последняя
         * страница обязана оставить курсор вне margin — тогда сдвиг окна
         * делает только ходьба C-p.
         */
        const val PAGE_SLACK = 20

        /** Страховка цикла страниц (реально ~10–12 на тест-экране). */
        const val PAGE_GUARD = 400

        /** Ходьба по новому окну после сдвига. */
        const val WALK_AFTER_SHIFT = 40
    }
}
