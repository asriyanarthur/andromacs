package com.example.andromacs.feature.capture

import com.example.andromacs.core.editor.CaptureTemplate
import com.example.andromacs.core.editor.CaptureTemplates
import com.example.andromacs.core.editor.RenderedCapture
import com.example.andromacs.core.io.save.CaptureOutcome
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.io.FileFingerprint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
 * JVM unit tests for [CaptureViewModel] (T-032). Not executed in this no-SDK
 * environment because `:app` needs an Android SDK.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CaptureViewModelTest {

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
    fun `blank input cannot be saved`() = runTest {
        val repository = FakeCaptureRepository()
        val viewModel = viewModel(repository, testScheduler)

        assertFalse(viewModel.state.value.canSave)
        viewModel.save()
        advanceUntilIdle()

        assertEquals(0, repository.calls)
        assertNull(viewModel.state.value.completed)
    }

    @Test
    fun `created result is reported after saving`() = runTest {
        val repository = FakeCaptureRepository().apply {
            outcome = CaptureOutcome.Created(success("inbox.org"))
        }
        val viewModel = viewModel(repository, testScheduler)
        viewModel.onTextChanged("buy milk")

        viewModel.save()
        advanceUntilIdle()

        assertEquals(1, repository.calls)
        assertEquals("buy milk", repository.lastNote)
        assertEquals(1234L, repository.lastTimestamp ?: -1L)
        assertEquals(true, viewModel.state.value.completed?.created)
        assertFalse(viewModel.state.value.saving)
    }

    @Test
    fun `appended result is reported`() = runTest {
        val repository = FakeCaptureRepository().apply {
            outcome = CaptureOutcome.Appended(success("inbox.org"))
        }
        val viewModel = viewModel(repository, testScheduler)
        viewModel.onTextChanged("note")

        viewModel.save()
        advanceUntilIdle()

        assertEquals(false, viewModel.state.value.completed?.created)
    }

    @Test
    fun `error keeps the text for retry`() = runTest {
        val repository = FakeCaptureRepository().apply {
            outcome = CaptureOutcome.Error(SaveErrorCode.PERMISSION_DENIED, "denied")
        }
        val viewModel = viewModel(repository, testScheduler)
        viewModel.onTextChanged("note")

        viewModel.save()
        advanceUntilIdle()

        assertEquals(SaveErrorCode.PERMISSION_DENIED, viewModel.state.value.errorCode)
        assertEquals("note", viewModel.state.value.text)
        assertTrue(viewModel.state.value.canSave)
        assertNull(viewModel.state.value.completed)
    }

    @Test
    fun `templates are loaded and the inbox is selected`() = runTest {
        val templates = FakeTemplateRepository(
            listOf(CaptureTemplates.default(), customTemplate()),
        )
        val viewModel = viewModel(
            FakeCaptureRepository(),
            testScheduler,
            templates = templates,
            writer = FakeTemplateWriter(),
        )
        advanceUntilIdle()

        assertEquals(2, viewModel.state.value.templates.size)
        assertEquals(CaptureTemplates.DEFAULT_ID, viewModel.state.value.selectedTemplateId)
    }

    @Test
    fun `saving with a template renders and writes to its target`() = runTest {
        val writer = FakeTemplateWriter()
        val viewModel = viewModel(
            FakeCaptureRepository(),
            testScheduler,
            templates = FakeTemplateRepository(
                listOf(CaptureTemplates.default(), customTemplate()),
            ),
            writer = writer,
        )
        advanceUntilIdle()

        viewModel.onTemplateSelected("meeting")
        viewModel.onTextChanged("Agenda")
        assertTrue(viewModel.state.value.canSave)
        viewModel.save()
        advanceUntilIdle()

        assertEquals("work.org", writer.lastTarget)
        val headline = writer.lastRendered?.headline.orEmpty()
        assertTrue(headline, headline.startsWith("TODO Meeting "))
        assertTrue(headline, headline.endsWith(" :work:"))
        assertEquals("Agenda", writer.lastRendered?.body)
        assertEquals(false, viewModel.state.value.completed?.created)
    }

    @Test
    fun `template writer errors are surfaced`() = runTest {
        val writer = FakeTemplateWriter().apply {
            outcome = CaptureOutcome.Error(SaveErrorCode.FILE_MISSING, "missing")
        }
        val viewModel = viewModel(
            FakeCaptureRepository(),
            testScheduler,
            templates = FakeTemplateRepository(listOf(customTemplate())),
            writer = writer,
        )
        advanceUntilIdle()
        viewModel.onTextChanged("note")
        viewModel.save()
        advanceUntilIdle()

        assertEquals(SaveErrorCode.FILE_MISSING, viewModel.state.value.errorCode)
        assertNull(viewModel.state.value.completed)
    }

    private fun customTemplate() = CaptureTemplate(
        id = "meeting",
        name = "Meeting",
        targetFile = "work.org",
        headline = "Meeting %T",
        todoKeyword = "TODO",
        tags = listOf("work"),
    )

    private fun viewModel(
        repository: CaptureRepository,
        scheduler: kotlinx.coroutines.test.TestCoroutineScheduler,
        templates: CaptureTemplateRepository? = null,
        writer: CaptureTemplateWriter? = null,
    ) = CaptureViewModel(
        repository = repository,
        ioDispatcher = UnconfinedTestDispatcher(scheduler),
        now = { 1234L },
        templateRepository = templates,
        templateWriter = writer,
    )

    private fun success(path: String) = SaveSuccess(
        relativePath = path,
        fingerprint = FileFingerprint.of("note".toByteArray()),
        revision = 1,
        usedFallback = false,
    )

    private class FakeTemplateRepository(
        private val templates: List<CaptureTemplate>,
    ) : CaptureTemplateRepository {
        override suspend fun templates(): List<CaptureTemplate> = templates
        override suspend fun save(template: CaptureTemplate) = Unit
        override suspend fun delete(id: String) = Unit
    }

    private inner class FakeTemplateWriter : CaptureTemplateWriter {

        var outcome: CaptureOutcome = CaptureOutcome.Appended(success("work.org"))
        var lastTarget: String? = null
        var lastRendered: RenderedCapture? = null

        override suspend fun captureTemplate(
            targetPath: String,
            rendered: RenderedCapture,
            timestampEpochMillis: Long,
        ): CaptureOutcome {
            lastTarget = targetPath
            lastRendered = rendered
            return outcome
        }
    }

    private class FakeCaptureRepository : CaptureRepository {

        var outcome: CaptureOutcome = CaptureOutcome.Error(SaveErrorCode.PROVIDER_ERROR)
        var calls: Int = 0
            private set
        var lastNote: String? = null
            private set
        var lastTimestamp: Long? = null
            private set

        override suspend fun capture(note: String, timestampEpochMillis: Long): CaptureOutcome {
            calls++
            lastNote = note
            lastTimestamp = timestampEpochMillis
            return outcome
        }
    }
}
