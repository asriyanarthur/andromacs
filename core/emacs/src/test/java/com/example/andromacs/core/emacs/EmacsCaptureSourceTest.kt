package com.example.andromacs.core.emacs

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * `capture/render` source mapping (T-094, S-016 TC-5 write-path proposal side):
 * success / CAS-conflict / timeout / unavailable with a scripted fake engine.
 */
class EmacsCaptureSourceTest {

    private val params = CaptureRenderParams(
        path = "inbox.org",
        template = "* %t",
        revision = 3,
        hash = "sha256:abc",
    )

    @Test
    fun `success maps to a proposal`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueSuccess(CaptureRenderResult(insert = "* T\nbody\n", line = 7))
        val source = EmacsCaptureSource(engine = { engine })

        val result = source.render(params)

        val proposed = assertIs<EmacsCaptureRender.Proposed>(result)
        assertEquals("* T\nbody\n", proposed.insert)
        assertEquals(7, proposed.line)
    }

    @Test
    fun `cas conflict maps to the distinct Conflict outcome`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueError(RpcError.of(EmacsErrorCode.CONFLICT, "revision/hash mismatch"))
        val source = EmacsCaptureSource(engine = { engine })

        val outcome = assertIs<EmacsCaptureRender.Conflict>(source.render(params))
        assertEquals(EmacsCaptureRender.Conflict, outcome)
    }

    @Test
    fun `timeout maps to Timeout`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueTimeout()
        val source = EmacsCaptureSource(engine = { engine })

        val outcome = assertIs<EmacsCaptureRender.Timeout>(source.render(params))
        assertEquals(EmacsCaptureRender.Timeout, outcome)
    }

    @Test
    fun `unavailable engine short-circuits without a request`() = runBlocking {
        val engine = FakeEmacsEngine(initialAvailability = EngineAvailability.UNAVAILABLE)
        val source = EmacsCaptureSource(engine = { engine })

        val outcome = assertIs<EmacsCaptureRender.Unavailable>(source.render(params))
        assertEquals(EmacsCaptureRender.Unavailable, outcome)
    }

    @Test
    fun `crashed call maps to Unavailable`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueUnavailable()
        val source = EmacsCaptureSource(engine = { engine })

        val outcome = assertIs<EmacsCaptureRender.Unavailable>(source.render(params))
        assertEquals(EmacsCaptureRender.Unavailable, outcome)
    }

    @Test
    fun `other wire failure maps to Failed with the message`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueError(RpcError.of(EmacsErrorCode.INVALID_PARAMS, "bad template"))
        val source = EmacsCaptureSource(engine = { engine })

        val failed = assertIs<EmacsCaptureRender.Failed>(source.render(params))
        assertEquals("bad template", failed.reason)
    }
}
