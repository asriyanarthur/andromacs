package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.feature.links.IdLinkRepository
import com.example.andromacs.feature.links.IdResolution
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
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
 * T-388 (S-066 FR-6): `org-open-at-point` resolves the link under the point
 * of the LIVE buffer — unsaved edits included — and never edits it: the
 * command is no dirty change and no undo step.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelOpenAtPointTest {

    private val mainDispatcher = StandardTestDispatcher()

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

    private val ID = "11111111-1111-1111-1111-111111111111"

    private val text = "#+TITLE: Demo\n" +
        "* Alpha\n" +
        "See [[*Gamma]], [[*gamma]], [[*Nope]] and [[file:links.org::5]].\n" +
        "** Beta\n" +
        "id [[id:$ID]] ext [[https://example.com/x][site]] bad [[ ]] escape [[file:../escape.org]]\n" +
        "other [[file:notes/other.org::12]] own [[file:links.org::*Beta]] " +
        "heading [[file:notes/other.org::*Beta]] missing [[file:notes/other.org::*Nope]]\n" +
        "* Gamma\n" +
        "body\n"

    /** 0-based line of the (first) marker, and the offset of a marker in the text. */
    private fun lineOf(marker: String): Int = text.substring(0, text.indexOf(marker)).count { it == '\n' }
    private fun inLink(link: String): Int = text.indexOf(link) + 3

    private class FakeRepository(
        private val text: String,
        private val otherFiles: Map<String, String> = emptyMap(),
        private val gatePath: String? = null,
        private val loadGate: CompletableDeferred<Unit>? = null,
    ) : EditorDocumentRepository {
        override suspend fun load(relativePath: String): EditorLoadResult {
            if (relativePath == gatePath) loadGate?.await()
            return when {
                relativePath == "links.org" -> EditorLoadResult.Loaded(EditorBuffer.fromText(text))
                relativePath in otherFiles -> EditorLoadResult.Loaded(EditorBuffer.fromText(otherFiles.getValue(relativePath)))
                else -> EditorLoadResult.Failure(EditorErrorReason.NOT_IN_MIRROR)
            }
        }

        override suspend fun revision(relativePath: String): Long? = 7L
    }

    private class FakeSaveRepository : EditorSaveRepository {
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome =
            SaveOutcome.Saved(SaveSuccess(relativePath, FileFingerprint.of(bytes), 8L, false))
    }

    private class FakeIdRepository(
        private val answer: IdResolution,
        private val gate: CompletableDeferred<Unit>? = null,
    ) : IdLinkRepository {
        var asked: String? = null

        override suspend fun resolve(id: String): IdResolution {
            gate?.await()
            asked = id
            return answer
        }
    }

    private fun TestScope.loaded(
        idRepository: IdLinkRepository? = null,
        otherFiles: Map<String, String> = emptyMap(),
        gatePath: String? = null,
        loadGate: CompletableDeferred<Unit>? = null,
    ): EditorViewModel {
        val viewModel = EditorViewModel(
            relativePath = "links.org",
            repository = FakeRepository(text, otherFiles, gatePath, loadGate),
            saveRepository = FakeSaveRepository(),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            idLinkRepository = idRepository,
        )
        viewModel.load()
        advanceUntilIdle()
        return viewModel
    }

    private suspend fun TestScope.resolve(viewModel: EditorViewModel, link: String) =
        viewModel.resolveOpenAtPoint(inLink(link))

    @Test
    fun internalLinkNamesAHeadlineOfTheLiveBuffer() = runTest {
        val viewModel = loaded()
        val gamma = lineOf("* Gamma")

        assertEquals(OrgOpenTarget.Local(gamma), resolve(viewModel, "[[*Gamma]]"))
        // No exact title: the first headline ignoring case.
        assertEquals(OrgOpenTarget.Local(gamma), resolve(viewModel, "[[*gamma]]"))
        // A headline the file does not have is reported, never opened elsewhere.
        assertEquals(OrgOpenTarget.HeadingNotFound, resolve(viewModel, "[[*Nope]]"))
        assertFalse(viewModel.isDirty)
        assertFalse(viewModel.historyState.value.canUndo)
    }

    @Test
    fun fileLinksOfThisBufferAreLocalJumps() = runTest {
        val viewModel = loaded()

        // Org line numbers are 1-based.
        assertEquals(OrgOpenTarget.Local(4), resolve(viewModel, "[[file:links.org::5]]"))
        assertEquals(OrgOpenTarget.Local(3), resolve(viewModel, "[[file:links.org::*Beta]]"))
    }

    @Test
    fun fileLinkToAnotherFileCarriesItsPathAndLine() = runTest {
        val viewModel = loaded()

        assertEquals(OrgOpenTarget.File("notes/other.org", 11), resolve(viewModel, "[[file:notes/other.org::12]]"))
    }

    @Test
    fun fileLinkToAnotherFileResolvesItsHeadingAndRejectsAMissingOne() = runTest {
        val viewModel = loaded(
            otherFiles = mapOf("notes/other.org" to "* Root\nroot body\n** Beta\n"),
        )

        assertEquals(OrgOpenTarget.File("notes/other.org", 2), resolve(viewModel, "[[file:notes/other.org::*Beta]]"))
        assertEquals(OrgOpenTarget.HeadingNotFound, resolve(viewModel, "[[file:notes/other.org::*Nope]]"))
        assertFalse(viewModel.isDirty)
    }

    @Test
    fun otherFileHeadingAnswerFromAnOlderBufferDoesNotNavigate() = runTest {
        val gate = CompletableDeferred<Unit>()
        val viewModel = loaded(
            otherFiles = mapOf("notes/other.org" to "* Root\nroot body\n** Beta\n"),
            gatePath = "notes/other.org",
            loadGate = gate,
        )
        var answer: OrgOpenTarget? = null
        val command = launch {
            answer = resolve(viewModel, "[[file:notes/other.org::*Beta]]")
        }
        runCurrent()
        assertTrue(viewModel.mxInsertText(viewModel.buffer().editableText().length, "new edit\n"))
        gate.complete(Unit)
        advanceUntilIdle()
        command.join()

        assertEquals(OrgOpenTarget.HeadingNotFound, answer)
    }

    @Test
    fun idAnswerFromAnOlderBufferIsRejected() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repository = FakeIdRepository(
            IdResolution.Found("links.org", lineOf("* Alpha")),
            gate,
        )
        val viewModel = loaded(repository)
        var answer: OrgOpenTarget? = null
        val command = launch { answer = resolve(viewModel, "[[id:$ID]]") }
        runCurrent()
        assertTrue(viewModel.mxInsertText(viewModel.buffer().editableText().length, "new edit\n"))
        gate.complete(Unit)
        advanceUntilIdle()
        command.join()

        assertEquals(OrgOpenTarget.IdNotFound, answer)
    }

    @Test
    fun idLinkIsResolvedThroughTheIndex() = runTest {
        val gamma = lineOf("* Gamma")
        val inThisFile = FakeIdRepository(IdResolution.Found("links.org", gamma))
        assertEquals(OrgOpenTarget.Local(gamma), resolve(loaded(inThisFile), "[[id:$ID]]"))
        assertEquals(ID, inThisFile.asked)

        assertEquals(
            OrgOpenTarget.File("notes/other.org", 2),
            resolve(loaded(FakeIdRepository(IdResolution.Found("notes/other.org", 2))), "[[id:$ID]]"),
        )
        // Unknown id or a stale index, and no index at all (direct calls).
        assertEquals(OrgOpenTarget.IdNotFound, resolve(loaded(FakeIdRepository(IdResolution.NotFound)), "[[id:$ID]]"))
        assertEquals(OrgOpenTarget.IdNotFound, resolve(loaded(), "[[id:$ID]]"))
    }

    @Test
    fun externalLinkIsReportedWithItsAddressNeverOpened() = runTest {
        val viewModel = loaded()

        assertEquals(OrgOpenTarget.External("https://example.com/x"), resolve(viewModel, "[[https://example.com/x][site]]"))
    }

    @Test
    fun brokenLinksAndPlainTextAreReportedNotOpened() = runTest {
        val viewModel = loaded()

        assertEquals(OrgOpenTarget.Invalid, resolve(viewModel, "[[ ]]"))
        assertEquals(OrgOpenTarget.Invalid, resolve(viewModel, "[[file:../escape.org]]"))
        // A caret outside every link: no link, also on a headline line.
        assertEquals(OrgOpenTarget.NoLink, viewModel.resolveOpenAtPoint(text.indexOf("See ")))
        assertEquals(OrgOpenTarget.NoLink, viewModel.resolveOpenAtPoint(text.indexOf("* Alpha") + 2))
        // Nothing loaded: nothing to resolve.
        val empty = EditorViewModel("links.org", FakeRepository(text), FakeSaveRepository())
        assertEquals(OrgOpenTarget.Invalid, empty.resolveOpenAtPoint(0))
    }

    @Test
    fun thePointSeesUnsavedEditsAndTheCommandEditsNothing() = runTest {
        val viewModel = loaded()
        // An unsaved line with a link nobody saved yet.
        val end = text.length
        assertTrue(viewModel.mxInsertText(end, "added [[*Alpha]] here\n"))
        val dirtyText = viewModel.buffer().editableText().toString()
        val added = dirtyText.indexOf("added [[*Alpha]] here") + "added [[".length

        assertEquals(OrgOpenTarget.Local(lineOf("* Alpha")), viewModel.resolveOpenAtPoint(added))
        assertTrue(viewModel.isDirty)
        assertTrue(viewModel.historyState.value.canUndo)
        // The resolution itself changed nothing: one undo returns the saved text.
        assertTrue(viewModel.undo())
        assertEquals(text, viewModel.buffer().editableText().toString())
        assertFalse(viewModel.isDirty)
    }

    private fun EditorViewModel.buffer() = (state.value as EditorState.Loaded).buffer
}
