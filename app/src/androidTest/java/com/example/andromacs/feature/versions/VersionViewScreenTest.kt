package com.example.andromacs.feature.versions

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextRange
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.ui.edit.KillRing
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.ui.keys.performKeyInput
import com.example.andromacs.ui.keys.verticalScrollValue
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Просмотр версии — Emacs-клавиатура read-only снимка (S-059 FR-1…FR-8,
 * T-316; страницы — S-058 FR-3/T-311; M-x — S-058 FR-4/FR-8).
 *
 * Текст поля — источник правды (read-only: не меняется никогда); point/mark —
 * через выделение поля; копия — через системный `ClipboardManager`.
 */
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class VersionViewScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private val item = VersionItem(
        hash = "0123456789abcdef",
        shortHash = "0123456",
        timeMillis = 0L,
        message = "commit",
        dateText = "06.12.2026 12:00",
    )

    @Before
    fun clearClipboard() {
        context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("", ""))
    }

    /**
     * Тесты фокусируют скрытое IME-поле: в тестовом хосте IME-инсеты не
     * приходят, и клавиатура осталась бы поверх низа экрана следующего класса
     * (testing-flaky п.22/23).
     */
    @After
    fun closeSoftKeyboard() {
        runCatching { Espresso.closeSoftKeyboard() }
        runCatching { composeRule.waitForIdle() }
    }

    private fun clipboardText(): String? =
        context.getSystemService(ClipboardManager::class.java)
            .primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()

    /** Открытость мини-панели поиска — hoisted, как в AppRoot. */
    private var findOpen by mutableStateOf(false)

    private fun setScreen(text: String, killRing: KillRing? = null) {
        findOpen = false
        composeRule.setContent {
            AndromacsTheme {
                VersionViewScreen(
                    relativePath = "notes.org",
                    content = VersionContentState.Loaded(item, text),
                    findPanelOpen = findOpen,
                    onOpenFindPanel = { findOpen = true },
                    onCloseFindPanel = { findOpen = false },
                    killRing = killRing,
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("version-view").assertIsDisplayed()
    }

    /** point (`TextRange(p, p)`) либо регион mark→point — выделение поля. */
    private fun selection(): TextRange =
        composeRule.onNodeWithTag("version-view").fetchSemanticsNode()
            .config[SemanticsProperties.TextSelectionRange]

    private fun fieldText(): String =
        composeRule.onNodeWithTag("version-view").fetchSemanticsNode()
            .config[SemanticsProperties.EditableText].text

    // ---- C-SPC / движение / M-w (S-059 FR-2…FR-4, AC-1) --------------------

    @Test
    fun emacsSetMark_wordForward_copyRegion_toTheSystemClipboard() {
        val text = "* Headline one\nbody alpha\n"
        setScreen(text)
        assertEquals(TextRange(0, 0), selection())

        performKeyInput(KeyCode.SPACE, ctrl = true)
        composeRule.waitForIdle()
        assertEquals("C-SPC: mark = point, регион пуст", TextRange(0, 0), selection())

        performKeyInput(KeyCode.F, alt = true)
        composeRule.waitForIdle()
        assertEquals("M-f: регион растянулся до конца слова", TextRange(0, 10), selection())
        performKeyInput(KeyCode.F, alt = true)
        composeRule.waitForIdle()
        assertEquals(TextRange(0, 14), selection())

        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        assertEquals("* Headline one", clipboardText())
        // Emacs kill-ring-save: mark снят, point — на конце копии.
        assertEquals(TextRange(14, 14), selection())
        assertEquals("снимок не редактируется", text, fieldText())
    }

    @Test
    fun killRingSave_withoutMark_showsBanner_andCopiesNothing() {
        setScreen("* Headline one\nbody alpha\n")
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("version-no-mark").assertIsDisplayed()
        assertEquals("", clipboardText())
        assertEquals(TextRange(0, 0), selection())
    }

    @Test
    fun killRingSave_pushesTheCopyIntoTheSharedRing() {
        // T-322 (OQ-053): копия региона снимка идёт и в общий ring
        // приложения — редактор вставит её `C-y` (один kill-ring на сессию,
        // как в Emacs). Снимок остаётся read-only.
        val ring = KillRing()
        setScreen("* Headline one\nbody alpha\n", killRing = ring)
        performKeyInput(KeyCode.SPACE, ctrl = true)
        composeRule.waitForIdle()
        performKeyInput(KeyCode.F, alt = true)
        composeRule.waitForIdle()
        performKeyInput(KeyCode.F, alt = true)
        composeRule.waitForIdle()
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        assertEquals("* Headline one", ring.head())
        assertEquals("* Headline one\nbody alpha\n", fieldText())
        // Чтение системного буфера — последним (testing-flaky п.22).
        assertEquals("* Headline one", clipboardText())
    }

    @Test
    fun noMarkBanner_hidesItselfAfterThreeSeconds() {
        setScreen("* Headline\n")
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("version-no-mark").assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(3_500)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("version-no-mark").fetchSemanticsNodes().apply {
            assertTrue("баннер авто-скрывается", isEmpty())
        }
    }

    @Test
    fun emacsCtrlG_clearsTheMarkRegion() {
        setScreen("* Headline one\nbody alpha\n")
        performKeyInput(KeyCode.SPACE, ctrl = true)
        composeRule.waitForIdle()
        performKeyInput(KeyCode.F, ctrl = true)
        composeRule.waitForIdle()
        performKeyInput(KeyCode.F, ctrl = true)
        composeRule.waitForIdle()
        assertEquals(TextRange(0, 2), selection())
        performKeyInput(KeyCode.G, ctrl = true)
        composeRule.waitForIdle()
        assertEquals("C-g снимает регион, point на месте", TextRange(2, 2), selection())
    }

    @Test
    fun repeatedSetMark_deactivatesTheRegion() {
        // Emacs `deactivate-mark`: повторный C-SPC снимает регион (dogfood T-314).
        setScreen("* Headline one\nbody alpha\n")
        performKeyInput(KeyCode.SPACE, ctrl = true)
        composeRule.waitForIdle()
        performKeyInput(KeyCode.F, ctrl = true)
        composeRule.waitForIdle()
        assertEquals(TextRange(0, 1), selection())
        performKeyInput(KeyCode.SPACE, ctrl = true)
        composeRule.waitForIdle()
        assertEquals(TextRange(1, 1), selection())
    }

    // ---- движение (FR-3/FR-8): «как в редакторе», без правки текста -------

    @Test
    fun motionKeys_moveThePoint_likeInTheEditor() {
        // Строки без переноса: визуальная строка == логическая.
        setScreen("* Headline one\nbody alpha\n")
        performKeyInput(KeyCode.E, ctrl = true)
        composeRule.waitForIdle()
        assertEquals("C-e — конец строки", TextRange(14, 14), selection())
        performKeyInput(KeyCode.N, ctrl = true)
        composeRule.waitForIdle()
        // Строка ниже короче — point в её конце (колонка 14 > 10 символов).
        assertEquals("C-n — строкой ниже", TextRange(25, 25), selection())
        // Текст кончается `\n`: за ним пустая последняя строка (point-max).
        performKeyInput(KeyCode.N, ctrl = true)
        composeRule.waitForIdle()
        assertEquals("C-n — в point-max", TextRange(26, 26), selection())
        performKeyInput(KeyCode.N, ctrl = true)
        composeRule.waitForIdle()
        assertEquals("point-max: C-n инертен (read-only не добавляет строк)", TextRange(26, 26), selection())
        performKeyInput(KeyCode.P, ctrl = true)
        composeRule.waitForIdle()
        assertEquals("C-p — на строку выше", TextRange(25, 25), selection())
        performKeyInput(KeyCode.P, ctrl = true)
        composeRule.waitForIdle()
        // Goal column 14 сохраняется (Emacs): обратно в конец первой строки.
        assertEquals("C-p — та же колонка строкой выше", TextRange(14, 14), selection())
        performKeyInput(KeyCode.A, ctrl = true)
        composeRule.waitForIdle()
        assertEquals("C-a — начало строки", TextRange(0, 0), selection())
        performKeyInput(KeyCode.F, alt = true)
        composeRule.waitForIdle()
        assertEquals("M-f — конец слова", TextRange(10, 10), selection())
        performKeyInput(KeyCode.B, alt = true)
        composeRule.waitForIdle()
        assertEquals("M-b — начало слова", TextRange(2, 2), selection())
        performKeyInput(KeyCode.B, alt = true)
        composeRule.waitForIdle()
        assertEquals("M-b — в начале текста", TextRange(0, 0), selection())
        performKeyInput(KeyCode.PERIOD, alt = true, shift = true)
        composeRule.waitForIdle()
        assertEquals("M-> — конец текста", TextRange(26, 26), selection())
        performKeyInput(KeyCode.COMMA, alt = true, shift = true)
        composeRule.waitForIdle()
        assertEquals("M-< — начало текста", TextRange(0, 0), selection())
    }

    // ---- C-y / M-y инертны (FR-5/FR-7, AC-2) --------------------------------

    @Test
    fun yankAndYankPop_areInert_showTheReadOnlyBanner_keepTheText() {
        val text = "* Headline one\nbody alpha\n"
        setScreen(text)
        performKeyInput(KeyCode.Y, ctrl = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("version-read-only").assertIsDisplayed()
        assertEquals(text, fieldText())
        assertEquals(TextRange(0, 0), selection())

        performKeyInput(KeyCode.Y, alt = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("version-read-only").assertIsDisplayed()
        assertEquals(text, fieldText())
        assertEquals(TextRange(0, 0), selection())
    }

    // ---- страницы (S-058 FR-3, T-311): едет окно, point виден ----------------

    @Test
    fun ctrlS_opensFindPanel_ctrlG_closes_keysStayAlive() {
        // S-060 (T-329): C-s открывает мини-панель поиска; C-g при фокусе в
        // её поле идёт пересылкой корня (FR-6); после закрытия фокус
        // возвращается хосту — клавиши работают без повторного тапа (d10).
        setScreen((0 until 80).joinToString("") { "line %03d\n".format(it) })
        performKeyInput(KeyCode.S, ctrl = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("version-find-panel").assertIsDisplayed()

        composeRule.onNodeWithTag("version-find-input").performKeyInput {
            keyDown(Key.CtrlLeft)
            keyDown(Key.G)
            keyUp(Key.G)
            keyUp(Key.CtrlLeft)
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("version-find-panel").fetchSemanticsNodes().apply {
            assertTrue("C-g закрывает панель", isEmpty())
        }

        performKeyInput(KeyCode.V, ctrl = true)
        composeRule.waitForIdle()
        assertTrue(
            "клавиши живы после закрытия панели (фокус вернулся хосту)",
            composeRule.verticalScrollValue("version-view") > 0f,
        )
    }

    @Test
    fun ctrlV_scrollsAPage_altVBack_andThePointStaysVisible() {
        // 120 строк по 9 символов — снимок в несколько экранов.
        val text = (0 until 120).joinToString("") { "line %03d\n".format(it) }
        setScreen(text)
        fun lineOf(offset: Int): Int = text.substring(0, offset.coerceIn(0, text.length)).count { it == '\n' }
        assertEquals(0f, composeRule.verticalScrollValue("version-view"), 0.001f)

        performKeyInput(KeyCode.V, ctrl = true)
        composeRule.waitForIdle()
        val firstPage = composeRule.verticalScrollValue("version-view")
        assertTrue("C-v листает снимок: $firstPage", firstPage > 0f)
        val clamped = selection()
        // Строка point уехала вверх — point прижат к ПЕРВОЙ видимой строке
        // (начало строки), строка эта — не первая и не последняя.
        assertTrue("point прижат к видимой строке: $clamped", clamped.collapsed && clamped.start > 0)
        // Каждая строка ровно 9 символов: начало строки кратно 9.
        assertEquals("прижатие — к началу строки", 0, clamped.start % 9)
        val clampedLine = clamped.start / 9
        assertTrue("страница меньше снимка: строка $clampedLine", clampedLine in 1..118)

        // M-v: окно назад. Строка point была первой видимой и остаётся в окне —
        // point не двигается (если высота окна за это время изменилась — IME
        // поднимается по тапу не мгновенно — point лишь прижимается к нижнему
        // краю, т.е. остаётся на той же строке или уходит вверх).
        performKeyInput(KeyCode.V, alt = true)
        composeRule.waitForIdle()
        val back = composeRule.verticalScrollValue("version-view")
        assertTrue("M-v листает назад: $firstPage → $back", back < firstPage)
        val afterUp = selection()
        assertTrue("после M-v point на своём месте или выше: $afterUp", afterUp.collapsed && afterUp.start <= clamped.start)
        assertEquals("point — на начале строки", 0, afterUp.start % 9)
        val afterUpLine = afterUp.start / 9

        // В конце: последняя строка видна, дальше окно не едет.
        repeat(20) {
            performKeyInput(KeyCode.V, ctrl = true)
            composeRule.waitForIdle()
        }
        val end = composeRule.verticalScrollValue("version-view")
        assertTrue("страницы доходят до конца снимка: $end", end > firstPage)
        performKeyInput(KeyCode.V, ctrl = true)
        composeRule.waitForIdle()
        assertEquals(end, composeRule.verticalScrollValue("version-view"), 0.01f)
        assertTrue(
            "point виден и в конце: ${selection().start}",
            lineOf(selection().start) in afterUpLine..119,
        )
    }

    // ---- M-x (S-058 FR-4/FR-8): палитра версии -------------------------------

    @Test
    fun altX_opensTheVersionPalette() {
        setScreen("* Headline\n")
        performKeyInput(KeyCode.X, alt = true)
        composeRule.waitForIdle()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("mx-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mx-sheet").assertIsDisplayed()
        // Состав — версии (isearch; буферные команды скрыты без колбэков).
        composeRule.onNodeWithTag("mx-item-isearch-forward", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("mx-item-occur", useUnmergedTree = true)
            .fetchSemanticsNodes().apply { assertTrue("occur на снимке нет", isEmpty()) }
        // Текст не изменился: Alt+x — команда, а не ввод `x`.
        assertEquals("* Headline\n", fieldText())
    }
    // ---- isearch (S-058 FR-5, T-312): мини-панель поиска по снимку ----------

    @Test
    fun ctrlS_opensTheFindPanel_stepsMatches_andCtrlG_closes() {
        val text = (0 until 40).joinToString("") {
            if (it % 10 == 3) "alpha line $it\n" else "beta line $it\n"
        }
        setScreen(text)
        // C-s при закрытой панели — открыть; пустой запрос — 0/0.
        performKeyInput(KeyCode.S, ctrl = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("version-find-panel").assertIsDisplayed()
        composeRule.onNodeWithTag("version-find-count").assertTextEquals("0/0")

        composeRule.onNodeWithTag("version-find-input").performTextInput("alpha")
        composeRule.onNodeWithTag("version-find-count").assertTextEquals("1/4")
        val first = text.indexOf("alpha")
        assertEquals("текущий матч подсвечен выделением", TextRange(first, first + 5), selection())

        // Повторный C-s — при фокусе в поле панели (корень слушает путь фокуса).
        composeRule.onNodeWithTag("version-find-input").performKeyInput {
            keyDown(Key.CtrlLeft)
            keyDown(Key.S)
            keyUp(Key.S)
            keyUp(Key.CtrlLeft)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("version-find-count").assertTextEquals("2/4")
        val second = text.indexOf("alpha", first + 1)
        assertEquals(TextRange(second, second + 5), selection())
        composeRule.onNodeWithTag("version-find-input").performKeyInput {
            keyDown(Key.CtrlLeft)
            keyDown(Key.R)
            keyUp(Key.R)
            keyUp(Key.CtrlLeft)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("version-find-count").assertTextEquals("1/4")
        assertEquals(TextRange(first, first + 5), selection())

        // C-g: панель закрыта, выделение — снова точка, текст не менялся.
        composeRule.onNodeWithTag("version-find-input").performKeyInput {
            keyDown(Key.CtrlLeft)
            keyDown(Key.G)
            keyUp(Key.G)
            keyUp(Key.CtrlLeft)
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("version-find-panel").fetchSemanticsNodes().apply {
            assertTrue("панель закрыта", isEmpty())
        }
        assertEquals(TextRange(0, 0), selection())
        assertEquals(text, fieldText())
    }
}
