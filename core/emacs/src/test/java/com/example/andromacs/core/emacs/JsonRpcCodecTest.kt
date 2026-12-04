package com.example.andromacs.core.emacs

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/** JSON codec and JSON-RPC round-trip tests (T-041). */
class JsonRpcCodecTest {

    @Test
    fun `all v1 calls round-trip through NDJSON`() {
        val calls = listOf(
            EmacsCall.Hello(),
            EmacsCall.Status(),
            EmacsCall.FileIndex(FileIndexParams("notes/plan.org", "sha256:abc", 7)),
            EmacsCall.FileChanged(
                FileChangedParams(
                    path = "notes/plan.org",
                    revision = 8,
                    range = TextRange(1, 3),
                    patch = "@@ -1 +1 @@",
                ),
            ),
            EmacsCall.OutlineQuery(OutlineQueryParams("notes/plan.org", "TODO")),
            EmacsCall.AgendaBuild(AgendaBuildParams("TODO")),
            EmacsCall.CaptureRender(
                CaptureRenderParams("inbox.org", "* %?", revision = 7, hash = "sha256:abc", title = "Note"),
            ),
            EmacsCall.RefilePlan(
                RefilePlanParams("a.org", 1, "b.org", 2, 5, "sha256:a", 7, "sha256:b"),
            ),
            EmacsCall.ExportRun(ExportRunParams("a.org", "html", "out/a.html")),
            EmacsCall.ClockTable(ClockTableParams("all", "today")),
            EmacsCall.ConfigSet(ConfigSetParams(listOf("ARCHIVE", "project"))),
            EmacsCall.Cancel(CancelParams(42)),
            EmacsCall.Shutdown(ShutdownParams(force = true)),
        )

        calls.forEachIndexed { index, call ->
            val id = index + 1L
            val request = call.toRequest(id)
            val encoded = JsonRpcCodec.encodeNdjson(request)

            assertEquals('\n', encoded.last())
            val decoded = assertIs<DecodeResult.Success>(JsonRpcCodec.decode(encoded.trimEnd('\n')))
            val requestMessage = assertIs<JsonRpcMessage.Request>(decoded.message)
            assertEquals(id, requestMessage.request.id)
            assertEquals(call.method, requestMessage.request.method)
            assertEquals(call.paramsJson(), requestMessage.request.params)
        }
    }

    @Test
    fun `unicode quotes newlines and control chars round-trip`() {
        val text = "Привет, \"мир\"\\n\t\u0001 🚀"
        val request = RpcRequest(
            id = 9,
            method = EmacsMethods.OUTLINE_QUERY,
            params = jsonObject("query" to JsonValue.Str(text)),
        )

        val encoded = JsonRpcCodec.encodeRequest(request)
        val decoded = assertIs<DecodeResult.Success>(JsonRpcCodec.decode(encoded))
        val decodedRequest = assertIs<JsonRpcMessage.Request>(decoded.message).request
        val params = assertIs<JsonValue.Obj>(decodedRequest.params)

        assertEquals(JsonValue.Str(text), params.fields["query"])
    }

    @Test
    fun `response result and error round-trip`() {
        val result = RpcResponse(id = 7, result = jsonObject("ok" to JsonValue.Bool(true)))
        val encodedResult = JsonRpcCodec.encodeResponse(result)
        val decodedResult = assertIs<DecodeResult.Success>(JsonRpcCodec.decode(encodedResult))
        val response = assertIs<JsonRpcMessage.Response>(decodedResult.message).response
        assertEquals(7, response.id)
        assertEquals(jsonObject("ok" to JsonValue.Bool(true)), response.result)

        val error = RpcError.of(
            EmacsErrorCode.PATH,
            "path not allowed",
            jsonObject("path" to JsonValue.Str("../secret")),
        )
        val encodedError = JsonRpcCodec.encodeResponse(RpcResponse(id = 8, error = error))
        val decodedError = assertIs<DecodeResult.Success>(JsonRpcCodec.decode(encodedError))
        val errorResponse = assertIs<JsonRpcMessage.Response>(decodedError.message).response
        assertEquals(error, errorResponse.error)
    }

    @Test
    fun `unknown top-level fields are ignored`() {
        val line = """{"jsonrpc":"2.0","id":3,"method":"status","params":{},"extra":true}"""

        val decoded = assertIs<DecodeResult.Success>(JsonRpcCodec.decode(line))

        assertIs<JsonRpcMessage.Request>(decoded.message)
    }

    @Test
    fun `missing params becomes an empty object`() {
        val decoded = assertIs<DecodeResult.Success>(
            JsonRpcCodec.decode("""{"jsonrpc":"2.0","id":1,"method":"status"}"""),
        )
        val request = assertIs<JsonRpcMessage.Request>(decoded.message).request

        assertEquals(JsonValue.Obj(emptyMap()), request.params)
    }

    @Test
    fun `malformed messages become parse errors`() {
        val lines = listOf(
            "",
            "{",
            "[]",
            """{"jsonrpc":"1.0","id":1,"method":"status"}""",
            """{"jsonrpc":"2.0","id":1,"method":""}""",
            """{"jsonrpc":"2.0","id":1,"method":"status","params":[]}""",
            """{"jsonrpc":"2.0","id":1,"result":{},"error":{"code":-32001,"message":"x"}}""",
            """{"jsonrpc":"2.0","id":1}""",
        )

        lines.forEach { line ->
            val failure = assertIs<DecodeResult.Failure>(JsonRpcCodec.decode(line))
            assertEquals(EmacsErrorCode.PARSE.code, failure.error.code)
        }
    }

    @Test
    fun `config set params use the wire key and allow an empty list`() {
        val request = EmacsCall.ConfigSet(ConfigSetParams(listOf("ARCHIVE", "project"))).toRequest(1)
        assertEquals(EmacsMethods.CONFIG_SET, request.method)
        assertEquals(
            jsonObject(
                "tagsExcludeFromInheritance" to jsonArray(JsonValue.Str("ARCHIVE"), JsonValue.Str("project")),
            ),
            request.params,
        )

        val empty = EmacsCall.ConfigSet(ConfigSetParams(emptyList())).toRequest(2)
        assertEquals(
            jsonObject("tagsExcludeFromInheritance" to jsonArray()),
            empty.params,
        )
    }

    @Test
    fun `config set params reject an invalid tag`() {
        val failure = assertFailsWith<IllegalArgumentException> {
            ConfigSetParams(listOf("ARCHIVE", "bad:tag"))
        }
        assert(failure.message.orEmpty().contains("bad:tag")) { failure.message.orEmpty() }

        // An empty list is valid — all tags are inherited.
        assertEquals(emptyList(), ConfigSetParams(emptyList()).tags)
    }

    @Test
    fun `json codec handles arrays and malformed numbers`() {
        val value = JsonCodec.parse("""{"a":[1,true,null,"x"]}""")
        assertEquals(
            jsonObject(
                "a" to jsonArray(
                    JsonValue.Num(1),
                    JsonValue.Bool(true),
                    JsonValue.Null,
                    JsonValue.Str("x"),
                ),
            ),
            value,
        )

        assertFailsWith<JsonParseException> { JsonCodec.parse("""{"a":1.5}""") }
        assertFailsWith<JsonParseException> { JsonCodec.parse("""{"a":1} trailing""") }
    }
}
