# T-204: TODO/DONE-цикл в outline — repository, VM, пункт меню, баннер ошибок

- **ID:** T-204
- **Статус:** `done` (2026-11-15, проверки зелёные; коммит — primary)
- **Milestone:** M44
- **Связь со спецификацией:** S-037 (FR-T1, FR-T4…FR-T6, TC-4, TC-6 частично, TC-7)

## Контекст

T-203 дал ядро: `TodoKeywordSet.nextOf(current)` (:core:parser) и
`TodoKeywordEdit.apply(buffer, TodoTarget(startLine, currentKeyword), next)`
(:core:editor). T-202 откатил выделение. Нужен app-слой по паттерну clock-in:
`ClockRepository`/`MirrorClockRepository` (feature/clock/) → `SafSavePipeline`;
в VM — `runClock`-обёртка (`_clockFailure`, `load()` после Saved);
в `AppContainer` есть `todoKeywordsCache: TodoKeywordSet` (обновляется из
настроек S-021) и `safSavePipeline`.

## Описание работы

1. **Новый пакет `app/src/main/java/com/example/andromacs/feature/todo/`:**
   - `TodoCycleRepository.kt`:
     ```kotlin
     enum class TodoFailure { NOT_FOUND, FILE_MISSING, MIRROR_STALE, CONFLICT, SAVE_ERROR, LOAD_FAILED }
     sealed interface TodoCycleOutcome {
         data class Saved(val from: String?, val to: String?) : TodoCycleOutcome
         data class Failed(val failure: TodoFailure, val detail: String? = null) : TodoCycleOutcome
     }
     interface TodoCycleRepository {
         suspend fun cycle(relativePath: String, headlineStartLine: Int): TodoCycleOutcome
     }
     ```
   - `MirrorTodoCycleRepository.kt` — копия паттерна `MirrorClockRepository`:
     settings → rootId; байты зеркала + freshness (`FileStateStore`/fingerprint,
     MIRROR_STALE); парсинг (`OrgDocumentReader`, LOAD_FAILED); поиск
     `Headline` по startLine (NOT_FOUND); `next = keywords().nextOf(headline.todoKeyword)`;
     `TodoKeywordEdit.apply(EditorBuffer.fromBytes(bytes), TodoTarget(startLine, headline.todoKeyword), next)`;
     `savePipeline.save(relativePath, result.toBytes())` → маппинг SaveOutcome
     (CONFLICT/SAVE_ERROR); успех → `Saved(from, to)`. `keywords: () -> TodoKeywordSet`
     — параметр конструктора (в контейнере: `{ todoKeywordsCache }`).
2. **`AppContainer.kt`:** `val todoCycleRepository: TodoCycleRepository by lazy {
   MirrorTodoCycleRepository(settingsRepository, mirrorStore, safSavePipeline,
   keywords = { todoKeywordsCache }) }`; прокинуть в `OutlineViewModel.factory`
   (параметр `todoCycleRepository: TodoCycleRepository? = null` — по образцу
   `clockRepository`).
3. **`OutlineViewModel.kt`:** `_todoFailure: MutableStateFlow<TodoFailure?>` +
   публичный `todoFailure`; `fun cycleTodoKeyword(headline: Headline)` —
   по образцу `clockIn`/`runClock`: сброс failure, `withContext(ioDispatcher)`,
   catch → Failed(SAVE_ERROR); `Saved` → `AppLog.event("ui.outline.todo_cycle",
   line/from/to)` + `load()`; `Failed` → `_todoFailure.value = failure`.
4. **`OutlineScreen.kt`:**
   - `OutlineRoute`: проброс `todoCycleRepository` в factory;
     `collectAsState(todoFailure)`; параметр `onCycleTodo = viewModel::cycleTodoKeyword`
     и `todoFailure` в `OutlineScreen`.
   - Меню строки (`DropdownMenu` в `OutlineRow`): новый пункт «Переключить
     TODO/DONE» ПОСЛЕ fold-пункта, виден всегда; testTag
     `outline-todo-cycle-<startLine>`; клик → `onCycleTodo(headline)`,
     журнал не дублировать (пишет VM).
   - Баннер ошибки: рядом с `outline-clock-error` — `todoFailure?.let { ... }`,
     testTag `outline-todo-error`, тексты: новые строки `todo_error_not_found`
     («Заголовок не найден — файл изменился?»), `todo_error_missing`,
     `todo_error_stale`, `todo_error_conflict`, `todo_error_save`,
     `todo_error_load` — или переиспользуй `clock_error_*` где смысл 1:1
     (missing/stale/conflict/save/load), тогда новая только not_found. Выбор
     отрази в отчёте.
   - Строка меню: `outline_todo_cycle` = «Переключить TODO/DONE».
5. **Тесты:**
   - JVM `OutlineViewModelTest`: fake TodoCycleRepository — Saved → load +
     failure=null; Failed(X) → todoFailure=X; исключение → SAVE_ERROR (≥3 кейса).
   - JVM `MirrorTodoCycleRepositoryTest` (если паттернMirrorClockRepository
     тестируется — по тому же образцу; иначе минимум — чистая логика маппинга
     outcome): успех (from=TODO,to=NEXT), NOT_FOUND, MIRROR_STALE.
   - Instrumented `OutlineScreenTest`: меню строки содержит пункт
     (`outline-todo-cycle-0`), клик вызывает колбэк с headline; баннер
     `outline-todo-error` при todoFailure. (Только компиляция
     `:app:compileDebugAndroidTestKotlin`; прогон — T-206.)
6. **Maestro:** новый `.maestro/39_outline_todo_cycle.yaml` по образцу 38-го
   (до удаления)/35-го: demo.org → тап строки «TODO …» → меню → «Переключить
   TODO/DONE» → строка показывает `NEXT` → повтор → `WAITING`. НЕ запускать.
7. **CHANGELOG** (Unreleased): пункт про TODO/DONE-цикл.

## Acceptance criteria

- AC-1: TC-4 — VM/repo тесты зелёные; `:app:testDebugUnitTest` зелёный.
- AC-2: пункт меню виден на всех строках, вызывает repo-цикл; после успеха
  outline перезагружается с новым ключевиком (грань TODO_KEYWORD/DONE_KEYWORD — S-030).
- AC-3: ошибки → баннер `outline-todo-error`; файл при ошибке не пишется.
- AC-4: `ui.outline.todo_cycle` в журнале с line/from/to; запрос save-pipeline
  один (NFR-2); автокоммит истории — существующий механизм (не трогать).
- AC-5: `:app:compileDebugAndroidTestKotlin` + `:app:lintDebug` зелёные.

## Definition of done

- AC выполнены; обновлены этот файл, CHANGELOG; коммит primary:
  `feat(outline): TODO/DONE-цикл в меню строки (S-037, T-204)`.

## Необходимые тесты

- JVM: VM ≥3, repo ≥3; instrumented: ≥2 (компиляция здесь, прогон T-206).

## Риски

- Рассинхрон `headline.todoKeyword` с байтами (файл изменился) → freshness-
  проверка зеркала как в clock/properties (MIRROR_STALE).
- `AppContainer` — большой файл, лезть точечно (by lazy + factory-параметр).

## Зависимости

- От: T-202 (OutlineScreen без selection), T-203 (nextOf/TodoKeywordEdit);
  на: T-205 (общий OutlineScreen.kt — строго последовательно), T-206.

## Оценка сложности

M

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/todo/{TodoCycleRepository.kt, MirrorTodoCycleRepository.kt}` (новые)
- `app/src/main/java/com/example/andromacs/app/AppContainer.kt`
- `app/src/main/java/com/example/andromacs/feature/outline/{OutlineViewModel.kt, OutlineScreen.kt}`
- `app/src/main/res/values/strings.xml`
- `app/src/test/.../OutlineViewModelTest.kt` (+ возможно `MirrorTodoCycleRepositoryTest.kt`)
- `app/src/androidTest/.../OutlineScreenTest.kt`
- `.maestro/39_outline_todo_cycle.yaml` (новый)
- `CHANGELOG.md`

## Запреты

- Не трогать `:core:*` (T-203 сделан), не реализовывать поиск (T-205).
- Не запускать эмулятор/instrumented/Maestro/assembleDebug; НЕ коммитить;
  демоны Gradle остановить после проверок.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-15 | Создано (primary) |
| 2026-11-15 | Реализовано (executor): новые `feature/todo/{TodoCycleRepository,MirrorTodoCycleRepository}.kt`; wiring `AppContainer.todoCycleRepository` + `OutlineRoute`/`OutlineViewModel.factory`; VM `cycleTodoKeyword`/`todoFailure`, событие `ui.outline.todo_cycle` (line/from/to, отсутствующий ключевик — `none`); пункт меню `outline-todo-cycle-<line>` после fold-пункта; баннер `outline-todo-error`; строки: новая `todo_error_not_found`, остальные — `clock_error_missing/stale/conflict/save/load`. Тесты: JVM `OutlineViewModelTest` +4, новый `MirrorTodoCycleRepositoryTest` 6 (успех TODO→NEXT, вставка TODO, удаление CANCEL, NOT_FOUND, MIRROR_STALE, CONFLICT); instrumented `OutlineScreenTest` +2 (только компиляция); Maestro `39_outline_todo_cycle.yaml` (не запускался). Проверки: `:app:testDebugUnitTest` 496 тестов/0 failures (Rust-ядро host собрано, пропусков 0), `:app:compileDebugAndroidTestKotlin`, `:app:lintDebug` — BUILD SUCCESSFUL. Отклонение: конструктор repo принимает `EditorSaveRepository` (интерфейс) вместо конкретного `SafSavePipeline` — контракт вызова тот же, но паттерн становится тестируемым на JVM. |
