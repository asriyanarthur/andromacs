package com.example.andromacs.feature.outline

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.app.mirrorLiveKeys
import com.example.andromacs.core.parser.FoldingKey
import com.example.andromacs.core.parser.FoldingState
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented (TC-4, S-046 AC-1/AC-3/AC-4/AC-6; T-264): the folding store on a
 * REAL device with the production [Dispatchers.IO] and a real app-private file
 * — the JVM suite injects a test dispatcher, so this is the only place the
 * actual IO path (write → atomic rename → read-back in a NEW store, i.e. a new
 * process) and the real GC key space are exercised. The end-to-end kill+reopen
 * with the UI is the Maestro flow `.maestro/fold_persist.yaml`.
 */
@RunWith(AndroidJUnit4::class)
class FoldingPersistenceInstrumentedTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private fun tempDir(): File =
        File(context.filesDir, "fold-it-${System.nanoTime()}").apply { mkdirs() }

    private fun store(dir: File, live: Set<String>) =
        FoldingStateStore(File(dir, FoldingStateStore.FILE_NAME), { live }, scope)

    @Test
    fun roundTrip_realIo_snapshotSurvivesANewStore() = runBlocking {
        val dir = tempDir()
        try {
            val writer = store(dir, setOf("notes.org"))
            writer.loadOnce()
            writer.scheduleWrite("notes.org", FoldingState(setOf(FoldingKey(3, 1))))
            writer.flushOnStop() // real IO write + atomic rename

            // A brand-new store (new-process analogue) reads the same file back.
            val reopened = store(dir, setOf("notes.org"))
            val map = reopened.loadOnce()
            assertEquals(setOf(FoldingKey(3, 1)), map.getValue("notes.org").collapsed)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun gc_realMirrorLayout_rootRelativeKeysSurvive() = runBlocking {
        val dir = tempDir()
        try {
            // Production mirror layout: mirror/<hashedRootDir>/<key>.
            val mirror = File(dir, "mirror").apply { mkdirs() }
            val rootDir = File(mirror, "home-9f3c21a8b4d20e7f").apply { mkdirs() }
            File(rootDir, "notes.org").writeText("* head")
            val live = mirrorLiveKeys(mirror) // strips the hashed root segment
            assertEquals(setOf("notes.org"), live)

            val st = store(dir, live)
            st.loadOnce()
            st.scheduleWrite("notes.org", FoldingState(setOf(FoldingKey(1, 1))))
            st.scheduleWrite("deleted.org", FoldingState(setOf(FoldingKey(2, 1))))
            st.flushOnStop()

            val map = store(dir, live).loadOnce()
            assertEquals(listOf("notes.org"), map.keys.toList())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun emptyEntry_realIo_persistsExpandedState_AC3() = runBlocking {
        val dir = tempDir()
        try {
            val st = store(dir, setOf("notes.org"))
            st.loadOnce()
            st.scheduleWrite("notes.org", FoldingState(setOf(FoldingKey(1, 1))))
            st.flushOnStop()
            assertTrue(File(dir, FoldingStateStore.FILE_NAME).exists())

            // User expanded everything: an EMPTY list for a LIVE key is AC-3
            // ("touched, everything expanded") — it is WRITTEN, not deleted.
            st.scheduleWrite("notes.org", FoldingState())
            st.flushOnStop()
            assertTrue(File(dir, FoldingStateStore.FILE_NAME).exists())
            val map = store(dir, setOf("notes.org")).loadOnce()
            assertTrue(map.getValue("notes.org").collapsed.isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun allDead_realIo_gcDeletesTheFile_FR6() = runBlocking {
        val dir = tempDir()
        try {
            // No live mirror files: GC drops the only key → empty map → delete.
            val st = store(dir, emptySet())
            st.loadOnce()
            st.scheduleWrite("notes.org", FoldingState(setOf(FoldingKey(1, 1))))
            st.flushOnStop()
            assertFalse(File(dir, FoldingStateStore.FILE_NAME).exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun corruptFile_realIo_emptyMapThenValidWrite() = runBlocking {
        val dir = tempDir()
        try {
            File(dir, FoldingStateStore.FILE_NAME).writeText("garbage ( nothing )")
            val st = store(dir, setOf("notes.org"))
            assertTrue(st.loadOnce().isEmpty()) // FR-7: no throw

            st.scheduleWrite("notes.org", FoldingState(setOf(FoldingKey(5, 2))))
            st.flushOnStop()
            val map = store(dir, setOf("notes.org")).loadOnce()
            assertEquals(setOf(FoldingKey(5, 2)), map.getValue("notes.org").collapsed)
        } finally {
            dir.deleteRecursively()
        }
    }
}
