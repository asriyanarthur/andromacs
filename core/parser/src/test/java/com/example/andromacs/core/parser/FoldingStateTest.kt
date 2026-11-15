package com.example.andromacs.core.parser

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pure folding-state tests (S-004 FR-8, T-026).
 */
class FoldingStateTest {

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
    fun `toggle collapses and expands a subtree`() {
        val a = document.roots[0]
        val collapsed = FoldingState().toggle(a)

        assertTrue(collapsed.isCollapsed(a))
        assertEquals(listOf("A", "E"), collapsed.visible(document).map { it.title })

        val expanded = collapsed.toggle(a)
        assertFalse(expanded.isCollapsed(a))
        assertEquals(
            listOf("A", "B", "C", "D", "E"),
            expanded.visible(document).map { it.title },
        )
    }

    @Test
    fun `independent toggles are preserved when a parent is expanded`() {
        val a = document.roots[0]
        val b = a.children[0]

        val state = FoldingState()
            .toggle(a)
            .toggle(b)
        assertEquals(listOf("A", "E"), state.visible(document).map { it.title })

        val expandedParent = state.toggle(a)
        // B is visible again, but its own C stays hidden.
        assertEquals(listOf("A", "B", "D", "E"), expandedParent.visible(document).map { it.title })
        assertTrue(expandedParent.isCollapsed(b))
    }

    @Test
    fun `collapseAll hides all descendants and expandAll restores everything`() {
        val collapsed = FoldingState().collapseAll(document)

        assertEquals(listOf("A", "E"), collapsed.visible(document).map { it.title })
        assertEquals(2, collapsed.collapsed.size)

        val expanded = collapsed.expandAll()
        assertTrue(expanded.collapsed.isEmpty())
        assertEquals(5, expanded.visible(document).size)
    }

    @Test
    fun `leaf toggle does not change visibility`() {
        val leaf = document.roots[1]
        val state = FoldingState().toggle(leaf)

        assertTrue(state.isCollapsed(leaf))
        assertEquals(5, state.visible(document).size)
    }

    @Test
    fun `nested fixture visibility counts`() {
        val nested = parseFixture("nested.org")
        val initial = FoldingState()
        assertEquals(11, initial.visible(nested).size)

        val level1 = nested.roots[0]
        val collapsedRoot = initial.toggle(level1)
        assertEquals(listOf("Level 1", "Second Level 1"), collapsedRoot.visible(nested).map { it.title })

        val all = initial.collapseAll(nested)
        assertEquals(2, all.visible(nested).size)
    }

    @Test
    fun `large fixture collapseAll leaves one row per section`() {
        val large = parseFixture("large.org")
        val initial = FoldingState()
        assertEquals(1_200, initial.visible(large).size)

        val all = initial.collapseAll(large)
        assertEquals(200, all.visible(large).size)
        assertEquals(200, all.collapsed.size)
        assertTrue(all.visible(large).all { headline -> headline.level == 1 })

        val firstSection = large.roots.first()
        val oneSection = initial.toggle(firstSection)
        assertEquals(1_195, oneSection.visible(large).size)
    }

    @Test
    fun `allParentsCollapsed is true only when every parent is collapsed`() {
        assertFalse(FoldingState().allParentsCollapsed(document))

        val oneParent = FoldingState().toggle(document.roots[0])
        assertFalse(oneParent.allParentsCollapsed(document)) // B is still expanded

        assertTrue(FoldingState().collapseAll(document).allParentsCollapsed(document))

        val nested = parseFixture("nested.org")
        val collapsed = FoldingState().collapseAll(nested)
        assertTrue(collapsed.allParentsCollapsed(nested))

        val reopened = collapsed.toggle(nested.roots[0])
        assertFalse(reopened.allParentsCollapsed(nested))
    }

    @Test
    fun `allParentsCollapsed is true when there are no parents`() {
        val leaves = TestDocuments.parse(listOf("* A", "* B"))
        assertTrue(FoldingState().allParentsCollapsed(leaves))
        assertTrue(FoldingState().collapseAll(leaves).allParentsCollapsed(leaves))
    }

    private fun parseFixture(name: String): OrgDocument =
        TestDocuments.parseFixture(name)
}
