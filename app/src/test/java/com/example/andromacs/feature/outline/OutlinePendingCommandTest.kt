package com.example.andromacs.feature.outline

import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.core.parser.OrgDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * JVM tests of the M-x «tap a row» mode of the outline (S-038 FR-T2/FR-T3,
 * TC-4, T-209).
 *
 * [OutlineViewModel] holds the waiting command as a [kotlinx.coroutines.flow.StateFlow];
 * leaving the mode is journalled as `ui.mx.cancel` with the command id, and the
 * query of the palette is never part of the journal.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OutlinePendingCommandTest {

    private val log = EventLog()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        AppLog.install(log)
    }

    @After
    fun tearDown() {
        AppLog.reset()
        Dispatchers.resetMain()
    }

    private fun viewModel(): OutlineViewModel = OutlineViewModel(
        relativePath = "todo.org",
        repository = object : OutlineDocumentRepository {
            override suspend fun load(relativePath: String): OutlineLoadResult =
                OutlineLoadResult.Loaded(OrgDocument(path = relativePath, lines = 0, roots = emptyList()), "")
        },
        narrowingSession = NarrowingSession(),
    )

    private fun cancels(): List<LogRecord.Event> = log.recentRecords()
        .filterIsInstance<LogRecord.Event>()
        .filter { record -> record.name == "ui.mx.cancel" }

    @Test
    fun `a heading command sets the pending id`() {
        val viewModel = viewModel()

        assertNull(viewModel.pendingCommandId.value)
        viewModel.setPendingCommand("org-todo")

        assertEquals("org-todo", viewModel.pendingCommandId.value)
        // Entering the mode is not a cancellation.
        assertEquals(0, cancels().size)
    }

    @Test
    fun `clearing the pending command is journalled with its id`() {
        val viewModel = viewModel()
        viewModel.setPendingCommand("org-todo")

        viewModel.setPendingCommand(null)

        assertNull(viewModel.pendingCommandId.value)
        assertEquals(1, cancels().size)
        assertEquals(mapOf("id" to "org-todo"), cancels().single().attributes)
    }

    @Test
    fun `switching to another command cancels the previous one`() {
        val viewModel = viewModel()
        viewModel.setPendingCommand("org-todo")

        viewModel.setPendingCommand("org-cycle")

        assertEquals("org-cycle", viewModel.pendingCommandId.value)
        assertEquals(mapOf("id" to "org-todo"), cancels().single().attributes)
    }

    @Test
    fun `clearing an empty mode writes nothing`() {
        val viewModel = viewModel()

        viewModel.setPendingCommand(null)

        assertEquals(0, cancels().size)
    }
}
