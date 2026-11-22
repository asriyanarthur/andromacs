package com.example.andromacs.core.database

import androidx.room.Room
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Robolectric DAO tests for the Room cache (T-033).
 *
 * **Not executed** in the current environment: `:app` needs an Android SDK.
 * The test is committed as a ready-to-run draft for the first SDK machine.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26])
class IndexDaoTest {

    private lateinit var database: AppDatabase
    private lateinit var dao: IndexDao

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
    fun `replaceFile upserts metadata and replaces headlines without duplicates`() = runTest {
        val first = file("notes.org", "sha-1")
        dao.replaceFile(
            first,
            listOf(
                headline("notes.org", 0, 2, "Alpha", todo = "TODO"),
                headline("notes.org", 1, 5, "Beta"),
            ),
        )
        assertEquals(1, dao.countFiles())
        assertEquals(2, dao.countHeadlines())
        assertEquals("sha-1", dao.getFile("notes.org")?.sha256Hex)

        dao.replaceFile(
            first.copy(sha256Hex = "sha-2"),
            listOf(headline("notes.org", 0, 3, "Gamma")),
        )

        assertEquals("sha-2", dao.getFile("notes.org")?.sha256Hex)
        assertEquals(1, dao.countHeadlines())
        assertEquals(listOf("Gamma"), dao.getHeadlinesByFile("notes.org").map { it.title })
    }

    @Test
    fun `deleteFile removes the file and its headlines`() = runTest {
        dao.replaceFile(
            file("a.org", "sha-a"),
            listOf(headline("a.org", 0, 0, "A")),
        )
        dao.replaceFile(
            file("b.org", "sha-b"),
            listOf(headline("b.org", 0, 0, "B")),
        )

        dao.deleteFile("a.org")

        assertNull(dao.getFile("a.org"))
        assertTrue(dao.getHeadlinesByFile("a.org").isEmpty())
        assertEquals(1, dao.countFiles())
        assertEquals(1, dao.countHeadlines())
    }

    @Test
    fun `clear removes both tables`() = runTest {
        dao.replaceFile(file("a.org", "sha-a"), listOf(headline("a.org", 0, 0, "A")))

        dao.clear()

        assertEquals(0, dao.countFiles())
        assertEquals(0, dao.countHeadlines())
    }

    @Test
    fun `search by title is case insensitive and respects the limit`() = runTest {
        dao.replaceFile(
            file("a.org", "sha-a"),
            listOf(
                headline("a.org", 0, 0, "Alpha"),
                headline("a.org", 1, 3, "alphabet"),
                headline("a.org", 2, 6, "Beta"),
            ),
        )

        assertEquals(
            listOf("Alpha", "alphabet"),
            dao.searchByTitle("ALPHA", limit = 10).map { it.title },
        )
        assertEquals(1, dao.searchByTitle("ALPHA", limit = 1).size)
    }

    @Test
    fun `todo and planned queries filter rows`() = runTest {
        dao.replaceFile(
            file("a.org", "sha-a"),
            listOf(
                headline("a.org", 0, 0, "Todo", todo = "TODO"),
                headline("a.org", 1, 2, "Done", todo = "DONE"),
                headline("a.org", 2, 4, "Scheduled", planned = "<2026-03-01 Sun>"),
            ),
        )

        assertEquals(listOf("Todo"), dao.getByTodo("TODO", limit = 10).map { it.title })
        assertEquals(listOf("Scheduled"), dao.getPlanned(limit = 10).map { it.title })
    }

    /** T-232 (S-021 FR-5, schema v3): the per-file done flag survives the DAO. */
    @Test
    fun `isDone is stored and returned by the DAO round-trip`() = runTest {
        dao.replaceFile(
            file("a.org", "sha-a"),
            listOf(
                headline("a.org", 0, 0, "Active", todo = "TODO"),
                headline("a.org", 1, 2, "Done per file", todo = "CANCEL", done = true),
            ),
        )

        val stored = dao.getHeadlinesByFile("a.org")
        assertEquals(listOf(false, true), stored.map { it.isDone })
        assertEquals(listOf(false, true), stored.map { it.toRow().isDone })
        // The agenda candidates keep done rows — the selector drops them.
        assertEquals(2, dao.getAgendaCandidates(limit = 10).size)
    }

    /**
     * T-234 (S-009 §18 FR-ID1/FR-ID4, schema v4): the id lookup is ordered by
     * (filePath, headlineIndex) — the first row is the deterministic target
     * when the corpus has duplicate `:ID:` values.
     */
    @Test
    fun `findByOrgId orders duplicates by filePath then headlineIndex`() = runTest {
        // Inserted b.org FIRST: the order must come from the query, not inserts.
        dao.replaceFile(
            file("b.org", "sha-b"),
            listOf(
                headline("b.org", 0, 0, "B first", orgId = "dup"),
                headline("b.org", 1, 2, "B second", orgId = "dup"),
            ),
        )
        dao.replaceFile(
            file("a.org", "sha-a"),
            listOf(
                headline("a.org", 0, 0, "A no id"),
                headline("a.org", 1, 4, "A target", orgId = "dup"),
                headline("a.org", 2, 8, "A other", orgId = "other"),
            ),
        )

        assertEquals(
            listOf("a.org" to 1, "b.org" to 0, "b.org" to 1),
            dao.findByOrgId("dup").map { it.filePath to it.headlineIndex },
        )
        assertEquals(listOf("A other"), dao.findByOrgId("other").map { it.title })
        assertTrue(dao.findByOrgId("missing").isEmpty())
        // Rows without an id (null) never match — not even an empty lookup.
        assertTrue(dao.findByOrgId("").isEmpty())
    }

    /** T-234 (FR-ID1): orgId survives the round-trip and a reindex drops it. */
    @Test
    fun `orgId survives the DAO round-trip and replaceFile`() = runTest {
        dao.replaceFile(
            file("a.org", "sha-a"),
            listOf(headline("a.org", 0, 0, "A", orgId = "uuid-1")),
        )

        val stored = dao.getHeadlinesByFile("a.org").single()
        assertEquals("uuid-1", stored.orgId)
        assertEquals("uuid-1", stored.toRow().orgId)

        // Reindex without the property: the derived value disappears.
        dao.replaceFile(file("a.org", "sha-a"), listOf(headline("a.org", 0, 0, "A")))
        assertNull(dao.getHeadlinesByFile("a.org").single().orgId)
        assertTrue(dao.findByOrgId("uuid-1").isEmpty())
    }

    @Test
    fun `replaceFile rejects headlines from another file`() = runTest {
        val failure = try {
            dao.replaceFile(
                file("a.org", "sha-a"),
                listOf(headline("b.org", 0, 0, "Wrong")),
            )
            null
        } catch (error: IllegalArgumentException) {
            error
        }

        assertTrue(failure is IllegalArgumentException)
        assertEquals(0, dao.countFiles())
        assertEquals(0, dao.countHeadlines())
    }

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
        done: Boolean = false,
        orgId: String? = null,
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
        isDone = done,
        orgId = orgId,
    )
}
