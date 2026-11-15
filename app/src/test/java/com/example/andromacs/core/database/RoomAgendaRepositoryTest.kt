package com.example.andromacs.core.database

import androidx.room.Room
import com.example.andromacs.core.parser.AgendaDateKind
import com.example.andromacs.core.settings.FolderSettings
import com.example.andromacs.core.settings.FolderSettingsRepository
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Robolectric tests for the Room-backed agenda (T-038; S-021 FR-9).
 *
 * The agenda drops the **done** keywords of the current keyword set:
 * `CANCELLED` is treated like `DONE`.
 *
 * ⚠️ These tests live in `:app` and therefore require an Android SDK
 * (`:app:testDebugUnitTest`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26])
class RoomAgendaRepositoryTest {

    private lateinit var database: AppDatabase
    private lateinit var dao: IndexDao

    private val today = LocalDate.of(2026, 3, 10)

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            AppDatabase::class.java,
        )
            .allowMainThreadQueries()
            .build()
        dao = database.indexDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `cancelled and done tasks are not agenda candidates`() = runTest {
        dao.replaceFile(
            file("a.org", "sha-a"),
            listOf(
                headline("a.org", 0, 0, "Todo", todo = "TODO", planned = "2026-03-10"),
                headline("a.org", 1, 2, "Done", todo = "DONE", planned = "2026-03-10"),
                headline("a.org", 2, 4, "Cancelled", todo = "CANCELLED", planned = "2026-03-10"),
                headline("a.org", 3, 6, "Cancel", todo = "CANCEL", planned = "2026-03-10"),
            ),
        )

        val groups = repository().load(today)

        assertEquals(listOf("Todo"), groups.today.map { it.headline })
    }

    @Test
    fun `the configured keyword set decides what is done`() = runTest {
        dao.replaceFile(
            file("a.org", "sha-a"),
            listOf(
                headline("a.org", 0, 0, "Todo", todo = "TODO", planned = "2026-03-10"),
                headline("a.org", 1, 2, "Shipped", todo = "SHIPPED", planned = "2026-03-10"),
                headline("a.org", 2, 4, "Cancelled", todo = "CANCELLED", planned = "2026-03-10"),
            ),
        )

        val groups = repository(keywords = "TODO | DONE SHIPPED").load(today)

        // The order follows the index (planned date, file, line): the shipped
        // task is dropped, the cancelled one stays (it is not done here).
        assertEquals(listOf("Todo", "Cancelled"), groups.today.map { it.headline })
    }

    @Test
    fun `rows without a todo keyword are not candidates`() = runTest {
        dao.replaceFile(
            file("a.org", "sha-a"),
            listOf(headline("a.org", 0, 0, "Note", planned = "2026-03-10")),
        )

        assertEquals(0, repository().load(today).totalCount)
    }

    /** T-172 (S-031 FR-A3/FR-A4): the kind column survives Room → agenda model. */
    @Test
    fun `plannedKind reaches AgendaEntry dateKind from the Room row`() = runTest {
        dao.replaceFile(
            file("a.org", "sha-a"),
            listOf(
                headline(
                    "a.org",
                    0,
                    0,
                    "Deadline",
                    todo = "TODO",
                    planned = "2026-03-10",
                    kind = "deadline",
                ),
                headline(
                    "a.org",
                    1,
                    2,
                    "Scheduled",
                    todo = "TODO",
                    planned = "2026-03-10",
                    kind = "scheduled",
                ),
                headline(
                    "a.org",
                    2,
                    4,
                    "Unknown",
                    todo = "TODO",
                    planned = "2026-03-10",
                ),
            ),
        )

        val kinds = repository().load(today).today.associate { it.headline to it.dateKind }

        assertEquals(AgendaDateKind.DEADLINE, kinds["Deadline"])
        assertEquals(AgendaDateKind.SCHEDULED, kinds["Scheduled"])
        assertNull(kinds["Unknown"])
    }

    /** The DAO must persist and return the new column unchanged (schema v2). */
    @Test
    fun `plannedKind is stored by the DAO round-trip`() = runTest {
        dao.replaceFile(
            file("a.org", "sha-a"),
            listOf(
                headline(
                    "a.org",
                    0,
                    0,
                    "Scheduled",
                    todo = "TODO",
                    planned = "2026-03-10",
                    kind = "scheduled",
                ),
            ),
        )

        val stored = dao.getHeadlinesByFile("a.org").single()

        assertEquals("scheduled", stored.plannedKind)
        assertEquals("scheduled", stored.toRow().plannedKind)
    }

    private fun repository(keywords: String? = null) = RoomAgendaRepository(
        dao = dao,
        settingsRepository = FakeSettingsRepository(FolderSettings(todoKeywords = keywords)),
    )

    private fun file(path: String, sha: String) = OrgFileEntity(
        relativePath = path,
        sha256Hex = sha,
        sizeBytes = 42,
        mtimeMillis = null,
        syncedAtMillis = 100,
    )

    private fun headline(
        filePath: String,
        index: Int,
        startLine: Int,
        title: String,
        todo: String? = null,
        planned: String? = null,
        kind: String? = null,
    ) = HeadlineEntity(
        filePath = filePath,
        headlineIndex = index,
        level = 1,
        todoKeyword = todo,
        priority = null,
        title = title,
        tags = "[]",
        startLine = startLine,
        endLine = startLine + 1,
        plannedDate = planned,
        plannedKind = kind,
    )
}

/** The settings the agenda reads the keyword set from. */
private class FakeSettingsRepository(
    private val settings: FolderSettings,
) : FolderSettingsRepository {

    override suspend fun readFolderSettings(): FolderSettings = settings

    override suspend fun saveFolder(uri: String, rootId: String?) = Unit

    override suspend fun writeLastScanAt(epochMillis: Long) = Unit

    override suspend fun writeMirrorEnabled(enabled: Boolean) = Unit

    override suspend fun writeEmacsEngineEnabled(enabled: Boolean) = Unit

    override suspend fun writeEmacsEngineCommand(command: String?) = Unit

    override suspend fun writeTodoKeywords(keywords: String?) = Unit

    override suspend fun writeGitHistoryEnabled(enabled: Boolean) = Unit
}
