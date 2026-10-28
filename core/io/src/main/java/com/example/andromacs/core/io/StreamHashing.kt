package com.example.andromacs.core.io

import java.io.InputStream
import java.security.MessageDigest

/** SHA-256 digest of a stream plus the number of bytes read. */
data class StreamDigest(
    val sha256Hex: String,
    val sizeBytes: Long,
)

/**
 * Streaming SHA-256 (S-003 FR-2, T-017).
 *
 * Reads [InputStream] in [BUFFER_SIZE] chunks, so large files never have to
 * fit in memory. The caller owns the stream: it is **not** closed here.
 */
object StreamHashing {

    /** 8 KiB, as required by S-003 FR-2 / docs/07. */
    const val BUFFER_SIZE = 8 * 1024

    fun digest(input: InputStream): StreamDigest {
        val messageDigest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_SIZE)
        var size = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read == 0) continue
            messageDigest.update(buffer, 0, read)
            size += read
        }
        return StreamDigest(messageDigest.digest().toHexString(), size)
    }

    fun sha256(input: InputStream): String = digest(input).sha256Hex
}

internal fun ByteArray.toHexString(): String =
    joinToString(separator = "") { byte -> "%02x".format(byte) }
