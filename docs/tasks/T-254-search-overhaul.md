# T-254: Поиск — M-x-вход, 10% от верха, Back-закрытие, regexp, editor-find (M57)

- **ID:** T-254
- **Статус:** `todo`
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

## История

| Дата | Что |
|---|---|
| 2026-11-23 | Создано (primary): S-043 accepted |
