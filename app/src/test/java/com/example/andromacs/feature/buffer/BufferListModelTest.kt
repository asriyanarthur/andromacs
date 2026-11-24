package com.example.andromacs.feature.buffer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests of the pure MRU buffer model (S-041 FR-B1, TC-2, T-237).
 *
 * The model is a plain class without Android dependencies, so these tests need
 * no SDK beyond the `:app` unit-test task.
 */
class BufferListModelTest {

    @Test
    fun `new buffers are added to the front, most recent first`() {
        val model = BufferListModel()

        model.touch("a.org", BufferView.OUTLINE)
        model.touch("b.org", BufferView.EDITOR)

        assertEquals(listOf("b.org", "a.org"), model.paths())
        assertEquals(BufferEntry("b.org", BufferView.EDITOR), model.entries.first())
    }

    @Test
    fun `touching an existing buffer moves it to the front`() {
        val model = BufferListModel()
        model.touch("a.org", BufferView.OUTLINE)
        model.touch("b.org", BufferView.OUTLINE)
        model.touch("c.org", BufferView.OUTLINE)

        model.touch("a.org", BufferView.OUTLINE)

        assertEquals(listOf("a.org", "c.org", "b.org"), model.paths())
    }

    @Test
    fun `touching an existing buffer updates the last view`() {
        val model = BufferListModel()
        model.touch("a.org", BufferView.OUTLINE)

        model.touch("a.org", BufferView.EDITOR)

        assertEquals(listOf(BufferEntry("a.org", BufferView.EDITOR)), model.entries)
    }

    @Test
    fun `kill removes an open buffer and reports it existed`() {
        val model = BufferListModel()
        model.touch("a.org", BufferView.OUTLINE)
        model.touch("b.org", BufferView.OUTLINE)

        assertTrue(model.kill("a.org"))
        assertEquals(listOf("b.org"), model.paths())
    }

    @Test
    fun `kill of a missing buffer returns false`() {
        val model = BufferListModel()

        assertFalse(model.kill("missing.org"))
        assertTrue(model.entries.isEmpty())
    }

    @Test
    fun `dirty flags are set and reset`() {
        val model = BufferListModel()
        model.touch("a.org", BufferView.EDITOR)

        model.setDirty("a.org", true)
        assertEquals(setOf("a.org"), model.dirtyPaths)

        model.setDirty("a.org", false)
        assertTrue(model.dirtyPaths.isEmpty())
    }

    @Test
    fun `kill forgets the dirty flag of the buffer`() {
        val model = BufferListModel()
        model.touch("a.org", BufferView.EDITOR)
        model.setDirty("a.org", true)

        model.kill("a.org")

        assertTrue(model.dirtyPaths.isEmpty())
    }

    @Test
    fun `a new buffer evicts the oldest clean buffer at capacity`() {
        val model = BufferListModel(capacity = 2)
        model.touch("a.org", BufferView.OUTLINE)
        model.touch("b.org", BufferView.OUTLINE)

        model.touch("c.org", BufferView.OUTLINE)

        assertEquals(listOf("c.org", "b.org"), model.paths())
    }

    @Test
    fun `dirty buffers are not evicted, the next oldest clean one is`() {
        val model = BufferListModel(capacity = 2)
        model.touch("a.org", BufferView.EDITOR)
        model.setDirty("a.org", true)
        model.touch("b.org", BufferView.OUTLINE)

        model.touch("c.org", BufferView.OUTLINE)

        assertEquals(listOf("c.org", "a.org"), model.paths())
        assertEquals(setOf("a.org"), model.dirtyPaths)
    }

    @Test
    fun `the list may overflow capacity when every buffer is dirty`() {
        val model = BufferListModel(capacity = 1)
        model.touch("a.org", BufferView.EDITOR)
        model.setDirty("a.org", true)
        model.touch("b.org", BufferView.EDITOR)
        model.setDirty("b.org", true)

        model.touch("c.org", BufferView.EDITOR)

        assertEquals(listOf("c.org", "b.org", "a.org"), model.paths())
    }

    @Test
    fun `a new occur adds exactly one buffer at the front`() {
        val model = BufferListModel()
        model.touch("a.org", BufferView.OUTLINE)

        model.setOccur(true)

        assertEquals(listOf(BufferListModel.OCCUR_PATH, "a.org"), model.paths())
        assertTrue(model.hasOccur)
    }

    @Test
    fun `a repeated occur replaces the same buffer and touches it to the front`() {
        val model = BufferListModel()
        model.setOccur(true)
        model.touch("a.org", BufferView.OUTLINE)

        model.setOccur(true)

        assertEquals(listOf(BufferListModel.OCCUR_PATH, "a.org"), model.paths())
        assertEquals(1, model.entries.count { it.path == BufferListModel.OCCUR_PATH })
    }

    @Test
    fun `touching a file buffer after occur keeps occur second in the MRU order`() {
        val model = BufferListModel()
        model.touch("a.org", BufferView.OUTLINE)
        model.setOccur(true)

        model.touch("a.org", BufferView.EDITOR)

        assertEquals(listOf("a.org", BufferListModel.OCCUR_PATH), model.paths())
    }

    @Test
    fun `killOccur removes the special buffer`() {
        val model = BufferListModel()
        model.setOccur(true)

        model.killOccur()

        assertFalse(model.hasOccur)
        assertTrue(model.entries.isEmpty())
    }

    @Test
    fun `occur is not counted against capacity`() {
        val model = BufferListModel(capacity = 1)
        model.touch("a.org", BufferView.OUTLINE)
        model.setOccur(true)

        model.touch("b.org", BufferView.OUTLINE)

        assertEquals(listOf("b.org", BufferListModel.OCCUR_PATH), model.paths())
        assertTrue(model.hasOccur)
    }

    @Test
    fun `evictOverflow returns the evicted paths, oldest first`() {
        val model = BufferListModel(capacity = 1)
        model.touch("a.org", BufferView.EDITOR)
        model.setDirty("a.org", true)
        model.touch("b.org", BufferView.EDITOR)
        model.setDirty("b.org", true)
        model.touch("c.org", BufferView.OUTLINE)

        model.setDirty("a.org", false)
        model.setDirty("b.org", false)

        assertEquals(listOf("a.org", "b.org"), model.evictOverflow())
        assertEquals(listOf("c.org"), model.paths())
    }

    @Test
    fun `the default capacity is twenty buffers`() {
        val model = BufferListModel()
        repeat(21) { index -> model.touch("f$index.org", BufferView.OUTLINE) }

        assertEquals(BufferListModel.DEFAULT_CAPACITY, model.entries.size)
        assertFalse(model.paths().contains("f0.org"))
    }

    // --- *Clocktable* slot (S-045 FR-C2.2, T-258) -----------------------------

    @Test
    fun `a new clocktable adds exactly one buffer at the front`() {
        val model = BufferListModel()
        model.touch("a.org", BufferView.OUTLINE)

        model.setClocktable(true)

        assertEquals(listOf(BufferListModel.CLOCKTABLE_PATH, "a.org"), model.paths())
        assertTrue(model.hasClocktable)
        assertFalse(model.hasOccur)
    }

    @Test
    fun `a repeated clocktable replaces the same buffer and touches it to the front`() {
        val model = BufferListModel()
        model.setClocktable(true)
        model.touch("a.org", BufferView.OUTLINE)

        model.setClocktable(true)

        assertEquals(listOf(BufferListModel.CLOCKTABLE_PATH, "a.org"), model.paths())
        assertEquals(1, model.entries.count { it.path == BufferListModel.CLOCKTABLE_PATH })
    }

    @Test
    fun `killClocktable removes the special buffer`() {
        val model = BufferListModel()
        model.setClocktable(true)

        model.killClocktable()

        assertFalse(model.hasClocktable)
        assertTrue(model.entries.isEmpty())
    }

    @Test
    fun `clocktable is not counted against capacity and never evicted`() {
        val model = BufferListModel(capacity = 1)
        model.touch("a.org", BufferView.OUTLINE)
        model.setClocktable(true)

        model.touch("b.org", BufferView.OUTLINE)

        assertEquals(listOf("b.org", BufferListModel.CLOCKTABLE_PATH), model.paths())
        assertTrue(model.hasClocktable)
    }

    @Test
    fun `occur and clocktable coexist as independent special slots`() {
        val model = BufferListModel(capacity = 1)
        model.setOccur(true)
        model.setClocktable(true)
        model.touch("a.org", BufferView.OUTLINE)

        model.touch("b.org", BufferView.OUTLINE)

        // Both special slots survive the file-buffer eviction (FR-B1).
        assertEquals(
            listOf("b.org", BufferListModel.CLOCKTABLE_PATH, BufferListModel.OCCUR_PATH),
            model.paths(),
        )
        assertTrue(model.hasOccur)
        assertTrue(model.hasClocktable)
        assertTrue(BufferListModel.isSpecial(BufferListModel.OCCUR_PATH))
        assertTrue(BufferListModel.isSpecial(BufferListModel.CLOCKTABLE_PATH))
        assertFalse(BufferListModel.isSpecial("a.org"))
    }

    private fun BufferListModel.paths(): List<String> = entries.map { it.path }
}
