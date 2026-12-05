package com.example.andromacs.core.database

import androidx.room.Room
import com.example.andromacs.core.parser.AgendaDateKind
import java.time.LocalDate
import java.time.LocalTime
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
 * Robolectric tests for the Room-backed agenda (T-038; S-021 FR-9 ред. M50,
 * T-232).
 *
 * The agenda drops the rows whose **per-file** done flag is set: the index
 * computed it with the effective keyword set of each file, so the repository
 * reads no setting at all.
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
    fun `rows done per the built-in set are not agenda candidates`() = runTest {
        dao.replaceFile(
            file("a.org", "sha-a"),
            listOf(
                headline("a.org", 0, 0, "Todo", todo = "TODO", planned = "2026-03-10"),
                headline("a.org", 1, 2, "Done", todo = "DONE", planned = "2026-03-10", done = true),
                headline("a.org", 2, 4, "Cancelled", todo = "CANCELLED", planned = "2026-03-10", done = true),
                headline("a.org", 3, 6, "Cancel", todo = "CANCEL", planned = "2026-03-10", done = true),
            ),
        )

        val groups = repository().load(today)

        assertEquals(listOf("Todo"), groups.today.map { it.headline })
    }

    /**
     * AC-7: the agenda mixes files with different workflows. a.org uses
     * `TODO NEXT | DONE SHIPPED` (SHIPPED done, CANCELLED active), b.org the
     * built-in set (CANCELLED done) — the per-row flag decides, no setting.
     */
    @Test
    fun `the per-file done flag decides what is done across mixed files`() = runTest {
        dao.replaceFile(
            file("a.org", "sha-a"),
            listOf(
                headline("a.org", 0, 0, "Todo", todo = "TODO", planned = "2026-03-10"),
                headline("a.org", 1, 2, "Shipped", todo = "SHIPPED", planned = "2026-03-10", done = true),
                headline("a.org", 2, 4, "Cancelled per file", todo = "CANCELLED", planned = "2026-03-10"),
            ),
        )
        dao.replaceFile(
            file("b.org", "sha-b"),
            listOf(
                headline("b.org", 0, 0, "Cancelled per default", todo = "CANCELLED", planned = "2026-03-10", done = true),
            ),
        )

        val groups = repository().load(today)

        // The order follows the index (planned date, file, line): the shipped
        // task and b.org's cancelled one are dropped, a.org's cancelled stays.
        assertEquals(listOf("Todo", "Cancelled per file"), groups.today.map { it.headline })
        assertEquals(2, groups.droppedByDoneKeyword)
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

    /** T-303 (S-031 FR-A5): the body kind survives Room and shows as a dated row. */
    @Test
    fun `body kind reaches AgendaEntry dateKind and the dated group`() = runTest {
        dao.replaceFile(
            file("corporate.org", "sha-b"),
            listOf(
                headline(
                    "corporate.org",
                    0,
                    0,
                    "корпоратив",
                    todo = "TODO",
                    planned = "<2026-03-10 Tue 19:00>",
                    kind = "body",
                ),
            ),
        )

        val stored = dao.getHeadlinesByFile("corporate.org").single()
        assertEquals("body", stored.plannedKind)

        val groups = repository().load(today)
        val entry = groups.today.single()
        assertEquals("корпоратив", entry.headline)
        assertEquals(AgendaDateKind.BODY, entry.dateKind)
        assertEquals(LocalTime.of(19, 0), entry.startTime)
        assertEquals(0, groups.noDate.size)
    }

    /**
     * T-305 (S-031 FR-A6): a body date in the past is not overdue — it lands in
     * the dedicated `pastBody` bucket and keeps `isOverdue = false`, so the
     * today line can never print it with a `Sched. Nx:` tag.
     */
    @Test
    fun `past body row goes to pastBody and is not overdue`() = runTest {
        dao.replaceFile(
            file("calendar.org", "sha-c"),
            listOf(
                headline(
                    "calendar.org",
                    0,
                    0,
                    "День рождения",
                    todo = "TODO",
                    planned = "<2019-08-29 Thu +1y>",
                    kind = "body",
                ),
                headline(
                    "calendar.org",
                    1,
                    2,
                    "Просроченная",
                    todo = "TODO",
                    planned = "<2026-03-01 Sun>",
                    kind = "scheduled",
                ),
            ),
        )

        val groups = repository().load(today)

        assertEquals(listOf("Просроченная"), groups.overdue.map { it.headline })
        assertEquals(listOf("День рождения"), groups.pastBody.map { it.headline })
        assertEquals(false, groups.pastBody.single().isOverdue)
        assertEquals(0, groups.today.size)
        assertEquals(0, groups.droppedBeyondWeek)
    }

    /** T-249 (S-043 FR-13): a widened weekEnd loads future weeks into THIS_WEEK. */
    @Test
    fun `widened weekEnd includes future weeks while overdue stays anchored`() = runTest {
        dao.replaceFile(
            file("a.org", "sha-a"),
            listOf(
                headline("a.org", 0, 0, "Past", todo = "TODO", planned = "2026-03-01"),
                headline("a.org", 1, 2, "Today", todo = "TODO", planned = "2026-03-10"),
                headline("a.org", 2, 4, "ThisWeek", todo = "TODO", planned = "2026-03-12"),
                headline("a.org", 3, 6, "NextWeek", todo = "TODO", planned = "2026-03-18"),
                headline("a.org", 4, 8, "Beyond", todo = "TODO", planned = "2026-03-25"),
            ),
        )

        // Дефолтное окно (today+7): NextWeek/Beyond отсечены.
        val default = repository().load(today)
        assertEquals(listOf("ThisWeek"), default.thisWeek.map { it.headline })
        assertEquals(2, default.droppedBeyondWeek)

        // Расширенное окно (today+14): NextWeek загружен, Beyond всё ещё вне.
        val widened = repository().load(today, weekEnd = today.plusDays(14))
        assertEquals(listOf("ThisWeek", "NextWeek"), widened.thisWeek.map { it.headline })
        assertEquals(1, widened.droppedBeyondWeek)
        // Просрочка/сегодня — от реального today в обоих окнах.
        assertEquals(listOf("Past"), widened.overdue.map { it.headline })
        assertEquals(listOf("Today"), widened.today.map { it.headline })
    }

    private fun repository() = RoomAgendaRepository(dao = dao)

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
        done: Boolean = false,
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
        isDone = done,
    )
}
