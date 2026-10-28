package com.example.andromacs.core.io

enum class ChangeType {
    ADDED,
    MODIFIED,
    UNCHANGED,
    DELETED,
}

/**
 * Result of comparing two snapshots for one file path.
 *
 * [previous] is null when the file did not exist before;
 * [current] is null when the file no longer exists.
 */
data class FileChange(
    val type: ChangeType,
    val relativePath: String,
    val previous: FileFingerprint?,
    val current: FileFingerprint?,
)
