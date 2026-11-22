package com.example.andromacs.core.emacs

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * `export/run` source mapping (T-096, S-016 US-23): success / timeout /
 * unavailable / failure with a scripted fake engine. No CAS outcome exists —
 * the source file is only read (ADR-0023 §3).
 */
class EmacsExportSourceTest {

    private val params = ExportRunParams(
        path = "demo.org",
        format = EmacsExportPath.FORMAT_HTML,
        outputPath = ".exports/export-test.html",
    )

    @Test
    fun `success maps to Exported with the temp path`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueSuccess(ExportRunResult(".exports/export-test.html"))
        val source = EmacsExportSource(engine = { engine })

        val exported = assertIs<EmacsExportRun.Exported>(source.export(params))
        assertEquals(".exports/export-test.html", exported.outputPath)
    }

    @Test
    fun `timeout maps to Timeout`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueTimeout()
        val source = EmacsExportSource(engine = { engine })

        assertEquals(EmacsExportRun.Timeout, source.export(params))
    }

    @Test
    fun `unavailable engine short-circuits without a request`() = runBlocking {
        val engine = FakeEmacsEngine(initialAvailability = EngineAvailability.UNAVAILABLE)
        val source = EmacsExportSource(engine = { engine })

        assertEquals(EmacsExportRun.Unavailable, source.export(params))
    }

    @Test
    fun `crashed call maps to Unavailable`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueUnavailable()
        val source = EmacsExportSource(engine = { engine })

        assertEquals(EmacsExportRun.Unavailable, source.export(params))
    }

    @Test
    fun `path refusal maps to Failed with the message`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueError(RpcError.of(EmacsErrorCode.PATH, "output file already exists"))
        val source = EmacsExportSource(engine = { engine })

        val failed = assertIs<EmacsExportRun.Failed>(source.export(params))
        assertEquals("output file already exists", failed.reason)
    }

    @Test
    fun `invalid format refusal maps to Failed`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueError(
            RpcError.of(EmacsErrorCode.INVALID_PARAMS, "format must be html or txt"),
        )
        val source = EmacsExportSource(engine = { engine })

        val failed = assertIs<EmacsExportRun.Failed>(source.export(params))
        assertEquals("format must be html or txt", failed.reason)
    }
}
