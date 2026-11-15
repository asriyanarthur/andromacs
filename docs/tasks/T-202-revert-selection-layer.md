# T-202: Откат слоя выделения M43 (подсветка, панель, аппаратные Tab/↑/↓)

- **ID:** T-202
- **Статус:** `done`
- **Milestone:** M44
- **Связь со спецификацией:** S-037 (FR-R1…FR-R6)

## Контекст

M43 (S-036) добавил в outline выделение строки + панель ↑/↓/Tab + аппаратные
клавиши. Владелец на устройстве: не нравится — убрать весь слой (решение
1 в шапке S-037). Строки без шеврона (FR-A) и «…» у свёрнутых (FR-D) —
СОХРАНИТЬ; `rows: StateFlow` в VM — СОХРАНИТЬ (UI рисует из него, метрики
perf в VM).

## Описание работы

1. **Удалить файлы:** `app/src/main/java/com/example/andromacs/feature/outline/OutlineKeyBar.kt`,
   `core/parser/src/main/java/com/example/andromacs/core/parser/OutlineSelection.kt`,
   `core/parser/src/test/java/com/example/andromacs/core/parser/OutlineSelectionTest.kt`,
   `.maestro/38_outline_tab_fold.yaml`.
2. **`OutlineViewModel.kt`:** удалить `_selection`/`selection`, коллектор
   выделения в `init`, сброс/инициализацию выделения в `load()`,
   `moveSelection`, `cycleFoldingSelected`, `cycleGlobalFolding`, логи
   `ui.outline.key`. `rows`/`visibleRows` и метрики — оставить.
3. **`FoldingState.kt`:** удалить `allParentsCollapsed` + его 2 теста в
   `FoldingStateTest.kt`.
4. **`OutlineScreen.kt`:** удалить параметры `selection`, `onMoveSelection`,
   `onCycleSelected`, `onCycleGlobal`, `onKeybarMove`, `onKeybarCycle` и их
   прокидку в `OutlineRoute`; `focusRequester`/`dialogOpen`-LaunchedEffect/
   `onPreviewKeyEvent`/`focusable` на контейнере; вызов `OutlineKeyBar`;
   `isSelected`/`selectionBackground` в `OutlineRow`; `LaunchedEffect(selection, rows)`;
   константы `SOURCE_HARDWARE`/`SOURCE_KEYBAR`; лишние импорты
   (Key/FocusRequester/background — если больше не используются). Preview
   поправить (убрать selection). `rows` — оставить.
5. **`strings.xml`:** удалить `outline_key_up/_down/_tab`.
6. **Тесты:** в `OutlineViewModelTest.kt` удалить selection/cycle-кейсы
   (rows-кейсы сохранить); в `OutlineScreenTest.kt` удалить keybar/selection
   тесты (`keybarTab_*`, `keybarDown_*`) и параметры `selection`/колбэки из
   helper-ов; `rowHasNoChevron`, `foldMenu_*`, `longTappingRow_*`, TC по «…»
   — сохранить.
7. **Maestro `35_outline_narrow_tap.yaml`:** шаг свёртки через панель
   (`.*Свернуть/развернуть поддерево.*` — contentDescription удалённой кнопки)
   заменить на меню строки: тап по строке «Задача два» (открывает меню) →
   тап «Свернуть поддерево» (пункт меню `outline_collapse_subtree`);
   assert-ы («…» виден, «Подзаголовок» скрыт, баннера «Фокус:» нет) сохранить.
8. **CHANGELOG** (Unreleased): запись об откате (S-037 FR-R).

## Acceptance criteria

- AC-1: `grep -rn "OutlineSelection\|outline-keybar\|allParentsCollapsed\|ui.outline.key" app core .maestro --include="*.kt" --include="*.yaml"` — пусто (кроме docs).
- AC-2: строки без шеврона и «…» у свёрнутых работают; `rows` из VM; меню-toggle свёртки работает (instrumented `foldMenu_*` зелёные).
- AC-3: `./gradlew :core:parser:test :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin` зелёные (JAVA_HOME=openjdk@17, ANDROID_HOME=$HOME/Library/Android/sdk).

## Definition of done

- AC выполнены; обновлены этот файл, CHANGELOG; коммит делает primary:
  `revert(outline): убран слой выделения/панель Tab (S-037 FR-R, T-202)`.

## Необходимые тесты

- Существующие JVM/instrumented после чистки; новых тестов нет (откат).

## Риски

- Задеть «…»/rows при чистке OutlineScreen — AC-2/AC-3 + instrumented-кейсы «…».
- Флоу 35: тап по строке открывает меню — шаг тапа должен попасть в строку
  «Задача два» (текст-матч как в существующих шагах).

## Зависимости

- От: —; на: T-204/T-205 (общий OutlineScreen.kt — строго после T-202).
- Параллельно с T-203 (файлы не пересекаются).

## Оценка сложности

M

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/outline/{OutlineScreen.kt, OutlineViewModel.kt, OutlineKeyBar.kt(удалить)}`
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/com/example/andromacs/feature/outline/OutlineViewModelTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/outline/OutlineScreenTest.kt`
- `core/parser/.../{OutlineSelection.kt(удалить), FoldingState.kt}` + тесты
- `.maestro/{38_outline_tab_fold.yaml(удалить), 35_outline_narrow_tap.yaml}`
- `CHANGELOG.md`

## Запреты

- НЕ трогать: шеврон-удаление/«…» (FR-A/FR-D S-036), `rows` в VM,
  `TodoKeywords.kt`/`core:editor` (T-203); не добавлять новые фичи.
- Не запускать эмулятор/instrumented/Maestro; НЕ коммитить; демоны Gradle остановить после проверок.

## Результат (executor)

- [x] AC-1: grep по `OutlineSelection|outline-keybar|allParentsCollapsed|ui.outline.key`
      в `app core .maestro` (`*.kt`/`*.yaml`) — пусто.
- [x] AC-2: строки без шеврона и «…» у свёрнутых сохранены (`OutlineFaceText.rawRow`,
      `OutlineRow`); `rows: StateFlow` в VM с метриками `perf.outline.narrow/flatten`;
      toggle-пункт меню строки не тронут. Instrumented-кейсы не запускались
      (запрет задачи, эмулятор не поднимался) — только компиляция androidTest.
- [x] AC-3: `:core:parser:test` (299, 0 fail), `:app:testDebugUnitTest`
      (486, 0 fail), `:app:compileDebugAndroidTestKotlin` — зелёные.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-15 | Создано (primary) |
| 2026-11-15 | Реализовано (executor). Удалены `OutlineKeyBar.kt`, `OutlineSelection.kt` (+`OutlineSelectionTest.kt`), `.maestro/38_outline_tab_fold.yaml`, `FoldingState.allParentsCollapsed` (+2 теста). `OutlineViewModel`: убраны `selection`, коллектор выделения, сброс выделения в `load()`, `moveSelection`/`cycleFoldingSelected`/`cycleGlobalFolding`, логи `ui.outline.key`; `rows`+`perf.outline.narrow/flatten` сохранены. `OutlineScreen`: убраны параметры `selection`/`onMoveSelection`/`onCycleSelected`/`onCycleGlobal`/`onKeybarMove`/`onKeybarCycle`, `FocusRequester`/`focusable`/`onPreviewKeyEvent`/`LaunchedEffect(state, dialogOpen)`, `LaunchedEffect(selection, rows)`, `isSelected`/фон строки, вызов `OutlineKeyBar`, константы `SOURCE_*`, лишние импорты, `selection` в Preview. `strings.xml`: `outline_key_up/_down/_tab` удалены. Тесты: в `OutlineViewModelTest` удалены selection/cycle-кейсы (rows-кейсы оставлены), в `OutlineScreenTest` — keybar-кейсы (`tappingParent_*`, `keybarTab_*`, `keybarDown_*`) и параметры `selection`/`onKeybar*` хелпера; `keybarTab_*` заменён меню-кейсом `foldMenu_togglesTheEllipsisOfACollapsedSubtree` (проверка «…» по FR-R6), `rowHasNoChevron`/`foldMenu_*`/`longTappingRow_*` сохранены (из них убраны selection/keybar-ассерты). Флоу 35: шаг свёртки через панель заменён на «тап по «Задача два» → «Свернуть поддерево»», assert-ы сохранены. Проверки: `:core:parser:test` (299, 0 failures), `:app:testDebugUnitTest` (486, 0 failures), `:app:compileDebugAndroidTestKotlin` — зелёные; grep AC-1 пуст. Instrumented/Maestro не запускались (запрет задачи). |
