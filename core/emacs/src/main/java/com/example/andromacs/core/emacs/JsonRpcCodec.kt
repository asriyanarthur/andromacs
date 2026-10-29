package com.example.andromacs.core.emacs

/** JSON-RPC 2.0 request envelope used by the bridge. */
data class RpcRequest(
    val id: Long,
    val method: String,
    val params: JsonValue = JsonValue.Obj(emptyMap()),
    val jsonrpc: String = JSONRPC_VERSION,
)

/** JSON-RPC 2.0 response; exactly one of [result]/[error] must be present. */
data class RpcResponse(
    val id: Long?,
    val result: JsonValue? = null,
    val error: RpcError? = null,
    val jsonrpc: String = JSONRPC_VERSION,
) {
    init {
        require((result == null) != (error == null)) {
            "Response must contain exactly one of result/error"
        }
    }
}

const val JSONRPC_VERSION: String = "2.0"

sealed interface JsonRpcMessage {
    data class Request(val request: RpcRequest) : JsonRpcMessage

    data class Response(val response: RpcResponse) : JsonRpcMessage
}

sealed interface DecodeResult {
    data class Success(val message: JsonRpcMessage) : DecodeResult

    data class Failure(val error: RpcError) : DecodeResult
}

/**
 * JSON-RPC 2.0 over NDJSON (S-008 FR-3, T-041).
 *
 * - one message per line, terminated by `\n` via [encodeNdjson];
 * - unknown fields are ignored (forward compatibility);
 * - requests require integer `id`, string `method`, object `params`;
 * - a response must contain exactly one of `result`/`error`;
 * - malformed input becomes [DecodeResult.Failure] with a parse error.
 */
object JsonRpcCodec {

    fun encodeRequest(request: RpcRequest): String {
        PayloadGuard.checkParams(request.params)
        val fields = linkedMapOf(
            "jsonrpc" to JsonValue.Str(request.jsonrpc),
            "id" to JsonValue.Num(request.id),
            "method" to JsonValue.Str(request.method),
            "params" to request.params,
        )
        return encodeChecked(JsonValue.Obj(fields))
    }

    fun encodeResponse(response: RpcResponse): String {
        val fields = linkedMapOf<String, JsonValue>(
            "jsonrpc" to JsonValue.Str(response.jsonrpc),
            "id" to (response.id?.let(JsonValue::Num) ?: JsonValue.Null),
        )
        response.result?.let { fields["result"] = it }
        response.error?.let { fields["error"] = errorsToJson(it) }
        return encodeChecked(JsonValue.Obj(fields))
    }

    fun encodeNdjson(request: RpcRequest): String = encodeRequest(request) + "\n"

    fun encodeNdjson(response: RpcResponse): String = encodeResponse(response) + "\n"

    fun decode(line: String): DecodeResult {
        val bytes = line.toByteArray(Charsets.UTF_8).size
        if (bytes > PayloadLimits.MAX_MESSAGE_BYTES) {
            return DecodeResult.Failure(
                RpcError.of(EmacsErrorCode.PARSE, "Message exceeds ${PayloadLimits.MAX_MESSAGE_BYTES} bytes"),
            )
        }

        val root = try {
            JsonCodec.parse(line)
        } catch (error: JsonParseException) {
            return DecodeResult.Failure(
                RpcError.of(EmacsErrorCode.PARSE, error.message ?: "Parse error"),
            )
        }

        val obj = root as? JsonValue.Obj
            ?: return failure("JSON-RPC message must be an object")
        if (obj.string("jsonrpc") != JSONRPC_VERSION) {
            return failure("Unsupported jsonrpc version")
        }

        val method = obj.string("method")
        if (method != null) {
            val id = obj.number("id")
                ?: return failure("Request id is missing or not an integer")
            if (method.isBlank()) return failure("Request method must not be blank")
            val params = obj.fields["params"] ?: JsonValue.Obj(emptyMap())
            if (params !is JsonValue.Obj) {
                return failure("Request params must be an object")
            }
            return DecodeResult.Success(
                JsonRpcMessage.Request(
                    RpcRequest(id = id, method = method, params = params),
                ),
            )
        }

        val hasResult = obj.fields.containsKey("result")
        val hasError = obj.fields.containsKey("error")
        if (hasResult == hasError) {
            return failure("Response must contain exactly one of result/error")
        }

        val error = if (hasError) {
            decodeError(obj.fields["error"]) ?: return failure("Malformed error object")
        } else {
            null
        }
        return DecodeResult.Success(
            JsonRpcMessage.Response(
                RpcResponse(
                    id = obj.number("id"),
                    result = if (hasResult) obj.fields["result"] else null,
                    error = error,
                ),
            ),
        )
    }

    private fun encodeChecked(value: JsonValue): String {
        val encoded = JsonCodec.encode(value)
        PayloadGuard.checkMessage(encoded)
        return encoded
    }

    private fun errorsToJson(error: RpcError): JsonValue {
        val fields = linkedMapOf<String, JsonValue>(
            "code" to JsonValue.Num(error.code.toLong()),
            "message" to JsonValue.Str(error.message),
        )
        error.data?.let { fields["data"] = it }
        return JsonValue.Obj(fields)
    }

    private fun decodeError(value: JsonValue?): RpcError? {
        val obj = value as? JsonValue.Obj ?: return null
        val code = obj.number("code")?.toInt() ?: return null
        val message = obj.string("message") ?: return null
        return RpcError(code = code, message = message, data = obj.fields["data"])
    }

    private fun failure(message: String): DecodeResult.Failure =
        DecodeResult.Failure(RpcError.of(EmacsErrorCode.PARSE, message))
}
