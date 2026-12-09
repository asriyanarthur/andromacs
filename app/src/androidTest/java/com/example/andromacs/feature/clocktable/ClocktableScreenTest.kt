package com.example.andromacs.feature.clocktable

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.ui.edit.KillRing
import com.example.andromacs.ui.keys.performKeyInput
import com.example.andromacs.ui.keys.singleVerticalScrollValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.R
import com.example.andromacs.core.parser.OrgParseConfig
import com.example.andromacs.core.parser.RustOrgParserEngine
import com.example.andromacs.feature.buffer.BufferListModel
import com.example.andromacs.feature.buffer.BufferNavigation
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.buffer.BufferView
import com.example.andromacs.feature.buffer.ClocktableSnapshot
import com.example.andromacs.feature.files.FileDrawerContent
import com.example.andromacs.feature.files.FolderSetupState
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
import com.example.andromacs.ui.theme.AndromacsTheme
import kotlin.math.abs
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented `*Clocktable*` flows (S-045 FR-C2.2, T-258): the read-only
 * report render (monospace table + scope/block subtitle + truncation note),
 * the unavailable state after kill/process death, the M-x palette
 * (kill/list/switch + re-run) and the drawer life of the special slot.
 *
 * The harness wires the REAL components like AppRoot (registration on top
 * change, [BufferNavigation] rules, the single [NavigationBackHandler]);
 * only the folder mirror is fake — no user files are touched.
 */
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ClocktableScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private class FakeOutlineRepository(private val text: String) : OutlineDocumentRepository {
        override suspend fun load(relativePath: String): OutlineLoadResult =
            OutlineLoadResult.Loaded(
                document = RustOrgParserEngine.parseText(text, relativePath, OrgParseConfig.DEFAULT),
                rawText = text,
            )

        override suspend fun revision(relativePath: String): Long? = 5L
    }

    private val outlineRepository = FakeOutlineRepository("* Top\ntop body\n")
    private val session = NarrowingSession()
    private val registry = BufferRegistry(session)
    private var navStateRef: NavState? = null
    private var rerunCalls = 0

    private val report = ClocktableSnapshot(
        scope = "home.org",
        block = "today",
        table = "Daily report: [2026-11-24 Tue]\n| File | Headline | Time |\n| ALL *Total time* | *2:30* |\n",
    )

    // S-049 FR-4: test hooks for the global commands of *Clocktable*.
    private var captureClicks = 0
    private var agendaClicks = 0
    private var projectRegex: Boolean? = null

    @Composable
    private fun Harness(initial: NavState) {
        var navState by remember { mutableStateOf(initial) }
        navStateRef = navState
        val drawerState = rememberDrawerState(DrawerValue.Closed)
        val scope = rememberCoroutineScope()
        val bufferState by registry.state.collectAsState()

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

        NavigationBackHandler(
            navState = navState,
            signals = BackSignals(
                drawerOpen = drawerState.targetValue == DrawerValue.Open,
            ),
            onCloseDrawer = closeDrawer,
            onHandledByScreen = {},
            onPop = { navState = navState.pop() },
        )

        DrawerHost(
            drawerState = drawerState,
            expanded = false,
            drawerContent = {
                FileDrawerContent(
                    state = FolderSetupState.Loaded(folderUri = "content://test", files = emptyList()),
                    currentPath = when (top) {
                        is Screen.Occur -> BufferListModel.OCCUR_PATH
                        is Screen.Clocktable -> BufferListModel.CLOCKTABLE_PATH
                        else -> currentFilePath
                    },
                    buffers = bufferState.entries,
                    dirtyPaths = bufferState.dirtyPaths,
                    onBufferClick = { path ->
                        closeDrawer()
                        val entry = registry.state.value.entries.firstOrNull { it.path == path }
                        if (entry != null) {
                            navState = BufferNavigation.switchTo(navState, entry)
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
                    modifier = Modifier.fillMaxSize().testTag("agenda-screen"),
                ) { Text("agenda") }
                is Screen.Outline -> OutlineRoute(
                    relativePath = screen.path,
                    repository = outlineRepository,
                    narrowingSession = session,
                    bufferRegistry = registry,
                    onBack = { navState = navState.pop() },
                    onEdit = { navState = navState.push(Screen.Editor(screen.path)) },
                )
                Screen.Clocktable -> ClocktableRoute(
                    registry = registry,
                    onBack = { navState = navState.pop() },
                    onOpenDrawer = openDrawer,
                    onSwitchToBuffer = {},
                    onKillBuffer = { killBuffer(BufferListModel.CLOCKTABLE_PATH) },
                    onRerun = { rerunCalls++ },
                    // S-049 FR-4: same callbacks AppRoot wires.
                    onOpenCapture = { captureClicks += 1 },
                    onOpenAgenda = { agendaClicks += 1 },
                    onProjectReplace = { regex -> projectRegex = regex },
                )
                else -> Text("unsupported screen")
            }
        }
    }

    private fun setHarness(
        initial: NavState = NavState.of(Screen.Agenda)
            .push(Screen.Outline("home.org"))
            .push(Screen.Clocktable),
        snapshot: ClocktableSnapshot? = report,
    ) {
        captureClicks = 0
        agendaClicks = 0
        projectRegex = null
        registry.setClocktable(snapshot)
        composeRule.setContent { AndromacsTheme { Harness(initial) } }
        composeRule.waitForIdle()
    }

    private fun waitTable() {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("clocktable-table").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun openPalette() {
        composeRule.onNodeWithTag("clocktable-mx-fab").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("mx-sheet").fetchSemanticsNodes().isNotEmpty()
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
    fun report_showsTheTableAndTheScopeBlockSubtitle() {
        setHarness()
        waitTable()

        composeRule.onNodeWithTag("clocktable-table")
            .assertTextContains("*2:30*", substring = true)
        composeRule.onNodeWithTag("clocktable-table")
            .assertTextContains("Daily report:", substring = true)
        composeRule.onNodeWithTag("clocktable-subtitle").assertTextContains(
            context.getString(R.string.clocktable_subtitle, "home.org",
                context.getString(R.string.clocktable_block_today)),
        )
        composeRule.onNodeWithTag("clocktable-truncated").assertDoesNotExist()
    }

    @Test
    fun truncatedReport_showsTheNote() {
        setHarness(snapshot = report.copy(truncated = true))
        waitTable()

        composeRule.onNodeWithTag("clocktable-truncated").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.clocktable_truncated))
            .assertIsDisplayed()
    }

    @Test
    fun allScope_showsTheMirrorSubtitle() {
        setHarness(snapshot = report.copy(scope = "all", block = "thisweek"))
        waitTable()

        composeRule.onNodeWithTag("clocktable-subtitle").assertTextContains(
            context.getString(
                R.string.clocktable_subtitle,
                context.getString(R.string.clocktable_scope_all),
                context.getString(R.string.clocktable_block_week),
            ),
        )
    }

    @Test
    fun emptySlot_showsUnavailableWithoutCrash() {
        // The stack restores with Screen.Clocktable on top, but the slot is
        // empty (kill/process death — the report is never persisted).
        setHarness(snapshot = null)

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("clocktable-unavailable")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("clocktable-unavailable").assertIsDisplayed()
        assertNull(registry.clocktable.value)
    }

    @Test
    fun palette_hasTheClocktableBufferCore() {
        setHarness()
        waitTable()

        openPalette()
        composeRule.onNodeWithTag("mx-item-kill-buffer", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-list-buffers", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-org-clocktable", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-switch-to-buffer", useUnmergedTree = true).assertIsDisplayed()
        // S-052: isearch теперь применим к отчёту; строчные — нет.
        composeRule.onNodeWithTag("mx-item-isearch-forward", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-org-todo").assertDoesNotExist()
    }

    @Test
    fun mxIsearch_opensFindPanelOverReport() {
        // S-052: isearch-forward в *Clocktable* — панель, счётчик, закрытие.
        setHarness()
        waitTable()

        openPalette()
        composeRule.onNodeWithTag("mx-input").performTextInput("isearch")
        composeRule.onNodeWithTag("mx-item-isearch-forward", useUnmergedTree = true)
            .performClick()
        composeRule.onNodeWithTag("clocktable-find-panel").assertIsDisplayed()
        // S-052 FR-4: the counter is hidden while the query is empty.
        composeRule.onNodeWithTag("clocktable-find-count").assertDoesNotExist()

        composeRule.onNodeWithTag("clocktable-find-input").performTextInput("Daily")
        composeRule.onNodeWithTag("clocktable-find-count").assertTextContains("1/1")
        composeRule.onNodeWithTag("clocktable-find-close").performClick()
        composeRule.onNodeWithTag("clocktable-find-panel").assertDoesNotExist()
    }

    @Test
    fun mxIsearch_navigatesMatchesWithWrapAround() {
        // S-052 §14 TC-4: ‹ › switch the current match and wrap around.
        setHarness(snapshot = report.copy(table = "alpha beta alpha\n"))
        waitTable()

        openPalette()
        composeRule.onNodeWithTag("mx-input").performTextInput("isearch")
        composeRule.onNodeWithTag("mx-item-isearch-forward", useUnmergedTree = true)
            .performClick()
        composeRule.onNodeWithTag("clocktable-find-input").performTextInput("alpha")
        composeRule.onNodeWithTag("clocktable-find-count").assertTextContains("1/2")

        composeRule.onNodeWithTag("clocktable-find-next").performClick()
        composeRule.onNodeWithTag("clocktable-find-count").assertTextContains("2/2")
        composeRule.onNodeWithTag("clocktable-find-next").performClick()
        composeRule.onNodeWithTag("clocktable-find-count").assertTextContains("1/2")
        composeRule.onNodeWithTag("clocktable-find-prev").performClick()
        composeRule.onNodeWithTag("clocktable-find-count").assertTextContains("2/2")
    }

    @Test
    fun palette_showsAndDispatchesTheS049GlobalCommands() {
        setHarness()
        waitTable()

        openPalette()
        // S-049 FR-4: capture / agenda / project pair.
        composeRule.onNodeWithTag("mx-item-org-capture", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-org-agenda-list", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-project-replace", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-project-query-replace-regexp", useUnmergedTree = true)
            .assertIsDisplayed()

        composeRule.onNodeWithTag("mx-item-org-capture", useUnmergedTree = true).performClick()
        assertEquals(1, captureClicks)

        openPalette()
        composeRule.onNodeWithTag("mx-item-org-agenda-list", useUnmergedTree = true)
            .performClick()
        assertEquals(1, agendaClicks)

        openPalette()
        composeRule.onNodeWithTag("mx-item-project-query-replace-regexp", useUnmergedTree = true)
            .performClick()
        assertEquals(true, projectRegex)

        openPalette()
        composeRule.onNodeWithTag("mx-item-project-replace", useUnmergedTree = true)
            .performClick()
        assertEquals(false, projectRegex)
    }

    @Test
    fun mxKillBuffer_killsTheSlotAndPopsToTheSource() {
        setHarness()
        waitTable()

        openPalette()
        composeRule.onNodeWithTag("mx-item-kill-buffer", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()

        assertNull(registry.clocktable.value)
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("outline-row-0").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(navStateRef?.stack?.none { it is Screen.Clocktable } == true)
    }

    @Test
    fun mxRerun_opensTheSessionDialogCallback() {
        setHarness()
        waitTable()

        openPalette()
        composeRule.onNodeWithTag("mx-item-org-clocktable", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()

        // The AppRoot dispatcher opens the hoisted dialog; the report stays
        // until a new run replaces it (US-88).
        assertEquals(1, rerunCalls)
        assertEquals(report, registry.clocktable.value)
    }

    @Test
    fun closeIcon_popsToTheSourceScreen() {
        setHarness()
        waitTable()

        composeRule.onNodeWithTag("clocktable-close").performClick()
        composeRule.waitForIdle()

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("outline-row-0").fetchSemanticsNodes().isNotEmpty()
        }
        // The slot survives the screen close (the buffer stays in the MRU).
        assertEquals(report, registry.clocktable.value)
    }

    @Test
    fun hamburger_opensTheDrawer_clocktableRowIsCurrent() {
        setHarness()
        waitTable()

        composeRule.onNodeWithTag("drawer-open").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("drawer-buffers").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("drawer-buffer:${BufferListModel.CLOCKTABLE_PATH}")
            .assertIsSelected()
    }

    @Test
    fun drawerKill_removesTheRowAndTheSnapshot() {
        setHarness()
        waitTable()

        composeRule.onNodeWithTag("drawer-open").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("drawer-buffers").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(
            "drawer-buffer-kill:${BufferListModel.CLOCKTABLE_PATH}",
            useUnmergedTree = true,
        ).performClick()
        composeRule.waitForIdle()

        assertNull(registry.clocktable.value)
        composeRule.onNodeWithTag("drawer-buffer:${BufferListModel.CLOCKTABLE_PATH}")
            .assertDoesNotExist()
    }

    // ------------------------------------------------------------------
    // S-058 FR-3 (T-311): C-v/M-v — страницы отчёта
    // ------------------------------------------------------------------

    @Test
    fun ctrlV_scrollsTheReportPage_altVBack_clampsAtBothEnds() {
        // Отчёт на 80 строк — текст в несколько экранов.
        val longReport = buildString {
            append("Daily report: [2026-11-24 Tue]\n")
            repeat(80) { append("| file$it.org | Headline $it | 0:30 |\n") }
        }
        composeRule.setContent {
            AndromacsTheme {
                ClocktableScreen(
                    snapshot = ClocktableSnapshot(scope = "home.org", block = "today", table = longReport),
                    onClose = {},
                )
            }
        }
        waitTable()
        composeRule.waitForIdle()
        fun scroll() = composeRule.singleVerticalScrollValue()
        assertEquals("отчёт в начале", 0f, scroll(), 0.001f)

        performKeyInput(KeyCode.V, ctrl = true)
        composeRule.waitForIdle()
        val afterFirst = scroll()
        assertTrue("C-v листает вниз: $afterFirst", afterFirst > 0.5f)

        performKeyInput(KeyCode.V, alt = true)
        composeRule.waitForIdle()
        assertTrue("M-v возвращает к началу (клампинг сверху)", scroll() < 0.01f)

        repeat(20) {
            performKeyInput(KeyCode.V, ctrl = true)
            composeRule.waitForIdle()
        }
        val end = scroll()
        assertTrue("страницы доходят до конца отчёта: $end (после первой страницы $afterFirst)", end > afterFirst)
        performKeyInput(KeyCode.V, ctrl = true)
        composeRule.waitForIdle()
        val beyond = scroll()
        assertTrue("за последней строкей отчёт не едет: $end → $beyond", abs(end - beyond) < 0.5f)

        performKeyInput(KeyCode.V, alt = true)
        composeRule.waitForIdle()
        assertTrue("M-v с конца листает вверх: $end → ${scroll()}", scroll() < end)
    }
    @Test
    fun ctrlS_opensTheFindPanel_ctrlGCloses() {
        // S-058 FR-5 (T-312): C-s открывает панель поиска отчёта, C-g закрывает.
        composeRule.setContent {
            AndromacsTheme {
                ClocktableScreen(snapshot = report, onClose = {})
            }
        }
        waitTable()
        performKeyInput(KeyCode.S, ctrl = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("clocktable-find-panel").assertIsDisplayed()
        composeRule.onNodeWithTag("clocktable-find-input").performTextInput("Headline")
        composeRule.onNodeWithTag("clocktable-find-count").assertTextEquals("1/1")
        composeRule.onNodeWithTag("clocktable-find-input").performKeyInput {
            keyDown(Key.CtrlLeft)
            keyDown(Key.G)
            keyUp(Key.G)
            keyUp(Key.CtrlLeft)
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("clocktable-find-panel").fetchSemanticsNodes().apply {
            assertTrue("C-g закрывает панель", isEmpty())
        }
    }

    // ------------------------------------------------------------------
    // T-333 (dogfood T-331 п.3): reveal текущего вхождения isearch
    // ------------------------------------------------------------------

    /**
     * Доля вертикального скролла отчёта (0 — верх, 1 — низ); ось может
     * публиковаться пикселями или нормализованной — делим на max сами.
     */
    private fun ComposeContentTestRule.scrollFraction(): Float {
        val axis = onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange),
                useUnmergedTree = true,
            )
            .fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]
        val max = axis.maxValue()
        return if (max > 0f) axis.value() / max else 0f
    }

    @Test
    fun isearchReveal_scrollsToAMatchBelowTheFold() {
        // Вхождение на ~71-й строке из 82 — за первым экраном: отчёт
        // обязан прокрутиться к нему (раньше подсветка могла оставаться
        // за клавиатурой/за краем экрана — скролла не было вовсе).
        val longReport = buildString {
            append("Daily report: [2026-11-24 Tue]\n")
            repeat(80) { append("| file$it.org | Headline $it | 0:30 |\n") }
        }
        composeRule.setContent {
            AndromacsTheme {
                ClocktableScreen(
                    snapshot = ClocktableSnapshot(scope = "home.org", block = "today", table = longReport),
                    onClose = {},
                )
            }
        }
        waitTable()
        composeRule.waitForIdle()
        assertEquals("отчёт в начале", 0f, composeRule.scrollFraction(), 0.001f)

        performKeyInput(KeyCode.S, ctrl = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("clocktable-find-input").performTextInput("Headline 70")
        composeRule.onNodeWithTag("clocktable-find-count").assertTextEquals("1/1")
        composeRule.waitUntil(5_000) {
            composeRule.scrollFraction() > 0.3f
        }
    }

    @Test
    fun isearchReveal_cyclingKeepsEveryCurrentMatchVisible() {
        // Вхождения далеко друг от друга: верхнее видно без скролла (ручной
        // скролл не сбивается), › — reveal к нижнему, ‹ — обратно к верхнему.
        val table = buildString {
            append("alpha top\n")
            repeat(80) { append("| file$it.org | Headline $it | 0:30 |\n") }
            append("alpha bottom\n")
        }
        composeRule.setContent {
            AndromacsTheme {
                ClocktableScreen(
                    snapshot = ClocktableSnapshot(scope = "home.org", block = "today", table = table),
                    onClose = {},
                )
            }
        }
        waitTable()
        composeRule.waitForIdle()
        fun scroll() = composeRule.scrollFraction()

        performKeyInput(KeyCode.S, ctrl = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("clocktable-find-input").performTextInput("alpha")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("clocktable-find-count").assertTextEquals("1/2")
        assertTrue("верхнее вхождение видно без скролла: ${scroll()}", scroll() < 0.02f)

        composeRule.onNodeWithTag("clocktable-find-next").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("clocktable-find-count").assertTextEquals("2/2")
        composeRule.waitUntil(5_000) { scroll() > 0.5f }

        composeRule.onNodeWithTag("clocktable-find-prev").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("clocktable-find-count").assertTextEquals("1/2")
        // Reveal к верхнему вхождению оставляет ~16dp-отступ сверху — доля
        // близка к нулю, а не равна ему.
        composeRule.waitUntil(5_000) { scroll() < 0.08f }
    }

    @Test
    fun isearchReveal_openPanel_manualScrollAndPages_notSnappedBack() {
        // D-2 ревью круга 3: панель открыта + матч вне экрана — ручной скролл
        // и страницы C-v не перетягиваются reveal-эффектом (скролл — не ключ
        // эффекта, матч не трогали — no-op). Регрессия: добавление
        // `tableScroll.value` в ключи эффекта уронит оба ассерта.
        val table = buildString {
            append("alpha top\n")
            repeat(80) { append("| file$it.org | Headline $it | 0:30 |\n") }
            append("alpha bottom\n")
        }
        composeRule.setContent {
            AndromacsTheme {
                ClocktableScreen(
                    snapshot = ClocktableSnapshot(scope = "home.org", block = "today", table = table),
                    onClose = {},
                )
            }
        }
        waitTable()
        composeRule.waitForIdle()

        performKeyInput(KeyCode.S, ctrl = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("clocktable-find-input").performTextInput("alpha bottom")
        composeRule.onNodeWithTag("clocktable-find-count").assertTextEquals("1/1")
        composeRule.waitUntil(5_000) { composeRule.scrollFraction() > 0.5f }

        // Ручной скролл к верху: reveal не тянет обратно к матчу.
        repeat(6) {
            composeRule.onNodeWithTag("clocktable-table").performTouchInput { swipeDown() }
        }
        composeRule.waitForIdle()
        composeRule.waitUntil(5_000) { composeRule.scrollFraction() < 0.1f }
        assertTrue(
            "reveal не перетягивает ручной скролл: ${composeRule.scrollFraction()}",
            composeRule.scrollFraction() < 0.1f,
        )

        // C-v от ручной позиции: страница уходит вниз, матч не притягивается.
        performKeyInput(KeyCode.V, ctrl = true)
        composeRule.waitForIdle()
        val afterPage = composeRule.scrollFraction()
        assertTrue("C-v листает от ручной позиции: $afterPage", afterPage > 0.1f)
        composeRule.waitForIdle()
        assertTrue(
            "после C-v reveal не вернул скролл к матчу: ${composeRule.scrollFraction()}",
            composeRule.scrollFraction() > 0.1f,
        )
    }

    // ------------------------------------------------------------------
    // S-061 (T-353): буферная модель — point/mark, скролл к point, тап
    // ------------------------------------------------------------------

    private fun longReport() = buildString {
        append("Daily report: [2026-11-24 Tue]\n")
        repeat(80) { append("| file$it.org | Headline $it | 0:30 |\n") }
    }

    @Test
    fun motionEnd_scrollsToPointBelowTheFold_andBack() {
        // TC-5 (S-061 FR-5): скролл к point по высоте строки — M-> уводит
        // point в конец отчёта, окно обязано прокрутиться к нему.
        composeRule.setContent {
            AndromacsTheme {
                ClocktableScreen(
                    snapshot = ClocktableSnapshot(scope = "home.org", block = "today", table = longReport()),
                    onClose = {},
                )
            }
        }
        waitTable()
        composeRule.waitForIdle()
        assertEquals("отчёт в начале", 0f, composeRule.scrollFraction(), 0.001f)

        performKeyInput(KeyCode.PERIOD, alt = true, shift = true)
        composeRule.waitUntil(5_000) { composeRule.scrollFraction() > 0.5f }

        performKeyInput(KeyCode.COMMA, alt = true, shift = true)
        composeRule.waitUntil(5_000) { composeRule.scrollFraction() < 0.05f }
    }

    @Test
    fun nextLine_scrollsTheReportStepwise() {
        composeRule.setContent {
            AndromacsTheme {
                ClocktableScreen(
                    snapshot = ClocktableSnapshot(scope = "home.org", block = "today", table = longReport()),
                    onClose = {},
                )
            }
        }
        waitTable()
        composeRule.waitForIdle()
        assertEquals(0f, composeRule.scrollFraction(), 0.001f)
        // 40×C-n — point ниже первого экрана: скролл следует за point.
        repeat(40) { performKeyInput(KeyCode.N, ctrl = true) }
        composeRule.waitUntil(5_000) { composeRule.scrollFraction() > 0.1f }
    }

    @Test
    fun tap_placesPoint_markRegionCopyPutsTheLineInTheSharedKillRing() {
        val ring = KillRing()
        composeRule.setContent {
            AndromacsTheme {
                ClocktableScreen(snapshot = report, onClose = {}, killRing = ring)
            }
        }
        waitTable()
        composeRule.waitForIdle()

        // Тап в начало текста ставит point=0 (S-061 FR-4); C-SPC + C-e —
        // регион первой строки; баннер показывает СИМВОЛЫ.
        // Доказательство постановки point тапом: уводим point C-f-ами, тап
        // возвращает его в 0 — иначе регион был бы короче первой строки.
        repeat(5) { performKeyInput(KeyCode.F, ctrl = true) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("clocktable-table").performTouchInput {
            click(Offset(1f, 1f))
        }
        composeRule.waitForIdle()
        performKeyInput(KeyCode.SPACE, ctrl = true)
        performKeyInput(KeyCode.E, ctrl = true)
        composeRule.waitForIdle()
        val firstLine = report.table.lines()[0]
        composeRule.onNodeWithTag("clocktable-mark-modeline").assertIsDisplayed()
        composeRule.onNodeWithTag("clocktable-mark-modeline")
            .assertTextContains(firstLine.length.toString(), substring = true)
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        // Копия — во внедряемый ring (урок T-315 ч.2), mark снят.
        composeRule.runOnIdle { assertEquals(firstLine, ring.head()) }
        composeRule.onNodeWithTag("clocktable-mark-modeline").assertDoesNotExist()
    }

    @Test
    fun noMark_mwShowsTheBanner() {
        composeRule.setContent {
            AndromacsTheme { ClocktableScreen(snapshot = report, onClose = {}) }
        }
        waitTable()
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("clocktable-no-mark").assertIsDisplayed()
    }

    @Test
    fun leadingBlankLine_motionsAndCopyWorkFromTheReportLine() {
        // Реальный org-clocktable начинает таблицу с `\n` (проверено visual
        // sanity T-353): строка 0 буфера пустая, point=0 на ней, C-e инертен
        // (Emacs). C-n уводит на строку отчёта — движения/регион/копия работают.
        val ring = KillRing()
        composeRule.setContent {
            AndromacsTheme {
                ClocktableScreen(
                    snapshot = ClocktableSnapshot(
                        scope = "home.org",
                        block = "today",
                        table = "\n" + report.table,
                    ),
                    onClose = {},
                    killRing = ring,
                )
            }
        }
        waitTable()
        performKeyInput(KeyCode.N, ctrl = true)
        performKeyInput(KeyCode.SPACE, ctrl = true)
        performKeyInput(KeyCode.E, ctrl = true)
        composeRule.waitForIdle()
        val firstLine = report.table.lines()[0]
        composeRule.onNodeWithTag("clocktable-mark-modeline")
            .assertTextContains(firstLine.length.toString(), substring = true)
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals(firstLine, ring.head()) }
    }

    @Test
    fun emptyRegion_mwIsNoOp() {
        // S-059 §8: mark == point — M-w no-op (копии нет, баннер).
        val ring = KillRing()
        composeRule.setContent {
            AndromacsTheme { ClocktableScreen(snapshot = report, onClose = {}, killRing = ring) }
        }
        waitTable()
        performKeyInput(KeyCode.SPACE, ctrl = true)
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("clocktable-no-mark").assertIsDisplayed()
        composeRule.runOnIdle { assertNull(ring.head()) }
    }

    @Test
    fun blankTable_markIsInert_emptyBuffer() {
        // Ревью D-5 (S-061 §8): blank-таблица — пустой буфер: mark не ставится,
        // движения inert, M-w — баннер без копии.
        val ring = KillRing()
        composeRule.setContent {
            AndromacsTheme {
                ClocktableScreen(
                    snapshot = ClocktableSnapshot(scope = "home.org", block = "today", table = ""),
                    onClose = {},
                    killRing = ring,
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("clocktable-empty").assertIsDisplayed()
        performKeyInput(KeyCode.SPACE, ctrl = true)
        performKeyInput(KeyCode.N, ctrl = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("clocktable-mark-modeline").assertDoesNotExist()
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("clocktable-no-mark").assertIsDisplayed()
        composeRule.runOnIdle { assertNull(ring.head()) }
    }

    @Test
    fun pageClamp_pointFollowsFullyVisibleLines() {
        // Ревью D-6: M-v с конца клампит point к последней ЦЕЛИКОМ видимой
        // строке (начало строки) — страж через копию строки после M-v.
        val ring = KillRing()
        composeRule.setContent {
            AndromacsTheme {
                ClocktableScreen(
                    snapshot = ClocktableSnapshot(scope = "home.org", block = "today", table = longReport()),
                    onClose = {},
                    killRing = ring,
                )
            }
        }
        waitTable()
        performKeyInput(KeyCode.PERIOD, alt = true, shift = true)
        composeRule.waitUntil(5_000) { composeRule.scrollFraction() > 0.5f }
        repeat(2) { performKeyInput(KeyCode.V, alt = true) }
        composeRule.waitForIdle()
        performKeyInput(KeyCode.SPACE, ctrl = true)
        performKeyInput(KeyCode.E, ctrl = true)
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            val copied = ring.head()
            assertTrue(
                "кламп M-v к целиком видимой строке: $copied",
                copied != null && copied.startsWith("| file") &&
                    copied != "| file79.org | Headline 79 | 0:30 |",
            )
        }
    }

    @Test
    fun reverseRegionCopy_leavesPointAtCopyEnd() {
        // Ревью D-6: зеркало occur reverseRegionCopy для отчёта.
        val ring = KillRing()
        composeRule.setContent {
            AndromacsTheme { ClocktableScreen(snapshot = report, onClose = {}, killRing = ring) }
        }
        waitTable()
        repeat(6) { performKeyInput(KeyCode.F, ctrl = true) }
        performKeyInput(KeyCode.SPACE, ctrl = true)
        repeat(6) { performKeyInput(KeyCode.B, ctrl = true) }
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals("Daily ", ring.head()) }
        // point = конец копии (6): следующий символ — «r» («Daily report…»).
        performKeyInput(KeyCode.SPACE, ctrl = true)
        performKeyInput(KeyCode.F, ctrl = true)
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals("r", ring.head()) }
    }
}
