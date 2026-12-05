package com.example.andromacs.ui.edit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests of the editor kill-ring and the mark/region helpers (S-059 AC-1,
 * T-314): capacity/eviction, yank-pop cycling (older wraps to the head) and
 * the coordinate helpers used by the text surfaces.
 */
class KillRingTest {

    @Test
    fun `head is the last pushed text`() {
        val ring = KillRing()
        assertTrue(ring.isEmpty())
        assertNull(ring.head())
        ring.push("one")
        ring.push("two")
        assertEquals("two", ring.head())
        assertEquals(2, ring.size)
    }

    @Test
    fun `empty text is not pushed`() {
        val ring = KillRing()
        ring.push("")
        assertTrue(ring.isEmpty())
        ring.push("a")
        ring.push("")
        assertEquals(1, ring.size)
        assertEquals("a", ring.head())
    }

    @Test
    fun `consecutive duplicates are kept like Emacs`() {
        // S-059 FR-6: push always; Emacs does not collapse repeated kills.
        val ring = KillRing()
        ring.push("x")
        ring.push("x")
        assertEquals(2, ring.size)
    }

    @Test
    fun `capacity evicts the oldest entry`() {
        val ring = KillRing(capacity = 3)
        ring.push("a")
        ring.push("b")
        ring.push("c")
        ring.push("d")
        assertEquals(3, ring.size)
        assertEquals("d", ring.head())
        // Older order: c, b, a was evicted → after b comes c again (wrap).
        assertEquals("c", ring.older())
        assertEquals("b", ring.older())
        assertEquals("d", ring.older())
    }

    @Test
    fun `older cycles through the history and wraps to the head`() {
        val ring = KillRing()
        ring.push("first")
        ring.push("second")
        ring.push("third")
        assertEquals("second", ring.older())
        assertEquals("first", ring.older())
        assertEquals("third", ring.older())
        assertEquals("second", ring.older())
    }

    @Test
    fun `push restarts the yank-pop cycle at the head`() {
        val ring = KillRing()
        ring.push("a")
        ring.push("b")
        ring.older()
        ring.older()
        // A new kill starts a fresh cycle: the next M-y goes to the older item.
        ring.push("c")
        assertEquals("b", ring.older())
    }

    @Test
    fun `older on an empty ring is null`() {
        assertNull(KillRing().older())
    }

    @Test
    fun `default capacity is twenty`() {
        assertEquals(20, KillRing.DEFAULT_CAPACITY)
        val ring = KillRing()
        repeat(25) { index -> ring.push("item-$index") }
        assertEquals(20, ring.size)
    }

    @Test
    fun `clear removes everything and restarts the cycle`() {
        val ring = KillRing()
        ring.push("a")
        ring.older()
        ring.clear()
        assertTrue(ring.isEmpty())
        assertNull(ring.head())
        assertNull(ring.older())
    }

    // --- Regions ------------------------------------------------------------

    @Test
    fun `region normalizes mark and point order`() {
        assertEquals(Region(2, 6), Regions.of(6, 2))
        assertEquals(Region(2, 6), Regions.of(2, 6))
        assertEquals(Region(3, 3), Regions.of(3, 3))
        assertTrue(Regions.of(3, 3).isEmpty)
        assertEquals(4, Regions.of(2, 6).length)
    }

    @Test
    fun `region text is the substring between mark and point`() {
        assertEquals("bc", Regions.text("abcdef", mark = 1, point = 3))
        assertEquals("bc", Regions.text("abcdef", mark = 3, point = 1))
        assertEquals("", Regions.text("abcdef", mark = 2, point = 2))
    }

    @Test
    fun `region clamps to the text bounds`() {
        val clamped = Regions.of(-5, 99, limit = 4)
        assertEquals(Region(0, 4), clamped)
        assertEquals("abcd", clamped.text("abcdef"))
        // Both bounds on the same side collapse to an empty region.
        assertTrue(Regions.of(-9, -1, limit = 4).isEmpty)
    }

    @Test
    fun `row range is inclusive and independent of direction`() {
        assertEquals(3..5, Regions.rowRange(3, 5))
        assertEquals(3..5, Regions.rowRange(5, 3))
        assertEquals(2..2, Regions.rowRange(2, 2))
    }

    @Test
    fun `region text tolerates an out-of-bounds region`() {
        // The screen may hold a stale mark after an external edit: substring
        // bounds are clamped, never thrown (S-059 §8).
        assertEquals("cd", Region(2, 99).text("abcd"))
        assertEquals("", Region(50, 60).text("abcd"))
        assertFalse(Region(50, 60).clampTo(4).length > 0)
    }
}
