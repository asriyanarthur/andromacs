# T-198: `OutlineViewModel` — rows, выделение, Tab/Shift+Tab-циклы

- **ID:** T-198
- **Статус:** `done` (2026-11-15)
- **Milestone:** M43
- **Связь со спецификацией:** S-036 (FR-B1/B2/B5/B7, FR-C1…C3, FR-F, TC-5/TC-6)

## Контекст

T-197 добавил в `:core:parser` чистые `OutlineSelection` (move/resolveVisible/
initial) и `FoldingState.allParentsCollapsed(document)`. Outline сейчас
flatten-ит дерево в UI (`OutlineScreen.kt`, `OutlineContent`, remember-блоки
`narrowedRoots`/`entries` с `AppLog.measure(PERF_OUTLINE_NARROW/PERF_OUTLINE_FLATTEN)`).
По S-036 VM владеет строками и выделением, UI становится тоньше.

Файл: `app/src/main/java/com/example/andromacs/feature/outline/OutlineViewModel.kt`.
Есть: `_state` (OutlineState.Loading/Loaded(document, rawText)/Error),
`_folding`, `_narrowing`, `toggleFolding(headline)` (логирует `ui.outline.fold`),
`collapseAll()`/`expandAll()`, `initialStartLine`, `initialFocus`.

## Описание работы

1. `rows: StateFlow<List<OutlineEntry>>` — `combine(_state, _narrowing, _folding)`:
   для `Loaded` — `OutlineTree.flatten(narrowing.narrow(document.roots), folding.collapsed)`
   с сохранением `AppLog.measure(PERF_OUTLINE_NARROW)` и `PERF_OUTLINE_FLATTEN`
   (константы переезжают/копируются из OutlineScreen — не потерять метрики,
   NFR-1); для Loading/Error — `emptyList()`.
2. `selection: StateFlow<Int?>` + приватный `_selection: MutableStateFlow<Int?>`:
   - подписка в `viewModelScope`: при каждом новом непустом `rows` —
     если `_selection.value == null` → `OutlineSelection.initial(rows, initialStartLine)`
     (FR-B2), иначе → `OutlineSelection.resolveVisible(document.roots, rows, current)`
     (FR-B5); при пустом `rows` → null (FR-B7).
3. `moveSelection(delta: Int, source: String)`:
   `OutlineSelection.move(rows.value, selection.value, delta)` → `_selection`;
   лог `ui.outline.key` (`key=up|down` по знаку delta, `source`, `line`).
4. `cycleFoldingSelected(source: String)` (FR-C1/C2):
   найти entry выбранной строки в `rows.value`; `hasChildren` →
   `toggleFolding(entry.headline)` + лог `ui.outline.key` (`key=tab`, `source`,
   `line`); без детей → только лог с `outcome=no_children`.
5. `cycleGlobalFolding(source: String)` (FR-C3):
   `folding.allParentsCollapsed(document)` → `expandAll()`, иначе `collapseAll()`;
   лог `ui.outline.key` (`key=shift_tab`, `source`) — существующие события
   меню (`ui.outline.collapse_all`/`expand_all`) не дублировать, они логируются
   в UI-меню (FR-F2).
6. Тесты в `app/src/test/java/com/example/andromacs/feature/outline/OutlineViewModelTest.kt`
   (существующий; паттерн фейков repository/NarrowingSession — как в текущих тестах).

## Acceptance criteria

- AC-1: `rows` = flatten(narrow(roots)) для Loaded, пусто для Loading/Error;
  пересчитывается только при изменении state/narrowing/folding (TC-5 частично).
- AC-2: начальное выделение — FR-B2 (initialStartLine / первая); после reload —
  сбрасывается и инициализируется заново.
- AC-3: `moveSelection` двигает по видимым строкам, границы не циклятся (TC-5).
- AC-4: `cycleFoldingSelected` переключает свёртку только выбранного заголовка;
  на строке без детей — no-op + `outcome=no_children`; `cycleGlobalFolding` —
  двухстадийный цикл collapseAll↔expandAll (TC-5).
- AC-5: свёртка предка, скрывшая выбранную строку, переразрешает выделение на
  ближайшего видимого предка (TC-6).
- AC-6: `:app:testDebugUnitTest` зелёный (все существующие тесты VM тоже).

## Definition of done

- AC выполнены; `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :app:testDebugUnitTest` зелёный.
- Обновлены: этот файл, CHANGELOG.md (Unreleased).
- Коммит: `feat(outline): VM — строки, выделение и Tab-циклы свёртки (S-036, T-198)`.

## Необходимые тесты

- JVM unit: ≥6 новых кейсов в OutlineViewModelTest (rows, initial, move,
  cycleFoldingSelected ±дети, cycleGlobalFolding, resolve после свёртки предка).

## Риски

- Двойной flatten (VM для selection + UI для рендера) — с T-199 UI переходит
  на `vm.rows`, дублирование устраняется; в рамках T-198 UI не трогать.
- `combine` + подписка на selection — гонка при быстром toggle: все мутации
  через `_selection` в одном коллекторе, move/cycle — синхронные read-modify-write.

## Зависимости

- От: T-197; на: T-199.

## Оценка сложности

M

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/outline/OutlineViewModel.kt`
- `app/src/test/java/com/example/andromacs/feature/outline/OutlineViewModelTest.kt`

## Запреты

- Не трогать `OutlineScreen.kt`/`OutlineFaceText.kt` (T-199) и `:core:parser` (T-197).
- Не запускать instrumented-тесты/эмулятор/Maestro; JVM-тесты — можно.
- Демоны Gradle после прогона остановить.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-15 | Создано (primary) |
| 2026-11-15 | Реализовано (executor): `rows` (combine state/narrowing/folding → narrow+flatten с `perf.outline.narrow`/`perf.outline.flatten`), `selection` (initial по `initialStartLine`, `resolveVisible` при изменении folding/narrowing, переинициализация при reload), `moveSelection`/`cycleFoldingSelected`/`cycleGlobalFolding` + журнал `ui.outline.key`; 11 новых кейсов в `OutlineViewModelTest`; `:app:testDebugUnitTest` — 489 тестов, 0 падений. Статус → `done`. |
