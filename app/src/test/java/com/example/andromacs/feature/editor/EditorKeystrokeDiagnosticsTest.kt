package com.example.andromacs.feature.editor

import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.core.logging.TimingOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T-393: the journal records of a typing session — an edited sync is a
 * `perf.editor.keystroke` followed by the frames since the previous one; a
 * sync that only observed a composition is a `perf.editor.compose`.
 */
class EditorKeystrokeDiagnosticsTest {

    private fun sample(
        edited: Boolean,
        durationNanos: Long,
        editNanos: Long = 0L,
        composing: Boolean = false,
        totals: InputTotals = InputTotals.NONE,
    ) = SyncSample(
        edited = edited,
        composing = composing,
        durationNanos = durationNanos,
        editNanos = editNanos,
        windowLines = 401,
        documentLines = 10_831,
        totals = totals,
    )

    /** A frame of [total] ms: 1 ms of it in every measured phase. */
    private fun EditorKeystrokeDiagnostics.onFrame(totalMillis: Long) =
        onFrame(totalMillis * 1_000_000L, 1_000_000L, 2_000_000L, 3_000_000L, 4_000_000L)

    @Test
    fun `an edited sync writes its record and the frames since the previous one`() {
        val log = EventLog(clock = { TIMESTAMP })
        val diagnostics = EditorKeystrokeDiagnostics(log)
        // UI thread: input 0.5; animation 1; layout 2; draw 3 ms. Render thread of
        // the same frame: sync 4, commands 5, swap 6 ms; the frame waited 7 ms.
        diagnostics.onFrame(10_500_000L, 500_000L, 1_000_000L, 2_000_000L, 3_000_000L, 4_000_000L, 5_000_000L, 6_000_000L, 7_000_000L)
        diagnostics.onFrame(25_000_000L, 0L, 5_000_000L, 9_000_000L, 6_000_000L)
        diagnostics.onFrame(4_999_999L, 0L, 0L, 0L, 0L)

        diagnostics.onSync(
            sample(
                edited = true,
                durationNanos = 8_200_000L,
                editNanos = 6_000_000L,
                composing = true,
                totals = InputTotals(keys = 120, commands = 60, stale = 3, rewrites = 2),
            ),
        )

        assertEquals(
            listOf(
                LogRecord.Timing(
                    name = EditorKeystrokeDiagnostics.PERF_KEYSTROKE,
                    durationMillis = 8,
                    outcome = TimingOutcome.SUCCESS,
                    timestampMillis = TIMESTAMP,
                    attributes = mapOf(
                        EditorKeystrokeDiagnostics.ATTR_LINES to "10831",
                        EditorKeystrokeDiagnostics.ATTR_WINDOW_LINES to "401",
                        EditorKeystrokeDiagnostics.ATTR_EDIT_MS to "6",
                        EditorKeystrokeDiagnostics.ATTR_COMPOSING to "true",
                        EditorKeystrokeDiagnostics.ATTR_KEYS to "120",
                        EditorKeystrokeDiagnostics.ATTR_COMMANDS to "60",
                        EditorKeystrokeDiagnostics.ATTR_STALE to "3",
                        EditorKeystrokeDiagnostics.ATTR_REWRITES to "2",
                    ),
                ),
                LogRecord.Event(
                    name = EditorKeystrokeDiagnostics.PERF_FRAMES,
                    kind = EventKind.USER_ACTION,
                    timestampMillis = TIMESTAMP,
                    attributes = mapOf(
                        EditorKeystrokeDiagnostics.ATTR_FRAMES to "3",
                        EditorKeystrokeDiagnostics.ATTR_FRAME_MS to "40",
                        EditorKeystrokeDiagnostics.ATTR_FRAME_MAX_MS to "25",
                        // input 0 + 0 + 0 = 0; animation 1 + 5 + 0 = 6;
                        // layout 2 + 9 + 0 = 11; draw 3 + 6 + 0 = 9;
                        // input 0.5 ms (rounded down); animation 6; layout 11; draw 9;
                        // render thread 4 + 5 + 6; the wait 7;
                        // the rest of 40.499999 ms: 40.499999 - 46.5 < 0, so nothing.
                        EditorKeystrokeDiagnostics.ATTR_INPUT_MS to "0",
                        EditorKeystrokeDiagnostics.ATTR_ANIM_MS to "6",
                        EditorKeystrokeDiagnostics.ATTR_LAYOUT_MS to "11",
                        EditorKeystrokeDiagnostics.ATTR_DRAW_MS to "9",
                        EditorKeystrokeDiagnostics.ATTR_SYNC_MS to "4",
                        EditorKeystrokeDiagnostics.ATTR_CMD_MS to "5",
                        EditorKeystrokeDiagnostics.ATTR_SWAP_MS to "6",
                        EditorKeystrokeDiagnostics.ATTR_WAIT_MS to "7",
                        EditorKeystrokeDiagnostics.ATTR_OTHER_MS to "0",
                    ),
                ),
            ),
            log.recentRecords(),
        )
        assertEquals(8L, log.stat(EditorKeystrokeDiagnostics.PERF_KEYSTROKE)?.averageMillis)
    }

    @Test
    fun `the frames are handed over by each keystroke record`() {
        val log = EventLog(clock = { TIMESTAMP })
        val diagnostics = EditorKeystrokeDiagnostics(log)

        diagnostics.onFrame(3)
        diagnostics.onFrame(16)
        diagnostics.onSync(sample(edited = true, durationNanos = 1_000_000L))
        diagnostics.onSync(sample(edited = true, durationNanos = 1_000_000L))

        val frames = log.recentRecords().filter { it.name == EditorKeystrokeDiagnostics.PERF_FRAMES }.map { it.attributes }
        assertEquals(
            listOf(
                mapOf(
                    EditorKeystrokeDiagnostics.ATTR_FRAMES to "2",
                    EditorKeystrokeDiagnostics.ATTR_FRAME_MS to "19",
                    EditorKeystrokeDiagnostics.ATTR_FRAME_MAX_MS to "16",
                    EditorKeystrokeDiagnostics.ATTR_INPUT_MS to "2",
                    EditorKeystrokeDiagnostics.ATTR_ANIM_MS to "4",
                    EditorKeystrokeDiagnostics.ATTR_LAYOUT_MS to "6",
                    EditorKeystrokeDiagnostics.ATTR_DRAW_MS to "8",
                    EditorKeystrokeDiagnostics.ATTR_SYNC_MS to "0",
                    EditorKeystrokeDiagnostics.ATTR_CMD_MS to "0",
                    EditorKeystrokeDiagnostics.ATTR_SWAP_MS to "0",
                    EditorKeystrokeDiagnostics.ATTR_WAIT_MS to "0",
                    EditorKeystrokeDiagnostics.ATTR_OTHER_MS to "0",
                ),
                mapOf(
                    EditorKeystrokeDiagnostics.ATTR_FRAMES to "0",
                    EditorKeystrokeDiagnostics.ATTR_FRAME_MS to "0",
                    EditorKeystrokeDiagnostics.ATTR_FRAME_MAX_MS to "0",
                    EditorKeystrokeDiagnostics.ATTR_INPUT_MS to "0",
                    EditorKeystrokeDiagnostics.ATTR_ANIM_MS to "0",
                    EditorKeystrokeDiagnostics.ATTR_LAYOUT_MS to "0",
                    EditorKeystrokeDiagnostics.ATTR_DRAW_MS to "0",
                    EditorKeystrokeDiagnostics.ATTR_SYNC_MS to "0",
                    EditorKeystrokeDiagnostics.ATTR_CMD_MS to "0",
                    EditorKeystrokeDiagnostics.ATTR_SWAP_MS to "0",
                    EditorKeystrokeDiagnostics.ATTR_WAIT_MS to "0",
                    EditorKeystrokeDiagnostics.ATTR_OTHER_MS to "0",
                ),
            ),
            frames,
        )
    }

    @Test
    fun `a sync that only observed a composition writes no keystroke and no frames`() {
        val log = EventLog(clock = { TIMESTAMP })
        val diagnostics = EditorKeystrokeDiagnostics(log)
        diagnostics.onFrame(9)

        diagnostics.onSync(sample(edited = false, durationNanos = 3_400_000L, composing = true))

        assertEquals(
            LogRecord.Timing(
                name = EditorKeystrokeDiagnostics.PERF_COMPOSE,
                durationMillis = 3,
                outcome = TimingOutcome.SUCCESS,
                timestampMillis = TIMESTAMP,
                attributes = mapOf(EditorKeystrokeDiagnostics.ATTR_LINES to "10831", EditorKeystrokeDiagnostics.ATTR_WINDOW_LINES to "401"),
            ),
            log.recentRecords().single(),
        )
        assertNull(log.stat(EditorKeystrokeDiagnostics.PERF_KEYSTROKE))
    }

    @Test
    fun `the names are the stable constants of the journal`() {
        assertEquals("perf.editor.keystroke", EditorKeystrokeDiagnostics.PERF_KEYSTROKE)
        assertEquals("perf.editor.compose", EditorKeystrokeDiagnostics.PERF_COMPOSE)
        assertEquals("perf.editor.frames", EditorKeystrokeDiagnostics.PERF_FRAMES)
    }

    private companion object {
        const val TIMESTAMP = 1_762_762_522_345L
    }
}

/** T-393: which syncs of the field are worth a journal record. */
class SyncSamplerTest {

    @Test
    fun `one edit sync in five, counted from the first`() {
        val sampler = SyncSampler()

        val sampled = List(11) { sampler.edited() }

        assertEquals(listOf(true, false, false, false, false, true, false, false, false, false, true), sampled)
    }

    @Test
    fun `compositions are counted apart from edits`() {
        val sampler = SyncSampler()
        repeat(3) { sampler.edited() }

        assertTrue(sampler.composed())
        repeat(4) { assertTrue(!sampler.composed()) }
        assertTrue(sampler.composed())

        // The edits continue their own count: the 4th and the 5th are not samples.
        assertTrue(!sampler.edited())
        assertTrue(!sampler.edited())
        assertTrue(sampler.edited())
    }

    @Test
    fun `the period of the sample is a parameter`() {
        val sampler = SyncSampler(every = 2)

        assertEquals(listOf(true, false, true, false), List(4) { sampler.edited() })
    }
}
