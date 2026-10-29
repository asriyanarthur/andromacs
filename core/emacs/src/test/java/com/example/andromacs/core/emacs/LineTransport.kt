package com.example.andromacs.core.emacs

import java.io.IOException
import kotlinx.coroutines.channels.Channel

/** In-memory transport for client tests; no Android/socket involved. */
class LineTransport : EmacsTransport {

    val sent: Channel<String> = Channel(Channel.UNLIMITED)
    private val incoming: Channel<String> = Channel(Channel.UNLIMITED)

    var connected: Boolean = false
        private set
    var closed: Boolean = false
        private set
    var cancelCalls: Int = 0
        private set

    override suspend fun connect(timeout: kotlin.time.Duration) {
        if (closed) throw IOException("Transport is closed")
        connected = true
    }

    override suspend fun send(line: String) {
        if (!connected) throw IOException("Transport is not connected")
        if (closed) throw IOException("Transport is closed")
        sent.send(line)
    }

    override suspend fun receive(): String? = incoming.receiveCatching().getOrNull()

    override suspend fun cancelActive() {
        cancelCalls++
    }

    override suspend fun close() {
        closed = true
        incoming.close()
    }

    fun enqueue(line: String) {
        check(incoming.trySend(line).isSuccess) { "Cannot enqueue into a closed transport" }
    }

    fun enqueueResponse(response: RpcResponse) {
        enqueue(JsonRpcCodec.encodeResponse(response))
    }
}
