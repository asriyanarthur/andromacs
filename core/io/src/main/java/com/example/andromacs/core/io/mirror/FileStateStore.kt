package com.example.andromacs.core.io.mirror

import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.ScanPath
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/**
 * Manifest of the private mirror for one root (S-003 FR-3, T-017).
 *
 * **Where:** `<mirror>/<rootIdDirName>/state.tsv`, next to the mirrored files
 * and written through [MirrorStore.writeAtomically] (temp + rename). Reasons:
 * - the manifest belongs to one root and is deleted together with it by
 *   [MirrorStore.clearAll] (rebuildable mirror, S-003 FR-8);
 * - DataStore is global and would leave stale entries after a root is cleared;
 * - no new dependency and no cross-process database.
 *
 * **Format (line-oriented, UTF-8, v1):**
 * ```
 * andromacs-mirror-state<TAB>1
 * nextRevision<TAB>42
 * file<TAB><escaped relative path><TAB><sha256><TAB><size><TAB><mtime|-><TAB><revision><TAB><syncedAt>
 * ```
 * The only free-form field is the path; `\`, TAB, LF and CR are escaped as
 * `\\`, `\t`, `\n`, `\r`, so Unicode, quotes and even control characters
 * round-trip. Lines are sorted by path when written, making output stable.
 *
 * **Corruption policy:** a missing file, invalid UTF-8, unknown version or any
 * malformed record yields an empty [FileState] — the next sync rebuilds the
 * mirror instead of crashing (S-003 AC-6). `nextRevision` is self-healing:
 * `max(declaredNextRevision, maxFileRevision + 1)`.
 *
 * **Revisions:** every [upsert] assigns the next monotonic revision to each
 * entry; [remove] does not consume one. The counter is persisted.
 *
 * Thread-safe per instance (synchronized read-modify-write). Cross-process
 * access is out of scope: the Android app owns the mirror in one process.
 */
class FileStateStore(
    private val mirrorStore: MirrorStore,
    private val rootId: String,
) {

    private val lock = Any()

    /** Loads the manifest; missing or corrupt state is an empty snapshot. */
    fun load(): FileState = synchronized(lock) {
        val bytes = try {
            mirrorStore.read(rootId, STATE_FILE_NAME)
        } catch (error: IOException) {
            return FileState()
        }
        decode(bytes)
    }

    /**
     * Inserts or replaces [entries] and persists the manifest atomically.
     * Paths are normalized/validated; each entry gets the next revision.
     *
     * @throws IllegalArgumentException for unsafe relative paths
     */
    fun upsert(entries: List<FileStateUpdate>): FileState = synchronized(lock) {
        val current = load()
        if (entries.isEmpty()) return current

        var nextRevision = current.nextRevision
        val files = current.files.toMutableMap()
        for (entry in entries) {
            val path = requireSafePath(entry.relativePath)
            val revision = nextRevision
            nextRevision += 1
            files[path] = TrackedFile(
                relativePath = path,
                fingerprint = entry.fingerprint,
                revision = revision,
                syncedAtEpochMillis = entry.syncedAtEpochMillis,
            )
        }

        val updated = FileState(nextRevision = nextRevision, files = files.toMap())
        write(updated)
        updated
    }

    /**
     * Removes [relativePath] (if present) and persists the manifest. Missing
     * paths are a no-op and do not consume a revision.
     *
     * @throws IllegalArgumentException for unsafe relative paths
     */
    fun remove(relativePath: String): FileState = synchronized(lock) {
        val current = load()
        val path = requireSafePath(relativePath)
        if (path !in current.files) return current

        val updated = current.copy(files = current.files - path)
        write(updated)
        updated
    }

    /**
     * Refreshes only the SAF metadata (mtime) of an existing entry without
     * consuming a revision (T-018). Used for mtime-only changes where the
     * content hash is unchanged.
     *
     * @throws IllegalArgumentException for unsafe paths or when the new
     *   fingerprint has different content (sha/size) from the tracked one
     */
    fun updateMetadata(
        relativePath: String,
        fingerprint: FileFingerprint,
        syncedAtEpochMillis: Long,
    ): FileState = synchronized(lock) {
        val current = load()
        val path = requireSafePath(relativePath)
        val existing = current.files[path] ?: return current
        require(existing.fingerprint.sameContent(fingerprint)) {
            "updateMetadata cannot change content for $path"
        }

        val updatedFile = existing.copy(
            fingerprint = fingerprint,
            syncedAtEpochMillis = syncedAtEpochMillis,
        )
        val updated = current.copy(files = current.files + (path to updatedFile))
        write(updated)
        updated
    }

    /**
     * Removes all [relativePaths] in one atomic manifest write (T-018, used
     * for files deleted from SAF). Missing paths are ignored.
     *
     * @throws IllegalArgumentException for unsafe paths
     */
    fun removeAll(relativePaths: Collection<String>): FileState = synchronized(lock) {
        val current = load()
        val paths = relativePaths.map { path -> requireSafePath(path) }.toSet()
        val present = paths.filter { path -> path in current.files }.toSet()
        if (present.isEmpty()) return current

        val updated = current.copy(files = current.files - present)
        write(updated)
        updated
    }

    private fun write(state: FileState) {
        mirrorStore.ensureRoot(rootId)
        mirrorStore.writeAtomically(
            rootId = rootId,
            relativePath = STATE_FILE_NAME,
            content = encode(state).toByteArray(Charsets.UTF_8),
        )
    }

    private fun requireSafePath(relativePath: String): String {
        val normalized = ScanPath.normalize(relativePath)
            ?: throw IllegalArgumentException("Unsafe manifest path: $relativePath")
        require(normalized.isNotEmpty()) { "Manifest path must not be empty" }
        return normalized
    }

    private fun decode(bytes: ByteArray): FileState =
        runCatching { parse(bytes) }.getOrNull() ?: FileState()

    private fun parse(bytes: ByteArray): FileState {
        val text = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()

        val lines = text.split('\n').map { line -> line.removeSuffix("\r") }
        require(lines.isNotEmpty() && lines[0] == HEADER) { "Unknown manifest header" }
        require(lines.size >= 2) { "Missing nextRevision line" }

        val revisionLine = lines[1].split('\t')
        require(revisionLine.size == 2 && revisionLine[0] == NEXT_REVISION_KEY) {
            "Malformed nextRevision line"
        }
        val declaredNextRevision = revisionLine[1].toLong()

        val files = linkedMapOf<String, TrackedFile>()
        var maxFileRevision = 0L
        for (line in lines.drop(2)) {
            if (line.isEmpty()) continue
            val fields = line.split('\t', limit = 7)
            require(fields.size == 7 && fields[0] == FILE_RECORD) { "Malformed file record" }

            val path = unescape(fields[1])
            require(path.isNotEmpty() && ScanPath.normalize(path) == path) {
                "Unsafe path in manifest: $path"
            }
            val sha256 = fields[2]
            require(sha256.length == 64 && sha256.all { char -> char.isHexDigit() }) {
                "Malformed sha256 in manifest"
            }
            val sizeBytes = fields[3].toLong()
            require(sizeBytes >= 0) { "Negative size in manifest" }
            val lastModified = if (fields[4] == NULL_FIELD) null else fields[4].toLong()
            val revision = fields[5].toLong()
            require(revision >= 0) { "Negative revision in manifest" }
            val syncedAt = fields[6].toLong()
            require(path !in files) { "Duplicate path in manifest: $path" }

            files[path] = TrackedFile(
                relativePath = path,
                fingerprint = FileFingerprint(
                    sha256Hex = sha256.lowercase(),
                    sizeBytes = sizeBytes,
                    lastModifiedEpochMillis = lastModified,
                ),
                revision = revision,
                syncedAtEpochMillis = syncedAt,
            )
            maxFileRevision = maxOf(maxFileRevision, revision)
        }

        val effectiveNextRevision = maxOf(declaredNextRevision, maxFileRevision + 1)
        require(effectiveNextRevision >= 1) { "Invalid nextRevision" }
        return FileState(nextRevision = effectiveNextRevision, files = files)
    }

    private fun encode(state: FileState): String = buildString {
        append(HEADER).append('\n')
        append(NEXT_REVISION_KEY).append('\t').append(state.nextRevision).append('\n')
        for (file in state.files.values.sortedBy { tracked -> tracked.relativePath }) {
            append(FILE_RECORD).append('\t')
            append(escape(file.relativePath)).append('\t')
            append(file.fingerprint.sha256Hex).append('\t')
            append(file.fingerprint.sizeBytes).append('\t')
            append(file.fingerprint.lastModifiedEpochMillis?.toString() ?: NULL_FIELD).append('\t')
            append(file.revision).append('\t')
            append(file.syncedAtEpochMillis).append('\n')
        }
    }

    companion object {
        /** Manifest file name inside the mirror root. */
        const val STATE_FILE_NAME = "state.tsv"

        /** Format version in the header. */
        const val FORMAT_VERSION = 1

        private const val HEADER = "andromacs-mirror-state\t1"
        private const val NEXT_REVISION_KEY = "nextRevision"
        private const val FILE_RECORD = "file"
        private const val NULL_FIELD = "-"
    }
}

private fun escape(value: String): String = buildString(value.length) {
    for (char in value) {
        when (char) {
            '\\' -> append("\\\\")
            '\t' -> append("\\t")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            else -> append(char)
        }
    }
}

private fun unescape(value: String): String = buildString(value.length) {
    var index = 0
    while (index < value.length) {
        val char = value[index]
        if (char != '\\') {
            append(char)
            index += 1
            continue
        }
        require(index + 1 < value.length) { "Dangling escape in manifest path" }
        when (value[index + 1]) {
            '\\' -> append('\\')
            't' -> append('\t')
            'n' -> append('\n')
            'r' -> append('\r')
            else -> throw IllegalArgumentException("Unknown escape in manifest path")
        }
        index += 2
    }
}

private fun Char.isHexDigit(): Boolean =
    this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'
