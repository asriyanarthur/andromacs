package com.example.andromacs.core.emacs

/**
 * Payload limits and guards (S-008 FR-8, ADR-0006).
 *
 * The protocol never transfers a whole file. A small message budget and a
 * stricter patch budget keep accidental `content`/`body` fields out of requests.
 */
object PayloadLimits {
    const val MAX_MESSAGE_BYTES: Int = 64 * 1024
    const val MAX_PATCH_BYTES: Int = 16 * 1024

    val FORBIDDEN_PARAM_KEYS: Set<String> = setOf(
        "content",
        "body",
        "text",
        "fileContent",
        "file_content",
        "bytes",
    )
}

object PayloadGuard {

    fun checkMessage(encoded: String, limit: Int = PayloadLimits.MAX_MESSAGE_BYTES) {
        val bytes = encoded.toByteArray(Charsets.UTF_8).size
        if (bytes > limit) {
            throw EmacsProtocolException(
                EmacsErrorCode.INVALID_PARAMS,
                "Message is $bytes bytes, limit is $limit",
            )
        }
    }

    fun checkParams(params: JsonValue) {
        rejectFileContent(params, path = "params")
    }

    fun checkPatch(patch: String) {
        val bytes = patch.toByteArray(Charsets.UTF_8).size
        if (bytes > PayloadLimits.MAX_PATCH_BYTES) {
            throw EmacsProtocolException(
                EmacsErrorCode.INVALID_PARAMS,
                "Patch is $bytes bytes, limit is ${PayloadLimits.MAX_PATCH_BYTES}",
            )
        }
    }

    /**
     * A capture template is a small org-capture snippet, never a whole file
     * (ADR-0006, T-094); it shares the patch budget.
     */
    fun checkTemplate(template: String) {
        val bytes = template.toByteArray(Charsets.UTF_8).size
        if (bytes > PayloadLimits.MAX_PATCH_BYTES) {
            throw EmacsProtocolException(
                EmacsErrorCode.INVALID_PARAMS,
                "Template is $bytes bytes, limit is ${PayloadLimits.MAX_PATCH_BYTES}",
            )
        }
    }

    private fun rejectFileContent(value: JsonValue, path: String) {
        when (value) {
            is JsonValue.Obj -> for ((key, child) in value.fields) {
                if (key in PayloadLimits.FORBIDDEN_PARAM_KEYS) {
                    throw EmacsProtocolException(
                        EmacsErrorCode.INVALID_PARAMS,
                        "File content field is not allowed: $path.$key",
                    )
                }
                rejectFileContent(child, "$path.$key")
            }

            is JsonValue.Arr -> value.items.forEachIndexed { index, child ->
                rejectFileContent(child, "$path[$index]")
            }

            else -> Unit
        }
    }
}
