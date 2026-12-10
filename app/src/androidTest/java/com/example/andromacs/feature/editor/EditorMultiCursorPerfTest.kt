package com.example.andromacs.feature.editor

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.feature.outline.NarrowingSession
import com.example.andromacs.ui.keys.performKeyInput
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Перф-замер гейта T-365 (S-064 NFR §6/§10): набор со 100 курсорами на
 * буфере ~400 КиБ в ОКОННОМ режиме (канон — эмулятор). Латентность одного
 * IME-коммита (performTextInput → адаптер FR-4 → fan-out replaceRanges →
 * переиздание поля) меряется SystemClock вокруг коммита+waitForIdle;
 * контрольный замер одиночного курсора на том же буфере — фактор fan-out.
 * Числа — в отчёт гейта T-365 и реестр таймингов (PROBE-строки logcat).
 *
 * 100 курсоров — mark-all по "token" (ровно 100 вхождений, строки 0..99):
 * регион edit-lines за пределами окна визуальным движением поля не построить
 * (C-n клампится концом окна), plain DPAD к тому же снимает mark (S-059).
 * Курсоры вне edit-window получают правки (M-5): marker ассертится на
 * строках 0 и 99 при окне у master.
 */
@RunWith(AndroidJUnit4::class)
class EditorMultiCursorPerfTest : EditorScreenTestBase() {

    private class NoopSaveRepository : EditorSaveRepository {
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome =
            SaveOutcome.Saved(
                SaveSuccess(relativePath, FileFingerprint.of(bytes), revision = 6L, usedFallback = false),
            )
    }

    /**
     * 2300 строк × ~177 байт ≈ 407 КиБ > 150 KiB → оконный режим. "token"
     * ровно 100 раз (строки 0..99) — mark-all даёт mc:100 без зависимости от
     * viewport (регион edit-lines за окном визуальным движением не построить).
     */
    private fun bigText(): String =
        (0 until 2300).joinToString("") {
            "line %04d %s %s\n".format(it, if (it < 100) "token" else "filler", "x".repeat(160))
        }

    private fun typeTimed(text: String): List<Long> {
        val deltas = ArrayList<Long>(text.length)
        for (ch in text) {
            val t0 = android.os.SystemClock.elapsedRealtime()
            composeRule.onNodeWithTag("editor-text").performTextInput(ch.toString())
            composeRule.waitForIdle()
            deltas += android.os.SystemClock.elapsedRealtime() - t0
        }
        return deltas
    }

    @Test
    fun hundredCursorsTypingOn400kWindowed() {
        composeRule.setContent {
            AndromacsTheme {
                EditorRoute(
                    relativePath = "todo.org",
                    repository = FakeRouteRepository(bigText()),
                    saveRepository = NoopSaveRepository(),
                    onBack = {},
                    initialStartLine = null,
                    narrowingSession = NarrowingSession(),
                )
            }
        }
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
        emacsFocusAndHome()
        // Регион "token" строки 0: M-f×2, C-f, C-SPC, M-f (паттерн windowed).
        performKeyInput(KeyCode.F, alt = true)
        performKeyInput(KeyCode.F, alt = true)
        performKeyInput(KeyCode.F, ctrl = true)
        performKeyInput(KeyCode.SPACE, ctrl = true)
        performKeyInput(KeyCode.F, alt = true)
        composeRule.waitForIdle()
        performKeyInput(KeyCode.C, ctrl = true) // префикс C-c
        performKeyInput(KeyCode.COMMA, ctrl = true, shift = true) // mark-all
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-mc-modeline", useUnmergedTree = true)
            .assertTextContains("mc:100")

        val mc = typeTimed("MCPERF100ABCDEFGHIJ") // 20 коммитов fan-out ×100
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("line 0000 MCPERF100ABCDEFGHIJ", substring = true)
        composeRule.onNodeWithTag("editor-text")
            .assertTextContains("line 0099 MCPERF100ABCDEFGHIJ", substring = true)

        performKeyInput(KeyCode.ENTER) // выход без newline
        composeRule.waitForIdle()
        val single = typeTimed("SINGLE10AB") // 10 коммитов одиночного курсора

        println(
            "PROBE mc100: avg=${mc.average().toLong()}ms max=${mc.max()}ms " +
                "sum=${mc.sum()}ms | single: avg=${single.average().toLong()}ms " +
                "max=${single.max()}ms | factor=${"%.1f".format(mc.average() / single.average())}",
        )
        // RET вышел: mc-сегмент modeline снят.
        assertTrue(
            composeRule.onAllNodesWithTag("editor-mc-modeline", useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty(),
        )
    }
}