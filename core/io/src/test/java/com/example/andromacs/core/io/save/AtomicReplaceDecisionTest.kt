package com.example.andromacs.core.io.save

import org.junit.Assert.assertEquals
import org.junit.Test

/** Post-rename verification matrix (T-105). */
class AtomicReplaceDecisionTest {

    @Test
    fun `same name means the provider replaced the document`() {
        assertEquals(
            AtomicReplaceOutcome.REPLACED,
            decideAtomicReplace(originalName = "demo.org", resultingName = "demo.org"),
        )
    }

    @Test
    fun `de-duplicated name means the provider created a duplicate`() {
        assertEquals(
            AtomicReplaceOutcome.NOT_REPLACED,
            decideAtomicReplace(originalName = "demo.org", resultingName = "demo (1).org"),
        )
    }

    @Test
    fun `null resulting name is not a replacement`() {
        assertEquals(
            AtomicReplaceOutcome.NOT_REPLACED,
            decideAtomicReplace(originalName = "demo.org", resultingName = null),
        )
    }

    @Test
    fun `case differs means the original was not replaced`() {
        assertEquals(
            AtomicReplaceOutcome.NOT_REPLACED,
            decideAtomicReplace(originalName = "demo.org", resultingName = "Demo.org"),
        )
    }

    @Test
    fun `empty resulting name is not a replacement`() {
        assertEquals(
            AtomicReplaceOutcome.NOT_REPLACED,
            decideAtomicReplace(originalName = "demo.org", resultingName = ""),
        )
    }

    @Test
    fun `temp name means the document was not renamed to the target`() {
        assertEquals(
            AtomicReplaceOutcome.NOT_REPLACED,
            decideAtomicReplace(
                originalName = "demo.org",
                resultingName = "demo.org.tmp-4f6b",
            ),
        )
    }
}
