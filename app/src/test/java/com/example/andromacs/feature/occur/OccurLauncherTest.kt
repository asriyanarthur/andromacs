package com.example.andromacs.feature.occur

import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.feature.buffer.BufferListModel
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.buffer.BufferView
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * JVM tests of the occur launch API (S-041 FR-O1/O2/O5/O7/O8, AC-D2,
 * T-239): the scan publishes the snapshot into the registry slot (replace +
 * MRU touch), an invalid regex never touches the previous results, a new
 * run cancels the previous one, and the journal carries counts/flags only.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OccurLauncherTest {

    private val mainDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
        AppLog.reset()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        AppLog.reset()
    }

    private val lines = listOf(
        "* Task one",
        "body alpha",
        "* Task two",
        "body beta",
    )

    private fun source(
        view: BufferView = BufferView.OUTLINE,
        dirty: Boolean = false,
        startIndex: Int = 0,
        endIndex: Int = lines.size,
    ) = OccurSource("home.org", view, lines, startIndex, endIndex, dirty)

    /** Editor scan: the buffer token and the scan range travel with the snapshot (T-368). */
    @Test
    fun run_keepsTheBufferEditTokenAndTheScanRange() = runTest {
        val registry = BufferRegistry()
        val launcher = OccurLauncher(registry, UnconfinedTestDispatcher())

        launcher.run(
            scope = this,
            source = OccurSource(
                path = "home.org",
                view = BufferView.EDITOR,
                lines = lines,
                startIndex = 2,
                endIndex = 4,
                dirty = true,
                editCount = 7L,
            ),
            query = "body",
            revisionOf = { 5L },
            onInvalidRegex = { error("unexpected: $it") },
            onSuccess = {},
        )
        advanceUntilIdle()

        val snapshot = requireNotNull(registry.occur.value)
        // S-065 FR-5: the BUFFER-path stale token; a dirty scan has no revision.
        assertEquals(7L, snapshot.sourceEditCount)
        assertNull(snapshot.sourceRevision)
        // The scan range (a narrowing) is kept for the post-refusal rescan.
        assertEquals(2, snapshot.scanStart)
        assertEquals(4, snapshot.scanEndExclusive)
        assertEquals(listOf(3), snapshot.matches.map { it.line })
    }

    @Test
    fun run_wholeBufferOutlineScan_hasNoBufferToken() = runTest {
        val registry = BufferRegistry()
        val launcher = OccurLauncher(registry, UnconfinedTestDispatcher())

        launcher.run(
            scope = this,
            source = source(),
            query = "body",
            revisionOf = { 5L },
            onInvalidRegex = { error("unexpected: $it") },
            onSuccess = {},
        )
        advanceUntilIdle()

        val snapshot = requireNotNull(registry.occur.value)
        assertNull(snapshot.sourceEditCount)
        assertEquals(0, snapshot.scanStart)
        assertEquals(lines.size, snapshot.scanEndExclusive)
        assertFalse(snapshot.stale)
    }

    @Test
    fun run_publishesSnapshot_touchesMru_remembersQuery() = runTest {
        val registry = BufferRegistry()
        val launcher = OccurLauncher(registry, UnconfinedTestDispatcher())
        var navigated = 0

        launcher.run(
            scope = this,
            source = source(),
            query = "body",
            revisionOf = { 5L },
            onInvalidRegex = { error("unexpected: $it") },
            onSuccess = { navigated++ },
        )
        advanceUntilIdle()

        val snapshot = registry.occur.value
        requireNotNull(snapshot)
        assertEquals("home.org", snapshot.sourcePath)
        assertEquals(BufferView.OUTLINE, snapshot.sourceView)
        assertEquals("body", snapshot.query)
        assertEquals(listOf(1, 3), snapshot.matches.map { it.line })
        assertFalse(snapshot.truncated)
        assertEquals(5L, snapshot.sourceRevision)
        assertEquals("body", registry.lastOccurQuery)
        assertEquals(BufferListModel.OCCUR_PATH, registry.state.value.entries.first().path)
        assertEquals(1, navigated)
    }

    @Test
    fun run_journalsCountsAndPerf_neverTheQueryOrMatchText() = runTest {
        AppLog.install(EventLog())
        val registry = BufferRegistry()
        val launcher = OccurLauncher(registry, UnconfinedTestDispatcher())

        launcher.run(this, source(), "body", { 5L }, { error(it) }, {})
        advanceUntilIdle()

        val records = AppLog.log.recentRecords()
        val run = records.filterIsInstance<LogRecord.Event>().single { it.name == "ui.occur.run" }
        assertEquals(mapOf("matches" to "2", "truncated" to "false"), run.attributes)
        assertTrue(records.any { it is LogRecord.Timing && it.name == "perf.occur.scan" })
        // Privacy (FR-O7): neither the query nor the match texts appear.
        assertTrue(records.none { record ->
            record.toString().contains("body") || record.toString().contains("alpha")
        })
    }

    @Test
    fun invalidRegex_reportsInline_previousResultsStayIntact() = runTest {
        val registry = BufferRegistry()
        val launcher = OccurLauncher(registry, UnconfinedTestDispatcher())
        launcher.run(this, source(), "body", { 5L }, { error(it) }, {})
        advanceUntilIdle()
        val previous = registry.occur.value

        var inlineError: String? = null
        var navigated = 0
        launcher.run(
            scope = this,
            source = source(),
            query = "[unclosed",
            revisionOf = { 5L },
            onInvalidRegex = { inlineError = it },
            onSuccess = { navigated++ },
        )
        advanceUntilIdle()

        assertTrue(inlineError?.isNotEmpty() == true)
        assertSame(previous, registry.occur.value)
        assertEquals("body", registry.lastOccurQuery)
        assertEquals(0, navigated)
    }

    @Test
    fun newRun_cancelsThePreviousOne() = runTest {
        val registry = BufferRegistry()
        val launcher = OccurLauncher(registry, UnconfinedTestDispatcher())
        val gate = CompletableDeferred<Long?>()
        var firstNavigated = 0
        var secondNavigated = 0

        // The first scan finishes but its revision read is parked…
        launcher.run(this, source(), "alpha", { gate.await() }, { error(it) }, { firstNavigated++ })
        advanceUntilIdle()
        assertNull(registry.occur.value)

        // …a new query cancels it before the result is published (AC-D2).
        launcher.run(this, source(), "beta", { 9L }, { error(it) }, { secondNavigated++ })
        gate.complete(5L)
        advanceUntilIdle()

        assertEquals("beta", registry.occur.value?.query)
        assertEquals(0, firstNavigated)
        assertEquals(1, secondNavigated)
    }

    @Test
    fun dirtyEditorScan_storesNullRevision_withoutReadingTheMirror() = runTest {
        val registry = BufferRegistry()
        val launcher = OccurLauncher(registry, UnconfinedTestDispatcher())
        var revisionReads = 0

        launcher.run(
            scope = this,
            source = source(view = BufferView.EDITOR, dirty = true),
            query = "body",
            revisionOf = { revisionReads++; 7L },
            onInvalidRegex = { error(it) },
            onSuccess = {},
        )
        advanceUntilIdle()

        assertNull(registry.occur.value?.sourceRevision)
        assertEquals(0, revisionReads)
    }

    @Test
    fun blankQuery_doesNotRun() = runTest {
        val registry = BufferRegistry()
        val launcher = OccurLauncher(registry, UnconfinedTestDispatcher())
        var navigated = 0

        launcher.run(this, source(), "   ", { 5L }, { error(it) }, { navigated++ })
        advanceUntilIdle()

        assertNull(registry.occur.value)
        assertEquals(0, navigated)
    }

    @Test
    fun narrowedRange_limitsTheCorpus_keepsAbsoluteLineNumbers() = runTest {
        val registry = BufferRegistry()
        val launcher = OccurLauncher(registry, UnconfinedTestDispatcher())

        // Only lines 2..3 (the second subtree): «body alpha» at line 1 is
        // outside the narrowing and must not match (FR-O2).
        launcher.run(
            scope = this,
            source = source(startIndex = 2, endIndex = 4),
            query = "body",
            revisionOf = { 5L },
            onInvalidRegex = { error(it) },
            onSuccess = {},
        )
        advanceUntilIdle()

        assertEquals(listOf(3), registry.occur.value?.matches?.map { it.line })
    }

    @Test
    fun overLimit_truncatesWithFlag() = runTest {
        val registry = BufferRegistry()
        val launcher = OccurLauncher(registry, UnconfinedTestDispatcher())
        val many = List(1_001) { "match $it" }

        launcher.run(
            scope = this,
            source = OccurSource("home.org", BufferView.OUTLINE, many),
            query = "match",
            revisionOf = { 5L },
            onInvalidRegex = { error(it) },
            onSuccess = {},
        )
        advanceUntilIdle()

        val snapshot = registry.occur.value
        requireNotNull(snapshot)
        assertEquals(1_000, snapshot.matches.size)
        assertTrue(snapshot.truncated)
    }

    @Test
    fun newOccur_replacesTheSlot() = runTest {
        val registry = BufferRegistry()
        val launcher = OccurLauncher(registry, UnconfinedTestDispatcher())
        launcher.run(this, source(), "alpha", { 5L }, { error(it) }, {})
        advanceUntilIdle()
        val first = registry.occur.value

        launcher.run(this, source(), "beta", { 6L }, { error(it) }, {})
        advanceUntilIdle()

        val second = registry.occur.value
        requireNotNull(second)
        assertFalse(first === second)
        assertEquals("beta", second.query)
        assertEquals(1, registry.state.value.entries.count { it.path == BufferListModel.OCCUR_PATH })
    }
}