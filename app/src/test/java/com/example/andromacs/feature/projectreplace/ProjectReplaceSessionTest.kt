package com.example.andromacs.feature.projectreplace

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.ReplaceEngine
import com.example.andromacs.core.io.ContentSearchHit
import com.example.andromacs.core.io.ContentSearchScanResult
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveConflict
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.parser.SearchMode
import com.example.andromacs.core.parser.SearchQuery
import com.example.andromacs.feature.editor.EditorDocumentRepository
import com.example.andromacs.feature.editor.EditorLoadResult
import com.example.andromacs.feature.editor.EditorSaveRepository
import com.example.andromacs.feature.editor.EditorState
import com.example.andromacs.feature.editor.EditorViewModel
import com.example.andromacs.feature.editor.ReplaceStartResult
import com.example.andromacs.feature.search.ContentSearchOutcome
import com.example.andromacs.feature.search.ContentSearchRepository
import java.util.regex.Pattern
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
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
 * JVM tests of the project-replace session (S-044 FR-R2, T-257): dry-run
 * validation/limits, the file-by-file traversal with per-match confirmation,
 * saves through the EXISTING save pipeline (fake CAS), conflict skip with a
 * note, «стоп» keeps the applied, «все в файле» advances to the next file.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProjectReplaceSessionTest {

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

    private class FakeSearch(
        private val result: ContentSearchScanResult = ContentSearchScanResult(),
    ) : ContentSearchRepository {
        val queries = mutableListOf<SearchQuery>()
        override suspend fun scan(query: SearchQuery, currentFile: String?): ContentSearchOutcome {
            queries += query
            return ContentSearchOutcome.Success(result)
        }
    }

    private class FakeEditorRepository(private val text: String) : EditorDocumentRepository {
        override suspend fun load(relativePath: String): EditorLoadResult =
            EditorLoadResult.Loaded(EditorBuffer.fromText(text))

        override suspend fun revision(relativePath: String): Long? = 5L
    }

    private class FakeSaveRepository : EditorSaveRepository {
        val saved = mutableListOf<Pair<String, ByteArray>>()
        val conflictPaths = mutableSetOf<String>()
        val errorPaths = mutableSetOf<String>()
        var saveDelayMs = 0L

        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome {
            if (saveDelayMs > 0) kotlinx.coroutines.delay(saveDelayMs)
            if (relativePath in conflictPaths) {
                return SaveOutcome.Conflict(
                    SaveConflict(relativePath, null, FileFingerprint.of(bytes)),
                )
            }
            if (relativePath in errorPaths) {
                return SaveOutcome.Error(SaveErrorCode.PROVIDER_ERROR, "boom")
            }
            saved += relativePath to bytes
            return SaveOutcome.Saved(
                SaveSuccess(relativePath, FileFingerprint.of(bytes), revision = 6L, usedFallback = false),
            )
        }
    }

    private fun hit(path: String, line: Int, text: String) =
        ContentSearchHit(filePath = path, startLine = line, text = text, spans = emptyList())

    private class Fixture(
        val scope: TestScope,
        val texts: Map<String, String>,
        val hits: List<ContentSearchHit>,
        val truncated: Boolean = false,
    ) {
        val search = FakeSearch(
            ContentSearchScanResult(hits = hits, truncated = truncated, filesScanned = 9),
        )
        val save = FakeSaveRepository()
        // Production scope is Main.immediate (eager); the test mirror is an
        // unconfined dispatcher on the shared test scheduler.
        val session = ProjectReplaceSession(
            kotlinx.coroutines.CoroutineScope(UnconfinedTestDispatcher(scope.testScheduler)),
            search,
        )
        val navigated = mutableListOf<Pair<String, Int>>()
        val vms = mutableMapOf<String, EditorViewModel>()

        init {
            session.navigate = { path, line -> navigated += path to line }
        }

        fun vm(path: String): EditorViewModel = vms.getOrPut(path) {
            EditorViewModel(
                relativePath = path,
                repository = FakeEditorRepository(texts.getValue(path)),
                saveRepository = save,
                ioDispatcher = UnconfinedTestDispatcher(scope.testScheduler),
            ).also { vm ->
                vm.load()
                scope.advanceUntilIdle()
            }
        }

        /** The editor route reports the VM of the file the traversal opened. */
        fun openCurrent() {
            val path = session.state.value.currentPath ?: return
            session.onEditorReady(path, vm(path))
            scope.advanceUntilIdle()
        }

        fun bufferText(path: String): String =
            (vm(path).state.value as EditorState.Loaded).buffer.text()

        fun run(pattern: String, replacement: String, regex: Boolean = false) {
            session.openInput(regex)
            session.run(pattern, replacement)
            scope.advanceUntilIdle()
        }

        fun start(pattern: String, replacement: String, regex: Boolean = false) {
            run(pattern, replacement, regex)
            session.startTraversal()
            scope.advanceUntilIdle()
            openCurrent()
        }
    }

    private fun TestScope.fixture(
        texts: Map<String, String>,
        hits: List<ContentSearchHit>,
        truncated: Boolean = false,
    ) = Fixture(this, texts, hits, truncated)

    // --- dry-run validation (edge cases S-044 §7) ---------------------------

    @Test
    fun `empty pattern is rejected before the scan`() = runTest {
        val f = fixture(mapOf("a.org" to "x\n"), listOf(hit("a.org", 0, "x")))
        f.run("", "y")
        assertEquals(ProjectReplacePhase.INPUT, f.session.state.value.phase)
        assertEquals(
            ReplaceEngine.InvalidReason.EMPTY_PATTERN,
            f.session.state.value.inputError?.reason,
        )
        assertTrue(f.search.queries.isEmpty())
    }

    @Test
    fun `bad regex is rejected before the scan`() = runTest {
        val f = fixture(mapOf("a.org" to "x\n"), listOf(hit("a.org", 0, "x")))
        f.run("[unclosed", "y", regex = true)
        assertEquals(ProjectReplacePhase.INPUT, f.session.state.value.phase)
        assertEquals(
            ReplaceEngine.InvalidReason.BAD_REGEX,
            f.session.state.value.inputError?.reason,
        )
        assertTrue(f.search.queries.isEmpty())
    }

    @Test
    fun `bad replacement is reported before the traversal`() = runTest {
        val f = fixture(mapOf("a.org" to "ab\n"), listOf(hit("a.org", 0, "ab")))
        // $2 without a second group: the expansion pre-check on the first hit
        // line fails BEFORE any file opens.
        f.run("(a)(b)", "$3", regex = true)
        assertEquals(ProjectReplacePhase.INPUT, f.session.state.value.phase)
        assertEquals(
            ReplaceEngine.InvalidReason.BAD_REPLACEMENT,
            f.session.state.value.inputError?.reason,
        )
        assertTrue(f.navigated.isEmpty())
    }

    @Test
    fun `no hits keeps the input dialog with the message`() = runTest {
        val f = fixture(mapOf("a.org" to "x\n"), emptyList())
        f.run("absent", "y")
        assertEquals(ProjectReplacePhase.INPUT, f.session.state.value.phase)
        assertTrue(f.session.state.value.noMatches)
        assertNull(f.session.state.value.plan)
    }

    @Test
    fun `literal dry-run query is quoted and the plan is honest`() = runTest {
        val f = fixture(
            mapOf("a.org" to "x\n", "b.org" to "x\n"),
            listOf(hit("a.org", 0, "x"), hit("b.org", 0, "x")),
            truncated = true,
        )
        f.run("x", "y")
        assertEquals(SearchMode.REGEX, f.search.queries.single().mode)
        assertEquals(Pattern.quote("x"), f.search.queries.single().pattern)
        val state = f.session.state.value
        assertEquals(ProjectReplacePhase.PREVIEW, state.phase)
        assertEquals(2, state.plan?.files?.size)
        assertEquals(true, state.plan?.truncated)
    }

    // --- traversal (FR-R2.2/FR-R2.3/FR-R2.4) --------------------------------

    @Test
    fun `confirm walks file by file and saves every replacement`() = runTest {
        val f = fixture(
            mapOf("a.org" to "x x\n", "b.org" to "x\n"),
            listOf(hit("a.org", 0, "x x"), hit("b.org", 0, "x")),
        )
        f.start("x", "y")
        assertEquals(listOf("a.org" to 0), f.navigated)
        assertEquals(ProjectReplacePhase.TRAVERSING, f.session.state.value.phase)

        f.session.confirm()
        advanceUntilIdle()
        assertEquals("y x\n", f.bufferText("a.org"))
        assertEquals(1, f.save.saved.size)
        assertEquals("a.org", f.save.saved[0].first)
        assertEquals("y x\n", String(f.save.saved[0].second))
        assertEquals(1, f.session.state.value.replacedTotal)
        // The second match of a.org is still pending — no navigation yet.
        assertEquals(1, f.navigated.size)

        f.session.confirm()
        advanceUntilIdle()
        assertEquals("y y\n", f.bufferText("a.org"))
        // a.org exhausted → the traversal opens b.org on its hit line.
        assertEquals(listOf("a.org" to 0, "b.org" to 0), f.navigated)
        f.openCurrent()

        f.session.confirm()
        advanceUntilIdle()
        assertEquals("y\n", f.bufferText("b.org"))
        assertEquals(ProjectReplacePhase.DONE, f.session.state.value.phase)
        assertEquals(3, f.session.state.value.replacedTotal)
        assertEquals(3, f.save.saved.size)
        assertTrue(f.session.state.value.skippedFiles.isEmpty())
    }

    @Test
    fun `literal replacement keeps dollar and backslash literal`() = runTest {
        val f = fixture(mapOf("a.org" to "x\n"), listOf(hit("a.org", 0, "x")))
        f.start("x", "$1\\")
        f.session.confirm()
        advanceUntilIdle()
        assertEquals("$1\\\n", f.bufferText("a.org"))
        assertEquals(ProjectReplacePhase.DONE, f.session.state.value.phase)
    }

    @Test
    fun `regex replacement expands groups`() = runTest {
        val f = fixture(mapOf("a.org" to "ab\n"), listOf(hit("a.org", 0, "ab")))
        f.start("(a)(b)", "$2$1", regex = true)
        f.session.confirm()
        advanceUntilIdle()
        assertEquals("ba\n", f.bufferText("a.org"))
        assertEquals(ProjectReplacePhase.DONE, f.session.state.value.phase)
    }

    @Test
    fun `cas conflict skips the file with a note and the walk continues`() = runTest {
        val f = fixture(
            mapOf("a.org" to "x x\n", "b.org" to "x\n"),
            listOf(hit("a.org", 0, "x x"), hit("b.org", 0, "x")),
        )
        f.save.conflictPaths += "a.org"
        f.start("x", "y")

        f.session.confirm()
        advanceUntilIdle()
        // The match was reverted (one undo step) — the buffer is untouched.
        assertEquals("x x\n", f.bufferText("a.org"))
        assertTrue(f.save.saved.none { it.first == "a.org" })
        // The file is skipped WITH a note; the traversal continues to b.org.
        assertEquals(
            listOf(ProjectReplaceSkip("a.org", "conflict")),
            f.session.state.value.skippedFiles,
        )
        assertEquals(listOf("a.org" to 0, "b.org" to 0), f.navigated)
        f.openCurrent()

        f.session.confirm()
        advanceUntilIdle()
        assertEquals("y\n", f.bufferText("b.org"))
        assertEquals(ProjectReplacePhase.DONE, f.session.state.value.phase)
        assertEquals(1, f.session.state.value.replacedTotal)
    }

    @Test
    fun `write error skips the file with a note`() = runTest {
        val f = fixture(
            mapOf("a.org" to "x\n", "b.org" to "x\n"),
            listOf(hit("a.org", 0, "x"), hit("b.org", 0, "x")),
        )
        f.save.errorPaths += "a.org"
        f.start("x", "y")
        f.session.confirm()
        advanceUntilIdle()
        assertEquals(
            listOf(ProjectReplaceSkip("a.org", "error")),
            f.session.state.value.skippedFiles,
        )
        assertEquals("b.org", f.session.state.value.currentPath)
    }

    @Test
    fun `stop keeps and saves the applied replacements`() = runTest {
        val f = fixture(
            mapOf("a.org" to "x x\n", "b.org" to "x\n"),
            listOf(hit("a.org", 0, "x x"), hit("b.org", 0, "x")),
        )
        f.start("x", "y")
        f.session.confirm()
        advanceUntilIdle()
        f.session.stop()
        advanceUntilIdle()
        assertEquals(ProjectReplacePhase.DONE, f.session.state.value.phase)
        assertEquals(1, f.session.state.value.replacedTotal)
        // The applied replacement is on disk; b.org was never opened.
        assertEquals(1, f.save.saved.size)
        assertEquals("y x\n", String(f.save.saved[0].second))
        assertEquals(listOf("a.org" to 0), f.navigated)
        assertNull(f.session.state.value.currentPath)
    }

    @Test
    fun `all-in-file replaces the rest of the file then advances`() = runTest {
        val f = fixture(
            mapOf("a.org" to "x x x\n", "b.org" to "x\n"),
            listOf(hit("a.org", 0, "x x x"), hit("b.org", 0, "x")),
        )
        f.start("x", "y")
        f.session.confirm()
        advanceUntilIdle()
        f.session.allInFile()
        advanceUntilIdle()
        assertEquals("y y y\n", f.bufferText("a.org"))
        assertEquals(3, f.session.state.value.replacedTotal)
        // The walk advanced to b.org (NOT the end of the traversal).
        assertEquals(listOf("a.org" to 0, "b.org" to 0), f.navigated)
        assertEquals(ProjectReplacePhase.TRAVERSING, f.session.state.value.phase)
        f.openCurrent()
        f.session.confirm()
        advanceUntilIdle()
        assertEquals(ProjectReplacePhase.DONE, f.session.state.value.phase)
        assertEquals(4, f.session.state.value.replacedTotal)
    }

    @Test
    fun `skip advances without a write`() = runTest {
        val f = fixture(mapOf("a.org" to "x x\n"), listOf(hit("a.org", 0, "x x")))
        f.start("x", "y")
        f.session.skip()
        advanceUntilIdle()
        assertEquals("x x\n", f.bufferText("a.org"))
        assertTrue(f.save.saved.isEmpty())
        assertEquals(0, f.session.state.value.replacedTotal)
        // One match remains; confirming it finishes the file.
        f.session.confirm()
        advanceUntilIdle()
        assertEquals("x y\n", f.bufferText("a.org"))
        assertEquals(ProjectReplacePhase.DONE, f.session.state.value.phase)
        assertEquals(1, f.session.state.value.replacedTotal)
    }

    @Test
    fun `a file whose matches vanished is skipped silently`() = runTest {
        // The dry-run saw a hit, but the live buffer no longer matches (an
        // external edit landed before the traversal opened the file).
        val f = fixture(mapOf("a.org" to "gone\n", "b.org" to "x\n"), listOf(hit("a.org", 0, "x"), hit("b.org", 0, "x")))
        f.start("x", "y")
        advanceUntilIdle()
        assertEquals("b.org", f.session.state.value.currentPath)
        assertTrue(f.session.state.value.skippedFiles.isEmpty())
        f.openCurrent()
        f.session.confirm()
        advanceUntilIdle()
        assertEquals(ProjectReplacePhase.DONE, f.session.state.value.phase)
        assertEquals(1, f.session.state.value.replacedTotal)
    }

    @Test
    fun `readiness re-entry during a pending save does not lose the count`() = runTest {
        val f = fixture(
            mapOf("a.org" to "x\n", "b.org" to "x\n"),
            listOf(hit("a.org", 0, "x"), hit("b.org", 0, "x")),
        )
        f.save.saveDelayMs = 500
        f.start("x", "y")
        f.session.confirm()
        // The save is in flight and the buffer session is already exhausted;
        // the route re-reports readiness on the buffer change (T-257 round 1:
        // this used to cancel the save wait and lose the count).
        f.session.onEditorReady("a.org", f.vm("a.org"))
        advanceUntilIdle()
        assertEquals(1, f.session.state.value.replacedTotal)
        assertEquals("b.org", f.session.state.value.currentPath)
        assertEquals(1, f.save.saved.size)
    }

    @Test
    fun `a clean-buffer reload restarts the file session`() = runTest {
        val f = fixture(mapOf("a.org" to "x\n"), listOf(hit("a.org", 0, "x")))
        f.start("x", "y")
        assertTrue(f.vm("a.org").replaceState.value != null)
        // S-041 FR-B5: a clean-buffer reload wipes the buffer replace session.
        f.vm("a.org").load()
        advanceUntilIdle()
        assertTrue(f.vm("a.org").replaceState.value == null)
        // The route re-reports readiness on the new buffer state — the file
        // session restarts instead of stalling (T-257 round 1).
        f.session.onEditorReady("a.org", f.vm("a.org"))
        advanceUntilIdle()
        assertTrue(f.vm("a.org").replaceState.value != null)
        f.session.confirm()
        advanceUntilIdle()
        assertEquals("y\n", f.bufferText("a.org"))
        assertEquals(ProjectReplacePhase.DONE, f.session.state.value.phase)
    }

    @Test
    fun `dismissDone resets the session for the next command`() = runTest {
        val f = fixture(mapOf("a.org" to "x\n"), listOf(hit("a.org", 0, "x")))
        f.start("x", "y")
        f.session.confirm()
        advanceUntilIdle()
        assertEquals(ProjectReplacePhase.DONE, f.session.state.value.phase)
        f.session.dismissDone()
        assertEquals(ProjectReplacePhase.IDLE, f.session.state.value.phase)
        assertFalse(f.session.state.value.busy)
    }
}
