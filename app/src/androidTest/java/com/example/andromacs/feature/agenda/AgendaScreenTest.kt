package com.example.andromacs.feature.agenda

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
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
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.R
import com.example.andromacs.core.emacs.AgendaSource
import com.example.andromacs.core.index.IndexStatusStore
import com.example.andromacs.core.mirror.MirrorStatusStore
import com.example.andromacs.core.parser.AgendaFilter
import com.example.andromacs.core.parser.AgendaDays
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.core.parser.AgendaMode
import com.example.andromacs.core.parser.AgendaSection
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented UI tests for agenda (T-039); not run without a device.
 *
 * S-039 (T-219): управляющие контролы живут в правой панели — взаимодействия
 * с ними начинаются с открытия панели (`agenda-filter-panel-button`);
 * добавлены тесты панели, колонки времени и строки состояния.
 * T-224: запуск запроса закрывает панель (FR-C3), проблема запроса видна в
 * modeline, «Назад» отменяет фильтр повестки (FR-C7, guard + диспетчер).
 */
@RunWith(AndroidJUnit4::class)
class AgendaScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.of(2026, 3, 10)

    /**
     * Контент с hoisted-состоянием панели (как в AppRoot, S-039 FR-C5):
     * открытие/закрытие реально меняет композицию, а не просто колбэки.
     */
    private fun setPanelContent(
        state: AgendaUiState,
        initiallyOpen: Boolean = false,
        onToggleTodoKeyword: (String) -> Unit = {},
        onModeChanged: (AgendaMode) -> Unit = {},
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
                    onModeChanged = onModeChanged,
                    onRunQuery = onRunQuery,
                    onOpenDrawer = onOpenDrawer,
                )
            }
        }
    }

    private fun openPanel() {
        composeRule.onNodeWithTag("agenda-filter-panel-button").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun filters_areShownAndClickable() {
        var toggled: String? = null
        setPanelContent(
            state = AgendaUiState(
                groups = groups(),
                loading = false,
                availableTodoKeywords = listOf("NEXT", "TODO"),
                availableTags = listOf("work"),
            ),
            onToggleTodoKeyword = { toggled = it },
        )

        openPanel()
        composeRule.onNodeWithTag("agenda-filter-todo-TODO").performClick()
        composeRule.runOnIdle { assertEquals("TODO", toggled) }
        // S-024: чипы тегов не рисуются, модель тегов не тронута (OQ-S039-5).
        composeRule.onNodeWithTag("agenda-filter-tag-work").assertDoesNotExist()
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
    fun todayMode_showsOverdueAndTodaySections() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        mode = AgendaMode.TODAY,
                        groups = groups(),
                        loading = false,
                    ),
                )
            }
        }

        composeRule.onNodeWithText(
            context.getString(R.string.agenda_overdue) + " (1)",
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.agenda_section_today) + " (1)",
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-section-this_week").assertIsNotDisplayed()
    }

    @Test
    fun weekMode_showsThisWeekAndNoDate() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        mode = AgendaMode.WEEK,
                        groups = groups(),
                        loading = false,
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("agenda-section-this_week").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-section-no_date").assertIsDisplayed()
    }

    @Test
    fun itemClick_opensContextMenu() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        mode = AgendaMode.TODAY,
                        groups = groups(),
                        loading = false,
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("agenda-row-a.org-1").performClick()
        composeRule.onNodeWithText(context.getString(R.string.agenda_row_open))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.agenda_row_open_focus))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.agenda_row_refile))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.agenda_row_properties))
            .assertIsDisplayed()
    }

    @Test
    fun menuOpen_reportsFileAndLine() {
        var opened: Pair<String, Int>? = null
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        mode = AgendaMode.TODAY,
                        groups = groups(),
                        loading = false,
                    ),
                    onOpen = { file, line, _ -> opened = file to line },
                )
            }
        }

        composeRule.onNodeWithTag("agenda-row-a.org-1").performClick()
        composeRule.onNodeWithText(context.getString(R.string.agenda_row_open)).performClick()
        composeRule.runOnIdle { assertEquals("a.org" to 1, opened) }
    }

    @Test
    fun menuOpenFocus_reportsFileAndLine() {
        var opened: Pair<String, Int>? = null
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        mode = AgendaMode.TODAY,
                        groups = groups(),
                        loading = false,
                    ),
                    onOpen = { file, line, _ -> opened = file to line },
                )
            }
        }

        composeRule.onNodeWithTag("agenda-row-a.org-1").performClick()
        composeRule.onNodeWithText(context.getString(R.string.agenda_row_open_focus))
            .performClick()
        composeRule.runOnIdle { assertEquals("a.org" to 1, opened) }
    }

    @Test
    fun longPress_reportsFileAndLine() {
        var opened: Pair<String, Int>? = null
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        mode = AgendaMode.TODAY,
                        groups = groups(),
                        loading = false,
                    ),
                    onOpen = { file, line, _ -> opened = file to line },
                )
            }
        }

        composeRule.onNodeWithTag("agenda-row-a.org-1").performTouchInput { longClick() }
        composeRule.runOnIdle { assertEquals("a.org" to 1, opened) }
    }

    @Test
    fun menuRefile_reportsFileAndLine() {
        var refiled: Pair<String, Int>? = null
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        mode = AgendaMode.TODAY,
                        groups = groups(),
                        loading = false,
                    ),
                    onRefile = { file, line -> refiled = file to line },
                )
            }
        }

        composeRule.onNodeWithTag("agenda-row-a.org-1").performClick()
        composeRule.onNodeWithText(context.getString(R.string.agenda_row_refile)).performClick()
        composeRule.runOnIdle { assertEquals("a.org" to 1, refiled) }
    }

    @Test
    fun menuProperties_reportsFileAndLine() {
        var props: Pair<String, Int>? = null
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        mode = AgendaMode.TODAY,
                        groups = groups(),
                        loading = false,
                    ),
                    onProperties = { file, line -> props = file to line },
                )
            }
        }

        composeRule.onNodeWithTag("agenda-row-a.org-1").performClick()
        composeRule.onNodeWithText(context.getString(R.string.agenda_row_properties))
            .performClick()
        composeRule.runOnIdle { assertEquals("a.org" to 1, props) }
    }

    @Test
    fun modeButtons_reportSelection() {
        var selected: AgendaMode? = null
        setPanelContent(
            state = AgendaUiState(loading = false),
            onModeChanged = { selected = it },
        )

        openPanel()
        composeRule.onNodeWithTag("agenda-mode-week").performClick()
        composeRule.runOnIdle { assertEquals(AgendaMode.WEEK, selected) }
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
        // кнопки «Назад» в шапке нет.
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(state = AgendaUiState(loading = false))
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.agenda_back)).assertDoesNotExist()
    }

    @Test
    fun nestedScreen_showsBackButton_andReportsIt() {
        var backs = 0
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(loading = false),
                    onBack = { backs += 1 },
                )
            }
        }
        composeRule.onNodeWithTag("agenda-back").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.agenda_back)).performClick()
        composeRule.runOnIdle { assertEquals(1, backs) }
    }

    @Test
    fun sectionHeader_reportsToggle() {
        var toggled: AgendaSection? = null
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        mode = AgendaMode.TODAY,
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
                        mode = AgendaMode.TODAY,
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
    fun helpButton_isShown_andReportsClick() {
        // S-024 FR-F1/F2: кнопка «?» в шапке повестки открывает справку.
        var opened = 0
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(loading = false),
                    onOpenHelp = { opened += 1 },
                )
            }
        }
        composeRule.onNodeWithTag("agenda-help-button").assertIsDisplayed().performClick()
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
        composeRule.onNodeWithText(context.getString(R.string.agenda_back)).performClick()
        composeRule.runOnIdle { assertEquals(1, backs) }
    }

    // --- S-039 (T-219): правая панель фильтров -----------------------------

    @Test
    fun filterPanel_opensByHeaderButton_andClosesByScrim() {
        setPanelContent(
            state = AgendaUiState(
                groups = groups(),
                loading = false,
                availableTodoKeywords = listOf("TODO"),
            ),
        )

        // Закрытая панель не компонует контролы; маркера активности нет.
        composeRule.onNodeWithTag("agenda-mode-today").assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.agenda_filter_panel_active),
        ).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.agenda_filter_panel_label),
        ).assertIsDisplayed()

        openPanel()
        composeRule.onNodeWithText(context.getString(R.string.agenda_filter_panel_title))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-mode-today").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-query-input").assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-filter-todo-TODO").assertIsDisplayed()

        // Тап по scrim слева от листа закрывает панель (FR-C4). Лист занимает
        // правые 320 dp, поэтому тап в 5% ширины — заведомо по scrim
        // (percentOffset принимает доли 0..1).
        composeRule.onNodeWithTag("agenda-filter-panel-scrim")
            .performTouchInput { click(percentOffset(0.05f, 0.5f)) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-mode-today").assertDoesNotExist()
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
    fun filterPanel_modeSelection_closesPanel() {
        var selected: AgendaMode? = null
        setPanelContent(
            state = AgendaUiState(groups = groups(), loading = false),
            initiallyOpen = true,
            onModeChanged = { selected = it },
        )

        composeRule.onNodeWithTag("agenda-mode-week").performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals(AgendaMode.WEEK, selected) }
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
    fun rowTap_opensMenu_afterSwipeGestures() {
        // Регресс жестов S-032: горизонтальный детектор не консюмит тапы —
        // после свайпов тап по строке по-прежнему открывает меню.
        setPanelContent(
            state = AgendaUiState(mode = AgendaMode.TODAY, groups = groups(), loading = false),
        )
        composeRule.onNodeWithTag("agenda-list").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("agenda-list").performTouchInput { swipeRight() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("agenda-row-a.org-1").performClick()
        composeRule.onNodeWithText(context.getString(R.string.agenda_row_open))
            .assertIsDisplayed()
    }

    @Test
    fun verticalScroll_notBrokenBySwipeDetector() {
        val many = AgendaGroups(today = (10 until 40).map { entry("Task$it", line = it) })
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        mode = AgendaMode.TODAY,
                        groups = many,
                        loading = false,
                        today = today,
                    ),
                )
            }
        }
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
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(state = AgendaUiState(groups = groups(), loading = false))
            }
        }
        composeRule.onNodeWithTag("agenda-mx-fab").assertIsDisplayed()
        // FR-G2 (ред. 2026-11-20, T-230): кнопка целиком выше modeline.
        val fabBounds = composeRule.onNodeWithTag("agenda-mx-fab")
            .fetchSemanticsNode().boundsInRoot
        val modelineTop = composeRule.onNodeWithTag("agenda-source")
            .fetchSemanticsNode().boundsInRoot.top
        assertTrue("the M-x FAB is above the modeline", fabBounds.bottom <= modelineTop)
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
    fun mxPalette_withBufferCallbacks_showsTheThreeCommands() {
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

        composeRule.onNodeWithTag("agenda-mx-fab").performClick()
        composeRule.waitForIdle()

        // FR-M1 (ред. M54): 3 команды — list-buffers, org-capture,
        // switch-to-buffer; occur/kill-buffer скрыты (OQ-S041-7).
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

        composeRule.onNodeWithTag("agenda-mx-fab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mx-item-switch-to-buffer", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("mx-sheet").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, sheets) }
    }

    @Test
    fun darkTheme_headerAndRows_areDisplayed() {
        // T-222: Surface даёт LocalContentColor = onBackground — Text без
        // явного color рендерится на тёмном фоне (читаемость — visual sanity).
        composeRule.setContent {
            AndromacsTheme(darkTheme = true) {
                AgendaScreen(
                    state = AgendaUiState(
                        mode = AgendaMode.TODAY,
                        groups = groups(),
                        loading = false,
                        today = today,
                    ),
                )
            }
        }
        // Заголовок шапки — первый узел с текстом даты: дневные заголовки
        // секций рисуют ту же строку (AgendaDays.header).
        composeRule.onAllNodesWithText(AgendaDays.header(today, Locale.getDefault()))
            .onFirst()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("agenda-row-a.org-1").assertIsDisplayed()
    }

    // --- S-039 (T-219): колонка времени и порядок внутри дня ---------------

    @Test
    fun timeColumn_timedFirst_untimedBelow() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        mode = AgendaMode.TODAY,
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
        // Колонка выравнивается вправо пробелами (padStart) — substring.
        composeRule.onNodeWithText("9:00", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("10:00", substring = true).assertIsDisplayed()
    }

    @Test
    fun timeColumn_rangeFormat() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        mode = AgendaMode.TODAY,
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

        composeRule.onNodeWithText("9:00-10:30", substring = true).assertIsDisplayed()
    }

    @Test
    fun timeColumn_untimedHasEmptyColumnOfSameWidth() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        mode = AgendaMode.TODAY,
                        loading = false,
                        today = today,
                        groups = AgendaGroups(
                            today = listOf(
                                entry("Untimed", line = 10),
                                entry("Timed9", line = 11, start = LocalTime.of(9, 0)),
                            ),
                        ),
                    ),
                )
            }
        }

        // FR-D1: untimed-строка получает пустую колонку той же ширины —
        // текст обеих строк начинается на одной x-координате.
        val xTimed = composeRule.onNodeWithText("Timed9", substring = true)
            .fetchSemanticsNode().positionInRoot.x
        val xUntimed = composeRule.onNodeWithText("Untimed", substring = true)
            .fetchSemanticsNode().positionInRoot.x
        assertEquals(xTimed, xUntimed, 0.5f)
    }

    @Test
    fun timeColumn_absentWhenNoTimed() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        mode = AgendaMode.TODAY,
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
                        mode = AgendaMode.TODAY,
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
                        mode = AgendaMode.WEEK,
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

    // --- S-039 (T-219): шапка и строка состояния ---------------------------

    @Test
    fun header_showsModeTitle() {
        // Один setContent на тест (Android-правило): режим hoisted-состоянием.
        lateinit var modeState: androidx.compose.runtime.MutableState<AgendaMode>
        composeRule.setContent {
            AndromacsTheme {
                val mode = remember { mutableStateOf(AgendaMode.TODAY) }
                modeState = mode
                AgendaScreen(
                    state = AgendaUiState(mode = mode.value, loading = false, today = today),
                )
            }
        }
        composeRule.onNodeWithText(AgendaDays.header(today, Locale.getDefault()))
            .assertIsDisplayed()

        composeRule.runOnIdle { modeState.value = AgendaMode.WEEK }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(
            context.getString(
                R.string.agenda_week_header,
                today.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR),
            ),
        ).assertIsDisplayed()

        composeRule.runOnIdle { modeState.value = AgendaMode.NO_DATE }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.agenda_list_title))
            .assertIsDisplayed()
    }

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
            AgendaQueryProblem.ENGINE_REQUIRED to R.string.agenda_query_engine_required,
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
            override suspend fun load(today: LocalDate): AgendaGroups = groups()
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

        // «Назад» — undo фильтра, не выход и не pop.
        Espresso.pressBack()
        composeRule.waitForIdle()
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

    private fun groups() = AgendaGroups(
        overdue = listOf(entry("Overdue", line = 0)),
        today = listOf(entry("Today", line = 1)),
        thisWeek = listOf(entry("Week", line = 2)),
        noDate = listOf(entry("No date", line = 3, due = null)),
    )

    private fun entry(
        title: String,
        line: Int,
        due: LocalDate? = today,
        start: LocalTime? = null,
        end: LocalTime? = null,
    ) = AgendaEntry(
        headline = title,
        filePath = "a.org",
        startLine = line,
        dueDate = due,
        todoKeyword = "TODO",
        isOverdue = false,
        isToday = due == today,
        isThisWeek = due == today,
        startTime = start,
        endTime = end,
    )
}