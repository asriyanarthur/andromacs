package com.example.andromacs.core.mirror

import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Registration lifecycle of [FolderObserver] (S-027 FR-1/FR-5, T-148 TC-1):
 * start/stop, folder change/clear, access loss and the `SecurityException`
 * fallback. Runs under Robolectric because the observer is a real
 * `android.database.ContentObserver`; the SAF resolver is replaced by
 * [RecordingRegistrar] (no provider needed).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26])
class FolderObserverLifecycleTest {

    private val events = mutableListOf<String>()

    private fun observer(
        scope: CoroutineScope,
        registrar: RecordingRegistrar,
        access: MutableFolderAccess,
        changes: MutableStateFlow<String?>,
        debounceMillis: Long = FolderObserver.DEFAULT_DEBOUNCE_MS,
    ) = FolderObserver(
        registrar = registrar,
        folderAccess = access,
        folderChanges = changes,
        scope = scope,
        debounceMillis = debounceMillis,
        journal = { name, _ -> events += name },
    )

    @Test
    fun `start registers the selected folder and stop unregisters it`() = runTest {
        val registrar = RecordingRegistrar()
        val changes = MutableStateFlow<String?>(FOLDER_A)
        val subject = observer(this, registrar, MutableFolderAccess(), changes)
        try {
            subject.start {}
            advanceUntilIdle()

            assertEquals(listOf(Uri.parse(FOLDER_A)), registrar.registered.map { it.first })
            assertTrue(events.contains(FolderObserver.EVENT_REGISTERED))
        } finally {
            subject.stop()
        }

        assertEquals(1, registrar.unregistered.size)
        assertTrue(events.contains(FolderObserver.EVENT_UNREGISTERED))
    }

    @Test
    fun `repeated start does not register a second observer (rotation)`() = runTest {
        val registrar = RecordingRegistrar()
        val subject = observer(this, registrar, MutableFolderAccess(), MutableStateFlow(FOLDER_A))
        try {
            subject.start {}
            advanceUntilIdle()
            // Activity recreated: another onStart on the same container object.
            subject.start {}
            advanceUntilIdle()

            assertEquals(1, registrar.registered.size)
        } finally {
            subject.stop()
        }
    }

    @Test
    fun `changing the folder unregisters the old observer and registers the new`() = runTest {
        val registrar = RecordingRegistrar()
        val changes = MutableStateFlow<String?>(FOLDER_A)
        val subject = observer(this, registrar, MutableFolderAccess(), changes)
        try {
            subject.start {}
            advanceUntilIdle()

            changes.value = FOLDER_B
            advanceUntilIdle()

            assertEquals(
                listOf(Uri.parse(FOLDER_A), Uri.parse(FOLDER_B)),
                registrar.registered.map { it.first },
            )
            assertEquals(1, registrar.unregistered.size)
        } finally {
            subject.stop()
        }
    }

    @Test
    fun `clearing the folder unregisters without registering`() = runTest {
        val registrar = RecordingRegistrar()
        val changes = MutableStateFlow<String?>(FOLDER_A)
        val subject = observer(this, registrar, MutableFolderAccess(), changes)
        try {
            subject.start {}
            advanceUntilIdle()

            changes.value = null
            advanceUntilIdle()

            assertEquals(1, registrar.registered.size)
            assertEquals(1, registrar.unregistered.size)
        } finally {
            subject.stop()
        }
    }

    @Test
    fun `inaccessible folder is not observed`() = runTest {
        val registrar = RecordingRegistrar()
        val access = MutableFolderAccess(deniedAccess())
        val subject = observer(this, registrar, access, MutableStateFlow(FOLDER_A))
        try {
            subject.start {}
            advanceUntilIdle()

            assertTrue(registrar.registered.isEmpty())
        } finally {
            subject.stop()
        }
    }

    @Test
    fun `folder revoked between start and notification unregisters without sync`() = runTest {
        val registrar = RecordingRegistrar()
        val access = MutableFolderAccess()
        val subject = observer(this, registrar, access, MutableStateFlow(FOLDER_A))
        var triggered = 0
        try {
            subject.start { triggered++ }
            advanceUntilIdle()

            access.check = deniedAccess()
            registrar.lastObserver().dispatchChange(false)
            advanceUntilIdle()

            assertEquals(0, triggered)
            assertEquals(1, registrar.unregistered.size)
        } finally {
            subject.stop()
        }
    }

    @Test
    fun `security exception while registering is a warning and does not crash`() = runTest {
        val registrar = RecordingRegistrar().apply {
            registerError = SecurityException("no persisted grant")
        }
        val subject = observer(this, registrar, MutableFolderAccess(), MutableStateFlow(FOLDER_A))
        try {
            subject.start {}
            advanceUntilIdle()

            assertTrue(registrar.registered.isEmpty())
            assertTrue(events.contains(FolderObserver.EVENT_REGISTRATION_FAILED))
            // Polling covers the folder; nothing to release.
            assertTrue(registrar.unregistered.isEmpty())
        } finally {
            subject.stop()
        }
    }

    @Test
    fun `security exception while unregistering is a warning and does not crash`() = runTest {
        val registrar = RecordingRegistrar()
        val subject = observer(this, registrar, MutableFolderAccess(), MutableStateFlow(FOLDER_A))
        subject.start {}
        advanceUntilIdle()

        registrar.unregisterError = SecurityException("grant revoked")
        subject.stop()

        assertTrue(events.contains(FolderObserver.EVENT_UNREGISTRATION_FAILED))
    }

    private companion object {
        const val FOLDER_A = "content://com.android.externalstorage.documents/tree/primary%3AOrg"
        const val FOLDER_B = "content://com.android.externalstorage.documents/tree/primary%3AOrg2"
    }
}
