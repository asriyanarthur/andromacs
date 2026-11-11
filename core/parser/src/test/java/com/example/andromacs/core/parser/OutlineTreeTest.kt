package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pure outline presentation tests (T-025): visible tree and capped indentation.
 */
class OutlineTreeTest {

    private val doc by lazy {
        TestDocuments.parse(
            listOf(
                "* A",
                "** B",
                "*** C",
                "** D",
                "* E",
            ),
        )
    }

    @Test
    fun `flattens the tree depth first`() {
        val entries = OutlineTree.flatten(doc.roots)

        assertEquals(listOf("A", "B", "C", "D", "E"), entries.map { it.headline.title })
        assertTrue(entries[0].hasChildren)
        assertTrue(entries[1].hasChildren)
        assertFalse(entries[2].hasChildren)
        assertFalse(entries[4].hasChildren)
    }

    @Test
    fun `collapsed subtree hides all descendants but keeps siblings`() {
        val entries = OutlineTree.flatten(doc.roots, collapsed = setOf(FoldingKey.of(doc.roots[0])))

        assertEquals(listOf("A", "E"), entries.map { it.headline.title })
    }

    @Test
    fun `collapsing a child keeps its parent and siblings visible`() {
        val b = doc.roots[0].children[0]
        val entries = OutlineTree.flatten(doc.roots, collapsed = setOf(FoldingKey.of(b)))

        assertEquals(listOf("A", "B", "D", "E"), entries.map { it.headline.title })
        assertTrue(entries.single { it.headline.title == "B" }.hasChildren)
    }

    @Test
    fun `empty document has no rows`() {
        assertTrue(OutlineTree.flatten(emptyList()).isEmpty())
    }

    @Test
    fun `indent is 0-based and capped for deep levels`() {
        assertEquals(0, OutlineTree.indentLevel(1))
        assertEquals(1, OutlineTree.indentLevel(2))
        assertEquals(7, OutlineTree.indentLevel(8))
        assertEquals(7, OutlineTree.indentLevel(9))
        assertEquals(7, OutlineTree.indentLevel(100))
        assertEquals(2, OutlineTree.indentLevel(3, maxIndentLevel = 3))
        assertEquals(2, OutlineTree.indentLevel(50, maxIndentLevel = 3))
    }
}
