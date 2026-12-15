package com.example.andromacs.feature.editor

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import com.example.andromacs.core.parser.OccurMatch
import com.example.andromacs.core.parser.SearchHighlightSpan
import com.example.andromacs.feature.buffer.BufferRegistry
import com.example.andromacs.feature.buffer.BufferView
import com.example.andromacs.feature.buffer.OccurSnapshot
import com.example.andromacs.feature.occur.OccurViewModel
import com.example.andromacs.ui.navigation.Screen
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertEquals
import org.junit.Test

/** T-388 AC-2: a real occur jump reveals its hidden target in the existing editor buffer. */
class EditorOccurNavigationProjectionTest : EditorRouteImeTestBase() {

    private val cleanFlags = "-UUU:----F1"
    private val source = "* Alpha\nbody alpha\n** Beta\nbody beta\n" +
        "* Gamma\nbody gamma one\nbody gamma two\n* Delta\nbody delta\n"

    private fun setOccurEditor(
        registry: BufferRegistry,
        target: MutableState<Int?>,
    ) {
        composeRule.setContent {
            AndromacsTheme {
                EditorRoute(
                    relativePath = "todo.org",
                    repository = FakeRouteRepository(source),
                    saveRepository = FakeRouteSaveRepository(),
                    initialStartLine = target.value,
                    bufferRegistry = registry,
                    onBack = {},
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty() &&
                registry.editor("todo.org") != null
        }
    }

    /** OccurViewModel → OccurNavigation → EditorRoute, the production jump path. */
    private fun jumpFromOccur(registry: BufferRegistry, target: MutableState<Int?>, line: Int) {
        val match = OccurMatch(
            line = line,
            text = source.lineSequence().elementAt(line),
            spans = listOf(SearchHighlightSpan(0, 4)),
        )
        registry.setOccur(
            OccurSnapshot(
                sourcePath = "todo.org",
                sourceView = BufferView.EDITOR,
                query = "body",
                matches = listOf(match),
                truncated = false,
            ),
        )
        val occur = OccurViewModel(registry)
        composeRule.runOnUiThread {
            occur.jumpTo(match) { screen ->
                target.value = (screen as Screen.Editor).initialStartLine
            }
        }
    }

    private fun sourceText(registry: BufferRegistry): String {
        val viewModel = checkNotNull(registry.editor("todo.org"))
        return (viewModel.state.value as EditorState.Loaded).buffer.editableText()
    }

    @Test
    fun occurTargetInsideAFold_revealsItAndMovesThePointWithoutAnEdit() {
        val registry = BufferRegistry()
        val target = mutableStateOf<Int?>(null)
        setOccurEditor(registry, target)
        emacsFocusAndHome()
        repeat(4) { pressKey(AndroidKeyEvent.KEYCODE_N, AndroidKeyEvent.META_CTRL_ON) } // * Gamma
        pressKey(AndroidKeyEvent.KEYCODE_TAB)
        waitText(
            "* Alpha\nbody alpha\n** Beta\nbody beta\n" +
                "* Gamma\n* Delta\nbody delta\n",
        )

        jumpFromOccur(registry, target, line = 5) // body gamma one

        waitText(source)
        assertEquals(TextRange(lineStart(5), lineStart(5)), editorSelection())
        assertEquals(source, sourceText(registry))
        assertFlags(cleanFlags)
        composeRule.onNodeWithTag("editor-undo").assertIsNotEnabled()
    }

    @Test
    fun occurTargetHiddenBySparse_addsOnlyTheTargetAndItsAncestors() {
        val registry = BufferRegistry()
        val target = mutableStateOf<Int?>(null)
        setOccurEditor(registry, target)
        runMx("org-match-sparse-tree")
        composeRule.onNodeWithTag("sparse-input").performTextInput("Beta")
        composeRule.onNodeWithTag("sparse-run").performClick()
        waitText("* Alpha\n** Beta\n")

        jumpFromOccur(registry, target, line = 5) // body gamma one

        waitText("* Alpha\n** Beta\n* Gamma\nbody gamma one\n")
        // Visible offsets: three retained headlines precede the target.
        assertEquals(TextRange(24, 24), editorSelection())
        assertEquals(source, sourceText(registry))
        assertFlags(cleanFlags)
        composeRule.onNodeWithTag("editor-undo").assertIsNotEnabled()
    }

    private fun lineStart(line: Int): Int =
        source.lineSequence().take(line).sumOf { it.length + 1 }
}
