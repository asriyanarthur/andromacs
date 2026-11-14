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

    /** Whole KiBs for the warning text ("~N КиБ"); floors partial KiB. */
    fun sizeKilobytes(sizeBytes: Int): Long = sizeBytes.coerceAtLeast(0).toLong() / 1024L
}
