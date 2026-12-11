package com.example.andromacs.feature.occur

import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.OccurApplyPlan
import com.example.andromacs.core.editor.OccurApplyTargetKind
import com.example.andromacs.core.editor.OccurEditApply
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.mirror.FileStateStore
import com.example.andromacs.core.io.mirror.MirrorStore
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.settings.FolderSettingsRepository
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.buffer.BufferView
import com.example.andromacs.feature.buffer.OccurSnapshot
import com.example.andromacs.feature.editor.EditorSaveRepository
import com.example.andromacs.feature.editor.EditorState
import com.example.andromacs.feature.editor.EditorViewModel
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reason of a REFUSED occur-edit apply (S-065 FR-5, ADR-0026 п.3, T-368).
 * A refusal is a value, never an exception; the whole package is dropped and
 * nothing is written — partial application does not exist (OQ-S065-3).
 */
enum class OccurApplyRefusal {
    /** Stale token, file path: the mirror revision moved since the scan. */
    SOURCE_REVISION_CHANGED,

    /** Stale token, buffer path: the editor buffer was edited since the scan. */
    BUFFER_EDITED,

    /**
     * The scan carries NO buffer token (an outline/file scan) while the live
     * editor buffer of the file is DIRTY: there is no baseline to tell
     * «edited since the scan» from «dirty all along», and the snapshot lines
     * describe the file, not the buffer (ревью M86, находка 3).
     */
    BUFFER_DIRTY,

    /** The mirror bytes do not match the manifest (external edit not synced). */
    MIRROR_STALE,

    /** The save pipeline rejected the write (fingerprint CAS). */
    CONFLICT,

    /** Content guard: a dirty line no longer reads the snapshot text. */
    LINE_CHANGED,

    /** Content guard: a dirty line is outside the source (source shrank). */
    LINE_MISSING,

    /**
     * The edited line carries a lone `\r` inherited from the source: the
     * write primitive would turn it into a line break (ревью M86, находка 8).
     */
    LINE_UNSUPPORTED,

    /** No live editor buffer and no file revision to apply to. */
    SOURCE_UNAVAILABLE,

    /** The write failed (provider/permission/file missing). */
    SAVE_ERROR,
    ;

    /** Token of the journal record `ui.occur.edit_apply refused=<token>`. */
    val token: String get() = name.lowercase()
}

/** Outcome of one occur-edit apply (S-065 FR-5, T-368). */
sealed interface OccurApplyOutcome {

    /**
     * The package is applied; [snapshot] is the UPDATED snapshot for the
     * registry slot (texts, rescanned spans, metadata — ред. F-5 ревью).
     * [toBuffer] — the lines went into the live editor buffer (the file is
     * NOT written: the owner saves it in the editor).
     */
    data class Applied(
        val snapshot: OccurSnapshot,
        val count: Int,
        val toBuffer: Boolean,
    ) : OccurApplyOutcome

    data class Refused(val reason: OccurApplyRefusal) : OccurApplyOutcome
}

/** Bytes of the file source as the mirror holds them (T-368). */
class OccurFileSource(
    val bytes: ByteArray,
    /**
     * The bytes match the manifest fingerprint (S-003). `false` — the mirror
     * is not in sync with what the app knows about the external file: editing
     * on top of it could overwrite an external change, so it is refused.
     */
    val fresh: Boolean,
)

/**
 * File-path source of the occur-edit apply (S-065 FR-5, T-368): the mirror
 * bytes in, ONE save-pipeline write out. An interface so the ViewModel and
 * the instrumented harness run on fakes (the
 * [com.example.andromacs.feature.editor.EditorDocumentRepository] pattern).
 */
interface OccurEditFileStore {

    /** Current source of [path], or `null` — the file is not available. */
    suspend fun read(path: String): OccurFileSource?

    /** Writes the edited file through the save pipeline (fingerprint CAS). */
    suspend fun write(path: String, bytes: ByteArray): SaveOutcome
}

/**
 * Production [OccurEditFileStore] (the
 * [com.example.andromacs.feature.planning.MirrorPlanningRepository] pattern):
 * folder settings → mirror root → [MirrorStore.read] → freshness against the
 * manifest (S-003); the write is the ordinary [EditorSaveRepository.save]
 * (mirror → revision → SAF, atomic replace, index invalidation).
 */
class MirrorOccurEditFileStore(
    private val settingsRepository: FolderSettingsRepository,
    private val mirrorStore: MirrorStore,
    private val saveRepository: EditorSaveRepository,
) : OccurEditFileStore {

    override suspend fun read(path: String): OccurFileSource? = try {
        val rootId = settingsRepository.readFolderSettings().folderRootId
            ?.takeUnless { it.isBlank() } ?: return null
        val bytes = mirrorStore.read(rootId, path)
        val tracked = FileStateStore(mirrorStore, rootId).load()[path]
        OccurFileSource(
            bytes = bytes,
            fresh = tracked != null && tracked.fingerprint.sameContent(FileFingerprint.of(bytes)),
        )
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: IOException) {
        // Mirror file not found / unreadable — the source is unavailable.
        null
    } catch (_: Exception) {
        null
    }

    override suspend fun write(path: String, bytes: ByteArray): SaveOutcome =
        saveRepository.save(path, bytes)
}

/**
 * Apply of one occur-edit package to its source (S-065 FR-5, ADR-0026 п.2/3/7,
 * T-368). The target is RESOLVED AT APPLY TIME and the conflict detection is
 * strictly ordered — stale token → content guard → freshness/CAS — and
 * all-or-nothing:
 *
 * 1. **Stale token (file):** the current mirror revision differs from
 *    [OccurSnapshot.sourceRevision] (both known) → the whole package is
 *    refused BEFORE any content check (an external line insertion shifts the
 *    line numbers: «number + text» alone would not catch duplicates).
 * 2. **Target:** a live editor buffer of the file is the source of truth
 *    (ADR-0020) — unless it is CLEAN and loaded at another mirror revision
 *    (behind the file: the mirror is newer, the buffer reloads on its next
 *    entry anyway). Buffer path: **stale token (buffer)** — the editor's edit
 *    counter moved since the scan → refused; a scan WITHOUT a counter (an
 *    outline/file scan) over a DIRTY buffer is refused too (no baseline);
 *    then the content guard, then ONE undo record of the editor
 *    ([EditorViewModel.applyOccurEdits]).
 * 3. **File path:** needs [OccurSnapshot.sourceRevision] (`null` — the source
 *    is unavailable: «откройте файл или повторите occur»); mirror bytes →
 *    pure plan (content guard) → freshness mirror vs manifest → one
 *    save-pipeline write with its ordinary fingerprint CAS.
 *
 * The buffer path runs on the caller's (main) thread — the editor ViewModel
 * is main-confined; the file path switches to [ioDispatcher] itself.
 */
class OccurEditApplier(
    private val registry: BufferRegistry,
    private val fileStore: OccurEditFileStore?,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    /**
     * Applies [edits] (absolute line → edited text) of the package edited
     * over [snapshot]. [currentRevision] is the CURRENT mirror revision of the
     * source file (read once by the caller, off the main thread).
     */
    suspend fun apply(
        snapshot: OccurSnapshot,
        edits: Map<Int, String>,
        currentRevision: Long?,
    ): OccurApplyOutcome {
        val scanRevision = snapshot.sourceRevision
        if (scanRevision != null && currentRevision != null && scanRevision != currentRevision) {
            return OccurApplyOutcome.Refused(OccurApplyRefusal.SOURCE_REVISION_CHANGED)
        }

        val editor = registry.editor(snapshot.sourcePath)
        val loaded = editor?.state?.value as? EditorState.Loaded
        val bufferRevision = editor?.loadedMirrorRevision
        val behind = loaded != null &&
            !loaded.buffer.isDirty &&
            bufferRevision != null &&
            currentRevision != null &&
            bufferRevision != currentRevision
        if (editor != null && loaded != null && !behind) {
            return applyToBuffer(snapshot, edits, editor)
        }
        return applyToFile(snapshot, edits)
    }

    /** Buffer path — main thread (the editor ViewModel is main-confined). */
    private fun applyToBuffer(
        snapshot: OccurSnapshot,
        edits: Map<Int, String>,
        editor: EditorViewModel,
    ): OccurApplyOutcome {
        // Non-null: the caller resolved the loaded state before (apply).
        val loaded = checkNotNull(editor.state.value as? EditorState.Loaded)
        val scanCount = snapshot.sourceEditCount
        if (scanCount != null && editor.editCount != scanCount) {
            return OccurApplyOutcome.Refused(OccurApplyRefusal.BUFFER_EDITED)
        }
        if (scanCount == null && loaded.buffer.isDirty) {
            // No baseline token + unsaved buffer edits: the snapshot lines are
            // the FILE's, the buffer is not — nothing can prove they still
            // line up (duplicates pass the content guard).
            return OccurApplyOutcome.Refused(OccurApplyRefusal.BUFFER_DIRTY)
        }
        return when (val plan = editor.applyOccurEdits(snapshot.matches, edits)) {
            is OccurApplyPlan.Applied -> {
                val narrowing = editor.narrowingState.value
                val scanWindow = narrowing.window
                OccurApplyOutcome.Applied(
                    snapshot = snapshot.copy(
                        matches = OccurEditApply.rescanMatches(snapshot.query, snapshot.matches, edits),
                        // The buffer is dirty now: like any editor scan of unsaved
                        // content its revision is `null`, the counter is the token.
                        sourceView = BufferView.EDITOR,
                        sourceRevision = null,
                        sourceEditCount = editor.editCount,
                        // T-376: store the CURRENT coherent narrowing pair.
                        // Deleting the whole visible prefix can canonicalize EGV
                        // to line mode AND shrink endExclusive; updating only the
                        // offset would reopen the hidden suffix on the next rescan.
                        scanStart = scanWindow?.startLine ?: 0,
                        scanEndExclusive = scanWindow?.endExclusive ?: plan.buffer.lineCount,
                        scanEndOffset = if (scanWindow == null) null else narrowing.endOffset,
                        stale = false,
                    ),
                    count = plan.appliedLines.size,
                    toBuffer = true,
                )
            }

            is OccurApplyPlan.Refused -> OccurApplyOutcome.Refused(plan.refusal())
            null -> OccurApplyOutcome.Refused(OccurApplyRefusal.SOURCE_UNAVAILABLE)
        }
    }

    private suspend fun applyToFile(
        snapshot: OccurSnapshot,
        edits: Map<Int, String>,
    ): OccurApplyOutcome = withContext(ioDispatcher) {
        if (snapshot.sourceRevision == null) {
            // ADR-0026 п.2: the token is unknown and there is no buffer to
            // edit — refuse with the hint instead of writing blind.
            return@withContext OccurApplyOutcome.Refused(OccurApplyRefusal.SOURCE_UNAVAILABLE)
        }
        val store = fileStore
            ?: return@withContext OccurApplyOutcome.Refused(OccurApplyRefusal.SOURCE_UNAVAILABLE)
        val source = store.read(snapshot.sourcePath)
            ?: return@withContext OccurApplyOutcome.Refused(OccurApplyRefusal.SOURCE_UNAVAILABLE)
        val plan = OccurEditApply.planApply(
            snapshot.matches,
            edits,
            OccurApplyTargetKind.FILE,
            EditorBuffer.fromBytes(source.bytes),
        )
        if (plan !is OccurApplyPlan.Applied) {
            val refused = plan as? OccurApplyPlan.Refused
                ?: return@withContext OccurApplyOutcome.Refused(OccurApplyRefusal.SAVE_ERROR)
            return@withContext OccurApplyOutcome.Refused(refused.refusal())
        }
        // Freshness of the mirror vs the manifest — the MirrorPlanningRepository
        // rule: the outline showed these bytes, the manifest must know them.
        if (!source.fresh) {
            return@withContext OccurApplyOutcome.Refused(OccurApplyRefusal.MIRROR_STALE)
        }
        // Only the WRITE itself maps to SAVE_ERROR (ревью M86, находка 14):
        // a failure before it is «the source is unavailable», said by the
        // caller's catch — never «ошибка записи» without a write.
        val outcome = try {
            store.write(snapshot.sourcePath, plan.buffer.toBytes())
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            return@withContext OccurApplyOutcome.Refused(OccurApplyRefusal.SAVE_ERROR)
        }
        // Rescanned BEFORE the write (ревью M86, круг 2): after a successful
        // write nothing may throw — a failure here would be «refused» over an
        // already changed file.
        val updatedMatches = OccurEditApply.rescanMatches(snapshot.query, snapshot.matches, edits)
        when (outcome) {
            is SaveOutcome.Saved -> OccurApplyOutcome.Applied(
                snapshot = snapshot.copy(
                    matches = updatedMatches,
                    sourceRevision = outcome.result.revision,
                    sourceEditCount = null,
                    scanEndOffset = shiftedScanEndOffset(snapshot, edits),
                    stale = false,
                ),
                count = plan.appliedLines.size,
                toBuffer = false,
            )

            is SaveOutcome.Conflict -> OccurApplyOutcome.Refused(OccurApplyRefusal.CONFLICT)
            is SaveOutcome.Error -> OccurApplyOutcome.Refused(OccurApplyRefusal.SAVE_ERROR)
        }
    }

    /** EGV after a file-path partial-prefix apply (T-376). */
    private fun shiftedScanEndOffset(snapshot: OccurSnapshot, edits: Map<Int, String>): Int? {
        val end = snapshot.scanEndOffset ?: return null
        val originals = snapshot.matches.associateBy { it.line }
        return end + edits.entries.sumOf { (line, edited) ->
            edited.length - originals.getValue(line).text.length
        }
    }

    private fun OccurApplyPlan.Refused.refusal(): OccurApplyRefusal = when (reason) {
        OccurApplyPlan.Refusal.LINE_CHANGED -> OccurApplyRefusal.LINE_CHANGED
        OccurApplyPlan.Refusal.LINE_MISSING -> OccurApplyRefusal.LINE_MISSING
        OccurApplyPlan.Refusal.UNSUPPORTED_LINE -> OccurApplyRefusal.LINE_UNSUPPORTED
    }
}
