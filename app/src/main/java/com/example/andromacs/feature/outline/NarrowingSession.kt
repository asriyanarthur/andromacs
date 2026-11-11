package com.example.andromacs.feature.outline

import com.example.andromacs.core.parser.OutlineFilter
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.core.parser.OutlineNarrowing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Session (in-memory) narrowing state of one file (S-017 FR-1, T-101).
 *
 * [focusRange] is the already resolved line range of the focused subtree —
 * inclusive [IntRange] equivalent to the exclusive `[startLine, endLine)`
 * range of [com.example.andromacs.core.parser.Headline] — so the editor
 * (T-103) can open the same subtree without parsing the document again.
 *
 * The filter and the focus stay independent: "show the whole file" clears
 * both, while clearing the focus (widen) keeps the filter (S-017 FR-7).
 *
 * @property filter sparse-tree criteria (outline only, S-012)
 * @property focus stable anchor of the focused headline, or `null`
 * @property focusRange resolved lines of the focused subtree, or `null`
 */
data class FileNarrowing(
    val filter: OutlineFilter = OutlineFilter(),
    val focus: OutlineFocus? = null,
    val focusRange: IntRange? = null,
) {

    /** `true` when focus or filter changes what the outline shows. */
    val isActive: Boolean
        get() = filter.isActive || focus != null

    /** Projection used by the outline (it never needs the resolved range). */
    fun asOutlineNarrowing(): OutlineNarrowing =
        OutlineNarrowing(filter = filter, focus = focus)
}

/**
 * Process-wide per-path narrowing state (S-017 FR-1, T-101).
 *
 * Lives in [com.example.andromacs.app.AppContainer] next to
 * `MirrorStatusStore`/`IndexStatusStore`: the same file reopened from another
 * screen (or after the ViewModel is recreated) finds its narrowed subtree
 * again. It is **in memory only** — not persisted between app launches
 * (OQ-017); a new foreground session starts unnarrowed.
 *
 * Plain class without Android dependencies, so it is covered by JVM tests
 * (TC-4). All mutations go through [MutableStateFlow.update], so observers of
 * [states] always see a coherent map.
 */
class NarrowingSession {

    private val _states = MutableStateFlow<Map<String, FileNarrowing>>(emptyMap())

    /** Current state of every file that has been narrowed in this process. */
    val states: StateFlow<Map<String, FileNarrowing>> = _states.asStateFlow()

    /** Current state of [relativePath] (empty when the file was never narrowed). */
    fun current(relativePath: String): FileNarrowing =
        _states.value[relativePath] ?: FileNarrowing()

    /** Replaces the sparse-tree filter of [relativePath]; the focus is kept. */
    fun setFilter(relativePath: String, filter: OutlineFilter) {
        update(relativePath) { state -> state.copy(filter = filter) }
    }

    /**
     * Sets (or replaces) the focus anchor and its resolved line range. A `null`
     * [focus] behaves like [clearFocus].
     */
    fun setFocus(relativePath: String, focus: OutlineFocus?, focusRange: IntRange?) {
        if (focus == null) {
            clearFocus(relativePath)
        } else {
            update(relativePath) { state ->
                state.copy(focus = focus, focusRange = focusRange)
            }
        }
    }

    /** Drops only the focus (widen); the filter stays active (S-017 FR-7). */
    fun clearFocus(relativePath: String) {
        update(relativePath) { state ->
            if (state.focus == null && state.focusRange == null) {
                state
            } else {
                state.copy(focus = null, focusRange = null)
            }
        }
    }

    /** Drops both the filter and the focus — "show the whole file". */
    fun clear(relativePath: String) {
        _states.update { states -> states - relativePath }
    }

    private fun update(relativePath: String, transform: (FileNarrowing) -> FileNarrowing) {
        _states.update { states ->
            val current = states[relativePath] ?: FileNarrowing()
            states + (relativePath to transform(current))
        }
    }
}
