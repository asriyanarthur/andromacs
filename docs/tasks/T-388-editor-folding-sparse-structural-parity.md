# T-388: Folding, sparse и structural parity в editor-only

- **ID:** T-388
- **Статус:** `in-progress` (круг 1 — ядро folding; sparse/структурные
  команды/decoration/instrumented — следующие круги)
- **Milestone:** M87 (S-066, этап 4b)
- **Спека/ADR:** [S-066](../specs/S-066-editor-only-org-buffer.md) §3/§5/§6,
  [ADR-0027](../adr/0027-editor-only-visible-projection.md)
- **Движок (R-ENGINE):** `нативно/Kotlin + существующий Rust parser`;
  Emacs-sidecar сохраняет текущую org-query/capture/refile/export роль.
- **Зависимости:** от T-387; на T-389.

## Цель и текущая база

Закрыть временные пробелы T-384: folding/sparse/reveal, STARTUP/persistence, ссылки и
структурные команды работают прямо в Editor, без отдельного Outline.

Текущие примитивы:

- `core/parser/.../FoldingState.kt`: `FoldingKey(startLine,level)`, collapsed/toggle/
  collapseAll/expandAll/visible.
- `OutlinePresentation.kt`: `OutlineTree.flatten`; `StartupFolding.kt`;
  `FoldingStatePersistence.kt` (`andromacs-folding.el`); `OrgDocument.kt`.
- `app/.../feature/mx/MxCommands.kt`: ORG_CYCLE/ORG_MATCH_SPARSE_TREE/ORG_QUERY/
  ORG_SHOW_SUBALL/OUTLINE_HIDE_SUBALL зарегистрированы, но `EditorScreen.kt:2151–2156`
  сейчас даёт `editor_mx_not_ready`.
- `core/keys/.../Keymap.kt` + `Keymaps`; parity guard `EditorKeymapParityTest`.

## Файлы

- `core/parser/.../FoldingState.kt`, `StartupFolding.kt`, `FoldingStatePersistence.kt`
  только при необходимости расширения anchors/persistence; semantics сохранить.
- `app/src/main/.../feature/editor/EditorScreen.kt`, `EditorViewModel.kt`, новый узкий
  `EditorFoldingController.kt`; `feature/mx/MxCommands.kt`, `core/keys/.../Keymap.kt`.
- Тесты `core/parser/.../FoldingStateTest.kt`, `FoldingStatePersistenceTest.kt`,
  `StartupFoldingTest.kt`, `OutlineTreeTest.kt`; app `MxCommandsTest`,
  `EditorKeymapParityTest`, новые instrumented `EditorFoldingProjectionTest`,
  `EditorSparseProjectionTest`, `EditorStructuralEditTest` и
  `EditorOccurNavigationProjectionTest`.
- Изменённые/новые Maestro flows с обязательной R-TRACE.

## Acceptance criteria

- **AC-1.** Tab/Shift+Tab и M-x org-cycle/global cycle на заголовке/в разрешённом Org
  контексте; table и ordinary-editor bindings сохраняются. Decoration вне field, point
  на видимом заголовке, folding не меняет source/dirty/undo. Перед fold обязателен
  `finish composing → exit MC → apply visibility`; следующий live key даёт один видимый
  edit, скрытых активных MC-целей нет.
- **AC-2.** Sparse tree — visibility той же projection; навигация/occur/find к hidden
  match делает targeted reveal и не раскрывает второй диапазон. Перед sparse действует
  тот же composing→MC-exit→visibility порядок; late/hidden MC edit отклоняется до mutation.
- **AC-3.** STARTUP и `.el` folding применяются при open/clean reload; ручные toggles не
  перезаписываются dirty-parse; ambiguous anchors раскрываются; narrowing не сохраняется
  между процессами.
- **AC-4.** Folding anchors пересчитываются по edit deltas + title/level. Parse вне main,
  latest-wins по editCount; обычный ввод не ждёт parser, folding-only не запускает parse.
- **AC-5.** narrow/widen, org-open-at-point, TODO/planning/properties/ID/clocking работают
  от point на текущем EditorBuffer: одна команда = dirty + один undo; диск меняется только
  explicit save. Refile сохраняет существующую семантику. Copy через fold joint копирует
  exact canonical source range включая hidden bytes без «…»; ordinary kill/cut сначала
  reveal+reject. Explicit Org delete/move hidden subtree по свежему parse даёт один batch/
  undo, stale parse отклоняется, point/reveal соответствуют ADR-0027 §5.
- **AC-6.** Keymap↔M-x registry parity; временный `editor_mx_not_ready` для перечисленных
  команд удалён. MC/search/occur/narrowing и composition guards T-387 зелёные; fan-out
  только через общий batch+hidden/stale guard, скрытых активных целей после visibility нет.
- **AC-7.** Unit, все именованные ниже instrumented классы, точечные Maestro + check.sh +
  visual light/dark + R-REVIEW-IND + debug deploy зелёные без обязательных SKIP/NOT-RUN.
  Новые flows прогнаны автором до гейта; каждый AC имеет XML/log `build/T-388-*`.

## Проверки

```bash
. scripts/env.sh
./gradlew :core:parser:test :core:keys:test :app:testDebugUnitTest
T388_ORG_GUARDS='com.example.andromacs.feature.editor.EditorFoldingProjectionTest,com.example.andromacs.feature.editor.EditorSparseProjectionTest,com.example.andromacs.feature.editor.EditorStructuralEditTest,com.example.andromacs.feature.editor.EditorOccurNavigationProjectionTest,com.example.andromacs.feature.editor.EditorFindReplaceTest,com.example.andromacs.feature.editor.EditorNarrowedYankTest,com.example.andromacs.feature.editor.EditorMxCommandsTest,com.example.andromacs.feature.editor.EditorMultiCursorTest'
ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class="$T388_ORG_GUARDS"
./scripts/check.sh
.maestro/run.sh --device emulator-5554 --only 00,<новые-и-затронутые>
```

Новые instrumented классы обязаны включать headline/table/plain Tab contexts, fold/sparse
при composing+MC (observer in composition и same-frame), canonical copy/kill и hidden
subtree delete/move со stale-parse/point/reveal oracles. Mutation каждого guard делает
опубликованную команду красной.

Для новых flows в task добавить письменную трассировку fixture/screen после каждого
состояния; fixture-правки требуют Fixture-Check.

## Запреты

Нет Outline route/read-only UI, second write-path, file-backed structural fallback поверх
dirty EditorBuffer, god-ViewModel, parser-per-point/keystroke и скрытого widen.

## Dogfood-чек-лист

1. Tab/Shift+Tab на `home.org` → folding без изменения dirty/undo.
2. Sparse/search → targeted reveal, ordinary typing после него безопасен.
3. Переоткрыть файл → STARTUP/ручные folds восстановлены по правилам.
4. TODO/planning/property под point → dirty + один undo, до save диск неизменен.
5. Ссылка/narrow/widen/M-x → единый point и отсутствие отдельного Outline.
6. При MC и активном composing запросить fold/narrow/sparse → после terminal MC выходит,
   скрытых целей нет, следующий ввод меняет только один видимый source range.

## Точка возобновления

Старт после T-387 done. Полный гейт и владельческий AC-7 — только T-389.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-12 | Создан контракт после GO T-385; primary Kimi K3.1 Pro |
| 2026-12-15 | **Круг 1 — ядро folding (ветка `task/T-388`):** чистая модель `EditorFolding`/`EditorFoldingController` (anchors из парса, edit-delta сдвиг ключей, reconcile по title/level — FR-15); парс вне main с identity-кешом и дебаунсом 300 мс (`perf.editor.org_parse`), typing не ждёт парсер; `projectionVisibleRanges` вычитает скрытые поддеревья — runs поверх T-387 без rebase; `org-cycle` (Tab/M-x) с порядком composing→MC→visibility и point на видимом заголовке; Tab сохраняет таблицу/обычный ввод, в mc — обычный ввод; глобальный цикл (Shift+Tab/M-x `org-global-cycle`), `org-show-suball`/`outline-hide-suball` — заглушки сняты; STARTUP + `.el`-персистентность (`FileEditorFoldingStore`, пустая запись бьёт STARTUP — S-046 FR-4); undo/redo — дебаунс-reconcile. Тесты: `EditorFoldingTest` (anchors/reconcile/lineEdit/runs/cycle/persist, 13), `EditorKeymapParityTest` с TAB/S-TAB — зелёные (20/20); `:app:compileDebugKotlin` зелёный. **Осталось на следующие круги:** decoration «…» (FR-3), sparse tree + targeted reveal (AC-2), структурные команды/canonical copy/hidden delete (AC-5), STARTUP-dirty-parse тесты, instrumented 4 класса + Maestro + visual; ORG_MATCH_SPARSE_TREE/ORG_QUERY ещё `not_ready` |
| 2026-12-15 | **Круг 2 — decoration «…» (FR-3):** VM `foldedHeadlineLineEnds()` — концы строк свёрнутых заголовков (абсолютные LF-offset'ы); `EditorFolding.fieldLocalOffset` маппит абсолютный offset в локальный через runs проекции (заголовок, скрытый свёрнутым родителем, → null — декорируется только внешняя свёртка); экран рисует три точки-«…» в существующем слое `decorator.drawWithContent` (block-cursor/MC-регионы) — **вне буфера поля**, ни одного символа в тексте, cursor/tap/окно не сдвигаются; цвет — `onSurfaceVariant` темы. Тест `fieldLocalOffsetMapsThroughVisibleRuns`. **Visual light/dark** (Maestro 00+30a PASS → Shift+Tab → скриншоты; распознано субагентом deepseek-v4.1-flash): редактор demo.org, `* TODO Задача два` свёрнут (тело и `** Подзаголовок` скрыты), три серые точки в конце строки, наложений нет; вертикальный блок слева от «Готово.» — штатный block-cursor S-047 FR-5. Артефакты: `build/t388-c2/fold-light.png`, `fold-dark2.png`. Побочно: на «Диагностике» виден `perf.editor.org_parse — вызовов: 1`. **Осталось:** sparse + targeted reveal (AC-2), структурные команды (AC-5), instrumented 4 класса + финальный гейт; ORG_MATCH_SPARSE_TREE/ORG_QUERY ещё `not_ready` |
| 2026-12-15 | **Круг 3 — sparse + targeted reveal (AC-2, JVM-часть):** `EditorSparseController` — visibility-проекция того же EditorBuffer, не второй outline: query (подстрока заголовка, бывшая семантика OutlineFilter) оставляет совпадения + цепочку предков, всё остальное вычитается из `projectionVisibleRanges` через `SourceRange`; пустой результат даёт один caret-position (`VisibleProjection` принимает пустой run), blank query снимает sparse. `jumpToLine` при активном sparse делает targeted reveal — добавляет целевую строку и её ancestors, не раскрывает второй диапазон; dirty-parse сохраняет валидные reveal-строки. M-x `org-match-sparse-tree`: диалог запроса (`sparse-input/run/cancel`), перед применением — `finishComposition` → выход MC, временный `not_ready` снят (ORG_QUERY остаётся), dirty/undo/source не меняются. One-shot notice «нет совпадений» из VM (`sparseNotice`, token). Тесты: `EditorFoldingTest` (+5: sparse/reveal/reparse), `EditorViewModelSparseTest` (4: runs/hidden, dirty/undo, no-match notice). `:app:testDebugUnitTest` — зелёный. **Осталось:** instrumented sparse/MC/composition guards, Maestro + visual sparse, структурные команды AC-5, финальный гейт; ORG_QUERY ещё `not_ready` |
