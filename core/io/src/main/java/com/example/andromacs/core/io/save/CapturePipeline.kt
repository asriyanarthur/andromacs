package com.example.andromacs.core.io.save

import com.example.andromacs.core.io.ScanPath
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/** Result of a capture-lite append (T-032). */
sealed interface CaptureOutcome {

    data class Created(val result: SaveSuccess) : CaptureOutcome

    data class Appended(val result: SaveSuccess) : CaptureOutcome

    data class Error(
        val code: SaveErrorCode,
        val message: String? = null,
    ) : CaptureOutcome
}

/**
 * Appends one note to an Org inbox through [SavePipeline] (T-032).
 *
 * The pipeline owns no formatting: [append] receives the latest external bytes
 * (or `null` for a new file), the note text and the timestamp, and returns the
 * complete new content. This keeps capture formatting in `:core:editor` while
 * create/append/conflict/retry logic stays here and is fake-testable.
 *
 * Conflict policy (decided for capture-lite):
 * - the inbox exists and changed externally after it was read → re-read the
 *   latest version, append to **that** version, and use T-030 [USE_MINE]. The
 *   external version is preserved as a recovery copy in the mirror; the note is
 *   never silently appended to stale content and no user choice is needed for
 *   this low-risk append-only flow;
 * - the file disappeared between read and write → retry as a new file;
 * - the file appeared while creating it → re-read and append.
 *
 * Retries are bounded by [MAX_ATTEMPTS]; a provider/security error is returned
 * immediately.
 */
class CapturePipeline(
    private val savePipeline: SavePipeline,
    private val external: SaveExternalFile,
    private val append: (existing: ByteArray?, note: String, timestampEpochMillis: Long) -> ByteArray,
    /**
     * `false` for explicit capture templates: a missing target is an error
     * instead of a silently created file (T-054 AC-2). The inbox flow keeps
     * creating `inbox.org` on first use.
     */
    private val createIfMissing: Boolean = true,
) {

    fun capture(
        relativePath: String,
        note: String,
        timestampEpochMillis: Long,
    ): CaptureOutcome {
        require(note.isNotBlank()) { "Capture note must not be blank" }

        val safePath = ScanPath.normalize(relativePath)
        if (safePath == null || safePath.isEmpty() || safePath != relativePath) {
            return CaptureOutcome.Error(
                code = SaveErrorCode.PROVIDER_ERROR,
                message = "Unsafe relative path: $relativePath",
            )
        }

        repeat(MAX_ATTEMPTS) {
            val existing = try {
                external.readCurrentBytes()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                return captureError(error)
            }

            if (existing == null) {
                if (!createIfMissing) {
                    return CaptureOutcome.Error(
                        code = SaveErrorCode.FILE_MISSING,
                        message = "Capture target does not exist: $relativePath",
                    )
                }
                when (val created = savePipeline.create(relativePath, append(null, note, timestampEpochMillis))) {
                    is SaveOutcome.Saved -> return CaptureOutcome.Created(created.result)
                    is SaveOutcome.Conflict -> Unit // file appeared: append next round
                    is SaveOutcome.Error -> {
                        if (created.code != SaveErrorCode.FILE_MISSING) {
                            return CaptureOutcome.Error(created.code, created.message)
                        }
                    }
                }
                return@repeat
            }

            val bytes = append(existing, note, timestampEpochMillis)
            when (val saved = savePipeline.save(relativePath, bytes)) {
                is SaveOutcome.Saved -> return CaptureOutcome.Appended(saved.result)
                is SaveOutcome.Error -> {
                    if (saved.code != SaveErrorCode.FILE_MISSING) {
                        return CaptureOutcome.Error(saved.code, saved.message)
                    }
                }

                is SaveOutcome.Conflict -> {
                    val latest = try {
                        external.readCurrentBytes()
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (error: Exception) {
                        return captureError(error)
                    } ?: return@repeat

                    val appendedLatest = append(latest, note, timestampEpochMillis)
                    when (
                        val resolved = savePipeline.resolve(
                            conflict = saved.conflict,
                            resolution = ConflictResolution.USE_MINE,
                            bytes = appendedLatest,
                        )
                    ) {
                        is ConflictOutcome.MineSaved -> {
                            return CaptureOutcome.Appended(resolved.result)
                        }

                        is ConflictOutcome.ConflictAgain -> Unit // changed again: retry
                        is ConflictOutcome.Error -> {
                            return CaptureOutcome.Error(resolved.code, resolved.message)
                        }

                        is ConflictOutcome.TheirsLoaded,
                        is ConflictOutcome.CopySaved -> return CaptureOutcome.Error(
                            code = SaveErrorCode.PROVIDER_ERROR,
                            message = "Unexpected conflict resolution for capture",
                        )
                    }
                }
            }
        }

        return CaptureOutcome.Error(
            code = SaveErrorCode.PROVIDER_ERROR,
            message = "Capture did not settle after $MAX_ATTEMPTS attempts: $relativePath",
        )
    }

    private fun captureError(error: Exception): CaptureOutcome.Error {
        val code = when (error) {
            is SaveException -> error.code
            is SecurityException -> SaveErrorCode.PERMISSION_DENIED
            is FileNotFoundException -> SaveErrorCode.FILE_MISSING
            is IOException -> SaveErrorCode.PROVIDER_ERROR
            else -> SaveErrorCode.PROVIDER_ERROR
        }
        return CaptureOutcome.Error(
            code = code,
            message = error.message ?: error.javaClass.simpleName,
        )
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}
