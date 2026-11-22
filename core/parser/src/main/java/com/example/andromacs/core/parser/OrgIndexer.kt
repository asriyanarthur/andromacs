package com.example.andromacs.core.parser


/**
 * Snapshot of one mirror file used as indexer input (T-034).
 *
 * The fields mirror `FileFingerprint`/manifest metadata, but the JVM indexer
 * stays independent of `:core:io` and Android. Content equality ignores mtime
 * (ADR-0004/docs/06).
 */
data class IndexFile(
    val relativePath: String,
    val sha256Hex: String,
    val sizeBytes: Long,
    val mtimeMillis: Long? = null,
) {
    fun sameContent(other: IndexFile): Boolean =
        sha256Hex == other.sha256Hex && sizeBytes == other.sizeBytes
}

/**
 * A document read for indexing together with the **effective TODO keyword set
 * of its file** (T-232, S-021 FR-9 ред. M50): the reader owns the file text, so
 * it resolves `#+TODO:` → configured fallback once and hands the set to the
 * mapper ([OrgIndexMapper.map] computes the per-row done flag with it).
 */
data class OrgIndexDocument(
    val document: OrgDocument,
    val keywords: TodoKeywordSet = TodoKeywordSet.DEFAULT,
)

/** Reads a document from the mirror (or a fake in tests). */
fun interface OrgIndexDocumentReader {
    fun read(file: IndexFile): OrgIndexDocument
}

/** Re-reads the current fingerprint before committing an index write. */
fun interface OrgIndexFingerprintSource {
    /** `null` means the file disappeared; exceptions mean an unreadable file. */
    fun current(relativePath: String): IndexFile?
}

/** Persistent index boundary; the Room adapter implements it in `:app`. */
interface OrgIndexStore {
    fun getFile(relativePath: String): OrgFileIndexRow?

    fun listFiles(): List<OrgFileIndexRow>

    fun replaceFile(rows: OrgIndexRows)

    fun deleteFile(relativePath: String)
}

data class IndexProgress(
    val processed: Int,
    val total: Int,
    val relativePath: String,
)

data class IndexError(
    val relativePath: String,
    val message: String,
)

data class IndexResult(
    val indexed: Int = 0,
    val skipped: Int = 0,
    val removed: Int = 0,
    val errors: List<IndexError> = emptyList(),
    val cancelled: Boolean = false,
)

/**
 * Incremental indexer over the private mirror (S-006 FR-2/FR-3/FR-6, T-034).
 *
 * Per file:
 * 1. **skip** when the previous index fingerprint has the same content (no
 *    document read at all);
 * 2. **read + map** when new/changed;
 * 3. **re-check** the current fingerprint before writing — if the file changed
 *    during parsing, nothing is written and the next pass retries;
 * 4. write through [OrgIndexStore.replaceFile] (Room DAO is transactional).
 *
 * After the files loop, index rows whose path is no longer in the mirror are
 * removed. Errors are per-file and do not abort the remaining files.
 *
 * Cancellation is cooperative: [isCancelled] is checked between files and
 * before commits; a cancelled run returns [IndexResult.cancelled] without
 * pretending to be complete. The app worker converts that to a coroutine
 * cancellation.
 */
class OrgIndexer(
    private val store: OrgIndexStore,
    private val reader: OrgIndexDocumentReader,
    private val currentFingerprint: OrgIndexFingerprintSource,
    private val now: () -> Long = { System.currentTimeMillis() },
) {

    fun index(
        files: List<IndexFile>,
        onProgress: (IndexProgress) -> Unit = {},
        isCancelled: () -> Boolean = { false },
        /** Per-file statistics callback (T-131 diagnostics). */
        onFileIndexed: (OrgIndexRows) -> Unit = {},
    ): IndexResult {
        val ordered = files.sortedBy { it.relativePath }
        val currentPaths = ordered.mapTo(HashSet()) { it.relativePath }
        val errors = mutableListOf<IndexError>()
        var indexed = 0
        var skipped = 0
        var removed = 0

        for ((position, file) in ordered.withIndex()) {
            if (isCancelled()) {
                return IndexResult(indexed, skipped, removed, errors.toList(), cancelled = true)
            }
            onProgress(IndexProgress(position, ordered.size, file.relativePath))

            val previous = try {
                store.getFile(file.relativePath)
            } catch (error: Exception) {
                errors += IndexError(file.relativePath, error.message ?: error.javaClass.simpleName)
                continue
            }

            if (previous != null && previous.sameContent(file)) {
                skipped++
                continue
            }

            val source = try {
                reader.read(file)
            } catch (error: Exception) {
                errors += IndexError(file.relativePath, error.message ?: error.javaClass.simpleName)
                continue
            }

            if (isCancelled()) {
                return IndexResult(indexed, skipped, removed, errors.toList(), cancelled = true)
            }

            val checked = try {
                currentFingerprint.current(file.relativePath)
            } catch (error: Exception) {
                errors += IndexError(file.relativePath, error.message ?: error.javaClass.simpleName)
                continue
            }

            if (checked == null) {
                // The file disappeared while parsing; remove its old rows.
                try {
                    store.deleteFile(file.relativePath)
                    if (previous != null) removed++
                } catch (error: Exception) {
                    errors += IndexError(
                        file.relativePath,
                        error.message ?: error.javaClass.simpleName,
                    )
                }
                continue
            }

            if (!checked.sameContent(file)) {
                errors += IndexError(
                    file.relativePath,
                    "File changed while indexing; will retry on the next pass",
                )
                continue
            }

            val rows = try {
                OrgIndexMapper.map(
                    document = source.document,
                    relativePath = file.relativePath,
                    sha256Hex = file.sha256Hex,
                    sizeBytes = file.sizeBytes,
                    mtimeMillis = file.mtimeMillis,
                    syncedAtMillis = now(),
                    keywords = source.keywords,
                )
            } catch (error: Exception) {
                errors += IndexError(file.relativePath, error.message ?: error.javaClass.simpleName)
                continue
            }

            onFileIndexed(rows)

            try {
                store.replaceFile(rows)
                indexed++
            } catch (error: Exception) {
                errors += IndexError(file.relativePath, error.message ?: error.javaClass.simpleName)
            }
        }

        if (isCancelled()) {
            return IndexResult(indexed, skipped, removed, errors.toList(), cancelled = true)
        }

        val existing = try {
            store.listFiles()
        } catch (error: Exception) {
            errors += IndexError("", error.message ?: error.javaClass.simpleName)
            return IndexResult(indexed, skipped, removed, errors.toList())
        }

        for (row in existing) {
            if (row.relativePath in currentPaths) continue
            if (isCancelled()) {
                return IndexResult(indexed, skipped, removed, errors.toList(), cancelled = true)
            }
            try {
                store.deleteFile(row.relativePath)
                removed++
            } catch (error: Exception) {
                errors += IndexError(
                    row.relativePath,
                    error.message ?: error.javaClass.simpleName,
                )
            }
        }

        return IndexResult(indexed, skipped, removed, errors.toList())
    }

    private fun OrgFileIndexRow.sameContent(file: IndexFile): Boolean =
        sha256Hex == file.sha256Hex && sizeBytes == file.sizeBytes
}
