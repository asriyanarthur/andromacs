# T-038: Выборка и группировка agenda (M6)

- **ID:** T-038
- **Статус:** done (JVM-выборка проверена; Room/App-обвязка не проверена — нет SDK)
- **Milestone:** M6
- **Связь со спецификацией:** S-007

## Контекст

Agenda нужна как выборка «Просрочено/Сегодня/Неделя/Без даты» из индекса S-006.
M5 хранит `headlines` (todo, plannedDate, filePath, startLine), T-037 даёт
`AgendaDateParser`/`AgendaEntry`. `agenda_entries` по решению T-033 **нет** — работаем
поверх `headlines`.

## Что сделано (2026-10-29)

### Чистая логика (`:core:parser`)

`AgendaGroups(overdue, today, thisWeek, noDate)` + counts (overdue/today/thisWeek/noDate/
total).

`AgendaSelector.select(rows, today, weekEnd = today + 7)`:

- кандидаты: `todoKeyword != null && uppercase != "DONE"`;
  - **DONE исключён** case-insensitive;
  - **CANCELLED и другие workflow-ключи считаются активными** (M6 не угадывает
    пользовательские DONE-группы; исключаем только DONE, как согласовано);
- `Overdue` — due < today;
- `Today` — due == today;
- `ThisWeek` — due > today && due < weekEnd (exclusive, как T-037);
- `NoDate` — TODO без даты/с невалидной датой;
- due >= weekEnd не попадает ни в одну группу (не agenda текущей недели);
- сортировка внутри группы: `dueDate` asc, затем `filePath`, `startLine`;
- пустой вход → пустые группы;
- лимитов нет; UI/репозиторий ограничивают кандидатов.

`AgendaEntryMapper.fromRow` используется для парсинга/предикатов; `AgendaEntry` уже
содержит isOverdue/isToday/isThisWeek.

### Repository (`:app`)

- `AgendaRepository.load(today): AgendaGroups`.
- `RoomAgendaRepository`:
  - SQL-кандидаты `IndexDao.getAgendaCandidates(limit = 10_000)`:
    `todoKeyword IS NOT NULL AND UPPER(todoKeyword) != 'DONE'`;
  - `HeadlineEntity.toRow()` → `AgendaSelector`;
  - сырой `plannedDate` — Org-текст, поэтому SQL-диапазон дат ненадёжен; даты
    фильтруются в чистом слое;
  - `today` передаёт вызывающий (T-039 возьмёт локальную дату устройства).
- `AppContainer.agendaRepository`.

### Тесты (факт)

`AgendaSelectionTest` — **9 тестов**:

- группы overdue/today/thisWeek/noDate;
- граница weekEnd exclusive (день 6/7/8), исключение будущего за неделей;
- DONE case-insensitive исключён; CANCELLED включён;
- нет todo → не кандидат;
- невалидная дата → NoDate;
- стабильный порядок dueDate→file→start;
- неделя через конец месяца/года;
- фикстуры `todo.org` (4 no-date TODO) и `planning.org` (Water thisWeek; Meeting без
  TODO не входит);
- пустой вход.

Итог: `:core:parser:test` — **153 теста, 0 ошибок** (было 144; +9).
`:core:io` 200, `:core:editor` 41.
Room-запросы/интеграция **не компилировались** (нет SDK).

## Acceptance criteria

- AC-1: «Сегодня»/«Неделя»/«Просрочено» корректны на фикстурах — ✅ JVM.
- AC-2: DONE исключён; no-date не попадает в датированные группы — ✅ JVM.
- AC-3: Порядок стабилен; 10k строк ≤ 100 мс — **не замерено**, модель линейная,
  кандидаты ограничены 10k. Риск.
- AC-4: Repository suspend/IO — ✅ код; Room не проверялся.

## Definition of done

- S-007/STATE/BACKLOG/CHANGELOG/roadmap обновлены.
- `./scripts/check.sh` ✅ (JVM; Android SKIP).
- Room/UI unverified; дерево чистое.

## Необходимые тесты

- unit: группы/границы/DONE/CANCELLED/no-date/порядок/фикстуры/пусто — ✅ 9.
- Robolectric: DAO candidate query — не запускался.

## Риски

- Room `getAgendaCandidates`/`RoomAgendaRepository` не компилировались; SQL
  `UPPER(todoKeyword)` полагается на ASCII (workflow-ключи Org — ASCII).
- `plannedDate` — одно raw-поле deadline-or-scheduled; разделение по видам дат потребует
  T-037/T-038 расширения схемы.
- CANCELLED считается активным по решению; если пользователь ожидает иначе — настройка
  позже.
- 10k candidate limit может усечь очень большой корпус; лимит кандидатов, не результатов.
- Таймзона/сегодня передаётся из T-039; device не проверялся.

## Зависимости

От: T-037. На: T-039.

## Оценка сложности

M

## Затронутые файлы

- `core/parser/.../AgendaSelection.kt` (+`AgendaSelectionTest`)
- `app/.../feature/agenda/AgendaRepository.kt`,
  `app/.../core/database/RoomAgendaRepository.kt`, `IndexDao/IndexEntityMapper`
- `AppContainer.kt`
- docs/S-007/STATE/BACKLOG/CHANGELOG/roadmap

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M6 по S-007) |
| 2026-10-29 | Реализовано: `AgendaSelector`/`AgendaGroups`, Room candidate query/repository; +9 JVM-тестов (parser 153). DONE исключён, CANCELLED включён; Room не проверялся. |
