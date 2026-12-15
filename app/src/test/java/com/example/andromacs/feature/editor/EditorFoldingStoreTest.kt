package com.example.andromacs.feature.editor

import com.example.andromacs.core.parser.FoldingKey
import com.example.andromacs.core.parser.FoldingState
import java.io.File
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Process-lock regression of the folding store's cross-instance read-modify-write. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EditorFoldingStoreTest {

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class HeldDispatcher : CoroutineDispatcher() {
        private val queue = ArrayDeque<Runnable>()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            queue += block
        }

        fun release() {
            while (queue.isNotEmpty()) queue.removeFirst().run()
        }
    }

    @Test
    fun concurrentInstancesKeepBothPathsInEitherReleaseOrder() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val file = File(context.filesDir, "andromacs-folding.el")
        file.delete()
        val collapsed = FoldingState(collapsed = setOf(FoldingKey(0, 1)))
        try {
            // Swap the held writer: the second release order is covered too.
            for (reverse in listOf(false, true)) {
                file.delete()
                val held = HeldDispatcher()
                val firstPath = if (reverse) "b.org" else "a.org"
                val secondPath = if (reverse) "a.org" else "b.org"
                val firstState = collapsed
                val secondState = FoldingState()
                val firstStore = FileEditorFoldingStore(context, held)
                val secondStore = FileEditorFoldingStore(
                    context,
                    UnconfinedTestDispatcher(testScheduler),
                )

                val first = async { firstStore.save(firstPath, firstState) }
                runCurrent() // first holds the process lock, its file write is held
                val second = async { secondStore.save(secondPath, secondState) }
                runCurrent() // second cannot interleave read-modify-write
                held.release()
                advanceUntilIdle()
                first.join()
                second.join()

                assertEquals(firstState, secondStore.load(firstPath))
                assertEquals(secondState, secondStore.load(secondPath))
            }
        } finally {
            file.delete()
        }
    }
}
