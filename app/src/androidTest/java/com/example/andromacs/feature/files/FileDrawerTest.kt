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
import com.example.andromacs.feature.outline.OutlineScreen
import com.example.andromacs.feature.outline.OutlineState
import com.example.andromacs.ui.navigation.DrawerHost
import com.example.andromacs.ui.theme.AndromacsTheme
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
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

    @Test
    fun hamburger_opensDrawer_currentFileSelected_tapOpensFile() {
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
                    OutlineScreen(
                        relativePath = "inbox.org",
                        state = OutlineState.Loading,
                        onBack = {},
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                    )
                }
            }
        }

        composeRule.onNodeWithTag("drawer-open").performClick()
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

    private companion object {
        const val FOLDER_URI =
            "content://com.android.externalstorage.documents/tree/primary%3AOrg"
    }
}
