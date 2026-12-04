package com.example.andromacs.core.emacs

import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Client behavior tests (T-043). */
class EmacsEngineClientTest {

    @Test
    fun `client executes typed hello status file index and agenda`() = runBlocking {
        val transport = LineTransport()
        transport.enqueueResponse(
            RpcResponse(
                id = 1,
                result = jsonObject(
                    "protocolVersion" to JsonValue.Str("1"),
                    "engineVersion" to JsonValue.Str("29.1"),
                ),
            ),
        )
        transport.enqueueResponse(
            RpcResponse(
                id = 2,
                result = jsonObject(
                    "available" to JsonValue.Bool(true),
                    "busy" to JsonValue.Bool(false),
                    "tasks" to jsonArray(JsonValue.Str("idle")),
                ),
            ),
        )
        transport.enqueueResponse(
            RpcResponse(
                id = 3,
                result = jsonObject(
                    "indexed" to JsonValue.Num(4),
                    "elapsedMs" to JsonValue.Num(9),
                ),
            ),
        )
        transport.enqueueResponse(
            RpcResponse(
                id = 4,
                result = jsonObject(
                    "entries" to jsonArray(
                        jsonObject(
                            "path" to JsonValue.Str("a.org"),
                            "startLine" to JsonValue.Num(2),
                            "title" to JsonValue.Str("Task"),
                        ),
                    ),
                ),
            ),
        )
        val client = EmacsEngineClient(transport, maxAttempts = 1)

        assertEquals(HelloResult("1", "29.1"), success(client.hello()))
        assertEquals(1, success(client.status()).tasks.size)
        assertEquals(4, success(client.fileIndex(FileIndexParams("a.org", "sha", 1))).indexed)
        assertEquals("Task", success(client.agendaBuild(AgendaBuildParams("TODO"))).entries.single().title)
        assertEquals(EngineAvailability.AVAILABLE, client.availability.value)
    }

    @Test
    fun `timeout is deterministic and does not break availability`() = runBlocking {
        val client = EmacsEngineClient(
            transport = LineTransport(),
            maxAttempts = 1,
        )

        val failure = assertIs<EngineResult.Failure>(
            client.status(timeout = 50.milliseconds),
        )

        assertEquals(EmacsErrorCode.TIMEOUT.code, failure.error.code)
        assertEquals(EngineAvailability.STARTING, client.availability.value)
    }

    @Test
    fun `queue overflow returns busy`() = runBlocking {
        val transport = LineTransport()
        val client = EmacsEngineClient(transport, maxPending = 1, maxAttempts = 1)
        val active = async { client.status(timeout = 1.seconds) }
        transport.sent.receive() // first request is now active

        val busy = assertIs<EngineResult.Failure>(
            client.status(timeout = 1.seconds),
        )

        assertEquals(EmacsErrorCode.BUSY.code, busy.error.code)
        active.cancel()
    }

    @Test
    fun `parse error maps to parse and makes availability unavailable`() = runBlocking {
        val transport = LineTransport().apply { enqueue("not-json") }
        val client = EmacsEngineClient(transport, maxAttempts = 1)

        val failure = assertIs<EngineResult.Failure>(client.hello())

        assertEquals(EmacsErrorCode.PARSE.code, failure.error.code)
        assertEquals(EngineAvailability.UNAVAILABLE, client.availability.value)
    }

    @Test
    fun `transport crash maps to crashed and makes availability unavailable`() = runBlocking {
        val transport = LineTransport().apply { close() }
        val client = EmacsEngineClient(transport, maxAttempts = 1)

        val failure = assertIs<EngineResult.Failure>(client.status())

        assertEquals(EmacsErrorCode.CRASHED.code, failure.error.code)
        assertEquals(EngineAvailability.UNAVAILABLE, client.availability.value)
    }

    @Test
    fun `hello recovers after unavailable`() = runBlocking {
        val transport = LineTransport().apply { enqueue("not-json") }
        val client = EmacsEngineClient(transport, maxAttempts = 1)
        val failed = assertIs<EngineResult.Failure>(client.hello()) // id=1, parse error
        assertEquals(EmacsErrorCode.PARSE.code, failed.error.code)
        assertEquals(EngineAvailability.UNAVAILABLE, client.availability.value)

        transport.enqueueResponse(
            RpcResponse(
                id = 2,
                result = jsonObject(
                    "protocolVersion" to JsonValue.Str("1"),
                    "engineVersion" to JsonValue.Str("29.1"),
                ),
            ),
        )
        val recovered = success(client.hello())

        assertEquals("29.1", recovered.engineVersion)
        assertEquals(EngineAvailability.AVAILABLE, client.availability.value)
    }

    @Test
    fun `foreign and duplicate ids are ignored`() = runBlocking {
        val transport = LineTransport()
        transport.enqueueResponse(
            RpcResponse(id = 999, result = jsonObject("engineVersion" to JsonValue.Str("wrong"))),
        )
        transport.enqueueResponse(
            RpcResponse(
                id = 1,
                result = jsonObject(
                    "protocolVersion" to JsonValue.Str("1"),
                    "engineVersion" to JsonValue.Str("29.1"),
                ),
            ),
        )
        val client = EmacsEngineClient(transport, maxAttempts = 1)

        assertEquals("29.1", success(client.hello()).engineVersion)
    }

    @Test
    fun `idempotent calls retry with backoff but non-idempotent do not`() = runBlocking {
        val transport = LineTransport()
        transport.enqueueResponse(
            RpcResponse(id = 1, error = RpcError.of(EmacsErrorCode.CRASHED, "restart")),
        )
        transport.enqueueResponse(
            RpcResponse(id = 2, error = RpcError.of(EmacsErrorCode.CRASHED, "restart")),
        )
        val client = EmacsEngineClient(
            transport,
            maxAttempts = 2,
            retryDelay = { Duration.ZERO },
        )

        assertIs<EngineResult.Failure>(client.status())

        val sent = mutableListOf<String>()
        while (true) {
            sent += transport.sent.tryReceive().getOrNull() ?: break
        }
        assertEquals(2, sent.size)

        val transport2 = LineTransport()
        transport2.enqueueResponse(
            RpcResponse(id = 1, error = RpcError.of(EmacsErrorCode.CRASHED, "restart")),
        )
        transport2.enqueueResponse(
            RpcResponse(id = 2, result = jsonObject("path" to JsonValue.Str("inbox.org"))),
        )
        val client2 = EmacsEngineClient(transport2, maxAttempts = 2, retryDelay = { Duration.ZERO })

        assertIs<EngineResult.Failure>(
            client2.captureRender(CaptureRenderParams("inbox.org", "* %?", revision = 1, hash = "sha")),
        )
        val sent2 = mutableListOf<String>()
        while (true) {
            sent2 += transport2.sent.tryReceive().getOrNull() ?: break
        }
        assertEquals(1, sent2.size)
    }

    @Test
    fun `config set is sent idempotently and decodes ack`() = runBlocking {
        val transport = LineTransport()
        transport.enqueueResponse(
            RpcResponse(id = 1, error = RpcError.of(EmacsErrorCode.CRASHED, "restart")),
        )
        transport.enqueueResponse(
            RpcResponse(id = 2, result = jsonObject("ok" to JsonValue.Bool(true))),
        )
        val client = EmacsEngineClient(transport, maxAttempts = 2, retryDelay = { Duration.ZERO })

        assertTrue(
            success(client.configSet(ConfigSetParams(listOf("ARCHIVE", "project")))).ok,
        )

        val sent = mutableListOf<String>()
        while (true) {
            sent += transport.sent.tryReceive().getOrNull() ?: break
        }
        assertEquals(2, sent.size)
        assertTrue(sent.all { it.contains("\"method\":\"config/set\"") })
        assertTrue(sent.all { it.contains("\"tagsExcludeFromInheritance\":[\"ARCHIVE\",\"project\"]") })
    }

    @Test
    fun `cancel aborts active request and calls transport cancel`() = runBlocking {
        val transport = LineTransport()
        val client = EmacsEngineClient(transport, maxAttempts = 1)
        val active = async { client.status(timeout = 1.seconds) }
        transport.sent.receive()

        val cancelled = success(client.cancel())

        assertEquals(true, cancelled.ok)
        val result = assertIs<EngineResult.Failure>(active.await())
        assertEquals(EmacsErrorCode.TIMEOUT.code, result.error.code)
        assertEquals(1, transport.cancelCalls)
    }

    @Test
    fun `shutdown closes transport and becomes unavailable`() = runBlocking {
        val transport = LineTransport()
        transport.enqueueResponse(
            RpcResponse(id = 1, result = jsonObject("ok" to JsonValue.Bool(true))),
        )
        val client = EmacsEngineClient(transport, maxAttempts = 1)

        assertTrue(success(client.shutdown()).ok)
        assertTrue(transport.closed)
        assertEquals(EngineAvailability.UNAVAILABLE, client.availability.value)
    }

    @Test
    fun `malformed result maps to parse error`() = runBlocking {
        val transport = LineTransport()
        transport.enqueueResponse(
            RpcResponse(id = 1, result = jsonObject("engineVersion" to JsonValue.Str("only"))),
        )
        val client = EmacsEngineClient(transport, maxAttempts = 1)

        val failure = assertIs<EngineResult.Failure>(client.hello())
        assertEquals(EmacsErrorCode.PARSE.code, failure.error.code)
    }

    private fun <T> success(result: EngineResult<T>): T = when (result) {
        is EngineResult.Success -> result.value
        is EngineResult.Failure -> error("Expected success, got ${result.error}")
    }
}
