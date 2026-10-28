package com.example.andromacs.core.io.save

import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.mirror.TrackedFile
import org.junit.Assert.assertEquals
import org.junit.Test

/** Pure conflict-matrix tests (T-030 AC-1). */
class SaveDecisionTest {

    @Test
    fun `tracked file with unchanged content proceeds`() {
        val fingerprint = FileFingerprint.of("content\n".toByteArray())

        assertEquals(
            SaveDecision.NO_CONFLICT,
            decideSave(tracked(fingerprint), fingerprint),
        )
    }

    @Test
    fun `tracked file changed externally is a conflict`() {
        val manifest = FileFingerprint.of("old\n".toByteArray())
        val external = FileFingerprint.of("new\n".toByteArray())

        assertEquals(SaveDecision.CONFLICT, decideSave(tracked(manifest), external))
    }

    @Test
    fun `untracked file is a conflict even with an existing external file`() {
        val external = FileFingerprint.of("new\n".toByteArray())

        assertEquals(SaveDecision.CONFLICT, decideSave(null, external))
    }

    @Test
    fun `missing external file wins over tracked and untracked states`() {
        val manifest = FileFingerprint.of("old\n".toByteArray())

        assertEquals(SaveDecision.EXTERNAL_DELETED, decideSave(tracked(manifest), null))
        assertEquals(SaveDecision.EXTERNAL_DELETED, decideSave(null, null))
    }

    @Test
    fun `save error is exposed for read failures`() {
        assertEquals("SAVE_ERROR", SaveDecision.SAVE_ERROR.name)
    }

    private fun tracked(fingerprint: FileFingerprint) = TrackedFile(
        relativePath = "notes/todo.org",
        fingerprint = fingerprint,
        revision = 1,
        syncedAtEpochMillis = 0,
    )
}
