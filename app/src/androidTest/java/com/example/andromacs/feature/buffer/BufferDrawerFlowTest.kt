package com.example.andromacs.feature.buffer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.R
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.OrgFileSummary
import com.example.andromacs.core.io.save.SaveErrorCode
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.parser.OrgParseConfig
import com.example.andromacs.core.parser.RustOrgParserEngine
import com.example.andromacs.feature.editor.EditorDocumentRepository
import com.example.andromacs.feature.editor.EditorLoadResult
import com.example.andromacs.feature.editor.EditorRoute
import com.example.andromacs.feature.editor.EditorSaveRepository
import com.example.andromacs.feature.editor.EditorSaveState
import com.example.andromacs.feature.files.FileDrawerContent
import com.example.andromacs.feature.files.FolderSetupState
import com.example.andromacs.feature.mx.MxBufferSheet
import com.example.andromacs.feature.outline.NarrowingSession
import com.example.andromacs.feature.outline.OutlineDocumentRepository
import com.example.andromacs.feature.outline.OutlineLoadResult
import com.example.andromacs.feature.outline.OutlineRoute
import com.example.andromacs.ui.navigation.BackSignals
import com.example.andromacs.ui.navigation.DrawerHost
import com.example.andromacs.ui.navigation.HomeScreen
import com.example.andromacs.ui.navigation.NavState
import com.example.andromacs.ui.navigation.NavigationBackHandler
import com.example.andromacs.ui.navigation.Screen
import com.example.andromacs.ui.navigation.ScreenBackGuard
import com.example.andromacs.ui.theme.AndromacsTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented buffer flows (S-041 TC-8, T-238): the drawer buffer section,
 * tap-to-switch, kill (clean/dirty dialog/save error), the drawer in the
 * editor and Back from a dirty editor without the discard dialog.
 *
 * The harness wires the REAL components exactly like AppRoot (registration
 * on top change, [BufferNavigation] rules, the single [NavigationBackHandler],
 * the kill dialog over the editor save pipeline); only the folder mirror is
 * fake — no user files are touched.
 */
@RunWith(AndroidJUnit4::class)
class BufferDrawerFlowTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    // --- fakes ---------------------------------------------------------------

    private class FakeOutlineRepository : OutlineDocumentRepository {
        override suspend fun load(relativePath: String): OutlineLoadResult {
            val text = "* Task in $relativePath\nBody line\n"
            return OutlineLoadResult.Loaded(
                document = RustOrgParserEngine.parseText(text, relativePath, OrgParseConfig.DEFAULT),
                rawText = text,
            )
        }
    }

    private class FakeEditorRepository : EditorDocumentRepository {
        override suspend fun load(relativePath: String): EditorLoadResult =
            EditorLoadResult.Loaded(EditorBuffer.fromText("* Task in $relativePath\n"))
    }

    private class FakeSaveRepository : EditorSaveRepository {
        var calls: Int = 0
        var outcome: SaveOutcome = SaveOutcome.Error(SaveErrorCode.PROVIDER_ERROR)
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome {
            calls++
            return outcome
        }
    }

    private fun savedOutcome(path: String) = SaveOutcome.Saved(
        SaveSuccess(
            relativePath = path,
            fingerprint = FileFingerprint.of("saved\n".toByteArray()),
            revision = 2L,
            usedFallback = false,
        ),
    )

    // --- harness (the AppRoot buffer wiring) ---------------------------------

    private val registry = BufferRegistry(NarrowingSession())
    private val session = NarrowingSession()
    private val saveRepository = FakeSaveRepository()
    private var drawerStateRef: androidx.compose.material3.DrawerState? = null

    private val files = listOf(
        OrgFileSummary("a.org", "a.org", 1_000L, 1_000L),
        OrgFileSummary("b.org", "b.org", 1_000L, 1_000L),
    )

    @Composable
    private fun Harness(initial: NavState) {
        var navState by remember { mutableStateOf(initial) }
        val drawerState = rememberDrawerState(DrawerValue.Closed)
        drawerStateRef = drawerState
        val scope = rememberCoroutineScope()
        val bufferState by registry.state.collectAsState()
        val outlineGuard = remember { ScreenBackGuard() }
        val editorGuard = remember { ScreenBackGuard() }
        var killDialogPath by remember { mutableStateOf<String?>(null) }
        var killSaving by remember { mutableStateOf(false) }
        var killSaveFailed by remember { mutableStateOf(false) }
        // S-041 FR-M2 (T-240): sheet switch-to-buffer hoisted (как в AppRoot).
        var bufferSheetOpen by remember { mutableStateOf(false) }

        // Регистрация при любой смене вершины (как в AppRoot).
        LaunchedEffect(navState.top) {
            when (val top = navState.top) {
                is Screen.Outline -> registry.touch(top.path, BufferView.OUTLINE)
                is Screen.Editor -> registry.touch(top.path, BufferView.EDITOR)
                else -> Unit
            }
        }

        val top = navState.top
        val currentFilePath = when (top) {
            is Screen.Outline -> top.path
            is Screen.Editor -> top.path
            else -> null
        }
        val closeDrawer: () -> Unit = {
            scope.launch { drawerState.close() }
            Unit
        }
        val openDrawer: () -> Unit = {
            scope.launch { drawerState.open() }
            Unit
        }
        val killBuffer: (String) -> Unit = { path ->
            registry.kill(path)
            navState = BufferNavigation.afterKill(
                navState,
                path,
                registry.state.value.entries,
                HomeScreen.AGENDA,
            )
        }
        val onBufferKill: (String) -> Unit = { path ->
            if (path in registry.state.value.dirtyPaths) {
                killSaveFailed = false
                killDialogPath = path
            } else {
                killBuffer(path)
            }
        }
        val saveAndKill: (String) -> Unit = { path ->
            val vm = registry.editor(path)
            if (vm == null) {
                killDialogPath = null
                killBuffer(path)
            } else if (!killSaving) {
                killSaving = true
                scope.launch {
                    vm.save()
                    val outcome = vm.saveState.first { it !is EditorSaveState.Saving }
                    killSaving = false
                    if (outcome is EditorSaveState.Saved) {
                        killDialogPath = null
                        killBuffer(path)
                    } else {
                        killSaveFailed = true
                    }
                }
            }
        }

        NavigationBackHandler(
            navState = navState,
            signals = BackSignals(
                drawerOpen = drawerState.targetValue == DrawerValue.Open,
                editorSaveConflict = editorGuard.active,
                outlineNarrowingActive = outlineGuard.active,
            ),
            onCloseDrawer = closeDrawer,
            onHandledByScreen = {
                when (navState.top) {
                    is Screen.Editor -> editorGuard.requestBack()
                    is Screen.Outline -> outlineGuard.requestBack()
                    else -> Unit
                }
            },
            onPop = { navState = navState.pop() },
        )

        DrawerHost(
            drawerState = drawerState,
            expanded = false,
            drawerContent = {
                FileDrawerContent(
                    state = FolderSetupState.Loaded(folderUri = "content://test", files = files),
                    currentPath = currentFilePath,
                    buffers = bufferState.entries,
                    dirtyPaths = bufferState.dirtyPaths,
                    onBufferClick = { path ->
                        val current = navState.top
                        val isCurrent = (current is Screen.Outline && current.path == path) ||
                            (current is Screen.Editor && current.path == path)
                        if (isCurrent) {
                            closeDrawer()
                        } else {
                            closeDrawer()
                            val entry = registry.state.value.entries.firstOrNull { it.path == path }
                            if (entry != null) {
                                navState = BufferNavigation.switchTo(navState, entry)
                            }
                        }
                    },
                    onBufferKill = onBufferKill,
                    onFileClick = { path ->
                        navState = NavState.of(Screen.Agenda).push(Screen.Outline(path))
                        closeDrawer()
                    },
                    onRefresh = {},
                    onChooseFolder = {},
                    onFolderScreen = {},
                    onSearch = {},
                    onAgenda = {},
                    onSettings = {},
                )
            },
        ) {
            when (val screen = navState.top) {
                Screen.Agenda -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("agenda-screen"),
                ) {
                    TextButton(onClick = openDrawer, modifier = Modifier.testTag("agenda-drawer")) {
                        Text("☰")
                    }
                }
                is Screen.Outline -> OutlineRoute(
                    relativePath = screen.path,
                    repository = FakeOutlineRepository(),
                    narrowingSession = session,
                    bufferRegistry = registry,
                    backGuard = outlineGuard,
                    onBack = { navState = navState.pop() },
                    onEdit = { navState = navState.push(Screen.Editor(screen.path)) },
                    onOpenDrawer = openDrawer,
                    // S-041 FR-M2 (T-240): M-x wiring как в AppRoot.
                    onSwitchToBuffer = { bufferSheetOpen = true },
                    onKillBuffer = { onBufferKill(screen.path) },
                )
                is Screen.Editor -> EditorRoute(
                    relativePath = screen.path,
                    repository = FakeEditorRepository(),
                    saveRepository = saveRepository,
                    narrowingSession = session,
                    bufferRegistry = registry,
                    backGuard = editorGuard,
                    onBack = { navState = navState.pop() },
                    onOpenDrawer = openDrawer,
                    // S-041 FR-M2 (T-240): M-x wiring как в AppRoot.
                    onSwitchToBuffer = { bufferSheetOpen = true },
                    onKillBuffer = { onBufferKill(screen.path) },
                )
                else -> Text("unsupported screen")
            }
        }

        // Sheet switch-to-buffer (S-041 FR-M2, T-240) — как в AppRoot: тап
        // переключает буфер по правилу FR-B3 и закрывает sheet; текущий —
        // просто закрыть.
        if (bufferSheetOpen) {
            MxBufferSheet(
                buffers = bufferState.entries,
                dirtyPaths = bufferState.dirtyPaths,
                currentPath = currentFilePath,
                onDismiss = { bufferSheetOpen = false },
                onBufferClick = { path ->
                    bufferSheetOpen = false
                    if (path != currentFilePath) {
                        val entry = registry.state.value.entries.firstOrNull { it.path == path }
                        if (entry != null) {
                            navState = BufferNavigation.switchTo(navState, entry)
                        }
                    }
                },
            )
        }

        val killPath = killDialogPath
        if (killPath != null) {
            AlertDialog(
                onDismissRequest = { if (!killSaving) killDialogPath = null },
                title = { Text(stringResource(R.string.kill_dirty_title)) },
                text = {
                    Column {
                        Text(
                            stringResource(
                                R.string.kill_dirty_message,
                                killPath.substringAfterLast('/'),
                            ),
                        )
                        if (killSaveFailed) {
                            Text(
                                text = stringResource(R.string.kill_save_failed),
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("kill-save-failed"),
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = { saveAndKill(killPath) },
                        enabled = !killSaving,
                        modifier = Modifier.testTag("kill-save"),
                    ) {
                        Text(stringResource(R.string.kill_save))
                    }
                },
                dismissButton = {
                    Column {
                        TextButton(
                            onClick = {
                                killDialogPath = null
                                killBuffer(killPath)
                            },
                            enabled = !killSaving,
                            modifier = Modifier.testTag("kill-discard"),
                        ) {
                            Text(stringResource(R.string.kill_discard))
                        }
                        TextButton(
                            onClick = { killDialogPath = null },
                            enabled = !killSaving,
                            modifier = Modifier.testTag("kill-cancel"),
                        ) {
                            Text(stringResource(R.string.kill_cancel))
                        }
                    }
                },
            )
        }
    }

    // --- helpers -------------------------------------------------------------

    private fun setHarness(initial: NavState = NavState.of(Screen.Agenda)) {
        composeRule.setContent { AndromacsTheme { Harness(initial) } }
        composeRule.waitForIdle()
    }

    /**
     * «Назад» закрывает панель (FR-N2). Открытие панели гасит IME
     * (`AppRoot.openDrawer`, T-317 круг 2 / D-11), поэтому хватает одного BACK;
     * ждём фактического закрытия без `Thread.sleep`.
     */
    private fun closeDrawerWithBack() {
        Espresso.pressBack()
        composeRule.waitForIdle()
        composeRule.waitUntil(5_000) { drawerStateRef?.isOpen == false }
    }

    private fun openDrawer() {
        // ☰ остаётся только на поверхностях со старой шапкой / кнопке повестки.
        // В редакторе (T-317) и outline (P-010/T-380) шапки нет: выбираем FAB
        // текущей поверхности и открываем панель через M-x `list-buffers`.
        when {
            composeRule.onAllNodesWithTag("drawer-open")
                .fetchSemanticsNodes().isNotEmpty() -> "drawer-open"

            composeRule.onAllNodesWithTag("agenda-drawer")
                .fetchSemanticsNodes().isNotEmpty() -> "agenda-drawer"

            else -> {
                val fabTag = when {
                    composeRule.onAllNodesWithTag("outline-mx-fab")
                        .fetchSemanticsNodes().isNotEmpty() -> "outline-mx-fab"
                    composeRule.onAllNodesWithTag("editor-mx-fab")
                        .fetchSemanticsNodes().isNotEmpty() -> "editor-mx-fab"
                    else -> error("Нет M-x FAB для открытия drawer")
                }
                openMxCommand(fabTag, "list-buffers")
                composeRule.onNodeWithTag("mx-item-list-buffers", useUnmergedTree = true)
                    .performClick()
                composeRule.waitForIdle()
                composeRule.waitUntil(5_000) { drawerStateRef?.isOpen == true }
                // ИME гасит сам openDrawer (D-11) — закрывать клавиатуру вручную
                // и «съедать» первый BACK больше не нужно.
                return
            }
        }.let { tag ->
            composeRule.onNodeWithTag(tag).performClick()
            composeRule.waitForIdle()
            composeRule.waitUntil(5_000) { drawerStateRef?.isOpen == true }
        }
    }

    private fun openFileFromDrawer(path: String) {
        openDrawer()
        composeRule.onNodeWithTag("drawer-file:$path").performClick()
        composeRule.waitUntil(5_000) { drawerStateRef?.isOpen == false }
        composeRule.waitForIdle()
    }

    private fun makeEditorDirty(path: String) {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
        // Фокус/input-session перед вводом (testing-flaky.md п.1, headless-AVD).
        composeRule.onNodeWithTag("editor-text").performClick()
        composeRule.onNodeWithTag("editor-text").performTextInput("EDIT ")
        composeRule.onNodeWithTag("editor-text").assertTextContains("EDIT", substring = true)
        composeRule.waitUntil(5_000) { path in registry.state.value.dirtyPaths }
    }

    /**
     * P-010 (T-380): «Редактировать» — иконка ✎ в нижней status line outline
     * (testTag `outline-edit-action`), текстовой кнопки в шапке больше нет.
     */
    private fun openEditorFromOutline() {
        composeRule.onNodeWithTag("outline-edit-action").assertIsDisplayed().performClick()
    }

    private fun waitOutline(path: String) {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("outline-row-0").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("outline-row-0").assertTextContains(path, substring = true)
    }

    // --- flows ---------------------------------------------------------------

    @Test
    fun drawerOpensInEditor_andShowsDirtyBuffer() {
        setHarness()
        openFileFromDrawer("a.org")
        waitOutline("a.org")
        openEditorFromOutline()
        makeEditorDirty("a.org")

        // FR-B7: панель открывается в редакторе (☰), секция буферов видна.
        openDrawer()
        composeRule.onNodeWithTag("drawer-buffers").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer-buffer:a.org").assertIsDisplayed()
        composeRule.onNodeWithText("*.", useUnmergedTree = true).assertExists()
    }

    @Test
    fun tapBuffer_switchesToItsLastView_andClosesDrawer() {
        setHarness()
        openFileFromDrawer("a.org")
        waitOutline("a.org")
        openFileFromDrawer("b.org")
        waitOutline("b.org")

        // Тап по буферу a.org → replace вершины, панель закрывается.
        openDrawer()
        composeRule.onNodeWithTag("drawer-buffer:a.org").performClick()
        composeRule.waitUntil(5_000) { drawerStateRef?.isOpen == false }
        waitOutline("a.org")
        assertEquals("a.org", registry.state.value.entries.first().path)
    }

    @Test
    fun tapCurrentBuffer_onlyClosesDrawer() {
        setHarness()
        openFileFromDrawer("a.org")
        waitOutline("a.org")

        openDrawer()
        composeRule.onNodeWithTag("drawer-buffer:a.org").performClick()
        composeRule.waitUntil(5_000) { drawerStateRef?.isOpen == false }
        waitOutline("a.org")
        assertEquals(1, registry.state.value.entries.size)
    }

    @Test
    fun drawerFilter_filtersTheBufferSectionToo() {
        // S-041 FR-B2 ред. M54 dogfood (T-242): the panel filter filters BOTH
        // sections — buffers use the same name-or-path predicate as the files.
        setHarness()
        openFileFromDrawer("a.org")
        waitOutline("a.org")
        openFileFromDrawer("b.org")
        waitOutline("b.org")

        openDrawer()
        composeRule.onNodeWithTag("drawer-buffers").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer-buffer:a.org").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer-buffer:b.org").assertIsDisplayed()

        // «a.org» keeps the a.org buffer, hides b.org (and filters the files).
        composeRule.onNodeWithTag("drawer-filter").performTextInput("a.org")
        composeRule.onNodeWithTag("drawer-buffer:a.org").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer-buffer:b.org").assertDoesNotExist()
        composeRule.onNodeWithTag("drawer-file:a.org").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer-file:b.org").assertDoesNotExist()
    }

    @Test
    fun killCleanBuffer_removesRowImmediately() {
        setHarness()
        openFileFromDrawer("a.org")
        waitOutline("a.org")
        openFileFromDrawer("b.org")
        waitOutline("b.org")

        openDrawer()
        composeRule.onNodeWithTag("drawer-buffer-kill:a.org", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("drawer-buffer:a.org").assertDoesNotExist()
        composeRule.onNodeWithTag("drawer-buffer:b.org").assertIsDisplayed()
        // Текущий экран не тронут, файл на диске не удалялся (fake-зеркало).
        waitOutline("b.org")
        assertEquals(0, saveRepository.calls)
    }

    @Test
    fun killDirtyBuffer_dialogCancelKeepsBuffer() {
        setHarness()
        openFileFromDrawer("b.org")
        waitOutline("b.org")
        openEditorFromOutline()
        makeEditorDirty("b.org")

        openDrawer()
        composeRule.onNodeWithTag("drawer-buffer-kill:b.org", useUnmergedTree = true)
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.kill_dirty_title))
            .assertIsDisplayed()

        composeRule.onNodeWithTag("kill-cancel").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("drawer-buffer:b.org").assertIsDisplayed()
        assertTrue("b.org" in registry.state.value.dirtyPaths)
    }

    @Test
    fun killDirtyBuffer_discardReleasesAndSwitchesToNextMru() {
        setHarness()
        openFileFromDrawer("a.org")
        waitOutline("a.org")
        openFileFromDrawer("b.org")
        waitOutline("b.org")
        openEditorFromOutline()
        makeEditorDirty("b.org")

        openDrawer()
        composeRule.onNodeWithTag("drawer-buffer-kill:b.org", useUnmergedTree = true)
            .performClick()
        composeRule.onNodeWithTag("kill-discard").performClick()
        composeRule.waitUntil(5_000) {
            registry.state.value.entries.none { it.path == "b.org" }
        }
        // Панель остаётся открытой (ibuffer-поведение); «Назад» закрывает её.
        closeDrawerWithBack()

        // Буфер убит и освобождён, переключение на следующий MRU (a.org),
        // save-pipeline не вызывался — файл цел.
        waitOutline("a.org")
        assertNull(registry.editor("b.org"))
        assertFalse(registry.state.value.entries.any { it.path == "b.org" })
        assertEquals(0, saveRepository.calls)
    }

    @Test
    fun killDirtyBuffer_saveErrorKeepsBufferOpen() {
        setHarness()
        openFileFromDrawer("b.org")
        waitOutline("b.org")
        openEditorFromOutline()
        makeEditorDirty("b.org")

        openDrawer()
        composeRule.onNodeWithTag("drawer-buffer-kill:b.org", useUnmergedTree = true)
            .performClick()
        composeRule.onNodeWithTag("kill-save").performClick()

        // Ошибка сохранения: сообщение, буфер НЕ закрыт (FR-B4).
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("kill-save-failed").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("kill-save-failed").assertIsDisplayed()
        assertTrue(registry.state.value.entries.any { it.path == "b.org" })
        assertTrue("b.org" in registry.state.value.dirtyPaths)
        assertEquals(1, saveRepository.calls)
    }

    @Test
    fun killDirtyBuffer_saveSuccessClosesBuffer() {
        saveRepository.outcome = savedOutcome("b.org")
        setHarness()
        openFileFromDrawer("a.org")
        waitOutline("a.org")
        openFileFromDrawer("b.org")
        waitOutline("b.org")
        openEditorFromOutline()
        makeEditorDirty("b.org")

        openDrawer()
        composeRule.onNodeWithTag("drawer-buffer-kill:b.org", useUnmergedTree = true)
            .performClick()
        composeRule.onNodeWithTag("kill-save").performClick()
        composeRule.waitUntil(5_000) {
            registry.state.value.entries.none { it.path == "b.org" }
        }
        closeDrawerWithBack()

        waitOutline("a.org")
        assertEquals(1, saveRepository.calls)
        assertFalse(registry.state.value.entries.any { it.path == "b.org" })
        assertNull(registry.editor("b.org"))
    }

    @Test
    fun backFromDirtyEditor_popsWithoutDiscardDialog_bufferStaysAlive() {
        setHarness(
            NavState.of(Screen.Agenda)
                .push(Screen.Outline("a.org"))
                .push(Screen.Editor("a.org")),
        )
        makeEditorDirty("a.org")
        // Первый «Назад» при открытой IME гасит клавиатуру — закрываем её явно,
        // чтобы проверялся именно диспетчер навигации (S-026 FR-3).
        Espresso.closeSoftKeyboard()
        composeRule.waitForIdle()

        Espresso.pressBack()
        composeRule.waitForIdle()

        // FR-B7: никакого диалога выброса — pop в outline, буфер жив с «*».
        composeRule.onNodeWithText(context.getString(R.string.editor_discard_title))
            .assertDoesNotExist()
        waitOutline("a.org")
        assertTrue("a.org" in registry.state.value.dirtyPaths)
    }

    @Test
    fun killCurrentLastBuffer_goesHome() {
        setHarness()
        openFileFromDrawer("a.org")
        waitOutline("a.org")

        openDrawer()
        composeRule.onNodeWithTag("drawer-buffer-kill:a.org", useUnmergedTree = true)
            .performClick()
        composeRule.waitUntil(5_000) { registry.state.value.entries.isEmpty() }
        // T-332: смерть сфокусированного KeyHostView с живой IME-сессией
        // (T-329 — хост в фокусе на входе) оставляет churn insets-состояния:
        // IME дорисовывается, и первый «Назад» уходит на HIDE_SOFT_INPUT_
        // BY_BACK_KEY (ImeTracker). В РЕАЛЬНОМ приложении следующий экран
        // сам перезабирает соединение — его KeyHostView берёт фокус на
        // входе (LaunchedEffect requestFocus), churn гасится до «Назада»
        // (так проходят kill-тесты с живым outline). Harness-версия
        // «домашнего» экрана — голый Box БЕЗ хоста, соединение никто не
        // перезабирает — гасим явно, как это уже делает
        // backFromDirtyEditor_… (S-026 FR-3): проверяем диспетчер, а не
        // гонку insets.
        Espresso.closeSoftKeyboard()
        composeRule.waitForIdle()
        closeDrawerWithBack()

        composeRule.onNodeWithTag("agenda-screen").assertIsDisplayed()
        assertTrue(registry.state.value.entries.isEmpty())
    }

    // ------------------------------------------------------------------
    // M-x buffer commands through the AppRoot wiring (S-041 FR-M2, T-240)
    // ------------------------------------------------------------------

    /** Opens the screen's M-x palette and filters it to one command by id. */
    private fun openMxCommand(fabTag: String, id: String) {
        composeRule.onNodeWithTag(fabTag).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("mx-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mx-input").performTextInput(id)
        composeRule.waitForIdle()
    }

    @Test
    fun mxListBuffers_opensTheDrawerWithTheBufferSection() {
        setHarness()
        openFileFromDrawer("a.org")
        waitOutline("a.org")

        openMxCommand("outline-mx-fab", "list-buffers")
        composeRule.onNodeWithTag("mx-item-list-buffers", useUnmergedTree = true)
            .performClick()
        composeRule.waitUntil(5_000) { drawerStateRef?.isOpen == true }

        // FR-M2: list-buffers открывает панель, секция буферов видна сразу.
        composeRule.onNodeWithTag("drawer-buffers").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer-buffer:a.org").assertIsDisplayed()
    }

    @Test
    fun mxSwitchToBuffer_sheetSwitchesToTheOtherBuffer() {
        setHarness()
        openFileFromDrawer("a.org")
        waitOutline("a.org")
        openFileFromDrawer("b.org")
        waitOutline("b.org")

        openMxCommand("outline-mx-fab", "switch-to-buffer")
        composeRule.onNodeWithTag("mx-item-switch-to-buffer", useUnmergedTree = true)
            .performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("mx-buffer-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        // MRU-порядок: текущий b.org первый, a.org второй. Маркер «.»
        // проверяется в MxBufferSheetTest: здесь закрытая панель тоже держит
        // свои маркеры в дереве (двусмысленный onNodeWithText).
        composeRule.onNodeWithTag("mx-buffer-item:b.org").assertIsDisplayed()
        composeRule.onNodeWithTag("mx-buffer-item:a.org").assertIsDisplayed()

        // Тап по a.org → переключение (FR-B3) + sheet закрыт.
        composeRule.onNodeWithTag("mx-buffer-item:a.org").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("mx-buffer-sheet").fetchSemanticsNodes().isEmpty()
        }
        waitOutline("a.org")
        assertEquals("a.org", registry.state.value.entries.first().path)
    }

    @Test
    fun mxKillBuffer_dirtyEditor_showsTheDialog_discardSwitchesToNextMru() {
        setHarness()
        openFileFromDrawer("a.org")
        waitOutline("a.org")
        openFileFromDrawer("b.org")
        waitOutline("b.org")
        openEditorFromOutline()
        makeEditorDirty("b.org")

        // M-x kill-buffer в редакторе → диалог «Буфер изменён» (FR-B4/T-238).
        openMxCommand("editor-mx-fab", "kill-buffer")
        composeRule.onNodeWithTag("mx-item-kill-buffer", useUnmergedTree = true)
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.kill_dirty_title))
            .assertIsDisplayed()

        composeRule.onNodeWithTag("kill-discard").performClick()
        composeRule.waitUntil(5_000) {
            registry.state.value.entries.none { it.path == "b.org" }
        }

        // Буфер убит и освобождён, переключение на следующий MRU (a.org),
        // save-pipeline не вызывался — файл цел (правило 8, docs/15).
        waitOutline("a.org")
        assertNull(registry.editor("b.org"))
        assertEquals(0, saveRepository.calls)
    }
}