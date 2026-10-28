# T-036: Экран поиска и статус индекса (M5)

- **ID:** T-036
- **Статус:** done (UI-код написан; Compose/Room не проверялись — нет SDK)
- **Milestone:** M5
- **Связь со спецификацией:** S-006

## Контекст

T-035 дал модель, repository/VM и прокрутку Outline к `startLine`. Нужен пользовательский
вход в поиск, список результатов и видимый статус индексации.

## Что сделано (2026-10-29)

### SearchScreen / SearchRoute (`feature.search`)

- `SearchRoute` собирает `SearchViewModel` (debounce 250 мс) и `IndexStatusStore`.
- `SearchScreen` (Material3):
  - поле ввода с иконкой/placeholder и testTag `search-input`;
  - результаты: TODO-бейдж, заголовок с подсветкой совпадений, `filePath · строка N`
    (1-based для человека), тап → `onOpen(filePath, startLine)`;
  - пустой запрос → «Введите запрос»; нет результатов → «Ничего не найдено»;
  - loading, ошибка + retry, баннер «Индекс устарел» + кнопка «Переиндексировать»
    (`IndexScheduling.enqueue`);
  - строка статуса `Индексация: N/M`, «Индекс обновлён» или число ошибок.
- Подсветка — чистый `SearchHighlighter` в `:core:parser`: все вхождения термов,
  case-insensitive, Unicode, слияние пересекающихся диапазонов.

### Вход и навигация

- Кнопка «Поиск» в шапке списка файлов (`files-search`).
- `MainActivity`: `searching`, `openedFromSearch`; результат открывает Outline с
  `openAtLine` (T-035), Back из Outline возвращает в поиск, из поиска — к списку.
- Editor/outline back stack не менялся.

### Тесты (факт)

- `SearchHighlightTest` — **4** теста: case-insensitive, слияние overlap, Unicode,
  пустой запрос/title. `:core:parser:test` — **135 тестов, 0 ошибок** (было 131).
- `:core:io` 200, `:core:editor` 41 — без изменений.
- App-тесты написаны, **не запускались**: `SearchScreenTest` 5 (empty/result click/
  stale reindex/status/typing), `SearchViewModelTest` 3, `OutlineScreenTest` 7
  (включая `initialStartLine`).

## Acceptance criteria

- AC-1: Ввод → результаты; клик открывает файл на позиции. ✅ код; UI не проверялся.
- AC-2: Debounce/отмена не показывают устаревший запрос. ✅ VM (T-035) + тест; UI
  не проверялся.
- AC-3: Пустой запрос и пустой результат — разные состояния. ✅ UI-код.
- AC-4: Статус индексации виден, не блокирует поиск. ✅ UI-код/IndexStatusStore;
  WorkManager unverified.

## Definition of done

- docs/10, S-006, STATE, BACKLOG, CHANGELOG обновлены; M5 закрыт.
- `./scripts/check.sh` ✅ (JVM; Android SKIP).
- UI/Room честно unverified; дерево чистое.

## Необходимые тесты

- unit: highlighter — ✅ 4.
- instrumented: поиск/статус — заготовки 5, не запускались.
- UI/Room/навигация на SDK — вручную.

## Риски

- Compose/`SearchScreen`/`SearchViewModel`/Room не компилировались; возможны ошибки
  API/импортов, которые выявит SDK.
- Подсветка упрощённая (подстрока/термы, без морфологии).
- `indexStale` — эвристика; «Переиндексировать» вызывает WorkManager, результат
  появляется после статуса.
- `startLine` может сместиться, если файл изменился между поиском и открытием.
- Большие результаты ограничены `SearchQuery.limit` (50); кандидаты — 10k.

## Зависимости

От: T-035. На: M6 (agenda использует индекс).

## Оценка сложности

M

## Затронутые файлы

- `core/parser/.../SearchHighlight.kt` (+тест)
- `app/.../feature/search/{SearchScreen,SearchRoute}.kt` (+instrumented тест)
- `app/.../feature/files/FolderSetupScreen.kt`, `MainActivity.kt`, strings
- docs/10, S-006, STATE, BACKLOG, CHANGELOG, roadmap

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M5 по S-006) |
| 2026-10-29 | Реализовано: SearchScreen/Route, подсветка (`SearchHighlighter`), entry в Files, `openAtLine`-навигация, stale/reindex и IndexStatus; +4 JVM-теста (parser 135); UI/Room не проверены. |
