# T-288: AgendaLayout и курсор — единый порядок строк, `cursorKey` в VM

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-288
- **Статус:** `done` (2026-12-03)
- **Milestone:** M70
- **Связь со спецификацией:** [S-053](../specs/S-053-agenda-editable-cursor.md)
  (FR-1, FR-2, FR-8; AC-1…AC-4)
- **Обоснование выбора движка:** `Rust/нативно` — pure-функция порядка строк и
  состояние курсора в модели экрана; Org-семантика не затрагивается,
  Emacs-sidecar не требуется (ADR-0005, R-ENGINE).

## Контекст

S-053 принята 2026-12-03. Порядок строк повестки сейчас собирается дважды в
теле `AgendaScreen` (ветка DATES и ветка sections/week/list) — «плоского
списка строк» не существует как данных, поэтому курсору не по чему ходить.
Задача 1/3: pure-layout + модель курсора. Рендер не меняется (T-289).

## Описание работы

1. `app/src/main/java/com/example/andromacs/feature/agenda/AgendaLayout.kt`:
   - `sealed interface AgendaLayoutItem`:
     - `data class DayHeader(val key: String, val date: LocalDate)` —
       заголовок дня (DATES — `dates-day-<date>`; WEEK —
       `day-<section>-<date>`);
     - `data class SectionHeader(val key: String, val section: AgendaSection,
       val count: Int, val collapsed: Boolean)`;
     - `data class Row(val key: String, val entry: AgendaEntry,
       val section: AgendaSection?, val timeText: String,
       val timeColumnChars: Int)`;
   - `AgendaLayout.items(state: AgendaUiState): List<AgendaLayoutItem>`:
     - DATES: по `state.dateGroups` — `DayHeader` + `Row` (`timeColumnChars`
       = max длины `timeText` в дне); ключ строки
       `dates-<filePath>:<startLine>` (как сейчас);
     - WEEK/LIST: по `state.sections` — `SectionHeader`, при
       `SectionHeader.collapsed` строк нет; при WEEK — дневные заголовки
       (`AgendaDays.group`), при LIST — нет; TIMED-секции (TODAY/THIS_WEEK) —
       `AgendaTimeOrder.orderDay`, `timeColumnChars` по дню, иначе 0; ключ
       строки `<section>-<filePath>:<startLine>` (как сейчас);
     - `AgendaLayout.rowKeyOf(entry)` → `<filePath>:<startLine>`.
   - `timeTextOf` переезжает сюда как внутренняя `private fun` (тот же
     формат `H:MM[-H:MM]`).
2. `AgendaUiState`: `cursorKey: String? = null`.
3. `AgendaViewModel`:
   - `moveCursor(delta: Int)`: строит `AgendaLayout.items(state)`; курсор
     стоит на `Item.Row`; нет курсора → `delta > 0` → первая строка,
     `delta < 0` → последняя; clamp на границах (без переноса); журнал
     `ui.agenda.key` (`command=next-row|previous-row`, `boundary=true` только
     при clamp);
   - `anchorCursor()`: ре-анкер по ключу после `refresh()` — если строки нет,
     clamp по прежнему порядковому номеру; пустой список → `null`;
   - `refresh()` не сбрасывает `cursorKey` (FR-8).
4. Unit-тесты: `AgendaLayoutTest`, дополнения `AgendaViewModelTest`.

## Acceptance criteria

- **AC-1.** `AgendaLayout.items` в трёх режимах даёт порядок, идентичный
  текущему рендеру (дни, секции, свёрнутые разделы, дневные заголовки только
  в WEEK); unit-тест сравнивает последовательность ключей с ожидаемой.
- **AC-2.** `moveCursor(+1/-1)` двигается только по строкам (заголовки
  пропускаются), clamp на границах, первый вызов ставит курсор на первую/
  последнюю строку.
- **AC-3.** `cursorKey` переживает `refresh()`, `setViewMode`, `shiftWeek`,
  фильтры; при исчезновении строки — clamp по номеру; пустой список — `null`.
- **AC-4.** `:app:testDebugUnitTest` зелёный; рендер экрана не изменён.

## Проверки

- `./gradlew :app:testDebugUnitTest` (JAVA_HOME/ANDROID_HOME — AGENTS.md).
- `git diff --stat` + ключевые ханки до коммита (R-REVIEW).

## Запреты

- Не менять `AgendaScreen` (это T-289) и `AgendaPresentation`.
- Не менять Room/parser/save-pipeline, `:core:editor`.
- Не менять поведение `refresh`/`scheduleRefresh` (S-042).
- Не добавлять зависимости.

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaLayout.kt` (new)
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaViewModel.kt`
- `app/src/test/java/com/example/andromacs/feature/agenda/AgendaLayoutTest.kt` (new)
- `app/src/test/java/com/example/andromacs/feature/agenda/AgendaViewModelTest.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-03 | Создано (S-053 accepted 2026-12-03 «принимаю») |
| 2026-12-03 | Выполнено: `AgendaLayout` (items/rowKeyOf/lazyKeyOf/identityOf) + `AgendaCursor` (move/reanchor/indexOf) + `cursorKey`/`moveCursor`/`cursorEntry`/ре-анкер в VM; AgendaLayoutTest 19/0, AgendaViewModelTest 44/0, весь `:app:testDebugUnitTest` 1063/0. |

> Круги: 1; модель основной сессии (DeepSeek V4.1 Flash 1017).
