package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.EditorWindow
import com.example.andromacs.core.editor.FakeCursor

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
 * @property endOffset T-373 (S-017 FR-4 amend): accessible end of the narrowing
 *   (Emacs EGV) as an ABSOLUTE LF offset of the `editableText()` space (the
 *   same coordinates as point/selection/[EditorBuffer.RangeEdit], ADR-0025 —
 *   not UTF-8 bytes). `null` — the canonical line-based end
 *   `lineStartOffset(window.endExclusive)`; every pre-T-373 path behaves
 *   byte-for-byte as before. Non-null — the accessible region ends INSIDE the
 *   last line of [window] (an insert without a trailing `\n` at point-max
 *   merged with the next file line; the hidden tail stays in the buffer and
 *   becomes visible on widen). Invariant:
 *   `lineStartOffset(endExclusive−1) < endOffset < lineStartOffset(endExclusive)`
 *   and `endOffset < documentLength`. The line [window] always rounds UP to
 *   cover the whole merged line; the field clips its slice at [endOffset].
 */
data class EditorNarrowingState(
    val window: EditorWindow? = null,
    val title: String? = null,
    val focusLost: Boolean = false,
    val endOffset: Int? = null,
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

/**
 * Multiple-cursors UI state (S-064 FR-5/FR-6, T-364): fake cursors in absolute
 * LF offsets (master lives in the VM point/mark), the authoritative master
 * point for the screen's synchronous selection updates (спайк T-361 находка 3)
 * and a one-shot package hint (errors are values, FR-1). [active] — more than
 * one cursor; [count] includes the master (modeline `mc:N`, m-5 review).
 */
data class McUiState(
    /** Режим включён (fake-курсоры могли слиться в master — FR-2 коллизии). */
    val modeActive: Boolean = false,
    val cursors: List<FakeCursor> = emptyList(),
    val masterPoint: Int = 0,
    val hint: String? = null,
    val hintToken: Int = 0,
) {
    val active: Boolean get() = modeActive

    /** Total cursor count including master. */
    val count: Int get() = cursors.size + 1
}
