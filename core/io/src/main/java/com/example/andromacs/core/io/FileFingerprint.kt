package com.example.andromacs.core.io

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

/**
 * Content fingerprint of a file (docs/06-data-model.md).
 *
 * The SHA-256 hash is the single source of truth for "content changed";
 * [sizeBytes] is a cheap pre-filter; [lastModifiedEpochMillis] is an auxiliary
 * signal only — some SAF providers report imprecise mtimes, so it never decides
 * "content changed" on its own.
 */
data class FileFingerprint(
    val sha256Hex: String,
    val sizeBytes: Long,
    val lastModifiedEpochMillis: Long?,
) {

    /** True when both size and hash match, i.e. content is byte-identical. */
    fun sameContent(other: FileFingerprint): Boolean =
        this.sha256Hex == other.sha256Hex && this.sizeBytes == other.sizeBytes

    companion object {
        /** SHA-256 of zero bytes — the well-known hash of an empty file. */
        const val EMPTY_SHA256 =
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"

        fun of(bytes: ByteArray, lastModifiedEpochMillis: Long? = null): FileFingerprint {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return FileFingerprint(digest.toHex(), bytes.size.toLong(), lastModifiedEpochMillis)
        }

        /**
         * Convenience for tests and small files. Reads the file fully into
         * memory — production code must use the streaming variant (M2, S-003).
         */
        fun of(path: Path): FileFingerprint {
            val bytes = Files.readAllBytes(path)
            val mtime = try {
                Files.getLastModifiedTime(path).toMillis()
            } catch (e: IOException) {
                null
            }
            return of(bytes, mtime)
        }

        private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
    }
}
