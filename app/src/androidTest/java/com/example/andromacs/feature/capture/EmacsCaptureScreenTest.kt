package com.example.andromacs.feature.capture

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.core.editor.CaptureFormat
import com.example.andromacs.core.emacs.CaptureRenderResult
import com.example.andromacs.core.emacs.EmacsCaptureSource
import com.example.andromacs.core.emacs.FakeEmacsEngine
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.CaptureOutcome
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.ui.theme.AndromacsTheme
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented Emacs capture tests (T-094, S-016 TC-6). A scripted engine and
 * an in-memory "file" prove that cancelling the preview writes nothing and that
 * confirming applies the proposal. Runs on a device/emulator (R-INSTR).
 */
@RunWith(AndroidJUnit4::class)
class EmacsCaptureScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun tc6_previewThenCancel_fileIsByteUnchanged() {
        val engine = FakeEmacsEngine().apply {
            enqueueSuccess(CaptureRenderResult("* New\n", 2))
        }
        val writer = InMemoryWriter()
        val viewModel = EmacsCaptureViewModel(
            source = EmacsCaptureSource(engine = { engine }),
            writer = writer,
            ioDispatcher = Dispatchers.IO,
        )
        composeRule.setContent {
            AndromacsTheme {
                val state by viewModel.state.collectAsState()
                EmacsCaptureScreen(
                    state = state,
                    onRender = viewModel::render,
                    onWrite = viewModel::write,
                    onCancelPreview = viewModel::cancelPreview,
                )
            }
        }

        // Default template "%t" and target inbox.org are already renderable.
        composeRule.onNodeWithTag("emacs-capture-render").performClick()
        composeRule.waitUntil(5_000) { viewModel.state.value.preview != null }
        composeRule.onNodeWithTag("emacs-capture-preview").assertIsDisplayed()

        composeRule.onNodeWithTag("emacs-capture-cancel").performClick()
        composeRule.waitUntil(5_000) { viewModel.state.value.preview == null }

        assertEquals(0, writer.writeCalls)
        assertArrayEquals(writer.original, writer.fileBytes)
    }

    @Test
    fun previewThenWrite_appliesTheProposal() {
        val engine = FakeEmacsEngine().apply {
            enqueueSuccess(CaptureRenderResult("* New\n", 2))
        }
        val writer = InMemoryWriter()
        val viewModel = EmacsCaptureViewModel(
            source = EmacsCaptureSource(engine = { engine }),
            writer = writer,
            ioDispatcher = Dispatchers.IO,
        )
        composeRule.setContent {
            AndromacsTheme {
                val state by viewModel.state.collectAsState()
                EmacsCaptureScreen(
                    state = state,
                    onRender = viewModel::render,
                    onWrite = viewModel::write,
                    onCancelPreview = viewModel::cancelPreview,
                )
            }
        }

        composeRule.onNodeWithTag("emacs-capture-render").performClick()
        composeRule.waitUntil(5_000) { viewModel.state.value.preview != null }
        composeRule.onNodeWithTag("emacs-capture-write").performClick()
        composeRule.waitUntil(5_000) { viewModel.state.value.completed != null }

        assertEquals(1, writer.writeCalls)
        assertNotNull(viewModel.state.value.completed)
        assertEquals("* A\nbody\n* New\n", writer.fileBytes.toString(Charsets.UTF_8))
    }

    /** In-memory "file" modeling the save pipeline's CAS re-check. */
    private class InMemoryWriter : EmacsCaptureWriter {
        val original: ByteArray = "* A\nbody\n".toByteArray()
        var fileBytes: ByteArray = original.copyOf()
        private var revision: Long = 5
        private var hash: String = FileFingerprint.of(fileBytes).sha256Hex
        var writeCalls: Int = 0
            private set

        override suspend fun targetState(relativePath: String): EmacsCaptureTarget =
            EmacsCaptureTarget(revision, hash)

        override suspend fun captureEmacs(
            targetPath: String,
            insert: String,
            line: Int,
            expectedRevision: Long,
            expectedHash: String,
        ): CaptureOutcome {
            writeCalls++
            if (expectedRevision != revision || !expectedHash.equals(hash, ignoreCase = true)) {
                return CaptureOutcome.Error(SaveErrorCode.CONFLICT, "stale")
            }
            val newBytes = CaptureFormat.insertAtLine(fileBytes, line, insert)
            fileBytes = newBytes
            revision += 1
            hash = FileFingerprint.of(newBytes).sha256Hex
            return CaptureOutcome.Appended(
                SaveSuccess(targetPath, FileFingerprint.of(newBytes), revision, usedFallback = false),
            )
        }
    }
}
