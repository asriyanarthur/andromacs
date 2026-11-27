package com.example.andromacs.feature.outline

import com.example.andromacs.core.parser.FoldingKey
import com.example.andromacs.core.parser.FoldingState
import com.example.andromacs.core.parser.FoldingStatePersistence
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * FR-2/FR-3/FR-6/FR-7 of the cross-session folding store (S-046, T-264 круг 2):
 * debounce + single-flight write, ON_STOP flush, GC against live mirror paths,
 * empty-snapshot → file deleted, missing file → empty map, write failure does
 * not throw (the store never breaks the in-session path).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FoldingStateStoreTest {

    private fun store(
        dir: File,
        scope: CoroutineScope,
        live: Set<String> = setOf("root/a.org", "root/b.org"),
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ) = FoldingStateStore(
        file = File(dir, FoldingStateStore.FILE_NAME),
        livePaths = { live },
        scope = scope,
        ioDispatcher = ioDispatcher,
    )

    private fun readFile(dir: File) = FoldingStatePersistence.read(File(dir, FoldingStateStore.FILE_NAME).readLines())

    @Test
    fun `loadOnce on a missing file returns an empty map and does not create the file`() = runTest {
        val dir = File.createTempFile("folding", "dir").apply { delete(); mkdir() }
        val st = store(dir, scope = this, ioDispatcher = this.coroutineContext[CoroutineDispatcher] ?: Dispatchers.Main)
        assertTrue(st.loadOnce().isEmpty())
        assertFalse(File(dir, FoldingStateStore.FILE_NAME).exists())
    }

    @Test
    fun `scheduleWrite debounces and writes a full snapshot after the debounce window`() = runTest {
        val dir = File.createTempFile("folding", "dir").apply { delete(); mkdir() }
        val st = store(dir, scope = this, ioDispatcher = this.coroutineContext[CoroutineDispatcher] ?: Dispatchers.Main)
        st.loadOnce()
        st.scheduleWrite("root/a.org", FoldingState(collapsed = setOf(FoldingKey(3, 1))))

        assertFalse(File(dir, FoldingStateStore.FILE_NAME).exists())
        advanceTimeBy(900)
        assertFalse(File(dir, FoldingStateStore.FILE_NAME).exists())
        advanceTimeBy(200)
        val map = readFile(dir)
        assertEquals(1, map.size)
        assertEquals(setOf(FoldingKey(3, 1)), map.getValue("root/a.org").collapsed)
    }

    @Test
    fun `single-flight coalesces three rapid toggles into one snapshot write`() = runTest {
        val dir = File.createTempFile("folding", "dir").apply { delete(); mkdir() }
        val st = store(dir, scope = this, ioDispatcher = this.coroutineContext[CoroutineDispatcher] ?: Dispatchers.Main)
        st.loadOnce()
        st.scheduleWrite("root/a.org", FoldingState(collapsed = setOf(FoldingKey(1, 1))))
        st.scheduleWrite("root/a.org", FoldingState(collapsed = setOf(FoldingKey(1, 1), FoldingKey(2, 1))))
        st.scheduleWrite("root/a.org", FoldingState(collapsed = setOf(FoldingKey(9, 2))))
        advanceTimeBy(1100)
        val map = readFile(dir)
        assertEquals(1, map.size)
        assertEquals(setOf(FoldingKey(9, 2)), map.getValue("root/a.org").collapsed)
    }

    @Test
    fun `flushOnStop writes immediately and cancels the pending debounce`() = runTest {
        val dir = File.createTempFile("folding", "dir").apply { delete(); mkdir() }
        val st = store(dir, scope = this, ioDispatcher = this.coroutineContext[CoroutineDispatcher] ?: Dispatchers.Main)
        st.loadOnce()
        st.scheduleWrite("root/a.org", FoldingState(collapsed = setOf(FoldingKey(7, 1))))
        st.flushOnStop()
        advanceTimeBy(1100)
        assertEquals(setOf(FoldingKey(7, 1)), readFile(dir).getValue("root/a.org").collapsed)
    }

    @Test
    fun `FR-6 GC drops keys whose mirror path no longer exists`() = runTest {
        val dir = File.createTempFile("folding", "dir").apply { delete(); mkdir() }
        val st = store(dir, scope = this, live = setOf("root/a.org"), ioDispatcher = this.coroutineContext[CoroutineDispatcher] ?: Dispatchers.Main)
        st.loadOnce()
        st.scheduleWrite("root/a.org", FoldingState(collapsed = setOf(FoldingKey(1, 1))))
        st.scheduleWrite("root/deleted.org", FoldingState(collapsed = setOf(FoldingKey(2, 1))))
        advanceTimeBy(1100)
        val map = readFile(dir)
        assertEquals(listOf("root/a.org"), map.keys.toList())
    }

    @Test
    fun `FR-6 an all-dead snapshot deletes the file instead of writing it`() = runTest {
        val dir = File.createTempFile("folding", "dir").apply { delete(); mkdir() }
        val st = store(dir, scope = this, live = emptySet(), ioDispatcher = this.coroutineContext[CoroutineDispatcher] ?: Dispatchers.Main)
        val file = File(dir, FoldingStateStore.FILE_NAME)
        file.writeText(";; version: 1\n(\"root/a.org\" (0 1))\n")
        st.resetForTest()
        assertTrue(file.exists())
        st.loadOnce()
        st.scheduleWrite("root/a.org", FoldingState())
        advanceTimeBy(1100)
        assertFalse(file.exists())
    }

    @Test
    fun `FR-7 an unreadable store yields an empty map and never throws`() = runTest {
        val dir = File.createTempFile("folding", "dir").apply { delete(); mkdir() }
        val file = File(dir, FoldingStateStore.FILE_NAME)
        file.writeText("garbage ( nothing here )")
        val st = store(dir, scope = this, ioDispatcher = this.coroutineContext[CoroutineDispatcher] ?: Dispatchers.Main)
        assertTrue(st.loadOnce().isEmpty())
        // A subsequent scheduleWrite of a live path must not throw on a broken file.
        st.scheduleWrite("root/a.org", FoldingState(collapsed = setOf(FoldingKey(1, 1))))
        advanceTimeBy(1100)
    }

    @Test
    fun `debounce fires at exactly 1000 ms and not at 999`() = runTest {
        val dir = File.createTempFile("folding", "dir").apply { delete(); mkdir() }
        val st = store(dir, scope = this, ioDispatcher = this.coroutineContext[CoroutineDispatcher] ?: Dispatchers.Main)
        st.loadOnce()
        st.scheduleWrite("root/a.org", FoldingState(collapsed = setOf(FoldingKey(4, 1))))
        advanceTimeBy(999)
        assertFalse(File(dir, FoldingStateStore.FILE_NAME).exists())
        advanceTimeBy(1) // reach the 1000 ms boundary: the debounce fires
        advanceUntilIdle() // flush the write task the debounce queued
        assertEquals(setOf(FoldingKey(4, 1)), readFile(dir).getValue("root/a.org").collapsed)
    }

    @Test
    fun `flushAsync writes on the store scope without a caller coroutine`() = runTest {
        val dir = File.createTempFile("folding", "dir").apply { delete(); mkdir() }
        val st = store(dir, scope = this, ioDispatcher = this.coroutineContext[CoroutineDispatcher] ?: Dispatchers.Main)
        st.loadOnce()
        st.scheduleWrite("root/a.org", FoldingState(collapsed = setOf(FoldingKey(6, 1))))
        st.flushAsync() // fire-and-forget on the store scope (applicationScope in prod)
        advanceUntilIdle()
        assertEquals(setOf(FoldingKey(6, 1)), readFile(dir).getValue("root/a.org").collapsed)
    }
}
