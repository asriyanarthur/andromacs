package com.example.andromacs.core.io

import java.io.FileNotFoundException
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Unit tests for the access-error classifier (S-002 AC-3, T-015).
 */
class FolderAccessErrorsTest {

    @Test
    fun `security exception is a revoked permission`() {
        assertEquals(
            FolderAccessProblem.PERMISSION_DENIED,
            FolderAccessErrors.classify(SecurityException("revoked")),
        )
    }

    @Test
    fun `missing file means the folder is gone`() {
        assertEquals(
            FolderAccessProblem.FOLDER_MISSING,
            FolderAccessErrors.classify(FileNotFoundException("tree gone")),
        )
    }

    @Test
    fun `illegal argument means an invalid tree uri`() {
        assertEquals(
            FolderAccessProblem.FOLDER_MISSING,
            FolderAccessErrors.classify(IllegalArgumentException("not a tree uri")),
        )
    }

    @Test
    fun `io error is a provider error`() {
        assertEquals(
            FolderAccessProblem.PROVIDER_ERROR,
            FolderAccessErrors.classify(IOException("cursor is null")),
        )
    }

    @Test
    fun `file not found wins over its io superclass`() {
        val error: IOException = FileNotFoundException("gone")

        assertEquals(
            FolderAccessProblem.FOLDER_MISSING,
            FolderAccessErrors.classify(error),
        )
    }

    @Test
    fun `unrelated errors are not access errors`() {
        assertNull(FolderAccessErrors.classify(IllegalStateException("programming bug")))
        assertNull(FolderAccessErrors.classify(RuntimeException("unknown")))
        assertNull(FolderAccessErrors.classify(null))
    }

    @Test
    fun `inaccessible wraps the classified problem and null for unrelated errors`() {
        assertEquals(
            FolderAccessCheck.Inaccessible(FolderAccessProblem.PROVIDER_ERROR),
            FolderAccessErrors.inaccessible(IOException("query failed")),
        )
        assertNull(FolderAccessErrors.inaccessible(IllegalStateException("bug")))
        assertNull(FolderAccessErrors.inaccessible(null))
    }
}
