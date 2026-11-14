package com.example.andromacs.core.common

import com.example.andromacs.core.index.IndexStatus
import com.example.andromacs.core.index.IndexStatusStore
import com.example.andromacs.core.mirror.MirrorStatus
import com.example.andromacs.core.mirror.MirrorStatusStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The single status-store implementation (S-025 FR-1, TC-4).
 *
 * Also covers the two domain stores: they are now [StatusStore] instances, so
 * the public API (`status`, `publish`, `clear`) the ViewModels subscribe to
 * must stay intact.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StatusStoreTest {

    @Test
    fun `publish replaces the current value`() {
        val store = StatusStore(0)

        assertEquals(0, store.flow.value)

        store.publish(7)

        assertEquals(7, store.flow.value)
    }

    @Test
    fun `clear restores the initial value`() {
        val store = StatusStore("initial")

        store.publish("changed")
        store.clear()

        assertEquals("initial", store.flow.value)
    }

    @Test
    fun `the flow emits the current value and every update`() = runTest {
        val store = StatusStore(0)
        val seen = mutableListOf<Int>()
        val collector = launch(UnconfinedTestDispatcher(testScheduler)) {
            store.flow.toList(seen)
        }

        store.publish(1)
        store.publish(2)
        store.clear()
        collector.cancel()

        assertEquals(listOf(0, 1, 2, 0), seen)
    }

    @Test
    fun `the mirror status store keeps its nullable public API`() {
        val store = MirrorStatusStore()
        assertNull(store.status.value)

        store.publish(MirrorStatus(rootIdMissing = true))
        assertEquals(true, store.status.value?.rootIdMissing)

        store.clear()
        assertNull(store.status.value)
    }

    @Test
    fun `the index status store keeps its public API`() {
        val store = IndexStatusStore()
        assertEquals(IndexStatus(), store.status.value)

        store.publish(IndexStatus(running = true, total = 4))
        assertEquals(IndexStatus(running = true, total = 4), store.status.value)

        store.clear()
        assertEquals(IndexStatus(), store.status.value)
    }
}
