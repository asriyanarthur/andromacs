package com.example.andromacs.core.emacs

import com.example.andromacs.core.io.mirror.EmacsExportTemps
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration

/**
 * Outcome of one `export/run` attempt (ADR-0023 §3, S-016 US-23/FR-11, T-096).
 *
 * The engine exports the file into a NEW temp file inside the mirror's
 * `.exports/` directory; the source `.org` is only read, so there is no CAS
 * and no [EmacsCaptureRender.Conflict]-style outcome here. The app hands the
 * temp file to the user through SAF and deletes it afterwards.
 */
sealed interface EmacsExportRun {

    /** Export succeeded; [outputPath] is the app-generated mirror temp path. */
    data class Exported(val outputPath: String) : EmacsExportRun

    /** Engine is not AVAILABLE; no request is sent (FR-7, ADR-0024). */
    data object Unavailable : EmacsExportRun

    /** The engine did not answer within the budget (FR-9, NFR-11). */
    data object Timeout : EmacsExportRun

    /** Protocol/engine failure; [reason] is the wire message (FR-9). */
    data class Failed(val reason: String) : EmacsExportRun
}

/**
 * `export/run` over the current engine (T-096).
 *
 * Only called when the engine reports AVAILABLE. The request carries the
 * source path, the format (`html`/`txt`) and the app-generated [outputPath]
 * inside `.exports/` — never file contents (payload guard, ADR-0006). A
 * [timeout] bounds the wait (NFR-11: export ≤ 10 s); on any failure the app
 * stays fully usable when the engine is unavailable (ADR-0024, OQ-049).
 */
class EmacsExportSource(
    private val engine: () -> EmacsEngine,
    private val timeout: Duration = EmacsEngine.DEFAULT_TIMEOUT,
) {

    suspend fun export(params: ExportRunParams): EmacsExportRun {
        val current = engine()
        return try {
            var unavailable = false
            val result = withTimeoutOrNull(timeout) {
                // Readiness (and a restore, if needed) shares the caller's
                // budget (S-063 FR-3.4).
                if (current.awaitAvailability() != EngineAvailability.AVAILABLE) {
                    unavailable = true
                    null
                } else {
                    current.exportRun(params, timeout)
                }
            }
            if (unavailable) return EmacsExportRun.Unavailable
            if (result == null) return EmacsExportRun.Timeout
            when (result) {
                is EngineResult.Success -> EmacsExportRun.Exported(result.value.outputPath)

                is EngineResult.Failure -> when (result.error.code) {
                    EmacsErrorCode.TIMEOUT.code -> EmacsExportRun.Timeout
                    EmacsErrorCode.CRASHED.code -> EmacsExportRun.Unavailable
                    else -> EmacsExportRun.Failed(result.error.message)
                }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            EmacsExportRun.Failed(error.message ?: error.javaClass.simpleName)
        }
    }
}

/**
 * Pure path rules of the export temp files (ADR-0023 §3, T-096).
 *
 * The APP generates the output path: a unique file name directly inside the
 * mirror's `.exports/` directory. The bridge enforces the same guard on its
 * side (new file only, no other location); this object is the app-side half,
 * JVM-testable without Android.
 */
object EmacsExportPath {

    /** The only mirror directory an export temp file may live in. */
    const val DIRECTORY: String = EmacsExportTemps.DIRECTORY

    /** Supported v1 formats (OQ-029: latex/pdf excluded by owner decision). */
    const val FORMAT_HTML: String = "html"
    const val FORMAT_TXT: String = "txt"

    fun isSupportedFormat(format: String): Boolean =
        format == FORMAT_HTML || format == FORMAT_TXT

    /** File extension of [format], or `null` for an unsupported format. */
    fun extension(format: String): String? = when (format) {
        FORMAT_HTML -> "html"
        FORMAT_TXT -> "txt"
        else -> null
    }

    /**
     * `true` when [path] is a mirror-relative file DIRECTLY inside
     * `.exports/` (one segment, no subdirectories) and a safe protocol path.
     */
    fun isInsideExports(path: String): Boolean {
        val prefix = "$DIRECTORY/"
        if (!path.startsWith(prefix)) return false
        val name = path.substring(prefix.length)
        if (name.isEmpty() || name.contains('/')) return false
        return MirrorPath.isValid(path)
    }

    /**
     * A fresh temp path `.exports/export-<unique>.<ext>` for [format].
     * [unique] is injected by the caller (UUID in production, fixed in tests).
     */
    fun newPath(format: String, unique: String): String {
        val ext = extension(format)
            ?: throw IllegalArgumentException("Unsupported export format: $format")
        require(unique.isNotBlank()) { "unique must not be blank" }
        require(!unique.contains('/')) { "unique must be a single path segment" }
        return "$DIRECTORY/export-$unique.$ext"
    }

    /**
     * Suggested SAF document name for exporting [sourcePath] as [format]:
     * the file's base name with the `.org` extension replaced (`demo.org` →
     * `demo.html`/`demo.txt`).
     */
    fun displayName(sourcePath: String, format: String): String {
        val ext = extension(format)
            ?: throw IllegalArgumentException("Unsupported export format: $format")
        val base = sourcePath.substringAfterLast('/')
        val stem = if (base.lowercase().endsWith(".org")) base.dropLast(4) else base
        return "$stem.$ext"
    }
}
