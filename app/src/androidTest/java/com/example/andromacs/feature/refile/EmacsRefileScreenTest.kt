package com.example.andromacs.feature.refile

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.core.editor.RefilePlanFormat
import com.example.andromacs.core.emacs.EmacsRefileSource
import com.example.andromacs.core.emacs.FakeEmacsEngine
import com.example.andromacs.core.emacs.RefilePlanResult
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.RefileCommitOutcome
import com.example.andromacs.core.io.save.SaveConflict
import com.example.andromacs.core.io.save.SavePreflight
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.ui.theme.AndromacsTheme
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented Emacs refile tests (T-095, S-016 US-22). A scripted engine and
 * in-memory "files" prove that cancelling the two-file preview writes nothing
 * and that confirming applies the plan to both files. Runs on a device/emulator
 * (R-INSTR).
 */
@RunWith(AndroidJUnit4::class)
class EmacsRefileScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val plan = RefilePlanResult(3, 6, 3, "** Moved\nmoved body\n\n")

    @Test
    fun previewThenCancel_bothFilesAreByteUnchanged() {
        val engine = FakeEmacsEngine().apply { enqueueSuccess(plan) }
        val writer = InMemoryRefileWriter()
        val viewModel = viewModel(engine, writer)
        composeRule.setContent {
            AndromacsTheme {
                val state by viewModel.state.collectAsState()
                RefileScreen(
                    state = state,
                    sourcePath = "source.org",
                    emacsModeAvailable = true,
                    emacsMode = true,
                    onWriteEmacs = viewModel::writeEmacs,
                    onCancelPreview = viewModel::cancelPreview,
                )
            }
        }

        composeRule.runOnIdle {
            viewModel.selectFile("target.org")
            viewModel.selectHeadline(Headline(level = 1, title = "Target", startLine = 0, endLine = 3))
            viewModel.planEmacs()
        }
        composeRule.waitUntil(5_000) { viewModel.state.value.preview != null }
        composeRule.onNodeWithTag("refile-emacs-preview-source").assertIsDisplayed()
        composeRule.onNodeWithTag("refile-emacs-preview-target").assertIsDisplayed()

        composeRule.onNodeWithTag("refile-emacs-cancel").performClick()
        composeRule.waitUntil(5_000) { viewModel.state.value.preview == null }

        assertEquals(0, writer.writeCalls)
        assertArrayEquals(writer.sourceOriginal, writer.sourceBytes)
        assertArrayEquals(writer.targetOriginal, writer.targetBytes)
    }

    @Test
    fun previewThenWrite_appliesThePlanToBothFiles() {
        val engine = FakeEmacsEngine().apply { enqueueSuccess(plan) }
        val writer = InMemoryRefileWriter()
        val viewModel = viewModel(engine, writer)
        composeRule.setContent {
            AndromacsTheme {
                val state by viewModel.state.collectAsState()
                RefileScreen(
                    state = state,
                    sourcePath = "source.org",
                    emacsModeAvailable = true,
                    emacsMode = true,
                    onWriteEmacs = viewModel::writeEmacs,
                    onCancelPreview = viewModel::cancelPreview,
                )
            }
        }

        composeRule.runOnIdle {
            viewModel.selectFile("target.org")
            viewModel.selectHeadline(Headline(level = 1, title = "Target", startLine = 0, endLine = 3))
            viewModel.planEmacs()
        }
        composeRule.waitUntil(5_000) { viewModel.state.value.preview != null }
        composeRule.onNodeWithTag("refile-emacs-write").performClick()
        composeRule.waitUntil(5_000) { viewModel.state.value.moved }

        assertEquals(1, writer.writeCalls)
        assertTrue(viewModel.state.value.moved)
        assertEquals(
            "* Keep\nkeep body\n\n* Tail\ntail body\n",
            writer.sourceBytes.toString(Charsets.UTF_8),
        )
        assertEquals(
            "* Target\nbody\n\n** Moved\nmoved body\n\n* Sibling\nsibling body\n",
            writer.targetBytes.toString(Charsets.UTF_8),
        )
    }

    private fun viewModel(engine: FakeEmacsEngine, writer: InMemoryRefileWriter) = RefileViewModel(
        repository = object : RefileRepository {
            override suspend fun listFiles(): List<String> = listOf("source.org", "target.org")
            override suspend fun loadOutline(relativePath: String): OrgDocument = OrgDocument(
                path = relativePath,
                lines = 5,
                roots = listOf(Headline(level = 1, title = "Target", startLine = 0, endLine = 3)),
            )
            override suspend fun refile(source: RefileSource, target: RefileTarget): RefileOutcome =
                RefileOutcome.Moved
        },
        sourcePath = "source.org",
        sourceStartLine = 3,
        emacsSource = EmacsRefileSource(engine = { engine }),
        emacsWriter = writer,
        ioDispatcher = Dispatchers.IO,
    )

    /** In-memory two-file writer modeling the pipeline's CAS re-check. */
    private class InMemoryRefileWriter : EmacsRefileWriter {
        val sourceOriginal: ByteArray =
            "* Keep\nkeep body\n\n* Moved\nmoved body\n\n* Tail\ntail body\n".toByteArray()
        val targetOriginal: ByteArray = "* Target\nbody\n\n* Sibling\nsibling body\n".toByteArray()
        var sourceBytes: ByteArray = sourceOriginal.copyOf()
        var targetBytes: ByteArray = targetOriginal.copyOf()
        private var sourceRevision: Long = 5
        private var targetRevision: Long = 5
        private var sourceHash: String = FileFingerprint.of(sourceBytes).sha256Hex
        private var targetHash: String = FileFingerprint.of(targetBytes).sha256Hex
        var writeCalls: Int = 0
            private set

        override suspend fun fileState(relativePath: String): EmacsRefileFileState? =
            when (relativePath) {
                "source.org" -> EmacsRefileFileState(sourceRevision, sourceHash)
                "target.org" -> EmacsRefileFileState(targetRevision, targetHash)
                else -> null
            }

        override suspend fun readMirrorFile(relativePath: String): ByteArray? = when (relativePath) {
            "source.org" -> sourceBytes
            "target.org" -> targetBytes
            else -> null
        }

        override suspend fun refileEmacs(request: EmacsRefileWriteRequest): RefileCommitOutcome {
            writeCalls++
            if (request.sourceRevision != sourceRevision ||
                !request.sourceHash.equals(sourceHash, ignoreCase = true) ||
                request.targetRevision != targetRevision ||
                !request.targetHash.equals(targetHash, ignoreCase = true)
            ) {
                return RefileCommitOutcome.Rejected(
                    relativePath = request.sourcePath,
                    reason = SavePreflight.Conflict(
                        SaveConflict(request.sourcePath, null, FileFingerprint.of(sourceBytes)),
                    ),
                )
            }
            val applied = RefilePlanFormat.apply(
                sourceBytes, targetBytes,
                request.rangeStart, request.rangeEnd, request.targetLine, request.text,
            )
            sourceBytes = applied.source
            targetBytes = applied.target
            sourceRevision += 1
            targetRevision += 1
            sourceHash = FileFingerprint.of(sourceBytes).sha256Hex
            targetHash = FileFingerprint.of(targetBytes).sha256Hex
            return RefileCommitOutcome.Committed
        }
    }
}