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
 *   edit ended a composition); since the dogfood of 2026-12-14 (circle 3) also
 *   where the typed characters went — `keys`, `cmds`, `stale`, `rewr`
 *   ([InputTotals]);
 * - `perf.editor.frames` — written right after it: the frames rendered since
 *   the previous one — `frames`, `frame_ms` (their sum) and `frame_max_ms`,
 *   and what the frames spent their time on (circle 3): `input_ms`,
 *   `anim_ms` (animation callbacks: recomposition among them), `layout_ms`,
 *   `draw_ms` (all four on the UI thread), then what the rest of `frame_ms`
 *   is (T-395): `sync_ms` and `cmd_ms` (the render thread taking the frame's
 *   commands), `swap_ms` (the buffers swapped), `wait_ms` (the frame waiting
 *   for the CPU) and `other_ms` — what `FrameMetrics` does not attribute. The
 *   first one counts from the opening of the editor;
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
        val totals = sample.totals
        log.recordTiming(
            PERF_KEYSTROKE,
            millis(sample.durationNanos),
            size + mapOf(
                ATTR_EDIT_MS to millis(sample.editNanos).toString(),
                ATTR_COMPOSING to sample.composing.toString(),
                ATTR_KEYS to totals.keys.toString(),
                ATTR_COMMANDS to totals.commands.toString(),
                ATTR_STALE to totals.stale.toString(),
                ATTR_REWRITES to totals.rewrites.toString(),
            ),
        )
        val rendered = frames.drain()
        fun phase(nanos: Long) = millis(nanos).toString()
        val attributed = rendered.run {
            listOf(
                inputNanos, animationNanos, layoutNanos, drawNanos,
                syncNanos, commandNanos, swapNanos, waitNanos,
            ).sum()
        }
        log.event(
            PERF_FRAMES,
            attributes = mapOf(
                ATTR_FRAMES to rendered.count.toString(),
                ATTR_FRAME_MS to millis(rendered.totalNanos).toString(),
                ATTR_FRAME_MAX_MS to millis(rendered.maxNanos).toString(),
                ATTR_INPUT_MS to phase(rendered.inputNanos),
                ATTR_ANIM_MS to phase(rendered.animationNanos),
                ATTR_LAYOUT_MS to phase(rendered.layoutNanos),
                ATTR_DRAW_MS to phase(rendered.drawNanos),
                ATTR_SYNC_MS to phase(rendered.syncNanos),
                ATTR_CMD_MS to phase(rendered.commandNanos),
                ATTR_SWAP_MS to phase(rendered.swapNanos),
                ATTR_WAIT_MS to phase(rendered.waitNanos),
                ATTR_OTHER_MS to phase(maxOf(0L, rendered.totalNanos - attributed)),
            ),
        )
    }

    /**
     * One rendered frame of the editor's window: its total duration and what
     * `FrameMetrics` attributes to its phases — input, animation callbacks,
     * layout and draw on the UI thread; sync, command issue and the buffer
     * swap on the render thread; the wait of the frame for the CPU — in
     * nanoseconds.
     */
    fun onFrame(
        totalNanos: Long,
        inputNanos: Long,
        animationNanos: Long,
        layoutNanos: Long,
        drawNanos: Long,
        syncNanos: Long = 0L,
        commandNanos: Long = 0L,
        swapNanos: Long = 0L,
        waitNanos: Long = 0L,
    ) = frames.add(
        totalNanos, inputNanos, animationNanos, layoutNanos, drawNanos,
        syncNanos, commandNanos, swapNanos, waitNanos,
    )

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
        const val ATTR_INPUT_MS: String = "input_ms"
        const val ATTR_ANIM_MS: String = "anim_ms"
        const val ATTR_LAYOUT_MS: String = "layout_ms"
        const val ATTR_DRAW_MS: String = "draw_ms"
        const val ATTR_SYNC_MS: String = "sync_ms"
        const val ATTR_CMD_MS: String = "cmd_ms"
        const val ATTR_SWAP_MS: String = "swap_ms"
        const val ATTR_WAIT_MS: String = "wait_ms"
        const val ATTR_OTHER_MS: String = "other_ms"
        const val ATTR_KEYS: String = "keys"
        const val ATTR_COMMANDS: String = "cmds"
        const val ATTR_STALE: String = "stale"
        const val ATTR_REWRITES: String = "rewr"

        private const val NANOS_PER_MILLI = 1_000_000L
    }
}

/**
 * Frames rendered since the previous [drain] (T-393). The window's frame
 * listener feeds it on the main thread; the journal takes the sum when the
 * next sampled edit is written.
 */
internal class FrameMeter {

    data class Stats(
        val count: Int,
        val totalNanos: Long,
        val maxNanos: Long,
        val inputNanos: Long = 0L,
        val animationNanos: Long = 0L,
        val layoutNanos: Long = 0L,
        val drawNanos: Long = 0L,
        val syncNanos: Long = 0L,
        val commandNanos: Long = 0L,
        val swapNanos: Long = 0L,
        val waitNanos: Long = 0L,
    )

    private var count = 0
    private var totalNanos = 0L
    private var maxNanos = 0L
    private var inputNanos = 0L
    private var animationNanos = 0L
    private var layoutNanos = 0L
    private var drawNanos = 0L
    private var syncNanos = 0L
    private var commandNanos = 0L
    private var swapNanos = 0L
    private var waitNanos = 0L

    @Suppress("LongParameterList")
    fun add(
        totalNanos: Long,
        inputNanos: Long,
        animationNanos: Long,
        layoutNanos: Long,
        drawNanos: Long,
        syncNanos: Long,
        commandNanos: Long,
        swapNanos: Long,
        waitNanos: Long,
    ) {
        count++
        this.totalNanos += totalNanos
        if (totalNanos > maxNanos) maxNanos = totalNanos
        this.inputNanos += inputNanos
        this.animationNanos += animationNanos
        this.layoutNanos += layoutNanos
        this.drawNanos += drawNanos
        this.syncNanos += syncNanos
        this.commandNanos += commandNanos
        this.swapNanos += swapNanos
        this.waitNanos += waitNanos
    }

    /** Everything counted so far; the meter starts over. */
    fun drain(): Stats {
        val stats = Stats(
            count, totalNanos, maxNanos,
            inputNanos, animationNanos, layoutNanos, drawNanos,
            syncNanos, commandNanos, swapNanos, waitNanos,
        )
        count = 0
        totalNanos = 0L
        maxNanos = 0L
        inputNanos = 0L
        animationNanos = 0L
        layoutNanos = 0L
        drawNanos = 0L
        syncNanos = 0L
        commandNanos = 0L
        swapNanos = 0L
        waitNanos = 0L
        return stats
    }
}
