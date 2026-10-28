package com.example.andromacs.core.io

import java.io.FileNotFoundException
import java.io.IOException

/**
 * Why a selected SAF folder is not accessible (S-002 US-19, T-015).
 *
 * Pure/JVM-safe: the Android layer classifies platform exceptions into these
 * values, and the UI maps them to an explanation.
 */
enum class FolderAccessProblem {
    /** The persisted read grant is gone or the provider throws SecurityException. */
    PERMISSION_DENIED,

    /** The tree/document no longer exists (deleted folder, removed volume, bad uri). */
    FOLDER_MISSING,

    /** The provider answered with an error (query failure, missing cursor, …). */
    PROVIDER_ERROR,
}

/** Result of an access check of a selected folder. */
sealed interface FolderAccessCheck {

    data object Accessible : FolderAccessCheck

    data class Inaccessible(val problem: FolderAccessProblem) : FolderAccessCheck
}

/**
 * Classifies access failures without Android types (T-015, S-002 AC-3).
 *
 * Android wraps provider failures in [SecurityException],
 * [FileNotFoundException] (via IOException), [IllegalArgumentException] and
 * generic [IOException]s; `null`/unknown exceptions are **not** access errors
 * and keep the generic scan-error path.
 */
object FolderAccessErrors {

    /** Returns `null` when [error] is not an access-related failure. */
    fun classify(error: Throwable?): FolderAccessProblem? = when (error) {
        null -> null
        is SecurityException -> FolderAccessProblem.PERMISSION_DENIED
        is FileNotFoundException -> FolderAccessProblem.FOLDER_MISSING
        is IllegalArgumentException -> FolderAccessProblem.FOLDER_MISSING
        is IOException -> FolderAccessProblem.PROVIDER_ERROR
        else -> null
    }

    fun inaccessible(error: Throwable?): FolderAccessCheck.Inaccessible? =
        classify(error)?.let { problem -> FolderAccessCheck.Inaccessible(problem) }
}
