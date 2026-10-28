package com.example.andromacs.feature.editor

import com.example.andromacs.core.io.save.ConflictOutcome
import com.example.andromacs.core.io.save.ConflictResolution
import com.example.andromacs.core.io.save.SaveConflict
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveOutcome

/** Saves editor bytes through the pure [com.example.andromacs.core.io.save.SavePipeline]. */
interface EditorSaveRepository {
    suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome

    /** T-030 conflict resolution. */
    suspend fun resolve(
        conflict: SaveConflict,
        resolution: ConflictResolution,
        bytes: ByteArray,
    ): ConflictOutcome {
        error("resolve is not implemented")
    }

    /** Saves a conflict copy for FILE_MISSING recovery. */
    suspend fun saveCopy(relativePath: String, bytes: ByteArray): ConflictOutcome {
        error("saveCopy is not implemented")
    }
}

/** UI state of the save action (S-005 FR-2…FR-5, T-029). */
sealed interface EditorSaveState {

    data object Idle : EditorSaveState

    data object Saving : EditorSaveState

    data class Saved(
        val revision: Long,
        val usedFallback: Boolean,
    ) : EditorSaveState

    /** KEEP_THEIRS completed: buffer now contains external bytes (clean). */
    data object TheirsLoaded : EditorSaveState

    /** SAVE_COPY completed: my bytes are in a sibling copy; original untouched. */
    data class CopySaved(val fileName: String) : EditorSaveState

    /** Save was stopped because the external file changed (T-030 dialog). */
    data class Conflict(val conflict: SaveConflict) : EditorSaveState

    data class Error(
        val code: SaveErrorCode,
        val message: String? = null,
        val mirrorWritten: Boolean = false,
    ) : EditorSaveState
}
