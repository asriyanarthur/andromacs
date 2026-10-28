package com.example.andromacs.core.io

import java.io.IOException
import java.io.InputStream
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

        /**
         * In-memory variant for small payloads and tests. It necessarily loads
         * the whole array; use [ofStream] or [of] for files.
         */
        fun of(bytes: ByteArray, lastModifiedEpochMillis: Long? = null): FileFingerprint {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return FileFingerprint(
                sha256Hex = digest.toHexString(),
                sizeBytes = bytes.size.toLong(),
                lastModifiedEpochMillis = lastModifiedEpochMillis,
            )
        }

        /**
         * Streams a file through SHA-256 with an 8 KiB buffer (S-003 FR-2) —
         * safe for large files. The mtime is read from the filesystem and may
         * be `null` when the platform cannot provide it.
         */
        fun of(path: Path): FileFingerprint {
            val mtime = try {
                Files.getLastModifiedTime(path).toMillis()
            } catch (error: IOException) {
                null
            }
            return Files.newInputStream(path).use { input ->
                ofStream(input, lastModifiedEpochMillis = mtime)
            }
        }

        /**
         * Streams [input] (8 KiB buffer) and builds a fingerprint without
         * closing the stream. Use this for SAF content streams, where mtime
         * comes from the document cursor and is passed explicitly.
         */
        fun ofStream(
            input: InputStream,
            lastModifiedEpochMillis: Long? = null,
        ): FileFingerprint {
            val digest = StreamHashing.digest(input)
            return FileFingerprint(
                sha256Hex = digest.sha256Hex,
                sizeBytes = digest.sizeBytes,
                lastModifiedEpochMillis = lastModifiedEpochMillis,
            )
        }
    }
}
