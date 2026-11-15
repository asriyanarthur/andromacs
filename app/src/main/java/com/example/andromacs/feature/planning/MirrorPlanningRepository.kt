package com.example.andromacs.feature.planning

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.PlanningDate
import com.example.andromacs.core.editor.PlanningEdit
import com.example.andromacs.core.editor.PlanningEditResult
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.mirror.FileState
import com.example.andromacs.core.io.mirror.FileStateStore
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgDocumentReader
import com.example.andromacs.core.parser.TodoKeywordSet
import com.example.andromacs.core.settings.FolderSettingsRepository
import com.example.andromacs.feature.editor.EditorSaveRepository
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Native SCHEDULED/DEADLINE editing over the mirror + save pipeline
 * (S-038 FR-P2, T-210).
 *
 * The pattern is [com.example.andromacs.feature.todo.MirrorTodoCycleRepository]:
 * folder settings → mirror root, freshness (S-003 manifest) → [MIRROR_STALE],
 * parse ([LOAD_FAILED]), the pure [PlanningEdit] engine on the raw bytes and one
 * [EditorSaveRepository.save] call (NFR-3). The parsed headline only serves as
 * an existence check — the edit itself works on the raw lines.
 *
 * **Not verified:** Android/SAF path has no SDK/device here.
 */
class MirrorPlanningRepository(
    private val settingsRepository: FolderSettingsRepository,
    private val mirrorStore: MirrorStore,
    private val saveRepository: EditorSaveRepository,
    private val keywords: () -> TodoKeywordSet = { TodoKeywordSet.DEFAULT },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PlanningRepository {

    override suspend fun setPlanning(
        relativePath: String,
        headlineStartLine: Int,
        type: PlanningDate.Type,
        date: LocalDate?,
    ): PlanningOutcome = withContext(ioDispatcher) {
        when (val loaded = load(relativePath)) {
            LoadResult.Missing -> PlanningOutcome.Failed(PlanningFailure.LOAD_FAILED)
            LoadResult.Stale -> PlanningOutcome.Failed(PlanningFailure.MIRROR_STALE)
            LoadResult.Malformed -> PlanningOutcome.Failed(PlanningFailure.LOAD_FAILED)
            is LoadResult.Loaded -> apply(relativePath, loaded, headlineStartLine, type, date)
        }
    }

    private suspend fun apply(
        relativePath: String,
        loaded: LoadResult.Loaded,
        headlineStartLine: Int,
        type: PlanningDate.Type,
        date: LocalDate?,
    ): PlanningOutcome {
        findHeadline(loaded.document, headlineStartLine)
            ?: return PlanningOutcome.Failed(PlanningFailure.NOT_FOUND)
        val buffer = EditorBuffer.fromBytes(loaded.bytes)
        val result = if (date == null) {
            PlanningEdit.remove(buffer, headlineStartLine, type)
        } else {
            PlanningEdit.set(buffer, headlineStartLine, type, date)
        }
        val edited = when (result) {
            is PlanningEditResult.Success -> result.buffer
            // The parsed headline and the raw line disagree (the mirror changed
            // between the parse and the edit) — the same user-visible cause as
            // a missing headline: the model is stale.
            PlanningEditResult.HeadlineMissing ->
                return PlanningOutcome.Failed(PlanningFailure.NOT_FOUND)
        }
        return when (val outcome = saveRepository.save(relativePath, edited.toBytes())) {
            is SaveOutcome.Saved -> PlanningOutcome.Saved(date = date)
            is SaveOutcome.Conflict -> PlanningOutcome.Failed(PlanningFailure.CONFLICT)
            is SaveOutcome.Error -> PlanningOutcome.Failed(
                failure = if (outcome.code == SaveErrorCode.FILE_MISSING) {
                    PlanningFailure.FILE_MISSING
                } else {
                    PlanningFailure.SAVE_ERROR
                },
                detail = outcome.message,
            )
        }
    }

    private sealed interface LoadResult {
        data class Loaded(val bytes: ByteArray, val document: OrgDocument) : LoadResult
        data object Missing : LoadResult
        data object Stale : LoadResult

        /** The mirror bytes could not be parsed (LOAD_FAILED). */
        data object Malformed : LoadResult
    }

    private suspend fun load(relativePath: String): LoadResult {
        val rootId = currentRootId() ?: return LoadResult.Missing
        val bytes = readBytes(rootId, relativePath) ?: return LoadResult.Missing
        val manifest = FileStateStore(mirrorStore, rootId).load()
        if (!isCurrent(manifest, relativePath, bytes)) return LoadResult.Stale
        val document = try {
            OrgDocumentReader.read(
                input = bytes.inputStream(),
                path = relativePath,
                keywords = keywords(),
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            return LoadResult.Malformed
        }
        return LoadResult.Loaded(bytes, document)
    }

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
}
