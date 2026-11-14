package com.example.andromacs.core.mirror

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Debounce/coalescing of [FolderObserver] (S-027 FR-2/FR-4, T-148 TC-2/AC-3).
 *
 * A storm of provider notifications (copying many files) must produce exactly
 * one sync trigger and exactly one `mirror.observer.changed` journal record per
 * debounce window. Robolectric is needed only because the notifications are
 * dispatched through a real `android.database.ContentObserver`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26])
class FolderObserverDebounceTest {

    private val events = mutableListOf<String>()

    private fun observer(
        scope: CoroutineScope,
        registrar: RecordingRegistrar,
        changes: MutableStateFlow<String?>,
    ) = FolderObserver(
        registrar = registrar,
        folderAccess = MutableFolderAccess(),
        folderChanges = changes,
        scope = scope,
        journal = { name, _ -> events += name },
    )

    @Test
    fun `a burst of notifications produces one sync trigger`() = runTest {
        val registrar = RecordingRegistrar()
        val subject = observer(this, registrar, MutableStateFlow(FOLDER))
        var triggered = 0
        try {
            subject.start { triggered++ }
            advanceUntilIdle()

            val observer = registrar.lastObserver()
            repeat(3) { observer.dispatchChange(false) }

            advanceTimeBy(FolderObserver.DEFAULT_DEBOUNCE_MS - 1)
            assertEquals("debounce window not over yet", 0, triggered)

            advanceUntilIdle()
            assertEquals(1, triggered)
            assertEquals(1, events.count { it == FolderObserver.EVENT_CHANGED })
        } finally {
            subject.stop()
        }
    }

    @Test
    fun `every new notification restarts the debounce window`() = runTest {
        val registrar = RecordingRegistrar()
        val subject = observer(this, registrar, MutableStateFlow(FOLDER))
        var triggered = 0
        try {
            subject.start { triggered++ }
            advanceUntilIdle()

            val observer = registrar.lastObserver()
            observer.dispatchChange(false)
            advanceTimeBy(1_000)
            observer.dispatchChange(false)
            advanceTimeBy(1_000)
            // The first notification alone would have fired at t = 2 000.
            assertEquals(0, triggered)

            advanceUntilIdle()
            assertEquals(1, triggered)
        } finally {
            subject.stop()
        }
    }

    @Test
    fun `separate bursts produce separate syncs`() = runTest {
        val registrar = RecordingRegistrar()
        val subject = observer(this, registrar, MutableStateFlow(FOLDER))
        var triggered = 0
        try {
            subject.start { triggered++ }
            advanceUntilIdle()

            val observer = registrar.lastObserver()
            observer.dispatchChange(false)
            advanceUntilIdle()
            observer.dispatchChange(false)
            advanceUntilIdle()

            assertEquals(2, triggered)
            assertEquals(2, events.count { it == FolderObserver.EVENT_CHANGED })
        } finally {
            subject.stop()
        }
    }

    @Test
    fun `stop drops a pending debounced sync`() = runTest {
        val registrar = RecordingRegistrar()
        val subject = observer(this, registrar, MutableStateFlow(FOLDER))
        var triggered = 0
        subject.start { triggered++ }
        advanceUntilIdle()

        registrar.lastObserver().dispatchChange(false)
        advanceTimeBy(1_000)
        subject.stop()
        advanceUntilIdle()

        assertEquals(0, triggered)
    }

    private companion object {
        const val FOLDER = "content://com.android.externalstorage.documents/tree/primary%3AOrg"
    }
}
