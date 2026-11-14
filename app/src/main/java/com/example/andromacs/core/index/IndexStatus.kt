package com.example.andromacs.core.index

import com.example.andromacs.core.common.StatusStore
import kotlinx.coroutines.flow.StateFlow

/**
 * Progress/result of the background Org index (S-006, T-034).
 *
 * Informational like `MirrorStatus`: the file list and editor never wait for
 * indexing. T-036 renders this status.
 */
data class IndexStatus(
    val running: Boolean = false,
    val processed: Int = 0,
    val total: Int = 0,
    val indexed: Int = 0,
    val skipped: Int = 0,
    val removed: Int = 0,
    val errors: Int = 0,
    val errorMessage: String? = null,
    val finishedAtMillis: Long? = null,
)

/**
 * Process-wide index status (S-025 FR-1): the shared [StatusStore] with the
 * public API kept (`status`, `publish`, `clear`). Published only by
 * [IndexCoordinator].
 */
class IndexStatusStore : StatusStore<IndexStatus>(IndexStatus()) {

    val status: StateFlow<IndexStatus> get() = flow
}
