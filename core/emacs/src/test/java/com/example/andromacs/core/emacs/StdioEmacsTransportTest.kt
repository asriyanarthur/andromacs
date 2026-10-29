package com.example.andromacs.core.emacs

import java.io.IOException
import java.io.PipedInputStream
import java.io.PipedOutputStream
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Duration

/** Stdio framing/cancellation tests without a real Emacs process (T-045). */
class StdioEmacsTransportTest {

    @Test
    fun `send appends lf flushes and preserves unicode`() = runBlocking {
        val harness = Harness()
        val transport = harness.transport()
        transport.connect(Duration.ZERO)

        transport.send("""{"jsonrpc":"2.0","method":"status"}""")
        transport.send("""{"text":"Привет 🚀"}""")

        assertEquals(
            """{"jsonrpc":"2.0","method":"status"}""",
            harness.processReader.readLine(),
        )
        assertEquals(
            """{"text":"Привет 🚀"}""",
            harness.processReader.readLine(),
        )
        transport.close()
    }

    @Test
    fun `client request is accepted by the stdio transport and terminated once`() =
        runBlocking {
            // Regression: the client used to send encodeNdjson (with LF) and the
            // transport rejected it, so no real process could ever be reached.
            val harness = Harness()
            val transport = harness.transport()
            transport.connect(Duration.ZERO)

            transport.send(JsonRpcCodec.encodeRequest(RpcRequest(id = 1, method = "hello")))

            val line = harness.processReader.readLine()
            assertEquals("""{"jsonrpc":"2.0","id":1,"method":"hello","params":{}}""", line)
            transport.close()
            assertNull(harness.processReader.readLine())
        }

    @Test
    fun `receive accepts lf crlf empty lines and eof`() = runBlocking {
        val harness = Harness()
        val transport = harness.transport()
        transport.connect(Duration.ZERO)

        harness.processOutput.write("first\r\n\r\nthird\n".toByteArray())
        harness.processOutput.flush()

        assertEquals("first", transport.receive())
        assertEquals("", transport.receive())
        assertEquals("third", transport.receive())

        harness.processOutput.close()
        assertNull(transport.receive())
        transport.close()
    }

    @Test
    fun `cancelActive does not close stdin`() = runBlocking {
        val harness = Harness()
        val transport = harness.transport()
        transport.connect(Duration.ZERO)

        transport.cancelActive()
        transport.send("""{"after":"cancel"}""")

        assertEquals(
            """{"after":"cancel"}""",
            harness.processReader.readLine(),
        )
        transport.close()
    }

    @Test
    fun `send rejects embedded line breaks and closed transport`() = runBlocking {
        val harness = Harness()
        val transport = harness.transport()
        transport.connect(Duration.ZERO)

        assertFailsWith<IllegalArgumentException> { transport.send("two\nlines") }
        assertFailsWith<IllegalArgumentException> { transport.send("two\rlines") }

        transport.close()
        assertFailsWith<IOException> { transport.send("after-close") }
        assertNull(transport.receive())
    }

    @Test
    fun `close is idempotent and unblocks receive`() = runBlocking {
        val harness = Harness()
        val transport = harness.transport()
        transport.connect(Duration.ZERO)
        transport.close()
        transport.close()

        assertNull(transport.receive())
    }

    private class Harness {
        private val toClient = PipedOutputStream()
        private val fromClient = PipedInputStream()
        val processOutput = toClient
        val processInput: PipedInputStream = fromClient
        val processReader by lazy { processInput.bufferedReader() }

        fun transport(): StdioEmacsTransport {
            val clientInput = PipedInputStream(toClient)
            val clientOutput = PipedOutputStream(fromClient)
            return StdioEmacsTransport(clientInput, clientOutput)
        }
    }
}
