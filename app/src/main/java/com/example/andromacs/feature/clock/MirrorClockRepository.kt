package com.example.andromacs.feature.clock

import com.example.andromacs.core.editor.ClockEngine
import com.example.andromacs.core.editor.ClockResult
import com.example.andromacs.core.editor.ClockTarget
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.mirror.FileState
import com.example.andromacs.core.io.mirror.FileStateStore
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgDocumentReader
import com.example.andromacs.core.settings.FolderSettingsRepository
import com.example.andromacs.feature.editor.EditorSaveRepository
import java.io.IOException
import java.time.Duration
import java.time.LocalDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Native clocking over the mirror + save pipeline (S-009 FR-3, T-052).
 *
 * `now` is injectable so tests and screens can control the timestamp; the app
 * uses the device-local time. `clockOut` closes the single active clock inside
 * the given file; if the active clock belongs to another file the UI shows
 * [ClockFailure.NO_ACTIVE_CLOCK] (v1 keeps one active clock per file).
 *
 * **Not verified:** Android/SAF path has no SDK/device here.
 */
class MirrorClockRepository(
    private val settingsRepository: FolderSettingsRepository,
    private val mirrorStore: MirrorStore,
    private val saveRepository: EditorSaveRepository,
    private val now: () -> LocalDateTime = { LocalDateTime.now() },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ClockRepository {

    override suspend fun clockIn(
        relativePath: String,
        headlineStartLine: Int,
    ): ClockOutcome = mutate(relativePath) { buffer, document ->
        val headline = findHeadline(document, headlineStartLine)
            ?: return@mutate ClockOutcome.Failed(ClockFailure.NOT_FOUND)
        when (
            val result = ClockEngine.clockIn(
                buffer,
                headline.target(),
                now(),
            )
        ) {
            is ClockResult.Success -> apply(relativePath, result.buffer)
            ClockResult.AlreadyClocked -> ClockOutcome.Failed(ClockFailure.ALREADY_CLOCKED)
            ClockResult.NoActiveClock -> ClockOutcome.Unchanged
            ClockResult.HeadlineMissing -> ClockOutcome.Failed(ClockFailure.NOT_FOUND)
            ClockResult.MalformedLogbook -> ClockOutcome.Failed(ClockFailure.MALFORMED_LOGBOOK)
        }
    }

    override suspend fun clockOut(relativePath: String): ClockOutcome =
        mutate(relativePath) { buffer, _ ->
            when (val result = ClockEngine.clockOut(buffer, now())) {
                is ClockResult.Success -> apply(relativePath, result.buffer)
                ClockResult.NoActiveClock -> ClockOutcome.Failed(ClockFailure.NO_ACTIVE_CLOCK)
                ClockResult.AlreadyClocked -> ClockOutcome.Unchanged
                ClockResult.HeadlineMissing -> ClockOutcome.Failed(ClockFailure.NOT_FOUND)
                ClockResult.MalformedLogbook -> ClockOutcome.Failed(ClockFailure.MALFORMED_LOGBOOK)
            }
        }

    /**
     * S-052 FR-1: closes the active clock in ANY mirrored file. The manifest
     * gives the set of tracked org files; the first file with an open CLOCK is
     * saved through the same pipeline (conflict detection included).
     */
    override suspend fun clockOutAny(): ClockOutcome = withContext(ioDispatcher) {
        val rootId = currentRootId()
            ?: return@withContext ClockOutcome.Failed(ClockFailure.LOAD_FAILED)
        val manifest = FileStateStore(mirrorStore, rootId).load()
        var malformed = false
        var stale = false
        for (path in manifest.files.keys.sorted()) {
            val bytes = readBytes(rootId, path) ?: continue
            val buffer = EditorBuffer.fromBytes(bytes)
            // S-052 FR-1: `ClockEngine.clockOut` only looks for an open
            // `CLOCK:` line and cannot report a broken drawer, so the global
            // resolver checks the structure itself before touching the file.
            if (hasMalformedLogbook(buffer)) {
                malformed = true
                continue
            }
            val current = isCurrent(manifest, path, bytes)
            when (val result = ClockEngine.clockOut(buffer, now())) {
                is ClockResult.Success -> {
                    // Never write a stale mirror buffer over a newer external
                    // file: SavePipeline compares the external file with the
                    // manifest, not with the bytes passed here.
                    if (current) return@withContext apply(path, result.buffer)
                    stale = true
                }

                ClockResult.NoActiveClock -> Unit
                ClockResult.MalformedLogbook -> malformed = true
                ClockResult.AlreadyClocked,
                ClockResult.HeadlineMissing,
                -> Unit
            }
        }
        when {
            malformed -> ClockOutcome.Failed(ClockFailure.MALFORMED_LOGBOOK)
            stale -> ClockOutcome.Failed(ClockFailure.MIRROR_STALE)
            else -> ClockOutcome.Failed(ClockFailure.NO_ACTIVE_CLOCK)
        }
    }

    /**
     * A `:LOGBOOK:` drawer without a closing `:END:` (S-052 FR-1). Line-based,
     * like the engine's own drawer lookup; a literal `:LOGBOOK:` inside a src
     * block is a documented v1 limit of the same scanner.
     */
    private fun hasMalformedLogbook(buffer: EditorBuffer): Boolean {
        var open = 0
        for (index in 0 until buffer.lineCount) {
            when {
                buffer[index].trim().equals(LOGBOOK, ignoreCase = true) -> open++
                open > 0 && buffer[index].trim().equals(DRAWER_END, ignoreCase = true) -> open--
            }
        }
        return open > 0
    }

    override suspend fun totals(relativePath: String): Map<Int, Duration> =
        withContext(ioDispatcher) {
            val loaded = load(relativePath) as? LoadResult.Loaded
                ?: return@withContext emptyMap()
            val buffer = EditorBuffer.fromBytes(loaded.bytes)
            val totals = LinkedHashMap<Int, Duration>()
            forEachHeadline(loaded.document.roots) { headline ->
                val total = ClockEngine.totalTime(buffer, headline.target())
                if (!total.isZero && !total.isNegative) totals[headline.startLine] = total
            }
            totals
        }

    private suspend fun mutate(
        relativePath: String,
        operation: suspend (EditorBuffer, OrgDocument) -> ClockOutcome,
    ): ClockOutcome = withContext(ioDispatcher) {
        when (val loaded = load(relativePath)) {
            is LoadResult.Loaded -> operation(
                EditorBuffer.fromBytes(loaded.bytes),
                loaded.document,
            )

            LoadResult.Missing -> ClockOutcome.Failed(ClockFailure.LOAD_FAILED)
            LoadResult.Stale -> ClockOutcome.Failed(ClockFailure.MIRROR_STALE)
        }
    }

    private suspend fun apply(relativePath: String, buffer: EditorBuffer): ClockOutcome =
        when (val outcome = saveRepository.save(relativePath, buffer.toBytes())) {
            is SaveOutcome.Saved -> ClockOutcome.Saved
            is SaveOutcome.Conflict -> ClockOutcome.Failed(ClockFailure.CONFLICT)
            is SaveOutcome.Error -> ClockOutcome.Failed(
                if (outcome.code == SaveErrorCode.FILE_MISSING) {
                    ClockFailure.FILE_MISSING
                } else {
                    ClockFailure.SAVE_ERROR
                },
            )
        }

    private sealed interface LoadResult {
        data class Loaded(val bytes: ByteArray, val document: OrgDocument) : LoadResult
        data object Missing : LoadResult
        data object Stale : LoadResult
    }

    private suspend fun load(relativePath: String): LoadResult {
        val rootId = currentRootId() ?: return LoadResult.Missing
        val bytes = readBytes(rootId, relativePath) ?: return LoadResult.Missing
        val manifest = FileStateStore(mirrorStore, rootId).load()
        if (!isCurrent(manifest, relativePath, bytes)) return LoadResult.Stale
        val document = OrgDocumentReader.read(bytes.inputStream(), path = relativePath)
        return LoadResult.Loaded(bytes, document)
    }

    private fun Headline.target(): ClockTarget =
        ClockTarget(startLine = startLine, endLineExclusive = endLine)

    private fun isCurrent(manifest: FileState, path: String, bytes: ByteArray): Boolean {
        val tracked = manifest[path] ?: return false
        return tracked.fingerprint.sameContent(FileFingerprint.of(bytes))
    }

    private fun findHeadline(document: OrgDocument, startLine: Int): Headline? {
        var found: Headline? = null
        forEachHeadline(document.roots) { headline ->
            if (headline.startLine == startLine) found = headline
        }
        return found
    }

    private fun forEachHeadline(roots: List<Headline>, action: (Headline) -> Unit) {
        for (headline in roots) {
            action(headline)
            forEachHeadline(headline.children, action)
        }
    }

    private fun readBytes(rootId: String, path: String): ByteArray? = try {
        mirrorStore.read(rootId, path)
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: IOException) {
        null
    }

    private suspend fun currentRootId(): String? = try {
        settingsRepository.readFolderSettings().folderRootId?.takeUnless { it.isBlank() }
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        null
    }

    private companion object {
        private const val LOGBOOK = ":LOGBOOK:"
        private const val DRAWER_END = ":END:"
    }
}
