package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.LargeFileEditPolicy

/**
 * UI-side decision for the long-line warning (T-154, switched by T-164).
 *
 * Kept as a pure function so the rule is unit-testable on the JVM without
 * Compose: the screen only renders what this returns.
 *
 * Since the windowed editor (S-029, ADR-0020 §9) the dialog no longer guards
 * the file size — the field holds only a line window, so a 400 KiB file is
 * safe. The remaining hazard is a **single pathological line**: it is handed
 * to the field (and to autofill/semantics) whole, regardless of the window.
 */
internal object LargeFileGuard {

    /**
     * `true` when the warning dialog must be shown before the editor content.
     *
     * [maxLineBytes] comes from the loaded buffer
     * (`EditorBuffer.maxLineBytes`); `null` means "not loaded yet" and never
     * warns. A given confirmation ([confirmed]) disables the warning for the
     * rest of the screen's lifetime (it is saved with `rememberSaveable`, so it
     * also survives rotation).
     */
    fun shouldShow(maxLineBytes: Int?, confirmed: Boolean): Boolean =
        !confirmed && maxLineBytes != null &&
            LargeFileEditPolicy.shouldConfirmLongLine(maxLineBytes.toLong())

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

    /** Whole KiBs of the longest line for the warning text ("~N КиБ"). */
    fun sizeKilobytes(bytes: Int): Long = bytes.coerceAtLeast(0).toLong() / 1024L
}
