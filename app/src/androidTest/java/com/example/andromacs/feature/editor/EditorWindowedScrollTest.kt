package com.example.andromacs.feature.editor

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.center
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.up
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.core.logging.AppLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * T-376 (S-029 chunked-scroll, AC-1): чистое листание оконного редактора
 * сдвигает окно чанками до любого места файла — «преграды» нет, ратчета нет
 * (счётчик `perf.editor.window` ограничен — канарейка T-162), визуальная
 * позиция сохраняется при сдвиге. Набор после листания: T-387 (ADR-0027
 * §5–§6) — на клампнутый caret правка отклоняется, окно возвращается к
 * курсору; тапнутая каретка принимает ввод как прежде.
 * Зона «прогулок» — прогоняется отдельно (R-INSTR).
 */
@RunWith(AndroidJUnit4::class)
class EditorWindowedScrollTest : EditorScreenTestBase() {

    /** ~300 KiB / 8000 строк — оконный режим (>150 KiB). */
    private fun largeText(lines: Int = 8000): String =
        List(lines) { "* line $it ${"x".repeat(20)}" }.joinToString("\n") + "\n"

    private fun windowRecords(): Int =
        AppLog.log.recentRecords().count { it.name == "perf.editor.window" }

    private fun scrollMax(): Float =
        composeRule.onNodeWithTag("editor-text").fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange].maxValue()

    /**
     * Абсолютная строка документа под верхом вьюпорта: визуальная строка на
     * пикселе скролла → логическая строка → номер из текста фикстуры. Верхний
     * padding контента (≤ 1 строки) поглощается допуском ассертов.
     */
    private fun absoluteTopLine(): Int {
        val node = composeRule.onNodeWithTag("editor-text").fetchSemanticsNode()
        val layout = fieldLayout()
        val scroll = node.config[SemanticsProperties.VerticalScrollAxisRange].value()
        val text = layout.layoutInput.text.text
        var visual = 0
        while (visual < layout.lineCount - 1 && layout.getLineTop(visual + 1) <= scroll) visual++
        val offset = layout.getLineStart(visual)
        val lineStart = text.lastIndexOf('\n', offset - 1) + 1
        val lineText = text.substring(lineStart).substringBefore('\n')
        return Regex("\\* line (\\d+)").find(lineText)?.groupValues?.get(1)?.toInt() ?: -1
    }

    /** Семантика ScrollBy — тот же scrollState, что и жест, без дисперсии fling. */
    private fun scrollByPx(dy: Float): Boolean {
        var result = false
        composeRule.onNodeWithTag("editor-text").performSemanticsAction(
            SemanticsActions.ScrollBy,
        ) { action ->
            result = action(0f, dy)
        }
        return result
    }

    @Test
    fun swipeScroll_down_reachesEof_boundedShifts_typingAtCaret() {
        AppLog.reset()
        setRouteContent(largeText())
        emacsFocusAndHome()
        val baseline = windowRecords()

        // Жест листает (реальный свайп), дальше — детерминированный ScrollBy.
        val before = fieldGeometry()
        composeRule.onNodeWithTag("editor-text").performTouchInput { swipeUp(durationMillis = 200) }
        composeRule.waitForIdle()
        assertTrue("свайп обязан листать поле", fieldGeometry().scroll > before.scroll)

        var steps = 0
        var geometry = fieldGeometry()
        while (!geometry.text.contains("* line 7999 ") && steps < 120) {
            assertTrue("ScrollBy доступен", scrollByPx(20_000f))
            composeRule.waitForIdle()
            geometry = fieldGeometry()
            steps++
        }
        assertTrue("окно доехало до EOF за $steps шагов", geometry.text.contains("* line 7999 "))
        assertEquals("курсор не двигался листанием", 0, geometry.selection.start)

        // Канарейка ратчета T-162: 8000 строк / чанк 200 + запас — не тысячи.
        val shifts = windowRecords() - baseline
        assertTrue("сдвигов окна $shifts — ожидается 1..50 (ратчет?)", shifts in 1..50)

        // T-387 (ADR-0027 §5–§6, AC-4): набор на КЛАМПНУТЫЙ caret не
        // перенаправляется на край окна и не «размазывается» по файлу — правка
        // отклоняется (fail-closed, буфер не меняется), окно возвращается к
        // истинному курсору (reveal). Прежний инвариант T-162 («ровно один
        // маркер») держится без перенаправления: маркера нет вовсе.
        composeRule.onNodeWithTag("editor-text").performTextInput("Z")
        composeRule.waitForIdle()
        val revealed = fieldGeometry()
        assertEquals("правка на клампнутом caret не применена", 0, revealed.text.count { it == 'Z' })
        assertTrue("окно вернулось к курсору: ${revealed.text.take(40)}", revealed.text.contains("* line 0 "))
        assertEquals("курсор там, где был до листания", 0, revealed.selection.start)

        // Повторный ввод идёт в ВИДИМЫЙ курсор: маркер ровно один, каретка
        // сразу за ним.
        composeRule.onNodeWithTag("editor-text").performTextInput("Z")
        composeRule.waitForIdle()
        val typed = fieldGeometry()
        assertEquals("маркер ровно один", 1, typed.text.split("Z* line ").size - 1)
        val markerAt = typed.text.indexOf("Z* line ")
        assertTrue("маркер видим в поле", markerAt >= 0)
        assertEquals("каретка сразу за маркером", markerAt + 1, typed.selection.start)
        // m-3 ревью T-376: каретка после набора ВИДИМА во вьюпорте. Геометрия
        // semantics не включает верхний padding контента (~42 px) — допуск.
        assertTrue(
            "каретка вне вьюпорта: top=${typed.lineTop}, bottom=${typed.lineBottom}, vp=${typed.viewport}",
            typed.lineTop >= -60 && typed.lineBottom > 0 &&
                typed.lineBottom <= typed.viewport.toInt() + 60,
        )
    }

    @Test
    fun windowedFold_scrollsPastTheFirstSourceWindowToEof() {
        assertFoldedWindowReachesEof(bodyLines = 100)
    }

    @Test
    fun windowedGiantFold_singleHeadlineInSourceWindowStillReachesEof() {
        assertFoldedWindowReachesEof(bodyLines = 1_000)
    }

    @Test
    fun windowedGiantFold_dragAtNonZeroBottomMovesForward() {
        setLongGiantFold()
        assertTrue(scrollByPx(20_000f))
        composeRule.waitForIdle()
        assertTrue(fieldGeometry().scroll > 0)

        composeRule.onNodeWithTag("editor-text").performTouchInput { swipeUp(durationMillis = 200) }
        composeRule.waitForIdle()

        assertTrue("forward drag reaches the next visible run", fieldGeometry().text.contains("* Next\n"))
        assertEquals(0, fieldGeometry().selection.start)
    }

    @Test
    fun windowedGiantFold_dragAtNonZeroTopMovesBackward() {
        val longTitle = setLongGiantFold()
        repeat(2) {
            if (!fieldGeometry().text.contains("* Next\n")) scrollByPx(20_000f)
            composeRule.waitForIdle()
        }
        assertTrue(fieldGeometry().text.contains("* Next\n"))
        val beforeReverse = fieldGeometry().scroll
        if (beforeReverse > 0f) {
            assertTrue(scrollByPx(-beforeReverse))
            composeRule.waitForIdle()
        }
        assertEquals("reverse fixture starts at the top edge", 0f, fieldGeometry().scroll)

        // Start inside the field: the default edge-to-edge swipeDown can begin
        // outside the IME-resized decorator after a projection window shift.
        composeRule.onNodeWithTag("editor-text").performTouchInput {
            down(center)
            moveBy(Offset(0f, 400f))
            up()
        }
        composeRule.waitForIdle()

        val returned = fieldGeometry()
        assertTrue(
            "backward drag returns to Top: scroll=${returned.scroll}, max=${scrollMax()}, " +
                "head=${returned.text.take(50)}",
            returned.text == longTitle,
        )
        assertEquals(0, fieldGeometry().selection.start)
    }

    private fun setLongGiantFold(): String {
        val longTitle = "* Top ${"T".repeat(2_000)}\n"
        val source = buildString {
            append(longTitle)
            repeat(1_000) { append("body $it ${"x".repeat(24)}\n") }
            append("* Next\n")
            repeat(8_000) { append("* line $it ${"x".repeat(20)}\n") }
        }
        setRouteContent(source)
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_TAB)
        composeRule.waitUntil(5_000) {
            fieldGeometry().text.let { it == longTitle }
        }
        assertTrue("the wrapped headline must have a non-zero scroll range", scrollMax() > 0f)
        return longTitle
    }

    private fun assertFoldedWindowReachesEof(bodyLines: Int) {
        val source = buildString {
            append("* Top\n")
            repeat(bodyLines) { append("body $it ${"x".repeat(24)}\n") }
            append("* Next\n")
            repeat(8000) { append("* line $it ${"x".repeat(20)}\n") }
        }
        setRouteContent(source)
        emacsFocusAndHome()
        pressKey(AndroidKeyEvent.KEYCODE_TAB)
        composeRule.waitUntil(5000) {
            fieldGeometry().text.let { !it.contains("body ${bodyLines - 1} ") && it.contains("* Top") }
        }

        var steps = 0
        while (!fieldGeometry().text.contains("* line 7999 ") && steps++ < 120) {
            if (!scrollByPx(20_000f)) break
            composeRule.waitForIdle()
        }

        assertTrue("folded projection must scroll to EOF", fieldGeometry().text.contains("* line 7999 "))
        assertEquals("folding itself stays clean", 0, fieldGeometry().selection.start)

        steps = 0
        while (!fieldGeometry().text.contains("* Top\n") && steps++ < 120) {
            if (!scrollByPx(-20_000f)) break
            composeRule.waitForIdle()
        }

        assertTrue("folded projection must scroll back to Top", fieldGeometry().text.contains("* Top\n"))
        assertEquals("backward scrolling keeps the canonical point", 0, fieldGeometry().selection.start)
    }

    @Test
    fun flingScroll_down_monotonic_chunked_noReverseRatchet() {
        // m-2 ревью T-376: ScrollBy не покрывал инерцию. Fling владеет
        // scroll-mutex: отложенный counter-scroll применялся ПОСЛЕ fling со
        // stale-целью → вьюпорт дёргался назад → обратный ратчет (zz-флоу
        // 2026-12-11). Канарейка: монотонность верха вьюпорта между свайпами
        // и реальные чанковые сдвиги. EOF целиком покрыт ScrollBy-тестами;
        // fling гасится на границе чанка (m-2, наблюдение dogfood) — полный
        // проход EOF свайпами не ожидается.
        AppLog.reset()
        setRouteContent(largeText())
        emacsFocusAndHome()
        val baseline = windowRecords()
        var steps = 0
        var topBefore = absoluteTopLine()
        var topAfter = topBefore
        while (steps < 40) {
            // Полный быстрый свайп по полю: инерция доводит до границы окна
            // (чанк), counter-scroll сохраняет позицию и гасит fling (m-2).
            composeRule.onNodeWithTag("editor-text").performTouchInput {
                swipe(
                    start = Offset(centerX, height - 20f),
                    end = Offset(centerX, 20f),
                    durationMillis = 120,
                )
            }
            composeRule.waitForIdle()
            topAfter = absoluteTopLine()
            assertTrue("ратчет назад при fling: $topBefore -> $topAfter", topAfter >= topBefore - 2)
            topBefore = topAfter
            steps++
        }
        assertTrue("fling продвинул вьюпорт ($topAfter)", topAfter >= 600)
        val shifts = windowRecords() - baseline
        assertTrue("чанковые сдвиги при fling: $shifts", shifts in 1..40)
    }

    @Test
    fun cv_pageDown_noRevertAfterSettle() {
        // Dogfood T-376 (2026-12-11): «C-v иногда прыгает и обратно
        // возвращается; только дважды подряд помогает». Репродьюсер:
        // обёрнутые строки (переменная высота), C-v + замеры сразу и после
        // задержки (отложенные эффекты не должны откатывать курсор/вьюпорт).
        val wrapped = List(3000) { "* line $it ${"y".repeat(120)}" }.joinToString("\n") + "\n"
        AppLog.reset()
        setRouteContent(wrapped)
        emacsFocusAndHome()
        var prevAbs = 0
        repeat(30) { i ->
            composeRule.onNodeWithTag("editor-text").performKeyPress(
                androidx.compose.ui.input.key.KeyEvent(
                    android.view.KeyEvent(0L, 0L, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_V, 0, android.view.KeyEvent.META_CTRL_ON),
                ),
            )
            // Transient-замер ДО settle: средний counter-scroll на обёрнутых
            // строках уводил вьюпорт слишком глубоко, caret-into-view тянул
            // назад («прыгает и обратно возвращается», dogfood T-376).
            val imm = fieldGeometry()
            composeRule.waitForIdle()
            val g1 = fieldGeometry()
            assertTrue(
                "вьюпорт откатился после settle (step $i): ${imm.scroll} -> ${g1.scroll}",
                g1.scroll >= imm.scroll - 2,
            )
            val head1 = Regex("\\* line (\\d+)").find(g1.text.substringBefore('\n'))!!
                .groupValues[1].toInt()
            val abs1 = head1 + g1.text.substring(0, g1.selection.start).count { it == '\n' }
            Thread.sleep(700)
            composeRule.waitForIdle()
            val g2 = fieldGeometry()
            val head2 = Regex("\\* line (\\d+)").find(g2.text.substringBefore('\n'))!!
                .groupValues[1].toInt()
            val abs2 = head2 + g2.text.substring(0, g2.selection.start).count { it == '\n' }
            println("T376-CV step=$i abs1=$abs1 abs2=$abs2 head1=$head1 head2=$head2 scroll1=${g1.scroll} scroll2=${g2.scroll}")
            assertTrue("курсор откатился после задержки: $abs1 -> $abs2 (step $i)", abs2 >= abs1)
            assertTrue("вьюпорт откатился после задержки: $head1 -> $head2 (step $i)", head2 >= head1 - 2)
            assertTrue("C-v не двигает курсор (step $i): $prevAbs -> $abs2", abs2 > prevAbs)
            prevAbs = abs2
        }
    }

    @Test
    fun scrollThenTap_typingAtTappedCaret_caretVisible() {
        // m-3 ревью T-376: смешанный scroll→cursor кейс. Окно уехало листанием
        // далеко от каретки; тап ставит каретку в видимую строку (намерение
        // пользователя потребляет scroll-маркер, m-1), набор идёт в тапнутую
        // каретку, каретка видима.
        AppLog.reset()
        setRouteContent(largeText())
        emacsFocusAndHome()
        var steps = 0
        while (!fieldGeometry().text.contains("* line 7999 ") && steps < 120) {
            scrollByPx(20_000f)
            composeRule.waitForIdle()
            steps++
        }
        assertTrue("окно у EOF", fieldGeometry().text.contains("* line 7999 "))

        composeRule.onNodeWithTag("editor-text").performClick()
        composeRule.waitForIdle()
        val tapped = fieldGeometry()
        assertTrue("тап поставил каретку в поле", tapped.selection.start > 0)

        composeRule.onNodeWithTag("editor-text").performTextInput("Q")
        composeRule.waitForIdle()
        val typed = fieldGeometry()
        // Тап приходится в СЕРЕДИНУ строки (центр узла) — маркер ищем как
        // одиночный «Q» (в фикстуре его нет), не как начало строки.
        assertEquals("маркер ровно один", 1, typed.text.count { it == 'Q' })
        val markerAt = typed.text.indexOf('Q')
        assertEquals("каретка сразу за маркером", markerAt + 1, typed.selection.start)
        assertTrue(
            "каретка вне вьюпорта: top=${typed.lineTop}, bottom=${typed.lineBottom}, vp=${typed.viewport}",
            typed.lineTop >= -60 && typed.lineBottom > 0 &&
                typed.lineBottom <= typed.viewport.toInt() + 60,
        )
    }

    @Test
    fun scrollUp_fromEof_reachesFirstLine_boundedShifts() {
        AppLog.reset()
        // Открываемся у EOF (initialStartLine): каретка на 7999, листаем ВВЕРХ
        // чистым скроллом — окно обязано следовать за вьюпортом до строки 0.
        setRouteContent(largeText(), initialStartLine = 7999)
        composeRule.waitForIdle()
        val baseline = windowRecords()
        assertTrue(fieldGeometry().text.contains("* line 7999 "))

        // Поле открывается на ВЕРХЕ окна (scroll 0): вверх листать пока нечего.
        // Сначала вниз до низа окна, затем чистый скролл ВВЕРХ через весь файл.
        assertTrue(scrollByPx(20_000f))
        composeRule.waitForIdle()

        var steps = 0
        var geometry = fieldGeometry()
        while (!geometry.text.contains("* line 0 ") && steps < 120) {
            val ok = scrollByPx(-20_000f)
            composeRule.waitForIdle()
            geometry = fieldGeometry()
            assertTrue(
                "ScrollBy up failed at step $steps: scroll=${geometry.scroll}, " +
                    "top=${absoluteTopLine()}, first=${geometry.text.take(40)}, " +
                    "records=${windowRecords()}",
                ok,
            )
            steps++
        }
        assertTrue("окно доехало до первой строки за $steps шагов", geometry.text.contains("* line 0 "))
        val shifts = windowRecords() - baseline
        assertTrue("сдвигов окна $shifts — ожидается 1..50 (ратчет?)", shifts in 1..50)
    }

    @Test
    fun scrollShift_preservesVisualPosition() {
        AppLog.reset()
        setRouteContent(largeText())
        composeRule.waitForIdle()

        // Мелкий шаг (~24 строки): при сдвиге окна верх вьюпорта обязан
        // продвинуться ТОЛЬКО на величину шага (допуск — padding/переносы),
        // не телепортироваться на чанк. Крупный шаг клампится краем окна и
        // не позволяет отделить скролл от сдвига.
        val stepPx = 1_500f
        var steps = 0
        var topBefore = absoluteTopLine()
        var textBefore = fieldGeometry().text
        var shiftsSeen = 0
        while (steps < 400 && shiftsSeen < 5) {
            scrollByPx(stepPx)
            composeRule.waitForIdle()
            val topAfter = absoluteTopLine()
            val textAfter = fieldGeometry().text
            if (textAfter != textBefore) {
                shiftsSeen++
                assertTrue(
                    "визуальная позиция прыгнула при сдвиге: $topBefore -> $topAfter",
                    topAfter >= topBefore - 2 && topAfter <= topBefore + 30,
                )
            }
            assertTrue("скролл монотонно вниз: $topBefore -> $topAfter", topAfter >= topBefore - 2)
            topBefore = topAfter
            textBefore = textAfter
            steps++
        }
        assertTrue("сдвиги окна реально происходили ($shiftsSeen)", shiftsSeen >= 3)
    }

    @Test
    fun pageKeys_Cv_crossWindowBoundary_noDeadPresses() {
        AppLog.reset()
        setRouteContent(largeText())
        emacsFocusAndHome()
        val startText = fieldGeometry().text

        var cursor = fieldGeometry()
        var shifts = 0
        var text = startText
        var presses = 0
        // Страница зависит от высоты экрана теста — листаем ДО сдвига окна
        // (страж 60 нажатий), каждое нажатие обязано двигать курсор.
        while (shifts == 0 && presses < 60) {
            pressKey(android.view.KeyEvent.KEYCODE_V, android.view.KeyEvent.META_CTRL_ON)
            val after = fieldGeometry()
            if (after.text != text) {
                // Сдвиг окна: локальная выборка пересчитывается в новое окно
                // (может уменьшиться) — «мёртвым» шаг не считается.
                shifts++
                text = after.text
                cursor = after
                presses++
                break
            }
            assertTrue(
                "C-v мёртвый на шаге $presses: sel=${after.selection.start}",
                after.selection.start > cursor.selection.start,
            )
            cursor = after
            presses++
        }
        assertTrue("C-v пересёк границу окна за $presses нажатий", shifts >= 1)
        assertTrue(
            "ратчет от страничных клавиш: сдвигов $shifts",
            windowRecords() <= 30,
        )
    }
}
