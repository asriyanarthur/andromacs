package com.example.andromacs.core.emacs

import com.example.andromacs.core.io.ScanPath

/**
 * Path validation for engine requests (ADR-0006/0010, S-008 FR-5).
 *
 * Only a relative path inside the mirror root is accepted. This intentionally
 * rejects `~` segments in addition to ScanPath's `..`/absolute/empty/NUL rules:
 * engine paths are protocol data, not user file names.
 */
object MirrorPath {

    fun validate(path: String): String {
        if (path.isEmpty()) {
            throw invalid(path, "Path must not be empty")
        }
        val normalized = ScanPath.normalize(path)
            ?: throw invalid(path, "Unsafe path")
        if (normalized != path) {
            throw invalid(path, "Path must be normalized")
        }
        if (path.split('/').any { segment -> segment.startsWith("~") }) {
            throw invalid(path, "Home-relative paths are not allowed")
        }
        return normalized
    }

    fun isValid(path: String): Boolean = try {
        validate(path)
        true
    } catch (error: EmacsProtocolException) {
        false
    }

    private fun invalid(path: String, reason: String): EmacsProtocolException =
        EmacsProtocolException(
            EmacsErrorCode.PATH,
            "$reason: $path",
        )
}
