package com.example.andromacs.core.io.mirror

import com.example.andromacs.core.io.FolderAccessProblem
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Unit tests for the background-sync decision policy (T-020).
 */
class MirrorSyncDecisionPolicyTest {

    @Test
    fun `disabled background sync skips even without a folder`() {
        assertEquals(
            MirrorSyncDecision.SkipDisabled,
            MirrorSyncDecisionPolicy.forSettings(mirrorEnabled = false, folderUri = null),
        )
        assertEquals(
            MirrorSyncDecision.SkipDisabled,
            MirrorSyncDecisionPolicy.forSettings(mirrorEnabled = false, folderUri = "content://tree/x"),
        )
    }

    @Test
    fun `no folder skips without work`() {
        assertEquals(
            MirrorSyncDecision.SkipNoFolder,
            MirrorSyncDecisionPolicy.forSettings(mirrorEnabled = true, folderUri = null),
        )
        assertEquals(
            MirrorSyncDecision.SkipNoFolder,
            MirrorSyncDecisionPolicy.forSettings(mirrorEnabled = true, folderUri = "   "),
        )
    }

    @Test
    fun `enabled with a folder proceeds`() {
        assertEquals(
            MirrorSyncDecision.Proceed,
            MirrorSyncDecisionPolicy.forSettings(
                mirrorEnabled = true,
                folderUri = "content://tree/primary%3AOrg",
            ),
        )
    }

    @Test
    fun `revoked permission and missing folder fail without retry`() {
        assertEquals(
            MirrorSyncDecision.Failure,
            MirrorSyncDecisionPolicy.forAccess(FolderAccessProblem.PERMISSION_DENIED),
        )
        assertEquals(
            MirrorSyncDecision.Failure,
            MirrorSyncDecisionPolicy.forAccess(FolderAccessProblem.FOLDER_MISSING),
        )
    }

    @Test
    fun `provider error retries`() {
        assertEquals(
            MirrorSyncDecision.Retry,
            MirrorSyncDecisionPolicy.forAccess(FolderAccessProblem.PROVIDER_ERROR),
        )
    }

    @Test
    fun `permanent access errors from exceptions fail`() {
        assertEquals(
            MirrorSyncDecision.Failure,
            MirrorSyncDecisionPolicy.forError(SecurityException("revoked")),
        )
        assertEquals(
            MirrorSyncDecision.Failure,
            MirrorSyncDecisionPolicy.forError(FileNotFoundException("gone")),
        )
        assertEquals(
            MirrorSyncDecision.Failure,
            MirrorSyncDecisionPolicy.forError(IllegalArgumentException("bad uri")),
        )
    }

    @Test
    fun `io errors retry`() {
        assertEquals(
            MirrorSyncDecision.Retry,
            MirrorSyncDecisionPolicy.forError(IOException("provider hiccup")),
        )
    }

    @Test
    fun `unknown errors fail instead of looping`() {
        assertEquals(
            MirrorSyncDecision.Failure,
            MirrorSyncDecisionPolicy.forError(IllegalStateException("bug")),
        )
        assertEquals(
            MirrorSyncDecision.Failure,
            MirrorSyncDecisionPolicy.forError(RuntimeException("unknown")),
        )
    }

    @Test
    fun `cancellation is not a decision`() {
        assertNull(
            MirrorSyncDecisionPolicy.forError(CancellationException("cancelled")),
        )
    }
}
