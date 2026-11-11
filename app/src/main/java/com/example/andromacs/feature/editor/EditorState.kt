package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.EditorWindow

/**
 * Narrowed view state of the editor (S-017 FR-3…FR-8, T-103).
 *
 * Kept apart from [EditorState] so the text field only rebuilds when the
 * buffer changes, while the banner/toolbar can react to the window. [window] is
 * `null` for the normal whole-file mode; [title] is the focused headline shown
 * in the banner. [focusLost] explains a stale/invalid session range (the editor
 * then shows the whole file).
 *
 * @property window half-open line range of the focused subtree, or `null`
 * @property title focused headline title for the banner
 * @property focusLost `true` when the session focus could not be applied
 */
data class EditorNarrowingState(
    val window: EditorWindow? = null,
    val title: String? = null,
    val focusLost: Boolean = false,
) {

    /** `true` while the editor shows only the focused subtree. */
    val isNarrowed: Boolean get() = window != null
}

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
