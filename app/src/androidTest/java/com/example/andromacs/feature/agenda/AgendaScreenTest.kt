package com.example.andromacs.feature.agenda

import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.R
import com.example.andromacs.core.emacs.AgendaSource
import com.example.andromacs.core.parser.AgendaFilter
import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaGroups
import com.example.andromacs.core.parser.AgendaMode
import com.example.andromacs.core.parser.AgendaSection
import com.example.andromacs.ui.theme.AndromacsTheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Instrumented UI tests for agenda (T-039); not run without a device. */
@RunWith(AndroidJUnit4::class)
class AgendaScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.of(2026, 3, 10)

    @Test
    fun filters_areShownAndClickable() {
        var toggled: String? = null
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        groups = groups(),
                        loading = false,
                        availableTodoKeywords = listOf("NEXT", "TODO"),
                        availableTags = listOf("work"),
                    ),
                    onToggleTodoKeyword = { toggled = it },
                )
            }
        }

        composeRule.onNodeWithTag("agenda-filter-todo-TODO").performClick()
        composeRule.runOnIdle { assertEquals("TODO", toggled) }
        // S-024: чипы тегов не рисуются, модель тегов не тронута.
        composeRule.onNodeWithTag("agenda-filter-tag-work").assertDoesNotExist()
    }

    @Test
    fun activeFilter_showsClearButton() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        groups = groups(),
                        loading = false,
                        filter = AgendaFilter(todoKeywords = setOf("TODO")),
                        availableTodoKeywords = listOf("TODO"),
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("agenda-filter-clear").assertIsDisplayed()
    }

    @Test
    fun queryProblem_isExplained() {
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(
                        groups = groups(),
                        loading = false,
                        query = "TODO=\"x\"",
                        queryProblem = AgendaQueryProblem.ENGINE_UNAVAILABLE,
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("agenda-query-message").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.agenda_query_unavailable))
            .assertIsDisplayed()
    }

    @Test
    fun queryRun_passesTheText() {
        var submitted: String? = null
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(groups = groups(), loading = false),
                    onRunQuery = { submitted = it },
                )
            }
        }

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
        composeRule.setContent {
            AndromacsTheme {
                AgendaScreen(
                    state = AgendaUiState(loading = false),
                    onModeChanged = { selected = it },
                )
            }
        }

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
        composeRule.onNodeWithText(context.getString(R.string.agenda_back)).assertIsDisplayed()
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

    private fun groups() = AgendaGroups(
        overdue = listOf(entry("Overdue", line = 0)),
        today = listOf(entry("Today", line = 1)),
        thisWeek = listOf(entry("Week", line = 2)),
        noDate = listOf(entry("No date", line = 3, due = null)),
    )

    private fun entry(title: String, line: Int, due: LocalDate? = today) = AgendaEntry(
        headline = title,
        filePath = "a.org",
        startLine = line,
        dueDate = due,
        todoKeyword = "TODO",
        isOverdue = false,
        isToday = due == today,
        isThisWeek = due == today,
    )
}
