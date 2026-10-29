package com.example.andromacs.feature.capture

import com.example.andromacs.core.editor.CaptureTemplate
import com.example.andromacs.core.editor.CaptureTemplateValidation
import com.example.andromacs.core.editor.CaptureTemplates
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * JVM unit tests for [CaptureTemplatesViewModel] (T-054).
 *
 * ⚠️ `:app` tests require an Android SDK and were **not run** here; the pure
 * template model/codec is covered by `:core:editor`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CaptureTemplatesViewModelTest {

    private val mainDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `loads built-in and custom templates`() = runTest {
        val repository = FakeTemplateRepository()
        val viewModel = CaptureTemplatesViewModel(repository)

        advanceUntilIdle()

        assertFalse(viewModel.state.value.loading)
        assertEquals(2, viewModel.state.value.templates.size)
        assertEquals(CaptureTemplates.DEFAULT_ID, viewModel.state.value.templates[0].id)
    }

    @Test
    fun `creates and saves a template`() = runTest {
        val repository = FakeTemplateRepository()
        val viewModel = CaptureTemplatesViewModel(repository)
        advanceUntilIdle()

        viewModel.startCreate()
        assertTrue(viewModel.state.value.isNew)
        val editing = viewModel.state.value.editing
        assertNotNull(editing)
        val id = editing!!.id

        viewModel.update {
            it.copy(name = "Idea", targetFile = "notes.org", headline = "Idea %T")
        }
        viewModel.save()
        advanceUntilIdle()

        assertEquals(id, repository.savedLast?.id)
        assertEquals("Idea", repository.savedLast?.name)
        assertNull(viewModel.state.value.editing)
    }

    @Test
    fun `invalid template is not saved`() = runTest {
        val repository = FakeTemplateRepository()
        val viewModel = CaptureTemplatesViewModel(repository)
        advanceUntilIdle()
        viewModel.startCreate()
        viewModel.update { it.copy(name = "Bad", targetFile = "../escape.org") }

        viewModel.save()
        advanceUntilIdle()

        val validation = viewModel.state.value.validation
        assertTrue(validation is CaptureTemplateValidation.Invalid)
        assertNull(repository.savedLast)
    }

    @Test
    fun `built-in template cannot be edited or deleted`() = runTest {
        val repository = FakeTemplateRepository()
        val viewModel = CaptureTemplatesViewModel(repository)
        advanceUntilIdle()
        val builtIn = viewModel.state.value.templates.first()

        viewModel.startEdit(builtIn)
        viewModel.delete(builtIn)
        advanceUntilIdle()

        assertNull(viewModel.state.value.editing)
        assertTrue(repository.deleted.isEmpty())
    }

    @Test
    fun `deletes a custom template`() = runTest {
        val repository = FakeTemplateRepository()
        val viewModel = CaptureTemplatesViewModel(repository)
        advanceUntilIdle()
        val custom = viewModel.state.value.templates.last()

        viewModel.delete(custom)
        advanceUntilIdle()

        assertEquals(listOf(custom.id), repository.deleted)
    }

    private class FakeTemplateRepository : CaptureTemplateRepository {

        private val custom = CaptureTemplate(
            id = "custom",
            name = "Custom",
            targetFile = "notes.org",
            headline = "Note %t",
        )

        var savedLast: CaptureTemplate? = null
        val deleted = mutableListOf<String>()

        override suspend fun templates(): List<CaptureTemplate> =
            listOf(CaptureTemplates.default(), custom)

        override suspend fun save(template: CaptureTemplate) {
            savedLast = template
        }

        override suspend fun delete(id: String) {
            deleted += id
        }
    }
}
