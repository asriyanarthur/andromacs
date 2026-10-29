package com.example.andromacs.core.emacs

import kotlin.time.Duration

/**
 * Transport boundary for the Emacs bridge (T-043).
 *
 * The real unix-socket/stdio implementation is M8; tests use an in-memory
 * line transport. The client owns timeout/queue semantics, so [receive] is
 * suspending and the client wraps it in a timeout.
 */
interface EmacsTransport {
    suspend fun connect(timeout: Duration)

    /** Send one JSON message; the transport appends the NDJSON line terminator. */
    suspend fun send(line: String)

    /** Next NDJSON line, or `null` on EOF/closed transport. */
    suspend fun receive(): String?

    suspend fun cancelActive()

    suspend fun close()
}
