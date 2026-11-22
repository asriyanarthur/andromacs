package com.example.andromacs.core.database

import com.example.andromacs.feature.links.IdResolution
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests of the Room-backed id-link resolution (S-009 §18 FR-ID3/FR-ID4,
 * TC-8, T-234) with a FAKE DAO — the SQL order itself is covered by
 * [IndexDaoTest] on the real in-memory database.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RoomIdLinkRepositoryTest {

    /** Only [findByOrgId] is alive; every other DAO member would be a bug. */
    private class FakeDao(var rows: List<HeadlineEntity> = emptyList()) : IndexDao() {

        var lookups: List<String> = emptyList()
            private set

        override suspend fun findByOrgId(orgId: String): List<HeadlineEntity> {
            lookups += orgId
            return rows
        }

        override suspend fun upsertFile(file: OrgFileEntity): Unit = TODO()
        override suspend fun getFile(relativePath: String): OrgFileEntity? = TODO()
        override suspend fun getAllFiles(): List<OrgFileEntity> = TODO()
        override suspend fun countFiles(): Int = TODO()
        override suspend fun deleteFileRow(relativePath: String): Unit = TODO()
        override suspend fun insertHeadlines(headlines: List<HeadlineEntity>): Unit = TODO()
        override suspend fun deleteHeadlinesByFile(relativePath: String): Unit = TODO()
        override suspend fun getHeadlinesByFile(relativePath: String): List<HeadlineEntity> = TODO()
        override suspend fun getAllHeadlines(limit: Int): List<HeadlineEntity> = TODO()
        override suspend fun searchByTitle(query: String, limit: Int): List<HeadlineEntity> = TODO()
        override suspend fun getByTodo(keyword: String, limit: Int): List<HeadlineEntity> = TODO()
        override suspend fun getPlanned(limit: Int): List<HeadlineEntity> = TODO()
        override suspend fun getAgendaCandidates(limit: Int): List<HeadlineEntity> = TODO()
        override suspend fun countHeadlines(): Int = TODO()
        override suspend fun clearHeadlines(): Unit = TODO()
        override suspend fun clearFiles(): Unit = TODO()
    }

    private fun entity(filePath: String, headlineIndex: Int, startLine: Int, orgId: String) =
        HeadlineEntity(
            filePath = filePath,
            headlineIndex = headlineIndex,
            level = 1,
            todoKeyword = null,
            priority = null,
            title = "Цель",
            tags = "[]",
            startLine = startLine,
            endLine = startLine + 1,
            plannedDate = null,
            orgId = orgId,
        )

    @Test
    fun `found returns the file and the headline line`() = runTest {
        val dao = FakeDao(rows = listOf(entity("id-target.org", 2, 7, "uuid-1")))
        val repository = RoomIdLinkRepository(dao, UnconfinedTestDispatcher(testScheduler))

        assertEquals(
            IdResolution.Found(filePath = "id-target.org", startLine = 7),
            repository.resolve("uuid-1"),
        )
        assertEquals(listOf("uuid-1"), dao.lookups)
    }

    @Test
    fun `an unknown id is NotFound`() = runTest {
        val repository = RoomIdLinkRepository(FakeDao(), UnconfinedTestDispatcher(testScheduler))

        assertEquals(IdResolution.NotFound, repository.resolve("missing"))
    }

    /** FR-ID4: duplicates — the FIRST row of the DAO order, no chooser. */
    @Test
    fun `duplicates resolve to the first row of the DAO order`() = runTest {
        val dao = FakeDao(
            rows = listOf(
                entity("a.org", 1, 4, "dup"),
                entity("b.org", 0, 0, "dup"),
                entity("b.org", 2, 9, "dup"),
            ),
        )
        val repository = RoomIdLinkRepository(dao, UnconfinedTestDispatcher(testScheduler))

        assertEquals(
            IdResolution.Found(filePath = "a.org", startLine = 4),
            repository.resolve("dup"),
        )
    }

    @Test
    fun `a blank id never reaches the DAO`() = runTest {
        val dao = FakeDao(rows = listOf(entity("a.org", 0, 0, "")))
        val repository = RoomIdLinkRepository(dao, UnconfinedTestDispatcher(testScheduler))

        assertEquals(IdResolution.NotFound, repository.resolve(""))
        assertEquals(IdResolution.NotFound, repository.resolve("   "))
        assertTrue(dao.lookups.isEmpty())
    }

    /** FR-ID3: the query hops onto the IO dispatcher, not the caller's. */
    @Test
    fun `the query runs on the given io dispatcher`() = runTest {
        val recording = object : CoroutineDispatcher() {
            var dispatched = 0

            override fun dispatch(context: CoroutineContext, block: Runnable) {
                dispatched++
                block.run()
            }
        }
        val dao = FakeDao(rows = listOf(entity("a.org", 0, 0, "uuid-1")))
        val repository = RoomIdLinkRepository(dao, recording)

        repository.resolve("uuid-1")

        assertTrue("the DAO query must be dispatched off the caller", recording.dispatched > 0)
    }
}