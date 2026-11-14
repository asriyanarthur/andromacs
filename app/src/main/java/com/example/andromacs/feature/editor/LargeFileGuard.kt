package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.LargeFileEditPolicy

/**
 * UI-side decision for the large-file warning (T-154, guard before S-029).
 *
 * Kept as a pure function so the rule is unit-testable on the JVM without
 * Compose: the screen only renders what this returns.
 */
internal object LargeFileGuard {

    /**
     * `true` when the warning dialog must be shown before the editor content.
     *
     * [sizeBytes] comes from the loaded buffer (`EditorBuffer.serializedSize`);
     * `null` means "not loaded yet" and never warns. A given confirmation
     * ([confirmed]) disables the warning for the rest of the screen's lifetime
     * (it is saved with `rememberSaveable`, so it also survives rotation).
     */
    fun shouldShow(sizeBytes: Int?, confirmed: Boolean): Boolean =
        !confirmed && sizeBytes != null && LargeFileEditPolicy.shouldConfirm(sizeBytes.toLong())

    /**
     * `true` when the `ui.editor.large_file_warning` journal event must be
     * written (T-160).
     *
     * The screen recomposes and the ViewModel load state can pass through
     * `Loading` again (reload, rotation), which restarted the logging
     * `LaunchedEffect` and produced a second identical event ~1.3 s after the
     * first (found by the tester, T-154). [alreadyLogged] is a per-file
     * `rememberSaveable` flag set before the event is written, so one showing
     * of the dialog logs exactly once — while opening the file again (fresh
     * screen state) still logs a new warning.
     */
    fun shouldLogWarning(showWarning: Boolean, alreadyLogged: Boolean): Boolean =
        showWarning && !alreadyLogged

    /** Whole KiBs for the warning text ("~N КиБ"); floors partial KiB. */
    fun sizeKilobytes(sizeBytes: Int): Long = sizeBytes.coerceAtLeast(0).toLong() / 1024L
}
