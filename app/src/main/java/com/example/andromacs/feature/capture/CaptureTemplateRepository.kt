package com.example.andromacs.feature.capture

import com.example.andromacs.core.editor.CaptureTemplate
import com.example.andromacs.core.editor.RenderedCapture
import com.example.andromacs.core.io.save.CaptureOutcome

/** Persisted capture templates (S-009 FR-5, T-054). */
interface CaptureTemplateRepository {

    /** Built-in inbox first, then user templates (stable order). */
    suspend fun templates(): List<CaptureTemplate>

    /** Inserts or replaces a user template by id; the built-in one is fixed. */
    suspend fun save(template: CaptureTemplate)

    /** Deletes a user template; the built-in inbox template is ignored. */
    suspend fun delete(id: String)
}

/**
 * Writes a rendered template entry to an existing mirror file (T-054).
 *
 * Implemented by the save pipeline; a missing target is an error for custom
 * templates (AC-2), while the built-in inbox may be created like capture-lite.
 */
interface CaptureTemplateWriter {

    suspend fun captureTemplate(
        targetPath: String,
        rendered: RenderedCapture,
        timestampEpochMillis: Long,
    ): CaptureOutcome
}
