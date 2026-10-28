package com.example.andromacs.feature.editor

import com.example.andromacs.core.io.save.SaveConflict
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveOutcome

/** Saves editor bytes through the pure [com.example.andromacs.core.io.save.SavePipeline]. */
fun interface EditorSaveRepository {
    suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome
}

/** UI state of the save action (S-005 FR-2…FR-5, T-029). */
sealed interface EditorSaveState {

    data object Idle : EditorSaveState

    data object Saving : EditorSaveState

    data class Saved(
        val revision: Long,
        val usedFallback: Boolean,
    ) : EditorSaveState

    /** T-030 will turn this into the «Моя / Внешняя / Копия» dialog. */
    data class Conflict(val conflict: SaveConflict) : EditorSaveState

    data class Error(
        val code: SaveErrorCode,
        val message: String? = null,
        val mirrorWritten: Boolean = false,
    ) : EditorSaveState
}
