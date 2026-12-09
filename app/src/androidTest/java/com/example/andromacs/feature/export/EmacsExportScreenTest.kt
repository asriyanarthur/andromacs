package com.example.andromacs.feature.export

import android.net.Uri
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.core.emacs.EmacsEngine
import com.example.andromacs.core.emacs.FakeEmacsEngine
import com.example.andromacs.core.emacs.NoopEmacsEngine
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented Emacs export tests (T-096, S-016 US-23, R-INSTR). A scripted
 * engine and an in-memory repository prove the dialog flow: engine-off
 * explanation (FR-7), format choice → «Emacs отвечает…» → SAF handoff, the txt
 * text preview, and that cancel/handoff delete the temp file (AC-3). The SAF
 * system dialog itself is exercised by the Maestro flow (88); here the result
 * is delivered to the ViewModel directly.
 */
@RunWith(AndroidJUnit4::class)
class EmacsExportScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun host(viewModel: EmacsExportViewModel) {
        composeRule.setContent {
            AndromacsTheme {
                val state by viewModel.state.collectAsState()
                EmacsExportDialogs(
                    state = state,
                    onChooseFormat = viewModel::choose,
                    onSaveText = viewModel::saveText,
                    onCancel = viewModel::cancel,
                    onDismiss = viewModel::dismiss,
                )
            }
        }
    }

    private fun viewModel(engine: EmacsEngine, repository: InMemoryExportRepository) =
        EmacsExportViewModel(
            repository = repository,
            engine = { engine },
            sourcePath = "demo.org",
        )

    @Test
    fun noopEngine_opensFormatChoice_thenReportsUnavailable() {
        // S-063 (T-349): the engine is always on; a failed launch is reported
        // by the export run itself, not by an "engine off" explanation.
        val repository = InMemoryExportRepository()
        // The run reports the engine as unavailable (a failed launch).
        repository.nextOutcome = EmacsExportOutcome.Unavailable
        val viewModel = viewModel(NoopEmacsEngine(), repository)
        host(viewModel)

        composeRule.runOnIdle { viewModel.start() }
        composeRule.onNodeWithTag("export-format-dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("export-engine-required").assertDoesNotExist()
        composeRule.onNodeWithTag("export-format-html").performClick()

        composeRule.waitUntil(5_000) { viewModel.state.value.phase == EmacsExportPhase.Error }
        composeRule.onNodeWithTag("export-error").assertIsDisplayed()
    }

    @Test
    fun htmlChoice_runsExport_thenSafHandoffCopiesAndDeletesTemp() {
        val repository = InMemoryExportRepository()
        val viewModel = viewModel(FakeEmacsEngine(), repository)
        host(viewModel)

        composeRule.runOnIdle { viewModel.start() }
        composeRule.onNodeWithTag("export-format-dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("export-format-html").performClick()

        composeRule.waitUntil(5_000) { viewModel.state.value.phase == EmacsExportPhase.AwaitingSaf }
        composeRule.onNodeWithTag("export-saf-dialog").assertIsDisplayed()
        val temp = viewModel.state.value.outputPath!!
        assertTrue(repository.files.containsKey(temp))
        assertEquals("demo.html", viewModel.state.value.displayName)

        // Deliver the SAF result (the system dialog created this document).
        val uri = Uri.parse("content://documents/demo.html")
        composeRule.runOnIdle { viewModel.onSafResult(uri) }
        composeRule.waitUntil(5_000) { viewModel.state.value.phase == EmacsExportPhase.Done }
        composeRule.onNodeWithTag("export-done").assertIsDisplayed()

        assertEquals(1, repository.copyCalls)
        assertEquals(uri, repository.copiedUri)
        // AC-3: temp deleted after the handoff.
        assertFalse(repository.files.containsKey(temp))
    }

    @Test
    fun txtChoice_showsTextThenSavesThroughSaf() {
        val repository = InMemoryExportRepository()
        val viewModel = viewModel(FakeEmacsEngine(), repository)
        host(viewModel)

        composeRule.runOnIdle { viewModel.start() }
        composeRule.onNodeWithTag("export-format-txt").performClick()

        composeRule.waitUntil(5_000) { viewModel.state.value.phase == EmacsExportPhase.TextReady }
        composeRule.onNodeWithTag("export-text-dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("export-text-content").assertIsDisplayed()
        assertEquals("exported txt", viewModel.state.value.text)

        composeRule.onNodeWithTag("export-text-save").performClick()
        composeRule.waitUntil(5_000) { viewModel.state.value.phase == EmacsExportPhase.AwaitingSaf }
        composeRule.onNodeWithTag("export-saf-dialog").assertIsDisplayed()
    }

    @Test
    fun cancellingTheSafDialog_deletesTempWithoutCopy() {
        val repository = InMemoryExportRepository()
        val viewModel = viewModel(FakeEmacsEngine(), repository)
        host(viewModel)

        composeRule.runOnIdle { viewModel.start() }
        composeRule.onNodeWithTag("export-format-html").performClick()
        composeRule.waitUntil(5_000) { viewModel.state.value.phase == EmacsExportPhase.AwaitingSaf }
        val temp = viewModel.state.value.outputPath!!

        composeRule.onNodeWithTag("export-saf-cancel").performClick()
        composeRule.waitUntil(5_000) { viewModel.state.value.phase == EmacsExportPhase.Idle }

        assertEquals(0, repository.copyCalls)
        assertFalse(repository.files.containsKey(temp))
    }

    @Test
    fun timeout_showsErrorAndAppStaysAlive() {
        val repository = InMemoryExportRepository().apply { nextOutcome = EmacsExportOutcome.Timeout }
        val viewModel = viewModel(FakeEmacsEngine(), repository)
        host(viewModel)

        composeRule.runOnIdle { viewModel.start() }
        composeRule.onNodeWithTag("export-format-html").performClick()
        composeRule.waitUntil(5_000) { viewModel.state.value.phase == EmacsExportPhase.Error }

        composeRule.onNodeWithTag("export-error").assertIsDisplayed()
        assertEquals(EmacsExportError.TIMEOUT, viewModel.state.value.error)
        composeRule.onNodeWithTag("export-error-ok").performClick()
        composeRule.waitUntil(5_000) { viewModel.state.value.phase == EmacsExportPhase.Idle }
    }

    /** In-memory mirror/SAF stand-in recording the temp-file lifecycle. */
    private class InMemoryExportRepository : EmacsExportRepository {
        val files = mutableMapOf<String, ByteArray>()
        var nextOutcome: EmacsExportOutcome? = null
        var exportCalls = 0
        var copyCalls = 0
        var copiedUri: Uri? = null

        override suspend fun export(relativePath: String, format: String): EmacsExportOutcome {
            exportCalls++
            nextOutcome?.let { return it }
            val path = ".exports/export-instr.$format"
            files[path] = "exported $format".toByteArray()
            return EmacsExportOutcome.Exported(path)
        }

        override suspend fun readExport(outputPath: String): ByteArray? = files[outputPath]

        override suspend fun deleteExport(outputPath: String) {
            files.remove(outputPath)
        }

        override suspend fun copyToDocument(outputPath: String, uri: Uri): Boolean {
            copyCalls++
            copiedUri = uri
            return files.containsKey(outputPath)
        }
    }
}
