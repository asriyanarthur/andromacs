package com.example.andromacs.feature.files

import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.R
import com.example.andromacs.core.io.OrgFileSummary
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.feature.editor.EditorDocumentRepository
import com.example.andromacs.feature.editor.EditorLoadResult
import com.example.andromacs.feature.editor.EditorRoute
import com.example.andromacs.feature.editor.EditorSaveRepository
import com.example.andromacs.feature.buffer.BufferEntry
import com.example.andromacs.feature.buffer.BufferListModel
import com.example.andromacs.feature.buffer.BufferView
import com.example.andromacs.ui.navigation.DrawerHost
import com.example.andromacs.ui.theme.AndromacsTheme
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented UI tests for the file drawer (S-020 FR-A1/FR-A3/FR-A4/FR-A6,
 * T-114, TC-7/TC-8).
 *
 * Not executed in the current no-SDK environment (no emulator/device).
 */
@RunWith(AndroidJUnit4::class)
class FileDrawerTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private val files = listOf(
        OrgFileSummary("inbox.org", "inbox.org", 1_000L, 3_000L),
        OrgFileSummary("projects/todo.org", "todo.org", 2_000L, 2_000L),
        OrgFileSummary("archive/old.org", "old.org", 3_000L, 1_000L),
    )

    private val loaded = FolderSetupState.Loaded(folderUri = FOLDER_URI, files = files)

    private object FakeEditorRepository : EditorDocumentRepository {
        override suspend fun load(relativePath: String): EditorLoadResult =
            EditorLoadResult.Loaded(EditorBuffer.fromText("* Inbox\n"))
    }

    private object NoSave : EditorSaveRepository {
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome {
            error("drawer test does not save")
        }
    }

    @Test
    fun mxListBuffers_opensDrawer_currentFileSelected_tapOpensFile() {
        var opened: String? = null
        var drawerStateRef: DrawerState? = null
        composeRule.setContent {
            AndromacsTheme {
                val drawerState = rememberDrawerState(DrawerValue.Closed)
                drawerStateRef = drawerState
                val scope = rememberCoroutineScope()
                DrawerHost(
                    drawerState = drawerState,
                    expanded = false,
                    drawerContent = {
                        FileDrawerContent(
                            state = loaded,
                            currentPath = "inbox.org",
                            onFileClick = { opened = it },
                            onRefresh = {},
                            onChooseFolder = {},
                            onFolderScreen = {},
                            onSearch = {},
                            onAgenda = {},
                            onSettings = {},
                        )
                    },
                ) {
                    EditorRoute(
                        relativePath = "inbox.org",
                        repository = FakeEditorRepository,
                        saveRepository = NoSave,
                        onBack = {},
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                    )
                }
            }
        }

        // P-010 (T-380): ☰ в шапке outline больше нет; тот же drawer открывается
        // через существующий M-x list-buffers.
        composeRule.onNodeWithTag("editor-mx-fab").performClick()
        composeRule.onNodeWithTag("mx-input").performTextInput("list-buffers")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-item-list-buffers", useUnmergedTree = true).performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            drawerStateRef?.isOpen == true
        }
        composeRule.onNodeWithTag("drawer-filter").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer-file:inbox.org").assertIsSelected()
        composeRule.onNodeWithTag("drawer-file:projects/todo.org").assertIsNotSelected()

        composeRule.onNodeWithTag("drawer-file:projects/todo.org").performClick()
        composeRule.runOnIdle { assertEquals("projects/todo.org", opened) }
    }

    @Test
    fun filter_narrowsAndResetRestoresList() {
        composeRule.setContent {
            AndromacsTheme {
                FileDrawerContent(
                    state = loaded,
                    currentPath = null,
                    onFileClick = {},
                    onRefresh = {},
                    onChooseFolder = {},
                    onFolderScreen = {},
                    onSearch = {},
                    onAgenda = {},
                    onSettings = {},
                )
            }
        }

        composeRule.onNodeWithTag("drawer-filter").performTextInput("todo")
        composeRule.onNodeWithTag("drawer-file:projects/todo.org").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer-file:inbox.org").assertDoesNotExist()
        composeRule.onNodeWithTag("drawer-file:archive/old.org").assertDoesNotExist()

        composeRule.onNodeWithTag("drawer-filter").performTextClearance()
        composeRule.onNodeWithTag("drawer-file:inbox.org").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer-file:archive/old.org").assertIsDisplayed()
    }

    @Test
    fun filter_withoutMatches_offersReset() {
        composeRule.setContent {
            AndromacsTheme {
                FileDrawerContent(
                    state = loaded,
                    currentPath = null,
                    onFileClick = {},
                    onRefresh = {},
                    onChooseFolder = {},
                    onFolderScreen = {},
                    onSearch = {},
                    onAgenda = {},
                    onSettings = {},
                )
            }
        }

        composeRule.onNodeWithTag("drawer-filter").performTextInput("zzz")
        composeRule.onNodeWithTag("drawer-empty").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.drawer_filter_reset))
            .assertIsDisplayed()
    }

    @Test
    fun noFolder_showsChooseAction() {
        composeRule.setContent {
            AndromacsTheme {
                FileDrawerContent(
                    state = FolderSetupState.NoFolder(),
                    currentPath = null,
                    onFileClick = {},
                    onRefresh = {},
                    onChooseFolder = {},
                    onFolderScreen = {},
                    onSearch = {},
                    onAgenda = {},
                    onSettings = {},
                )
            }
        }

        composeRule.onNodeWithTag("drawer-choose-folder").assertIsDisplayed()
    }

    @Test
    fun wideScreen_drawerIsPermanent() {
        composeRule.setContent {
            AndromacsTheme {
                DrawerHost(
                    drawerState = rememberDrawerState(DrawerValue.Closed),
                    expanded = true,
                    drawerContent = {
                        FileDrawerContent(
                            state = loaded,
                            currentPath = "inbox.org",
                            onFileClick = {},
                            onRefresh = {},
                            onChooseFolder = {},
                            onFolderScreen = {},
                            onSearch = {},
                            onAgenda = {},
                            onSettings = {},
                        )
                    },
                ) {
                    androidx.compose.material3.Text("content")
                }
            }
        }

        // No hamburger is required: the drawer is visible without opening it.
        composeRule.onNodeWithTag("drawer-filter").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer-open").assertDoesNotExist()
    }

    // ------------------------------------------------------------------
    // Секция «Буферы» (S-041 FR-B2, TC-8, T-238)
    // ------------------------------------------------------------------

    private val buffers = listOf(
        BufferEntry("projects/todo.org"),
        BufferEntry("inbox.org"),
    )

    @Test
    fun buffersSection_showsMruRowsMarkersAndKill() {
        var clicked: String? = null
        var killed: String? = null
        composeRule.setContent {
            AndromacsTheme {
                FileDrawerContent(
                    state = loaded,
                    currentPath = "projects/todo.org",
                    buffers = buffers,
                    dirtyPaths = setOf("projects/todo.org"),
                    onBufferClick = { clicked = it },
                    onBufferKill = { killed = it },
                    onFileClick = {},
                    onRefresh = {},
                    onChooseFolder = {},
                    onFolderScreen = {},
                    onSearch = {},
                    onAgenda = {},
                    onSettings = {},
                )
            }
        }

        composeRule.onNodeWithTag("drawer-buffers").assertIsDisplayed()
        // MRU-порядок: текущий dirty-буфер первый, выделен; маркеры «*.».
        composeRule.onNodeWithTag("drawer-buffer:projects/todo.org").assertIsSelected()
        composeRule.onNodeWithTag("drawer-buffer:inbox.org").assertIsNotSelected()
        composeRule.onNodeWithText("*.", useUnmergedTree = true).assertExists()

        // ✕ вызывает kill с путём буфера; тап по строке — переключение.
        composeRule.onNodeWithTag("drawer-buffer-kill:inbox.org", useUnmergedTree = true)
            .performClick()
        composeRule.runOnIdle { assertEquals("inbox.org", killed) }
        composeRule.onNodeWithTag("drawer-buffer:inbox.org").performClick()
        composeRule.runOnIdle { assertEquals("inbox.org", clicked) }
    }

    @Test
    fun buffersSection_hiddenWhenEmpty_filesSectionUnchanged() {
        var opened: String? = null
        composeRule.setContent {
            AndromacsTheme {
                FileDrawerContent(
                    state = loaded,
                    currentPath = "inbox.org",
                    onFileClick = { opened = it },
                    onRefresh = {},
                    onChooseFolder = {},
                    onFolderScreen = {},
                    onSearch = {},
                    onAgenda = {},
                    onSettings = {},
                )
            }
        }

        // Нет буферов — секция скрыта, панель выглядит как до M54 (S-020).
        composeRule.onNodeWithTag("drawer-buffers").assertDoesNotExist()
        composeRule.onNodeWithTag("drawer-filter").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer-file:inbox.org").assertIsSelected()
        composeRule.onNodeWithTag("drawer-file:projects/todo.org").performClick()
        composeRule.runOnIdle { assertEquals("projects/todo.org", opened) }
    }

    @Test
    fun buffersSection_withBuffers_filesSectionStillWorks() {
        var opened: String? = null
        composeRule.setContent {
            AndromacsTheme {
                FileDrawerContent(
                    state = loaded,
                    currentPath = "inbox.org",
                    buffers = buffers,
                    onFileClick = { opened = it },
                    onRefresh = {},
                    onChooseFolder = {},
                    onFolderScreen = {},
                    onSearch = {},
                    onAgenda = {},
                    onSettings = {},
                )
            }
        }

        // Секция файлов и её теги/поведение не меняются (AC-D1).
        composeRule.onNodeWithTag("drawer-buffers").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer-filter").performTextInput("old")
        composeRule.onNodeWithTag("drawer-file:archive/old.org").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer-file:archive/old.org").performClick()
        composeRule.runOnIdle { assertEquals("archive/old.org", opened) }
    }

    @Test
    fun buffersSection_occurRowHasSpecialTag() {
        composeRule.setContent {
            AndromacsTheme {
                FileDrawerContent(
                    state = loaded,
                    currentPath = null,
                    buffers = listOf(
                        BufferEntry(BufferListModel.OCCUR_PATH),
                        BufferEntry("inbox.org"),
                    ),
                    onFileClick = {},
                    onRefresh = {},
                    onChooseFolder = {},
                    onFolderScreen = {},
                    onSearch = {},
                    onAgenda = {},
                    onSettings = {},
                )
            }
        }

        composeRule.onNodeWithTag("drawer-buffer-occur").assertIsDisplayed()
        composeRule.onNodeWithText(BufferListModel.OCCUR_PATH, useUnmergedTree = true)
            .assertExists()
    }

    // ------------------------------------------------------------------
    // Фильтр обеих секций (S-041 FR-B2 ред. M54 dogfood, T-242)
    // ------------------------------------------------------------------

    @Test
    fun filter_narrowsBothSections_buffersByNameOrPath() {
        composeRule.setContent {
            AndromacsTheme {
                FileDrawerContent(
                    state = loaded,
                    currentPath = null,
                    buffers = buffers,
                    onFileClick = {},
                    onRefresh = {},
                    onChooseFolder = {},
                    onFolderScreen = {},
                    onSearch = {},
                    onAgenda = {},
                    onSettings = {},
                )
            }
        }

        // «todo» matches projects/todo.org in BOTH sections (name/path predicate).
        composeRule.onNodeWithTag("drawer-filter").performTextInput("todo")
        composeRule.onNodeWithTag("drawer-buffer:projects/todo.org").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer-buffer:inbox.org").assertDoesNotExist()
        composeRule.onNodeWithTag("drawer-file:projects/todo.org").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer-file:inbox.org").assertDoesNotExist()

        // Path-only match («archive/») keeps archive/old.org in the files; the
        // buffers (none under archive/) hide the section.
        composeRule.onNodeWithTag("drawer-filter").performTextClearance()
        composeRule.onNodeWithTag("drawer-filter").performTextInput("archive/")
        composeRule.onNodeWithTag("drawer-file:archive/old.org").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer-buffers").assertDoesNotExist()
    }

    @Test
    fun filter_occurBufferMatchesOccur_caseInsensitive() {
        composeRule.setContent {
            AndromacsTheme {
                FileDrawerContent(
                    state = loaded,
                    currentPath = null,
                    buffers = listOf(
                        BufferEntry(BufferListModel.OCCUR_PATH),
                        BufferEntry("inbox.org"),
                    ),
                    onFileClick = {},
                    onRefresh = {},
                    onChooseFolder = {},
                    onFolderScreen = {},
                    onSearch = {},
                    onAgenda = {},
                    onSettings = {},
                )
            }
        }

        composeRule.onNodeWithTag("drawer-filter").performTextInput("OCCUR")
        composeRule.onNodeWithTag("drawer-buffer-occur").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer-buffer:inbox.org").assertDoesNotExist()
    }

    @Test
    fun filter_noBufferMatch_hidesBufferSection_filesResetStillWorks() {
        composeRule.setContent {
            AndromacsTheme {
                FileDrawerContent(
                    state = loaded,
                    currentPath = null,
                    buffers = buffers,
                    onFileClick = {},
                    onRefresh = {},
                    onChooseFolder = {},
                    onFolderScreen = {},
                    onSearch = {},
                    onAgenda = {},
                    onSettings = {},
                )
            }
        }

        // «zzz» matches nothing: buffers section hidden, files empty-state + reset.
        composeRule.onNodeWithTag("drawer-filter").performTextInput("zzz")
        composeRule.onNodeWithTag("drawer-buffers").assertDoesNotExist()
        composeRule.onNodeWithTag("drawer-empty").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer-filter-reset").performClick()
        // Reset restores BOTH sections.
        composeRule.onNodeWithTag("drawer-buffers").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer-file:inbox.org").assertIsDisplayed()
    }

    @Test
    fun filter_fieldSitsAboveBothSections() {
        composeRule.setContent {
            AndromacsTheme {
                FileDrawerContent(
                    state = loaded,
                    currentPath = null,
                    buffers = buffers,
                    onFileClick = {},
                    onRefresh = {},
                    onChooseFolder = {},
                    onFolderScreen = {},
                    onSearch = {},
                    onAgenda = {},
                    onSettings = {},
                )
            }
        }

        val filter = composeRule.onNodeWithTag("drawer-filter").fetchSemanticsNode().boundsInRoot
        val buffers = composeRule.onNodeWithTag("drawer-buffers").fetchSemanticsNode().boundsInRoot
        val files = composeRule.onNodeWithTag("drawer-file:inbox.org").fetchSemanticsNode().boundsInRoot
        // Поле фильтра НАД обеими секциями (под DrawerHeader).
        assertTrue("filter above buffers: $filter vs $buffers", filter.bottom <= buffers.top)
        assertTrue("buffers above files: $buffers vs $files", buffers.bottom <= files.top)
    }

    private companion object {
        const val FOLDER_URI =
            "content://com.android.externalstorage.documents/tree/primary%3AOrg"
    }
}
