package com.example.andromacs.feature.editor

import com.example.andromacs.core.logging.EventLog

/**
 * Journal records of a typing session in the editor (T-393, S-013 FR-3/FR-8).
 *
 * The owner's log had no per-keystroke number: typing wrote nothing to the
 * journal, and `perf.editor.highlight` is one record in twenty. These records
 * answer, on the device a complaint comes from, whether the time of a typed
 * character goes into the buffer or into the frames around it:
 *
 * - `perf.editor.keystroke` — a sampled [SyncSample] that applied an edit:
 *   `duration` (the whole sync), `edit_ms` (inside the owner, applying the
 *   edit), `lines` (the buffer), `window_lines` (the field), `composing` (the
 *   edit ended a composition);
 * - `perf.editor.frames` — written right after it: the frames rendered since
 *   the previous one — `frames`, `frame_ms` (their sum) and `frame_max_ms`.
 *   The first one counts from the opening of the editor;
 * - `perf.editor.compose` — a sampled sync that only observed a composition:
 *   `duration`, `lines`, `window_lines`.
 *
 * Only numbers reach the journal (privacy, S-013 §9). Main thread only.
 */
internal class EditorKeystrokeDiagnostics(
    private val log: EventLog,
    private val frames: FrameMeter = FrameMeter(),
) {

    /** A sampled sync of the field: the record of its kind, and the frames for an edit. */
    fun onSync(sample: SyncSample) {
        val size = mapOf(
            ATTR_LINES to sample.documentLines.toString(),
            ATTR_WINDOW_LINES to sample.windowLines.toString(),
        )
        if (!sample.edited) {
            log.recordTiming(PERF_COMPOSE, millis(sample.durationNanos), size)
            return
        }
        log.recordTiming(
            PERF_KEYSTROKE,
            millis(sample.durationNanos),
            size + mapOf(
                ATTR_EDIT_MS to millis(sample.editNanos).toString(),
                ATTR_COMPOSING to sample.composing.toString(),
            ),
        )
        val rendered = frames.drain()
        log.event(
            PERF_FRAMES,
            attributes = mapOf(
                ATTR_FRAMES to rendered.count.toString(),
                ATTR_FRAME_MS to millis(rendered.totalNanos).toString(),
                ATTR_FRAME_MAX_MS to millis(rendered.maxNanos).toString(),
            ),
        )
    }

    /** One rendered frame of the editor's window, its total duration in nanoseconds. */
    fun onFrame(totalDurationNanos: Long) = frames.add(totalDurationNanos)

    private fun millis(nanos: Long): Long = nanos / NANOS_PER_MILLI

    companion object {
        const val PERF_KEYSTROKE: String = "perf.editor.keystroke"
        const val PERF_COMPOSE: String = "perf.editor.compose"
        const val PERF_FRAMES: String = "perf.editor.frames"

        const val ATTR_LINES: String = "lines"
        const val ATTR_WINDOW_LINES: String = "window_lines"
        const val ATTR_EDIT_MS: String = "edit_ms"
        const val ATTR_COMPOSING: String = "composing"
        const val ATTR_FRAMES: String = "frames"
        const val ATTR_FRAME_MS: String = "frame_ms"
        const val ATTR_FRAME_MAX_MS: String = "frame_max_ms"

        private const val NANOS_PER_MILLI = 1_000_000L
    }
}

/**
 * Frames rendered since the previous [drain] (T-393). The window's frame
 * listener feeds it on the main thread; the journal takes the sum when the
 * next sampled edit is written.
 */
internal class FrameMeter {

    data class Stats(val count: Int, val totalNanos: Long, val maxNanos: Long)

    private var count = 0
    private var totalNanos = 0L
    private var maxNanos = 0L

    fun add(totalDurationNanos: Long) {
        count++
        this.totalNanos += totalDurationNanos
        if (totalDurationNanos > maxNanos) maxNanos = totalDurationNanos
    }

    /** Everything counted so far; the meter starts over. */
    fun drain(): Stats {
        val stats = Stats(count, totalNanos, maxNanos)
        count = 0
        totalNanos = 0L
        maxNanos = 0L
        return stats
    }
}
