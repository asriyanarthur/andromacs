package com.example.andromacs.feature.editor

import androidx.compose.ui.text.TextRange
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.ui.keys.performKeyInput
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

/**
 * Dogfood M85 (2026-12-10, сборка eb7fe78): «C-SPC → C-f застревает, C-n не
 * работает в режиме выделения». Команды журналируются (forward-char/next-line
 * source=hardware) — дефект ниже диспетчера: синхронизация поля/региона при
 * mark. Репродьюсеры: быстрые нажатия БЕЗ waitForIdle между ними (журнал
 * владельца: интервалы 0.16–0.4 с) и медленные (контроль).
 */
@RunWith(AndroidJUnit4::class)
class EditorRegionMotionTest : EditorScreenTestBase() {

    private fun markThenFastMotions(content: String, fast: Boolean) {
        setRouteContent(content)
        emacsFocusAndHome()
        performKeyInput(KeyCode.SPACE, ctrl = true) // mark = 0
        composeRule.waitForIdle()
        repeat(4) {
            performKeyInput(KeyCode.F, ctrl = true)
            if (!fast) composeRule.waitForIdle()
        }
        composeRule.waitForIdle()
    }

    @Test
    fun wholeFile_markFastForwardChar_regionExtends() {
        markThenFastMotions("aaa\nbbb\nccc\nddd\n", fast = true)
        val sel = fieldGeometry().selection
        assertEquals("регион [0,4) после 4×C-f с mark", TextRange(0, 4), sel)
    }

    @Test
    fun wholeFile_markSlowForwardChar_regionExtends() {
        markThenFastMotions("aaa\nbbb\nccc\nddd\n", fast = false)
        val sel = fieldGeometry().selection
        assertEquals(TextRange(0, 4), sel)
    }

    @Test
    fun wholeFile_markFastNextLine_regionExtends() {
        setRouteContent("aaa\nbbb\nccc\nddd\n")
        emacsFocusAndHome()
        performKeyInput(KeyCode.SPACE, ctrl = true)
        composeRule.waitForIdle()
        repeat(2) { performKeyInput(KeyCode.N, ctrl = true) }
        composeRule.waitForIdle()
        val sel = fieldGeometry().selection
        assertEquals("регион [0,8) после 2×C-n с mark", TextRange(0, 8), sel)
    }

    @Test
    fun windowed_markFastForwardChar_regionExtends() {
        val content = buildString { for (i in 0 until 12000) append("line %04d body\n".format(i)) }
        markThenFastMotions(content, fast = true)
        val sel = fieldGeometry().selection
        assertEquals("оконный: регион [0,4) после 4×C-f с mark", TextRange(0, 4), sel)
    }

    @Test
    fun windowed_markSlowForwardChar_regionExtends() {
        val content = buildString { for (i in 0 until 12000) append("line %04d body\n".format(i)) }
        markThenFastMotions(content, fast = false)
        val sel = fieldGeometry().selection
        assertEquals(TextRange(0, 4), sel)
    }

    @Test
    fun windowed_markFastNextLine_regionExtends() {
        val content = buildString { for (i in 0 until 12000) append("line %04d body\n".format(i)) }
        setRouteContent(content)
        emacsFocusAndHome()
        performKeyInput(KeyCode.SPACE, ctrl = true)
        composeRule.waitForIdle()
        repeat(2) { performKeyInput(KeyCode.N, ctrl = true) }
        composeRule.waitForIdle()
        val sel = fieldGeometry().selection
        assertEquals("оконный: регион [0,30) после 2×C-n с mark", TextRange(0, 30), sel)
    }
}