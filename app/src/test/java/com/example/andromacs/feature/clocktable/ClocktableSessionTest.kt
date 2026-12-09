package com.example.andromacs.feature.clocktable

import com.example.andromacs.core.emacs.ClockTableParams
import com.example.andromacs.core.emacs.ClockTableResult
import com.example.andromacs.core.emacs.EmacsClocktableSource
import com.example.andromacs.core.emacs.EmacsErrorCode
import com.example.andromacs.core.emacs.EngineAvailability
import com.example.andromacs.core.emacs.FakeEmacsEngine
import com.example.andromacs.core.emacs.NoopEmacsEngine
import com.example.andromacs.core.emacs.RpcError
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.feature.buffer.BufferListModel
import com.example.andromacs.feature.buffer.BufferRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * JVM tests of the clocktable session (S-045 FR-C2, T-258): the scope/block
 * dialog state, the engine check BEFORE the request (T-055 pattern), the
 * report landing in the `*Clocktable*` slot (replacement, US-88) and the
 * honest problem codes on failure.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ClocktableSessionTest {

    private val mainDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
        AppLog.reset()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        AppLog.reset()
    }

    private fun session(
        engine: FakeEmacsEngine? = FakeEmacsEngine(),
        registry: BufferRegistry = BufferRegistry(),
        sourceNull: Boolean = false,
        navigate: () -> Unit = {},
    ): Pair<ClocktableSession, BufferRegistry> {
        val session = ClocktableSession(
            scope = TestScope(mainDispatcher),
            registry = registry,
            source = if (sourceNull || engine == null) {
                null
            } else {
                EmacsClocktableSource(engine = { engine })
            },
            engine = { engine ?: NoopEmacsEngine() },
        )
        session.navigate = navigate
        return session to registry
    }

    // --- dialog state (FR-C2.1) ------------------------------------------------

    @Test
    fun `openInput with a current file defaults to the FILE scope`() {
        val (session, _) = session()

        session.openInput("demo.org")

        val state = session.state.value
        assertEquals(ClocktablePhase.INPUT, state.phase)
        assertEquals("demo.org", state.currentPath)
        assertEquals(ClocktableScope.FILE, state.scope)
        assertEquals(ClocktableBlock.TODAY, state.block)
    }

    @Test
    fun `openInput without a current file defaults to ALL and disables FILE`() {
        val (session, _) = session()

        session.openInput(null)
        session.selectScope(ClocktableScope.FILE)

        assertEquals(ClocktableScope.ALL, session.state.value.scope)
    }

    @Test
    fun `scope and block selection update the dialog state`() {
        val (session, _) = session()
        session.openInput("demo.org")

        session.selectScope(ClocktableScope.ALL)
        session.selectBlock(ClocktableBlock.THISWEEK)

        assertEquals(ClocktableScope.ALL, session.state.value.scope)
        assertEquals(ClocktableBlock.THISWEEK, session.state.value.block)
    }

    @Test
    fun `dismissInput closes the dialog`() {
        val (session, _) = session()
        session.openInput("demo.org")

        session.dismissInput()

        assertEquals(ClocktablePhase.IDLE, session.state.value.phase)
    }

    // --- engine check BEFORE the request (FR-C2.4, T-055) ----------------------

    @Test
    fun `run without a source shows ENGINE_UNAVAILABLE and sends nothing`() = runTest {
        val (session, registry) = session(sourceNull = true)
        session.openInput("demo.org")

        session.run()

        assertEquals(ClocktableProblem.ENGINE_UNAVAILABLE, session.state.value.problem)
        assertEquals(ClocktablePhase.INPUT, session.state.value.phase)
        assertNull(registry.clocktable.value)
    }

    @Test
    fun `run with the Noop engine reports ENGINE_UNAVAILABLE after the request`() = runTest {
        // S-063: the engine is always on; a failed launch is reported by the
        // request itself (the source gates on readiness), not by a pre-check.
        val (session, registry) = session(engine = null)
        session.openInput(null)

        session.run()
        advanceUntilIdle()

        assertEquals(ClocktableProblem.ENGINE_UNAVAILABLE, session.state.value.problem)
        assertNull(registry.clocktable.value)
    }

    @Test
    fun `run with an unavailable engine shows ENGINE_UNAVAILABLE without a request`() = runTest {
        val engine = FakeEmacsEngine(initialAvailability = EngineAvailability.UNAVAILABLE)
        val (session, registry) = session(engine)
        session.openInput(null)

        session.run()

        assertEquals(ClocktableProblem.ENGINE_UNAVAILABLE, session.state.value.problem)
        assertEquals(ClocktablePhase.INPUT, session.state.value.phase)
        assertNull(registry.clocktable.value)
    }

    // --- success: the report lands in the buffer slot --------------------------

    @Test
    fun `run success fills the clocktable slot and navigates`() = runTest {
        val engine = FakeEmacsEngine()
        engine.enqueueSuccess(ClockTableResult("table text", truncated = true))
        var navigated = 0
        val (session, registry) = session(engine) { navigated++ }
        session.openInput("demo.org")

        session.run()

        val snapshot = registry.clocktable.value
        assertEquals("demo.org", snapshot?.scope)
        assertEquals("today", snapshot?.block)
        assertEquals("table text", snapshot?.table)
        assertEquals(true, snapshot?.truncated)
        assertEquals(BufferListModel.CLOCKTABLE_PATH, registry.state.value.entries.first().path)
        assertEquals(1, navigated)
        assertEquals(ClocktablePhase.IDLE, session.state.value.phase)
    }

    @Test
    fun `run with the ALL scope sends the wire keyword`() = runTest {
        val engine = FakeEmacsEngine()
        engine.enqueueSuccess(ClockTableResult("all table"))
        val (session, registry) = session(engine)
        session.openInput(null)
        session.selectBlock(ClocktableBlock.THISWEEK)

        session.run()

        assertEquals(ClockTableParams.SCOPE_ALL, registry.clocktable.value?.scope)
        assertEquals("thisweek", registry.clocktable.value?.block)
    }

    @Test
    fun `a second run replaces the report (US-88)`() = runTest {
        val engine = FakeEmacsEngine()
        engine.enqueueSuccess(ClockTableResult("first"))
        engine.enqueueSuccess(ClockTableResult("second"))
        val (session, registry) = session(engine)

        session.openInput("demo.org")
        session.run()
        session.openInput("demo.org")
        session.run()

        assertEquals("second", registry.clocktable.value?.table)
        assertEquals(
            1,
            registry.state.value.entries.count { it.path == BufferListModel.CLOCKTABLE_PATH },
        )
    }

    // --- failures keep the dialog open with a problem code (FR-C2.3) -----------

    @Test
    fun `run failure shows FAILED and keeps the previous report`() = runTest {
        val engine = FakeEmacsEngine()
        engine.enqueueSuccess(ClockTableResult("first"))
        engine.enqueueError(RpcError.of(EmacsErrorCode.INVALID_PARAMS, "no such file in mirror"))
        val (session, registry) = session(engine)
        session.openInput("demo.org")
        session.run()

        session.openInput("gone.org")
        session.run()

        assertEquals(ClocktableProblem.FAILED, session.state.value.problem)
        assertEquals(ClocktablePhase.INPUT, session.state.value.phase)
        assertEquals("first", registry.clocktable.value?.table)
    }

    @Test
    fun `run timeout shows TIMEOUT`() = runTest {
        val engine = FakeEmacsEngine()
        engine.enqueueTimeout()
        val (session, registry) = session(engine)
        session.openInput(null)

        session.run()

        assertEquals(ClocktableProblem.TIMEOUT, session.state.value.problem)
        assertNull(registry.clocktable.value)
    }

    @Test
    fun `run outside the INPUT phase is a no-op`() = runTest {
        val engine = FakeEmacsEngine()
        val (session, registry) = session(engine)

        session.run()

        assertEquals(ClocktablePhase.IDLE, session.state.value.phase)
        assertNull(registry.clocktable.value)
        assertFalse(session.state.value.phase == ClocktablePhase.RUNNING)
    }
}