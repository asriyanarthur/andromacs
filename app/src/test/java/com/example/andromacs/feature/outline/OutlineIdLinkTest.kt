package com.example.andromacs.feature.outline

import com.example.andromacs.core.io.link.ResolvedLink
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgLinkParser
import com.example.andromacs.feature.links.IdLinkRepository
import com.example.andromacs.feature.links.IdResolution
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * JVM tests of the id-link resolution in the outline ViewModel (S-009 §18
 * FR-ID5/FR-ID6, TC-8, T-234) — the [OutlinePendingCommandTest] pattern:
 * `Dispatchers.setMain(UnconfinedTestDispatcher())` + `AppLog.install`.
 *
 * The journal carries the OUTCOME only: the UUID and the target path are
 * never part of `ui.link.id` (privacy, FR-ID6).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OutlineIdLinkTest {

    private val log = EventLog()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        AppLog.install(log)
    }

    @After
    fun tearDown() {
        AppLog.reset()
        Dispatchers.resetMain()
    }

    private class FakeIdLinkRepository(
        var resolution: IdResolution = IdResolution.NotFound,
    ) : IdLinkRepository {

        var resolvedIds: List<String> = emptyList()
            private set

        override suspend fun resolve(id: String): IdResolution {
            resolvedIds += id
            return resolution
        }
    }

    private fun viewModel(idLinkRepository: IdLinkRepository? = null): OutlineViewModel =
        OutlineViewModel(
            relativePath = "id-source.org",
            repository = object : OutlineDocumentRepository {
                override suspend fun load(relativePath: String): OutlineLoadResult =
                    OutlineLoadResult.Loaded(
                        OrgDocument(path = relativePath, lines = 0, roots = emptyList()),
                        "",
                    )
            },
            narrowingSession = NarrowingSession(),
            idLinkRepository = idLinkRepository,
        )

    private fun idEvents(): List<LogRecord.Event> = log.recentRecords()
        .filterIsInstance<LogRecord.Event>()
        .filter { record -> record.name == "ui.link.id" }

    @Test
    fun `resolveLink reports Id for id links and keeps the other schemes`() {
        val viewModel = viewModel()

        assertEquals(
            ResolvedLink.Id("abc-123"),
            viewModel.resolveLink(OrgLinkParser.parse("[[id:abc-123][цель]]").single()),
        )
        // The pure resolver of the other schemes is untouched (T-053).
        assertEquals(
            ResolvedLink.File("id-target.org"),
            viewModel.resolveLink(OrgLinkParser.parse("[[file:id-target.org]]").single()),
        )
        assertEquals(
            ResolvedLink.Internal("Заголовок"),
            viewModel.resolveLink(OrgLinkParser.parse("[[*Заголовок]]").single()),
        )
    }

    @Test
    fun `a found id is returned and journalled without the uuid or path`() = runTest {
        val repository = FakeIdLinkRepository(
            resolution = IdResolution.Found(filePath = "id-target.org", startLine = 7),
        )
        val viewModel = viewModel(repository)

        val resolution = viewModel.resolveIdLink("abc-123")

        assertEquals(IdResolution.Found("id-target.org", 7), resolution)
        assertEquals(listOf("abc-123"), repository.resolvedIds)
        assertEquals(mapOf("outcome" to "found"), idEvents().single().attributes)
    }

    @Test
    fun `a not-found id is journalled as not_found`() = runTest {
        val viewModel = viewModel(FakeIdLinkRepository(resolution = IdResolution.NotFound))

        assertEquals(IdResolution.NotFound, viewModel.resolveIdLink("missing"))

        assertEquals(mapOf("outcome" to "not_found"), idEvents().single().attributes)
    }

    /** No index wired (direct calls/tests): the dialog path, never a crash. */
    @Test
    fun `without a repository every id is NotFound`() = runTest {
        val viewModel = viewModel(idLinkRepository = null)

        assertEquals(IdResolution.NotFound, viewModel.resolveIdLink("abc-123"))

        assertEquals(mapOf("outcome" to "not_found"), idEvents().single().attributes)
    }
}