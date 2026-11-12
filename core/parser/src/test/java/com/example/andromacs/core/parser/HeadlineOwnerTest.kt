package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The deepest headline owning a source line (S-020 FR-B5, T-112).
 *
 * Ranges come from the Rust model (ADR-0017); the fixtures are read through
 * `andromacs.fixtures.dir` (ADR-0009).
 */
class HeadlineOwnerTest {

    @Test
    fun `a line inside a nested headline belongs to that headline`() {
        val document = TestDocuments.parseFixture("nested.org")

        assertEquals("Level 8", HeadlineOwner.ownerOf(document, 22)?.title)
        assertEquals("Level 3", HeadlineOwner.ownerOf(document, 7)?.title)
    }

    @Test
    fun `the headline line itself is owned by that headline`() {
        val document = TestDocuments.parseFixture("nested.org")

        assertEquals("Level 1", HeadlineOwner.ownerOf(document, 0)?.title)
        assertEquals("Level 3", HeadlineOwner.ownerOf(document, 6)?.title)
        assertEquals("Second Level 1", HeadlineOwner.ownerOf(document, 30)?.title)
    }

    @Test
    fun `a line in the parent body belongs to the parent`() {
        val document = TestDocuments.parseFixture("nested.org")

        assertEquals("Level 1", HeadlineOwner.ownerOf(document, 1)?.title)
        assertEquals("Level 1", HeadlineOwner.ownerOf(document, 2)?.title)
    }

    @Test
    fun `a line after a nested subtree belongs to the matching sibling`() {
        val document = TestDocuments.parseFixture("nested.org")

        assertEquals("Back to Level 3", HeadlineOwner.ownerOf(document, 24)?.title)
        assertEquals("Back to Level 2", HeadlineOwner.ownerOf(document, 28)?.title)
    }

    @Test
    fun `a line before the first headline has no owner`() {
        val document = TestDocuments.parseFixture("simple.org")

        assertNull(HeadlineOwner.ownerOf(document, 0))
        assertNull(HeadlineOwner.ownerOf(document, 2))
        assertEquals("Introduction", HeadlineOwner.ownerOf(document, 3)?.title)
    }

    @Test
    fun `lines outside the document have no owner`() {
        val document = TestDocuments.parseFixture("nested.org")

        assertNull(HeadlineOwner.ownerOf(document, -1))
        assertNull(HeadlineOwner.ownerOf(document, document.lines))
        assertNull(HeadlineOwner.ownerOf(document, document.lines + 10))
    }
}
