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
import com.example.andromacs.feature.outline.NarrowingSession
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
    private fun spanStylesCount(): Int {
        val node = composeRule.onNodeWithTag("editor-text").fetchSemanticsNode()
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        return layouts.firstOrNull()?.layoutInput?.text?.spanStyles?.size ?: 0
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

        // C-n до конца сужения: каждое нажатие — визуальная строка.
        var dead = 0
        var guard = 0
        while (guard++ < 200) {
            val before = fieldGeometry()
            if (before.selection.start >= before.text.length) break
            pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON)
            val after = fieldGeometry()
            if (after.selection.start == before.selection.start) dead++
        }
        val atEnd = fieldGeometry()
        assertEquals("C-n довёл курсор до конца сужения", atEnd.text.length, atEnd.selection.start)
        assertEquals("мёртвых C-n до конца сужения", 0, dead)

        // org-подсветка пережила правки и проход (цвета не потерялись).
        composeRule.waitUntil(5000) { spanStylesCount() > 20 }

        // C-p — обратно к началу, тоже без «мёртвых» нажатий.
        dead = 0
        guard = 0
        while (guard++ < 200) {
            val before = fieldGeometry()
            if (before.selection.start == 0) break
            pressKey(AndroidKeyEvent.KEYCODE_P, AndroidKeyEvent.META_CTRL_ON)
            val after = fieldGeometry()
            if (after.selection.start == before.selection.start) dead++
        }
        assertEquals("C-p вернул курсор к началу сужения", 0, fieldGeometry().selection.start)
        assertEquals("мёртвых C-p до начала сужения", 0, dead)
    }

    @Test
    fun narrowedWindowed_bigSubtree_jumpAndWalk_keepOrgColors() {
        // «Большое поддерево»: окно (400 строк) меньше сужения (2000) —
        // прыжок M-> И ходьба C-p пересекают границы edit-окна; сдвиг окна
        // при ходьбе обязаны происходить (ассерт по первой строке поля —
        // D-1 ревью круга 3: 250 нажатий границы не доставали), org-подсветка
        // возвращается на каждом новом окне. Каждая 50-я строка листьев
        // ПУСТАЯ (D4-2): ходьба через границу окна идёт и по пустым строкам.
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

        // Ходьба от края: по политике окна (visible 40, margin 40, окно 400
        // строк) сдвиг при ходьбе от конца наступает после ~341 нажатия —
        // guard 450 гарантирует реальное пересечение границы. Текст всего
        // окна (а не первая строка: обе границы могут попасть на пустые
        // строки) меняет ТОЛЬКО сдвиг — ходьба текст не правит.
        val windowTextBefore = fieldGeometry().text
        var dead = 0
        var guard = 0
        while (guard++ < 450) {
            val before = fieldGeometry()
            if (before.selection.start == 0) break
            pressKey(AndroidKeyEvent.KEYCODE_P, AndroidKeyEvent.META_CTRL_ON)
            val after = fieldGeometry()
            if (after.selection.start == before.selection.start) dead++
        }
        assertTrue(
            "C-p от конца сдвинул курсор",
            fieldGeometry().selection.start < atEnd.selection.start,
        )
        assertEquals("мёртвых C-p при ходе от края (включая сдвиг окна)", 0, dead)
        // Сдвиг окна при ходьбе РЕАЛЬНО произошёл — поле показывает другой
        // диапазон (без этого ассерта тест проходил бы, ни разу не
        // пересекая границу, D-1 ревью круга 3).
        assertNotEquals(
            "окно обязано сдвинуться при ходьбе от края",
            windowTextBefore,
            fieldGeometry().text,
        )
        // org-подсветка жива на окне после ходьбы-сдвига.
        composeRule.waitUntil(5000) { spanStylesCount() > 20 }
    }
}
