package com.example.andromacs.feature.outline

import com.example.andromacs.core.parser.OrgDocument

/** Why the outline could not be loaded (T-025). */
enum class OutlineErrorReason {
    /** The selected folder has no stable root id, so the mirror cannot be located. */
    ROOT_ID_MISSING,

    /** The file is not in the private mirror yet (needs a sync/refresh). */
    NOT_IN_MIRROR,

    /** The mirror/read/parse failed for another reason. */
    READ_ERROR,

    /**
     * Разбор невозможен: не загрузилась нативная библиотека Rust-ядра
     * (ADR-0017, NFR-14). `.org`-файлы целы — это отказ функции, а не данных.
     */
    PARSER_UNAVAILABLE,
}

/**
 * UI state of the outline screen (S-004 FR-7, T-025).
 */
sealed interface OutlineState {

    data object Loading : OutlineState

    /**
     * @property document parsed tree
     * @property rawText the raw file text the rows draw their slices from
     *   (S-033 FR-D1); the model and the text come from the same bytes
     */
    data class Loaded(
        val document: OrgDocument,
        val rawText: String,
    ) : OutlineState

    /**
     * @property message technical detail for diagnostics; the UI shows a
     *   reason-specific explanation first (never a raw exception as the title)
     */
    data class Error(
        val reason: OutlineErrorReason,
        val message: String? = null,
    ) : OutlineState
}
