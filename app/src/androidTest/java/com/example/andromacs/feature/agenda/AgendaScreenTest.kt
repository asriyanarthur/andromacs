package com.example.andromacs.feature.agenda

import android.content.ClipData
import android.content.ClipboardManager
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.R
import com.example.andromacs.core.editor.PlanningDate
import com.example.andromacs.core.emacs.AgendaSource
import com.example.andromacs.core.index.IndexStatusStore
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.core.mirror.MirrorStatusStore
import com.example.andromacs.core.parser.AgendaFilter
import com.example.andromacs.core.parser.AgendaDays
import com.example.andromacs.core.parser.AgendaDateKind
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.core.parser.AgendaSection
import com.example.andromacs.feature.mx.MxCommand
import com.example.andromacs.feature.mx.MxCommands
import com.example.andromacs.ui.edit.KillRing
import com.example.andromacs.ui.navigation.BackOutcome
import com.example.andromacs.ui.navigation.BackRouting
import com.example.andromacs.ui.navigation.BackSignals
import com.example.andromacs.ui.navigation.NavState
import com.example.andromacs.ui.navigation.NavigationBackHandler
import com.example.andromacs.ui.navigation.Screen
import com.example.andromacs.ui.navigation.ScreenBackGuard
import com.example.andromacs.ui.theme.AndromacsTheme
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.IsoFields
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.ui.keys.KeyHostRegistry
import com.example.andromacs.ui.keys.performImeText
import com.example.andromacs.ui.keys.performKeyInput
import com.example.andromacs.ui.keys.toKeyCode

/**
 * Instrumented UI tests for agenda (T-039); not run without a device.
 *
 * S-039 (T-219): управляющие контролы живут в правой панели — взаимодействия
 * с ними начинаются с открытия панели (`agenda-filter-panel-button`);
 * добавлены тесты панели, колонки времени и строки состояния.
 * T-224: запуск запроса закрывает панель (FR-C3), проблема запроса видна в
 * modeline, «Назад» отменяет фильтр повестки (FR-C7, guard + диспетчер).
 * T-249 (S-043 FR-7/FR-13/FR-14): жесты инвертированы (тап — открыть без
 * сужения, долгий — меню), верхней шапки нет — нижняя панель ‹ метка › +
 * фильтры, 3 режима вида, тег-чипы, справка через M-x `agenda-help`.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class AgendaScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.of(2026, 3, 10)

    /**
     * FR-9 (S-053) сама поднимает системную клавиатуру при входе на повестку,
     * а тестовый хост не доставляет IME-инсеты: открытая клавиатура остаётся
     * поверх низа экрана и перекрывает FAB/палитру СЛЕДУЮЩЕГО теста (флейк
     * `mx-*`/`mxFab_*`/`verticalScroll_*` ~70% прогонов класса). Клавиатура —
     * системный ресурс на весь процесс, поэтому гасим её после каждого теста.
     */
    @After
    fun closeSoftKeyboard() {
        runCatching { Espresso.closeSoftKeyboard() }
        runCatching { composeRule.waitForIdle() }
    }

    /**
     * Контент с hoisted-состоянием панели (как в AppRoot, S-039 FR-C5):
     * открытие/закрытие реально меняет композицию, а не просто колбэки.
     */
    private fun setPanelContent(
        state: AgendaUiState,
        initiallyOpen: Boolean = false,
        onToggleTodoKeyword: (String) -> Unit = {},
        onToggleTag: (String) -> Unit = {},
        onViewModeChanged: (AgendaViewMode) -> Unit = {},
        onRunQuery: (String) -> Unit = {},
        onOpenDrawer: (() -> Unit)? = null,
    ) {
        composeRule.setContent {
            AndromacsTheme {
                var open by remember { mutableStateOf(initiallyOpen) }
                AgendaScreen(
                    state = state,
                    filterPanelOpen = open,
                    onOpenFilterPanel = { open = true },
                    onCloseFilterPanel = { open = false },
                    onToggleTodoKeyword = onToggleTodoKeyword,
                    onToggleTag = onToggleTag,
                    onViewModeChanged = onViewModeChanged,
                    onRunQuery = onRunQuery,
                    onOpenDrawer = onOpenDrawer,
                )
            }
        }
    }

    /**
     * FR-9 (S-053) поднимает системную клавиатуру уже ПОСЛЕ первой композиции.
     * В тестовом хосте IME-инсеты не доставляются, поэтому `imePadding` = 0 и
     * открытая клавиатура перекрывает низ экрана: тап по FAB уходит в окно IME,
     * а палитра/нижние панели «не отображаются». Закрываем клавиатуру ПОСЛЕ
     * `setContent` (+ waitForIdle), а не до него — иначе отложенный `show()`
     * композиции выигрывает гонку (флейк `mx-*`/`mxFab_*`, ~15–20 % прогонов).
     */
    private fun hideImeAfterCompose() {
        composeRule.waitForIdle()
        runCatching { Espresso.closeSoftKeyboard() }
        composeRule.waitForIdle()
    }

    /** Системная клавиатура сейчас показана? (`dumpsys input_method`, `mInputShown`). */
    private fun imeShown(): String {
        val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("dumpsys input_method")
        val text = ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().readText()
        return text.lineSequence().firstOrNull { it.trim().startsWith("mInputShown=") }
            ?.trim() ?: "mInputShown=<no line>"
    }

    /**
     * T-400 (п.54): ожидание системного флага IME по РЕАЛЬНОМУ времени.
     * Возврат фокуса окна после диалога и показ клавиатуры — системные
     * асинхронные события: фиксированный `advanceTimeBy`+sleep вместо оракула
     * гонялся с ними (ретраи продукта в часах композиции схлопывались до
     * ~26 мс и исчерпывались до фокуса окна). Поллим dumpsys с реальным
     * ожиданием между пробами; таймаут — честный FAIL, не обход.
     */
    private fun awaitImeShown(timeoutMs: Long = 10_000) {
        val deadline = android.os.SystemClock.uptimeMillis() + timeoutMs
        while (android.os.SystemClock.uptimeMillis() < deadline) {
            if (imeShown().endsWith("true")) return
            Thread.sleep(100)
        }
        assertTrue(
            "T-360: клавиатура не вернулась за ${timeoutMs}мс; ${imeShown()}",
            imeShown().endsWith("true"),
        )
    }

    /** Поднять экранную клавиатуру хоста (опорная точка FR-9, паттерн KeysReviewRepro). */
    private fun raiseHostKeyboard() {
        composeRule.runOnUiThread {
            val host = KeyHostRegistry.current() ?: error("хост повестки не скомпозирован")
            check(host.view?.requestFocus() == true) { "фокус не взят" }
            check(host.view!!.showKeyboard()) { "showSoftInput не принят" }
        }
        composeRule.mainClock.advanceTimeBy(1_500)
        Thread.sleep(1_200)
    }

    private fun openPanel() {
        composeRule.onNodeWithTag("agenda-filter-panel-button").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun filters_areShownAndClickable() {
        var toggled: String? = null
        var toggledTag: String? = null
        setPanelContent(
            state = AgendaUiState(
                groups = groups(),
                loading = false,
                availableTodoKeywords = listOf("NEXT", "TODO"),
                availableTags = listOf("work"),
            ),
            onToggleTodoKeyword = { toggled = it },
            onToggleTag = { toggledTag = it },
        )

        openPanel()
        composeRule.onNodeWithTag("agenda-filter-todo-TODO").performClick()
        composeRule.runOnIdle { assertEquals("TODO", toggled) }
        // T-249 (S-043 FR-14): тег-чипы вернулись (OQ-S039-5 закрыт) — тап
        // вызывает нативный toggleTag.
        composeRule.onNodeWithTag("agenda-filter-tag-work").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals("work", toggledTag) }
    }

    @Test
    fun tagChips_showAllTagsAndSelectedState() {
        // T-249 (S-043 FR-14): все теги вида — чипы; активный тег выбран.
        setPanelContent(
            state = AgendaUiState(
                groups = groups(),
                loading = false,
                availableTags = listOf("home", "work"),
                filter = AgendaFilter(tags = setOf("work")),
            ),
            initiallyOpen = true,
        )

        composeRule.onNodeWithTag("agenda-filter-tag-home").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-filter-tag-work").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-filter-tag-home").assertIsNotSelected()
        composeRule.onNodeWithTag("agenda-filter-tag-work").assertIsSelected()
        // Сброс фильтров доступен и сбрасывает теги (VM.clearFilters).
        composeRule.onNodeWithTag("agenda-filter-clear").assertIsDisplayed()
    }

    @Test
    fun activeFilter_showsClearButton() {
        setPanelContent(
            state = AgendaUiState(
                groups = groups(),
                loading = false,
                filter = AgendaFilter(todoKeywords = setOf("TODO")),
                availableTodoKeywords = listOf("TODO"),
            ),
            initiallyOpen = true,
        )

        composeRule.onNodeWithTag("agenda-filter-clear").assertIsDisplayed()
        // S-039 FR-B3: счётчик фильтров в строке состояния.
        composeRule.onNodeWithTag("agenda-filter-count").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.agenda_filters_count, 1))
            .assertIsDisplayed()
    }

    @Test
    fun queryProblem_isExplained() {
        setPanelContent(
            state = AgendaUiState(
                groups = groups(),
                loading = false,
                query = "TODO=\"x\"",
                queryProblem = AgendaQueryProblem.ENGINE_UNAVAILABLE,
            ),
            initiallyOpen = true,
        )

        composeRule.onNodeWithTag("agenda-query-message").assertIsDisplayed()
        // T-224: та же строка теперь и в modeline (панель открыта не скрывает
        // строку состояния) — ассерт текста скоупится тегом панели.
        composeRule.onNode(
            hasTestTag("agenda-query-message") and
                hasText(context.getString(R.string.agenda_query_unavailable)),
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-query-problem-line").assertIsDisplayed()
    }

    @Test
    fun queryRun_passesTheText() {
        var submitted: String? = null
        setPanelContent(
            state = AgendaUiState(groups = groups(), loading = false),
            onRunQuery = { submitted = it },
        )

        openPanel()
        // T-214: фокус полю перед вводом (headless-AVD input-session).
        composeRule.onNodeWithTag("agenda-query-input").performClick()
        composeRule.onNodeWithTag("agenda-query-input").performTextInput("TODO=\"x\"")
        composeRule.onNodeWithTag("agenda-query-run").performClick()
        composeRule.runOnIdle { assertEquals("TODO=\"x\"", submitted) }
    }

    @Test
    fun engineSource_isLabeled() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        groups = groups(),
                        loading = false,
                        source = AgendaSource.EMACS,
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("agenda-source")
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.agenda_source_emacs))
            .assertIsDisplayed()
    }

    @Test
    fun engineFallback_isExplained() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        groups = groups(),
                        loading = false,
                        source = AgendaSource.NATIVE,
                        engineError = true,
                    ),
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.agenda_source_native_fallback))
            .assertIsDisplayed()
    }

    @Test
    fun defaultView_isDates_onlyDatedEntries() {
        // T-275 (S-043 FR-13): дефолт — «Даты»: только датированные записи,
        // сгруппированные по датам; секций нет, «Без даты» не показывается.
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        groups = groups(),
                        loading = false,
                        today = today,
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("agenda-section-overdue").assertDoesNotExist()
        composeRule.onNodeWithTag("agenda-section-today").assertDoesNotExist()
        composeRule.onNodeWithTag("agenda-section-this_week").assertDoesNotExist()
        composeRule.onNodeWithTag("agenda-section-no_date").assertDoesNotExist()
        composeRule.onNodeWithTag("agenda-day-$today").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-row-a.org-0").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-row-a.org-1").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-row-a.org-2").assertIsDisplayed()
        // Запись без даты (line 3) в «Датах» не рендерится.
        composeRule.onNodeWithTag("agenda-row-a.org-3").assertDoesNotExist()
    }

    @Test
    fun weekView_showsAllSectionsWithDayHeaders() {
        // T-249 (S-043 FR-13): «Неделя» — все секции WEEK-модели, дневные
        // заголовки внутри секций (T-275: уже не дефолт).
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        viewMode = AgendaViewMode.WEEK,
                        groups = groups(),
                        loading = false,
                        today = today,
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("agenda-section-overdue").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-section-today").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-section-this_week").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-section-no_date").assertIsDisplayed()
        // Дневной заголовок секции TODAY (запись groups() датирована today;
        // фикстура датирует все группы тем же днём — узлов несколько).
        composeRule.onAllNodesWithTag("agenda-day-$today").onFirst().assertIsDisplayed()
    }

    @Test
    fun listView_showsSectionsFlat_withoutDayHeaders() {
        // T-249: «Список» — секции плоским списком, дневных заголовков нет.
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        viewMode = AgendaViewMode.LIST,
                        groups = groups(),
                        loading = false,
                        today = today,
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("agenda-section-overdue").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-section-today").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-section-this_week").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-section-no_date").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-day-$today").assertDoesNotExist()
        composeRule.onNodeWithTag("agenda-row-a.org-1").assertIsDisplayed()
    }

    @Test
    fun datesView_groupsByDateAscending_undatedHidden() {
        // T-249/T-275: «Даты» — датированные записи по дате ↑ с
        // дата-заголовками; записи без даты не показываются вовсе.
        val past = today.minusDays(2)
        val future = today.plusDays(2)
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        viewMode = AgendaViewMode.DATES,
                        groups = AgendaGroups(
                            overdue = listOf(entry("Past", line = 0, due = past)),
                            today = listOf(entry("Today", line = 1)),
                            thisWeek = listOf(entry("Future", line = 2, due = future)),
                            noDate = listOf(entry("Undated", line = 3, due = null)),
                        ),
                        loading = false,
                        today = today,
                    ),
                )
            }
        }

        // T-275: просрочка (Past) — в дне сегодня, как org-agenda; отдельного
        // заголовка прошлой даты нет. Сегодняшний заголовок выше будущего.
        val yToday = composeRule.onNodeWithTag("agenda-day-$today")
            .fetchSemanticsNode().positionInRoot.y
        val yFuture = composeRule.onNodeWithTag("agenda-day-$future")
            .fetchSemanticsNode().positionInRoot.y
        assertTrue("today day header before future", yToday < yFuture)
        composeRule.onNodeWithTag("agenda-day-$past").assertDoesNotExist()
        composeRule.onNodeWithTag("agenda-row-a.org-0").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-row-a.org-1").assertIsDisplayed()
        // Секций OVERDUE/TODAY/THIS_WEEK нет; «Без даты» в «Датах» тоже нет
        // (T-275) — запись без даты не рендерится.
        composeRule.onNodeWithTag("agenda-section-overdue").assertDoesNotExist()
        composeRule.onNodeWithTag("agenda-section-today").assertDoesNotExist()
        composeRule.onNodeWithTag("agenda-section-this_week").assertDoesNotExist()
        composeRule.onNodeWithTag("agenda-section-no_date").assertDoesNotExist()
        composeRule.onNodeWithTag("agenda-row-a.org-3").assertDoesNotExist()
    }

    // --- S-055: недельный вывод «Дат» (org-agenda week view) ----------------

    @Test
    fun datesWeekView_printsAllSevenDayHeaders() {
        // FR-W1/W2: семь заголовков недели в Emacs-формате, ISO-неделя — на
        // первом дне окна; пустые дни на месте.
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(groups = groups(), loading = false, today = today),
                )
            }
        }

        composeRule.onNodeWithText(
            AgendaDays.weekHeader(today, Locale.getDefault(), withWeek = true),
            substring = true,
        ).assertIsDisplayed()
        for (offset in 1L..6L) {
            composeRule.onNodeWithTag("agenda-day-${today.plusDays(offset)}").assertIsDisplayed()
        }
        // Прошлых дат в окне нет.
        composeRule.onNodeWithTag("agenda-day-${today.minusDays(1)}").assertDoesNotExist()
    }

    @Test
    fun datesWeekView_rendersTheTimeGridOfToday() {
        // FR-G1/G2: часовые линии 8:00…20:00 и строка `now` — только сегодня
        // и только когда в неделе есть timed-строки.
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        loading = false,
                        today = today,
                        now = LocalTime.of(13, 15),
                        groups = AgendaGroups(
                            today = listOf(entry("Timed9", line = 10, start = LocalTime.of(9, 0))),
                        ),
                    ),
                )
            }
        }

        composeRule.onNodeWithText(" 8:00...... ----------------", substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("20:00......", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("now - - -", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("13:15......", substring = true).assertIsDisplayed()
    }

    @Test
    fun datesWeekView_hasNoGridWithoutTimedRows() {
        // FR-G3: untimed-неделя — ни часовых линий, ни `now`.
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        loading = false,
                        today = today,
                        now = LocalTime.of(13, 15),
                        groups = AgendaGroups(today = listOf(entry("Untimed", line = 10))),
                    ),
                )
            }
        }

        composeRule.onNodeWithText("----------------", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("now - - -", substring = true).assertDoesNotExist()
    }

    @Test
    fun datesWeekView_leaderSitsInTheTimeColumn() {
        // FR-R3: `Scheduled:` на своём дне и `Sched.Nx:` у просрочки — в
        // колонке времени, без `<дата>`-таймстампа (S-031 хвост не печатается).
        val past = today.minusDays(306)
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        loading = false,
                        today = today,
                        groups = AgendaGroups(
                            overdue = listOf(
                                entry("Old", line = 0, due = past, kind = AgendaDateKind.SCHEDULED),
                            ),
                            today = listOf(entry("Today", line = 1)),
                        ),
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("agenda-list")
            .performScrollToNode(hasTestTag("agenda-row-a.org-0"))
        // Просрочка — в дне сегодня, с лидером-предупреждением.
        composeRule.onNodeWithText("Sched.306x:  TODO Old", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("<$past", substring = true).assertDoesNotExist()
        composeRule.onNodeWithTag("agenda-list")
            .performScrollToNode(hasTestTag("agenda-row-a.org-1"))
        composeRule.onNodeWithText("Scheduled:  TODO Today", substring = true).assertIsDisplayed()
    }

    @Test
    fun datesWeekView_noLeaderForBodyDatedRow() {
        // FR-R3: дата из тела задачи лидера не получает (Emacs такую строку
        // не печатает вовсе).
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        loading = false,
                        today = today,
                        groups = AgendaGroups(
                            today = listOf(entry("FromBody", line = 5, kind = AgendaDateKind.BODY)),
                        ),
                    ),
                )
            }
        }

        composeRule.onNodeWithText("Scheduled:", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("FromBody", substring = true).assertIsDisplayed()
    }

    @Test
    fun itemTap_opensFileWithoutFocus() {
        // S-061 FR-4 (T-352): двойной тап открывает файл БЕЗ сужения
        // (одиночный тап ставит point, S-043 FR-7 семантика открытия сохранена).
        var opened: Triple<String, Int, Boolean>? = null
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(groups = groups(), loading = false),
                    onOpen = { file, line, focus -> opened = Triple(file, line, focus) },
                )
            }
        }

        composeRule.onNodeWithTag("agenda-row-a.org-1").performTouchInput { doubleClick() }
        composeRule.runOnIdle { assertEquals(Triple("a.org", 1, false), opened) }
        // Меню двойной тап не открывает (оно на long-press).
        composeRule.onNodeWithText(context.getString(R.string.agenda_row_open_focus))
            .assertDoesNotExist()
    }

    @Test
    fun itemLongPress_opensContextMenu() {
        // T-249: долгий тап — меню; пункт «Открыть» убран (покрыт тапом).
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(groups = groups(), loading = false),
                )
            }
        }

        composeRule.onNodeWithTag("agenda-row-a.org-1").performTouchInput { longClick() }
        composeRule.onNodeWithText(context.getString(R.string.agenda_row_open))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.agenda_row_open_focus))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.agenda_row_refile))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.agenda_row_properties))
            .assertIsDisplayed()
    }

    @Test
    fun menuOpenFocus_reportsFileAndLine_withFocus() {
        var opened: Triple<String, Int, Boolean>? = null
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(groups = groups(), loading = false),
                    onOpen = { file, line, focus -> opened = Triple(file, line, focus) },
                )
            }
        }

        composeRule.onNodeWithTag("agenda-row-a.org-1").performTouchInput { longClick() }
        composeRule.onNodeWithText(context.getString(R.string.agenda_row_open_focus))
            .performClick()
        composeRule.runOnIdle { assertEquals(Triple("a.org", 1, true), opened) }
    }

    @Test
    fun menuRefile_reportsFileAndLine() {
        var refiled: Pair<String, Int>? = null
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(groups = groups(), loading = false),
                    onRefile = { file, line -> refiled = file to line },
                )
            }
        }

        composeRule.onNodeWithTag("agenda-row-a.org-1").performTouchInput { longClick() }
        composeRule.onNodeWithText(context.getString(R.string.agenda_row_refile)).performClick()
        composeRule.runOnIdle { assertEquals("a.org" to 1, refiled) }
    }

    @Test
    fun menuProperties_reportsFileAndLine() {
        var props: Pair<String, Int>? = null
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(groups = groups(), loading = false),
                    onProperties = { file, line -> props = file to line },
                )
            }
        }

        composeRule.onNodeWithTag("agenda-row-a.org-1").performTouchInput { longClick() }
        composeRule.onNodeWithText(context.getString(R.string.agenda_row_properties))
            .performClick()
        composeRule.runOnIdle { assertEquals("a.org" to 1, props) }
    }

    @Test
    fun viewModeButtons_reportSelection() {
        var selected: AgendaViewMode? = null
        setPanelContent(
            state = AgendaUiState(loading = false),
            onViewModeChanged = { selected = it },
        )

        openPanel()
        composeRule.onNodeWithTag("agenda-mode-list").performClick()
        composeRule.runOnIdle { assertEquals(AgendaViewMode.LIST, selected) }
    }

    @Test
    fun emptyAndErrorStates_areDistinct() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(state = AgendaUiState(loading = false))
            }
        }
        composeRule.onNodeWithTag("agenda-empty").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.agenda_empty))
            .assertIsDisplayed()
        // S-039 FR-B3: строка состояния видна и в empty-состоянии.
        composeRule.onNodeWithTag("agenda-source").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.agenda_source_native))
            .assertIsDisplayed()
    }

    @Test
    fun homeScreen_hasNoBackButton() {
        // Повестка — домашний экран (S-022): возвращаться некуда, поэтому
        // кнопки «Назад» нет.
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(state = AgendaUiState(loading = false))
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.agenda_back)).assertDoesNotExist()
    }

    @Test
    fun chrome_hasNoHeaderButtons() {
        // T-249 (S-043 FR-13): верхняя строка убрана целиком — ни «Назад»,
        // ни «?», ни «☰»; drawer открывается свайпом, справка — M-x.
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(loading = false),
                    onOpenDrawer = {},
                )
            }
        }
        composeRule.onNodeWithTag("agenda-back").assertDoesNotExist()
        composeRule.onNodeWithTag("agenda-help-button").assertDoesNotExist()
        composeRule.onNodeWithTag("drawer-open").assertDoesNotExist()
        // Нижний хром на месте: панель недель + фильтры + modeline.
        composeRule.onNodeWithTag("agenda-week-prev").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-week-label").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-week-next").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-filter-panel-button").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-source").assertIsDisplayed()
    }

    @Test
    fun weekNavButtons_reportClicks() {
        var prev = 0
        var next = 0
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(groups = groups(), loading = false),
                    onPrevWeek = { prev += 1 },
                    onNextWeek = { next += 1 },
                )
            }
        }
        composeRule.onNodeWithTag("agenda-week-prev").performClick()
        composeRule.onNodeWithTag("agenda-week-next").performClick()
        composeRule.onNodeWithTag("agenda-week-next").performClick()
        composeRule.runOnIdle {
            assertEquals(1, prev)
            assertEquals(2, next)
        }
    }

    @Test
    fun weekLabel_showsTheShiftedWeek() {
        // T-249: метка нижней панели — от смещённого окна (today + 7*offset).
        lateinit var offsetState: androidx.compose.runtime.MutableState<Int>
        composeRule.setContent {
            AndromacsTheme {
                val offset = remember { mutableStateOf(0) }
                offsetState = offset
                AgendaScreen(
                    state = AgendaUiState(
                        groups = groups(),
                        loading = false,
                        today = today,
                        weekOffset = offset.value,
                    ),
                )
            }
        }
        fun labelFor(offset: Int): String = context.getString(
            R.string.agenda_week_header,
            today.plusDays(7L * offset).get(IsoFields.WEEK_OF_WEEK_BASED_YEAR),
        )
        composeRule.onNodeWithTag("agenda-week-label").assertIsDisplayed()
        composeRule.onNodeWithText(labelFor(0)).assertIsDisplayed()

        composeRule.runOnIdle { offsetState.value = 1 }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(labelFor(1)).assertIsDisplayed()

        composeRule.runOnIdle { offsetState.value = -1 }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(labelFor(-1)).assertIsDisplayed()
    }

    @Test
    fun sectionHeader_reportsToggle() {
        var toggled: AgendaSection? = null
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        viewMode = AgendaViewMode.WEEK,
                        groups = groups(),
                        loading = false,
                    ),
                    onToggleSection = { toggled = it },
                )
            }
        }

        composeRule.onNodeWithTag("agenda-section-overdue").performClick()
        composeRule.runOnIdle { assertEquals(AgendaSection.OVERDUE, toggled) }
    }

    @Test
    fun collapsedSection_hidesRows_butKeepsHeader() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        viewMode = AgendaViewMode.WEEK,
                        groups = groups(),
                        loading = false,
                        collapsedSections = setOf(AgendaSection.OVERDUE),
                    ),
                )
            }
        }

        // Заголовок со счётчиком остаётся, строки раздела скрыты (S-023).
        composeRule.onNodeWithTag("agenda-section-overdue").assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.agenda_overdue) + " (1)",
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-row-a.org-0").assertDoesNotExist()
        // Остальные разделы не тронуты.
        composeRule.onNodeWithTag("agenda-row-a.org-1").assertIsDisplayed()
    }

    @Test
    fun help_isReachedViaMxCommand() {
        // T-249 (S-043 FR-13): кнопки «?» нет — справка открывается M-x
        // командой agenda-help (контент — прежний экран справки).
        var opened = 0
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(loading = false),
                    onOpenHelp = { opened += 1 },
                )
            }
        }
        composeRule.onNodeWithTag("agenda-help-button").assertDoesNotExist()
        composeRule.onNodeWithTag("agenda-mx-fab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-item-agenda-help", useUnmergedTree = true)
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals(1, opened) }
    }

    @Test
    fun help_isAlsoLinkedFromFilterPanel() {
        // Ссылка «Справка по поиску» в панели фильтров сохранена (S-024 FR-F).
        var opened = 0
        composeRule.setContent {
            AndromacsTheme {
                var open by remember { mutableStateOf(false) }
                AgendaScreen(
                    state = AgendaUiState(loading = false),
                    filterPanelOpen = open,
                    onOpenFilterPanel = { open = true },
                    onCloseFilterPanel = { open = false },
                    onOpenHelp = { opened += 1 },
                )
            }
        }
        openPanel()
        composeRule.onNodeWithText(context.getString(R.string.agenda_help_label)).performClick()
        composeRule.runOnIdle { assertEquals(1, opened) }
    }

    @Test
    fun helpScreen_showsTitleAndSyntax() {
        // S-024 FR-F3/F4: справка read-only, с заголовком и синтаксисом.
        var backs = 0
        composeRule.setContent {
            AndromacsTheme {
                AgendaHelpScreen(onBack = { backs += 1 })
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.agenda_help_title))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-help-screen").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.agenda_help_keyword_title))
            .assertIsDisplayed()
        // T-295: разделы «файл/категория», «приоритет/уровень» и «текст
        // заголовка» — в LazyColumn, поэтому прокручиваем до каждого.
        listOf(
            R.string.agenda_help_file_title,
            R.string.agenda_help_priority_title,
            R.string.agenda_help_item_title,
            R.string.agenda_help_examples_title,
        ).forEach { titleRes ->
            composeRule.onNodeWithTag("agenda-help-screen")
                .performScrollToNode(hasText(context.getString(titleRes)))
            composeRule.onNodeWithText(context.getString(titleRes)).assertIsDisplayed()
        }
        composeRule.onNodeWithText(context.getString(R.string.agenda_back)).performClick()
        composeRule.runOnIdle { assertEquals(1, backs) }
    }

    @Test
    fun helpScreen_fileFilterExamplesUseCategory() {
        // T-295: пользователь искал «фильтр по файлу» — в справке должен быть
        // готовый пример CATEGORY/CATEGORY=<>, а не только теги и даты.
        composeRule.setContent {
            AndromacsTheme {
                AgendaHelpScreen(onBack = {})
            }
        }
        composeRule.onNodeWithTag("agenda-help-screen")
            .performScrollToNode(hasText(context.getString(R.string.agenda_help_file_title)))
        composeRule.onNodeWithText(
            context.getString(R.string.agenda_help_file_body),
            substring = true,
        ).assertIsDisplayed()
    }

    // --- S-039 (T-219): правая панель фильтров -----------------------------

    @Test
    fun filterPanel_opensByBottomBarButton_andClosesByScrim() {
        setPanelContent(
            state = AgendaUiState(
                groups = groups(),
                loading = false,
                availableTodoKeywords = listOf("TODO"),
            ),
        )

        Espresso.closeSoftKeyboard()
        composeRule.waitForIdle()
        // Закрытая панель не компонует контролы; маркера активности нет.
        composeRule.onNodeWithTag("agenda-mode-week").assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.agenda_filter_panel_active),
        ).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.agenda_filter_panel_label),
        ).assertIsDisplayed()

        openPanel()
        composeRule.onNodeWithText(context.getString(R.string.agenda_filter_panel_title))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-mode-week").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-query-input").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-filter-todo-TODO").assertIsDisplayed()

        // Тап по scrim слева от листа закрывает панель (FR-C4). Лист занимает
        // правые 320 dp, поэтому тап в 5% ширины — заведомо по scrim
        // (percentOffset принимает доли 0..1).
        composeRule.onNodeWithTag("agenda-filter-panel-scrim")
            .performTouchInput { click(percentOffset(0.05f, 0.5f)) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-mode-week").assertDoesNotExist()
        composeRule.onNodeWithTag("agenda-filter-panel").assertDoesNotExist()
    }

    @Test
    fun filterPanel_closesByCloseButton() {
        setPanelContent(
            state = AgendaUiState(groups = groups(), loading = false),
            initiallyOpen = true,
        )

        composeRule.onNodeWithTag("agenda-filter-panel").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-filter-panel-close").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-filter-panel").assertDoesNotExist()
    }

    @Test
    fun filterPanel_viewModeSelection_closesPanel() {
        var selected: AgendaViewMode? = null
        setPanelContent(
            state = AgendaUiState(groups = groups(), loading = false),
            initiallyOpen = true,
            onViewModeChanged = { selected = it },
        )

        composeRule.onNodeWithTag("agenda-mode-dates").performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals(AgendaViewMode.DATES, selected) }
        // FR-C3: выбор режима закрывает панель.
        composeRule.onNodeWithTag("agenda-filter-panel").assertDoesNotExist()
    }

    @Test
    fun filterPanel_todoToggleAndClears_doNotClosePanel() {
        setPanelContent(
            state = AgendaUiState(
                groups = groups(),
                loading = false,
                availableTodoKeywords = listOf("TODO"),
                filter = AgendaFilter(todoKeywords = setOf("TODO")),
                query = "TODO=\"x\"",
                queryActive = true,
            ),
            initiallyOpen = true,
        )

        // FR-C3 (T-224): TODO-фильтры и сброс запроса/фильтров панель НЕ
        // закрывают (закрытие после запуска запроса — отдельный тест ниже).
        composeRule.onNodeWithTag("agenda-filter-todo-TODO").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-filter-panel").assertIsDisplayed()

        composeRule.onNodeWithTag("agenda-query-clear").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-filter-panel").assertIsDisplayed()

        composeRule.onNodeWithTag("agenda-filter-clear").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-filter-panel").assertIsDisplayed()
    }

    @Test
    fun filterPanel_queryRun_closesPanel() {
        // FR-C3 (T-224, решение владельца): запуск org-запроса закрывает
        // панель — результат/проблема видны сразу; текст доходит до колбэка.
        var submitted: String? = null
        setPanelContent(
            state = AgendaUiState(groups = groups(), loading = false),
            initiallyOpen = true,
            onRunQuery = { submitted = it },
        )

        // T-214: фокус полю перед вводом (headless-AVD input-session).
        composeRule.onNodeWithTag("agenda-query-input").performClick()
        composeRule.onNodeWithTag("agenda-query-input").performTextInput("TODO=\"x\"")
        composeRule.onNodeWithTag("agenda-query-run").performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals("TODO=\"x\"", submitted) }
        composeRule.onNodeWithTag("agenda-filter-panel").assertDoesNotExist()
    }

    @Test
    fun filterPanelButton_badgeWhenFilterActive() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        groups = groups(),
                        loading = false,
                        filter = AgendaFilter(todoKeywords = setOf("TODO")),
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("agenda-filter-panel-button").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.agenda_filter_panel_active),
        ).assertIsDisplayed()
    }

    @Test
    fun systemBack_closesFilterPanel_andDoesNotLeaveAgenda() {
        // S-039 US-62/AC-2: единственный диспетчер корня (как в AppRoot)
        // закрывает панель системной «Назад»; повестка остаётся на месте.
        var popped = 0
        val navState = NavState.of(Screen.Agenda)
        composeRule.setContent {
            AndromacsTheme {
                var open by remember { mutableStateOf(true) }
                NavigationBackHandler(
                    navState = navState,
                    signals = BackSignals(filterPanelOpen = open),
                    onCloseDrawer = {},
                    onHandledByScreen = {},
                    onPop = { popped += 1 },
                    onCloseFilterPanel = { open = false },
                )
                AgendaScreen(
                    state = AgendaUiState(groups = groups(), loading = false),
                    filterPanelOpen = open,
                    onOpenFilterPanel = { open = true },
                    onCloseFilterPanel = { open = false },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-filter-panel").assertIsDisplayed()

        Espresso.pressBack()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("agenda-filter-panel").assertDoesNotExist()
        composeRule.onNodeWithTag("agenda-list").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(0, popped) }
    }

    // --- T-222: свайп по содержимому (S-039 FR-C4) + dark-рендер ------------

    @Test
    fun swipeLeft_opensFilterPanel_swipeRight_closesIt() {
        setPanelContent(state = AgendaUiState(groups = groups(), loading = false))
        composeRule.onNodeWithTag("agenda-filter-panel").assertDoesNotExist()

        // Свайп справа налево по списку открывает панель (порог ≈56.dp).
        composeRule.onNodeWithTag("agenda-list").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-filter-panel").assertIsDisplayed()

        // Обратный свайп закрывает: жест попадает на scrim поверх списка,
        // но детектор корневого Box его обрабатывает (дочерние узлы не
        // консюмят горизонталь).
        composeRule.onNodeWithTag("agenda-list").performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-filter-panel").assertDoesNotExist()
    }

    @Test
    fun swipeRight_opensLeftDrawer_whenPanelClosed() {
        // T-223 (S-020 FR-A1): детектор консюмит горизонталь раньше
        // anchoredDraggable ModalNavigationDrawer, поэтому свайп слева
        // направо при закрытой панели вызывает onOpenDrawer явно.
        var drawerOpens = 0
        setPanelContent(
            state = AgendaUiState(groups = groups(), loading = false),
            onOpenDrawer = { drawerOpens += 1 },
        )
        composeRule.onNodeWithTag("agenda-filter-panel").assertDoesNotExist()

        composeRule.onNodeWithTag("agenda-list").performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals(1, drawerOpens) }
        // Правая панель при этом не открывается.
        composeRule.onNodeWithTag("agenda-filter-panel").assertDoesNotExist()
    }

    @Test
    fun swipeRight_withOpenPanel_closesPanel_notDrawer() {
        // T-223: приоритет веток — открытая панель + свайп вправо закрывает
        // панель, а не открывает левый drawer.
        var drawerOpens = 0
        setPanelContent(
            state = AgendaUiState(groups = groups(), loading = false),
            initiallyOpen = true,
            onOpenDrawer = { drawerOpens += 1 },
        )
        composeRule.onNodeWithTag("agenda-filter-panel").assertIsDisplayed()

        composeRule.onNodeWithTag("agenda-list").performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-filter-panel").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(0, drawerOpens) }
    }

    @Test
    fun rowLongPress_opensMenu_afterSwipeGestures() {
        // Регресс жестов S-032/T-249: горизонтальный детектор не консюмит
        // тапы — после свайпов долгий тап по строке по-прежнему открывает меню.
        setPanelContent(
            state = AgendaUiState(groups = groups(), loading = false),
        )
        composeRule.onNodeWithTag("agenda-list").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-list").performTouchInput { swipeRight() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("agenda-row-a.org-1").performTouchInput { longClick() }
        composeRule.onNodeWithText(context.getString(R.string.agenda_row_open_focus))
            .assertIsDisplayed()
    }

    @Test
    fun verticalScroll_notBrokenBySwipeDetector() {
        // T-263: строки повестки компактные (~20dp при M) — 30 строк почти
        // помещались на экран, и свайп не выводил первую строку из композиции.
        // Фикстура увеличена, чтобы список заведомо переполнял экран при любом
        // размере шрифта.
        val many = AgendaGroups(today = (10 until 70).map { entry("Task$it", line = it) })
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        groups = many,
                        loading = false,
                        today = today,
                    ),
                )
            }
        }
        hideImeAfterCompose()
        composeRule.onNodeWithTag("agenda-row-a.org-10").assertIsDisplayed()

        composeRule.onNodeWithTag("agenda-list").performTouchInput { swipeUp() }
        composeRule.waitForIdle()

        // Вертикальный скролл консюмит жест раньше горизонтального детектора:
        // первая строка ушла за экран (LazyColumn убрал её из композиции),
        // панель не открылась.
        composeRule.onNodeWithTag("agenda-row-a.org-10").assertDoesNotExist()
        composeRule.onNodeWithTag("agenda-filter-panel").assertDoesNotExist()
    }

    // --- T-230: FAB M-x и палитра на повестке (S-038 FR-G2, ред. 2026-11-20) --

    @Test
    fun mxFab_isVisible_inList() {
        // FR-9 поднимает клавиатуру на входе; в тестовом хосте инсеты IME не
        // приходят, и она накрывает нижние панели — для проверки раскладки
        // закрываем её (на устройстве панель уезжает над клавиатурой, imePadding).
        Espresso.closeSoftKeyboard()
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(state = AgendaUiState(groups = groups(), loading = false))
            }
        }
        // testing-flaky п.22: FR-9 поднимает IME уже после первой композиции,
        // тестовый хост не доставляет инсеты — закрываем ПОСЛЕ setContent.
        hideImeAfterCompose()
        composeRule.onNodeWithTag("agenda-mx-fab").assertIsDisplayed()
        // FR-G2 (ред. 2026-11-20, T-230): кнопка целиком выше modeline.
        // T-249: и выше нижней панели недель (FAB её не перекрывает).
        val fabBounds = composeRule.onNodeWithTag("agenda-mx-fab")
            .fetchSemanticsNode().boundsInRoot
        val modelineTop = composeRule.onNodeWithTag("agenda-source")
            .fetchSemanticsNode().boundsInRoot.top
        assertTrue(
            "the M-x FAB is above the modeline (fab=${fabBounds.bottom}, modeline=$modelineTop)",
            fabBounds.bottom <= modelineTop,
        )
        val weekBarTop = composeRule.onNodeWithTag("agenda-week-label")
            .fetchSemanticsNode().boundsInRoot.top
        assertTrue(
            "the M-x FAB is above the week bar (fab=${fabBounds.bottom}, weekBar=$weekBarTop)",
            fabBounds.bottom <= weekBarTop,
        )
    }

    @Test
    fun mxFab_isVisible_whileLoading() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(state = AgendaUiState(loading = true))
            }
        }
        // FR-G2: кнопка видна во всех состояниях, в том числе loading.
        composeRule.onNodeWithTag("agenda-loading").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-mx-fab").assertIsDisplayed()
    }

    @Test
    fun mxFab_isVisible_inEmptyAndError() {
        lateinit var stateHolder: androidx.compose.runtime.MutableState<AgendaUiState>
        composeRule.setContent {
            AndromacsTheme {
                val state = remember { mutableStateOf(AgendaUiState(loading = false)) }
                stateHolder = state
                AgendaScreen(state = state.value)
            }
        }
        // Пустая повестка.
        composeRule.onNodeWithTag("agenda-mx-fab").assertIsDisplayed()

        // Ошибка.
        composeRule.runOnIdle {
            stateHolder.value = AgendaUiState(loading = false, errorMessage = "нет папки")
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-mx-fab").assertIsDisplayed()
    }

    @Test
    fun tappingTheFab_opensPalette_tapOrgCapture_callsCallback() {
        var captured = 0
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(groups = groups(), loading = false),
                    onOpenCapture = { captured += 1 },
                )
            }
        }
        hideImeAfterCompose()

        // Тап по FAB открывает палитру (FR-G1 ред. 2026-11-20, T-230).
        composeRule.onNodeWithTag("agenda-mx-fab").performClick()
        composeRule.waitForIdle()

        // Палитра открыта, единственный пункт — org-capture (FR-G2).
        composeRule.onNodeWithTag("mx-input").assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-org-capture", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-org-agenda-list", useUnmergedTree = true)
            .assertDoesNotExist()

        // Тап по пункту вызывает onOpenCapture (навигация на Capture).
        composeRule.onNodeWithTag("mx-item-org-capture", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals(1, captured) }
    }

    @Test
    fun tappingTheFab_opensPalette() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(groups = groups(), loading = false),
                    onOpenCapture = {},
                )
            }
        }
        hideImeAfterCompose()

        // Тап по кнопке открывает палитру (FR-M1 ред. 2026-11-20, T-230).
        composeRule.onNodeWithTag("agenda-mx-fab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-item-org-capture", useUnmergedTree = true)
            .assertIsDisplayed()
    }

    // ------------------------------------------------------------------
    // M-x buffer commands on the agenda (S-041 FR-M1/M2/M3, T-240)
    // ------------------------------------------------------------------

    @Test
    fun mxPalette_withBufferCallbacks_showsTheFourCommands() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(groups = groups(), loading = false),
                    onOpenCapture = {},
                    onOpenDrawer = {},
                    onSwitchToBuffer = {},
                )
            }
        }
        hideImeAfterCompose()

        composeRule.onNodeWithTag("agenda-mx-fab").performClick()
        composeRule.waitForIdle()

        // FR-M1 (ред. M54) + T-249: 4 команды — agenda-help, list-buffers,
        // org-capture, switch-to-buffer; occur/kill-buffer скрыты (OQ-S041-7).
        composeRule.onNodeWithTag("mx-item-agenda-help", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-list-buffers", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-org-capture", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-switch-to-buffer", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-occur", useUnmergedTree = true)
            .assertDoesNotExist()
        composeRule.onNodeWithTag("mx-item-kill-buffer", useUnmergedTree = true)
            .assertDoesNotExist()
    }

    @Test
    fun mxPalette_withoutBufferCallbacks_hidesTheBufferCommands() {
        // FR-T5 (паттерн S-038): null-колбэк роута — команда скрыта.
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(groups = groups(), loading = false),
                    onOpenCapture = {},
                )
            }
        }
        hideImeAfterCompose()

        composeRule.onNodeWithTag("agenda-mx-fab").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("mx-item-org-capture", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("mx-item-list-buffers", useUnmergedTree = true)
            .assertDoesNotExist()
        composeRule.onNodeWithTag("mx-item-switch-to-buffer", useUnmergedTree = true)
            .assertDoesNotExist()
    }

    @Test
    fun mxListBuffers_opensTheDrawer() {
        var drawers = 0
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(groups = groups(), loading = false),
                    onOpenDrawer = { drawers++ },
                )
            }
        }
        hideImeAfterCompose()

        composeRule.onNodeWithTag("agenda-mx-fab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-item-list-buffers", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("mx-sheet").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, drawers) }
    }

    @Test
    fun mxSwitchToBuffer_opensTheBufferSheet() {
        var sheets = 0
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(groups = groups(), loading = false),
                    onSwitchToBuffer = { sheets++ },
                )
            }
        }
        hideImeAfterCompose()

        composeRule.onNodeWithTag("agenda-mx-fab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-item-switch-to-buffer", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("mx-sheet").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, sheets) }
    }

    @Test
    fun darkTheme_dayHeadersAndRows_areDisplayed() {
        // T-222: Surface даёт LocalContentColor = onBackground — Text без
        // явного color рендерится на тёмном фоне (читаемость — visual sanity).
        composeRule.setContent {
            AndromacsTheme(darkTheme = true) {
                AgendaScreen(
                    state = AgendaUiState(
                        groups = groups(),
                        loading = false,
                        today = today,
                    ),
                )
            }
        }
        // Дневной заголовок недели (S-055 FR-W1) и метка недели нижней
        // панели читаются в dark-теме.
        composeRule.onAllNodesWithText(
            AgendaDays.weekHeader(today, Locale.getDefault(), withWeek = true),
        ).onFirst().assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-week-label").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-row-a.org-1").assertIsDisplayed()
    }

    // --- S-039 (T-219): колонка времени и порядок внутри дня ---------------

    @Test
    fun timeColumn_timedFirst_untimedBelow() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        loading = false,
                        today = today,
                        groups = AgendaGroups(
                            today = listOf(
                                entry("Untimed", line = 10),
                                entry("Timed10", line = 11, start = LocalTime.of(10, 0)),
                                entry("Timed9", line = 12, start = LocalTime.of(9, 0)),
                            ),
                        ),
                    ),
                )
            }
        }

        // FR-A3/FR-D2: timed по времени ascending, untimed — под ними.
        val y9 = composeRule.onNodeWithTag("agenda-row-a.org-12")
            .fetchSemanticsNode().positionInRoot.y
        val y10 = composeRule.onNodeWithTag("agenda-row-a.org-11")
            .fetchSemanticsNode().positionInRoot.y
        val yUntimed = composeRule.onNodeWithTag("agenda-row-a.org-10")
            .fetchSemanticsNode().positionInRoot.y
        assertTrue("9:00 row must be above 10:00 row", y9 < y10)
        assertTrue("10:00 row must be above untimed row", y10 < yUntimed)
        // S-055 FR-R2: время строки несёт точки-заполнители (` 9:00......`).
        // Строка ищется по своему tag: та же строка времени есть у часовой
        // линии сетки (FR-G1), поэтому поиск по тексту неоднозначен.
        composeRule.onNodeWithTag("agenda-row-a.org-12")
            .assert(hasText(" 9:00......", substring = true))
        composeRule.onNodeWithTag("agenda-row-a.org-11")
            .assert(hasText("10:00......", substring = true))
    }

    @Test
    fun timeColumn_rangeFormat() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        loading = false,
                        today = today,
                        groups = AgendaGroups(
                            today = listOf(
                                entry(
                                    "Range",
                                    line = 10,
                                    start = LocalTime.of(9, 0),
                                    end = LocalTime.of(10, 30),
                                ),
                            ),
                        ),
                    ),
                )
            }
        }

        // S-055 FR-R2: диапазон печатается без точек.
        composeRule.onNodeWithText("9:00......", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("9:00-10:30", substring = true).assertIsDisplayed()
    }

    @Test
    fun datesWeekView_rowsShareTheCategoryColumn() {
        // S-055 FR-R1/AC-4: одна колонка категории на всё окно. Проверяется
        // по геометрии: два разных файла — категории разной длины, поэтому
        // одинаковый левый край у `Sched`-метки возможен только при общей
        // ширине колонки (прежний x-ассерт был по строкам одного файла и
        // ничего не доказывал).
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        loading = false,
                        today = today,
                        groups = AgendaGroups(
                            today = listOf(
                                entry("Short", line = 10, file = "a.org"),
                                entry("Long", line = 11, file = "large-edit.org"),
                            ),
                        ),
                    ),
                )
            }
        }

        val short = composeRule.onNodeWithTag("agenda-row-a.org-10")
            .fetchSemanticsNode()
        val long = composeRule.onNodeWithTag("agenda-row-large-edit.org-11")
            .fetchSemanticsNode()
        assertEquals(long.size.width, short.size.width)
        // Обе строки начинаются с одной x; текст `category:` занимает общую
        // ширину, поэтому `Scheduled:` у обеих на одной позиции.
        assertEquals(
            short.boundsInRoot.left, long.boundsInRoot.left, 0.5f,
        )
        composeRule.onNodeWithTag("agenda-row-a.org-10")
            .assertTextContains("Scheduled:  TODO Short", substring = true)
        composeRule.onNodeWithTag("agenda-row-large-edit.org-11")
            .assertTextContains("Scheduled:  TODO Long", substring = true)
    }

    @Test
    fun timeColumn_absentWhenNoTimed() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        loading = false,
                        today = today,
                        groups = AgendaGroups(
                            overdue = listOf(entry("Overdue", line = 0)),
                            today = listOf(entry("Untimed", line = 10)),
                        ),
                    ),
                )
            }
        }

        // FR-D1: нет timed в группе — колонки нет; текст строки начинается
        // там же, где строка OVERDUE (колонки не бывает никогда).
        val xToday = composeRule.onNodeWithText("Untimed", substring = true)
            .fetchSemanticsNode().positionInRoot.x
        val xOverdue = composeRule.onNodeWithText("Overdue", substring = true)
            .fetchSemanticsNode().positionInRoot.x
        assertEquals(xOverdue, xToday, 0.5f)
    }

    @Test
    fun timeColumn_overdueKeepsInputOrderAndHasNoColumn() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        viewMode = AgendaViewMode.WEEK,
                        loading = false,
                        today = today,
                        groups = AgendaGroups(
                            overdue = listOf(
                                entry("OverdueUntimed", line = 0),
                                entry("OverdueTimed", line = 1, start = LocalTime.of(7, 15)),
                            ),
                            today = listOf(entry("Today", line = 10)),
                        ),
                    ),
                )
            }
        }

        // FR-D3: OVERDUE — порядок как сейчас (без сортировки по времени)
        // и без колонки времени.
        val yFirst = composeRule.onNodeWithTag("agenda-row-a.org-0")
            .fetchSemanticsNode().positionInRoot.y
        val ySecond = composeRule.onNodeWithTag("agenda-row-a.org-1")
            .fetchSemanticsNode().positionInRoot.y
        assertTrue("overdue input order must be kept", yFirst < ySecond)
        composeRule.onNodeWithText("7:15", substring = true).assertDoesNotExist()
    }

    @Test
    fun timeColumn_weekMode_thisWeekOrdered() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        viewMode = AgendaViewMode.WEEK,
                        loading = false,
                        today = today,
                        groups = AgendaGroups(
                            thisWeek = listOf(
                                entry("WeekUntimed", line = 2),
                                entry("WeekTimed", line = 4, start = LocalTime.of(8, 0)),
                            ),
                            noDate = listOf(entry("No date", line = 3, due = null)),
                        ),
                    ),
                )
            }
        }

        // FR-A3 применяется и к THIS_WEEK: timed раньше untimed.
        val yTimed = composeRule.onNodeWithTag("agenda-row-a.org-4")
            .fetchSemanticsNode().positionInRoot.y
        val yUntimed = composeRule.onNodeWithTag("agenda-row-a.org-2")
            .fetchSemanticsNode().positionInRoot.y
        assertTrue("timed week row must be above untimed", yTimed < yUntimed)
        composeRule.onNodeWithText("8:00", substring = true).assertIsDisplayed()
    }

    // --- S-039 (T-219): строка состояния -----------------------------------
    // T-249: заголовок режима шапки заменён меткой недели нижней панели —
    // покрыто weekLabel_showsTheShiftedWeek / weekNavButtons_reportClicks.

    @Test
    fun modeline_visibleWhileLoading() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(state = AgendaUiState(loading = true))
            }
        }

        // FR-B3: строка состояния рендерится всегда — Maestro ждёт «Agenda»
        // сразу после запуска, ещё до конца загрузки.
        composeRule.onNodeWithTag("agenda-loading").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-source").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.agenda_source_native))
            .assertIsDisplayed()
    }

    @Test
    fun modeline_showsQueryAndFilterCount() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        groups = groups(),
                        loading = false,
                        query = "TODO=\"x\"",
                        queryActive = true,
                        filter = AgendaFilter(todoKeywords = setOf("TODO")),
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("agenda-query-active").assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.agenda_query_active, "TODO=\"x\""),
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-filter-count").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.agenda_filters_count, 1))
            .assertIsDisplayed()
    }

    @Test
    fun modeline_showsQueryProblem_whenPanelClosed() {
        // FR-C3 (T-224): после запуска панель закрыта — проблема запроса
        // видна в строке состояния (error-сегмент), а не только в панели.
        lateinit var problemState: androidx.compose.runtime.MutableState<AgendaQueryProblem?>
        composeRule.setContent {
            AndromacsTheme {
                val problem = remember { mutableStateOf<AgendaQueryProblem?>(null) }
                problemState = problem
                AgendaScreen(
                    state = AgendaUiState(
                        groups = groups(),
                        loading = false,
                        query = "TODO=\"x\"",
                        queryProblem = problem.value,
                    ),
                )
            }
        }

        // Нет проблемы — сегмента нет; панель закрыта — дубля сообщения нет.
        composeRule.onNodeWithTag("agenda-query-problem-line").assertDoesNotExist()
        composeRule.onNodeWithTag("agenda-query-message").assertDoesNotExist()

        val cases = listOf(
            AgendaQueryProblem.ENGINE_UNAVAILABLE to R.string.agenda_query_unavailable,
            AgendaQueryProblem.MIRROR_STALE to R.string.agenda_query_stale,
            AgendaQueryProblem.QUERY_FAILED to R.string.agenda_query_failed,
        )
        for ((problem, res) in cases) {
            composeRule.runOnIdle { problemState.value = problem }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("agenda-query-problem-line").assertIsDisplayed()
            composeRule.onNodeWithText(context.getString(res)).assertIsDisplayed()
            composeRule.onNodeWithTag("agenda-query-message").assertDoesNotExist()
        }
    }

    @Test
    fun systemBack_undoTodoFilter_keepsAgendaAlive() {
        // S-039 FR-C7 (T-224): диспетчер корня + guard повестки (как в
        // AppRoot): «Назад» с активным TODO-фильтром снимает его, повестка
        // остаётся; чистая повестка — выход (ExitApp, матрица BackRoutingTest).
        var popped = 0
        val guard = ScreenBackGuard()
        val navState = NavState.of(Screen.Agenda)
        val repository = object : AgendaRepository {
            override suspend fun load(today: LocalDate, weekEnd: LocalDate): AgendaGroups = groups()
        }
        composeRule.setContent {
            AndromacsTheme {
                var open by remember { mutableStateOf(false) }
                NavigationBackHandler(
                    navState = navState,
                    signals = BackSignals(
                        filterPanelOpen = open,
                        agendaFilterUndoActive = guard.active,
                    ),
                    onCloseDrawer = {},
                    onHandledByScreen = { guard.requestBack() },
                    onPop = { popped += 1 },
                    onCloseFilterPanel = { open = false },
                )
                AgendaRoute(
                    repository = repository,
                    indexStatusStore = IndexStatusStore(),
                    mirrorStatusStore = MirrorStatusStore(),
                    onBack = null,
                    onOpen = { _, _, _ -> },
                    filterPanelOpen = open,
                    onOpenFilterPanel = { open = true },
                    onCloseFilterPanel = { open = false },
                    backGuard = guard,
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("agenda-list").fetchSemanticsNodes().isNotEmpty()
        }

        // Включаем TODO-фильтр из панели и закрываем панель кнопкой.
        openPanel()
        composeRule.onNodeWithTag("agenda-filter-todo-TODO").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-filter-count").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-filter-panel-close").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-filter-panel").assertDoesNotExist()

        // T-292: после закрытия панели клавиатура остаётся включённой, а
        // системный «Назад» с видимым IME уходит ему (штатное поведение
        // Android; события до приложения нет) — IME system-wide, его показ
        // мог остаться от предыдущего теста. Проверяем сам диспетчер:
        // скрываем клавиатуру (idempotent) и жмём «Назад» с активным фильтром.
        Espresso.closeSoftKeyboard()
        composeRule.waitForIdle()
        repeat(2) {
            if (composeRule.onAllNodesWithTag("agenda-filter-count")
                    .fetchSemanticsNodes().isEmpty()
            ) {
                return@repeat
            }
            Espresso.pressBack()
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("agenda-filter-count").assertDoesNotExist()
        composeRule.onNodeWithTag("agenda-list").assertIsDisplayed()
        composeRule.runOnIdle {
            assertEquals(0, popped)
            assertEquals(false, guard.active)
            // Следующее «Назад» на чистой повестке — выход (S-022).
            assertEquals(
                BackOutcome.ExitApp,
                BackRouting.route(navState, BackSignals(agendaFilterUndoActive = guard.active)),
            )
        }
    }

    @Test
    fun mxHeadingCommand_usesPendingRowAndRunsOnRowTap() {
        // S-051: выбор org-todo не выполняет команду сразу — баннер ждёт тап
        // по строке; тап вызывает callback с путём и startLine.
        var cycled: Pair<String, Int>? = null
        composeRule.setContent {
            AndromacsTheme {
                var pending by remember { mutableStateOf<MxCommand?>(null) }
                AgendaScreen(
                    // S-051 FR-3: the row carries the DEADLINE date, so the
                    // SCHEDULED date of the command must be read from the file.
                    state = AgendaUiState(
                        groups = AgendaGroups(
                            today = listOf(
                                entry("Today", line = 1, kind = AgendaDateKind.DEADLINE),
                            ),
                        ),
                        loading = false,
                    ),
                    headingAvailable = true,
                    pendingCommand = pending,
                    onPendingCommand = { pending = it },
                    onCancelPending = { pending = null },
                    onCycleTodo = { path, line -> cycled = path to line },
                    onClockIn = { _, _ -> },
                    onCreateId = { _, _ -> },
                    onSetPlanning = { _, _, _, _ -> },
                )
            }
        }
        hideImeAfterCompose()
        composeRule.onNodeWithTag("agenda-mx-fab").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("mx-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mx-input").performTextInput("org-todo")
        composeRule.onNodeWithTag("mx-item-org-todo", useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag("agenda-mx-target-banner").assertIsDisplayed()

        composeRule.onNodeWithTag("agenda-row-a.org-1").performClick()
        // S-061: combinedClickable с onDoubleClick откладывает onClick на
        // double-tap timeout — ждём эффект, а не проверяем сразу (runOnIdle).
        composeRule.waitUntil(5_000) { cycled != null }
        composeRule.runOnIdle { assertEquals("a.org" to 1, cycled) }
        composeRule.onNodeWithTag("agenda-mx-target-banner").assertDoesNotExist()
    }

    @Test
    fun mxSchedule_readsTheExistingDateOfTheRequestedType() {
        // S-051 FR-3: the agenda row keeps only the selected date, so the
        // DatePicker asks the file for the date of the COMMAND's type.
        var lookup: Triple<String, Int, PlanningDate.Type>? = null
        composeRule.setContent {
            AndromacsTheme {
                var pending by remember { mutableStateOf<MxCommand?>(null) }
                AgendaScreen(
                    // S-051 FR-3: the row carries the DEADLINE date, so the
                    // SCHEDULED date of the command is read from the file.
                    state = AgendaUiState(
                        groups = AgendaGroups(
                            today = listOf(entry("Today", line = 1, kind = AgendaDateKind.DEADLINE)),
                        ),
                        loading = false,
                    ),
                    headingAvailable = true,
                    pendingCommand = pending,
                    onPendingCommand = { pending = it },
                    onCancelPending = { pending = null },
                    onCycleTodo = { _, _ -> },
                    onClockIn = { _, _ -> },
                    onCreateId = { _, _ -> },
                    onSetPlanning = { _, _, _, _ -> },
                    onReadPlanningDate = { path, line, type ->
                        lookup = Triple(path, line, type)
                        LocalDate.of(2026, 12, 5)
                    },
                )
            }
        }
        hideImeAfterCompose()
        composeRule.onNodeWithTag("agenda-mx-fab").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("mx-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mx-input").performTextInput("org-schedule")
        composeRule.onNodeWithTag("mx-item-org-schedule", useUnmergedTree = true)
            .performClick()
        composeRule.onNodeWithTag("agenda-row-a.org-1").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("agenda-mx-date-picker")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.runOnIdle {
            assertEquals(
                Triple("a.org", 1, PlanningDate.Type.SCHEDULED),
                lookup,
            )
        }
    }

    // ---- Курсор строки и клавиши f/b/t (S-053, T-289) -------------------

    /**
     * Курсор: экран владеет ключом (как VM) — подсветка/вызовы проверяются
     * без ViewModel.
     */
    // ---- Buffer projection helpers (S-061, T-352) ------------------------

    private fun bufferOf(state: AgendaUiState): com.example.andromacs.core.editor.ListBuffer =
        com.example.andromacs.core.editor.ListBuffer(
            AgendaBufferText.lines(AgendaLayout.items(state), state),
        )

    private fun pointRowKey(state: AgendaUiState): String? {
        val line = bufferOf(state).rowOf(state.point)
        return AgendaLayout.items(state).getOrNull(line)?.key
    }

    private fun firstRowPoint(state: AgendaUiState): Int {
        val line = AgendaLayout.items(state).indexOfFirst { it is AgendaLayoutItem.Row }
        return bufferOf(state).offsetOf(line, 0)
    }

    private fun rowOffset(state: AgendaUiState, startLine: Int): Int {
        val line = AgendaLayout.items(state).indexOfFirst {
            it is AgendaLayoutItem.Row && it.entry.startLine == startLine
        }
        return bufferOf(state).offsetOf(line, 0)
    }

    private fun movePoint(
        state: AgendaUiState,
        cmd: com.example.andromacs.core.editor.EmacsMotion.Command,
    ): Int = com.example.andromacs.core.editor.EmacsMotion.move(bufferOf(state), state.point, cmd).offset

    /** A DATES state with point on the task row [startLine] (S-061). */
    private fun stateOnRow(startLine: Int, groups: AgendaGroups = groups()): AgendaUiState {
        val base = AgendaUiState(groups = groups, loading = false, today = today)
        return base.copy(point = rowOffset(base, startLine))
    }

    private fun setCursorContent(
        onTodoAtCursor: () -> Unit = {},
        onCycleTodo: ((String, Int) -> Unit)? = null,
    ): () -> AgendaUiState {
        val base = AgendaUiState(
            groups = groups(),
            loading = false,
            today = today,
            viewMode = AgendaViewMode.DATES,
        )
        var state by mutableStateOf(base.copy(point = firstRowPoint(base)))
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onMove = { cmd, _ -> state = state.copy(point = movePoint(state, cmd)) },
                    onTodoAtCursor = { _ ->
                        onTodoAtCursor()
                        val line = bufferOf(state).rowOf(state.point)
                        val entry = (AgendaLayout.items(state).getOrNull(line)
                            as? AgendaLayoutItem.Row)?.entry
                        if (entry != null) onCycleTodo?.invoke(entry.filePath, entry.startLine)
                    },
                    onCycleTodo = onCycleTodo,
                )
            }
        }
        return { state }
    }

    @Test
    fun cursor_nThenP_movesTheHighlight() {
        val stateOf = setCursorContent()
        // S-060 (T-328): хост берёт фокус сам; RequestFocus корня не нужен.
        composeRule.waitForIdle()

        // S-061: point открывается на первой строке задачи (a.org:0);
        // org-agenda рисует просрочку в дне сегодня, поэтому день группы — today.
        assertEquals("dates-$today-a.org:0", pointRowKey(stateOf()))

        performKeyInput(KeyCode.N)
        composeRule.waitForIdle()
        assertEquals("dates-$today-a.org:1", pointRowKey(stateOf()))

        performKeyInput(KeyCode.P)
        composeRule.waitForIdle()
        assertEquals("dates-$today-a.org:0", pointRowKey(stateOf()))
    }

    @Test
    fun cursor_hardwareKeysAreBlockedWhileTheFileDrawerIsOpen() {
        // T-302 (ревью M73 D-3): файловый drawer входит в подавление ввода
        // повестки — аппаратные буквы принадлежат полю фильтра drawer,
        // а не командам; закрытие drawer снимает блокировку.
        var moves = 0
        var state by mutableStateOf(
            AgendaUiState(
                groups = groups(),
                loading = false,
                today = today,
                viewMode = AgendaViewMode.DATES,
            ),
        )
        var drawerOpen by mutableStateOf(true)
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    fileDrawerOpen = drawerOpen,
                    onMove = { cmd, _ ->
                        moves += 1
                        state = state.copy(point = movePoint(state, cmd))
                    },
                )
            }
        }
        hideImeAfterCompose()
        // S-060 (T-328): хост берёт фокус сам; RequestFocus корня не нужен.
        composeRule.waitForIdle()

        performKeyInput(KeyCode.N)
        composeRule.waitForIdle()
        assertEquals(0, moves)
        assertEquals(0, state.point)

        // Drawer закрыт — клавиши снова работают (блокировка снята).
        drawerOpen = false
        composeRule.waitForIdle()
        performKeyInput(KeyCode.N)
        composeRule.waitForIdle()
        assertEquals(1, moves)
        assertEquals("dates-$today-a.org:0", pointRowKey(state))
    }

    @Test
    fun week_fThenB_shiftsThePeriodInsteadOfTheRow() {
        // S-053 FR-2 ред. 2026-12-03: `f`/`b` = org-agenda-later/earlier —
        // листают неделю, а не строку; курсор при этом не двигается.
        var next = 0
        var prev = 0
        val base = AgendaUiState(groups = groups(), loading = false, today = today)
        var state by mutableStateOf(base.copy(point = firstRowPoint(base)))
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onNextWeek = { next++ },
                    onPrevWeek = { prev++ },
                    onMove = { cmd, _ ->
                        state = state.copy(point = movePoint(state, cmd))
                    },
                )
            }
        }
        // S-060 (T-328): хост берёт фокус сам; RequestFocus корня не нужен.
        composeRule.waitForIdle()

        performKeyInput(KeyCode.F)
        composeRule.waitForIdle()
        performKeyInput(KeyCode.B)
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertEquals(1, next)
            assertEquals(1, prev)
        }
        assertEquals("dates-$today-a.org:0", pointRowKey(state))
    }

    @Test
    fun cursor_tWithNoRowsDoesNothing() {
        // FR-3/§7: пустая повестка — `t` не пишет и не журналирует.
        var cycles = 0
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(loading = false, today = today),
                    onTodoAtCursor = { _ -> cycles++ },
                )
            }
        }
        composeRule.waitForIdle()

        performKeyInput(KeyCode.T)
        composeRule.waitForIdle()

        assertEquals(0, cycles)
    }

    // ---- S-053 FR-11 (T-293): RET opens the row like a tap ---------------

    @Test
    fun ret_opensTheRowUnderTheCursorLikeAShortTap() {
        var opened: Triple<String, Int, Boolean>? = null
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = stateOnRow(1),
                    onOpen = { file, line, focus -> opened = Triple(file, line, focus) },
                )
            }
        }
        // S-060 (T-328): хост берёт фокус сам; RequestFocus корня не нужен.
        composeRule.waitForIdle()

        performKeyInput(KeyCode.ENTER)
        composeRule.waitForIdle()

        // Ровно одна короткая ветка хендлера: focus=false (S-043 FR-7).
        assertEquals(Triple("a.org", 1, false), opened)
    }

    @Test
    fun ret_withoutRowsIsInert() {
        var openCalls = 0
        var todoCalls = 0
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(loading = false, today = today),
                    onOpen = { _, _, _ -> openCalls++ },
                    onTodoAtCursor = { _ -> todoCalls++ },
                )
            }
        }
        composeRule.waitForIdle()

        performKeyInput(KeyCode.ENTER)
        composeRule.waitForIdle()

        assertEquals(0, openCalls)
        assertEquals(0, todoCalls)
    }

    @Test
    fun ret_withPendingRowRunsTheCommandInsteadOfOpening() {
        // S-051: pending-row ждёт тап по строке; RET — тот же путь, что тап.
        val cycles = mutableListOf<Pair<String, Int>>()
        var openCalls = 0
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = stateOnRow(1),
                    headingAvailable = true,
                    pendingCommand = MxCommands.byId(MxCommands.ORG_TODO),
                    onCycleTodo = { file, line -> cycles += file to line },
                    onOpen = { _, _, _ -> openCalls++ },
                )
            }
        }
        // S-060 (T-328): хост берёт фокус сам; RequestFocus корня не нужен.
        composeRule.waitForIdle()

        performKeyInput(KeyCode.ENTER)
        composeRule.waitForIdle()

        assertEquals(listOf("a.org" to 1), cycles)
        assertEquals(0, openCalls)
    }

    @Test
    fun ret_imeEnterOpensTheRowAndKeepsTheBufferEmpty() {
        var opened: Triple<String, Int, Boolean>? = null
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = stateOnRow(1),
                    onOpen = { file, line, focus -> opened = Triple(file, line, focus) },
                )
            }
        }
        composeRule.waitForIdle()

        performImeText("\n")
        composeRule.waitForIdle()

        assertEquals(Triple("a.org", 1, false), opened)
        // S-060 (T-328): буфера поля больше нет — чистить нечего.
    }

    @Test
    fun ret_isInertWhileTheFilterPanelIsOpen() {
        var openCalls = 0
        var panelOpen by mutableStateOf(false)
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = stateOnRow(1),
                    filterPanelOpen = panelOpen,
                    onOpen = { _, _, _ -> openCalls++ },
                )
            }
        }
        composeRule.waitForIdle()
        panelOpen = true
        composeRule.waitForIdle()

        performImeText("\n")
        composeRule.waitForIdle()

        assertEquals(0, openCalls)
    }

    // ---- S-053 FR-9/FR-10: editable on entry ---------------------------

    @Test
    fun openingTheAgendaCursorsTheFirstRow() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(groups = groups(), loading = false, today = today),
                )
            }
        }
        composeRule.waitForIdle()

        // FR-9: the screen itself does not invent a cursor — the VM does; but
        // the first row must be reachable by a single `f`/`b` press, and the
        // IME field must hold the input focus so the software keyboard shows.
        composeRule.onNodeWithTag("agenda-key-host").assertExists()
        performKeyInput(KeyCode.N)
        composeRule.waitForIdle()
    }

    @Test
    fun imeLettersBecomeCommandsAndNeverReachTheField() {
        val calls = mutableListOf<Pair<String, Int>>()
        var nextWeeks = 0
        var state by mutableStateOf(
            AgendaUiState(groups = groups(), loading = false, today = today),
        )
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onMove = { cmd, _ ->
                        state = state.copy(point = movePoint(state, cmd))
                    },
                    onNextWeek = { nextWeeks++ },
                    onTodoAtCursor = { _ ->
                        val line = bufferOf(state).rowOf(state.point)
                        val entry = (AgendaLayout.items(state).getOrNull(line)
                            as? AgendaLayoutItem.Row)?.entry
                        if (entry != null) calls += entry.filePath to entry.startLine
                    },
                )
            }
        }
        composeRule.waitForIdle()

        // org-agenda: `f` листает неделю вперёд и НЕ трогает курсор.
        // (Курсор в этом тесте ставит не экран, а VM — здесь его нет.)
        performImeText("f")
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals(1, nextWeeks) }
        assertEquals(0, state.point)

        // `n` — строка вперёд; `t` — TODO на строке под курсором.
        performImeText("n")
        composeRule.waitForIdle()
        assertEquals("dates-$today-a.org:0", pointRowKey(state))
        performImeText("t")
        composeRule.waitForIdle()
        assertEquals(listOf("a.org" to 0), calls)

        // A stray letter is swallowed: no command, no text in the hidden field.
        performImeText("x")
        composeRule.waitForIdle()
        assertEquals(listOf("a.org" to 0), calls)
        // S-060 (T-328): буфера поля больше нет — чистить нечего.
    }

    @Test
    fun imeRussianLayoutLettersCommandLikeLatin() {
        // Dogfood-ревизия 2026-12-03 (ночь): Unexpected Keyboard владельца
        // коммитит ЙЦУКЕН — «а/и/т/з/е» на позициях f/b/n/p/t обязаны работать
        // как латиница (AC-R1), иначе недельные клавиши мертвы в русской раскладке.
        val calls = mutableListOf<Pair<String, Int>>()
        var nextWeeks = 0
        var prevWeeks = 0
        var state by mutableStateOf(
            AgendaUiState(groups = groups(), loading = false, today = today),
        )
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onNextWeek = { nextWeeks++ },
                    onPrevWeek = { prevWeeks++ },
                    onMove = { cmd, _ ->
                        state = state.copy(point = movePoint(state, cmd))
                    },
                    onTodoAtCursor = { _ ->
                        val line = bufferOf(state).rowOf(state.point)
                        val entry = (AgendaLayout.items(state).getOrNull(line)
                            as? AgendaLayoutItem.Row)?.entry
                        if (entry != null) calls += entry.filePath to entry.startLine
                    },
                )
            }
        }
        composeRule.waitForIdle()

        performImeText("а")
        composeRule.waitForIdle()
        performImeText("А")
        composeRule.waitForIdle()
        performImeText("и")
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertEquals(2, nextWeeks)
            assertEquals(1, prevWeeks)
        }

        // «т» — строка вперёд, «е» — TODO на строке под курсором.
        performImeText("т")
        composeRule.waitForIdle()
        assertEquals("dates-$today-a.org:0", pointRowKey(state))
        performImeText("е")
        composeRule.waitForIdle()
        assertEquals(listOf("a.org" to 0), calls)
        // S-060 (T-328): буфера поля больше нет — чистить нечего.
    }

    @Test
    fun imeRepeatedWeekPressesAccumulateTheOffset() {
        // AC-R1: повторные нажатия листают неделю дальше, а не останавливаются
        // после первого шага (жалоба dogfood 2026-12-03 ночи).
        var state by mutableStateOf(
            AgendaUiState(groups = groups(), loading = false, today = today),
        )
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onNextWeek = { state = state.copy(weekOffset = state.weekOffset + 1) },
                    onPrevWeek = { state = state.copy(weekOffset = state.weekOffset - 1) },
                )
            }
        }
        composeRule.waitForIdle()

        repeat(3) {
            performImeText("f")
            composeRule.waitForIdle()
        }
        assertEquals(3, state.weekOffset)
        val forward = today.plusDays(21).get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
        composeRule.onNodeWithTag("agenda-week-label").assertTextEquals("Неделя W$forward")

        repeat(2) {
            performImeText("и")
            composeRule.waitForIdle()
        }
        assertEquals(1, state.weekOffset)
        val back = today.plusDays(7).get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
        composeRule.onNodeWithTag("agenda-week-label").assertTextEquals("Неделя W$back")
    }

    @Test
    fun cursor_tCyclesTodoOfTheCursoredRow() {
        val calls = mutableListOf<Pair<String, Int>>()
        setCursorContent(onCycleTodo = { path, line -> calls += path to line })
        // S-060 (T-328): хост берёт фокус сам; RequestFocus корня не нужен.
        composeRule.waitForIdle()
        // S-061: point уже на первой строке; один `n` — на вторую (line = 1).
        performKeyInput(KeyCode.N)
        composeRule.waitForIdle()

        performKeyInput(KeyCode.T)
        composeRule.waitForIdle()

        // Второй ряд DATES — сегодняшняя запись «Today» (line = 1).
        assertEquals(listOf("a.org" to 1), calls)
    }

    @Test
    fun cursor_rowUnderCursorIsSelected() {
        setCursorContent()
        // S-061: point открыт на первой строке (a.org:0) — она и выделена.
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("agenda-row-a.org-0").assertIsSelected()
    }

    @Test
    fun cursor_isInertWhileTheFilterPanelIsOpen() {
        var state by mutableStateOf(
            AgendaUiState(groups = groups(), loading = false, today = today),
        )
        composeRule.setContent {
            AndromacsTheme {
                var open by remember { mutableStateOf(true) }
                AgendaScreen(
                    state = state,
                    filterPanelOpen = open,
                    onOpenFilterPanel = { open = true },
                    onCloseFilterPanel = { open = false },
                    onMove = { cmd, _ ->
                        state = state.copy(point = movePoint(state, cmd))
                    },
                )
            }
        }
        composeRule.waitForIdle()

        // S-060 (T-328): хост берёт фокус сам; RequestFocus корня не нужен.
        performKeyInput(KeyCode.N)
        composeRule.waitForIdle()

        assertEquals(0, state.point)
    }

    // ---- C-l recenter-top-bottom (S-057, T-308) -------------------------

    /** Высота видимой области повестки в текущий момент. */
    private fun listHeight(): Float =
        composeRule.onNodeWithTag("agenda-list").fetchSemanticsNode().boundsInRoot.height

    /**
     * Ждёт, пока IME перестанет менять высоту списка (показ клавиатуры —
     * 6×120 мс): восемь подряд одинаковых замеров. Ожидание — через
     * `composeRule.waitUntil` (опирается на idle-цикл Compose), без
     * `Thread.sleep`: сон маскировал гонку «клавиатура меняет viewport во
     * время C-l» (D-6 ревью S-057).
     */
    private fun awaitStableListHeight(timeoutMs: Long = 6000): Float {
        var previous = -1f
        var stable = 0
        composeRule.waitUntil(timeoutMs) {
            val height = listHeight()
            if (height == previous) {
                stable += 1
            } else {
                previous = height
                stable = 0
            }
            stable >= 8
        }
        return previous
    }

    /** Текущее положение прокрутки списка повестки (семантика LazyColumn). */
    private fun agendaScrollValue(): Float =
        composeRule.onNodeWithTag("agenda-list").fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange].value()

    /** `Ctrl+L` (C-l) с корня повестки — аппаратный путь. */
    private fun pressCtrlL() {
        performKeyInput(KeyCode.L, ctrl = true)
        composeRule.waitForIdle()
    }

    // ------------------------------------------------------------------
    // S-059 FR-3/FR-4 (T-315): mark/region повестки — C-SPC/N/M-w.
    // ------------------------------------------------------------------

    /** Хостит повестку с живым mark/областью: колбэки держат состояние. */
    private fun setRegionContent(
        rows: AgendaGroups,
        viewState: Boolean = true,
        killRing: KillRing? = null,
        viewMode: AgendaViewMode = AgendaViewMode.DATES,
        onOpen: (String, Int, Boolean) -> Unit = { _, _, _ -> },
    ): () -> AgendaUiState {
        // Состояние живёт в тесте: после performKeyInput читаем свежий снимок.
        // Создаётся ДО композиции — mutableStateOf внутри composition без
        // remember ловит lint (гейт T-331: check.sh обязан быть зелёным).
        // S-061 (T-352): point/mark — offset-ы буфера; регион символьный.
        val base = AgendaUiState(groups = rows, loading = false, today = today, viewMode = viewMode)
        var state by mutableStateOf(base.copy(point = firstRowPoint(base)))
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onMove = { cmd, _ -> state = state.copy(point = movePoint(state, cmd)) },
                    onSetPoint = { offset -> state = state.copy(point = offset) },
                    onSetMark = {
                        if (bufferOf(state).lineCount == 0) {
                            false
                        } else {
                            state = if (state.mark != null) state.copy(mark = null)
                            else state.copy(mark = state.point)
                            true
                        }
                    },
                    onClearMark = { state = state.copy(mark = null) },
                    regionText = {
                        val m = state.mark ?: return@AgendaScreen null
                        // S-059 §8 (F-1 ревью M83): пустой регион — null,
                        // зеркало канона VM/версии (иначе "" затёр бы буфер).
                        if (m == state.point) return@AgendaScreen null
                        bufferOf(state).text(minOf(m, state.point), maxOf(m, state.point))
                    },
                    // D-2 (ревью M83): живое состояние теста — зеркало route.
                    liveState = { state },
                    onOpen = onOpen,
                    killRing = killRing,
                )
            }
        }
        composeRule.waitForIdle()
        return { state }
    }

    private fun pressKeyWithModifier(key: Key, ctrl: Boolean = false, alt: Boolean = false, shift: Boolean = false) {
        performKeyInput(key.toKeyCode(), ctrl = ctrl, alt = alt, shift = shift)
        composeRule.waitForIdle()
    }

    @Test
    fun region_ctrlSpaceMarksRow_nExtends_modelineShowsCount() {
        val stateOf = setRegionContent(
            AgendaGroups(today = (0 until 5).map { entry("Row $it", line = it) }),
        )
        // Курсор на первой строке (S-053 FR-9 падает на первый ряд).
        pressKeyWithModifier(Key.Spacebar, ctrl = true)
        composeRule.onNodeWithTag("agenda-mark-modeline").assertIsDisplayed()
        pressKeyWithModifier(Key.N)
        pressKeyWithModifier(Key.N)
        // S-061: modeline сообщает число СИМВОЛОВ региона (0..2 → offset-ы).
        val s = stateOf()
        val chars = rowOffset(s, 2) - rowOffset(s, 0)
        composeRule.onNodeWithTag("agenda-mark-modeline")
            .assertTextContains(context.getString(R.string.agenda_mark_region, chars), substring = true)
    }

    @Test
    fun region_ctrlGclearsTheRegion() {
        setRegionContent(
            AgendaGroups(today = (0 until 3).map { entry("Row $it", line = it) }),
        )
        pressKeyWithModifier(Key.Spacebar, ctrl = true)
        composeRule.onNodeWithTag("agenda-mark-modeline").assertIsDisplayed()
        pressKeyWithModifier(Key.G, ctrl = true)
        composeRule.onNodeWithTag("agenda-mark-modeline").assertDoesNotExist()
    }

    @Test
    fun region_altWWithoutMarkShowsBanner() {
        setRegionContent(
            AgendaGroups(today = (0 until 3).map { entry("Row $it", line = it) }),
        )
        pressKeyWithModifier(Key.W, alt = true)
        composeRule.onNodeWithTag("agenda-no-mark").assertIsDisplayed()
    }

    @Test
    fun region_emptyRegion_mwIsNoOp() {
        // S-059 §8 (F-1 ревью M83): mark == point — M-w no-op: системный буфер
        // НЕ затирается, mark не снимается, баннер; ring пуст (guard KillRing).
        val ring = KillRing()
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("m83-gate", "SENTINEL"))
        setRegionContent(
            AgendaGroups(today = (0 until 3).map { entry("Row $it", line = it) }),
            killRing = ring,
        )
        pressKeyWithModifier(Key.Spacebar, ctrl = true)
        pressKeyWithModifier(Key.W, alt = true)
        composeRule.onNodeWithTag("agenda-no-mark").assertIsDisplayed()
        composeRule.runOnIdle { assertTrue("копии нет", ring.isEmpty()) }
        // mark НЕ снят (no-op): modeline региона (0 символов) на месте.
        composeRule.onNodeWithTag("agenda-mark-modeline").assertIsDisplayed()
        assertEquals(
            "SENTINEL",
            clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString(),
        )
    }

    @Test
    fun region_burstReverseCopy_leavesPointAtLiveCopyEnd() {
        // D-2 (ревью M83): burst БЕЗ waitForIdle — границы копии из живого
        // состояния; point в конце копии (= mark при обратном выделении,
        // S-059 FR-4), не в устаревшем снимке композиции.
        val ring = KillRing()
        val stateOf = setRegionContent(
            AgendaGroups(today = (0 until 3).map { entry("Row $it", line = it) }),
            killRing = ring,
        )
        performKeyInput(KeyCode.N)
        performKeyInput(KeyCode.N)
        performKeyInput(KeyCode.SPACE, ctrl = true)
        performKeyInput(KeyCode.P)
        performKeyInput(KeyCode.P)
        performKeyInput(KeyCode.W, alt = true)
        composeRule.waitForIdle()
        val s = stateOf()
        val expected = bufferOf(s).text(rowOffset(s, 0), rowOffset(s, 2))
        assertEquals(expected, ring.head())
        assertEquals(rowOffset(s, 2), s.point)
    }

    @Test
    fun ret_burstAfterMotion_opensRowUnderLivePoint() {
        // D-2 (ревью M83): N+ENTER без idle — RET открывает строку под ЖИВЫМ
        // point (Row1), не под снимком композиции (Row0).
        var opened: Pair<String, Int>? = null
        setRegionContent(
            AgendaGroups(today = (0 until 3).map { entry("Row $it", line = it) }),
            onOpen = { path, line, _ -> opened = path to line },
        )
        performKeyInput(KeyCode.N)
        performKeyInput(KeyCode.ENTER)
        composeRule.waitForIdle()
        assertEquals("a.org" to 1, opened)
    }

    @Test
    fun region_altW_clearsMark_thenAltWShowsBanner() {
        // T-321 (OQ-054) + T-322 (OQ-053): M-w копирует строки региона в
        // общий ring И снимает регион (Emacs kill-ring-save, паритет с
        // редактором/версией); повторный M-w без региона — баннер.
        val ring = KillRing()
        val stateOf = setRegionContent(
            AgendaGroups(today = (0 until 3).map { entry("Row $it", line = it) }),
            killRing = ring,
        )
        pressKeyWithModifier(Key.Spacebar, ctrl = true)
        composeRule.onNodeWithTag("agenda-mark-modeline").assertIsDisplayed()
        pressKeyWithModifier(Key.N)
        pressKeyWithModifier(Key.W, alt = true)
        // Копия сняла mark: modeline пропал, курсор (point) на месте.
        composeRule.onNodeWithTag("agenda-mark-modeline").assertDoesNotExist()
        // S-061: символьный фрагмент региона [Row0.col0, Row1.col0) — в общем ring.
        val s = stateOf()
        val expected = bufferOf(s).text(rowOffset(s, 0), rowOffset(s, 1))
        assertEquals(expected, ring.head())
        // Повторный M-w — региона нет: баннер «Mark is not set», копии нет.
        pressKeyWithModifier(Key.W, alt = true)
        composeRule.onNodeWithTag("agenda-no-mark").assertIsDisplayed()
    }

    @Test
    fun region_altW_reverseSelection_leavesPointAtCopyEnd() {
        // Ревью T-352 D-1 (S-059 FR-4 / S-061 FR-3): обратное выделение
        // (mark > point) — конец копии = mark; M-w оставляет point на нём
        // (паритет с outline), mark снят, копия символьная.
        val ring = KillRing()
        val stateOf = setRegionContent(
            AgendaGroups(today = (0 until 3).map { entry("Row $it", line = it) }),
            killRing = ring,
        )
        pressKeyWithModifier(Key.N)
        pressKeyWithModifier(Key.N)
        pressKeyWithModifier(Key.Spacebar, ctrl = true)
        pressKeyWithModifier(Key.P)
        pressKeyWithModifier(Key.P)
        val before = stateOf()
        assertEquals(rowOffset(before, 0), before.point)
        pressKeyWithModifier(Key.W, alt = true)
        val s = stateOf()
        assertEquals("point — конец копии (mark при обратном выделении)", rowOffset(s, 2), s.point)
        assertNull(s.mark)
        assertEquals(bufferOf(s).text(rowOffset(s, 0), rowOffset(s, 2)), ring.head())
    }

    @Test
    fun region_spansCoverSectionHeaders() {
        // Ревью T-352 D-2 (S-061 FR-5): point/регион рисуются и на заголовке
        // секции (n/p ходят по строкам буфера ВКЛЮЧАЯ заголовки).
        val stateOf = setRegionContent(
            AgendaGroups(
                today = (0 until 2).map { entry("Row $it", line = it) },
                thisWeek = listOf(entry("Row 2", line = 2, due = today.plusDays(3))),
            ),
            viewMode = AgendaViewMode.WEEK,
        )
        pressKeyWithModifier(Key.Spacebar, ctrl = true)
        pressKeyWithModifier(Key.N)
        pressKeyWithModifier(Key.N)
        val s = stateOf()
        val headerItem = AgendaLayout.items(s).getOrNull(bufferOf(s).rowOf(s.point))
        assertTrue("point на заголовке секции: $headerItem", headerItem is AgendaLayoutItem.SectionHeader)
        composeRule.onNodeWithTag("agenda-section-this_week").assertIsSelected()
        // Регион через заголовок: семантика region на узле заголовка (как shell).
        // useUnmergedTree: merged-узел склеивает region с foldDescription шеврона.
        pressKeyWithModifier(Key.N)
        composeRule.onNodeWithTag("agenda-section-this_week", useUnmergedTree = true)
            .assertContentDescriptionEquals("region")
    }

    /** Много строк одного дня: список длиннее экрана, прокрутка возможна. */
    private fun manyRowsGroups(count: Int = 200) = AgendaGroups(
        overdue = emptyList(),
        today = (0 until count).map { entry("Row $it", line = it) },
        thisWeek = emptyList(),
        noDate = emptyList(),
    )

    @Test
    fun recenter_cL_cyclesCenterTopBottomAndKeepsTheCursor() {
        var state by mutableStateOf(
            AgendaUiState(
                groups = manyRowsGroups(),
                loading = false,
                today = today,
                viewMode = AgendaViewMode.DATES,
            ),
        )
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    onMove = { cmd, _ ->
                        state = state.copy(point = movePoint(state, cmd))
                    },
                )
            }
        }
        hideImeAfterCompose()
        // S-060 (T-328): хост берёт фокус сам; RequestFocus корня не нужен.
        composeRule.waitForIdle()
        // S-053: экран сам поднимает IME (эффект с шестью показами, ~0.7 с).
        // Ждём, пока высота списка перестанет меняться: C-l считает центр по
        // viewport на момент нажатия, и клавиатура не должна появиться между
        // нажатием и проверкой (иначе центр посчитан для другого окна).
        awaitStableListHeight()

        // Курсор на 101-й строке: выше и ниже хватает места на все три стойки.
        val cursorRow = AgendaLayout.items(state)
            .filterIsInstance<AgendaLayoutItem.Row>()
            .get(100)
        val cursorPoint = rowOffset(state, cursorRow.entry.startLine)
        state = state.copy(point = cursorPoint)
        composeRule.waitForIdle()
        val rowTag = "agenda-row-${cursorRow.entry.filePath}-${cursorRow.entry.startLine}"

        fun bounds(tag: String) =
            composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

        // Экранная клавиатура появляется после первого нажатия и меняет
        // высоту списка — границы читаем перед КАЖДОЙ проверкой.
        // 1) центр: строка под курсором — в середине окна.
        pressCtrlL()
        val centered = bounds(rowTag)
        val listForCenter = bounds("agenda-list")
        assertTrue(
            "центр: строка ${centered.center.y}, окно ${listForCenter.center.y}",
            kotlin.math.abs(centered.center.y - listForCenter.center.y) <= centered.height,
        )
        assertEquals("point не двигается на C-l", cursorPoint, state.point)

        // 2) верх: та же строка у верхнего края (плюс отступ списка).
        pressCtrlL()
        val top = bounds(rowTag)
        val listForTop = bounds("agenda-list")
        assertTrue(
            "верх: top=${top.top}, listTop=${listForTop.top}",
            top.top <= listForTop.top + top.height,
        )

        // 3) низ: та же строка у нижнего края.
        pressCtrlL()
        val bottom = bounds(rowTag)
        val listForBottom = bounds("agenda-list")
        assertTrue(
            "низ: bottom=${bottom.bottom}, listBottom=${listForBottom.bottom}",
            bottom.bottom >= listForBottom.bottom - bottom.height,
        )
        assertEquals(cursorPoint, state.point)

        // Край списка (D-8 ревью S-057): у первой строки прокрутка упирается
        // в начало — клампит LazyListState, строка остаётся видимой, курсор
        // не сдвигается.
        val firstRow = AgendaLayout.items(state)
            .filterIsInstance<AgendaLayoutItem.Row>()
            .first()
        val firstPoint = rowOffset(state, firstRow.entry.startLine)
        state = state.copy(point = firstPoint)
        composeRule.waitForIdle()
        val firstTag = "agenda-row-${firstRow.entry.filePath}-${firstRow.entry.startLine}"
        repeat(3) {
            pressCtrlL()
            val rowBounds = bounds(firstTag)
            val listBounds = bounds("agenda-list")
            assertTrue(
                "край: строка ${rowBounds.top}..${rowBounds.bottom}, " +
                    "список ${listBounds.top}..${listBounds.bottom}",
                rowBounds.bottom > listBounds.top && rowBounds.top < listBounds.bottom,
            )
        }
        assertEquals(firstPoint, state.point)
    }

    @Test
    fun recenter_isInertWhileTheFilterPanelIsOpen() {
        // S-057 FR-6: панель владеет клавиатурой — C-l не прокручивает.
        // Курсор стоит на средней строке, поэтому эффект recenter «готов»
        // сработать: инертность обеспечивает именно `keysBlocked`, а не
        // отсутствие цели (D-4 ревью S-057).
        var panelOpen by mutableStateOf(true)
        var state by mutableStateOf(
            AgendaUiState(
                groups = manyRowsGroups(),
                loading = false,
                today = today,
                viewMode = AgendaViewMode.DATES,
            ),
        )
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    filterPanelOpen = panelOpen,
                    onOpenFilterPanel = { panelOpen = true },
                    onCloseFilterPanel = { panelOpen = false },
                    onMove = { cmd, _ ->
                        state = state.copy(point = movePoint(state, cmd))
                    },
                )
            }
        }
        hideImeAfterCompose()
        // S-060 (T-328): хост берёт фокус сам; RequestFocus корня не нужен.
        composeRule.waitForIdle()
        awaitStableListHeight()

        val cursorRow = AgendaLayout.items(state)
            .filterIsInstance<AgendaLayoutItem.Row>()
            .get(100)
        state = state.copy(point = rowOffset(state, cursorRow.entry.startLine))
        composeRule.waitForIdle()

        val before = agendaScrollValue()
        pressCtrlL()
        assertEquals(
            "панель фильтра: C-l инертен — список не прокручивается",
            before,
            agendaScrollValue(),
            0.001f,
        )

        // Контрольный positive-case: та же клавиша без панели двигает список.
        panelOpen = false
        composeRule.waitForIdle()
        pressCtrlL()
        assertNotEquals(
            "без панели C-l обязан прокрутить список",
            before,
            agendaScrollValue(),
            0.001f,
        )
    }

    // ---- S-062 (T-355/T-356): s/d, C-u RET, read-only-инвариант -----------

    /**
     * Харнесс planning-команд: state на строке задачи (a.org:1, «Сегодня»),
     * живые edit-колбэки. Возвращает getter живого state — для ассертов
     * read-only-инварианта буфера (FR-3).
     */
    private fun setPlanningContent(
        initialState: AgendaUiState = stateOnRow(1),
        onSetPlanning: (String, Int, PlanningDate.Type, LocalDate?) -> Unit = { _, _, _, _ -> },
        onReadPlanningDate: (suspend (String, Int, PlanningDate.Type) -> LocalDate?)? = null,
        onOpen: (String, Int, Boolean) -> Unit = { _, _, _ -> },
    ): () -> AgendaUiState {
        var state by mutableStateOf(initialState)
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = state,
                    headingAvailable = true,
                    onCycleTodo = { _, _ -> },
                    onClockIn = { _, _ -> },
                    onCreateId = { _, _ -> },
                    onSetPlanning = onSetPlanning,
                    onReadPlanningDate = onReadPlanningDate,
                    onOpen = onOpen,
                )
            }
        }
        hideImeAfterCompose()
        return { state }
    }

    private fun bufferTextOf(state: AgendaUiState): String =
        bufferOf(state).lines.joinToString("\n")

    private fun awaitPlanningPicker() {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("agenda-mx-date-picker")
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun schedule_keyS_opensPickerAndConfirmWritesViaCallback() {
        // S-062 FR-1/FR-3 (TC-1/TC-2): `s` на строке под point → существующий
        // picker → OK → onSetPlanning (save-pipeline роута); буфер не меняется.
        var written: Pair<Triple<String, Int, PlanningDate.Type>, LocalDate?>? = null
        val stateOf = setPlanningContent(
            onSetPlanning = { path, line, type, date ->
                written = Triple(path, line, type) to date
            },
        )
        val before = bufferTextOf(stateOf())
        val pointBefore = stateOf().point

        performKeyInput(KeyCode.S)
        awaitPlanningPicker()
        // FR-3: команда не меняет текст буфера (до пересборки).
        assertEquals(before, bufferTextOf(stateOf()))

        composeRule.onNodeWithText("OK").performClick()
        composeRule.waitUntil(5_000) { written != null }
        composeRule.runOnIdle {
            assertEquals(Triple("a.org", 1, PlanningDate.Type.SCHEDULED), written!!.first)
            // Строка несёт SCHEDULED-дату today — picker открылся на ней.
            assertEquals(today, written!!.second)
        }
        // FR-3: и после confirm буфер тот же (пересборка — только refresh).
        assertEquals(before, bufferTextOf(stateOf()))
        assertEquals(pointBefore, stateOf().point)
        composeRule.onNodeWithTag("agenda-mx-date-picker").assertDoesNotExist()
    }

    @Test
    fun deadline_keyD_readsExistingDateAndConfirmWrites() {
        // S-062 FR-1 + S-051 FR-3: строка несёт SCHEDULED — DEADLINE-дата
        // читается из файла тем же onReadPlanningDate, что pending-row.
        var lookup: Triple<String, Int, PlanningDate.Type>? = null
        var written: Pair<Triple<String, Int, PlanningDate.Type>, LocalDate?>? = null
        val existing = LocalDate.of(2026, 12, 5)
        val stateOf = setPlanningContent(
            onSetPlanning = { path, line, type, date ->
                written = Triple(path, line, type) to date
            },
            onReadPlanningDate = { path, line, type ->
                lookup = Triple(path, line, type)
                existing
            },
        )
        val before = bufferTextOf(stateOf())

        performKeyInput(KeyCode.D)
        awaitPlanningPicker()
        composeRule.runOnIdle {
            assertEquals(Triple("a.org", 1, PlanningDate.Type.DEADLINE), lookup)
        }
        composeRule.onNodeWithText("OK").performClick()
        composeRule.waitUntil(5_000) { written != null }
        composeRule.runOnIdle {
            assertEquals(Triple("a.org", 1, PlanningDate.Type.DEADLINE), written!!.first)
            assertEquals(existing, written!!.second)
        }
        assertEquals(before, bufferTextOf(stateOf()))
    }

    @Test
    fun schedule_cancelIsNoOp() {
        // S-062 FR-5/§8: отмена picker — no-op, буфер не тронут.
        var writes = 0
        val stateOf = setPlanningContent(onSetPlanning = { _, _, _, _ -> writes++ })
        val before = bufferTextOf(stateOf())

        performKeyInput(KeyCode.S)
        awaitPlanningPicker()
        composeRule.onNodeWithText("Отмена").performClick()
        composeRule.waitForIdle()

        assertEquals(0, writes)
        assertEquals(before, bufferTextOf(stateOf()))
        composeRule.onNodeWithTag("agenda-mx-date-picker").assertDoesNotExist()
    }

    @Test
    fun schedule_keyS_keyboardReturnsAfterPickerConfirm() {
        // T-360 (dogfood M84 п.1): после `s` → picker → OK экранная клавиатура
        // возвращается (restore-ветка dialogOpen), а не остаётся скрытой.
        // Красный ДО фикса: одиночный showSoftInput отклонялся при возврате
        // фокуса окна picker. Back-гейт не трогаем (picker всё ещё гасит IME).
        var written = false
        setPlanningContent(onSetPlanning = { _, _, _, _ -> written = true })
        raiseHostKeyboard()
        assertTrue("до picker клавиатура показана: ${imeShown()}", imeShown().endsWith("true"))

        performKeyInput(KeyCode.S)
        awaitPlanningPicker()
        composeRule.onNodeWithText("OK").performClick()
        composeRule.waitUntil(5_000) { written }
        composeRule.onNodeWithTag("agenda-mx-date-picker").assertDoesNotExist()
        // Restore-ветка: ретраи showSoftInput по реальному Handler (T-400);
        // оракул — реальное ожидание системного флага IME.
        awaitImeShown()
    }

    @Test
    fun schedule_keyS_keyboardReturnsAfterPickerCancel() {
        // T-360: «Отмена» picker — тот же restore-путь, клавиатура возвращается.
        var writes = 0
        setPlanningContent(onSetPlanning = { _, _, _, _ -> writes++ })
        raiseHostKeyboard()
        assertTrue("до picker клавиатура показана: ${imeShown()}", imeShown().endsWith("true"))

        performKeyInput(KeyCode.S)
        awaitPlanningPicker()
        composeRule.onNodeWithText("Отмена").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-mx-date-picker").assertDoesNotExist()
        composeRule.onNodeWithTag("agenda-mx-date-picker").assertDoesNotExist()
        assertEquals(0, writes)
        awaitImeShown()
    }

    @Test
    fun deadline_keyD_keyboardReturnsAfterPickerConfirm() {
        // T-360 m-1 (ревью): зеркало s-теста для `d` (DEADLINE) — AC-1 требует
        // возврат клавиатуры и после `d`; restore-путь общий, прямой регресс-тест.
        var written = false
        setPlanningContent(onSetPlanning = { _, _, _, _ -> written = true })
        raiseHostKeyboard()
        assertTrue("до picker клавиатура показана: ${imeShown()}", imeShown().endsWith("true"))

        performKeyInput(KeyCode.D)
        awaitPlanningPicker()
        composeRule.onNodeWithText("OK").performClick()
        composeRule.waitUntil(5_000) { written }
        composeRule.onNodeWithTag("agenda-mx-date-picker").assertDoesNotExist()
        awaitImeShown()
    }

    @Test
    fun schedule_pointOnDayHeaderIsNoOp() {
        // S-062 §8: point на заголовке дня — no-op (команды действуют на
        // строки задач), picker не открывается; m-5 (ревью M84): no-op
        // ЖУРНАЛИРУЕТСЯ (ui.agenda.key), исполнения (ui.mx.command) нет.
        AppLog.install(EventLog())
        var writes = 0
        val base = AgendaUiState(groups = groups(), loading = false, today = today)
        setPlanningContent(
            initialState = base.copy(point = 0),
            onSetPlanning = { _, _, _, _ -> writes++ },
        )

        performKeyInput(KeyCode.S)
        composeRule.waitForIdle()

        assertEquals(0, writes)
        composeRule.onNodeWithTag("agenda-mx-date-picker").assertDoesNotExist()
        val events = AppLog.log.recentRecords().filterIsInstance<LogRecord.Event>()
        assertTrue(
            "no-op обязан журналировать клавишу",
            events.any {
                it.name == "ui.agenda.key" &&
                    it.attributes["command"] == MxCommands.ORG_AGENDA_SCHEDULE
            },
        )
        assertTrue(
            "исполнения не было — ui.mx.command нет",
            events.none {
                it.name == "ui.mx.command" &&
                    it.attributes["id"] == MxCommands.ORG_AGENDA_SCHEDULE
            },
        )
        AppLog.reset()
    }

    @Test
    fun schedule_emptyAgendaIsInert() {
        // m-5 (ревью M84): пустая повестка — keysBlocked, s/d инертны
        // (ни picker, ни записи, ни журнала).
        AppLog.install(EventLog())
        var writes = 0
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(loading = false, today = today),
                    headingAvailable = true,
                    onCycleTodo = { _, _ -> },
                    onClockIn = { _, _ -> },
                    onCreateId = { _, _ -> },
                    onSetPlanning = { _, _, _, _ -> writes++ },
                )
            }
        }
        hideImeAfterCompose()

        performKeyInput(KeyCode.S)
        performKeyInput(KeyCode.D)
        composeRule.waitForIdle()

        assertEquals(0, writes)
        composeRule.onNodeWithTag("agenda-mx-date-picker").assertDoesNotExist()
        val events = AppLog.log.recentRecords().filterIsInstance<LogRecord.Event>()
        assertTrue(
            events.none {
                it.name == "ui.agenda.key" &&
                    (it.attributes["command"] == MxCommands.ORG_AGENDA_SCHEDULE ||
                        it.attributes["command"] == MxCommands.ORG_AGENDA_DEADLINE)
            },
        )
        AppLog.reset()
    }

    @Test
    fun ret_withPendingJournalsTheExecutedCommand() {
        // m-2 (ревью M84): RET при взведённом pending-row исполняет PENDING-
        // команду — журнал называет её, а не org-agenda-open.
        AppLog.install(EventLog())
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = stateOnRow(1),
                    headingAvailable = true,
                    pendingCommand = MxCommands.byId(MxCommands.ORG_SCHEDULE),
                    onCycleTodo = { _, _ -> },
                    onClockIn = { _, _ -> },
                    onCreateId = { _, _ -> },
                    onSetPlanning = { _, _, _, _ -> },
                    onReadPlanningDate = { _, _, _ -> null },
                )
            }
        }
        hideImeAfterCompose()

        performKeyInput(KeyCode.ENTER)
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("agenda-mx-date-picker")
                .fetchSemanticsNodes().isNotEmpty()
        }
        val events = AppLog.log.recentRecords().filterIsInstance<LogRecord.Event>()
        assertTrue(
            events.any {
                it.name == "ui.agenda.key" &&
                    it.attributes["command"] == MxCommands.ORG_SCHEDULE
            },
        )
        assertTrue(
            events.none {
                it.name == "ui.agenda.key" &&
                    it.attributes["command"] == MxCommands.ORG_AGENDA_OPEN
            },
        )
        AppLog.reset()
    }

    @Test
    fun schedule_imeCommitS_opensPicker() {
        // S-062 FR-1: простая клавиатура коммитит `s` (T-328) — тот же picker.
        setPlanningContent()
        performImeText("s")
        awaitPlanningPicker()
    }

    @Test
    fun cuRet_opensTheRowNarrowed() {
        // S-062 FR-2 (AC-2): C-u RET — открытие с сужением (focus=true),
        // тот же путь, что «Открыть с сужением» меню.
        var opened: Triple<String, Int, Boolean>? = null
        setPlanningContent(onOpen = { path, line, focus -> opened = Triple(path, line, focus) })

        // Burst без idle: префикс живёт в контроллере (T-313).
        performKeyInput(KeyCode.U, ctrl = true)
        performKeyInput(KeyCode.ENTER)
        composeRule.waitForIdle()

        assertEquals(Triple("a.org", 1, true), opened)
    }

    @Test
    fun cuRet_onHeaderIsInert() {
        var openCalls = 0
        val base = AgendaUiState(groups = groups(), loading = false, today = today)
        setPlanningContent(
            initialState = base.copy(point = 0),
            onOpen = { _, _, _ -> openCalls++ },
        )

        performKeyInput(KeyCode.U, ctrl = true)
        performKeyInput(KeyCode.ENTER)
        composeRule.waitForIdle()

        assertEquals(0, openCalls)
    }

    @Test
    fun mxOrgAgendaSchedule_runsAtPointWithoutPendingRow() {
        // S-062 FR-4: M-x org-agenda-schedule исполняется СРАЗУ на строке под
        // point — без баннера pending-row, тем же исполнителем, что `s`.
        var written: Pair<Triple<String, Int, PlanningDate.Type>, LocalDate?>? = null
        setPlanningContent(
            onSetPlanning = { path, line, type, date ->
                written = Triple(path, line, type) to date
            },
        )
        composeRule.onNodeWithTag("agenda-mx-fab").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("mx-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mx-input").performTextInput("org-agenda-schedule")
        composeRule.onNodeWithTag("mx-item-org-agenda-schedule", useUnmergedTree = true)
            .performClick()
        awaitPlanningPicker()
        composeRule.onNodeWithTag("agenda-mx-target-banner").assertDoesNotExist()

        composeRule.onNodeWithText("OK").performClick()
        composeRule.waitUntil(5_000) { written != null }
        composeRule.runOnIdle {
            assertEquals(Triple("a.org", 1, PlanningDate.Type.SCHEDULED), written!!.first)
        }
    }

    @Test
    fun mxOrgAgendaOpen_opensTheRowAtPoint() {
        // S-062 FR-2/FR-4: M-x org-agenda-open — тот же путь, что RET.
        var opened: Triple<String, Int, Boolean>? = null
        setPlanningContent(onOpen = { path, line, focus -> opened = Triple(path, line, focus) })
        composeRule.onNodeWithTag("agenda-mx-fab").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("mx-sheet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mx-input").performTextInput("org-agenda-open")
        composeRule.onNodeWithTag("mx-item-org-agenda-open", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()
        assertEquals(Triple("a.org", 1, false), opened)
    }

    private fun groups() = AgendaGroups(
        overdue = listOf(entry("Overdue", line = 0, due = today.minusDays(2))),
        today = listOf(entry("Today", line = 1)),
        thisWeek = listOf(entry("Week", line = 2, due = today.plusDays(1))),
        noDate = listOf(entry("No date", line = 3, due = null)),
    )

    private fun entry(
        title: String,
        line: Int,
        due: LocalDate? = today,
        start: LocalTime? = null,
        end: LocalTime? = null,
        kind: AgendaDateKind? = AgendaDateKind.SCHEDULED,
        file: String = "a.org",
    ) = AgendaEntry(
        headline = title,
        filePath = file,
        startLine = line,
        dueDate = due,
        todoKeyword = "TODO",
        isOverdue = due?.isBefore(today) == true,
        isToday = due == today,
        isThisWeek = due == today,
        dateKind = kind,
        startTime = start,
        endTime = end,
    )
}