package com.example.andromacs.feature.occur

import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.core.io.OrgFileSummary
import com.example.andromacs.core.parser.OccurMatch
import com.example.andromacs.core.parser.SearchHighlightSpan
import com.example.andromacs.feature.buffer.BufferEntry
import com.example.andromacs.feature.buffer.BufferListModel
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.buffer.BufferView
import com.example.andromacs.feature.buffer.OccurSnapshot
import com.example.andromacs.feature.files.FileDrawerContent
import com.example.andromacs.feature.files.FolderSetupState
import com.example.andromacs.feature.outline.OutlineDocumentRepository
import com.example.andromacs.feature.outline.OutlineLoadResult
import com.example.andromacs.ui.navigation.DrawerHost
import com.example.andromacs.ui.theme.AndromacsTheme
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Visual sanity captures of the occur UI (S-041 §7, T-239, docs/15 §Режимы
 * п.2): the REAL [OccurRoute]/[OccurRegexDialog] composables render on the
 * emulator in light and dark themes; full-screen PNGs (status bar included)
 * and a `uiautomator` hierarchy dump are written for the executor to READ
 * and to check that the new controls sit below the status bar.
 *
 * Artifacts (pulled by the executor, not committed):
 * /sdcard/Pictures/t239-{light,dark}-{occur,dialog}.png (MediaStore —
 * survives the post-run uninstall).
 */
@RunWith(AndroidJUnit4::class)
class OccurVisualTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private class RevisionRepository(private val revision: Long) : OutlineDocumentRepository {
        override suspend fun load(relativePath: String): OutlineLoadResult =
            error("not used by the visual capture")

        override suspend fun revision(relativePath: String): Long? = revision
    }

    private fun seedSnapshot(): OccurSnapshot = OccurSnapshot(
        sourcePath = "home.org",
        sourceView = BufferView.OUTLINE,
        query = "TODO .*проект",
        matches = listOf(
            OccurMatch(12, "* TODO Проект Alpha :работа:", listOf(SearchHighlightSpan(2, 6), SearchHighlightSpan(7, 13))),
            OccurMatch(48, "** TODO Проект Beta :дом:", listOf(SearchHighlightSpan(3, 7), SearchHighlightSpan(8, 14))),
            OccurMatch(103, "* TODO Проект Gamma :работа:", listOf(SearchHighlightSpan(2, 6), SearchHighlightSpan(7, 13))),
            OccurMatch(214, "заметка про TODO проект и сроки", listOf(SearchHighlightSpan(12, 16), SearchHighlightSpan(17, 22))),
            OccurMatch(300, "* TODO Проект Delta :учёба:", listOf(SearchHighlightSpan(2, 6), SearchHighlightSpan(7, 13))),
        ),
        truncated = true,
        sourceRevision = 5L,
    )

    private fun capture(name: String) {
        composeRule.waitForIdle()
        Thread.sleep(700)
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val bitmap = automation.takeScreenshot()
        val file = File(context.filesDir, "$name.png")
        FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        // Gradle UNINSTALLS the app after the connected run (filesDir dies
        // with it) — publish the PNG through MediaStore into Pictures, which
        // survives the uninstall and is pullable via adb.
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES)
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        requireNotNull(uri) { "MediaStore insert failed" }
        context.contentResolver.openOutputStream(uri)!!.use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
        // Below-status-bar check: [assertBelowStatusBar] for the screen
        // controls; the dialog is a separate window (testing-flaky п.18) —
        // its position is verified by reading the screenshot. A uiautomator
        // dump is deliberately NOT taken here: it refuses while the compose
        // test framework holds accessibility and disturbs the input state
        // of the classes running after this one (T-239 round-1 flake).
        assertTrue("screenshot must not be empty", file.length() > 0)
    }

    /** The control's absolute window bounds start below the status bar. */
    private fun assertBelowStatusBar(tag: String) {
        val resources = context.resources
        val statusBarId = resources.getIdentifier("status_bar_height", "dimen", "android")
        val statusBar = if (statusBarId > 0) resources.getDimensionPixelSize(statusBarId) else 0
        val bounds = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow
        assertTrue(
            "$tag must sit below the status bar: bounds=$bounds, statusBar=$statusBar",
            bounds.top >= statusBar,
        )
    }

    @Test
    fun occurScreen_light() {
        val registry = BufferRegistry()
        registry.setOccur(seedSnapshot())
        composeRule.setContent {
            AndromacsTheme(darkTheme = false) {
                OccurRoute(
                    registry = registry,
                    // Revision moved → the stale banner is part of the capture.
                    repository = RevisionRepository(6L),
                    onBack = {},
                    onJump = {},
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("occur-stale").fetchSemanticsNodes().isNotEmpty()
        }
        assertBelowStatusBar("occur-count")
        capture("t239-light-occur")
    }

    @Test
    fun occurScreen_dark() {
        val registry = BufferRegistry()
        registry.setOccur(seedSnapshot())
        composeRule.setContent {
            AndromacsTheme(darkTheme = true) {
                OccurRoute(
                    registry = registry,
                    repository = RevisionRepository(6L),
                    onBack = {},
                    onJump = {},
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("occur-stale").fetchSemanticsNodes().isNotEmpty()
        }
        assertBelowStatusBar("occur-count")
        capture("t239-dark-occur")
    }

    @Test
    fun regexDialog_light() {
        composeRule.setContent {
            AndromacsTheme(darkTheme = false) {
                OccurRegexDialog(
                    initialQuery = "TODO .*проект",
                    error = null,
                    canRun = true,
                    onRun = {},
                    onDismiss = {},
                )
            }
        }
        // No bounds assertion: the dialog is a SEPARATE window —
        // boundsInWindow is dialog-relative (testing-flaky п.18); the
        // screenshot read verifies the position below the status bar.
        capture("t239-light-dialog")
    }

    @Test
    fun regexDialog_dark_withInlineError() {
        composeRule.setContent {
            AndromacsTheme(darkTheme = true) {
                OccurRegexDialog(
                    initialQuery = "[unclosed",
                    error = "Unclosed character class near index 9",
                    canRun = true,
                    onRun = {},
                    onDismiss = {},
                )
            }
        }
        capture("t239-dark-dialog")
    }

    // ------------------------------------------------------------------
    // Паритет *Occur* (S-041 FR-O9 ред. M54 dogfood, T-242): FAB, правая
    // панель-меню и фильтр панели над обеими секциями — light/dark.
    // ------------------------------------------------------------------

    private fun seededRegistry(): BufferRegistry =
        BufferRegistry().apply { setOccur(seedSnapshot()) }

    @Test
    fun occurQuickPanel_light() {
        composeRule.setContent {
            AndromacsTheme(darkTheme = false) {
                OccurRoute(
                    registry = seededRegistry(),
                    repository = RevisionRepository(6L),
                    onBack = {},
                    onJump = {},
                    quickPanelOpen = true,
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("occur-quick-panel").fetchSemanticsNodes().isNotEmpty()
        }
        assertBelowStatusBar("occur-mx-fab")
        capture("t242-light-occur-quick")
    }

    @Test
    fun occurQuickPanel_dark() {
        composeRule.setContent {
            AndromacsTheme(darkTheme = true) {
                OccurRoute(
                    registry = seededRegistry(),
                    repository = RevisionRepository(6L),
                    onBack = {},
                    onJump = {},
                    quickPanelOpen = true,
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("occur-quick-panel").fetchSemanticsNodes().isNotEmpty()
        }
        capture("t242-dark-occur-quick")
    }

    private val drawerFiles = listOf(
        OrgFileSummary("home.org", "home.org", 1_000L, 1_000L),
        OrgFileSummary("projects/todo.org", "todo.org", 1_000L, 1_000L),
    )

    @Composable
    private fun DrawerCapture(dark: Boolean) {
        AndromacsTheme(darkTheme = dark) {
            DrawerHost(
                drawerState = rememberDrawerState(DrawerValue.Open),
                expanded = true,
                drawerContent = {
                    FileDrawerContent(
                        state = FolderSetupState.Loaded(folderUri = "content://test", files = drawerFiles),
                        currentPath = BufferListModel.OCCUR_PATH,
                        buffers = listOf(
                            BufferEntry(BufferListModel.OCCUR_PATH, BufferView.OUTLINE),
                            BufferEntry("home.org", BufferView.OUTLINE),
                        ),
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
                OccurRoute(
                    registry = seededRegistry(),
                    repository = RevisionRepository(6L),
                    onBack = {},
                    onJump = {},
                )
            }
        }
    }

    @Test
    fun drawerFilterAboveSections_light() {
        composeRule.setContent { DrawerCapture(dark = false) }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("drawer-buffers").fetchSemanticsNodes().isNotEmpty()
        }
        assertBelowStatusBar("drawer-filter")
        capture("t242-light-drawer-filter")
    }

    @Test
    fun drawerFilterAboveSections_dark() {
        composeRule.setContent { DrawerCapture(dark = true) }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("drawer-buffers").fetchSemanticsNodes().isNotEmpty()
        }
        capture("t242-dark-drawer-filter")
    }

    // ------------------------------------------------------------------
    // Поиск внутри *Occur* (S-041 FR-O10 ред. M54 dogfood-2, T-243): панель
    // под списком, двойная подсветка (occur + find + текущее), FAB не перекрыт.
    // ------------------------------------------------------------------

    @Composable
    private fun FindCapture(dark: Boolean) {
        // The quick-panel openness is hoisted (AppRoot pattern): wire the real
        // close callback so tapping «Найти» closes the menu, like in the app.
        var quickPanelOpen by remember { mutableStateOf(true) }
        // S-043 FR-5 (T-254): the find-panel openness is hoisted in AppRoot as
        // well. T-261: without the hoisted state the «Найти» tap hit the no-op
        // default (findPanelOpen=false/onOpenFindPanel={}) and the find bar
        // never appeared — the OccurScreenTest harness is the reference wiring.
        var findPanelOpen by remember { mutableStateOf(false) }
        AndromacsTheme(darkTheme = dark) {
            OccurRoute(
                registry = seededRegistry(),
                repository = RevisionRepository(6L),
                onBack = {},
                onJump = {},
                quickPanelOpen = quickPanelOpen,
                onOpenQuickPanel = { quickPanelOpen = true },
                onCloseQuickPanel = { quickPanelOpen = false },
                findPanelOpen = findPanelOpen,
                onOpenFindPanel = { findPanelOpen = true },
                onCloseFindPanel = { findPanelOpen = false },
            )
        }
    }

    private fun openFindAndType() {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("occur-quick-panel").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("outline-quick-item-isearch-forward", useUnmergedTree = true)
            .performClick()
        // The menu slides out (~250 ms) — capture only after it is gone.
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("occur-quick-panel").fetchSemanticsNodes().isEmpty()
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("occur-find-bar").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("occur-find-input").performClick()
        composeRule.onNodeWithTag("occur-find-input").performTextInput("проект")
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("occur-find-count").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        // ‹ wraps cyclically to the LAST match (row 301, the visible bottom of
        // the seeded list) so the capture shows all THREE layers at once:
        // occur (primaryContainer), find (secondary), current (tertiaryContainer).
        composeRule.onNodeWithTag("occur-find-prev").performClick()
        composeRule.waitForIdle()
        // FR-O10/S-038 FR-F1: the FAB overlay of the list area stays ABOVE the
        // find panel (bounds check instead of a uiautomator dump — п.19).
        val bar = composeRule.onNodeWithTag("occur-find-bar").fetchSemanticsNode().boundsInWindow
        val fab = composeRule.onNodeWithTag("occur-mx-fab").fetchSemanticsNode().boundsInWindow
        assertTrue("FAB must not be covered: fab=$fab bar=$bar", fab.bottom <= bar.top + 1f)
    }

    @Test
    fun occurFindPanel_light() {
        composeRule.setContent { FindCapture(dark = false) }
        openFindAndType()
        capture("t243-light-occur-find")
    }

    @Test
    fun occurFindPanel_dark() {
        composeRule.setContent { FindCapture(dark = true) }
        openFindAndType()
        capture("t243-dark-occur-find")
    }
}