package com.example.andromacs.feature.capture

import com.example.andromacs.core.io.save.CaptureOutcome

/** Capture-lite save boundary (T-032); the Android adapter reuses SavePipeline. */
interface CaptureRepository {
    suspend fun capture(note: String, timestampEpochMillis: Long): CaptureOutcome
}
