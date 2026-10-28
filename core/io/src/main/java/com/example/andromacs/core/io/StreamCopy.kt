package com.example.andromacs.core.io

import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path

/**
 * Streaming byte copy (S-003 §6, T-017).
 *
 * Uses an 8 KiB buffer; neither stream is closed. The caller decides how to
 * open/close the streams. For mirror writes, [com.example.andromacs.core.io.mirror.MirrorStore]
 * combines this with a temp file + atomic rename, so an interrupted copy never
 * damages the previous target.
 */
object StreamCopy {

    const val BUFFER_SIZE = StreamHashing.BUFFER_SIZE

    /** Copies until EOF and returns the number of bytes written. */
    fun copy(input: InputStream, output: OutputStream): Long {
        val buffer = ByteArray(BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read == 0) continue
            output.write(buffer, 0, read)
            total += read
        }
        return total
    }

    /** Streams a file into [output] and returns the number of bytes written. */
    fun copyFileTo(source: Path, output: OutputStream): Long =
        Files.newInputStream(source).use { input -> copy(input, output) }
}
