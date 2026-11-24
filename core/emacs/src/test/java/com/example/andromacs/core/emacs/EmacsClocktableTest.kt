package com.example.andromacs.core.emacs

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * `clock/table` client tests (T-258, S-045 FR-C1): params validation, wire
 * format, result decoding, source outcome mapping and client routing.
 */
class EmacsClocktableTest {

    // --- params validation (FR-C1.1) -----------------------------------------

    @Test
    fun `params accept a mirror path scope and both blocks`() {
        ClockTableParams("demo.org", ClockTableParams.BLOCK_TODAY)
        ClockTableParams("sub/nested.org", ClockTableParams.BLOCK_THISWEEK, ClockTableParams.STEP_DAY)
        ClockTableParams(ClockTableParams.SCOPE_ALL, ClockTableParams.BLOCK_TODAY)
    }

    @Test
    fun `params reject an unsafe scope path`() {
        assertFailsWith<EmacsProtocolException> {
            ClockTableParams("../etc/passwd", ClockTableParams.BLOCK_TODAY)
        }
        assertFailsWith<EmacsProtocolException> {
            ClockTableParams("/etc/passwd", ClockTableParams.BLOCK_TODAY)
        }
        assertFailsWith<IllegalArgumentException> {
            ClockTableParams("", ClockTableParams.BLOCK_TODAY)
        }
    }

    @Test
    fun `params reject a broken block or step`() {
        assertFailsWith<IllegalArgumentException> {
            ClockTableParams("demo.org", "yesterday")
        }
        assertFailsWith<IllegalArgumentException> {
            ClockTableParams("demo.org", ClockTableParams.BLOCK_TODAY, "week")
        }
    }

    // --- wire format (additive to protocol v1) -------------------------------

    @Test
    fun `call encodes scope block and optional step`() {
        val request = EmacsCall.ClockTable(
            ClockTableParams("demo.org", ClockTableParams.BLOCK_THISWEEK),
        ).toRequest(id = 7)

        assertEquals(EmacsMethods.CLOCK_TABLE, request.method)
        assertEquals("clock/table", request.method)
        val params = request.params as JsonValue.Obj
        assertEquals("demo.org", params.string("scope"))
        assertEquals("thisweek", params.string("block"))
        // Omitted step travels as JSON null (the bridge defaults it to day).
        assertEquals(JsonValue.Null, params.fields["step"])
        // The payload guard accepts the params (no file content).
        PayloadGuard.checkParams(request.params)
    }

    @Test
    fun `call encodes an explicit day step and the all scope`() {
        val params = EmacsCall.ClockTable(
            ClockTableParams(ClockTableParams.SCOPE_ALL, ClockTableParams.BLOCK_TODAY, "day"),
        ).paramsJson() as JsonValue.Obj

        assertEquals("all", params.string("scope"))
        assertEquals("today", params.string("block"))
        assertEquals("day", params.string("step"))
    }

    // --- result decoding ------------------------------------------------------

    @Test
    fun `codec decodes the table and truncated flag`() {
        val decoded = EmacsResultCodec.clockTable(
            jsonObject(
                "table" to JsonValue.Str("| File | Time |\n| ALL *Total time* | *2:30* |\n"),
                "truncated" to JsonValue.Bool(true),
            ),
        )

        assertEquals(
            ClockTableResult("| File | Time |\n| ALL *Total time* | *2:30* |\n", truncated = true),
            decoded,
        )
    }

    @Test
    fun `codec defaults truncated to false and accepts an empty table`() {
        val decoded = EmacsResultCodec.clockTable(jsonObject("table" to JsonValue.Str("")))
        assertEquals(ClockTableResult("", truncated = false), decoded)
    }

    @Test
    fun `codec rejects a malformed result`() {
        assertNull(EmacsResultCodec.clockTable(null))
        assertNull(EmacsResultCodec.clockTable(JsonValue.Str("table")))
        assertNull(EmacsResultCodec.clockTable(jsonObject("truncated" to JsonValue.Bool(false))))
    }

    // --- source outcomes (FR-C2.3/C2.4) ---------------------------------------

    private val params = ClockTableParams("demo.org", ClockTableParams.BLOCK_TODAY)

    @Test
    fun `success maps to Loaded with the table`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueSuccess(ClockTableResult("table text", truncated = true))
        val source = EmacsClocktableSource(engine = { engine })

        val loaded = assertIs<EmacsClocktableLoad.Loaded>(source.load(params))
        assertEquals("table text", loaded.table)
        assertTrue(loaded.truncated)
    }

    @Test
    fun `unavailable engine short-circuits without a request`() = runBlocking {
        val engine = FakeEmacsEngine(initialAvailability = EngineAvailability.UNAVAILABLE)
        val source = EmacsClocktableSource(engine = { engine })

        assertEquals(EmacsClocktableLoad.Unavailable, source.load(params))
    }

    @Test
    fun `timeout maps to Timeout`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueTimeout()
        val source = EmacsClocktableSource(engine = { engine })

        assertEquals(EmacsClocktableLoad.Timeout, source.load(params))
    }

    @Test
    fun `crashed call maps to Unavailable`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueUnavailable()
        val source = EmacsClocktableSource(engine = { engine })

        assertEquals(EmacsClocktableLoad.Unavailable, source.load(params))
    }

    @Test
    fun `invalid-params refusal maps to Failed with the message`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueError(
            RpcError.of(EmacsErrorCode.INVALID_PARAMS, "no such file in mirror: gone.org"),
        )
        val source = EmacsClocktableSource(engine = { engine })

        val failed = assertIs<EmacsClocktableLoad.Failed>(source.load(params))
        assertEquals("no such file in mirror: gone.org", failed.reason)
    }

    // --- client routing -------------------------------------------------------

    @Test
    fun `client routes clock table and decodes the response`() = runBlocking {
        val transport = LineTransport()
        transport.enqueueResponse(
            RpcResponse(
                id = 1,
                result = jsonObject(
                    "table" to JsonValue.Str("Daily report: [2026-11-24 Tue]\n"),
                    "truncated" to JsonValue.Bool(false),
                ),
            ),
        )
        val client = EmacsEngineClient(transport, maxAttempts = 1)

        val result = client.clockTable(params)
        val success = assertIs<EngineResult.Success<ClockTableResult>>(result)
        assertEquals("Daily report: [2026-11-24 Tue]\n", success.value.table)
        assertEquals(EngineAvailability.AVAILABLE, client.availability.value)
        // The wire request carried the clock/table method.
        val sent = JsonRpcCodec.decode(transport.sent.receive())
        val request = assertIs<DecodeResult.Success>(sent).message as JsonRpcMessage.Request
        assertEquals("clock/table", request.request.method)
    }
}