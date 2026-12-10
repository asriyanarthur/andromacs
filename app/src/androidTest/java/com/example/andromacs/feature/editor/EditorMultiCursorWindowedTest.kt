package com.example.andromacs.feature.editor

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.core.parser.OutlineFocus
import com.example.andromacs.feature.outline.NarrowingSession
import com.example.andromacs.ui.keys.performKeyInput
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * AC-3 (S-064 FR-2/FR-9, M-5 ревью; T-364): оконный режим и narrowing —
 * курсоры вне окна получают правки, окно следует за master, границы
 * edit-window/narrowing и байты вне правок корректны после fan-out;
 * поиск/правки ограничены доступной частью буфера.
 *
 * Проверка байтов — через сохраняющий репозиторий (save run-once, режим жив):
 * точное сравнение полного текста ловит порчу байтов вне правок и неверные
 * границы окна (мутационный контроль).
 */
@RunWith(AndroidJUnit4::class)
class EditorMultiCursorWindowedTest : EditorScreenTestBase() {

    private class CapturingSaveRepository : EditorSaveRepository {
        var lastBytes: ByteArray? = null
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome {
            lastBytes = bytes
            return SaveOutcome.Saved(
                SaveSuccess(relativePath, FileFingerprint.of(bytes), revision = 6L, usedFallback = false),
            )
        }
    }

    /** 900 строк × 177 байт = 159 300 > 150 KiB → оконный режим. */
    private fun bigText(lines: Int): String =
        (0 until lines).joinToString("") { "line %04d token %s\n".format(it, "x".repeat(160)) }

    private fun setBigContent(
        text: String,
        save: CapturingSaveRepository,
        initialStartLine: Int? = null,
        session: NarrowingSession = NarrowingSession(),
    ) {
        composeRule.setContent {
            AndromacsTheme {
                EditorRoute(
                    relativePath = "todo.org",
                    repository = FakeRouteRepository(text),
                    saveRepository = save,
                    onBack = {},
                    initialStartLine = initialStartLine,
                    narrowingSession = session,
                )
            }
        }
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun savedText(save: CapturingSaveRepository): String {
        composeRule.onNodeWithTag("editor-save").performClick()
        composeRule.waitUntil(5000) { save.lastBytes != null }
        return String(save.lastBytes!!, Charsets.UTF_8)
    }

    /** Регион "token" первой строки: M-f×2, C-f, C-SPC, M-f. */
    private fun selectFirstToken() {
        performKeyInput(KeyCode.F, alt = true)
        performKeyInput(KeyCode.F, alt = true)
        performKeyInput(KeyCode.F, ctrl = true)
        performKeyInput(KeyCode.SPACE, ctrl = true)
        performKeyInput(KeyCode.F, alt = true)
        composeRule.waitForIdle()
    }

    @Test
    fun cursorsOutsideWindow_receiveEdits_windowFollowsMaster_bytesPreserved() {
        val save = CapturingSaveRepository()
        setBigContent(bigText(900), save)
        emacsFocusAndHome()
        selectFirstToken()
        performKeyInput(KeyCode.C, ctrl = true)
        performKeyInput(KeyCode.COMMA, ctrl = true, shift = true) // mark-all
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-mc-modeline").assertTextContains("mc:900")

        // Набор заменяет "token" на ВСЕХ 900 курсорах (вне окна тоже).
        composeRule.onNodeWithTag("editor-text").performTextInput("Z")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("line 0000 Z", substring = true)

        val expected = (0 until 900).joinToString("") {
            "line %04d Z %s\n".format(it, "x".repeat(160))
        }
        assertEquals("байты вне правок сохранены, правки достигли курсоров вне окна", expected, savedText(save))
        // save — run-once, режим жив.
        composeRule.onNodeWithTag("editor-mc-modeline").assertTextContains("mc:900")

        // C-j: newline на всех курсорах — число строк удваивается, границы
        // окна/сужения пересчитываются (M-5), окно следует за master. Point
        // после "Z" (перед пробелом): x-хвост уходит на новую строку с пробелом.
        performKeyInput(KeyCode.J, ctrl = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("line 0000 Z", substring = true)
        val expected2 = (0 until 900).joinToString("") {
            "line %04d Z\n %s\n".format(it, "x".repeat(160))
        }
        save.lastBytes = null
        assertEquals("границы окна корректны после правок вне окна", expected2, savedText(save))

        // M-> (run-once): master в конец буфера — окно следует за ним.
        performKeyInput(KeyCode.PERIOD, alt = true, shift = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("line 0899 Z", substring = true)
    }

    @Test
    fun narrowed_markAllAndEditsAreBoundedByTheAccessiblePart() {
        // Поддерево [100,160): 59 листьев с "token"; хвост (4000 строк) тоже
        // содержит "token" — маркировка/правки НЕ должны выходить за narrowing
        // (FR-9), байты вне сужения сохраняются.
        val subLine = 100
        val text = buildString {
            for (i in 0 until subLine) append("* filler %04d %s\n".format(i, "x".repeat(30)))
            append("** Sub $subLine\n")
            for (j in 1 until 60) append("*** leaf $j token %s\n".format("y".repeat(20)))
            for (i in 0 until 4000) append("* tail %04d token %s\n".format(i, "x".repeat(30)))
        }
        val session = NarrowingSession().apply {
            setFocus(
                "todo.org",
                OutlineFocus(title = "Sub $subLine", level = 2, startLine = subLine),
                IntRange(subLine, subLine + 59),
            )
        }
        val save = CapturingSaveRepository()
        setBigContent(text, save, initialStartLine = subLine, session = session)
        emacsFocusAndHome() // M-< clamp'ится к началу сужения
        performKeyInput(KeyCode.N, ctrl = true) // первый лист
        // Регион "token" листа: M-f×2 (leaf, 1), C-f, C-SPC, M-f.
        performKeyInput(KeyCode.F, alt = true)
        performKeyInput(KeyCode.F, alt = true)
        performKeyInput(KeyCode.F, ctrl = true)
        performKeyInput(KeyCode.SPACE, ctrl = true)
        performKeyInput(KeyCode.F, alt = true)
        composeRule.waitForIdle()
        performKeyInput(KeyCode.C, ctrl = true)
        performKeyInput(KeyCode.COMMA, ctrl = true, shift = true)
        composeRule.waitForIdle()
        // 59 вхождений в сужении, master исключён → mc:59. Строка статуса при
        // сужении кликабельна (merge) — читаем unmerged-дерево.
        composeRule.onNodeWithTag("editor-mc-modeline", useUnmergedTree = true)
            .assertTextContains("mc:59")

        composeRule.onNodeWithTag("editor-text").performTextInput("Z")
        composeRule.waitForIdle()
        val saved = savedText(save)
        assertTrue("правки внутри сужения достигли всех листьев", saved.contains("*** leaf 1 Z "))
        assertTrue("байты вне сужения не тронуты", saved.contains("* tail 0000 token "))
        assertTrue("filler не тронут", saved.contains("* filler 0000 "))
        assertEquals(
            "все 4000 вхождений хвоста живы (поиск ограничен сужением)",
            4000,
            Regex("token").findAll(saved).count(),
        )

        // m-8 (ревью M85, T-365): границы сужения после line-count-меняющей
        // правки на END-границе. M-> (run-once) — master в конец сужения
        // (последний лист); C-j fan-out удваивает строки листьев. Хвостовая
        // строка master (« yyyy…») видна в поле ТОЛЬКО если endExclusive
        // сужения расширился (shiftMcBoundaries): байты save от границ не
        // зависят, ensureVisible внутри outer-bounds сужение не расширяет.
        performKeyInput(KeyCode.PERIOD, alt = true, shift = true) // M->
        composeRule.waitForIdle()
        performKeyInput(KeyCode.J, ctrl = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("\n " + "y".repeat(20), substring = true)
    }
}