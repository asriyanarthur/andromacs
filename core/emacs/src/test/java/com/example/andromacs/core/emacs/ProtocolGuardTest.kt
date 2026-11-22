package com.example.andromacs.core.emacs

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Path and payload guards (T-041). */
class ProtocolGuardTest {

    @Test
    fun `valid mirror paths are accepted`() {
        listOf(
            "notes/plan.org",
            "inbox.org",
            "a/b/c.org",
        ).forEach { path ->
            assertEquals(path, MirrorPath.validate(path))
            assertTrue(MirrorPath.isValid(path))
        }
    }

    @Test
    fun `traversal absolute home and malformed paths are rejected`() {
        listOf(
            "",
            "../secret.org",
            "notes/../../secret.org",
            "/etc/passwd",
            "~/secret.org",
            "notes/~/secret.org",
            "notes\\secret.org",
            "notes//secret.org",
            ".",
            "..",
            "notes/\u0000.org",
        ).forEach { path ->
            val error = assertFailsWith<EmacsProtocolException> {
                MirrorPath.validate(path)
            }
            assertEquals(EmacsErrorCode.PATH, error.errorCode)
            assertEquals(EmacsErrorCode.PATH.code, error.rpcError.code)
        }
    }

    @Test
    fun `typed call constructors reject unsafe paths`() {
        assertFailsWith<EmacsProtocolException> {
            FileIndexParams("../x.org", "hash", 1)
        }
        assertFailsWith<EmacsProtocolException> {
            RefilePlanParams("a.org", 1, "/abs.org", 2, 5, "sha", 7, "sha")
        }
    }

    @Test
    fun `capture render params validate path template revision and hash`() {
        assertFailsWith<EmacsProtocolException> {
            CaptureRenderParams("../x.org", "%t", 1, "hash")
        }
        assertFailsWith<IllegalArgumentException> {
            CaptureRenderParams("a.org", "  ", 1, "hash")
        }
        assertFailsWith<IllegalArgumentException> {
            CaptureRenderParams("a.org", "%t", -1, "hash")
        }
        assertFailsWith<IllegalArgumentException> {
            CaptureRenderParams("a.org", "%t", 1, " ")
        }
        assertFailsWith<IllegalArgumentException> {
            CaptureRenderParams("a.org", "%t", 1, "hash", olp = listOf(" "))
        }
    }

    @Test
    fun `refile plan params validate paths lines revisions and hashes`() {
        assertFailsWith<EmacsProtocolException> {
            RefilePlanParams("../x.org", 1, "b.org", 2, 5, "sha", 7, "sha")
        }
        assertFailsWith<IllegalArgumentException> {
            RefilePlanParams("a.org", -1, "b.org", 2, 5, "sha", 7, "sha")
        }
        assertFailsWith<IllegalArgumentException> {
            RefilePlanParams("a.org", 1, "b.org", -2, 5, "sha", 7, "sha")
        }
        assertFailsWith<IllegalArgumentException> {
            RefilePlanParams("a.org", 1, "b.org", 2, -1, "sha", 7, "sha")
        }
        assertFailsWith<IllegalArgumentException> {
            RefilePlanParams("a.org", 1, "b.org", 2, 5, " ", 7, "sha")
        }
        // targetLine -1 (file root) and equal paths are allowed at the params
        // layer; the source/bridge map same-file to a distinct refusal.
        RefilePlanParams("a.org", 1, "b.org", -1, 5, "sha", 7, "sha")
        RefilePlanParams("a.org", 1, "a.org", 2, 5, "sha", 5, "sha")
    }

    @Test
    fun `oversized capture template is rejected`() {
        assertFailsWith<EmacsProtocolException> {
            CaptureRenderParams(
                path = "a.org",
                template = "x".repeat(PayloadLimits.MAX_PATCH_BYTES + 1),
                revision = 1,
                hash = "hash",
            )
        }
    }

    @Test
    fun `file content fields are rejected`() {
        val request = RpcRequest(
            id = 1,
            method = EmacsMethods.FILE_CHANGED,
            params = jsonObject(
                "path" to JsonValue.Str("a.org"),
                "content" to JsonValue.Str("whole file"),
            ),
        )

        val error = assertFailsWith<EmacsProtocolException> {
            JsonRpcCodec.encodeRequest(request)
        }
        assertEquals(EmacsErrorCode.INVALID_PARAMS, error.errorCode)
    }

    @Test
    fun `oversized message and patch are rejected`() {
        val huge = "x".repeat(PayloadLimits.MAX_MESSAGE_BYTES + 1)
        val request = RpcRequest(
            id = 1,
            method = EmacsMethods.OUTLINE_QUERY,
            params = jsonObject(
                "path" to JsonValue.Str("a.org"),
                "query" to JsonValue.Str(huge),
            ),
        )
        assertFailsWith<EmacsProtocolException> {
            JsonRpcCodec.encodeRequest(request)
        }

        assertFailsWith<EmacsProtocolException> {
            FileChangedParams(
                path = "a.org",
                revision = 1,
                patch = "x".repeat(PayloadLimits.MAX_PATCH_BYTES + 1),
            )
        }
    }

    @Test
    fun `payload limits are documented constants`() {
        assertEquals(64 * 1024, PayloadLimits.MAX_MESSAGE_BYTES)
        assertEquals(16 * 1024, PayloadLimits.MAX_PATCH_BYTES)
    }
}
