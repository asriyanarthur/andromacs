package com.example.andromacs.feature.editor

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * TC-5 (S-064 §14, T-364): классификатор IME-diff — одиночный символ,
 * multi-char, delete-backward/forward, замена региона (в т.ч. удаление
 * региона Backspace), неклассифицируемый → фолбэк только master (M-4).
 * Мутационный контроль: точные offset'ы/диапазоны ловят сдвиг префикса/суффикса.
 */
class McImeDiffTest {

    private fun value(text: String, selection: TextRange) = TextFieldValue(text, selection)

    private fun value(text: String, cursor: Int) = TextFieldValue(text, TextRange(cursor))

    @Test
    fun `single char insert at the cursor`() {
        val old = value("ac", 1)
        val new = value("abc", 2)
        assertEquals(McImeDiff.Insert(1, "b"), classifyMcImeDiff(old, new))
    }

    @Test
    fun `multi char insert (paste or swipe) is one string`() {
        val old = value("hello world", 5)
        val new = value("helloXYZ world", 8)
        assertEquals(McImeDiff.Insert(5, "XYZ"), classifyMcImeDiff(old, new))
    }

    @Test
    fun `insert at buffer start and end`() {
        assertEquals(McImeDiff.Insert(0, "X"), classifyMcImeDiff(value("ab", 0), value("Xab", 1)))
        assertEquals(McImeDiff.Insert(2, "X"), classifyMcImeDiff(value("ab", 2), value("abX", 3)))
    }

    @Test
    fun `backspace deletes before the cursor`() {
        val old = value("abc", 2)
        val new = value("ac", 1)
        assertEquals(McImeDiff.DeleteBackward(2, 1), classifyMcImeDiff(old, new))
    }

    @Test
    fun `backspace multi char (selection-less repeat)`() {
        val old = value("abcd", 3)
        val new = value("ad", 1)
        assertEquals(McImeDiff.DeleteBackward(3, 2), classifyMcImeDiff(old, new))
    }

    @Test
    fun `forward delete after the cursor`() {
        val old = value("abc", 1)
        val new = value("ac", 1)
        assertEquals(McImeDiff.DeleteForward(1, 1), classifyMcImeDiff(old, new))
    }

    @Test
    fun `region replace keeps the exact range`() {
        val old = value("abc", TextRange(1, 2))
        val new = value("aXc", 2)
        assertEquals(McImeDiff.Replace(1, 2, "X"), classifyMcImeDiff(old, new))
    }

    @Test
    fun `region delete by backspace is a replace with empty text`() {
        val old = value("abc", TextRange(1, 2))
        val new = value("ac", 1)
        assertEquals(McImeDiff.Replace(1, 2, ""), classifyMcImeDiff(old, new))
    }

    @Test
    fun `backward region orientation normalizes to min max`() {
        val old = TextFieldValue("abc", TextRange(2, 1))
        val new = value("aXc", 2)
        assertEquals(McImeDiff.Replace(1, 2, "X"), classifyMcImeDiff(old, new))
    }

    @Test
    fun `autocorrect away from the cursor is Other with the changed range`() {
        val old = value("the cat", 7)
        val new = value("the dog", 7)
        assertEquals(McImeDiff.Other(4, 7, "dog"), classifyMcImeDiff(old, new))
    }

    @Test
    fun `selectAll plus typing is a whole range replace (VM falls back)`() {
        val old = value("abc", TextRange(0, 3))
        val new = value("X", 1)
        assertEquals(McImeDiff.Replace(0, 3, "X"), classifyMcImeDiff(old, new))
    }

    @Test
    fun `deletion away from the cursor is Other`() {
        val old = value("abc def", 7)
        val new = value("abc ef", 6)
        // Удалён 'd' (offset 4) — не у курсора: фолбэк диапазоном.
        assertEquals(McImeDiff.Other(4, 5, ""), classifyMcImeDiff(old, new))
    }

    @Test
    fun `unchanged text is NoChange`() {
        val old = value("abc", 1)
        assertEquals(McImeDiff.NoChange, classifyMcImeDiff(old, value("abc", 3)))
    }

    @Test
    fun `composition on either side degrades to Other`() {
        val old = TextFieldValue("abc", TextRange(1, 2), composition = TextRange(1, 2))
        val new = value("aXc", 2)
        assertEquals(McImeDiff.Other(1, 2, "X"), classifyMcImeDiff(old, new))
    }

    @Test
    fun `newline insert is classified (adapter exits mc before fan-out)`() {
        val old = value("ab", 2)
        val new = value("ab\n", 3)
        assertEquals(McImeDiff.Insert(2, "\n"), classifyMcImeDiff(old, new))
    }

    @Test
    fun `toAbsolute maps field coordinates to document offsets`() {
        val origin = 100
        assertEquals(McImeEdit.Insert(101, "b"), McImeDiff.Insert(1, "b").toAbsolute(origin))
        assertEquals(McImeEdit.DeleteBackward(102, 1), McImeDiff.DeleteBackward(2, 1).toAbsolute(origin))
        assertEquals(McImeEdit.DeleteForward(101, 2), McImeDiff.DeleteForward(1, 2).toAbsolute(origin))
        assertEquals(McImeEdit.Replace(101, 102, "X"), McImeDiff.Replace(1, 2, "X").toAbsolute(origin))
        assertEquals(McImeEdit.Fallback(104, 107, "dog"), McImeDiff.Other(4, 7, "dog").toAbsolute(origin))
        assertEquals(null, McImeDiff.NoChange.toAbsolute(origin))
    }
}