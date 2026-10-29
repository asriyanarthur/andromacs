package com.example.andromacs.core.emacs

/** JSON-RPC / bridge error codes from S-008. */
enum class EmacsErrorCode(val code: Int) {
    PARSE(-32700),
    METHOD_NOT_FOUND(-32601),
    INVALID_PARAMS(-32602),
    PATH(-32001),
    TIMEOUT(-32002),
    BUSY(-32003),
    CRASHED(-32004),
}

data class RpcError(
    val code: Int,
    val message: String,
    val data: JsonValue? = null,
) {
    companion object {
        fun of(code: EmacsErrorCode, message: String, data: JsonValue? = null): RpcError =
            RpcError(code.code, message, data)
    }
}

/** Typed exception for local validation failures (not wire responses). */
class EmacsProtocolException(
    val errorCode: EmacsErrorCode,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    val rpcError: RpcError
        get() = RpcError.of(errorCode, message ?: errorCode.name)
}
