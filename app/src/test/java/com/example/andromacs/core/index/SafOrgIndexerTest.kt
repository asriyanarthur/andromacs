package com.example.andromacs.core.index

import androidx.room.Room
import com.example.andromacs.core.database.AppDatabase
import com.example.andromacs.core.database.RoomAgendaRepository
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.mirror.FileStateStore
import com.example.andromacs.core.io.mirror.FileStateUpdate
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.settings.FolderSettings
import com.example.andromacs.core.settings.FontSize
import com.example.andromacs.core.settings.FolderSettingsRepository
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The index → agenda path on the real wiring (T-034/T-038, T-128).
 *
 * A file is indexed, then edited (as the save pipeline does: the mirror file
 * and the manifest change), then indexed again — the agenda must show the new
 * date. This is the chain the agenda relies on: `sync` → index → agenda.
 *
 * The second test uses the user's real file (`test-fixtures/perf/home.org`);
 * it is personal data and not committed, so the test skips itself when the
 * fixture is missing (like the perf probe, T-077).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26])
class SafOrgIndexerTest {

    private lateinit var database: AppDatabase
    private lateinit var mirrorStore: MirrorStore
    private lateinit var mirrorRoot: File

    private val rootId = "primary:Org"
    private val today = LocalDate.of(2026, 3, 10)

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            AppDatabase::class.java,
        )
            .allowMainThreadQueries()
            .build()
        mirrorRoot = File.createTempFile("andromacs-mirror", "")
        mirrorRoot.delete()
        mirrorRoot.mkdirs()
        mirrorStore = MirrorStore(mirrorRoot)
    }

    @After
    fun tearDown() {
        database.close()
        mirrorRoot.deleteRecursively()
    }

    @Test
    fun `the agenda follows a changed scheduled date`() = runTest {
        val old = "* TODO Задача\nSCHEDULED: 2026-03-01 Sun\n".toByteArray()
        writeMirrorFile("a.org", old)

        indexer().index()

        assertEquals("2026-03-01 Sun", plannedDate("a.org"))

        // Правка даты — как её делает конвейер сохранения: зеркало и манифест.
        val new = "* TODO Задача\nSCHEDULED: 2026-03-11 Wed\n".toByteArray()
        writeMirrorFile("a.org", new)

        indexer().index()

        assertEquals("2026-03-11 Wed", plannedDate("a.org"))

        val groups = agendaRepository().load(today)
        assertEquals(emptyList<String>(), groups.overdue.map { it.headline })
        assertEquals(listOf("Задача"), groups.thisWeek.map { it.headline })
    }

    /**
     * T-232 (S-021 FR-5/FR-9, AC-7): the indexer computes isDone with the
     * effective set of EACH file — a directive file and a fallback file mixed
     * in one agenda. `keywords.org` declares `TODO NEXT CANCELLED | DONE
     * CANCEL`: CANCEL is done per file, CANCELLED stays active even though the
     * built-in fallback calls it done; `plain.org` has no directive, so its
     * CANCELLED task is done per the fallback.
     */
    @Test
    fun `isDone is indexed per file and the agenda mixes the workflows`() = runTest {
        writeMirrorFile(
            "keywords.org",
            (
                "#+TODO: TODO NEXT CANCELLED | DONE CANCEL\n" +
                    "* TODO Активная файловая\nSCHEDULED: <2026-03-10 Tue>\n" +
                    "* CANCEL Отменённая по-файловому\nSCHEDULED: <2026-03-10 Tue>\n" +
                    "* CANCELLED Отменённая глобально\nSCHEDULED: <2026-03-10 Tue>\n"
                ).toByteArray(),
        )
        writeMirrorFile(
            "plain.org",
            (
                "* TODO Обычная задача\nSCHEDULED: <2026-03-10 Tue>\n" +
                    "* CANCELLED Отменённая по умолчанию\nSCHEDULED: <2026-03-10 Tue>\n"
                ).toByteArray(),
        )

        indexer().index()

        val keywordsRows = database.indexDao().getHeadlinesByFile("keywords.org")
        assertEquals(listOf(false, true, false), keywordsRows.map { it.isDone })
        val plainRows = database.indexDao().getHeadlinesByFile("plain.org")
        assertEquals(listOf(false, true), plainRows.map { it.isDone })

        val groups = agendaRepository().load(today)
        assertEquals(
            listOf("Активная файловая", "Отменённая глобально", "Обычная задача"),
            groups.today.map { it.headline },
        )
    }

    /**
     * T-303 (S-031 FR-A5): the exact task from the owner's report — no
     * `SCHEDULED`, the date is written in the body. The real chain (mirror →
     * index pass → Room → agenda) must put it on the date, not into «Без даты».
     */
    @Test
    fun `a task dated only in its body reaches the agenda`() = runTest {
        writeMirrorFile(
            "home.org",
            (
                "** TODO корпоратив :calendar:\n" +
                    "   :PROPERTIES:\n" +
                    "   :CREATED_AT: [2026-12-05 Sat 11:06]\n" +
                    "   :END:\n" +
                    "\n" +
                    "<2026-12-14 Mon 19:00> время от балды\n"
                ).toByteArray(),
        )

        indexer().index()

        val row = database.indexDao().getHeadlinesByFile("home.org").single()
        assertEquals("<2026-12-14 Mon 19:00>", row.plannedDate)
        assertEquals("body", row.plannedKind)

        val groups = agendaRepository().load(today, weekEnd = LocalDate.of(2026, 12, 21))
        assertEquals(listOf("корпоратив"), groups.thisWeek.map { it.headline })
        assertEquals(emptyList<String>(), groups.noDate.map { it.headline })
        assertEquals(LocalTime.of(19, 0), groups.thisWeek.single().startTime)
    }

    /** T-232 (AC-9): a changed fallback setting reindexes the directive-less file. */
    @Test
    fun `a changed fallback setting changes isDone of files without a directive`() = runTest {
        writeMirrorFile(
            "plain.org",
            "* SHIPPED Отгружено\nSCHEDULED: <2026-03-10 Tue>\n".toByteArray(),
        )

        indexer().index()
        // The built-in fallback does not know SHIPPED → active.
        assertEquals(false, database.indexDao().getHeadlinesByFile("plain.org").single().isDone)

        settingsRepository.todoKeywordsSetting = "TODO NEXT | DONE SHIPPED"
        indexer().reset()
        indexer().index()

        assertEquals(true, database.indexDao().getHeadlinesByFile("plain.org").single().isDone)
        assertEquals(0, agendaRepository().load(today).totalCount)
    }

    /**
     * The real user file: a changed SCHEDULED must move the task out of
     * «просрочено» — the case the user reported (T-128).
     */
    @Test
    fun `the agenda follows a changed scheduled date in the real user file`() = runTest {
        val source = File("../test-fixtures/perf/home.org")
        assumeTrue("perf fixture home.org is not available", source.isFile)
        val original = source.readBytes()
        writeMirrorFile("home.org", original)

        indexer().index()

        val agendaDay = LocalDate.of(2026, 11, 13)
        val before = agendaRepository().load(agendaDay)
        assertTrue(
            "Задача должна быть «просроченной» до правки",
            before.overdue.any { it.headline == "пауербанк" },
        )

        // Правка SCHEDULED у «пауербанк» — как её делает редактор.
        val edited = String(original, Charsets.UTF_8)
            .replace(
                "SCHEDULED: <2026-11-08 Sun>",
                "SCHEDULED: <2026-11-14 Sat>",
            )
            .toByteArray()
        writeMirrorFile("home.org", edited)

        indexer().index()

        val after = agendaRepository().load(agendaDay)
        assertFalse(
            "Задача должна уйти из «просрочено»",
            after.overdue.any { it.headline == "пауербанк" },
        )
        assertTrue(
            "Задача должна быть в «неделе»",
            after.thisWeek.any { it.headline == "пауербанк" },
        )
    }

    private suspend fun plannedDate(path: String): String? =
        database.indexDao().getHeadlinesByFile(path).firstOrNull()?.plannedDate

    private fun writeMirrorFile(path: String, bytes: ByteArray) {
        mirrorStore.writeAtomically(rootId, path, bytes)
        FileStateStore(mirrorStore, rootId).upsert(
            listOf(
                FileStateUpdate(
                    relativePath = path,
                    fingerprint = FileFingerprint.of(bytes),
                    syncedAtEpochMillis = 1L,
                ),
            ),
        )
    }

    private val settingsRepository = FakeSettings()

    private fun indexer() = SafOrgIndexer(
        settingsRepository = settingsRepository,
        mirrorStore = mirrorStore,
        indexDao = database.indexDao(),
    )

    private fun agendaRepository() = RoomAgendaRepository(dao = database.indexDao())

    private class FakeSettings : FolderSettingsRepository {
        /** The S-021 fallback setting; `null` = the built-in set. */
        var todoKeywordsSetting: String? = null

        override suspend fun readFolderSettings(): FolderSettings = FolderSettings(
            folderUri = "content://tree/test",
            folderRootId = "primary:Org",
            todoKeywords = todoKeywordsSetting,
        )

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
