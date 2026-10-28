package com.example.andromacs.core.index

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Progress/result of the background Org index (S-006, T-034).
 *
 * Informational like `MirrorStatus`: the file list and editor never wait for
 * indexing. T-036 will render this status.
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

/** Process-wide index status shared by the worker and the UI. */
class IndexStatusStore {

    private val _status = MutableStateFlow(IndexStatus())

    val status: StateFlow<IndexStatus> = _status.asStateFlow()

    fun publish(status: IndexStatus) {
        _status.value = status
    }

    fun clear() {
        _status.value = IndexStatus()
    }
}
