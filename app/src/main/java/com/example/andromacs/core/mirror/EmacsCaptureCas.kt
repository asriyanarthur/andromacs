package com.example.andromacs.core.mirror

import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.mirror.TrackedFile

/**
 * Pure compare-and-swap decision for applying an Emacs capture proposal
 * (T-094, ADR-0023 §2, S-016 FR-6). Kept separate from [SafSavePipeline] so the
 * refusal rule is JVM-testable without SAF.
 */
internal object EmacsCaptureCas {

    /**
     * `true` when the proposal's baseline no longer matches the manifest entry
     * or the current external bytes. The insertion line was computed for the
     * baseline revision, so on any mismatch the write must be refused (the
     * preview is stale, S-016 §8) rather than applied at a possibly wrong line.
     */
    fun isStale(
        tracked: TrackedFile?,
        expectedRevision: Long,
        expectedHash: String,
        externalBytes: ByteArray,
    ): Boolean {
        if (tracked == null) return true
        if (tracked.revision != expectedRevision) return true
        if (!tracked.fingerprint.sha256Hex.equals(expectedHash, ignoreCase = true)) return true
        // The mirror may be in sync while the external file already changed;
        // the content fingerprint catches that before we insert at a stale line.
        val external = FileFingerprint.of(externalBytes)
        return !tracked.fingerprint.sameContent(external)
    }
}
