package com.example.andromacs.feature.todo

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.TodoEditResult
import com.example.andromacs.core.editor.TodoKeywordEdit
import com.example.andromacs.core.editor.TodoTarget
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.mirror.FileState
import com.example.andromacs.core.io.mirror.FileStateStore
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.parser.Headline
import com.example.andromacs.core.parser.OrgDocument
import com.example.andromacs.core.parser.OrgDocumentReader
import com.example.andromacs.core.parser.OrgTodoKeywords
import com.example.andromacs.core.parser.TodoKeywordSet
import com.example.andromacs.core.settings.FolderSettingsRepository
import com.example.andromacs.feature.editor.EditorSaveRepository
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Native TODO/DONE cycle over the mirror + save pipeline (S-037 FR-T4, T-204).
 *
 * The pattern is [com.example.andromacs.feature.clock.MirrorClockRepository]:
 * folder settings → mirror root, freshness (S-003 manifest) → [MIRROR_STALE],
 * parse ([LOAD_FAILED]), the pure [TodoKeywordEdit] engine on the raw bytes and
 * one [EditorSaveRepository.save] call (NFR-2: exactly one write). The keyword
 * order is the `all` of the **effective set of the file** (S-037 FR-T2 ред.
 * M50, S-021 FR-11, T-232): its `#+TODO:` directive wins; [keywords] — a lambda
 * over the app-wide cache — is only the fallback for files without a directive,
 * so a changed S-021 setting applies without rebuilding the repository.
 *
 * **Not verified:** Android/SAF path has no SDK/device here.
 */
class MirrorTodoCycleRepository(
    private val settingsRepository: FolderSettingsRepository,
    private val mirrorStore: MirrorStore,
    private val saveRepository: EditorSaveRepository,
    private val keywords: () -> TodoKeywordSet = { TodoKeywordSet.DEFAULT },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : TodoCycleRepository {

    override suspend fun cycle(
        relativePath: String,
        headlineStartLine: Int,
    ): TodoCycleOutcome = withContext(ioDispatcher) {
        when (val loaded = load(relativePath)) {
            LoadResult.Missing -> TodoCycleOutcome.Failed(TodoFailure.LOAD_FAILED)
            LoadResult.Stale -> TodoCycleOutcome.Failed(TodoFailure.MIRROR_STALE)
            LoadResult.Malformed -> TodoCycleOutcome.Failed(TodoFailure.LOAD_FAILED)
            is LoadResult.Loaded -> apply(relativePath, loaded, headlineStartLine)
        }
    }

    private suspend fun apply(
        relativePath: String,
        loaded: LoadResult.Loaded,
        headlineStartLine: Int,
    ): TodoCycleOutcome {
        val headline = findHeadline(loaded.document, headlineStartLine)
            ?: return TodoCycleOutcome.Failed(TodoFailure.NOT_FOUND)
        val from = headline.todoKeyword
        // T-232: the cycle order is the effective set of THIS file (S-037
        // FR-T2 ред. M50) — resolved from its text at load time.
        val next = loaded.keywords.nextOf(from)
        val result = TodoKeywordEdit.apply(
            buffer = EditorBuffer.fromBytes(loaded.bytes),
            target = TodoTarget(startLine = headline.startLine, currentKeyword = from),
            nextKeyword = next,
        )
        val buffer = when (result) {
            is TodoEditResult.Success -> result.buffer
            // The parsed headline and the raw line disagree (the mirror changed
            // between the parse and the edit) — the same user-visible cause as
            // a missing headline: the model is stale.
            TodoEditResult.HeadlineMissing -> return TodoCycleOutcome.Failed(TodoFailure.NOT_FOUND)
            TodoEditResult.MalformedHeadline -> return TodoCycleOutcome.Failed(TodoFailure.NOT_FOUND)
        }
        return when (val outcome = saveRepository.save(relativePath, buffer.toBytes())) {
            is SaveOutcome.Saved -> TodoCycleOutcome.Saved(from = from, to = next)
            is SaveOutcome.Conflict -> TodoCycleOutcome.Failed(TodoFailure.CONFLICT)
            is SaveOutcome.Error -> TodoCycleOutcome.Failed(
                failure = if (outcome.code == SaveErrorCode.FILE_MISSING) {
                    TodoFailure.FILE_MISSING
                } else {
                    TodoFailure.SAVE_ERROR
                },
                detail = outcome.message,
            )
        }
    }

    private sealed interface LoadResult {
        data class Loaded(
            val bytes: ByteArray,
            val document: OrgDocument,
            /** Effective TODO keyword set of the file (T-232). */
            val keywords: TodoKeywordSet,
        ) : LoadResult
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
        // T-232 (S-021 FR-11): the file's own #+TODO: directive wins over the
        // app fallback; the reader parses with the same effective set.
        val effective = OrgTodoKeywords.effectiveSet(
            text = String(bytes, Charsets.UTF_8),
            configured = keywords(),
        )
        val document = try {
            OrgDocumentReader.read(
                input = bytes.inputStream(),
                path = relativePath,
                keywords = effective,
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            return LoadResult.Malformed
        }
        return LoadResult.Loaded(bytes, document, effective)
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
