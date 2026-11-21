package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pure `#+STARTUP:` visibility → [FoldingState] mapping (S-040 FR-2, TC-2,
 * T-231). Tree: A(1) → B(2) → C(3), D(2); E(1) — like [FoldingStateTest].
 */
class StartupFoldingTest {

    private val document by lazy {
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
    fun `overview equals collapseAll`() {
        val state = StartupFolding.initial(document, StartupVisibility.Overview)

        assertEquals(FoldingState().collapseAll(document), state)
        assertEquals(listOf("A", "E"), state.visible(document).map { it.title })
    }

    @Test
    fun `show2levels collapses parents of level 2 and deeper`() {
        val state = StartupFolding.initial(document, StartupVisibility.ShowLevels(2))

        // B (level 2, parent of C) is collapsed; level 3 stays hidden.
        assertTrue(state.isCollapsed(document.roots[0].children[0]))
        assertEquals(listOf("A", "B", "D", "E"), state.visible(document).map { it.title })
    }

    @Test
    fun `show3levels on a three-level tree keeps everything visible`() {
        val state = StartupFolding.initial(document, StartupVisibility.ShowLevels(3))

        // C is a leaf: no parent has level >= 3, nothing is collapsed.
        assertTrue(state.collapsed.isEmpty())
        assertEquals(listOf("A", "B", "C", "D", "E"), state.visible(document).map { it.title })
    }

    @Test
    fun `show5levels on a shallow tree is expanded`() {
        val state = StartupFolding.initial(document, StartupVisibility.ShowLevels(5))

        assertEquals(FoldingState(), state)
        assertEquals(5, state.visible(document).size)
    }

    @Test
    fun `content showall and null map to the empty state`() {
        assertEquals(FoldingState(), StartupFolding.initial(document, StartupVisibility.Content))
        assertEquals(FoldingState(), StartupFolding.initial(document, StartupVisibility.ShowAll))
        assertEquals(FoldingState(), StartupFolding.initial(document, null))
    }

    @Test
    fun `leaves are never collapsed`() {
        val overview = StartupFolding.initial(document, StartupVisibility.Overview)
        val levels = StartupFolding.initial(document, StartupVisibility.ShowLevels(2))

        val leafE = document.roots[1]
        val leafD = document.roots[0].children[1]
        val leafC = document.roots[0].children[0].children[0]
        assertFalse(overview.isCollapsed(leafE))
        assertFalse(levels.isCollapsed(leafD))
        assertFalse(levels.isCollapsed(leafC))
        // Only parents carry keys.
        assertEquals(2, overview.collapsed.size)
        assertEquals(1, levels.collapsed.size)
    }

    @Test
    fun `show3levels on a four-level tree hides level 4 only`() {
        val deep = TestDocuments.parse(
            listOf(
                "* A",
                "** B",
                "*** C",
                "**** D",
                "* E",
            ),
        )
        val state = StartupFolding.initial(deep, StartupVisibility.ShowLevels(3))

        assertEquals(listOf("A", "B", "C", "E"), state.visible(deep).map { it.title })
        assertTrue(state.isCollapsed(deep.roots[0].children[0].children[0]))
    }

    @Test
    fun `empty document yields the empty state for every visibility`() {
        val empty = TestDocuments.parse(emptyList())

        assertEquals(FoldingState(), StartupFolding.initial(empty, StartupVisibility.Overview))
        assertEquals(FoldingState(), StartupFolding.initial(empty, StartupVisibility.ShowLevels(2)))
        assertEquals(FoldingState(), StartupFolding.initial(empty, null))
    }
}
