package com.example.andromacs.feature.capture

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.andromacs.core.editor.CaptureTemplate
import com.example.andromacs.core.editor.CaptureTemplates
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * DataStore template persistence (T-054).
 *
 * ⚠️ `:app` tests require an Android SDK and were **not run** here.
 */
class DataStoreCaptureTemplateRepositoryTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var repository: CaptureTemplateRepository

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        repository = DataStoreCaptureTemplateRepository(
            PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(temporaryFolder.root, "settings.preferences_pb") },
            ),
        )
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun `built-in inbox is always first`() = runTest {
        val templates = repository.templates()

        assertEquals(1, templates.size)
        assertEquals(CaptureTemplates.DEFAULT_ID, templates.single().id)
    }

    @Test
    fun `custom template round trips and is replaced by id`() = runTest {
        val template = CaptureTemplate(
            id = "idea",
            name = "Идея",
            targetFile = "notes.org",
            headline = "Идея %T",
            tags = listOf("work"),
            body = "body\nsecond line",
        )

        repository.save(template)
        assertEquals(listOf(CaptureTemplates.DEFAULT_ID, "idea"), repository.templates().map { it.id })

        repository.save(template.copy(name = "Идея 2"))
        val stored = repository.templates().single { it.id == "idea" }
        assertEquals("Идея 2", stored.name)
        assertEquals(2, repository.templates().size)
    }

    @Test
    fun `delete removes custom templates but not the built-in one`() = runTest {
        repository.save(
            CaptureTemplate(id = "x", name = "X", targetFile = "x.org", headline = "X"),
        )

        repository.delete("x")
        repository.delete(CaptureTemplates.DEFAULT_ID)

        assertEquals(listOf(CaptureTemplates.DEFAULT_ID), repository.templates().map { it.id })
    }
}
