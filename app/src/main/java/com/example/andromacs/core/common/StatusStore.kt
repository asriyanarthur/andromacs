package com.example.andromacs.core.common

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One implementation of the process-wide status holder pattern (S-025 FR-1).
 *
 * A status is ephemeral UI information: it lives in memory for the lifetime of
 * the process and is rebuilt after a restart. [flow] always has a value; [clear]
 * restores [initialValue] (for nullable statuses that is `null`), [publish]
 * replaces the current one.
 *
 * Subclasses ([com.example.andromacs.core.mirror.MirrorStatusStore],
 * [com.example.andromacs.core.index.IndexStatusStore]) only add the domain
 * accessor names, so the public API of the existing stores is unchanged.
 *
 * Not Android-specific on purpose: the pattern belongs to the shared core
 * utilities (ADR-0009).
 */
open class StatusStore<T>(private val initialValue: T) {

    private val _flow = MutableStateFlow(initialValue)

    /** Latest published value; collectors get the current one immediately. */
    val flow: StateFlow<T> = _flow.asStateFlow()

    open fun publish(value: T) {
        _flow.value = value
    }

    fun clear() {
        _flow.value = initialValue
    }
}
