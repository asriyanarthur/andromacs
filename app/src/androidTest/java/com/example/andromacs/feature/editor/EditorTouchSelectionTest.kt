package com.example.andromacs.feature.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.click
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.ui.keys.performKeyInput
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Dogfood M85 (2026-12-10, сборка 862c265): «выделение через тач не
 * работает в режиме mark». Подтверждённые дефекты T-372:
 *  - D-A: очередь эхо IME (T-371 D-C) поглощает пользовательскую тач-выборку,
 *    совпавшую с недавней программной (mark-регион/курсоры пути движения);
 *    плюс Compose не стреляет onValueChange при неизменившемся диапазоне
 *    (long-press уже выделенного слова) — mark снимается на жесте.
 *  - D-B: whole-file/narrowed reportSelection молчал — выборка не доходила
 *    до VM, mark переживал тач, mc-master не двигался (FR-6).
 * Тач — longClick/click по геометрии layout (прецедент EditorFindReplaceTest);
 * контент мал, scroll=0 — координаты layout совпадают с координатами поля.
 */
@RunWith(AndroidJUnit4::class)
class EditorTouchSelectionTest : EditorScreenTestBase() {

    /** Центр bounding-box символа в координатах поля (scroll=0). */
    private fun charCenter(offset: Int): Offset {
        val node = composeRule.onNodeWithTag("editor-text").fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        return layouts.first().getBoundingBox(offset).center
    }

    /** Левый край символа — тап сюда ставит курсор РОВНО в [offset] (не offset+1). */
    private fun charLeftEdge(offset: Int): Offset {
        val node = composeRule.onNodeWithTag("editor-text").fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        val box = layouts.first().getBoundingBox(offset)
        return Offset(box.left + 1f, box.center.y)
    }

    private fun longClickWord(wordOffset: Int) {
        val center = charCenter(wordOffset)
        composeRule.onNodeWithTag("editor-text").performTouchInput { longClick(center) }
        composeRule.waitForIdle()
    }

    /** C-SPC в 0 + N×C-f: mark-регион [0, N). */
    private fun markRegion(endExclusive: Int) {
        emacsFocusAndHome()
        performKeyInput(KeyCode.SPACE, ctrl = true)
        composeRule.waitForIdle()
        repeat(endExclusive) { performKeyInput(KeyCode.F, ctrl = true) }
        composeRule.waitForIdle()
    }

    private fun assertMarkCleared() {
        composeRule.onNodeWithTag("editor-mark-modeline", useUnmergedTree = true)
            .assertDoesNotExist()
    }

    @Test
    fun wholeFile_noMark_longClick_selectsWord() {
        setRouteContent("aaa bbb ccc\n")
        emacsFocusAndHome()
        longClickWord(4) // "bbb" [4,7)
        assertEquals(TextRange(4, 7), fieldGeometry().selection)
    }

    @Test
    fun wholeFile_markActive_longClickOtherWord_touchSelectionWins() {
        setRouteContent("aaa bbb ccc\n")
        markRegion(4) // регион [0,4)
        longClickWord(4) // "bbb" — вне очереди эхо
        assertEquals(TextRange(4, 7), fieldGeometry().selection)
        assertMarkCleared()
    }

    @Test
    fun wholeFile_markActive_longClickSameWord_markClearedSelectionKept() {
        setRouteContent("aaa bbb ccc\n")
        markRegion(3) // регион [0,3) = "aaa"
        longClickWord(0) // то же слово тачем — совпадает с mark-регионом
        assertEquals(TextRange(0, 3), fieldGeometry().selection)
        assertMarkCleared()
    }

    @Test
    fun windowed_markActive_longClickOtherWord_touchSelectionWins() {
        val content = buildString { for (i in 0 until 12000) append("line %04d body\n".format(i)) }
        setRouteContent(content)
        markRegion(4) // регион [0,4) = "line"
        longClickWord(10) // "body" первой строки [10,14)
        assertEquals(TextRange(10, 14), fieldGeometry().selection)
        assertMarkCleared()
    }

    @Test
    fun windowed_markActive_longClickSameWord_markClearedSelectionKept() {
        val content = buildString { for (i in 0 until 12000) append("line %04d body\n".format(i)) }
        setRouteContent(content)
        markRegion(4) // регион [0,4) = "line"
        longClickWord(0) // то же слово тачем
        assertEquals(TextRange(0, 4), fieldGeometry().selection)
        assertMarkCleared()
    }

    /**
     * D-A (очередь эхо): тап в позицию курсора, совпадающую с недавней
     * программной выборкой (очередь T-371 держит курсоры пути движения).
     * Без чистки очереди на тач-down выборка [4,4) матчится как эхо и
     * поглощается — поле держит mark-регион, mark не снят.
     */
    @Test
    fun wholeFile_markActive_tapAtQueuedCursor_selectionAppliedMarkCleared() {
        setRouteContent("aaa bbb ccc\n")
        markRegion(4) // регион [0,4); курсор 4 — в очереди эхо
        val pos = charLeftEdge(4)
        composeRule.onNodeWithTag("editor-text").performTouchInput { click(pos) }
        composeRule.waitForIdle()
        assertEquals(TextRange(4, 4), fieldGeometry().selection)
        assertMarkCleared()
    }

    /**
     * D-B (whole-file репорт в VM): тап в mc-режиме двигает master-point
     * (S-064 FR-6). Без репорта выборки в VM (whole-file молчал) master
     * остаётся на старом point и fan-out набора идёт не от тапа.
     */
    @Test
    fun wholeFile_mc_tapMovesMaster_fanOutFromTapPosition() {
        setRouteContent("foo bar\nfoo baz\n")
        emacsFocusAndHome()
        performKeyInput(KeyCode.SPACE, ctrl = true) // mark 0
        performKeyInput(KeyCode.F, alt = true) // M-f → point 3, регион "foo"
        composeRule.waitForIdle()
        performKeyInput(KeyCode.PERIOD, ctrl = true, shift = true) // C-> → mc:2
        composeRule.waitForIdle()
        // master point 3, fake-регион второго "foo" [8,11). Тап в offset 4
        // (перед 'b' "bar") — master должен переехать в 4.
        val pos = charLeftEdge(4)
        composeRule.onNodeWithTag("editor-text").performTouchInput { click(pos) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-text").performTextInput("X")
        composeRule.waitForIdle()
        // master вставляет X в 4 ("foo Xbar"), fake заменяет "foo" → "X baz".
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("foo Xbar\nX baz", substring = true)
    }
}