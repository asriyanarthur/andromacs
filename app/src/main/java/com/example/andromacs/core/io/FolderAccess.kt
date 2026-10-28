package com.example.andromacs.core.io

/**
 * Abstraction over the SAF operations the folder setup flow needs (S-002 FR-1,
 * FR-2). Keeps [com.example.andromacs.feature.files.FolderSetupViewModel] free
 * of Android framework types so it can be unit-tested with fakes.
 */
interface FolderAccess {

    /**
     * Takes a persistable read/write permission for the tree [uri].
     *
     * @return `true` when the grant was persisted, `false` when the provider
     *   refused it.
     */
    suspend fun persistPermission(uri: String): Boolean

    /**
     * Checks that [uri] still points at an accessible tree: a persisted read
     * grant exists and the tree document can be queried.
     */
    suspend fun isAccessible(uri: String): Boolean
}
