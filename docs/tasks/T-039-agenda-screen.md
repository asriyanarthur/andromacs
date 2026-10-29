# T-039: AgendaViewModel и экран «Сегодня/Неделя» (M6)

- **ID:** T-039
- **Статус:** done (JVM/VM-код написан; Compose/UI не проверялись — нет SDK)
- **Milestone:** M6
- **Связь со спецификацией:** S-007

## Контекст

T-038 даёт `AgendaGroups` из индекса; нужен режим Today/Week, экран секций и переход
к задаче. Экран должен переиспользовать существующий `openAtLine`-механизм.

## Что сделано (2026-10-29)

### Режимы (решение)

- **Today**: секции `Overdue + Today` — фокус на сегодняшней работе.
- **Week**: секции `Overdue + Today + ThisWeek + NoDate` — полный недельный обзор,
  включая backlog без даты.
- пустые секции не показываются; пустой набор секций → «Задач нет»;
- переключение режима локальное, без повторного запроса к БД (группы уже загружены).

Чистая логика режимов — `AgendaView.sections(groups, mode)` в `:core/parser`.

### ViewModel (`feature.agenda`)

- `AgendaViewModel`: `AgendaUiState(mode, groups, loading, errorMessage)` + `sections`/
  `isEmpty`;
- `todayProvider` injectable, по умолчанию `LocalDate.now()`;
- `refresh()` на IO, отмена предыдущего Job, `retry`;
- `setMode` без перезагрузки;
- ошибка/пустые группы — отдельные состояния.

### Screen (`AgendaRoute`/`AgendaScreen`)

- TopAppBar «Agenda» + Back;
- `FilterChip` «Сегодня»/«Неделя» (`agenda-mode-*`);
- секции с counts: «Просрочено (N)» (error color), «Сегодня», «На этой неделе»,
  «Без даты»;
- строка: TODO-бейдж, заголовок, дата (если есть), `filePath`; тап → `onOpen(filePath,
  startLine)`;
- loading / error+retry / empty («Задач нет»);
- строка статуса индексации при `IndexStatus.running`.

### Вход

- Кнопка «Agenda» в шапке списка файлов (`files-agenda`).
- `MainActivity`: состояние `agenda`/`openedFromAgenda`; результат открывает Outline
  с `openAtLine`, Back из Outline возвращает в Agenda.

### Тесты (факт)

- `AgendaViewTest` — **4**: Today-секции, Week-секции, omitting empty, empty groups.
- `:core:parser:test` — **157 тестов, 0 ошибок** (было 153; +4).
- `:core:io` 200, `:core:editor` 41.
- App-тесты (написаны, **не запускались**): `AgendaViewModelTest` 4,
  `AgendaScreenTest` 5, `FolderSetupScreenTest` +1 (agenda entry).

## Acceptance criteria

- AC-1: Оба режима показывают корректные группы/строки — ✅ JVM-логика; UI не проверялся.
- AC-2: Пустая agenda и ошибка — отдельные состояния — ✅ код/VM; UI не проверялся.
- AC-3: Клик передаёт `filePath + startLine` — ✅ код; instrumented не запускался.
- AC-4: UI не блокируется, данные на IO — ✅ код; Room не компилировался.

## Definition of done

- docs/10/STATE/BACKLOG/CHANGELOG/roadmap обновлены.
- `./scripts/check.sh` ✅ (JVM; Android SKIP).
- UI/Room unverified; дерево чистое.

## Необходимые тесты

- unit: режимы/секции — ✅ 4; VM — 4 заготовки; instrumented — 5 заготовок.

## Риски

- Compose/`AgendaScreen`/`AgendaViewModel`/`RoomAgendaRepository` не компилировались без SDK.
- Today-режим намеренно не показывает будущие/без-датные задачи; Week показывает NoDate.
- Пустые секции скрыты; counts показываются только для непустых.
- Смена дня/таймзона/обновление после sync — T-040; сейчас refresh только при входе/retry.
- Большие списки — LazyColumn; 10k candidate limit.

## Зависимости

От: T-038. На: T-040.

## Оценка сложности

M

## Затронутые файлы

- `core/parser/.../AgendaView.kt` (+`AgendaViewTest`)
- `app/.../feature/agenda/{AgendaRepository,AgendaViewModel,AgendaScreen}.kt`
- `app/.../feature/files/FolderSetupScreen.kt`, `MainActivity.kt`, strings
- app tests, docs/10/STATE/BACKLOG/CHANGELOG/roadmap

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M6 по S-007) |
| 2026-10-29 | Реализовано: `AgendaView` (Today/Week), `AgendaViewModel`, `AgendaScreen`, entry из Files и `openAtLine`; +4 JVM-теста (parser 157). UI/Room не проверены. |
