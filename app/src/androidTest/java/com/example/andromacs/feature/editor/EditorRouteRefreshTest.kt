package com.example.andromacs.feature.editor

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Real EditorRoute disposal/re-entry guard for the review finding T-384 M-1. */
class EditorRouteRefreshTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class Repository(var text: String) : EditorDocumentRepository {
        var loads = 0
            private set

        override suspend fun load(relativePath: String): EditorLoadResult {
            loads++
            return EditorLoadResult.Loaded(EditorBuffer.fromText(text))
        }

        // Same revision deliberately: only the known-write key may force reload.
        override suspend fun revision(relativePath: String): Long? = 5L
    }

    private object NoSave : EditorSaveRepository {
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome {
            error("route refresh test must not save")
        }
    }

    private val repository = Repository("* Old\n")
    private val registry = BufferRegistry()
    private var showEditor by mutableStateOf(true)
    private var refreshKey by mutableIntStateOf(0)

    private fun install() {
        composeRule.setContent {
            AndromacsTheme {
                if (showEditor) {
                    EditorRoute(
                        relativePath = "todo.org",
                        repository = repository,
                        saveRepository = NoSave,
                        bufferRegistry = registry,
                        refreshKey = refreshKey,
                        onBack = {},
                    )
                } else {
                    Text("Other screen")
                }
            }
        }
        composeRule.waitUntil(5_000) {
            repository.loads == 1 &&
                composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-text").assertTextContains("Old", substring = true)
    }

    private fun leaveAndReturnAfterSourceChange() {
        composeRule.runOnIdle { showEditor = false }
        composeRule.onNodeWithText("Other screen").assertIsDisplayed()
        composeRule.onNodeWithTag("editor-text").assertDoesNotExist()

        composeRule.runOnIdle {
            repository.text = "* New\n"
            refreshKey += 1
        }
        composeRule.runOnIdle { showEditor = true }
    }

    @Test
    fun crossScreenWrite_sameRevision_reloadsCleanEditorAfterPop() {
        install()
        leaveAndReturnAfterSourceChange()

        composeRule.waitUntil(5_000) { repository.loads == 2 }
        composeRule.onNodeWithTag("editor-text").assertTextContains("New", substring = true)
        assertTrue("clean reload must be clean", !registry.editor("todo.org")!!.isDirty)
    }

    @Test
    fun crossScreenWrite_sameRevision_neverDiscardsDirtyEditor() {
        install()
        composeRule.waitUntil(5_000) { registry.editor("todo.org") != null }
        composeRule.runOnUiThread {
            registry.editor("todo.org")!!.onTextChanged("* Dirty\n")
        }
        composeRule.onNodeWithTag("editor-text").assertTextContains("Dirty", substring = true)
        assertTrue(registry.editor("todo.org")!!.isDirty)

        leaveAndReturnAfterSourceChange()

        composeRule.onNodeWithTag("editor-text").assertTextContains("Dirty", substring = true)
        assertEquals("dirty buffer must not reload", 1, repository.loads)
        assertTrue(registry.editor("todo.org")!!.isDirty)
    }
}
