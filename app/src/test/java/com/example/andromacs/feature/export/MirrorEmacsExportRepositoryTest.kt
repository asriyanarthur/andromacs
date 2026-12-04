package com.example.andromacs.feature.export

import android.content.Context
import android.net.Uri
import com.example.andromacs.core.emacs.EmacsEngine
import com.example.andromacs.core.emacs.EmacsErrorCode
import com.example.andromacs.core.emacs.EmacsExportPath
import com.example.andromacs.core.emacs.EmacsExportSource
import com.example.andromacs.core.emacs.EngineResult
import com.example.andromacs.core.emacs.ExportRunParams
import com.example.andromacs.core.emacs.ExportRunResult
import com.example.andromacs.core.emacs.FakeEmacsEngine
import com.example.andromacs.core.emacs.RpcError
import com.example.andromacs.core.io.mirror.EmacsExportTemps
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.settings.FolderSettings
import com.example.andromacs.core.settings.FontSize
import com.example.andromacs.core.settings.FolderSettingsRepository
import java.io.File
import kotlin.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * JVM tests of the mirror-backed export repository (T-096, ADR-0023 §3):
 * unique `.exports/` path generation, directory creation, outcome mapping and
 * temp cleanup on failure. A delegating engine writes the temp file like the
 * real bridge does, so the read/copy/delete lifecycle is provable off-device.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26])
class MirrorEmacsExportRepositoryTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var mirrorBase: File
    private lateinit var mirrorStore: MirrorStore
    private lateinit var rootDir: File
    private val rootId = "primary:org-e2e"

    @Before
    fun setUp() {
        mirrorBase = temporaryFolder.newFolder("mirror")
        mirrorStore = MirrorStore(mirrorBase)
        rootDir = mirrorStore.ensureRoot(rootId)
        File(rootDir, "demo.org").writeText("* Demo\n")
    }

    // TestScope extension: the io dispatcher shares the runTest scheduler, so
    // withContext completions are driven by advanceUntilIdle (a foreign
    // scheduler would never advance and hang the test).
    private fun TestScope.repository(engine: EmacsEngine, settings: FolderSettings): MirrorEmacsExportRepository {
        val context = RuntimeEnvironment.getApplication() as Context
        return MirrorEmacsExportRepository(
            context = context,
            settingsRepository = FakeSettings(settings),
            mirrorStore = mirrorStore,
            source = EmacsExportSource(engine = { engine }),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
    }

    @Test
    fun `export writes a unique temp inside exports and returns its path`() = runTest {
        val engine = WritingEngine(rootDir, FakeEmacsEngine())
        val repo = repository(engine, FolderSettings(folderUri = "content://tree", folderRootId = rootId))

        val outcome = repo.export("demo.org", "html")

        val exported = outcome as EmacsExportOutcome.Exported
        assertTrue(EmacsExportPath.isInsideExports(exported.outputPath))
        assertTrue(exported.outputPath.endsWith(".html"))
        val temp = File(rootDir, exported.outputPath)
        assertTrue(temp.exists())
        assertEquals("exported html", temp.readText())
        assertTrue(File(rootDir, EmacsExportTemps.DIRECTORY).isDirectory)
        // The source is untouched.
        assertEquals("* Demo\n", File(rootDir, "demo.org").readText())
    }

    @Test
    fun `two exports get distinct temp paths`() = runTest {
        val engine = WritingEngine(rootDir, FakeEmacsEngine())
        val repo = repository(engine, FolderSettings(folderUri = "content://tree", folderRootId = rootId))

        val a = (repo.export("demo.org", "html") as EmacsExportOutcome.Exported).outputPath
        val b = (repo.export("demo.org", "html") as EmacsExportOutcome.Exported).outputPath

        assertFalse(a == b)
        assertTrue(File(rootDir, a).exists())
        assertTrue(File(rootDir, b).exists())
    }

    @Test
    fun `txt export uses the txt extension`() = runTest {
        val engine = WritingEngine(rootDir, FakeEmacsEngine())
        val repo = repository(engine, FolderSettings(folderUri = "content://tree", folderRootId = rootId))

        val exported = repo.export("demo.org", "txt") as EmacsExportOutcome.Exported

        assertTrue(exported.outputPath.endsWith(".txt"))
        assertEquals("exported txt", File(rootDir, exported.outputPath).readText())
    }

    @Test
    fun `no folder maps to NoFolder`() = runTest {
        val repo = repository(FakeEmacsEngine(), FolderSettings(folderUri = null, folderRootId = null))

        assertEquals(EmacsExportOutcome.NoFolder, repo.export("demo.org", "html"))
    }

    @Test
    fun `unsupported format maps to Failed without a request`() = runTest {
        val repo = repository(
            WritingEngine(rootDir, FakeEmacsEngine()),
            FolderSettings(folderUri = "content://tree", folderRootId = rootId),
        )

        val outcome = repo.export("demo.org", "latex")

        assertTrue(outcome is EmacsExportOutcome.Failed)
        assertFalse(File(rootDir, EmacsExportTemps.DIRECTORY).exists())
    }

    @Test
    fun `engine failure maps to Failed and leaves no temp`() = runTest {
        val engine = FakeEmacsEngine().apply {
            enqueueError(RpcError.of(EmacsErrorCode.PATH, "output file already exists"))
        }
        val repo = repository(engine, FolderSettings(folderUri = "content://tree", folderRootId = rootId))

        val outcome = repo.export("demo.org", "html")

        assertTrue(outcome is EmacsExportOutcome.Failed)
        val exports = File(rootDir, EmacsExportTemps.DIRECTORY)
        assertTrue(exports.list().isNullOrEmpty())
    }

    @Test
    fun `timeout maps to Timeout`() = runTest {
        val engine = FakeEmacsEngine().apply { enqueueTimeout() }
        val repo = repository(engine, FolderSettings(folderUri = "content://tree", folderRootId = rootId))

        assertEquals(EmacsExportOutcome.Timeout, repo.export("demo.org", "html"))
    }

    @Test
    fun `unavailable engine maps to Unavailable`() = runTest {
        val engine = FakeEmacsEngine(initialAvailability = com.example.andromacs.core.emacs.EngineAvailability.UNAVAILABLE)
        val repo = repository(engine, FolderSettings(folderUri = "content://tree", folderRootId = rootId))

        assertEquals(EmacsExportOutcome.Unavailable, repo.export("demo.org", "html"))
    }

    @Test
    fun `read and delete are guarded to exports`() = runTest {
        val engine = WritingEngine(rootDir, FakeEmacsEngine())
        val repo = repository(engine, FolderSettings(folderUri = "content://tree", folderRootId = rootId))
        val exported = repo.export("demo.org", "html") as EmacsExportOutcome.Exported

        assertNotNull(repo.readExport(exported.outputPath))
        // A path outside .exports/ is never read or deleted.
        assertNull(repo.readExport("demo.org"))
        repo.deleteExport("demo.org")
        assertTrue(File(rootDir, "demo.org").exists())

        repo.deleteExport(exported.outputPath)
        assertFalse(File(rootDir, exported.outputPath).exists())
        assertNull(repo.readExport(exported.outputPath))
    }

    @Test
    fun `copyToDocument writes the temp bytes to the SAF uri`() = runTest {
        val engine = WritingEngine(rootDir, FakeEmacsEngine())
        val repo = repository(engine, FolderSettings(folderUri = "content://tree", folderRootId = rootId))
        val exported = repo.export("demo.org", "html") as EmacsExportOutcome.Exported
        val target = temporaryFolder.newFile("saved.html")

        val ok = repo.copyToDocument(exported.outputPath, Uri.fromFile(target))

        assertTrue(ok)
        assertEquals("exported html", target.readText())
    }

    /** Delegates to a fake but writes the temp file like the real bridge. */
    private class WritingEngine(
        private val rootDir: File,
        private val delegate: FakeEmacsEngine,
    ) : EmacsEngine by delegate {
        override suspend fun exportRun(
            request: ExportRunParams,
            timeout: Duration,
        ): EngineResult<ExportRunResult> {
            val outputPath = request.outputPath!!
            val output = File(rootDir, outputPath)
            output.parentFile?.mkdirs()
            output.writeText("exported ${request.format}")
            return EngineResult.Success(ExportRunResult(outputPath))
        }
    }

    private class FakeSettings(private val settings: FolderSettings) : FolderSettingsRepository {
        override suspend fun readFolderSettings(): FolderSettings = settings
        override suspend fun saveFolder(uri: String, rootId: String?) = Unit
        override suspend fun writeLastScanAt(epochMillis: Long) = Unit
        override suspend fun writeMirrorEnabled(enabled: Boolean) = Unit
        override suspend fun writeEmacsEngineEnabled(enabled: Boolean) = Unit
        override suspend fun writeEmacsEngineCommand(command: String?) = Unit
        override suspend fun writeTodoKeywords(keywords: String?) = Unit
        override suspend fun writeTagsExcludeFromInheritance(value: String?) = Unit
        override suspend fun writeGitHistoryEnabled(enabled: Boolean) = Unit
        override suspend fun writeFontSize(size: FontSize) = Unit

        override suspend fun writeEmacsBlockCursor(enabled: Boolean) = Unit

        override suspend fun writeTruncateLines(enabled: Boolean) = Unit
    }
}
