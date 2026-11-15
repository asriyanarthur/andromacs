package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Pure selection-model tests (S-036 FR-B3/B5, TC-1…TC-3, T-197).
 *
 * The tree is built directly from [Headline] values (no Rust core needed), and
 * visible rows come from [OutlineTree.flatten], so the tests cover the same
 * list the ViewModel will feed the model.
 */
class OutlineSelectionTest {

    private val c = headline("C", level = 3, startLine = 2)
    private val b = headline("B", level = 2, startLine = 1, children = listOf(c))
    private val d = headline("D", level = 2, startLine = 3)
    private val a = headline("A", level = 1, startLine = 0, children = listOf(b, d))
    private val e = headline("E", level = 1, startLine = 4)
    private val roots = listOf(a, e)

    /** `A0 B1 C2 D3 E4`. */
    private val entries = OutlineTree.flatten(roots)

    @Test
    fun `move down walks visible rows`() {
        assertEquals(1, OutlineSelection.move(entries, 0, 1))
        assertEquals(2, OutlineSelection.move(entries, 1, 1))
        assertEquals(4, OutlineSelection.move(entries, 2, 2))
    }

    @Test
    fun `move up walks visible rows`() {
        assertEquals(3, OutlineSelection.move(entries, 4, -1))
        assertEquals(1, OutlineSelection.move(entries, 3, -2))
        assertEquals(0, OutlineSelection.move(entries, 2, -5))
    }

    @Test
    fun `move stops at the first and last row`() {
        assertEquals(0, OutlineSelection.move(entries, 0, -1))
        assertEquals(4, OutlineSelection.move(entries, 4, 1))
        assertEquals(4, OutlineSelection.move(entries, 3, 100))
    }

    @Test
    fun `move without a selection resolves the initial row first`() {
        // null → initial row (the first one); delta is applied from there.
        assertEquals(0, OutlineSelection.move(entries, null, 0))
        assertEquals(1, OutlineSelection.move(entries, null, 1))
        assertEquals(0, OutlineSelection.move(entries, null, -1))
        // A line that is not a row (e.g. old position) resolves to the first.
        assertEquals(1, OutlineSelection.move(entries, 99, 1))
    }

    @Test
    fun `move keeps delta zero on the current row`() {
        assertEquals(3, OutlineSelection.move(entries, 3, 0))
    }

    @Test
    fun `move on an empty list is null`() {
        assertNull(OutlineSelection.move(emptyList(), 0, 1))
        assertNull(OutlineSelection.move(emptyList(), null, -1))
    }

    @Test
    fun `move skips rows hidden by folding`() {
        val collapsedA = OutlineTree.flatten(roots, setOf(FoldingKey.of(a)))
        assertEquals(listOf(0, 4), collapsedA.map { entry -> entry.headline.startLine })
        assertEquals(4, OutlineSelection.move(collapsedA, 0, 1))
        assertEquals(0, OutlineSelection.move(collapsedA, 4, -1))
    }

    @Test
    fun `resolveVisible keeps a visible row`() {
        assertEquals(3, OutlineSelection.resolveVisible(roots, entries, 3))
    }

    @Test
    fun `resolveVisible picks the nearest visible ancestor`() {
        // B collapsed: C is hidden, its parent B is still visible.
        val collapsedB = OutlineTree.flatten(roots, setOf(FoldingKey.of(b)))
        assertEquals(1, OutlineSelection.resolveVisible(roots, collapsedB, 2))
    }

    @Test
    fun `resolveVisible picks the closest of several ancestors`() {
        // A collapsed: B and C are hidden, only A (the root) is visible.
        val collapsedA = OutlineTree.flatten(roots, setOf(FoldingKey.of(a)))
        assertEquals(0, OutlineSelection.resolveVisible(roots, collapsedA, 2))
        assertEquals(0, OutlineSelection.resolveVisible(roots, collapsedA, 3))
    }

    @Test
    fun `resolveVisible falls back to the first visible row`() {
        // Root A is filtered out (narrowing): no visible ancestor remains.
        val narrowed = OutlineTree.flatten(listOf(e))
        assertEquals(4, OutlineSelection.resolveVisible(roots, narrowed, 2))
        // A line that is not a headline at all behaves the same way.
        assertEquals(4, OutlineSelection.resolveVisible(roots, narrowed, 42))
    }

    @Test
    fun `resolveVisible on an empty list or without a selection`() {
        assertNull(OutlineSelection.resolveVisible(roots, emptyList(), 2))
        assertNull(OutlineSelection.resolveVisible(roots, emptyList(), null))
        assertEquals(0, OutlineSelection.resolveVisible(roots, entries, null))
    }

    @Test
    fun `initial prefers the exact start line`() {
        assertEquals(2, OutlineSelection.initial(entries, 2))
    }

    @Test
    fun `initial falls back to the first row at or after the start line`() {
        // Line 2 (C) is hidden because B is collapsed; the next visible row wins.
        val collapsedB = OutlineTree.flatten(roots, setOf(FoldingKey.of(b)))
        assertEquals(listOf(0, 1, 3, 4), collapsedB.map { entry -> entry.headline.startLine })
        assertEquals(3, OutlineSelection.initial(collapsedB, 2))
    }

    @Test
    fun `initial falls back to the first row`() {
        assertEquals(0, OutlineSelection.initial(entries, 99))
        assertEquals(0, OutlineSelection.initial(entries, null))
        assertNull(OutlineSelection.initial(emptyList(), 2))
        assertNull(OutlineSelection.initial(emptyList(), null))
    }

    private fun headline(
        title: String,
        level: Int,
        startLine: Int,
        children: List<Headline> = emptyList(),
    ): Headline = Headline(
        level = level,
        title = title,
        startLine = startLine,
        endLine = startLine + 1,
        children = children,
    )
}
