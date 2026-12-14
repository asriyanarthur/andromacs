package com.example.andromacs.feature.editor

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import com.example.andromacs.core.logging.AppLog

/**
 * The on-device A/B of the syntax highlighting (T-395, circle 1; dogfood of
 * T-393, 2026-12-14: «задержка чувствительная — кажется, дело в перерисовке
 * синтаксиса»).
 *
 * The emulator says the face spans are most of what a keystroke costs: a
 * styled line is drawn about 2.5 times slower than a plain one on every frame,
 * and the highlight pass adds a frame per keystroke. Whether that holds on the
 * device, and how much, only the device says (ADR-0014): with [enabled] at
 * `false` the field gets no face spans and the highlight pass does not run;
 * everything else stays as it is. The owner compares the two states typing in
 * the same file and sends the journal (`perf.editor.frames`, the event below).
 *
 * Not persisted: the process starts with highlighting on. Only the debug build
 * shows the switch (Diagnostics).
 */
object EditorHighlightSwitch {

    /** `false`: no face spans in the field, no highlight pass. */
    val enabled: MutableState<Boolean> = mutableStateOf(true)

    /** Sets the switch and journals the change; setting the current value is a no-op. */
    fun set(value: Boolean) {
        if (enabled.value == value) return
        enabled.value = value
        AppLog.event(EVENT, attributes = mapOf(ATTR_ENABLED to value.toString()))
    }

    /** Journal event of a change: `enabled=true|false`. */
    const val EVENT: String = "ui.debug.highlight"
    const val ATTR_ENABLED: String = "enabled"
}
