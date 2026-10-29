package com.example.andromacs.feature.properties

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * JVM unit tests for [PropertiesViewModel] (T-051).
 *
 * ⚠️ `:app` tests require an Android SDK and were **not run** here; the pure
 * drawer editing is covered by `:core:editor` `PropertiesEditorTest`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PropertiesViewModelTest {

    private val mainDispatcher = StandardTestDispatcher()
    private val raw = "* H\n:PROPERTIES:\n:ID: x\n:END:\n".toByteArray()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `loads title and rows`() = runTest {
        val repository = FakePropertiesRepository()
        val viewModel = viewModel(repository)

        advanceUntilIdle()

        val state = viewModel.state.value
        assertFalse(state.loading)
        assertEquals("H", state.title)
        assertEquals(listOf(PropertyRow("ID", "x")), state.rows)
        assertFalse(state.dirty)
        assertFalse(state.canSave)
    }

    @Test
    fun `editing a value makes the form dirty and saveable`() = runTest {
        val viewModel = viewModel(FakePropertiesRepository())
        advanceUntilIdle()

        viewModel.onValueChanged(0, "y")

        assertTrue(viewModel.state.value.dirty)
        assertTrue(viewModel.state.value.canSave)
    }

    @Test
    fun `invalid key blocks saving`() = runTest {
        val repository = FakePropertiesRepository()
        val viewModel = viewModel(repository)
        advanceUntilIdle()

        viewModel.onKeyChanged(0, "A B")

        assertEquals(setOf(0), viewModel.state.value.invalidRows)
        assertEquals(PropertiesFailure.INVALID_KEY, viewModel.state.value.failure)
        assertFalse(viewModel.state.value.canSave)
        viewModel.save()
        advanceUntilIdle()
        assertNull(repository.savedRows)
    }

    @Test
    fun `duplicate keys mark both rows`() = runTest {
        val repository = FakePropertiesRepository(
            load = PropertiesLoad.Loaded(
                title = "H",
                properties = listOf(PropertyRow("ID", "x"), PropertyRow("Effort", "1h")),
                raw = raw,
            ),
        )
        val viewModel = viewModel(repository)
        advanceUntilIdle()

        viewModel.onKeyChanged(1, "id")

        assertEquals(setOf(0, 1), viewModel.state.value.invalidRows)
        assertEquals(PropertiesFailure.DUPLICATE_KEY, viewModel.state.value.failure)
        assertFalse(viewModel.state.value.canSave)
    }

    @Test
    fun `add and remove rows`() = runTest {
        val viewModel = viewModel(FakePropertiesRepository())
        advanceUntilIdle()

        viewModel.addRow()
        assertEquals(2, viewModel.state.value.rows.size)

        viewModel.onKeyChanged(1, "Effort")
        viewModel.onValueChanged(1, "2h")
        assertTrue(viewModel.state.value.canSave)

        viewModel.removeRow(1)
        assertEquals(1, viewModel.state.value.rows.size)
        assertFalse(viewModel.state.value.dirty)
    }

    @Test
    fun `save sends the rows and reports success`() = runTest {
        val repository = FakePropertiesRepository()
        val viewModel = viewModel(repository)
        advanceUntilIdle()

        viewModel.onValueChanged(0, "z")
        viewModel.save()
        advanceUntilIdle()

        assertEquals(listOf(PropertyRow("ID", "z")), repository.savedRows)
        assertTrue(viewModel.state.value.saved)
        assertNull(viewModel.state.value.failure)
    }

    @Test
    fun `conflict is surfaced and not reported as saved`() = runTest {
        val repository = FakePropertiesRepository(
            save = PropertiesSave.Failed(PropertiesFailure.CONFLICT),
        )
        val viewModel = viewModel(repository)
        advanceUntilIdle()
        viewModel.onValueChanged(0, "z")

        viewModel.save()
        advanceUntilIdle()

        assertEquals(PropertiesFailure.CONFLICT, viewModel.state.value.failure)
        assertFalse(viewModel.state.value.saved)
        assertFalse(viewModel.state.value.busy)
    }

    @Test
    fun `blank row with blank value does not block saving`() = runTest {
        val viewModel = viewModel(FakePropertiesRepository())
        advanceUntilIdle()

        viewModel.addRow()

        assertTrue(viewModel.state.value.invalidRows.isEmpty())
        assertTrue(viewModel.state.value.canSave)
    }

    private fun viewModel(repository: PropertiesRepository) =
        PropertiesViewModel(repository = repository, relativePath = "notes/a.org", startLine = 0)

    private class FakePropertiesRepository(
        private val load: PropertiesLoad = PropertiesLoad.Loaded(
            title = "H",
            properties = listOf(PropertyRow("ID", "x")),
            raw = "* H\n:PROPERTIES:\n:ID: x\n:END:\n".toByteArray(),
        ),
        private val save: PropertiesSave = PropertiesSave.Saved,
    ) : PropertiesRepository {

        var savedRows: List<PropertyRow>? = null

        override suspend fun load(relativePath: String, startLine: Int): PropertiesLoad = load

        override suspend fun save(
            relativePath: String,
            startLine: Int,
            raw: ByteArray,
            properties: List<PropertyRow>,
        ): PropertiesSave {
            savedRows = properties
            return save
        }
    }
}
