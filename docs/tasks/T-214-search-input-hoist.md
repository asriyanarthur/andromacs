# T-214: Фикс `SearchScreenTest::typing_sendsQuery` — хойст состояния поля в тесте

- **ID:** T-214
- **Статус:** `done` (2026-11-16 — хойст состояния в тесте; `SearchScreenTest` 8/8 на `andromacs_test`, main-код не тронут)
- **Milestone:** M45
- **Связь со спецификацией:** S-038 (гейт T-211, AC-6); причина не связана с M45

## Контекст

Перепрогон connected после T-213 (HEAD 7886eca): 116/118 pass, 1 skip (ABI —
норма), 1 fail — `SearchScreenTest::typing_sendsQuery`
(`expected:<[door]> but was:<>`, детерминированно, 3 прогона).
`performClick` перед `performTextInput` (T-213) не помог.

Root-cause (tester): единственное отличие от 6 зелёных text-input тестов —
`SearchScreen` в тесте рендерится с **константным** `state = SearchUiState()`
(`query = ""`), значение в поле не возвращается. На Compose BOM 2026.01.01
(`TextFieldState`-based `OutlinedTextField`) ввод в полностью внешне
контролируемое поле, у которого значение не обновляется, отбрасывается на
следующей рекомпозиции. В зелёных тестах (`drawer-filter`, `agenda-query-input`,
`outline-mx/find-input`) поле владеет локальным `remember`-состоянием.

## Описание работы

1. `app/src/androidTest/java/com/example/andromacs/feature/search/SearchScreenTest.kt`,
   тест `typing_sendsQuery`: хойстить состояние — `var state by mutableStateOf(SearchUiState())`
   в `setContent`, `onQueryChanged = { state = state.copy(query = it); query = it }`
   (или эквивалент), ассерт — по текущему состоянию/колбэку. Альтернатива,
   если хойст не подойдёт: `performTextReplacement("door")` (идёт через
   `SetActions.SetText`). Предпочтителен хойст (проверяет реальный путь
   контролируемого поля). Убрать ставший ненужным `performClick` из T-213,
   если с хойстом он не нужен. Main-код (`SearchScreen.kt`) НЕ менять.
2. Проверка (новый быстрый контур, AGENTS.md п.8): поднять эмулятор
   andromacs_test headless,
   `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.search.SearchScreenTest`
   — 8/0. Затем эмулятор убить (M45 больше не нуждается), демоны Gradle
   ОСТАВИТЬ (впереди сборка deployer), `memory_pressure -Q`.
3. Обновить этот файл (статус/история).

## Acceptance criteria

- AC-1: `SearchScreenTest` 8/8 на эмуляторе; main-код не изменён.
- AC-2: diff — только SearchScreenTest.kt + этот task-файл.

## Definition of done

- AC выполнены; коммит primary: `test(search): хойст состояния поля в typing_sendsQuery (T-214)`.

## Необходимые тесты

- Прогон затронутого класса на эмуляторе (executor сам, п.8 AGENTS.md).

## Риски

- Если и хойст не стабилизирует ввод — зафиксировать в отчёте: тогда это
  баг `SearchScreen`-контролируемого поля на новом BOM (отдельная продуктовая
  задача, не блокирует деплой M45 — модуль не менялся с T-113).

## Зависимости

- От: T-213; на: T-211 (закрытие connected-гейта).

## Оценка сложности

S

## Затронутые файлы

- `app/src/androidTest/java/com/example/andromacs/feature/search/SearchScreenTest.kt`
- `docs/tasks/T-214-search-input-hoist.md`

## Запреты

- Main-исходники не трогать; полный connected-сьют/Maestro не запускать;
  НЕ коммитить; демоны Gradle не останавливать.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-16 | Создано (primary) по root-cause tester'а |
| 2026-11-16 | Реализовано (subagent, HEAD 7886eca): в `typing_sendsQuery` состояние хойстнуто в `setContent` (`var state by remember { mutableStateOf(SearchUiState()) }`, `onQueryChanged = { query = it; state = state.copy(query = it) }`), `performClick` из T-213 убран как ненужный, ассерт прежний (`query == "door"` через колбэк). Прогон быстрого контура (AGENTS.md п.8): `:app:connectedDebugAndroidTest -P…class=…SearchScreenTest` — **8 тестов, 0 failures, 0 skipped** (BUILD SUCCESSFUL, 14 s); `:app:compileDebugAndroidTestKotlin` — SUCCESSFUL. main-код не менялся; diff — только этот тест + task-файл. Эмулятор погашен (`adb emu kill` + `adb kill-server`), демоны Gradle оставлены для сборки deployer'а (free RAM 68%) |
