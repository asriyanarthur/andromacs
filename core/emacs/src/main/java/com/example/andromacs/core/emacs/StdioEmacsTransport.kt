package com.example.andromacs.core.emacs

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import kotlin.time.Duration

/**
 * Stdio transport for an externally started Emacs sidecar (T-045).
 *
 * The process launch is intentionally outside this pure-JVM class: callers
 * provide the child's stdout/stdin streams. NDJSON framing is one line per
 * message; LF is appended and the output is flushed. CRLF from a peer is
 * accepted by [BufferedReader.readLine].
 *
 * `cancelActive` does **not** close stdin: the client already cancels its
 * coroutine, and closing stdin would make the transport unusable for the next
 * request. A transport-level cancel is a no-op; a process-level cancel belongs
 * to the launcher (T-046).
 *
 * Blocking `readLine` cannot be interrupted reliably by coroutine cancellation;
 * the client's timeout can return while the reader thread remains blocked until
 * EOF. Closing the transport unblocks it. This limitation is documented in
 * docs/09.
 */
class StdioEmacsTransport(
    private val input: InputStream,
    private val output: OutputStream,
) : EmacsTransport {

    private val reader = BufferedReader(InputStreamReader(input, Charsets.UTF_8))
    private val writer = BufferedWriter(OutputStreamWriter(output, Charsets.UTF_8))

    @Volatile
    private var connected = false

    @Volatile
    private var closed = false

    override suspend fun connect(timeout: Duration) {
        if (closed) throw IOException("Stdio transport is closed")
        connected = true
    }

    override suspend fun send(line: String) {
        if (!connected) throw IOException("Stdio transport is not connected")
        if (closed) throw IOException("Stdio transport is closed")
        require('\n' !in line && '\r' !in line) {
            "NDJSON line must not contain CR/LF"
        }
        try {
            writer.write(line)
            writer.write("\n")
            writer.flush()
        } catch (error: IOException) {
            closed = true
            throw error
        }
    }

    /** Returns `null` on EOF (process exited or stream closed). */
    override suspend fun receive(): String? {
        if (closed) return null
        return try {
            reader.readLine()
        } catch (error: IOException) {
            closed = true
            null
        }
    }

    /**
     * Kept deliberately transport-local: the client cancels its active call;
     * closing stdin would stop the sidecar rather than cancel one request.
     */
    override suspend fun cancelActive() = Unit

    override suspend fun close() {
        if (closed) return
        closed = true
        runCatching { writer.flush() }
        runCatching { writer.close() }
        runCatching { reader.close() }
    }
}
