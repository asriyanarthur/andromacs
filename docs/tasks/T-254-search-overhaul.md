# T-254: Поиск — M-x-вход, 10% от верха, Back-закрытие, regexp, editor-find (M57)

- **ID:** T-254
- **Статус:** `done`
- **Milestone / связь:** M57 / S-043 FR-5 (пункт 5), OQ-S043-3 закрыт
  дефолтом; amend S-037/S-038
- **Исполнитель:** executor-pro (L: BackRouting + новый editor-find, R-MODEL)
- **Движок:** `Rust/нативно` (поиск по модели/тексту, Java regex — OQ-034).

## Цель

Поиск по строке: вход только M-x; найденное всегда на 10% высоты экрана
сверху; кнопки ✕ нет — закрытие «Назад»; regexp-режим; поиск во всех
буферах (outline/occur — улучшить, editor — новый).

## Файлы

- `app/.../feature/outline/OutlineFindPanel.kt`,
  `app/.../feature/occur/OccurFindPanel.kt` — убрать ✕
  (`outline-find-close`/`occur-find-close`); тумблер подстрока/regex
  (testTag `*-find-mode`); regex — `java.util.regex.Pattern` (образец
  `core/parser/ContentSearch.kt:65-75`), ошибка компиляции — в панель
  (счётчик не падает).
- `app/.../feature/outline/OutlineScreen.kt` (:1387-1390),
  `app/.../feature/occur/OccurScreen.kt` (:198-201) — скролл к матчу с
  отступом 10%: `scrollToItem(rowIndex, scrollOffset =
  -(viewportHeight * 0.1).roundToInt())` (viewport из
  `listState.layoutInfo.viewportSize.height`; после scrollToItem при
  необходимости доводка). Матч всегда в верхней части.
- `app/.../ui/navigation/BackRouting.kt` (:63-71 BackSignals, :94-115) —
  новый сигнал findOpen (outline/occur/editor): «Назад» закрывает панель
  ПЕРВОЙ (приоритет выше навигации/сужения — исполнитель сверяет матрицу
  S-026 и фиксирует порядок в отчёте).
- НОВЫЙ editor-find: панель в `EditorScreen.kt` (образец outline/occur),
  матчи по тексту буфера (включая dirty-правки, окно S-029: матч вне
  окна — сдвинуть окно к строке матча через существующий API VM);
  скролл/позиционирование 10% по строке матча; подсветка матча в тексте
  (OrgHighlightTransformation или VisualTransformation — исполнитель
  выбирает, не ломая faces S-030).
- `app/.../feature/mx/MxCommands.kt` — `isearch-forward` в forEditor
  (+ алиас find); команда `isearch-forward-regexp` (или режим в панели —
  исполнитель фиксирует; дефолт: тумблер в панели, отдельная команда не
  обязательна).
- `core/parser/TextFind.kt` — расширить regex-режимом (или новый
  RegexFind рядом), JVM-тесты: подстрока/regex/ошибка/регистр.
- Тесты: JVM TextFind/RegexFind; instrumented OutlineScreenTest/
  OccurScreenTest/EditorScreenTest (панель, 10%, Back, regex);
  Maestro точечно `--only 00,38,101` (+ editor-флоу если затронут —
  исполнитель определяет по дереву), трассировки R-TRACE обязательны.
- Запрещено: SearchScreen (drawer regex-поиск) не менять; runQuery/
  agenda не трогать; навигацию кроме BackSignals.findOpen не менять.

## AC

- AC-1: матч позиционируется на ~10% от верха во всех трёх панелях
  (instrumented/замер bounds); ✕ нет; Back закрывает панель первой.
- AC-2: regex-режим работает (подстрока/regex переключаются), ошибка
  компиляции показывается, текст не меняется.
- AC-3: editor-find находит матч (в т.ч. вне текущего окна — окно
  сдвигается), dirty-правки учитываются, подсветка не ломает faces.
- AC-4: JVM затронутых модулей + instrumented затронутых классов
  зелёные; Maestro точечно PASS; visual sanity light+dark.

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :core:parser:test :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.outline.OutlineScreenTest,com.example.andromacs.feature.occur.OccurScreenTest,com.example.andromacs.feature.editor.EditorScreenTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,38,101 --keep-emulator
```

Эмулятор тёплый, не гасить. Замедления — фиксировать, не оптимизировать.

## Запреты

- Не коммитить; STATE/BACKLOG/CHANGELOG — primary; демоны не гасить.
- В отчёте: memory_pressure -Q (free %).

## Зависимости

- От: M56 (T-249 в HEAD). На: T-255 (чистка панели outline — после
  переноса входа в поиск).

## Результат круга 1 (executor-pro qwen4-max-preview, 2026-11-24)

**Круги: 1; executor-pro qwen4-max-preview.**

### Что сделано

- `core/parser/RegexFind.kt` (+`FindResult`): regex-режим inplace-поиска
  (Java `Pattern`, OQ-034), ошибка компиляции — значение `InvalidRegex`,
  non-overlapping, zero-width пропускаются; `RegexFindTest` (12 тестов).
  `TextFind` (подстрока) не изменён.
- `OutlineFindPanel.kt`/`OccurFindPanel.kt`: ✕ убран (`outline-find-close`/
  `occur-find-close` удалены); тумблер подстрока/regex `*-find-mode` (текст
  «.*», contentDescription Текст/Регулярное выражение); ошибка компиляции
  `*-find-error` в панель (счётчик 0/0, текст не меняется).
- `OutlineScreen.kt`/`OccurScreen.kt`: открытость панели hoisted в AppRoot
  (`findPanelOpen`, паттерн quickPanelOpen); запрос/режим — `rememberSaveable`
  экрана, закрытие очищает запрос; скролл к матчу
  `scrollToItem(rowIndex, -(viewportHeight*0.1).roundToInt())` (~10% от верха).
- `BackRouting.kt`/`BackDispatcher.kt`: сигнал `findPanelOpen`, исход
  `CloseFindPanel`; `NavigationBackHandler.onCloseFindPanel`. AppRoot скоупит
  сигнал верхним Outline/Occur/Editor и сбрасывает панель при смене top.
- НОВЫЙ editor-find: `EditorFindPanel.kt` (`editor-find-*`) + логика в
  `EditorScreen.kt`: корпус — `buffer.editableText()` (dirty включён), при
  сужении — narrowed-срез; матч вне окна S-029 → `VM.jumpToLine(line)`
  (сдвиг окна); скролл строки матча на ~10% viewport; подсветка
  `FindOverlayTransformation` ПОВЕРХ `OrgHighlightTransformation` (identity
  offsets — faces S-030, курсор, окно не ломаются).
- `MxCommands.kt`: `isearch-forward` в `forEditor` (12→13) + алиас `find`.
- `AppRoot.kt`: hoisted `findPanelOpen`, open/close-колбэки в три роута.

### Порядок Back-приоритетов (зафиксирован)

`CloseFilterPanel → CloseQuickPanel → CloseDrawer → CloseFindPanel →
HandledByScreen → Pop → ExitApp`.

`findPanelOpen` — ПЕРВЫЙ среди контекстных действий экрана (выше сужения/
конфликта/undo и навигации), но НИЖЕ overlay-панелей (filter/quick/drawer):
они рисуются поверх панели поиска и закрываются первыми (золотая матрица
S-026 §8: drawer первый среди overlay; «закрыть невидимую панель под
drawer» — неверный UX). Сигнал скоуплен AppRoot на верхний буферный экран.
JVM-матрица `BackRoutingTest` +9 тестов (приоритеты find vs drawer/quick/
filter/narrowing/conflict, корень, закрыта).

### Проверки (числа)

- JVM: `:core:parser:test` **389/0**, `:app:testDebugUnitTest` **870/0**
  (RegexFindTest 12/0, BackRoutingTest 52/0, MxCommandsTest 29/0).
- Instrumented (emulator-5554, тёплый): `OutlineScreenTest` +
  `OccurScreenTest` + `EditorScreenTest` — **130/130**, 0 skipped, 0 failed
  (новые: regex-тумблер/ошибка, Back-закрытие, 10%, editor-find счётчик/
  regex/Back/dirty/сдвиг окна).
- Maestro `--only 00,38,101,97,102 --keep-emulator`: **5/5 PASS**
  (102 — новый editor-find, одноразовый прогон автором, R-TRACE в комментариях).
- Visual sanity light+dark: editor-find и outline-find, 4 снимка — фон/
  читаемость обеих тем, faces сохранены, подсветка матча различима, панель
  ниже статус-бара, ✕ нет, FAB не перекрыт.
- `memory_pressure -Q`: free **37%** до → **59%** после (демоны/эмулятор не
  гасились).

### Самопроверка по AC

- **AC-1** (10% во всех трёх панелях, ✕ нет, Back первый): instrumented
  `findNext_positionsMatchNearTheTop` (outline), occur/editor скролл
  `-(viewport*0.1)`; ✕ удалён из обеих панелей и editor; Back-закрытие —
  `findClose_*`/`editorFind_backClosesPanelFirst` + `findBack_closesPanelBeforeNarrowing`
  + JVM-матрица. ✔
- **AC-2** (regex переключается, ошибка показывается, текст цел):
  `findRegexMode_*`/`editorFind_regexToggleAndError` + RegexFindTest;
  ошибка `*-find-error`, счётчик 0/0. ✔
- **AC-3** (editor-find находит, вне окна — сдвиг, dirty, faces целы):
  `editorFind_matchOutsideWindow_shiftsWindowToMatch` (лог
  `perf.editor.window shifts=1 start=11601`), `editorFind_dirtyBufferTextIsSearched`,
  FindOverlayTransformation (identity) + visual sanity. ✔
- **AC-4** (JVM/instrumented/Maestro зелёные, visual light+dark): см. числа. ✔

### Решения / отклонения (спорное решено самостоятельно)

1. Back-приоритет find ниже overlay-drawer (см. выше) — буквальное «ПЕРВОЙ»
   прочитано как «первый среди контекстных действий», матрица S-026 сохранена.
2. Regex регистрозависим по умолчанию (Java, `(?i)` — insensitive), подстрока
   регистронезависима — прецедент ContentSearch/OQ-034.
3. Editor-корпус при сужении — narrowed-срез (Emacs isearch уважает narrowing);
   окно S-029 корпус НЕ ограничивает.
4. ⌕ outline и пункт ⋮ «Найти» ОСТАВЛЕНЫ (их удаление — FR-9/FR-10 = T-255);
   вход editor-find — M-x `isearch-forward` (+алиас find). Отклонений от
   контракта нет.
5. Maestro: системный BACK после `inputText` перехватывает IME Maestro
   (особенность инструмента, НЕ продукта — adb BACK панель закрывает;
   instrumented проверяет Back с `closeSoftKeyboard`). Флоу 38/101/102
   проверяют Back-закрытие ДО ввода; drawer-open усилен двойным свайпом +
   ожиданием «Обновить список» (флейк окружения — параллельный T-251,
   testing-flaky п.15). После усиления 5/5 стабильно.

### Замедления

Не оптимизировались (NFR-3). Editor-find считает матчи по всему буферу при
смене запроса/режима (`editableText()` кэширован per-buffer); regex
компилируется на запрос. Заметных регрессий не наблюдалось; перф-долг не добавлен.

### План коммитов (для primary)

1. `feat(parser)`: RegexFind/FindResult + JVM-тесты.
2. `feat(ui)`: BackSignals.findOpen/CloseFindPanel + диспетчер + JVM-матрица.
3. `feat(outline)`: панель regex/✕/10%/hoisted + тесты.
4. `feat(occur)`: панель regex/✕/10%/hoisted + тесты.
5. `feat(editor)`: editor-find (панель/сдвиг окна/подсветка) + M-x isearch + тесты.
6. `test(e2e)`: флоу 38/101 Back-закрытие + 102 editor-find + трассировки.
7. `docs(m57)`: результат T-254 + CHANGELOG.

## История

| Дата | Что |
|---|---|
| 2026-11-23 | Создано (primary): S-043 accepted |
| 2026-11-24 | Круг 1 (executor-pro qwen4-max-preview): реализовано, статус done; JVM 389/0+870/0, instrumented 130/130, Maestro 5/5, visual light+dark |
| 2026-12-01 | M57 закрыт: «принимаю» владельца — архив [M57](../history/milestones/M57.md) |
