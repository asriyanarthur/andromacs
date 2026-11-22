package com.example.andromacs.core.emacs

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * `refile/plan` source mapping (T-095, S-016 US-22 write-path proposal side):
 * success / CAS-conflict / timeout / unavailable / same-file / too-large with a
 * scripted fake engine.
 */
class EmacsRefileSourceTest {

    private val params = RefilePlanParams(
        sourcePath = "a.org",
        sourceLine = 3,
        targetPath = "b.org",
        targetLine = 1,
        sourceRevision = 5,
        sourceHash = "sha256:a",
        targetRevision = 7,
        targetHash = "sha256:b",
    )

    @Test
    fun `success maps to a proposal`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueSuccess(RefilePlanResult(rangeStart = 3, rangeEnd = 9, line = 4, text = "** Moved\nbody\n"))
        val source = EmacsRefileSource(engine = { engine })

        val proposed = assertIs<EmacsRefilePlan.Proposed>(source.plan(params))
        assertEquals(3, proposed.rangeStart)
        assertEquals(9, proposed.rangeEnd)
        assertEquals(4, proposed.line)
        assertEquals("** Moved\nbody\n", proposed.text)
    }

    @Test
    fun `cas conflict maps to the distinct Conflict outcome`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueError(RpcError.of(EmacsErrorCode.CONFLICT, "revision/hash mismatch"))
        val source = EmacsRefileSource(engine = { engine })

        assertEquals(EmacsRefilePlan.Conflict, source.plan(params))
    }

    @Test
    fun `timeout maps to Timeout`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueTimeout()
        val source = EmacsRefileSource(engine = { engine })

        assertEquals(EmacsRefilePlan.Timeout, source.plan(params))
    }

    @Test
    fun `unavailable engine short-circuits without a request`() = runBlocking {
        val engine = FakeEmacsEngine(initialAvailability = EngineAvailability.UNAVAILABLE)
        val source = EmacsRefileSource(engine = { engine })

        assertEquals(EmacsRefilePlan.Unavailable, source.plan(params))
    }

    @Test
    fun `crashed call maps to Unavailable`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueUnavailable()
        val source = EmacsRefileSource(engine = { engine })

        assertEquals(EmacsRefilePlan.Unavailable, source.plan(params))
    }

    @Test
    fun `same file is refused locally without a request`() = runBlocking {
        val engine = FakeEmacsEngine()
        val source = EmacsRefileSource(engine = { engine })

        val sameFile = params.copy(targetPath = params.sourcePath)
        assertEquals(EmacsRefilePlan.SameFile, source.plan(sameFile))
    }

    @Test
    fun `wire same-file refusal maps to SameFile`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueError(
            RpcError(
                code = EmacsErrorCode.INVALID_PARAMS.code,
                message = "source and target are the same file; use the native refile",
                data = jsonObject("reason" to JsonValue.Str(EmacsRefileSource.REASON_SAME_FILE)),
            ),
        )
        val source = EmacsRefileSource(engine = { engine })

        assertEquals(EmacsRefilePlan.SameFile, source.plan(params))
    }

    @Test
    fun `wire too-large refusal maps to TooLarge`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueError(
            RpcError(
                code = EmacsErrorCode.INVALID_PARAMS.code,
                message = "subtree is too large for Emacs refile",
                data = jsonObject("reason" to JsonValue.Str(EmacsRefileSource.REASON_TOO_LARGE)),
            ),
        )
        val source = EmacsRefileSource(engine = { engine })

        assertEquals(EmacsRefilePlan.TooLarge, source.plan(params))
    }

    @Test
    fun `other invalid params map to Failed with the message`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueError(RpcError.of(EmacsErrorCode.INVALID_PARAMS, "source line is not a headline"))
        val source = EmacsRefileSource(engine = { engine })

        val failed = assertIs<EmacsRefilePlan.Failed>(source.plan(params))
        assertEquals("source line is not a headline", failed.reason)
    }

    @Test
    fun `other wire failure maps to Failed with the message`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueError(RpcError.of(EmacsErrorCode.METHOD_NOT_FOUND, "no refile"))
        val source = EmacsRefileSource(engine = { engine })

        val failed = assertIs<EmacsRefilePlan.Failed>(source.plan(params))
        assertEquals("no refile", failed.reason)
    }
}