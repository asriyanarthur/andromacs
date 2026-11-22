package com.example.andromacs.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

/**
 * DAO for the search/agenda cache (S-006 FR-1…FR-5, T-033).
 *
 * File and headline operations live in one DAO so [replaceFile] can be a true
 * `@Transaction`: upsert the file row, delete its old headlines and insert the
 * new rows atomically. A failed index pass never leaves a half-replaced file.
 */
@Dao
abstract class IndexDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertFile(file: OrgFileEntity)

    @Query("SELECT * FROM org_files WHERE relativePath = :relativePath")
    abstract suspend fun getFile(relativePath: String): OrgFileEntity?

    @Query("SELECT * FROM org_files ORDER BY relativePath")
    abstract suspend fun getAllFiles(): List<OrgFileEntity>

    @Query("SELECT COUNT(*) FROM org_files")
    abstract suspend fun countFiles(): Int

    @Query("DELETE FROM org_files WHERE relativePath = :relativePath")
    abstract suspend fun deleteFileRow(relativePath: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertHeadlines(headlines: List<HeadlineEntity>)

    @Query("DELETE FROM headlines WHERE filePath = :relativePath")
    abstract suspend fun deleteHeadlinesByFile(relativePath: String)

    @Query("SELECT * FROM headlines WHERE filePath = :relativePath ORDER BY startLine")
    abstract suspend fun getHeadlinesByFile(relativePath: String): List<HeadlineEntity>

    @Query("SELECT * FROM headlines ORDER BY filePath, startLine LIMIT :limit")
    abstract suspend fun getAllHeadlines(limit: Int): List<HeadlineEntity>

    @Query(
        "SELECT * FROM headlines WHERE title LIKE '%' || :query || '%' COLLATE NOCASE " +
            "ORDER BY filePath, startLine LIMIT :limit",
    )
    abstract suspend fun searchByTitle(query: String, limit: Int): List<HeadlineEntity>

    @Query(
        "SELECT * FROM headlines WHERE todoKeyword = :keyword " +
            "ORDER BY filePath, startLine LIMIT :limit",
    )
    abstract suspend fun getByTodo(keyword: String, limit: Int): List<HeadlineEntity>

    @Query(
        "SELECT * FROM headlines WHERE plannedDate IS NOT NULL " +
            "ORDER BY plannedDate, filePath, startLine LIMIT :limit",
    )
    abstract suspend fun getPlanned(limit: Int): List<HeadlineEntity>

    /**
     * The agenda candidates: every row with a TODO keyword.
     *
     * The rows done per their file's workflow are dropped by the pure selector
     * via the per-row `isDone` flag (S-021 FR-5 ред. M50, T-232). The SQL keeps
     * them so the selector's `droppedByDoneKeyword` diagnostics stay honest.
     */
    @Query(
        "SELECT * FROM headlines WHERE todoKeyword IS NOT NULL " +
            "ORDER BY plannedDate, filePath, startLine LIMIT :limit",
    )
    abstract suspend fun getAgendaCandidates(limit: Int): List<HeadlineEntity>

    @Query("SELECT COUNT(*) FROM headlines")
    abstract suspend fun countHeadlines(): Int

    /**
     * Headlines carrying the given `:ID:` property, in the deterministic
     * order (filePath, headlineIndex) — the first row is the id-link target
     * when the corpus has duplicates (S-009 §18 FR-ID1/FR-ID4, T-234).
     */
    @Query("SELECT * FROM headlines WHERE orgId = :orgId ORDER BY filePath, headlineIndex")
    abstract suspend fun findByOrgId(orgId: String): List<HeadlineEntity>

    @Query("DELETE FROM headlines")
    abstract suspend fun clearHeadlines()

    @Query("DELETE FROM org_files")
    abstract suspend fun clearFiles()

    /** Replaces all cached rows of one file atomically. */
    @Transaction
    open suspend fun replaceFile(file: OrgFileEntity, headlines: List<HeadlineEntity>) {
        require(headlines.all { it.filePath == file.relativePath }) {
            "All headlines must belong to ${file.relativePath}"
        }
        upsertFile(file)
        deleteHeadlinesByFile(file.relativePath)
        insertHeadlines(headlines)
    }

    /** Removes the file row and all its headlines atomically. */
    @Transaction
    open suspend fun deleteFile(relativePath: String) {
        deleteHeadlinesByFile(relativePath)
        deleteFileRow(relativePath)
    }

    /** Clears the whole cache (also used when the database is reset). */
    @Transaction
    open suspend fun clear() {
        clearHeadlines()
        clearFiles()
    }
}
