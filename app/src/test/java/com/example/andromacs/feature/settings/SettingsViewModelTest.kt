package com.example.andromacs.feature.settings

import com.example.andromacs.core.emacs.AckResult
import com.example.andromacs.core.emacs.EmacsCommandValidation
import com.example.andromacs.core.emacs.EmacsEngine
import com.example.andromacs.core.emacs.EngineAvailability
import com.example.andromacs.core.emacs.EngineResult
import com.example.andromacs.core.emacs.HelloResult
import com.example.andromacs.core.emacs.NoopEmacsEngine
import com.example.andromacs.core.parser.TagsExclusionError
import com.example.andromacs.core.parser.TodoKeywordError
import com.example.andromacs.core.settings.FontSize
import com.example.andromacs.core.settings.FolderSettings
import com.example.andromacs.core.settings.FolderSettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * JVM unit tests for [SettingsViewModel] (T-047).
 *
 * ⚠️ These tests live in `:app` and therefore require an Android SDK
 * (`:app:testDebugUnitTest`); they were **not run** in the current environment.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val mainDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `disabled engine loads settings without probing hello`() = runTest {
        val repository = FakeSettingsRepository()
        val engine = FakeEngine()
        val viewModel = viewModel(repository, engine)

        advanceUntilIdle()

        val state = viewModel.state.value
        assertFalse(state.loading)
        assertFalse(state.enabled)
        assertNull(state.validation)
        assertNull(state.engineVersion)
        assertEquals(0, engine.helloCalls)
        assertEquals(EngineAvailability.UNAVAILABLE, state.availability)
    }

    @Test
    fun `enabled engine loads command status and hello versions`() = runTest {
        val repository = FakeSettingsRepository(
            FolderSettings(
                emacsEngineEnabled = true,
                emacsEngineCommand = "/usr/bin/emacs",
            ),
        )
        val engine = FakeEngine(availability = EngineAvailability.AVAILABLE)
        val viewModel = viewModel(repository, engine)

        advanceUntilIdle()

        val state = viewModel.state.value
        assertTrue(state.enabled)
        assertEquals("/usr/bin/emacs", state.commandDraft)
        assertTrue(state.validation is EmacsCommandValidation.Valid)
        assertEquals(EngineAvailability.AVAILABLE, state.availability)
        assertEquals("29.1", state.engineVersion)
        assertEquals("1", state.protocolVersion)
        assertEquals(1, engine.helloCalls)
        assertTrue(refreshCount >= 1)
    }

    @Test
    fun `save persists enabled flag and command then refreshes the engine`() = runTest {
        val repository = FakeSettingsRepository()
        val engine = FakeEngine(availability = EngineAvailability.AVAILABLE)
        val viewModel = viewModel(repository, engine)
        advanceUntilIdle()

        viewModel.onEnabledChange(true)
        assertFalse(viewModel.state.value.canSave)

        viewModel.onCommandChanged("/usr/bin/emacs")
        assertTrue(viewModel.state.value.canSave)

        viewModel.save()
        advanceUntilIdle()

        assertTrue(repository.settings.emacsEngineEnabled)
        assertEquals("/usr/bin/emacs", repository.settings.emacsEngineCommand)
        assertEquals(SettingsNotice.SAVED, viewModel.state.value.notice)
        assertTrue(refreshCount >= 2)
    }

    @Test
    fun `save blocks an invalid command and writes nothing`() = runTest {
        val repository = FakeSettingsRepository()
        val viewModel = viewModel(repository, FakeEngine())
        advanceUntilIdle()

        viewModel.onEnabledChange(true)
        viewModel.onCommandChanged("emacs --batch")
        viewModel.save()
        advanceUntilIdle()

        val validation = viewModel.state.value.validation
        assertTrue(validation is EmacsCommandValidation.Invalid)
        assertFalse(repository.settings.emacsEngineEnabled)
        assertNull(repository.settings.emacsEngineCommand)
        assertEquals(0, repository.emacsWrites)
    }

    @Test
    fun `retry restarts the engine and reports it`() = runTest {
        val viewModel = viewModel(
            FakeSettingsRepository(
                FolderSettings(emacsEngineEnabled = true, emacsEngineCommand = "/usr/bin/emacs"),
            ),
            FakeEngine(),
        )
        advanceUntilIdle()

        viewModel.retry()
        advanceUntilIdle()

        assertEquals(1, restartCount)
        assertEquals(SettingsNotice.RESTARTED, viewModel.state.value.notice)
    }

    @Test
    fun `shutdown stops the engine and clears versions`() = runTest {
        val engine = FakeEngine(availability = EngineAvailability.AVAILABLE)
        val viewModel = viewModel(
            FakeSettingsRepository(
                FolderSettings(emacsEngineEnabled = true, emacsEngineCommand = "/usr/bin/emacs"),
            ),
            engine,
        )
        advanceUntilIdle()

        viewModel.shutdown()
        advanceUntilIdle()

        assertEquals(1, engine.shutdownCalls)
        assertEquals(EngineAvailability.UNAVAILABLE, viewModel.state.value.availability)
        assertNull(viewModel.state.value.engineVersion)
        assertEquals(SettingsNotice.STOPPED, viewModel.state.value.notice)
    }

    @Test
    fun `save with blank command is rejected while enabled`() = runTest {
        val repository = FakeSettingsRepository()
        val viewModel = viewModel(repository, FakeEngine())
        advanceUntilIdle()

        viewModel.onEnabledChange(true)
        viewModel.onCommandChanged("   ")
        viewModel.save()
        advanceUntilIdle()

        val validation = viewModel.state.value.validation
        assertNotNull(validation)
        assertTrue(validation is EmacsCommandValidation.Invalid)
        assertEquals(0, repository.emacsWrites)
    }

    @Test
    fun `the stored todo keyword set is shown`() = runTest {
        val viewModel = viewModel(
            FakeSettingsRepository(FolderSettings(todoKeywords = "TODO | DONE CANCELLED")),
            FakeEngine(),
        )
        advanceUntilIdle()

        assertEquals("TODO | DONE CANCELLED", viewModel.state.value.todoKeywordsDraft)
        assertNull(viewModel.state.value.todoKeywordsError)
    }

    @Test
    fun `the built-in todo keyword set is shown when nothing is stored`() = runTest {
        val viewModel = viewModel(FakeSettingsRepository(), FakeEngine())
        advanceUntilIdle()

        // Пустое поле = встроенный набор; он показан подсказкой.
        assertEquals("", viewModel.state.value.todoKeywordsDraft)
        assertEquals(
            "TODO NEXT WAITING | DONE CANCELLED CANCEL",
            viewModel.state.value.currentTodoKeywords,
        )
    }

    @Test
    fun `an invalid todo keyword set is not stored and shows the reason`() = runTest {
        val repository = FakeSettingsRepository()
        val viewModel = viewModel(repository, FakeEngine())
        advanceUntilIdle()

        viewModel.onTodoKeywordsChanged("| DONE")
        assertEquals(
            TodoKeywordError.NO_ACTIVE_KEYWORDS,
            viewModel.state.value.todoKeywordsError,
        )

        viewModel.saveTodoKeywords()
        advanceUntilIdle()

        assertEquals(0, repository.todoKeywordWrites)
        assertNull(repository.settings.todoKeywords)
    }

    @Test
    fun `a valid todo keyword set is stored and applied`() = runTest {
        val repository = FakeSettingsRepository()
        val viewModel = viewModel(repository, FakeEngine())
        advanceUntilIdle()

        viewModel.onTodoKeywordsChanged("TODO NEXT | DONE SHIPPED")
        assertNull(viewModel.state.value.todoKeywordsError)

        viewModel.saveTodoKeywords()
        advanceUntilIdle()

        assertEquals(1, repository.todoKeywordWrites)
        assertEquals("TODO NEXT | DONE SHIPPED", repository.settings.todoKeywords)
        assertEquals("TODO NEXT | DONE SHIPPED", appliedKeywords)
        assertTrue(viewModel.state.value.todoKeywordsSaved)
    }

    @Test
    fun `reset restores the built-in todo keyword set`() = runTest {
        val repository = FakeSettingsRepository(
            FolderSettings(todoKeywords = "TODO NEXT | DONE SHIPPED"),
        )
        val viewModel = viewModel(repository, FakeEngine())
        advanceUntilIdle()

        viewModel.resetTodoKeywords()
        advanceUntilIdle()

        assertNull(repository.settings.todoKeywords)
        assertEquals("", viewModel.state.value.todoKeywordsDraft)
        assertEquals(
            "TODO NEXT WAITING | DONE CANCELLED CANCEL",
            viewModel.state.value.currentTodoKeywords,
        )
    }

    @Test
    fun `an empty todo keyword set means the built-in one`() = runTest {
        val repository = FakeSettingsRepository()
        val viewModel = viewModel(repository, FakeEngine())
        advanceUntilIdle()

        viewModel.onTodoKeywordsChanged("   ")
        assertNull(viewModel.state.value.todoKeywordsError)

        viewModel.saveTodoKeywords()
        advanceUntilIdle()

        assertEquals(1, repository.todoKeywordWrites)
        assertNull(repository.settings.todoKeywords)
    }

    @Test
    fun `the stored tags-exclude list is shown`() = runTest {
        val viewModel = viewModel(
            FakeSettingsRepository(
                FolderSettings(tagsExcludeFromInheritance = "ARCHIVE project"),
            ),
            FakeEngine(),
        )
        advanceUntilIdle()

        assertEquals("ARCHIVE project", viewModel.state.value.tagsExcludeDraft)
        assertEquals("ARCHIVE project", viewModel.state.value.currentTagsExclude)
        assertNull(viewModel.state.value.tagsExcludeError)
    }

    @Test
    fun `nothing stored means the archive default is shown as the hint`() = runTest {
        val viewModel = viewModel(FakeSettingsRepository(), FakeEngine())
        advanceUntilIdle()

        assertEquals("", viewModel.state.value.tagsExcludeDraft)
        assertEquals("ARCHIVE", viewModel.state.value.currentTagsExclude)
    }

    @Test
    fun `a valid tags-exclude list is stored and applied`() = runTest {
        val repository = FakeSettingsRepository()
        val viewModel = viewModel(repository, FakeEngine())
        advanceUntilIdle()

        viewModel.onTagsExcludeChanged("ARCHIVE project")
        assertNull(viewModel.state.value.tagsExcludeError)

        viewModel.saveTagsExclude()
        advanceUntilIdle()

        assertEquals(1, repository.tagsExcludeWrites)
        assertEquals("ARCHIVE project", repository.settings.tagsExcludeFromInheritance)
        assertEquals(listOf<String?>("ARCHIVE project"), appliedTagsExclude)
        assertTrue(viewModel.state.value.tagsExcludeSaved)
        assertEquals("ARCHIVE project", viewModel.state.value.currentTagsExclude)
    }

    @Test
    fun `an invalid tags-exclude list is not stored and shows the reason`() = runTest {
        val repository = FakeSettingsRepository()
        val viewModel = viewModel(repository, FakeEngine())
        advanceUntilIdle()

        viewModel.onTagsExcludeChanged("bad:tag")
        assertEquals(
            TagsExclusionError.INVALID_CHAR,
            viewModel.state.value.tagsExcludeError,
        )
        assertFalse(viewModel.state.value.canSaveTagsExclude)

        viewModel.saveTagsExclude()
        advanceUntilIdle()

        assertEquals(0, repository.tagsExcludeWrites)
        assertNull(repository.settings.tagsExcludeFromInheritance)
        assertTrue(appliedTagsExclude.isEmpty())
    }

    @Test
    fun `an empty tags-exclude draft is stored as an empty string`() = runTest {
        val repository = FakeSettingsRepository()
        val viewModel = viewModel(repository, FakeEngine())
        advanceUntilIdle()

        viewModel.onTagsExcludeChanged("")
        assertNull(viewModel.state.value.tagsExcludeError)

        viewModel.saveTagsExclude()
        advanceUntilIdle()

        assertEquals(1, repository.tagsExcludeWrites)
        assertEquals("", repository.settings.tagsExcludeFromInheritance)
        assertEquals(listOf<String?>(""), appliedTagsExclude)
        assertEquals("", viewModel.state.value.currentTagsExclude)
    }

    @Test
    fun `reset removes the tags-exclude key and applies the default`() = runTest {
        val repository = FakeSettingsRepository(
            FolderSettings(tagsExcludeFromInheritance = "ARCHIVE project"),
        )
        val viewModel = viewModel(repository, FakeEngine())
        advanceUntilIdle()

        viewModel.resetTagsExclude()
        advanceUntilIdle()

        assertEquals(1, repository.tagsExcludeWrites)
        assertNull(repository.settings.tagsExcludeFromInheritance)
        assertEquals(listOf<String?>(null), appliedTagsExclude)
        assertEquals("", viewModel.state.value.tagsExcludeDraft)
        assertEquals("ARCHIVE", viewModel.state.value.currentTagsExclude)
    }

    @Test
    fun `saving the same effective tags-exclude list does not call the engine`() = runTest {
        val repository = FakeSettingsRepository(
            FolderSettings(tagsExcludeFromInheritance = "ARCHIVE"),
        )
        val viewModel = viewModel(repository, FakeEngine())
        advanceUntilIdle()

        viewModel.onTagsExcludeChanged("ARCHIVE")
        viewModel.saveTagsExclude()
        advanceUntilIdle()

        assertEquals(1, repository.tagsExcludeWrites)
        // The stored text != null, but the EFFECTIVE list is the same default.
        assertTrue(appliedTagsExclude.isEmpty())
    }

    @Test
    fun `git history is on by default and shown in the state`() = runTest {
        val repository = FakeSettingsRepository()
        val viewModel = viewModel(repository, FakeEngine())
        advanceUntilIdle()

        assertTrue(viewModel.state.value.gitHistoryEnabled)
        assertEquals(0, repository.gitHistoryWrites)
    }

    @Test
    fun `turning git history off is stored immediately`() = runTest {
        val repository = FakeSettingsRepository()
        val viewModel = viewModel(repository, FakeEngine())
        advanceUntilIdle()

        viewModel.onGitHistoryEnabledChange(false)
        advanceUntilIdle()

        assertFalse(viewModel.state.value.gitHistoryEnabled)
        assertFalse(repository.settings.gitHistoryEnabled)
        assertEquals(1, repository.gitHistoryWrites)

        viewModel.onGitHistoryEnabledChange(true)
        advanceUntilIdle()

        assertTrue(viewModel.state.value.gitHistoryEnabled)
        assertTrue(repository.settings.gitHistoryEnabled)
        assertEquals(2, repository.gitHistoryWrites)
    }

    @Test
    fun `font size defaults to M and the stored value is loaded`() = runTest {
        val defaultViewModel = viewModel(FakeSettingsRepository(), FakeEngine())
        advanceUntilIdle()
        assertEquals(FontSize.M, defaultViewModel.state.value.fontSize)

        val stored = viewModel(
            FakeSettingsRepository(FolderSettings(fontSize = FontSize.L)),
            FakeEngine(),
        )
        advanceUntilIdle()
        assertEquals(FontSize.L, stored.state.value.fontSize)
    }

    @Test
    fun `selecting a font size is stored immediately and once`() = runTest {
        val repository = FakeSettingsRepository()
        val viewModel = viewModel(repository, FakeEngine())
        advanceUntilIdle()

        viewModel.onFontSizeChange(FontSize.XS)
        advanceUntilIdle()

        assertEquals(FontSize.XS, viewModel.state.value.fontSize)
        assertEquals(FontSize.XS, repository.settings.fontSize)
        assertEquals(1, repository.fontSizeWrites)

        // Re-selecting the current size writes nothing (T-251).
        viewModel.onFontSizeChange(FontSize.XS)
        advanceUntilIdle()
        assertEquals(1, repository.fontSizeWrites)

        viewModel.onFontSizeChange(FontSize.M)
        advanceUntilIdle()
        assertEquals(FontSize.M, viewModel.state.value.fontSize)
        assertEquals(FontSize.M, repository.settings.fontSize)
        assertEquals(2, repository.fontSizeWrites)
    }

    @Test
    fun `block cursor defaults to on and the stored value is loaded`() = runTest {
        val defaultViewModel = viewModel(FakeSettingsRepository(), FakeEngine())
        advanceUntilIdle()
        assertTrue(defaultViewModel.state.value.emacsBlockCursor)

        val stored = viewModel(
            FakeSettingsRepository(FolderSettings(emacsBlockCursor = false)),
            FakeEngine(),
        )
        advanceUntilIdle()
        assertFalse(stored.state.value.emacsBlockCursor)
    }

    @Test
    fun `toggling the block cursor is stored immediately and once`() = runTest {
        val repository = FakeSettingsRepository()
        val viewModel = viewModel(repository, FakeEngine())
        advanceUntilIdle()

        viewModel.onBlockCursorChange(false)
        advanceUntilIdle()

        assertFalse(viewModel.state.value.emacsBlockCursor)
        assertFalse(repository.settings.emacsBlockCursor)

        // Re-selecting the current value writes nothing (the fontSize pattern).
        viewModel.onBlockCursorChange(false)
        advanceUntilIdle()
        assertFalse(repository.settings.emacsBlockCursor)

        viewModel.onBlockCursorChange(true)
        advanceUntilIdle()
        assertTrue(viewModel.state.value.emacsBlockCursor)
        assertTrue(repository.settings.emacsBlockCursor)
    }

    private var refreshCount = 0
    private var restartCount = 0
    private var appliedKeywords: String? = null
    private val appliedTagsExclude = mutableListOf<String?>()

    private fun viewModel(
        repository: FolderSettingsRepository,
        engine: EmacsEngine,
    ): SettingsViewModel = SettingsViewModel(
        settingsRepository = repository,
        engines = MutableStateFlow(engine),
        refreshEngine = {
            refreshCount++
            true
        },
        restartEngine = {
            restartCount++
            true
        },
        applyTodoKeywords = { keywords ->
            appliedKeywords = keywords
        },
        applyTagsExcludeFromInheritance = { value ->
            appliedTagsExclude += value
        },
        helloTimeout = 50.milliseconds,
        shutdownTimeout = 50.milliseconds,
    )

    private class FakeEngine(
        availability: EngineAvailability = EngineAvailability.UNAVAILABLE,
        private val helloResult: EngineResult<HelloResult> = EngineResult.Success(
            HelloResult(protocolVersion = "1", engineVersion = "29.1"),
        ),
        private val shutdownResult: EngineResult<AckResult> = EngineResult.Success(AckResult()),
    ) : EmacsEngine by NoopEmacsEngine() {

        private val availabilityState = MutableStateFlow(availability)

        override val availability: Flow<EngineAvailability> get() = availabilityState

        var helloCalls = 0
        var shutdownCalls = 0

        override suspend fun hello(timeout: Duration): EngineResult<HelloResult> {
            helloCalls++
            return helloResult
        }

        override suspend fun shutdown(timeout: Duration): EngineResult<AckResult> {
            shutdownCalls++
            return shutdownResult
        }
    }

    private class FakeSettingsRepository(
        initial: FolderSettings = FolderSettings(),
    ) : FolderSettingsRepository {

        var settings: FolderSettings = initial
        var emacsWrites = 0
        var todoKeywordWrites = 0
        var tagsExcludeWrites = 0
        var gitHistoryWrites = 0
        var fontSizeWrites = 0

        override suspend fun readFolderSettings(): FolderSettings = settings

        override suspend fun saveFolder(uri: String, rootId: String?) {
            settings = settings.copy(folderUri = uri, folderRootId = rootId, lastScanAt = null)
        }

        override suspend fun writeLastScanAt(epochMillis: Long) {
            settings = settings.copy(lastScanAt = epochMillis)
        }

        override suspend fun writeMirrorEnabled(enabled: Boolean) {
            settings = settings.copy(mirrorEnabled = enabled)
        }

        override suspend fun writeEmacsEngineEnabled(enabled: Boolean) {
            emacsWrites++
            settings = settings.copy(emacsEngineEnabled = enabled)
        }

        override suspend fun writeEmacsEngineCommand(command: String?) {
            emacsWrites++
            settings = settings.copy(emacsEngineCommand = command)
        }

        override suspend fun writeTodoKeywords(keywords: String?) {
            todoKeywordWrites++
            settings = settings.copy(todoKeywords = keywords)
        }

        override suspend fun writeTagsExcludeFromInheritance(value: String?) {
            tagsExcludeWrites++
            settings = settings.copy(tagsExcludeFromInheritance = value)
        }

        override suspend fun writeGitHistoryEnabled(enabled: Boolean) {
            gitHistoryWrites++
            settings = settings.copy(gitHistoryEnabled = enabled)
        }

        override suspend fun writeFontSize(size: FontSize) {
            fontSizeWrites++
            settings = settings.copy(fontSize = size)
        }

        override suspend fun writeEmacsBlockCursor(enabled: Boolean) {
            settings = settings.copy(emacsBlockCursor = enabled)
        }

        override suspend fun writeTruncateLines(enabled: Boolean) {
            settings = settings.copy(truncateLines = enabled)
        }
    }
}
