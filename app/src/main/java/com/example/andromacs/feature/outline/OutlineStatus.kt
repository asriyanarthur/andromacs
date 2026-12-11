package com.example.andromacs.feature.outline

import kotlin.math.roundToInt

/** Android-free position projection for the outline mode line (P-010, T-380). */
internal object OutlineStatus {

    /**
     * Emacs-style `%p` by the point row among the currently accessible [rowCount]
     * entries. `null` means that no meaningful position exists (empty/loading/error).
     */
    fun percent(rowIndex: Int?, rowCount: Int): Int? {
        if (rowIndex == null || rowCount <= 0) return null
        if (rowCount == 1) return 100
        val clamped = rowIndex.coerceIn(0, rowCount - 1)
        return (clamped * 100.0 / (rowCount - 1)).roundToInt().coerceIn(0, 100)
    }
}
