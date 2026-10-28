package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer

/** Why the editor could not load a file (T-028). */
enum class EditorErrorReason {
    /** No stable root id, so the mirror path cannot be resolved. */
    ROOT_ID_MISSING,

    /** File is not in the mirror yet (needs refresh/sync). */
    NOT_IN_MIRROR,

    /** Mirror/read/decode failed for another reason. */
    READ_ERROR,
}

/** UI state of the editor screen (S-005 FR-1, T-028). */
sealed interface EditorState {

    data object Loading : EditorState

    data class Loaded(val buffer: EditorBuffer) : EditorState

    data class Error(
        val reason: EditorErrorReason,
        val message: String? = null,
    ) : EditorState
}
