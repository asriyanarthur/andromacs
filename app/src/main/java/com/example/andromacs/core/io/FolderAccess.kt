package com.example.andromacs.core.io

/**
 * Abstraction over the SAF operations the folder flow needs (S-002 FR-1,
 * FR-2, US-19). Keeps [com.example.andromacs.feature.files.FolderSetupViewModel]
 * free of Android framework types so it can be unit-tested with fakes.
 */
interface FolderAccess {

    /**
     * Stable SAF tree document id for [uri] (for example `primary:Org`), used
     * as `folder_root_id` / mirror root (T-012, T-016).
     *
     * Returns `null` when [uri] is not a tree uri or the provider rejects it.
     * This is a safe, non-fatal default: the folder is still usable by uri.
     */
    suspend fun treeDocumentId(uri: String): String?

    /**
     * Takes a persistable read/write permission for the tree [uri].
     *
     * @return `true` when the grant was persisted, `false` when the provider
     *   refused it.
     */
    suspend fun persistPermission(uri: String): Boolean

    /**
     * Checks whether [uri] can still be used: a persisted read grant exists
     * and the tree document can be queried (T-015).
     *
     * Unlike the old boolean check this reports *why* access failed so the UI
     * can distinguish a revoked permission from a deleted folder.
     */
    suspend fun checkAccess(uri: String): FolderAccessCheck
}
