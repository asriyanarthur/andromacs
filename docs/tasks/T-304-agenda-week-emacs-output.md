# T-304: Повестка «Даты» — недельный вывод как в org-agenda

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-304
- **Статус:** `done` (2026-12-06; AC-8 — dogfood владельца
  «подтверждаю»; финальный деплой `1c347db`)
- **Milestone:** M76
- **Связь со спецификацией:** [S-055](../specs/S-055-agenda-week-emacs-output.md)
  (правит S-031 FR-C1…C3/FR-D1 и S-039 FR-D1/D2 **для вида «Даты»**)
- **Обоснование выбора движка:** `Rust/нативно` — недельный вывод строится
  из уже индексируемых полей (`plannedDate` raw, `plannedKind`,
  `AgendaEntry.startTime/endTime/dateKind`); Emacs-движок не вызывается
  (ADR-0005, ADR-0017 §4, R-ENGINE).

## Контекст

Владелец: «вывод в agenda сделай как в emacs orgmode agenda» + скриншот
десктопного `org-agenda` week view (`83.jpg` в папке тестирования). Уточнения
владельца в том же ходе:

1. сетка часов и строка `now` — **только для сегодняшнего дня** (как на фото);
2. Emacs-вывод — **только вид «Даты»** (дефолт); «Неделя»/«Список» без
   изменений;
3. **все 7 дней** недели, включая пустые;
4. колонка категории — **своя ширина по самой длинной категории**, не
   жёсткое Emacs `%-12:c`.

Сейчас «Даты» рисует только дни с задачами, время — отдельной узкой
колонкой без точек/сетки, просрочка — хвостом `Sched. 3x: <2020-01-01 Wed>`.

Эталон формата сверен по исходникам org 9.8 (bundled Emacs 30.2):
`org-agenda-format-date-aligned` (`%-10s %2d %s %4d` + ` W%02d`),
`org-agenda-prefix-format` (`" %i %-12:c%?-12t% s"`), `org-agenda-time-grid`
(`(800 1000 1200 1400 1600 1800 2000)`, `"......"`, `"----------------"`),
`org-agenda-scheduled-leaders` (`"Scheduled: "`, `"Sched.%2dx: "`),
`org-agenda-deadline-leaders` (`"Deadline:  "`, `"In %3d d.: "`, `"%2d d. ago: "`).

## Описание работы

1. `:core:parser`
   - `OrgFace` + `TIME_GRID`, `AGENDA_CURRENT_TIME`.
   - `AgendaDays.weekHeader(date, locale, withWeek)` — Emacs-формат дневного
     заголовка недели «Дат».
   - `AgendaDays.weekLeader(entry, isToday)` — лидер строки «Дат»
     (`Scheduled:`/`Deadline:`/`Sched.%2dx:`/`%2d d. ago:`/пусто).
2. `:app/ui/theme` — `OrgFaces` + `timeGrid`, `currentTime` (light/dark,
   `spanStyle`).
3. `:app/feature/agenda` — новый `AgendaWeekText`: ширины колонок
   (`categoryWidth`, фикс 12 для времени при наличии timed-строк), ячейка
   времени (точки-заполнители), `AnnotatedString` строки.
4. `AgendaLayout` — раскладка «Дат»: 7 `DayHeader` (с `withWeek` только
   первый и признаком «сегодня»), `GridHour`, `NowLine`, строки с полями
   `categoryWidth`/`timeCell`/`leader`; стабильные уникальные ключи.
5. `AgendaScreen` — рендер `weekHeader`, `GridHour`, `NowLine`, нового
   `AgendaRow` (один `Text`, ellipsis); WEEK/LIST — прежний путь.
6. Тесты: `:core:parser` (`AgendaDaysTest`), `:app` (`AgendaWeekTextTest`,
   `AgendaLayoutTest`), instrumented `AgendaScreenTest`,
   `AgendaCursorFocusTest`; флоу Maestro 85.

## Acceptance criteria

- AC-1: «Даты» — семь заголовков недели Emacs-формата
  (`Суббота     5 декабря 2026 W49` / `Saturday    5 December 2026 W49`),
  ISO-неделя на первой строке окна, пустые дни видны, сегодня — жирный
  курсив.
- AC-2: при `startTime != null` в неделе и `weekOffset = 0` у сегодняшнего
  дня — часовые линии 8:00…20:00 с `----------------`, строка `now` с
  `now - - - …`; timed-строки между линиями, untimed — ниже.
- AC-3: лидеры в колонке времени без `<дата>`: `Scheduled: `, `Deadline: `,
  `Sched.%2dx: `, `%2d d. ago: `; `BODY`/`null` — без лидера; у
  просроченной timed-строки время не печатается (только лидер, как Emacs).
- AC-4: колонка категории выровнена по самой длинной категории окна; теги
  жирным в конце; строка однострочная с ellipsis.
- AC-5: WEEK/LIST визуально и в тестах прежние; жесты/курсор/`testTag`
  работают, часовые линии и `now` курсором пропускаются.
- AC-6: пустая неделя — `agenda-empty`; `weekOffset ≠ 0` — без grid/now.
- AC-7: unit `:core:parser`, `:app` зелёные; затронутые instrumented
  классы зелёные; Maestro 85 (точечно) PASS; visual sanity light+dark.
- AC-8: dogfood владельца по чек-листу.

## Definition of done

- AC-1…AC-7 проверены командами ниже; AC-8 — dogfood владельца.
- Обновлены: `docs/specs/S-055-…`, этот файл, STATE/BACKLOG/CHANGELOG,
  реестр деплоев, `feature/agenda/README.md`.
- Деплой APK с dogfood-чек-листом (R-DEPLOY).
- Независимое ревью R-REVIEW-IND до закрытия M76.

## Dogfood-чек-лист

1. Открыть повестку (вид «Даты») → видны 7 строк дней недели; сегодняшний —
   жирный курсив; у пустых дней только заголовок.
2. Прокрутить к сегодняшнему дню → есть линии `8:00`…`20:00` с дефисами и
   строка `now` со временем.
3. Задача с `SCHEDULED <… 9:00>` сегодня → строка стоит на линии 9:00
   (между 8:00 и 10:00) с точками после времени.
4. Задача с диапазоном `10:30-11:30` → в колонке `10:30-11:30` без точек.
5. Просроченная scheduled → в сегодняшнем дне лидер `Sched.NNNx:` (без
   даты); просроченный `DEADLINE` → `NN d. ago:`.
6. `f`/`b` (или ‹ / ›) на неделю вперёд/назад → сетки и `now` нет, заголовки
   дней и строки на месте.
7. Переключить «Неделя» и «Список» → прежний вид (секции, `Sched. Nx:` с
   датой в хвосте); вернуться в «Даты» — неделя снова в Emacs-виде.

## Необходимые тесты

- unit `:core:parser`: `AgendaDaysTest` — `weekHeader` (ru/en, withWeek,
  паддинг), `weekLeader` (все ветки).
- unit `:app`: новый `AgendaWeekTextTest` — ширины колонок, точки/диапазон,
  лидер, ключевик/приоритет/заголовок/теги, лица; `AgendaLayoutTest` —
  7 заголовков, grid/now, weekOffset, ключи, порядок.
- instrumented: `AgendaScreenTest`, `AgendaCursorFocusTest` (затронутые
  кейсы «Дат»).
- Maestro: `.maestro/85_agenda_time_panel.yaml` (ассерты «Дат»).

## Риски

- Длинная строка на узком экране → ellipsis съест заголовок; митигация:
  колонка категории по содержимому, теги в конце (обрезка — как в Emacs на
  терминале).
- Расхождение unit/instrumented по ширине символов → митигация: ширина
  считается в символах чистой функцией, тесты проверяют текст без Compose.
- Регресс WEEK/LIST → митигация: путь WEEK/LIST не меняется, тесты
  закрепляют прежний формат.

## Зависимости

- От: S-031, S-039, S-043 (FR-13), S-053, S-030.
- На: нет.

## Оценка сложности

M (1 день).

## Затронутые файлы

- `core/parser/src/main/java/com/example/andromacs/core/parser/OrgFace.kt`,
  `AgendaDays.kt`
- `app/src/main/java/com/example/andromacs/ui/theme/OrgFaces.kt`
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaWeekText.kt`
  (новый), `AgendaLayout.kt`, `AgendaScreen.kt`, `README.md`
- тесты: `core/parser/.../AgendaDaysTest.kt`,
  `app/src/test/.../agenda/AgendaWeekTextTest.kt` (новый),
  `AgendaLayoutTest.kt`, `AgendaRowTextTest.kt` (если затрагивается),
  `app/src/androidTest/.../agenda/AgendaScreenTest.kt`,
  `AgendaCursorFocusTest.kt`
- `.maestro/85_agenda_time_panel.yaml`
- docs: S-055, этот файл, STATE/BACKLOG/CHANGELOG, реестр деплоев.

## Отчёт (круг 1)

- **`:core:parser`** — `OrgFace.TIME_GRID`/`AGENDA_CURRENT_TIME`;
  `AgendaDays.weekHeader` (Emacs `%-10s %2d %s %4d` + ` W##`),
  `AgendaDays.weekLeader` (`Scheduled:  `, `Deadline:   `, `Sched.%2dx:  `,
  `%2d d. ago:  `, `In %3d d.:  `; BODY — без лидера). Unit: 443/0,
  новые тесты в `AgendaDaysTest`.
- **`:app`** — `OrgFaces.timeGrid`/`currentTime` (light `#B8860B`,
  dark `#EEDD82`, org-time-grid/org-agenda-current-time);
  `AgendaWeekText` (новый, чистый: `%5s` + `......`, диапазон без точек,
  `%-12:c` по самой длинной категории, grid/now, annotated-строка);
  `AgendaPresentation.datesWindow`; `AgendaLayout` — 7 `DayHeader`
  (`withWeek`/`isToday`), `GridHour`/`NowLine` (ключи
  `dates-grid-<date>-<HHmm>`, `dates-now-<date>`), `Row` + `categoryWidth`/
  `timeCell`/`leader`/`leaderFace`; `AgendaScreen` — рендер недельного
  заголовка/линий/строки, сброс скролла при смене вида/недели;
  `AgendaUiState.now` + `nowProvider` во VM. Unit `:app` 1116/0
  (`AgendaWeekTextTest` 15 новых, `AgendaLayoutTest` обновлён/дополнен).
- **Instrumented** — `AgendaScreenTest` 83/83 (5 новых «Дат»-кейсов,
  `timeColumn_*` переписаны под новые ячейки), `AgendaCursorFocusTest` +
  `AgendaFocusRestorationTest` 20/20.
- **Maestro** — 85 переписан под недельный вывод (+ ассерты grid/`now`/
  `Scheduled:`/отсутствия хвоста `<дата>`), 75 и 80 получили
  `scrollUntilVisible` (перф-фикстура владельца `home.org` даёт 1413
  просроченных строк — строка уходила за экран; падало и на прежнем APK).
  Точечно: 00,70,75,80,85,109 — 6/6 PASS (трассировка R-TRACE в комментариях
  флоу обновлена).
- **Сверка с живым org-agenda** (Emacs 30.2, `org-agenda-list` в batch):
  время печатается только у строки на своём дне (`current == schedule`) —
  у просроченной timed-строки в колонке стоит только лидер, а
  `require-timed` сетки считает только timed-строки своего дня. Исправлено
  вторым коммитом (48c2735) + тесты
  `dates_overdueRowsShowOnlyTheLeaderWithoutTheTimeCell`,
  `dates_gridNeedsATimedRowOnItsOwnDay`.
- **Visual sanity** — light+dark на эмуляторе: недельный заголовок,
  сетка 8:00…20:00, `now` (14:45), лидеры, читаемость (dark — жёлтая сетка
  на тёмном, light — тёмно-золотая).

Круги: 2; DeepSeek V4.1 Flash (primary) — круг 2 причина `дефект`
(расхождение с живым org-agenda, найдено самопроверкой до ревью).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-05 | Создано по запросу владельца (скриншот org-agenda) + 4 уточнения |
| 2026-12-05 | Круг 1: реализация, тесты, Maestro 85/75/80, visual sanity |
| 2026-12-05 | Круг 2 (дефект, сверка с Emacs): просрочка без времени; сетка по timed своего дня; флейк IME в `mxFab`; передеплой |
| 2026-12-06 | Dogfood подтверждён владельцем («m76 и m77 тоже подтверждаю»); M76 закрыт — [архив](../history/milestones/M76.md) |

