package com.example.andromacs.feature.occur

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.input.key.Key
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.R
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.core.parser.OccurMatch
import com.example.andromacs.core.parser.OccurScan
import com.example.andromacs.core.parser.OccurScanResult
import com.example.andromacs.core.parser.OrgParseConfig
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.core.parser.RustOrgParserEngine
import com.example.andromacs.core.parser.SearchHighlightSpan
import com.example.andromacs.feature.buffer.BufferListModel
import com.example.andromacs.feature.buffer.BufferNavigation
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.buffer.BufferView
import com.example.andromacs.feature.buffer.OccurSnapshot
import com.example.andromacs.feature.editor.EditorDocumentRepository
import com.example.andromacs.feature.editor.EditorLoadResult
import com.example.andromacs.feature.editor.EditorRoute
import com.example.andromacs.feature.editor.EditorSaveRepository
import com.example.andromacs.feature.editor.EditorState
import com.example.andromacs.feature.files.FileDrawerContent
import com.example.andromacs.feature.files.FolderSetupState
import com.example.andromacs.feature.mx.MxBufferSheet
import com.example.andromacs.feature.outline.NarrowingSession
import com.example.andromacs.feature.outline.OutlineDocumentRepository
import com.example.andromacs.feature.outline.OutlineLoadResult
import com.example.andromacs.feature.outline.OutlineRoute
import com.example.andromacs.ui.edit.KillRing
import com.example.andromacs.ui.keys.assertHostNotFocused
import com.example.andromacs.ui.keys.performCyrillicChord
import com.example.andromacs.ui.keys.performImeText
import com.example.andromacs.ui.keys.performKeyInput
import com.example.andromacs.ui.keys.verticalScrollValue
import com.example.andromacs.ui.navigation.BackSignals
import com.example.andromacs.ui.navigation.DrawerHost
import com.example.andromacs.ui.navigation.HomeScreen
import com.example.andromacs.ui.navigation.NavState
import com.example.andromacs.ui.navigation.NavigationBackHandler
import com.example.andromacs.ui.navigation.Screen
import com.example.andromacs.ui.navigation.ScreenBackGuard
import com.example.andromacs.ui.theme.AndromacsTheme
import kotlin.math.abs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented occur flows (S-041 TC-9, T-239): the regex dialog through the
 * public controller hook (the M-x entry is T-240), the `*Occur*` list with
 * 1-based numbers and highlighted spans, tap-to-jump and Back, empty/error/
 * unavailable states, the stale banner, and the drawer life of `*Occur*`.
 *
 * The harness wires the REAL components exactly like AppRoot (registration
 * on top change, [BufferNavigation] rules, the single [NavigationBackHandler],
 * the occur controllers of the routes); only the folder mirror is fake — no
 * user files are touched. One harness convenience: the drawer is reachable
 * on the Occur screen too, so the FR-O5 kill-while-on-top path can be driven
 * through the real drawer row (AppRoot itself shows the drawer on the file
 * screens; the kill wiring under test is identical).
 */
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class OccurScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    // --- fakes ---------------------------------------------------------------

    private class FakeOutlineRepository(
        var text: String,
        var revision: Long? = 5L,
    ) : OutlineDocumentRepository {
        override suspend fun load(relativePath: String): OutlineLoadResult =
            OutlineLoadResult.Loaded(
                document = RustOrgParserEngine.parseText(text, relativePath, OrgParseConfig.DEFAULT),
                rawText = text,
            )

        override suspend fun revision(relativePath: String): Long? = revision
    }

    private class FakeEditorRepository(var text: String) : EditorDocumentRepository {
        override suspend fun load(relativePath: String): EditorLoadResult =
            EditorLoadResult.Loaded(EditorBuffer.fromText(text))

        override suspend fun revision(relativePath: String): Long? = 5L
    }

    private class FakeSaveRepository : EditorSaveRepository {
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome =
            SaveOutcome.Saved(
                SaveSuccess(relativePath, FileFingerprint.of(bytes), revision = 6L, usedFallback = false),
            )
    }

    // * Top(0) / top body(1) / ** Child(2) / child body(3)
    // `var`: перф-проба T-369 подменяет корпус (сам тест — ниже по классу);
    // у остальных тестов — исходный небольшой текст (новый экземпляр класса
    // на каждый тест).
    private var outlineRepository = FakeOutlineRepository("* Top\ntop body\n** Child\nchild body\n")
    private val editorRepository = FakeEditorRepository("* Task\nbody alpha\n")
    private val session = NarrowingSession()
    private val registry = BufferRegistry(session)
    private val outlineOccur = OccurController()
    private val editorOccur = OccurController()

    /**
     * S-065 FR-5 (T-368): fake of the FILE-path apply source — the «mirror»
     * is the text of the fake outline repository; a write also moves the
     * revision (the real save pipeline does), so the outline reloads.
     */
    private inner class FakeFileStore : OccurEditFileStore {
        var writes = 0
        var lastBytes: ByteArray? = null

        override suspend fun read(path: String): OccurFileSource? =
            OccurFileSource(outlineRepository.text.toByteArray(), fresh = true)

        override suspend fun write(path: String, bytes: ByteArray): SaveOutcome {
            writes++
            lastBytes = bytes
            outlineRepository.text = bytes.decodeToString()
            outlineRepository.revision = 6L
            return SaveOutcome.Saved(
                SaveSuccess(path, FileFingerprint.of(bytes), revision = 6L, usedFallback = false),
            )
        }
    }

    private val fileStore = FakeFileStore()
    // S-061 (T-353): внедряемый kill-ring (урок T-315 ч.2 — не системный буфер).
    private val killRing = KillRing()
    private var drawerStateRef: DrawerState? = null
    private var navStateRef: NavState? = null

    // --- harness (the AppRoot occur wiring) ----------------------------------

    // S-049 FR-4: test hooks for the global commands of *Occur*.
    private var captureClicks = 0
    private var agendaClicks = 0
    private var clocktablePath: String? = null
    private var projectRegex: Boolean? = null

    @Composable
    private fun Harness(initial: NavState, occurFileStore: OccurEditFileStore?) {
        var navState by remember { mutableStateOf(initial) }
        navStateRef = navState
        val drawerState = rememberDrawerState(DrawerValue.Closed)
        drawerStateRef = drawerState
        val scope = rememberCoroutineScope()
        val bufferState by registry.state.collectAsState()
        val outlineGuard = remember { ScreenBackGuard() }
        val editorGuard = remember { ScreenBackGuard() }
        // S-041 FR-O9 (ред. M54 dogfood, T-242): hoisted panels/sheet как в AppRoot.
        var quickPanelOpen by remember { mutableStateOf(false) }
        var bufferSheetOpen by remember { mutableStateOf(false) }
        // S-043 FR-5 (T-254): панель поиска hoisted как в AppRoot.
        var findPanelOpen by remember { mutableStateOf(false) }

        LaunchedEffect(navState.top) {
            when (val top = navState.top) {
                is Screen.Outline -> registry.touch(top.path, BufferView.OUTLINE)
                is Screen.Editor -> registry.touch(top.path, BufferView.EDITOR)
                else -> Unit
            }
            // Смена верхнего экрана закрывает панель поиска (паттерн AppRoot).
            findPanelOpen = false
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
        val openQuickPanel: () -> Unit = {
            if (drawerState.targetValue == DrawerValue.Open) closeDrawer()
            quickPanelOpen = true
        }
        val closeQuickPanel: () -> Unit = { quickPanelOpen = false }
        val openFindPanel: () -> Unit = { findPanelOpen = true }
        val closeFindPanel: () -> Unit = { findPanelOpen = false }

        NavigationBackHandler(
            navState = navState,
            signals = BackSignals(
                drawerOpen = drawerState.targetValue == DrawerValue.Open,
                outlineQuickPanelOpen = quickPanelOpen &&
                    (top is Screen.Occur || top is Screen.Outline),
                findPanelOpen = findPanelOpen &&
                    (top is Screen.Occur || top is Screen.Outline || top is Screen.Editor),
                editorSaveConflict = editorGuard.active,
                outlineNarrowingActive = outlineGuard.active,
            ),
            onCloseDrawer = closeDrawer,
            onCloseQuickPanel = closeQuickPanel,
            onCloseFindPanel = closeFindPanel,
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
                    state = FolderSetupState.Loaded(folderUri = "content://test", files = emptyList()),
                    currentPath = if (top is Screen.Occur) BufferListModel.OCCUR_PATH else currentFilePath,
                    buffers = bufferState.entries,
                    dirtyPaths = bufferState.dirtyPaths,
                    onBufferClick = { path ->
                        val current = navState.top
                        val isCurrent = (current is Screen.Outline && current.path == path) ||
                            (current is Screen.Editor && current.path == path) ||
                            (current is Screen.Occur && path == BufferListModel.OCCUR_PATH)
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
                    onBufferKill = killBuffer,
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
                    repository = outlineRepository,
                    narrowingSession = session,
                    bufferRegistry = registry,
                    backGuard = outlineGuard,
                    onBack = { navState = navState.pop() },
                    onEdit = { navState = navState.push(Screen.Editor(screen.path)) },
                    onOpenDrawer = openDrawer,
                    initialStartLine = screen.initialStartLine,
                    initialFocus = screen.initialFocus,
                    findPanelOpen = findPanelOpen,
                    onOpenFindPanel = openFindPanel,
                    onCloseFindPanel = closeFindPanel,
                    occurController = outlineOccur,
                    onOpenOccur = { navState = navState.push(Screen.Occur) },
                )
                is Screen.Editor -> EditorRoute(
                    relativePath = screen.path,
                    repository = editorRepository,
                    saveRepository = FakeSaveRepository(),
                    narrowingSession = session,
                    bufferRegistry = registry,
                    backGuard = editorGuard,
                    onBack = { navState = navState.pop() },
                    onOpenDrawer = openDrawer,
                    initialStartLine = screen.initialStartLine,
                    findPanelOpen = findPanelOpen,
                    onOpenFindPanel = openFindPanel,
                    onCloseFindPanel = closeFindPanel,
                    occurController = editorOccur,
                    onOpenOccur = { navState = navState.push(Screen.Occur) },
                )
                Screen.Occur -> OccurRoute(
                    registry = registry,
                    repository = outlineRepository,
                    onBack = { navState = navState.pop() },
                    onJump = { target -> navState = navState.push(target) },
                    onOpenDrawer = openDrawer,
                    quickPanelOpen = quickPanelOpen,
                    onOpenQuickPanel = openQuickPanel,
                    onCloseQuickPanel = closeQuickPanel,
                    findPanelOpen = findPanelOpen,
                    onOpenFindPanel = openFindPanel,
                    onCloseFindPanel = closeFindPanel,
                    onSwitchToBuffer = { bufferSheetOpen = true },
                    onKillBuffer = { killBuffer(BufferListModel.OCCUR_PATH) },
                    // S-049 FR-4: same callbacks AppRoot wires.
                    onOpenCapture = { captureClicks += 1 },
                    onClocktable = { path -> clocktablePath = path },
                    onOpenAgenda = { agendaClicks += 1 },
                    onProjectReplace = { regex -> projectRegex = regex },
                    killRing = killRing,
                    // S-065 FR-5 (T-368): same file-path store AppRoot wires.
                    fileStore = occurFileStore,
                )
                else -> Text("unsupported screen")
            }
        }

        // Sheet switch-to-buffer (S-041 FR-M2/FR-O9) — как в AppRoot.
        if (bufferSheetOpen) {
            MxBufferSheet(
                buffers = bufferState.entries,
                dirtyPaths = bufferState.dirtyPaths,
                currentPath = if (top is Screen.Occur) BufferListModel.OCCUR_PATH else currentFilePath,
                onDismiss = { bufferSheetOpen = false },
                onBufferClick = { path ->
                    bufferSheetOpen = false
                    val entry = registry.state.value.entries.firstOrNull { it.path == path }
                    if (entry != null) {
                        navState = BufferNavigation.switchTo(navState, entry)
                    }
                },
            )
        }
    }

    // --- helpers -------------------------------------------------------------

    private fun setHarness(
        initial: NavState = NavState.of(Screen.Agenda).push(Screen.Outline("home.org")),
        occurFileStore: OccurEditFileStore? = fileStore,
    ) {
        captureClicks = 0
        agendaClicks = 0
        clocktablePath = null
        projectRegex = null
        composeRule.setContent { AndromacsTheme { Harness(initial, occurFileStore) } }
        composeRule.waitForIdle()
    }

    private fun waitOutline() {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("outline-row-0").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun openDrawer() {
        val tag = when {
            composeRule.onAllNodesWithTag("drawer-open").fetchSemanticsNodes().isNotEmpty() -> "drawer-open"
            composeRule.onAllNodesWithTag("agenda-drawer").fetchSemanticsNodes().isNotEmpty() -> "agenda-drawer"
            else -> null
        }
        if (tag != null) {
            composeRule.onNodeWithTag(tag).performClick()
        } else {
            // Fallback edge swipe (the Occur screen now has its own hamburger,
            // FR-O9 ред. M54 dogfood — the drawer-open branch above is used).
            composeRule.onRoot().performTouchInput {
                swipeRight(startX = 1f, endX = width * 0.6f)
            }
        }
        composeRule.waitUntil(5_000) { drawerStateRef?.isOpen == true }
    }

    /** Runs occur through the public controller hook (the future M-x path). */
    private fun runOccur(controller: OccurController, query: String) {
        composeRule.runOnUiThread { controller.open() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-input").performTextClearance()
        composeRule.onNodeWithTag("occur-input").performTextInput(query)
        composeRule.onNodeWithTag("occur-run").performClick()
        composeRule.waitForIdle()
    }

    private fun waitOccurList() {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("occur-count").fetchSemanticsNodes().isNotEmpty()
        }
    }

    // --- flows ---------------------------------------------------------------

    /**
     * S-058 (T-311): тесты клавиатурного слоя фокусируют скрытое IME-поле —
     * в тестовом хосте IME-инсеты не приходят, и системная клавиатура
     * остаётся поверх низа экрана СЛЕДУЮЩЕГО класса (testing-flaky п.22/23).
     */
    @After
    fun closeSoftKeyboard() {
        runCatching { Espresso.closeSoftKeyboard() }
        runCatching { composeRule.waitForIdle() }
    }

    @Test
    fun outlineScan_showsListWithOneBasedNumbersAndHighlightedSpans() {
        setHarness()
        waitOutline()

        runOccur(outlineOccur, "body")
        waitOccurList()

        composeRule.onNodeWithTag("occur-count").assertTextEquals(
            context.getString(R.string.occur_count, 2, "home.org"),
        )
        composeRule.onNodeWithTag("occur-match-1").assertTextContains("top body", substring = true)
        composeRule.onNodeWithTag("occur-match-3").assertTextContains("child body", substring = true)
        // 1-based monospace numbers (Emacs), the S-041 §7 row layout.
        composeRule.onNodeWithTag("occur-match-1", useUnmergedTree = true)
            .onChildren()[0].assertTextEquals("2")
        composeRule.onNodeWithTag("occur-match-3", useUnmergedTree = true)
            .onChildren()[0].assertTextEquals("4")
        // The match spans are painted (S-037 FR-S3 pattern; the colour itself
        // is checked by the visual sanity screenshots).
        val textNode = composeRule.onNodeWithTag("occur-match-1", useUnmergedTree = true)
            .onChildren()[1].fetchSemanticsNode()
        val annotated = textNode.config[SemanticsProperties.Text].single()
        assertTrue("match spans must be highlighted", annotated.spanStyles.isNotEmpty())
        // S-061 (T-353): point=0 рисует каретку-спан поверх match-спана.
        assertEquals(2, annotated.spanStyles.size)
        // «top body»: the occurrence of «body» spans indices 4..8.
        assertEquals(4, annotated.spanStyles[0].start)
        assertEquals(8, annotated.spanStyles[0].end)
        // Каретка point — первый символ строки (0..1).
        assertEquals(0, annotated.spanStyles[1].start)
        assertEquals(1, annotated.spanStyles[1].end)
    }

    @Test
    fun doubleTapMatch_jumpsScrollOnly_backReturnsToTheListInOneStep() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()

        // S-061 (T-353): одиночный тап ставит point, открытие — двойной.
        composeRule.onNodeWithTag("occur-match-3").performTouchInput { doubleClick() }
        // FR-O4 ред. M54 dogfood (T-242): the jump SCROLLS to the owner «Child»
        // (line 2) WITHOUT narrowing — the row is visible, the tree is intact.
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("outline-row-2").fetchSemanticsNodes().isNotEmpty()
        }
        // No narrowing was applied (scroll-only, initialFocus=false): a focus
        // jump would have set the narrowing session focus to «Child».
        assertNull(session.current("home.org").focus)

        // ONE system Back returns straight to *Occur* (no narrowing to cancel).
        Espresso.pressBack()
        composeRule.waitForIdle()
        waitOccurList()
        composeRule.onNodeWithTag("occur-match-3").assertIsDisplayed()
    }

    @Test
    fun fullRoundTrip_originalOutlineKeepsItsCachedState() {
        // Task risk note: occur → прыжок → Назад → *Occur* → Назад →
        // исходный outline. The per-buffer cache (T-238) survives the jump
        // VM with its different key; the original screen comes back.
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()

        // S-061 (T-353): одиночный тап ставит point, открытие — двойной.
        composeRule.onNodeWithTag("occur-match-3").performTouchInput { doubleClick() }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("outline-row-2").fetchSemanticsNodes().isNotEmpty()
        }
        // FR-O4 ред.: scroll-only jump, no narrowing. Back 1: to *Occur*;
        // Back 2: to the original outline (one step each, no focus to cancel).
        assertNull(session.current("home.org").focus)
        Espresso.pressBack()
        composeRule.waitForIdle()
        waitOccurList()
        Espresso.pressBack()
        composeRule.waitForIdle()

        waitOutline()
        assertTrue(navStateRef?.top is Screen.Outline)
        assertEquals(null, (navStateRef?.top as Screen.Outline).initialStartLine)
        // The folding/scroll cache of the buffer is intact (FR-B5).
        assertTrue(registry.outlineState("home.org") != null)
    }

    @Test
    fun closeIcon_popsToTheSourceScreen() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()

        composeRule.onNodeWithTag("occur-close").performClick()
        composeRule.waitForIdle()

        waitOutline()
        assertNull(navStateRef?.stack?.lastOrNull { it is Screen.Occur })
    }

    @Test
    fun editorScan_jumpLandsTheCursorOnTheMatchLine_backReturns() {
        setHarness(NavState.of(Screen.Agenda).push(Screen.Editor("home.org")))
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
        // Unsaved edits through the VM seam: occur searches the BUFFER.
        composeRule.waitUntil(5_000) { registry.editor("home.org") != null }
        composeRule.runOnUiThread {
            registry.editor("home.org")?.onTextChanged("* Task EDIT\nbody alpha\n")
        }
        composeRule.waitForIdle()

        runOccur(editorOccur, "body")
        waitOccurList()
        composeRule.onNodeWithTag("occur-match-1").assertTextContains("body alpha", substring = true)

        // S-061 (T-353): открытие — двойной тап (одиночный ставит point).
        composeRule.onNodeWithTag("occur-match-1").performTouchInput { doubleClick() }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
        // FR-O4: cursor at the start of line 1 («* Task EDIT\n» = 12 chars).
        composeRule.waitUntil(5_000) {
            registry.editor("home.org")?.selectionRequest?.value?.start == 12
        }

        Espresso.pressBack()
        composeRule.waitForIdle()
        waitOccurList()
    }

    @Test
    fun editorScan_narrowedBuffer_excludesOutsideMatches_jumpKeepsNarrowing() {
        editorRepository.text = "* A\noutside needle\n* B\ninside needle\n"
        session.setFocus(
            "home.org",
            OutlineFocus(title = "B", level = 1, startLine = 2),
            2..3,
        )
        setHarness(NavState.of(Screen.Agenda).push(Screen.Editor("home.org")))
        composeRule.waitUntil(5_000) { registry.editor("home.org") != null }
        composeRule.waitUntil(5_000) {
            registry.editor("home.org")?.narrowingState?.value?.isNarrowed == true
        }

        runOccur(editorOccur, "needle")
        waitOccurList()

        // Absolute line numbers are retained, but line 1 outside the focus
        // is not scanned (T-376 AC-3; S-041 FR-O2 — editor parity with outline).
        assertEquals(listOf(3), registry.occur.value?.matches?.map { it.line })
        assertEquals(2, registry.occur.value?.scanStart)
        assertEquals(4, registry.occur.value?.scanEndExclusive)
        composeRule.onNodeWithTag("occur-match-3")
            .assertTextContains("inside needle", substring = true)

        composeRule.onNodeWithTag("occur-match-3").performTouchInput { doubleClick() }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitUntil(5_000) {
            registry.editor("home.org")?.selectionRequest?.value?.start ==
                "* A\noutside needle\n* B\n".length
        }
        assertTrue(registry.editor("home.org")?.narrowingState?.value?.isNarrowed == true)
        assertEquals("B", session.current("home.org").focus?.title)
    }

    @Test
    fun editorScan_partialNarrowing_excludesHiddenTailAfterEgv() {
        editorRepository.text = "* A\n* B\nbody\n* C HIDDEN_NEEDLE\n"
        session.setFocus(
            "home.org",
            OutlineFocus(title = "B", level = 1, startLine = 1),
            1..2,
        )
        setHarness(NavState.of(Screen.Agenda).push(Screen.Editor("home.org")))
        composeRule.waitUntil(5_000) {
            registry.editor("home.org")?.narrowingState?.value?.window?.endExclusive == 3
        }

        // point-max=13; вставка без LF сливает следующую строку, но EGV=17
        // оставляет доступным только префикс «rowA» последней строки окна.
        composeRule.runOnUiThread {
            registry.editor("home.org")!!.yank(13, interprogramPaste = "rowA")
        }
        composeRule.waitUntil(5_000) {
            registry.editor("home.org")?.narrowingState?.value?.endOffset == 17
        }

        runOccur(editorOccur, "HIDDEN_NEEDLE")
        composeRule.waitUntil(5_000) { registry.occur.value?.query == "HIDDEN_NEEDLE" }

        assertEquals(emptyList<Int>(), registry.occur.value?.matches?.map { it.line })
    }

    @Test
    fun invalidRegex_inlineError_previousResultsStayIntact() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        composeRule.onNodeWithTag("occur-close").performClick()
        composeRule.waitForIdle()
        waitOutline()

        runOccur(outlineOccur, "[unclosed")

        composeRule.onNodeWithTag("occur-input-error").assertIsDisplayed()
        // The scan never ran: the previous snapshot is intact, no navigation.
        assertEquals("body", registry.occur.value?.query)
        waitOutline()
    }

    @Test
    fun emptyQuery_runIsDisabled() {
        setHarness()
        waitOutline()
        composeRule.runOnUiThread { outlineOccur.open() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("occur-input").performTextClearance()
        composeRule.onNodeWithTag("occur-run").assertIsNotEnabled()
    }

    @Test
    fun queryIsCappedAt256Characters() {
        setHarness()
        waitOutline()
        composeRule.runOnUiThread { outlineOccur.open() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("occur-input").performTextClearance()
        composeRule.onNodeWithTag("occur-input").performTextInput("a".repeat(300))
        composeRule.waitForIdle()

        val field = composeRule.onNodeWithTag("occur-input").fetchSemanticsNode()
        val text = field.config[SemanticsProperties.EditableText].text
        assertEquals(OccurController.MAX_QUERY_LENGTH, text.length)
    }

    @Test
    fun dialogPrefillsTheLastSessionQuery() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        composeRule.onNodeWithTag("occur-close").performClick()
        composeRule.waitForIdle()
        waitOutline()

        composeRule.runOnUiThread { outlineOccur.open() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("occur-input").assertTextContains("body", substring = true)
    }

    @Test
    fun noMatches_showsEmptyState() {
        setHarness()
        waitOutline()

        runOccur(outlineOccur, "zzz-no-such-text")

        composeRule.onNodeWithTag("occur-empty").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.occur_empty)).assertIsDisplayed()
    }

    @Test
    fun killOccurFromDrawer_removesTheRowAndTheSnapshot() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        composeRule.onNodeWithTag("occur-close").performClick()
        composeRule.waitForIdle()
        waitOutline()

        openDrawer()
        composeRule.onNodeWithTag("drawer-buffer-occur").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer-buffer-kill:${BufferListModel.OCCUR_PATH}", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("drawer-buffer-occur").assertDoesNotExist()
        assertNull(registry.occur.value)
    }

    @Test
    fun killOccurWhileItsScreenIsOnTop_popsToThePreviousScreen() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()

        // FR-O5: kill through the real drawer row while Occur is on top.
        openDrawer()
        composeRule.onNodeWithTag("drawer-buffer-kill:${BufferListModel.OCCUR_PATH}", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()

        assertNull(registry.occur.value)
        waitOutline()
        assertTrue(navStateRef?.stack?.none { it is Screen.Occur } == true)
    }

    @Test
    fun tapOccurRowInDrawer_opensTheScreen_replacingTheFileTop() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        composeRule.onNodeWithTag("occur-close").performClick()
        composeRule.waitForIdle()
        waitOutline()
        val depth = navStateRef?.size

        openDrawer()
        composeRule.onNodeWithTag("drawer-buffer-occur").performClick()
        composeRule.waitUntil(5_000) { drawerStateRef?.isOpen == false }
        waitOccurList()

        // FR-B3: replace on a file screen — the stack does not grow.
        assertEquals(depth, navStateRef?.size)
        assertTrue(navStateRef?.top is Screen.Occur)
    }

    @Test
    fun staleBanner_showsAfterTheMirrorRevisionMoved() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        composeRule.onNodeWithTag("occur-stale").assertDoesNotExist()
        composeRule.onNodeWithTag("occur-close").performClick()
        composeRule.waitForIdle()
        waitOutline()

        // An external change moves the mirror revision (FR-O6).
        outlineRepository.revision = 6L
        openDrawer()
        composeRule.onNodeWithTag("drawer-buffer-occur").performClick()
        composeRule.waitUntil(5_000) { drawerStateRef?.isOpen == false }

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("occur-stale").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("occur-stale").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.occur_stale)).assertIsDisplayed()
    }

    // ------------------------------------------------------------------
    // Паритет *Occur* с обычным буфером (S-041 FR-O9 ред. M54 dogfood, T-242)
    // ------------------------------------------------------------------

    private fun openOccurPalette() {
        composeRule.onNodeWithTag("occur-mx-fab").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("mx-sheet").fetchSemanticsNodes().isNotEmpty()
        }
    }

    // ------------------------------------------------------------------
    // S-058 FR-4 (T-310): Alt+x открывает ту же палитру, что FAB
    // ------------------------------------------------------------------

    @Test
    fun occurAltX_opensThePalette() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()

        // S-060 (T-329): хост берёт фокус на входе; Alt+x — хук инъекции.
        performKeyInput(KeyCode.X, alt = true)
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("mx-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mx-sheet").assertIsDisplayed()
        // Состав палитры тот же (буферное ядро, без occur/org).
        composeRule.onNodeWithTag("mx-item-isearch-forward", useUnmergedTree = true)
            .assertIsDisplayed()

        // Модальный sheet владеет вводом (S-058 FR-7/S-060): фокус ушла с
        // хоста при открытии (эффект clearFocus) — аппаратные клавиши до
        // слоя не доходят, sheet остаётся.
        composeRule.waitForIdle()
        composeRule.assertHostNotFocused("occur-key-host")
        composeRule.onNodeWithTag("mx-sheet").assertIsDisplayed()
    }

    // ------------------------------------------------------------------
    // S-058 FR-3 (T-311): C-v/M-v — страницы *Occur*
    // ------------------------------------------------------------------

    @Test
    fun occurCtrlV_scrollsAPage_altVBack_andClampsAtBothEnds() {
        // 60 «alpha row» строк: список не влезает в экран несколько раз.
        outlineRepository.text = buildString {
            for (i in 0 until 60) append("* A$i\nalpha row\n")
        }
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "row")
        waitOccurList()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("occur-match-1").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue("последняя строка за экраном (lazy)", !hasOccurRow(119))

        val top = composeRule.verticalScrollValue("occur-list")
        assertEquals("список в начале", 0f, top, 0.001f)

        performKeyInput(KeyCode.V, ctrl = true)
        composeRule.waitForIdle()
        val afterFirst = composeRule.verticalScrollValue("occur-list")
        assertTrue("C-v листает вниз: $top → $afterFirst", afterFirst > 0.5f)
        // Перекрытие 2 строки: окно уехало меньше чем на две страницы, первая
        // строка — за экраном.
        performKeyInput(KeyCode.V, ctrl = true)
        composeRule.waitForIdle()
        val afterSecond = composeRule.verticalScrollValue("occur-list")
        // Вторая страница тоже листает (экранная клавиатура не поднимается —
        // инъекция, шаги стабильны).
        assertTrue("вторая страница тоже листает", afterSecond > afterFirst)
        assertTrue("первая строка уехала", !hasOccurRow(1))

        // Две страницы назад — начало списка; выше начала окно не едет
        // (клампинг).
        performKeyInput(KeyCode.V, alt = true)
        composeRule.waitForIdle()
        performKeyInput(KeyCode.V, alt = true)
        composeRule.waitForIdle()
        assertTrue(
            "M-v возвращает к началу (клампинг сверху)",
            composeRule.verticalScrollValue("occur-list") < 0.01f,
        )
        composeRule.waitUntil(5_000) { hasOccurRow(1) }

        // Конец списка: дальше последней строки окно не едет (без «прыжка»).
        repeat(15) {
            performKeyInput(KeyCode.V, ctrl = true)
            composeRule.waitForIdle()
        }
        composeRule.waitUntil(5_000) { hasOccurRow(119) }
        val end = composeRule.verticalScrollValue("occur-list")
        performKeyInput(KeyCode.V, ctrl = true)
        composeRule.waitForIdle()
        val beyond = composeRule.verticalScrollValue("occur-list")
        assertTrue("за последней строкей список не едет: $end → $beyond", abs(end - beyond) < 0.01f)

        performKeyInput(KeyCode.V, alt = true)
        composeRule.waitForIdle()
        assertTrue("M-v с конца листает вверх", composeRule.verticalScrollValue("occur-list") < end)
    }

    private fun hasOccurRow(line: Int): Boolean =
        composeRule.onAllNodesWithTag("occur-match-$line").fetchSemanticsNodes().isNotEmpty()

    @Test
    fun occurFab_opensPaletteWithTheBufferCore() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()

        openOccurPalette()
        // FR-O9 ред. M54 dogfood-2 (T-243): буферное ядро — isearch-forward +
        // 3 buffer; S-049 добавляет глобальные команды (см. следующий тест).
        // occur и строчные команды по-прежнему скрыты.
        composeRule.onNodeWithTag("mx-item-isearch-forward", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-kill-buffer", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-list-buffers", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-switch-to-buffer", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-occur").assertDoesNotExist()
        composeRule.onNodeWithTag("mx-item-org-todo").assertDoesNotExist()
    }

    @Test
    fun palette_showsAndDispatchesTheS049GlobalCommands() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()

        openOccurPalette()
        // S-049 FR-4: capture / agenda / clocktable / project pair.
        composeRule.onNodeWithTag("mx-item-org-capture", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-org-agenda-list", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-org-clocktable", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-project-replace", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-project-query-replace-regexp", useUnmergedTree = true)
            .assertIsDisplayed()

        composeRule.onNodeWithTag("mx-item-org-capture", useUnmergedTree = true).performClick()
        assertEquals(1, captureClicks)

        openOccurPalette()
        composeRule.onNodeWithTag("mx-item-org-agenda-list", useUnmergedTree = true)
            .performClick()
        assertEquals(1, agendaClicks)

        openOccurPalette()
        composeRule.onNodeWithTag("mx-item-org-clocktable", useUnmergedTree = true)
            .performClick()
        assertEquals("home.org", clocktablePath)

        openOccurPalette()
        composeRule.onNodeWithTag("mx-item-project-query-replace-regexp", useUnmergedTree = true)
            .performClick()
        assertEquals(true, projectRegex)

        openOccurPalette()
        composeRule.onNodeWithTag("mx-item-project-replace", useUnmergedTree = true)
            .performClick()
        assertEquals(false, projectRegex)
    }

    @Test
    fun occurMxKillBuffer_killsTheSlotAndPopsToTheSource() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()

        openOccurPalette()
        composeRule.onNodeWithTag("mx-item-kill-buffer", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()

        // FR-O5/O9: kill *Occur* удаляет снапшот; экран на вершине — pop.
        assertNull(registry.occur.value)
        waitOutline()
        assertTrue(navStateRef?.stack?.none { it is Screen.Occur } == true)
    }

    @Test
    fun occurMxListBuffers_opensTheDrawerWithOccurRowSelected() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()

        openOccurPalette()
        composeRule.onNodeWithTag("mx-item-list-buffers", useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { drawerStateRef?.isOpen == true }

        composeRule.onNodeWithTag("drawer-buffers").assertIsDisplayed()
        // FR-O9: строка *Occur* выделена как текущий буфер (currentPath=OCCUR_PATH).
        composeRule.onNodeWithTag("drawer-buffer-occur").assertIsSelected()
    }

    @Test
    fun occurMxSwitchToBuffer_opensTheBufferSheet() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()

        openOccurPalette()
        composeRule.onNodeWithTag("mx-item-switch-to-buffer", useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("mx-buffer-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mx-buffer-item:${BufferListModel.OCCUR_PATH}").assertIsDisplayed()
    }

    @Test
    fun occurHamburger_opensTheDrawer_occurRowIsCurrent() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()

        // FR-O9: ☰ в шапке Occur (тег drawer-open) открывает левую панель.
        composeRule.onNodeWithTag("drawer-open").performClick()
        composeRule.waitUntil(5_000) { drawerStateRef?.isOpen == true }
        composeRule.onNodeWithTag("drawer-buffer-occur").assertIsSelected()
    }

    @Test
    fun occurRightSwipe_opensQuickMenu_backClosesItFirst() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()

        // FR-O9/FR-G3: свайп справа налево открывает правую панель (QUICK_OCCUR).
        composeRule.onNodeWithTag("occur-list").performTouchInput { swipeLeft() }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("occur-quick-panel").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("occur-quick-panel").assertIsDisplayed()
        // FR-O9 ред. dogfood-2 (T-243): «Найти» + 3 buffer-команды.
        composeRule.onNodeWithTag("outline-quick-item-isearch-forward", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("outline-quick-item-kill-buffer", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("outline-quick-item-list-buffers", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("outline-quick-item-switch-to-buffer", useUnmergedTree = true)
            .assertIsDisplayed()

        // «Назад» закрывает панель первой (CloseQuickPanel), экран остаётся.
        Espresso.pressBack()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-quick-panel").assertDoesNotExist()
        composeRule.onNodeWithTag("occur-count").assertIsDisplayed()
        assertTrue(navStateRef?.top is Screen.Occur)
    }

    @Test
    fun occurLeftSwipe_withOpenQuickMenu_closesIt() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()

        composeRule.onNodeWithTag("occur-list").performTouchInput { swipeLeft() }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("occur-quick-panel").fetchSemanticsNodes().isNotEmpty()
        }
        // Свайп слева направо при открытой панели закрывает её (не drawer).
        composeRule.onNodeWithTag("occur-quick-panel-scrim").performTouchInput { swipeRight() }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("occur-quick-panel").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("occur-count").assertIsDisplayed()
        assertTrue(drawerStateRef?.isOpen == false)
    }

    @Test
    fun processDeath_emptySnapshot_showsUnavailableWithoutCrash() {
        // AC-D1: the stack restores with Screen.Occur on top, but the slot
        // is empty (the registry never persists it) — explained state.
        setHarness(
            NavState.of(Screen.Agenda)
                .push(Screen.Outline("home.org"))
                .push(Screen.Occur),
        )

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("occur-unavailable").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("occur-unavailable").assertIsDisplayed()
        assertNull(registry.occur.value)
    }

    // ------------------------------------------------------------------
    // Поиск внутри *Occur* (S-041 FR-O10 ред. M54 dogfood-2, T-243)
    // ------------------------------------------------------------------

    /** Opens the find panel through the REAL right quick menu (FR-O10). */
    private fun openFindViaRightPanel() {
        composeRule.onNodeWithTag("occur-list").performTouchInput { swipeLeft() }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("occur-quick-panel").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("outline-quick-item-isearch-forward", useUnmergedTree = true)
            .performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("occur-find-bar").fetchSemanticsNodes().isNotEmpty()
        }
        // The right panel slides out (~250 ms) — let the animation finish
        // before asserting its absence.
        composeRule.waitForIdle()
    }

    /** Click-then-type (the headless-AVD input pattern, testing-flaky п.1). */
    private fun typeFindQuery(query: String) {
        composeRule.onNodeWithTag("occur-find-input").performClick()
        composeRule.onNodeWithTag("occur-find-input").performTextInput(query)
        composeRule.waitForIdle()
    }

    /** The span styles of the row TEXT child (number is child 0). */
    private fun rowSpanStyles(tag: String): List<SpanStyle> {
        val textNode = composeRule.onNodeWithTag(tag, useUnmergedTree = true)
            .onChildren()[1].fetchSemanticsNode()
        return textNode.config[SemanticsProperties.Text].single().spanStyles.map { it.item }
    }

    @Test
    fun occurRightPanel_findOpensPanelBelowList_fabNotCovered() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()

        openFindViaRightPanel()
        // The quick menu closed; the panel is the bottom-most content element.
        composeRule.onNodeWithTag("occur-quick-panel").assertDoesNotExist()
        composeRule.onNodeWithTag("occur-find-bar").assertIsDisplayed()
        composeRule.onNodeWithTag("occur-find-count").assertTextEquals("0/0")
        composeRule.onNodeWithTag("occur-find-prev").assertIsNotEnabled()
        composeRule.onNodeWithTag("occur-find-next").assertIsNotEnabled()
        // FR-O10/S-038 FR-F1: the panel sits BELOW the list area and the FAB
        // overlay of that area is never covered by the panel.
        val listBounds = composeRule.onNodeWithTag("occur-list").fetchSemanticsNode().boundsInWindow
        val barBounds = composeRule.onNodeWithTag("occur-find-bar").fetchSemanticsNode().boundsInWindow
        val fabBounds = composeRule.onNodeWithTag("occur-mx-fab").fetchSemanticsNode().boundsInWindow
        assertTrue("panel below the list: bar=$barBounds list=$listBounds", barBounds.top >= listBounds.bottom - 1f)
        assertTrue("FAB above the panel: fab=$fabBounds bar=$barBounds", fabBounds.bottom <= barBounds.top + 1f)
        // The snapshot is untouched.
        composeRule.onNodeWithTag("occur-count").assertIsDisplayed()
    }

    @Test
    fun occurPalette_findCommandOpensThePanel() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()

        openOccurPalette()
        composeRule.onNodeWithTag("mx-item-isearch-forward", useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("occur-find-bar").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-sheet").assertDoesNotExist()
        composeRule.onNodeWithTag("occur-find-bar").assertIsDisplayed()
        composeRule.onNodeWithTag("occur-find-count").assertTextEquals("0/0")
    }

    @Test
    fun findQuery_counterDoubleHighlightAndCyclicNavigation() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        openFindViaRightPanel()

        // «body» occurs once in each of the two match texts → «1/2».
        typeFindQuery("body")
        composeRule.onNodeWithTag("occur-find-count").assertTextEquals("1/2")
        // The find layer paints OVER the occur span: occur + find + current
        // (three styles), and the find/current colours differ from the occur
        // colour (the visual distinctness itself is checked by screenshots).
        val current = rowSpanStyles("occur-match-1")
        // S-061 (T-353): + каретка point на строке 0 (point=0).
        assertEquals(4, current.size)
        assertTrue(current[1].background != current[0].background)
        assertTrue(current[2].background != current[0].background)
        assertTrue(current[2].background != current[1].background)
        // The other row has occur + find, but NOT the current layer.
        assertEquals(2, rowSpanStyles("occur-match-3").size)

        // › moves the current match (and its colour) to the next row.
        composeRule.onNodeWithTag("occur-find-next").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-find-count").assertTextEquals("2/2")
        assertEquals(3, rowSpanStyles("occur-match-3").size)
        // occur + find + каретка point (point=0 на строке 0).
        assertEquals(3, rowSpanStyles("occur-match-1").size)
        // › wraps cyclically to the first; ‹ wraps back to the last.
        composeRule.onNodeWithTag("occur-find-next").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-find-count").assertTextEquals("1/2")
        composeRule.onNodeWithTag("occur-find-prev").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-find-count").assertTextEquals("2/2")
    }

    @Test
    fun findEmptyOrUnmatchedQuery_zeroZeroAndDisabledNavigation() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        openFindViaRightPanel()

        composeRule.onNodeWithTag("occur-find-count").assertTextEquals("0/0")
        composeRule.onNodeWithTag("occur-find-prev").assertIsNotEnabled()
        composeRule.onNodeWithTag("occur-find-next").assertIsNotEnabled()
        typeFindQuery("zzz-no-such-text")
        composeRule.onNodeWithTag("occur-find-count").assertTextEquals("0/0")
        composeRule.onNodeWithTag("occur-find-prev").assertIsNotEnabled()
        composeRule.onNodeWithTag("occur-find-next").assertIsNotEnabled()
        // No find layer without matches (остаются occur-спан + каретка point).
        assertEquals(2, rowSpanStyles("occur-match-1").size)
    }

    @Test
    fun findNext_scrollsTheListToTheCurrentMatch() {
        // 30 «alpha» lines then 10 «beta» lines: occur «row» matches all 40,
        // find «beta» matches only the LAST ten rows — the first current match
        // (rowIndex 30) is far below the viewport, so the scroll is observable.
        outlineRepository.text = buildString {
            for (i in 0 until 30) append("* A$i\nalpha row\n")
            for (j in 0 until 10) append("* B$j\nbeta row\n")
        }
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "row")
        waitOccurList()
        openFindViaRightPanel()

        typeFindQuery("beta")
        composeRule.onNodeWithTag("occur-find-count").assertTextEquals("1/10")
        // The first beta body line is 0-based 61 (30*2 + 1); the list is scrolled
        // to its row, so the first alpha rows scrolled away.
        // T-262 ред.: позиция проверяется В КООРДИНАТАХ СПИСКА, а не через
        // assertIsDisplayed: при открытой клавиатуре система панорамирует окно
        // (adjustPan), и строка на 10% верха списка оказывается выше видимой
        // области окна — геометрия списка при этом верна (AC-1).
        val listBounds = composeRule.onNodeWithTag("occur-list").fetchSemanticsNode().boundsInRoot
        fun rowTop(tag: String): Float =
            composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.top - listBounds.top
        val tolerance = listBounds.height * 0.03f
        assertTrue(
            "первый матч на ~10% верха списка: ${rowTop("occur-match-61")} при " +
                "gap=${listBounds.height * 0.1f}",
            kotlin.math.abs(rowTop("occur-match-61") - listBounds.height * 0.1f) <= tolerance,
        )
        composeRule.onNodeWithTag("occur-match-1").assertDoesNotExist()
        // › advances the current match AND scrolls to its row.
        composeRule.onNodeWithTag("occur-find-next").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-find-count").assertTextEquals("2/10")
        assertTrue(
            "второй матч тоже на ~10% верха списка: ${rowTop("occur-match-63")}",
            kotlin.math.abs(rowTop("occur-match-63") - listBounds.height * 0.1f) <= tolerance,
        )
        assertEquals(3, rowSpanStyles("occur-match-63").size)
    }

    @Test
    fun findNext_positionsEveryMatchNearTheTop() {
        // T-262 (dogfood M60): КАЖДЫЙ матч поиска — на ~10% верха списка, а не
        // только первый. Три первых матча идут подряд: первый (вне экрана)
        // доводится scrollToItem, второй/третий уже видимы — их двигает
        // scrollBy (прежний scrollToItem видимую строку не сдвигал).
        // 30 alpha + 10 beta + 20 gamma: матчи «beta» — в СЕРЕДИНЕ списка, чтобы
        // строку можно было докрутить до 10% верха (у конца списка скролл
        // клампится и отступ недостижим).
        outlineRepository.text = buildString {
            for (i in 0 until 30) append("* A$i\nalpha row\n")
            for (j in 0 until 10) append("* B$j\nbeta row\n")
            for (k in 0 until 20) append("* C$k\ngamma row\n")
        }
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "row")
        waitOccurList()
        openFindViaRightPanel()

        typeFindQuery("beta")
        composeRule.onNodeWithTag("occur-find-count").assertTextEquals("1/10")

        val listBounds = composeRule.onNodeWithTag("occur-list").fetchSemanticsNode().boundsInRoot
        val gap = listBounds.height * 0.1f
        // «~10%»: допуск 3% высоты списка (меньше высоты строки матча).
        val tolerance = listBounds.height * 0.03f
        fun matchTop(line: Int): Float =
            composeRule.onNodeWithTag("occur-match-$line").fetchSemanticsNode().boundsInRoot.top -
                listBounds.top

        val first = matchTop(61)
        assertTrue(
            "первый матч на ~10% верха: $first при gap=$gap (list=$listBounds)",
            kotlin.math.abs(first - gap) <= tolerance,
        )

        composeRule.onNodeWithTag("occur-find-next").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-find-count").assertTextEquals("2/10")
        val second = matchTop(63)
        assertTrue(
            "второй матч тоже на ~10% верха: $second при gap=$gap",
            kotlin.math.abs(second - gap) <= tolerance,
        )
        assertTrue(
            "второй матч на той же высоте, что и первый: $second vs $first",
            kotlin.math.abs(second - first) <= tolerance,
        )

        composeRule.onNodeWithTag("occur-find-next").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-find-count").assertTextEquals("3/10")
        val third = matchTop(65)
        assertTrue(
            "третий матч тоже на ~10% верха: $third при gap=$gap",
            kotlin.math.abs(third - gap) <= tolerance,
        )
        // Оба видимы и оба выровнены scrollBy → отступ совпадает попиксельно.
        assertTrue(
            "третий матч на той же высоте, что и второй: $third vs $second",
            kotlin.math.abs(third - second) <= 1f,
        )
    }

    @Test
    fun findLastMatch_positionsItNearTheTop() {
        // T-262 круг 2 (dogfood): матч у КОНЦА списка *Occur* тоже встаёт на ~10%
        // верха — при открытой панели поиска список получает нижний отступ
        // ≈ viewport − gap (без него скролл клампился последней строкой).
        outlineRepository.text = buildString {
            for (i in 0 until 40) append("* A$i\nalpha row\n")
            append("* Z\nomega beta row\n")
        }
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "row")
        waitOccurList()
        openFindViaRightPanel()

        typeFindQuery("beta")
        composeRule.onNodeWithTag("occur-find-count").assertTextEquals("1/1")

        val listBounds = composeRule.onNodeWithTag("occur-list").fetchSemanticsNode().boundsInRoot
        // «omega beta row» — 0-based line 81 (40*2 + 1).
        val rowTop = composeRule.onNodeWithTag("occur-match-81").fetchSemanticsNode().boundsInRoot.top -
            listBounds.top
        val gap = listBounds.height * 0.1f
        assertTrue(
            "последний матч на ~10% верха: $rowTop при gap=$gap (list=$listBounds)",
            kotlin.math.abs(rowTop - gap) <= listBounds.height * 0.03f,
        )
    }

    @Test
    fun findClose_removesThePanelAndTheFindHighlight() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        openFindViaRightPanel()
        typeFindQuery("body")
        composeRule.onNodeWithTag("occur-find-count").assertTextEquals("1/2")

        // S-043 FR-5 (T-254): ✕ убран — панель закрывает системная «Назад»
        // (BackOutcome.CloseFindPanel единственного диспетчера harness/AppRoot).
        // IME потребляет первый «Назад» — гасим клавиатуру, затем закрываем панель.
        Espresso.closeSoftKeyboard()
        Espresso.pressBack()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("occur-find-bar").assertDoesNotExist()
        // Only the occur span (+ каретка point) remains; the snapshot/list are untouched.
        assertEquals(2, rowSpanStyles("occur-match-1").size)
        composeRule.onNodeWithTag("occur-count").assertIsDisplayed()
        composeRule.onNodeWithTag("occur-match-1").assertIsDisplayed()
    }

    @Test
    fun findRegexMode_togglesAndErrorShown() {
        // S-043 FR-5 (T-254): тумблер подстрока/regex + ошибка компиляции в
        // панель (счётчик 0/0, список цел).
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        openFindViaRightPanel()
        // Подстрока «b[od]dy» буквально не встречается → 0/0.
        typeFindQuery("b[od]dy")
        composeRule.onNodeWithTag("occur-find-count").assertTextEquals("0/0")
        // Regex-режим: «b[od]dy» матчит «body» в обеих строках → 1/2.
        composeRule.onNodeWithTag("occur-find-mode").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-find-count").assertTextEquals("1/2")
        // Некорректный regex — ошибка в панель, счётчик 0/0.
        composeRule.onNodeWithTag("occur-find-input").performTextClearance()
        composeRule.onNodeWithTag("occur-find-input").performTextInput("[unclosed")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-find-error").assertIsDisplayed()
        composeRule.onNodeWithTag("occur-find-count").assertTextEquals("0/0")
        // Список цел (снапшот/файл не меняются). IME гасим, чтобы область списка
        // не была сжата клавиатурой при проверке видимости.
        Espresso.closeSoftKeyboard()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-count").assertIsDisplayed()
    }

    @Test
    fun newOccurSnapshot_recomputesFindAndResetsCurrentToFirst() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        openFindViaRightPanel()
        typeFindQuery("body")
        composeRule.onNodeWithTag("occur-find-next").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-find-count").assertTextEquals("2/2")

        // A new occur replaces the snapshot WHILE the screen is on top (the
        // registry flow): the matches recomputed, the current reset to first.
        val replacement = OccurSnapshot(
            sourcePath = "home.org",
            sourceView = BufferView.OUTLINE,
            query = "body",
            matches = listOf(
                OccurMatch(10, "body one", listOf(SearchHighlightSpan(0, 4))),
                OccurMatch(20, "body two", listOf(SearchHighlightSpan(0, 4))),
                OccurMatch(30, "body three", listOf(SearchHighlightSpan(0, 4))),
            ),
            truncated = false,
            sourceRevision = 5L,
        )
        composeRule.runOnUiThread { registry.setOccur(replacement) }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("occur-find-count").assertTextEquals("1/3")
        // point клампится в 0 новой строки 0: occur + find + current + каретка.
        assertEquals(4, rowSpanStyles("occur-match-10").size)
        assertEquals(2, rowSpanStyles("occur-match-20").size)
    }
    @Test
    fun occurCtrlS_opensFindPanel_nextMatchWhileTyping_ctrlGCloses() {
        // S-058 FR-5/FR-7 (T-312): C-s открывает панель «Найти»; при фокусе в
        // её поле повторный C-s листает матч, C-g закрывает панель.
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        performKeyInput(KeyCode.S, ctrl = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-find-bar").assertIsDisplayed()

        composeRule.onNodeWithTag("occur-find-input").performTextInput("body")
        composeRule.onNodeWithTag("occur-find-count").assertTextEquals("1/2")
        composeRule.onNodeWithTag("occur-find-input").performKeyInput {
            keyDown(Key.CtrlLeft)
            keyDown(Key.S)
            keyUp(Key.S)
            keyUp(Key.CtrlLeft)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-find-count").assertTextEquals("2/2")
        composeRule.onNodeWithTag("occur-find-input").performKeyInput {
            keyDown(Key.CtrlLeft)
            keyDown(Key.G)
            keyUp(Key.G)
            keyUp(Key.CtrlLeft)
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("occur-find-bar").fetchSemanticsNodes().apply {
            assertTrue("C-g закрывает панель", isEmpty())
        }
    }

    // ------------------------------------------------------------------
    // S-061 (T-353): буферная модель — point/mark/регион, тап, RET
    // ------------------------------------------------------------------

    @Test
    fun tapMatch_placesPointWithoutJumping() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()

        // Одиночный тап ставит point (S-061 FR-4) — прыжка НЕТ.
        // combinedClickable с onDoubleClick ОТКЛАДЫВАЕТ onClick на double-tap
        // timeout (урок T-352) — waitUntil, не мгновенный ассерт.
        composeRule.onNodeWithTag("occur-match-3").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onNodeWithTag("occur-match-3").fetchSemanticsNode()
                .config.getOrElse(SemanticsProperties.Selected) { false }
        }
        composeRule.onNodeWithTag("occur-count").assertIsDisplayed()
        composeRule.onNodeWithTag("occur-match-1").assertIsNotSelected()
    }

    @Test
    fun motionKeys_movePointAcrossMatches() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()

        // point=0 — строка 0; n/p ходят по строкам буфера (S-061 FR-3).
        composeRule.onNodeWithTag("occur-match-1").assertIsSelected()
        performKeyInput(KeyCode.N)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-match-3").assertIsSelected()
        performKeyInput(KeyCode.P)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-match-1").assertIsSelected()
        // C-e — конец строки буфера, C-a — начало (символьные движения).
        performKeyInput(KeyCode.E, ctrl = true)
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        // M-w без mark — баннер «Mark is not set», копии нет.
        composeRule.onNodeWithTag("occur-no-mark").assertIsDisplayed()
        // Ревью D-6: эффект C-e/C-a доказывается копией всей строки.
        performKeyInput(KeyCode.A, ctrl = true)
        performKeyInput(KeyCode.SPACE, ctrl = true)
        performKeyInput(KeyCode.E, ctrl = true)
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals("top body", killRing.head()) }
    }

    @Test
    fun pageClamp_pointFollowsVisibleRowsAndKeepsColumn() {
        // Ревью D-6: страницы клампят point к видимой строке (S-058 FR-3),
        // колонка сохраняется — страж через копию региона после C-v.
        outlineRepository.text = buildString {
            for (i in 0 until 40) append("* H$i\nbody row $i\n")
        }
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        repeat(5) { performKeyInput(KeyCode.F, ctrl = true) }
        repeat(2) { performKeyInput(KeyCode.V, ctrl = true) }
        composeRule.waitForIdle()
        // Строка 0 за viewport (LazyColumn не composing) — point клампнут
        // с неё к видимой строке; отсутствие узла сильнее «not selected».
        composeRule.onNodeWithTag("occur-match-1").assertDoesNotExist()
        // C-SPC + C-e + M-w: регион от колонки 5 до конца строки point =
        // «row $k» (строка буфера «body row $k»), k > 0.
        performKeyInput(KeyCode.SPACE, ctrl = true)
        performKeyInput(KeyCode.E, ctrl = true)
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            val copied = killRing.head()
            assertTrue("кламп страницы + колонка: $copied", copied != null && copied.startsWith("row ") && copied != "row 0")
        }
    }

    @Test
    fun ret_jumpsToTheMatchUnderPoint() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()

        performKeyInput(KeyCode.N)
        composeRule.waitForIdle()
        performKeyInput(KeyCode.ENTER)
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("outline-row-2").fetchSemanticsNodes().isNotEmpty()
        }
        assertNull(session.current("home.org").focus)
    }

    @Test
    fun markRegionCopy_putsCharacterFragmentInTheSharedKillRing() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()

        // C-SPC + 4×C-f: регион «top » (4 СИМВОЛА, не строка).
        performKeyInput(KeyCode.SPACE, ctrl = true)
        repeat(4) { performKeyInput(KeyCode.F, ctrl = true) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-mark-modeline").assertIsDisplayed()
        composeRule.onNodeWithTag("occur-mark-modeline")
            .assertTextContains("4", substring = true)
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        // Копия — во внедряемый ring (урок T-315 ч.2), mark снят, point в конце.
        composeRule.runOnIdle { assertEquals("top ", killRing.head()) }
        composeRule.onNodeWithTag("occur-mark-modeline").assertDoesNotExist()
        // Повторный M-w без mark — баннер, ring не изменился.
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-no-mark").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals("top ", killRing.head()) }
    }

    @Test
    fun reverseRegionCopy_leavesPointAtCopyEnd() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()

        // Обратное выделение: point вперёд, mark назад — конец копии = mark.
        repeat(4) { performKeyInput(KeyCode.F, ctrl = true) }
        performKeyInput(KeyCode.SPACE, ctrl = true)
        repeat(4) { performKeyInput(KeyCode.B, ctrl = true) }
        composeRule.waitForIdle()
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals("top ", killRing.head()) }
        // point = конец копии (offset 4): C-f кладёт следующий символ в новый регион.
        performKeyInput(KeyCode.SPACE, ctrl = true)
        performKeyInput(KeyCode.F, ctrl = true)
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals("b", killRing.head()) }
    }

    @Test
    fun emptyRegion_mwIsNoOp() {
        // S-059 §8: mark == point — M-w no-op (копии нет, баннер).
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        performKeyInput(KeyCode.SPACE, ctrl = true)
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-no-mark").assertIsDisplayed()
        composeRule.runOnIdle { assertNull(killRing.head()) }
    }

    // ------------------------------------------------------------------
    // S-065 (T-367): occur-edit — вход, набор, обрезка/no-join, тап,
    // выходы, dirty-индикатор/modeline, find по отредактированному тексту.
    // Клавиши — только инъекция KeyInput (FR-8, S-060 FR-11).
    // ------------------------------------------------------------------

    /** Вход в edit-режим клавишей `e` (FR-1). */
    private fun enterEdit() {
        performKeyInput(KeyCode.E)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-edit-indicator").assertIsDisplayed()
    }

    private fun rowText(tag: String): String =
        composeRule.onNodeWithTag(tag, useUnmergedTree = true)
            .onChildren()
            .fetchSemanticsNodes()
            .flatMap { it.config.getOrElse(SemanticsProperties.Text) { emptyList() } }
            .joinToString("") { it.text }

    private fun dirtyMarker(line: Int) =
        composeRule.onNodeWithTag("occur-edit-row-$line", useUnmergedTree = true)

    @Test
    fun editMode_eEnters_modelineAndHint() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        composeRule.onNodeWithTag("occur-edit-indicator").assertDoesNotExist()

        enterEdit()
        composeRule.onNodeWithTag("occur-edit-indicator")
            .assertTextContains("Occur-Edit", substring = true)
        composeRule.onNodeWithTag("occur-edit-hint").assertIsDisplayed()
        // Подсказка входа — стиль Emacs message (S-065 §7).
        composeRule.onNodeWithTag("occur-edit-hint")
            .assertTextContains("C-c C-c", substring = true)
    }

    @Test
    fun editMode_imeCommitInsertsAtPoint_dirtyMarkerAndCount() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        enterEdit()

        performImeText("X")
        composeRule.waitForIdle()
        assertTrue("Xtop body", rowText("occur-match-1").contains("Xtop body"))
        // dirty-маркер только у изменённой строки; modeline считает dirty.
        dirtyMarker(1).assertIsDisplayed()
        dirtyMarker(3).assertDoesNotExist()
        composeRule.onNodeWithTag("occur-edit-indicator")
            .assertTextContains("1", substring = true)
    }

    @Test
    fun editMode_hardwareBareLettersAreText_notMotions() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        enterEdit()

        // Голые n/p — текст (FR-3), point не уходит на другую строку.
        performKeyInput(KeyCode.N)
        performKeyInput(KeyCode.P)
        composeRule.waitForIdle()
        assertTrue(rowText("occur-match-1").contains("nptop body"))
        composeRule.onNodeWithTag("occur-match-1").assertIsSelected()
        composeRule.onNodeWithTag("occur-match-3").assertIsNotSelected()
    }

    @Test
    fun editMode_newlineTruncated_backspaceNoJoin() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        enterEdit()

        // RET/коммит '\n' в конце строки — обрезка (FR-2), режим жив.
        performKeyInput(KeyCode.E, ctrl = true)
        performKeyInput(KeyCode.ENTER)
        performImeText("\n")
        composeRule.waitForIdle()
        assertTrue(rowText("occur-match-1").contains("top body"))
        composeRule.onNodeWithTag("occur-edit-indicator").assertIsDisplayed()
        // Многострочный коммит вставляется до первого \n.
        performKeyInput(KeyCode.A, ctrl = true)
        performImeText("ab\ncd")
        composeRule.waitForIdle()
        assertTrue(rowText("occur-match-1").contains("abtop body"))
        // Backspace в начале строки НЕ склеивает (ADR-0026 п.4).
        performKeyInput(KeyCode.A, ctrl = true)
        performKeyInput(KeyCode.BACKSPACE)
        composeRule.waitForIdle()
        assertTrue(rowText("occur-match-1").contains("abtop body"))
        composeRule.onNodeWithTag("occur-match-3").assertIsDisplayed()
        // Обычный Backspace внутри строки работает: «abtop body», point
        // после C-f в колонке 1 — удаляется 'a' → «btop body».
        performKeyInput(KeyCode.F, ctrl = true)
        performKeyInput(KeyCode.BACKSPACE)
        composeRule.waitForIdle()
        assertTrue(rowText("occur-match-1").contains("btop body"))
    }

    @Test
    fun editMode_motionChordsMovePoint_typingEditsSecondLine() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        enterEdit()

        performKeyInput(KeyCode.N, ctrl = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-match-3").assertIsSelected()
        performImeText("Z")
        composeRule.waitForIdle()
        assertTrue(rowText("occur-match-3").contains("Zchild body"))
        dirtyMarker(3).assertIsDisplayed()
        dirtyMarker(1).assertDoesNotExist()
    }

    @Test
    fun editMode_abortDiscardsAndExits() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        enterEdit()
        performImeText("X")
        composeRule.waitForIdle()

        // C-c C-k (FR-6): отброс + выход в read-only.
        performKeyInput(KeyCode.C, ctrl = true)
        performKeyInput(KeyCode.K, ctrl = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-edit-indicator").assertDoesNotExist()
        dirtyMarker(1).assertDoesNotExist()
        assertTrue(rowText("occur-match-1").contains("top body"))
        composeRule.onNodeWithTag("occur-edit-message").assertIsDisplayed()
        // AC-3 «без записи» — на уровне файловой цели (покрытие ревью M86).
        composeRule.runOnIdle { assertEquals(0, fileStore.writes) }
        // read-only снова принимает движения голыми n/p.
        performKeyInput(KeyCode.N)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-match-3").assertIsSelected()
    }

    @Test
    fun editMode_ctrlGKeepsModeAlive() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        enterEdit()
        performImeText("X")
        composeRule.waitForIdle()

        performKeyInput(KeyCode.G, ctrl = true)
        composeRule.waitForIdle()
        // C-g — keyboard-quit (префикс/mark), режим жив (FR-1).
        composeRule.onNodeWithTag("occur-edit-indicator").assertIsDisplayed()
        assertTrue(rowText("occur-match-1").contains("Xtop body"))
    }

    // ------------------------------------------------------------------
    // S-065 FR-5 (T-368): apply — буфер редактора / файл / отказ, M-x.
    // ------------------------------------------------------------------

    /**
     * `C-c C-c` — apply (FR-5). Apply идёт асинхронно (IO: чтение ревизии/
     * источника) — ждём выхода edit-режима, а не только recomposition.
     */
    private fun ceaseEdit() {
        performKeyInput(KeyCode.C, ctrl = true)
        performKeyInput(KeyCode.C, ctrl = true)
        composeRule.waitForIdle()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("occur-edit-indicator").fetchSemanticsNodes().isEmpty()
        }
        composeRule.waitForIdle()
    }

    private fun editorBufferText(): String? =
        (registry.editor("home.org")?.state?.value as? EditorState.Loaded)?.buffer?.editableText()

    @Test
    fun editMode_ceaseWithoutAFileSource_refusesAndExits() {
        // T-368: буфера редактора нет, файловая цель не подключена — отказ
        // всего пакета («источник недоступен»), правки отброшены, не молча.
        setHarness(occurFileStore = null)
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        enterEdit()
        performImeText("X")
        composeRule.waitForIdle()

        ceaseEdit()

        composeRule.onNodeWithTag("occur-edit-message").assertTextContains("недоступен", substring = true)
        composeRule.onNodeWithTag("occur-edit-indicator").assertDoesNotExist()
        dirtyMarker(1).assertDoesNotExist()
        assertTrue(rowText("occur-match-1").contains("top body"))
    }

    @Test
    fun editMode_ceaseAppliesToTheFile_readOnlyWithTheSavedLines() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        enterEdit()
        performImeText("X")
        composeRule.waitForIdle()

        ceaseEdit()

        // Result message, read-only occur, ONE write of the source file.
        composeRule.onNodeWithTag("occur-edit-message").assertTextContains("Применено", substring = true)
        composeRule.onNodeWithTag("occur-edit-indicator").assertDoesNotExist()
        dirtyMarker(1).assertDoesNotExist()
        composeRule.waitUntil(5_000) { rowText("occur-match-1").contains("Xtop body") }
        composeRule.runOnIdle {
            assertEquals(1, fileStore.writes)
            assertEquals("* Top\nXtop body\n** Child\nchild body\n", String(fileStore.lastBytes!!))
            assertEquals(6L, registry.occur.value?.sourceRevision)
        }

        // The source (outline) shows the saved line after the write.
        composeRule.onNodeWithTag("occur-close").performClick()
        composeRule.waitForIdle()
        waitOutline()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(hasText("Xtop body", substring = true))
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun editMode_ceaseAppliesToTheEditorBuffer_undoReturnsTheWholePackage() {
        setHarness(NavState.of(Screen.Agenda).push(Screen.Editor("home.org")))
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitUntil(5_000) { registry.editor("home.org") != null }
        // Unsaved edits through the VM seam: occur searches the BUFFER.
        composeRule.runOnUiThread {
            registry.editor("home.org")?.onTextChanged("* Task EDIT\nbody alpha\n")
        }
        composeRule.waitForIdle()
        runOccur(editorOccur, "body")
        waitOccurList()
        enterEdit()
        performImeText("X")
        composeRule.waitForIdle()

        ceaseEdit()

        // Buffer path: the line is applied, the FILE is not written.
        composeRule.onNodeWithTag("occur-edit-message").assertTextContains("не сохранён", substring = true)
        composeRule.onNodeWithTag("occur-edit-indicator").assertDoesNotExist()
        composeRule.waitUntil(5_000) { rowText("occur-match-1").contains("Xbody alpha") }
        composeRule.runOnIdle { assertEquals(0, fileStore.writes) }

        // Back in the editor the buffer carries the package; ONE undo step
        // returns the whole package (ред. F-6).
        composeRule.onNodeWithTag("occur-close").performClick()
        composeRule.waitForIdle()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("editor-undo").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-text").assertTextContains("Xbody alpha", substring = true)
        composeRule.onNodeWithTag("editor-undo").performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertEquals("* Task EDIT\nbody alpha\n", editorBufferText())
        }
    }

    @Test
    fun editMode_ceaseRefusedWhenTheSourceChanged_rescansAndExits() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        enterEdit()
        performImeText("X")
        composeRule.waitForIdle()
        // An external change moves the mirror revision — the stale token.
        outlineRepository.revision = 6L
        outlineRepository.text = "* Top\ntop body changed\n** Child\nchild body\n"
        composeRule.waitForIdle()

        ceaseEdit()

        // Whole package dropped (no write), the mode is gone, and occur shows
        // the RESCANNED rows of the changed source (ред. F-4).
        composeRule.onNodeWithTag("occur-edit-message").assertTextContains("изменился", substring = true)
        composeRule.onNodeWithTag("occur-edit-indicator").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(0, fileStore.writes) }
        composeRule.waitUntil(5_000) { rowText("occur-match-1").contains("top body changed") }
    }

    @Test
    fun editMode_ceaseWithoutEdits_justExits() {
        // §8: «C-c C-c без dirty — просто выход».
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        enterEdit()

        ceaseEdit()

        composeRule.onNodeWithTag("occur-edit-indicator").assertDoesNotExist()
        composeRule.onNodeWithTag("occur-edit-message").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(0, fileStore.writes) }
    }

    @Test
    fun occurMx_editCommands_enterAbortAndWrongModeIsANoOp() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()

        // FR-1: the quartet is in the palette; occur-edit-mode enters.
        openOccurPalette()
        composeRule.onNodeWithTag("mx-item-occur-edit-mode", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-occur-cease-edit", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-occur-abort-edit", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-occur-mode-goto-occurrence", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-occur-edit-mode", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-edit-indicator").assertIsDisplayed()

        // ред. F-8: a command outside its mode is a no-op + message. In edit
        // mode the jump would discard the edits (FR-7).
        openOccurPalette()
        composeRule.onNodeWithTag("mx-item-occur-mode-goto-occurrence", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-edit-indicator").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.occur_edit_wrong_mode)).assertIsDisplayed()

        // occur-abort-edit via M-x leaves the mode; in read-only it is a no-op.
        openOccurPalette()
        composeRule.onNodeWithTag("mx-item-occur-abort-edit", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-edit-indicator").assertDoesNotExist()
        openOccurPalette()
        composeRule.onNodeWithTag("mx-item-occur-abort-edit", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.occur_edit_wrong_mode)).assertIsDisplayed()
        composeRule.onNodeWithTag("occur-count").assertIsDisplayed()
    }

    @Test
    fun readOnly_mxGotoOccurrence_jumpsToTheSourceLine() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        // Point is on the first row («top body», line 1) → its owner «* Top».
        openOccurPalette()
        composeRule.onNodeWithTag("mx-item-occur-mode-goto-occurrence", useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("outline-row-0").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("occur-count").assertDoesNotExist()
    }

    @Test
    fun editMode_findSearchesEditedText() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        enterEdit()
        performImeText("X")
        composeRule.waitForIdle()

        // C-s — наследованный поиск; корпус — отображаемый текст (ред. F-7).
        performKeyInput(KeyCode.S, ctrl = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-find-bar").assertIsDisplayed()
        composeRule.onNodeWithTag("occur-find-input").performTextInput("Xtop")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-find-count").assertTextEquals("1/1")
        // Режим переживает поиск; закрытие панели — буквы снова правят.
        performKeyInput(KeyCode.G, ctrl = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-edit-indicator").assertIsDisplayed()
    }

    @Test
    fun editMode_mwCopiesEditedRegion() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        enterEdit()
        performImeText("X")
        composeRule.waitForIdle()

        // Регион от point (после X) до конца строки — копия ОТРЕДАКТИРОВАННОГО
        // текста (FR-2): «top body», не «Xtop body».
        performKeyInput(KeyCode.SPACE, ctrl = true)
        performKeyInput(KeyCode.E, ctrl = true)
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals("top body", killRing.head()) }
    }

    @Test
    fun editMode_tapPlacesPointInsideLine_noJump() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        enterEdit()

        // Одиночный тап по второй строке ставит point внутри неё (FR-4,
        // урок T-315); двойной тап в edit-режиме инертен (контракт T-367).
        composeRule.onNodeWithTag("occur-match-3").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onNodeWithTag("occur-match-3").fetchSemanticsNode()
                .config.getOrElse(SemanticsProperties.Selected) { false }
        }
        performImeText("Z")
        composeRule.waitForIdle()
        assertTrue(rowText("occur-match-3").contains("Z"))
        dirtyMarker(3).assertIsDisplayed()
        composeRule.onNodeWithTag("occur-count").assertIsDisplayed()

        composeRule.onNodeWithTag("occur-match-1").performTouchInput { doubleClick() }
        composeRule.waitForIdle()
        // Прыжка нет — экран occur жив, режим жив.
        composeRule.onNodeWithTag("occur-count").assertIsDisplayed()
        composeRule.onNodeWithTag("occur-edit-indicator").assertIsDisplayed()
    }

    @Test
    fun readOnly_ctrlCCtrlCJumpsToOccurrence() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()

        // FR-1: C-c C-c в read-only — прыжок как RET (паритет Emacs).
        performKeyInput(KeyCode.N)
        composeRule.waitForIdle()
        performKeyInput(KeyCode.C, ctrl = true)
        performKeyInput(KeyCode.C, ctrl = true)
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("outline-row-2").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun readOnly_ctrlCUndefinedKey_prefixDies() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()

        // C-c C-k в read-only — «undefined key» (T-313): ничего не происходит.
        performKeyInput(KeyCode.C, ctrl = true)
        performKeyInput(KeyCode.K, ctrl = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-edit-indicator").assertDoesNotExist()
        composeRule.onNodeWithTag("occur-count").assertIsDisplayed()
        // Префикс умер — `e` снова входит в edit.
        enterEdit()
    }

    @Test
    fun editMode_newOccurWithDifferentQuery_discardsEdits() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        enterEdit()
        performImeText("X")
        composeRule.waitForIdle()

        // FR-7: новый запуск occur (другой запрос) отбрасывает правки.
        // Снапшот заменяется напрямую через реестр (паттерн харнесса
        // newOccurSnapshot_recomputesFind…: диалог occur живёт в outline/
        // editor-маршрутах, не на экране *Occur*).
        val replacement = OccurSnapshot(
            sourcePath = "home.org",
            sourceView = BufferView.OUTLINE,
            query = "child",
            matches = listOf(OccurMatch(3, "child body", listOf(SearchHighlightSpan(0, 5)))),
            truncated = false,
            sourceRevision = 5L,
        )
        composeRule.runOnUiThread { registry.setOccur(replacement) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-edit-indicator").assertDoesNotExist()
        composeRule.onNodeWithTag("occur-match-1").assertDoesNotExist()
        assertTrue(rowText("occur-match-3").contains("child body"))
    }

    @Test
    fun editMode_markClampsWhenLineShrinks() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        enterEdit()

        // mark в конце строки (8), point уходит влево и удаляет 3 символа:
        // «top body» → «toody» (len 5); mark клампится к концу строки (5),
        // регион [2,5) = 3 СИМВОЛА (контракт T-367/FR-2).
        performKeyInput(KeyCode.E, ctrl = true)
        performKeyInput(KeyCode.SPACE, ctrl = true)
        repeat(3) { performKeyInput(KeyCode.B, ctrl = true) }
        repeat(3) { performKeyInput(KeyCode.BACKSPACE) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-mark-modeline").assertIsDisplayed()
        composeRule.onNodeWithTag("occur-mark-modeline")
            .assertTextContains("3", substring = true)
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals("ody", killRing.head()) }
    }

    @Test
    fun editMode_cyrillicCtrlCommitsResolveCommands_bareCommitIsText() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        enterEdit()

        // Голый ЙЦУКЕН-коммит вне окна — текст ОРИГИНАЛЬНЫМ символом.
        performImeText("т")
        composeRule.waitForIdle()
        assertTrue(rowText("occur-match-1").contains("тtop body"))

        // ЙЦУКЕН-хорда через окно (спайк T-361): DOWN Ctrl → commit 'с' → UP.
        // C-c C-c — команда (apply), НЕ текст: окно модификаторов гасит
        // перехват; T-368 — пакет применён к файлу, режим закрыт.
        performCyrillicChord('с')
        performCyrillicChord('с')
        composeRule.waitForIdle()
        // Apply асинхронен — ждём выхода режима.
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("occur-edit-indicator").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("occur-edit-message").assertTextContains("Применено", substring = true)
        composeRule.waitUntil(5_000) { rowText("occur-match-1").contains("тtop body") }
        composeRule.runOnIdle {
            assertEquals("* Top\nтtop body\n** Child\nchild body\n", String(fileStore.lastBytes!!))
        }
    }

    @Test
    fun editMode_leaveAndReturn_discardsEdits() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        enterEdit()
        performImeText("X")
        composeRule.waitForIdle()

        // Уход с экрана (✕) — FR-7 отброс; возврат через drawer находит
        // read-only occur с оригинальными текстами (снапшот тот же).
        composeRule.onNodeWithTag("occur-close").performClick()
        composeRule.waitForIdle()
        waitOutline()
        openDrawer()
        composeRule.onNodeWithTag("drawer-buffer-occur").performClick()
        composeRule.waitUntil(5_000) { drawerStateRef?.isOpen == false }
        waitOccurList()
        composeRule.onNodeWithTag("occur-edit-indicator").assertDoesNotExist()
        assertTrue(rowText("occur-match-1").contains("top body"))
        dirtyMarker(1).assertDoesNotExist()
        // AC-3 «без записи» — на уровне файловой цели (покрытие ревью M86).
        composeRule.runOnIdle { assertEquals(0, fileStore.writes) }
    }
    // ------------------------------------------------------------------
    // Фикс-круг ревью M86: mark держится за текстом (находка 4), point после
    // abort/отказа остаётся в строке (7), abort в полёте apply не лжёт
    // «правки отброшены» (5), подсветка dirty-строки — по отредактированному
    // тексту (10).
    // ------------------------------------------------------------------

    /** Store с «затвором» на записи: apply висит в полёте, пока затвор закрыт. */
    private inner class GatedFileStore(private val gate: CompletableDeferred<Unit>) : OccurEditFileStore {
        var writes = 0

        override suspend fun read(path: String): OccurFileSource? =
            OccurFileSource(outlineRepository.text.toByteArray(), fresh = true)

        override suspend fun write(path: String, bytes: ByteArray): SaveOutcome {
            gate.await()
            writes++
            outlineRepository.text = bytes.decodeToString()
            outlineRepository.revision = 6L
            return SaveOutcome.Saved(
                SaveSuccess(path, FileFingerprint.of(bytes), revision = 6L, usedFallback = false),
            )
        }
    }

    /** Диапазоны всех спанов текста строки [tag] (в координатах текста строки). */
    private fun rowSpanRanges(tag: String): List<IntRange> {
        val rowText = composeRule.onNodeWithTag(tag, useUnmergedTree = true)
            .onChildren()
            .fetchSemanticsNodes()
            .flatMap { it.config.getOrElse(SemanticsProperties.Text) { emptyList() } }
            .maxByOrNull { it.text.length }
            ?: error("no text node in $tag")
        return rowText.spanStyles.map { it.start until it.end }
    }

    @Test
    fun editMode_markAfterPointShiftsOnInsert_mwCopiesTheWholeLine() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        enterEdit()

        // C-e (mark = конец строки), C-a, ввод «X» в начале: mark уезжает за
        // текстом (Emacs) на колонку 9; M-w копирует [1, 9) — «top body»
        // целиком, а не «top bod».
        performKeyInput(KeyCode.E, ctrl = true)
        performKeyInput(KeyCode.SPACE, ctrl = true)
        performKeyInput(KeyCode.A, ctrl = true)
        performImeText("X")
        composeRule.waitForIdle()
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals("top body", killRing.head()) }
    }

    @Test
    fun editMode_abortKeepsPointOnTheEditedLine() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        enterEdit()

        // «top body» + «XY» на конце: point на колонке 10; после abort строку
        // вернули (8 символов) — point клампится к её концу, а не уезжает на
        // строку 3.
        performKeyInput(KeyCode.E, ctrl = true)
        performImeText("XY")
        composeRule.waitForIdle()
        assertTrue(rowText("occur-match-1").contains("top bodyXY"))
        performKeyInput(KeyCode.C, ctrl = true)
        performKeyInput(KeyCode.K, ctrl = true)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("occur-edit-indicator").assertDoesNotExist()
        composeRule.onNodeWithTag("occur-match-1").assertIsSelected()
        composeRule.onNodeWithTag("occur-match-3").assertIsNotSelected()
        // Point в конце восстановленной строки: движение назад остаётся в ней.
        performKeyInput(KeyCode.B, ctrl = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-match-1").assertIsSelected()
    }

    @Test
    fun editMode_abortWhileApplyInFlight_doesNotClaimDiscard() {
        val gate = CompletableDeferred<Unit>()
        val store = GatedFileStore(gate)
        setHarness(occurFileStore = store)
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        enterEdit()
        performImeText("X")
        composeRule.waitForIdle()

        performKeyInput(KeyCode.C, ctrl = true)
        performKeyInput(KeyCode.C, ctrl = true)
        composeRule.waitForIdle()
        // Apply висит на затворе записи; C-c C-k в полёте инертен — сообщение
        // «Правки отброшены» было бы ложью: пакет завершится успехом.
        performKeyInput(KeyCode.C, ctrl = true)
        performKeyInput(KeyCode.K, ctrl = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-edit-message").assertDoesNotExist()
        composeRule.onNodeWithTag("occur-edit-indicator").assertIsDisplayed()
        assertTrue(rowText("occur-match-1").contains("Xtop body"))

        gate.complete(Unit)
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("occur-edit-indicator").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("occur-edit-message").assertTextContains("Применено", substring = true)
        composeRule.runOnIdle { assertEquals(1, store.writes) }
    }

    @Test
    fun editMode_spansOfADirtyRowFollowTheEditedText() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        // Спаны снапшота: «body» = 4..8 в «top body».
        assertTrue(rowSpanRanges("occur-match-1").contains(4 until 8))
        enterEdit()

        // «XXtop body»: подсветка — на «body» (6..10), а не на «p bo» (4..8).
        performKeyInput(KeyCode.A, ctrl = true)
        performImeText("XX")
        composeRule.waitForIdle()
        val ranges = rowSpanRanges("occur-match-1")
        assertTrue("spans=$ranges", ranges.contains(6 until 10))
        assertTrue("spans=$ranges", 4 until 8 !in ranges)
        // Соседняя чистая строка («child body»: body = 6..10) рисует спаны
        // снапшота как раньше.
        assertTrue(rowSpanRanges("occur-match-3").contains(6 until 10))
    }

    // --- ревью M86, круг 2: колонка точки после правки строк выше (N3); DEL над
    // не-BMP символом после движения (N6).

    @Test
    fun editMode_abortAfterEditingARowAbove_keepsThePointColumn() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        enterEdit()

        // Строка 0 удлинилась на 10; point — строка 1 («child body»), колонка 2.
        performImeText("XXXXXXXXXX")
        composeRule.waitForIdle()
        performKeyInput(KeyCode.N, ctrl = true)
        repeat(8) { performKeyInput(KeyCode.B, ctrl = true) }
        composeRule.waitForIdle()
        performKeyInput(KeyCode.C, ctrl = true)
        performKeyInput(KeyCode.K, ctrl = true)
        composeRule.waitForIdle()

        // После abort строку 0 вернули: колонка 2 СОХРАНИЛАСЬ (не конец
        // строки) — регион [0, 2) копирует «ch».
        composeRule.onNodeWithTag("occur-match-3").assertIsSelected()
        performKeyInput(KeyCode.SPACE, ctrl = true)
        performKeyInput(KeyCode.A, ctrl = true)
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals("ch", killRing.head()) }
    }

    /** Снапшот из одной строки «a😀b» (a(0), high(1), low(2), b(3)). */
    private fun emojiSnapshot(): OccurSnapshot = OccurSnapshot(
        sourcePath = "home.org",
        sourceView = BufferView.OUTLINE,
        query = "b",
        matches = listOf(OccurMatch(1, "a\uD83D\uDE00b", listOf(SearchHighlightSpan(3, 4)))),
        truncated = false,
        sourceRevision = 5L,
    )

    @Test
    fun editMode_cForwardStepsOverEmoji_delRemovesTheWholeCharacter() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        // Экран *Occur* открыт; снапшот заменён одной строкей «a😀b» (паттерн
        // newOccurSnapshot_recomputesFind…).
        composeRule.runOnUiThread { registry.setOccur(emojiSnapshot()) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-count").assertTextContains("1 совпадений", substring = true)
        enterEdit()

        // C-f: 0 → 1 (после «a») → 3 (ЗА emoji), не между половинами (2);
        // DEL удаляет символ целиком.
        performKeyInput(KeyCode.F, ctrl = true)
        performKeyInput(KeyCode.F, ctrl = true)
        performKeyInput(KeyCode.BACKSPACE)
        composeRule.waitForIdle()
        assertTrue(rowText("occur-match-1"), rowText("occur-match-1").endsWith("ab"))
    }

    @Test
    fun editMode_cBackwardStepsOverEmoji_delRemovesTheCharacterBeforeIt() {
        setHarness()
        waitOutline()
        runOccur(outlineOccur, "body")
        waitOccurList()
        // Экран *Occur* открыт; снапшот заменён одной строкей «a😀b» (паттерн
        // newOccurSnapshot_recomputesFind…).
        composeRule.runOnUiThread { registry.setOccur(emojiSnapshot()) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occur-count").assertTextContains("1 совпадений", substring = true)
        enterEdit()

        // C-e (4) → C-b (3, после emoji) → C-b (1, ПЕРЕД emoji); DEL удаляет «a».
        performKeyInput(KeyCode.E, ctrl = true)
        performKeyInput(KeyCode.B, ctrl = true)
        performKeyInput(KeyCode.B, ctrl = true)
        performKeyInput(KeyCode.BACKSPACE)
        composeRule.waitForIdle()
        val text = rowText("occur-match-1")
        assertTrue("row=$text", text.endsWith("\uD83D\uDE00b") && !text.contains("a\uD83D"))
    }

    // ------------------------------------------------------------------
    // Перф-замер гейта T-369 (S-065 §10): occur ~1 МБ → 1000 строк, правка
    // 50 строк в OCCUR_EDIT, один apply в файл. Числа — PROBE-строки logcat
    // (тег OccurEditPerf) → отчёт гейта и реестр таймингов; ассерты — только
    // корректность (бюджет не в ассертах: канон — эмулятор, разброс —
    // docs/testing-flaky.md п.11).
    // ------------------------------------------------------------------

    /**
     * Корпус: 6000 строк × ~176 байт ≈ 1,03 МиБ; «token» в каждой 6-й строке
     * → ровно 1000 совпадений (лимит снапшота S-041 FR-O2, без усечения —
     * скан проходит весь файл). Контроль «до» (путь M83, без пересборки
     * буфера): 50 движений `C-n` в read-only. «После» (S-065 FR-2): 50
     * IME-коммитов «X» + 49 движений `C-n` в edit-режиме (пересборка буфера
     * на КАЖДЫЙ коммит — O(снапшота); движения буфер не пересобирают), затем
     * `C-c C-c` — одна запись файла 50 строк (fake-store: без SAF I/O, но с
     * хэшем fingerprint и декодированием, как в конвейере сохранения).
     * Латентность — SystemClock вокруг ввода + waitForIdle (паттерн
     * EditorMultiCursorPerfTest гейта T-365); движения за пределами окна
     * включают анимацию автоскролла — одинаково в обоих режимах.
     */
    @Test
    fun perfProbe_thousandRows_fiftyEdits_oneFileWrite() {
        fun <T> timed(block: () -> T): Pair<Long, T> {
            val started = SystemClock.elapsedRealtime()
            val result = block()
            return (SystemClock.elapsedRealtime() - started) to result
        }

        val lines = (0 until 6_000).map { index ->
            "line %04d %s %s".format(index, if (index % 6 == 0) "token" else "filler", "x".repeat(160))
        }
        val corpusBytes = lines.sumOf { it.toByteArray().size } + lines.size

        // 1) Скан — продуктовый вызов OccurScan (чистый, вне main thread).
        val (scanColdMs, cold) = timed { OccurScan.scan(lines, "token") }
        val (scanWarmMs, warm) = timed { OccurScan.scan(lines, "token") }
        val scan = warm as OccurScanResult.Success
        assertTrue(cold is OccurScanResult.Success)
        assertEquals(1000, scan.matches.size)
        assertFalse(scan.truncated)

        outlineRepository = FakeOutlineRepository(lines.joinToString("\n") + "\n")
        registry.setOccur(
            OccurSnapshot(
                sourcePath = "home.org",
                sourceView = BufferView.OUTLINE,
                query = "token",
                matches = scan.matches,
                truncated = scan.truncated,
                sourceRevision = 5L,
                scanStart = 0,
                scanEndExclusive = lines.size,
            ),
        )
        setHarness(NavState.of(Screen.Agenda).push(Screen.Occur))
        waitOccurList()

        fun moveTimed(): Long = timed {
            performKeyInput(KeyCode.N, ctrl = true)
            composeRule.waitForIdle()
        }.first

        fun commitTimed(): Long = timed {
            performImeText("X")
            composeRule.waitForIdle()
        }.first

        // 2) Контроль «до»: read-only occur, 1000 строк — 50 движений C-n.
        val readOnlyMoves = LongArray(50) { moveTimed() }
        performKeyInput(KeyCode.COMMA, alt = true, shift = true) // M-<: point → начало
        composeRule.waitForIdle()

        // 3) Edit-режим: 50 коммитов (по одному в строках 0..49) + 49 движений.
        enterEdit()
        val commits = ArrayList<Long>(50)
        val editMoves = ArrayList<Long>(49)
        repeat(50) { index ->
            commits += commitTimed()
            if (index < 49) editMoves += moveTimed()
        }
        composeRule.onNodeWithTag("occur-edit-indicator").assertTextContains("50", substring = true)

        // 4) Apply: одна запись файла 50 строк; режим закрыт.
        val (applyMs, _) = timed {
            performKeyInput(KeyCode.C, ctrl = true)
            performKeyInput(KeyCode.C, ctrl = true)
            composeRule.waitForIdle()
            composeRule.waitUntil(60_000) {
                composeRule.onAllNodesWithTag("occur-edit-indicator").fetchSemanticsNodes().isEmpty()
            }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("occur-edit-message").assertTextContains("Применено строк: 50", substring = true)
        composeRule.onNodeWithTag("occur-edit-indicator").assertDoesNotExist()

        // Корректность пакета: ровно одна запись, изменены ровно строки
        // 6·i (i = 0..49) — по одному «X» в колонке i (point следует за
        // вводом, C-n сохраняет колонку); остальные 5950 строк побайтно те же.
        assertEquals(1, fileStore.writes)
        // `lines()` сохраняет пустой хвост за финальным newline.
        val written = String(fileStore.lastBytes!!).lines()
        assertEquals("", written.last())
        val writtenLines = written.dropLast(1)
        assertEquals(lines.size, writtenLines.size)
        val changed = writtenLines.indices.filter { writtenLines[it] != lines[it] }
        assertEquals((0 until 50).map { it * 6 }, changed)
        for (row in 0 until 50) {
            val source = lines[row * 6]
            assertEquals(source.substring(0, row) + "X" + source.substring(row), writtenLines[row * 6])
        }

        Log.i(
            "OccurEditPerf",
            "PROBE scan: corpus=${corpusBytes}B lines=${lines.size} matches=${scan.matches.size} " +
                "truncated=${scan.truncated} | cold=${scanColdMs}ms warm=${scanWarmMs}ms",
        )
        Log.i(
            "OccurEditPerf",
            "PROBE keys @1000 rows: readOnly C-n x50 avg=${readOnlyMoves.average().toLong()}ms " +
                "max=${readOnlyMoves.max()}ms | edit C-n x49 avg=${editMoves.average().toLong()}ms " +
                "max=${editMoves.max()}ms | edit commit x50 avg=${commits.average().toLong()}ms " +
                "max=${commits.max()}ms | commit/readOnlyMove=" +
                "%.1f".format(commits.average() / readOnlyMoves.average()),
        )
        Log.i(
            "OccurEditPerf",
            "PROBE apply file: dirty=50 lines=${lines.size} bytes=${fileStore.lastBytes!!.size} " +
                "took=${applyMs}ms writes=${fileStore.writes}",
        )
    }
}
