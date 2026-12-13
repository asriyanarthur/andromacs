package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.ProjectedValue
import com.example.andromacs.core.editor.ProjectionSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Same-frame FIFO/lifecycle guards for deferred IME commands (T-387 review M-1). */
class DeferredCommandTest {

    @Test
    fun `two consumed commands are both drained in order`() {
        val deferred = DeferredCommand()
        val events = mutableListOf<String>()
        deferred.addAction { events += "first" }
        deferred.addAction { events += "second" }
        assertTrue(deferred.pending)

        deferred.process {
            while (true) {
                when (val next = deferred.take() ?: break) {
                    is DeferredCommand.Entry.Action -> next.action()
                    is DeferredCommand.Entry.Candidate -> error("no candidate in this guard")
                }
            }
        }

        assertEquals(listOf("first", "second"), events)
        assertFalse(deferred.pending)
        assertFalse(deferred.processing)
    }

    @Test
    fun `a deferred candidate is classified only after the previous action`() {
        val deferred = DeferredCommand()
        var prefixPublished = false
        var classified = false
        deferred.addAction { prefixPublished = true }
        deferred.addCandidate(
            ProjectedValue("a", ProjectionSelection.point(0)),
            ProjectedValue("ab", ProjectionSelection.point(1)),
        )

        deferred.process {
            while (true) {
                when (val next = deferred.take() ?: break) {
                    is DeferredCommand.Entry.Action -> next.action()
                    is DeferredCommand.Entry.Candidate -> {
                        // This is where the observer calls consumeImeCommit again.
                        classified = prefixPublished
                    }
                }
            }
        }

        assertTrue("second command must see the first prefix", classified)
        assertFalse(deferred.pending)
    }
}
