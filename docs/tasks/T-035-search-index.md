# T-035: Поиск по индексу и переход к позиции (M5)

- **ID:** T-035
- **Статус:** done (JVM-модель проверена; Room/ViewModel/UI не проверялись — нет SDK)
- **Milestone:** M5
- **Связь со спецификацией:** S-006

## Контекст

US-13: найти заголовок и открыть файл на нужной строке. OQ-004 (FTS5 vs скан) нужно
закрыть до появления экрана T-036.

## Что сделано (2026-10-29)

### OQ-004 — решение

**M5 ищет только заголовки** через Room `headlines` + `searchByTitle` (LIKE/индекс),
кандидаты ранжируются чистым `OrgSearch`. **FTS5 и скан зеркала для тела не вводятся**:

- в схеме M5 нет тела, FTS5 потребовал бы виртуальную таблицу и отдельную индексацию;
- скан зеркала на каждый запрос не масштабируется и дублирует источник правды;
- NFR по 10k заголовкам достигается обычным индексом/кандидатным запросом.

Тело/FTS5 — отдельная задача после M5 при необходимости. OQ-004 обновлён; ADR-0004 не
меняется (схема остаётся кэшем).

### Чистая модель (`:core:parser`)

`SearchQuery`:

- `text` нормализуется (`trim`, collapse whitespace, lowercase ROOT);
- `terms` — все термы должны встречаться;
- фильтры `todo` (case-insensitive) и `planned` (`true` — есть plannedDate, `false` — нет);
- `limit` default **50**, `isEmpty`.

`SearchResult`: `filePath`, `startLine`, `headline`, `todoKeyword`, `context`, `matchKind`.
`context` зарезервирован под body-snippet; в M5 пуст (body не индексируется).

`OrgSearch.search(rows, query)`:

- фильтры, все термы;
- ранг `EXACT > PREFIX > SUBSTRING`, затем `filePath`, `startLine` — стабильный порядок;
- `limit` после ранжирования.

### Repository / ViewModel

- `SearchRepository` → `SearchResults(results, indexStale)`.
- `RoomSearchRepository`: `dao.searchByTitle(query, 10_000)`; при пустом результате
  (Unicode-регистр, SQLite LIKE не делает Unicode case folding) — `getAllHeadlines`
  fallback; затем `OrgSearch`. `indexStale` — сравнение manifest fingerprint с
  `org_files` (missing/different → true).
- `SearchViewModel` (`feature.search`): query → debounce 250 ms → результаты;
  пустой запрос не ходит в БД; `loading`, `indexStale`, `errorMessage`, `retry`.
- `AppContainer.searchRepository`.

### Переход к startLine

- `OutlineRoute`/`OutlineScreen` получили `initialStartLine`; `OutlineContent` использует
  `LazyListState` и `LaunchedEffect` — прокрутка к первому заголовку с
  `startLine >= target` (или последнему).
- `MainActivity` хранит `openAtLine`; T-036 подключит его из результата поиска.
- Полноценный экран поиска/ввода — T-036; в T-035 реализован только plumbing.

### Тесты (факт)

`OrgSearchTest` — **9 тестов**:

- exact/prefix/substring ranking;
- стабильный порядок при равных матчах;
- все термы;
- фильтры todo/planned;
- limit после ранжирования;
- пустой/пробельный запрос;
- Unicode-запрос (`ОТЧЁТ` → `отчёт`);
- позиция/file из фикстуры `todo.org`;
- default limit/нормализация.

Итог: `:core:parser:test` — **131 тест, 0 ошибок** (было 122; +9).
`:core:io` 200, `:core:editor` 41.

App-тесты (написаны, **не запускались**): `SearchViewModelTest` 3; Room/UI не
компилировались (нет SDK).

## Acceptance criteria

- AC-1: Поиск находит заголовки; позиции корректны. ✅ JVM-модель/фикстуры; Room-запрос
  не запускался.
- AC-2: 10k заголовков ≤ 100 мс — **не замерено** (нет SDK/Robolectric); модель линейная,
  кандидаты ограничены 10k. Зафиксировано как риск.
- AC-3: Переход открывает файл и прокручивает к `startLine`. ✅ plumbing/код; UI не
  проверялся.
- AC-4: Устаревший индекс → `indexStale` по fingerprint. ✅ код; Room не проверялся.
  «Фантомные» результаты не скрываются полностью, но помечаются.

## Definition of done

- OQ-004/S-006/STATE/BACKLOG/CHANGELOG/roadmap обновлены.
- `./scripts/check.sh` ✅ (JVM; Android SKIP).
- Room/UI честно unverified; дерево чистое.

## Необходимые тесты

- unit: нормализация/ранжирование/лимит/фильтры/Unicode/стабильность — ✅ 9.
- Robolectric: LIKE/DAO — не запускался.
- navigation: `startLine` в Outline — заготовка, не запускалась.

## Риски

- Room/`SearchViewModel`/Outline UI не компилировались; SQL fallback/Unicode и Compose
  scroll выявит SDK-прогон.
- `searchByTitle` LIKE ASCII-only; Unicode case fallback ограничен 10k строк.
- `indexStale` — эвристика (manifest vs index), не автоматический refresh; T-036
  показывает пометку.
- `startLine` может устареть между поиском и открытием (re-check не реализован; outline
  открывается по текущему зеркалу, позиция может сместиться).
- Body-search/FTS5 отложены; OQ-004 закрыт только для M5.

## Зависимости

От: T-033, T-034. На: T-036.

## Оценка сложности

M

## Затронутые файлы

- `core/parser/.../OrgSearch.kt` (+`OrgSearchTest`)
- `app/.../feature/search/{SearchRepository,SearchViewModel}.kt` (+VM test)
- `app/.../core/database/{RoomSearchRepository,IndexEntityMapper,IndexDao}.kt`
- `app/.../feature/outline/OutlineScreen.kt`, `MainActivity.kt`, `AppContainer.kt`
- docs/OPEN-QUESTIONS, S-006, STATE, BACKLOG, CHANGELOG, roadmap

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M5 по S-006) |
| 2026-10-29 | Реализовано: `SearchQuery`/`OrgSearch`/`SearchResult`, `RoomSearchRepository`/`SearchViewModel`, `indexStale`, Outline scroll по `initialStartLine`; +9 JVM-тестов (parser 131). OQ-004 решён (только заголовки, FTS5 позже); Room/UI не проверены. |
