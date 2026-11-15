# T-183: Редактор — Tab/Alt-стрелки выполняют операции над org-таблицами

- **ID:** T-183
- **Статус:** `done` (2026-11-15; JVM-тесты `:app` — 447/447, Maestro 92 добавлен, не запускался)
- **Milestone:** M40
- **Связь со спецификацией:** [S-033](../specs/S-033-outline-raw-view-and-org-tables.md)
  FR-B1…FR-B4, TC-8, TC-10, edge cases 1, 4–7
- **Зависимости:** T-181 (`OrgTable` в `:core:editor` должен быть готов —
  использовать его API как есть; если T-181 ещё не слит — дождаться).

## Цель

`Tab` в KeyBar при курсоре внутри org-таблицы выравнивает таблицу во ВСЁМ
буфере и переводит курсор в следующую ячейку; `Alt`+`←`/`→` перемещают
столбец. Вне таблиц — прежнее поведение. Операция undo-able, работает в
windowed-режиме (S-029) и в narrowing (S-017).

## Файлы

1. `app/src/main/java/com/example/andromacs/feature/editor/EditorViewModel.kt`
2. `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`
3. тесты: `app/src/test/java/com/example/andromacs/feature/editor/EditorViewModelTest.kt`
   (дополнить) — стиль/фейки брать из существующих тестов файла и
   `WindowedEditorSyncTest.kt`.
4. новый Maestro-флоу: `.maestro/92_table_edit.yaml` (номер 92 — флоу 90/91
   заняты large-typing и check-90.sh!) + seed-файл с неровной таблицей
   (механизм сида: `.maestro/fixtures/` + `run.sh` — grep `demo.org`;
   добавить ОТДЕЛЬНЫЙ файл, например `tables.org`, НЕ менять `demo.org` и
   `large-edit.org`). Флоу по образцу `.maestro/50_narrow_edit.yaml`: открыть
   файл → редактор → тап в таблицу → `keybar-tab` → assertVisible
   выровненного текста → `keybar-alt` + `keybar-right` → assertVisible
   переставленных колонок. (Запускает гейт T-185, не эта задача.)

## VM-контракт

Новые публичные методы `EditorViewModel` (синхронные, main thread):

```kotlin
/** Tab в KeyBar: true — таблица выровнена (курсор в selectionRequest), false — не в таблице. */
fun onTableTab(absoluteOffset: Int): Boolean

/** Alt+←/→: true — столбец перемещён, false — не в таблице/край. */
fun onTableMoveColumn(absoluteOffset: Int, delta: Int): Boolean
```

Реализация (общая приватная функция):
- `loaded = _state.value as? EditorState.Loaded ?: return false`;
- `lines = List(buffer.lineCount) { buffer[it] }`;
- `result = OrgTable.alignAt(lines, absoluteOffset)` / `moveColumnAt(...)`;
- `if (!result.changed)` → журнал `ui.editor.table.align|move_column`
  с `result=noop` → `return false`;
- новый буфер через существующий API `EditorBuffer.replaceRange(...)`
  (прочитать сигнатуру; число строк не меняется — разделители строк и BOM
  сохраняет буфер);
- история — ТОТ ЖЕ паттерн, что в `onTextChanged`:
  `undoWindows.addLast(previousSnapshot)`, `redoWindows.clear()`,
  `history.record(next)`, `trimWindowHistory()`, `_state.value =
  EditorState.Loaded(updated)`, `revalidateWindow(updated)`, `publishHistory()`,
  `_saveState.value = Idle` (если не Saving);
- курсор: `_selectionRequest.value = EditorSelectionRequest(result.cursor,
  result.cursor, <следующий token>)` — механизм token взять из
  `restoreHistory`/строки 782;
- журнал при успехе: `result=ok`, `columns`, `lines` (=`result.tableLines`),
  для move — `delta=left|right`.

## Screen-контракт (EditorScreen.kt)

- В `EditorContent` добавить параметры-lambdas `onTableTab: (Int) -> Boolean = { false }`
  и `onTableMoveColumn: (Int, Int) -> Boolean = { _, _ -> false }` (дефолты —
  чтобы превью/тесты не сломались); пробросить из вызывающего composable
  (`viewModel::onTableTab`, `viewModel::onTableMoveColumn`).
- Абсолютный оффсет курсора считать КАК в `reportSelection`:
  `fieldValueStartOffset + fieldValue.selection.start` (в windowed-режиме
  `fieldValueStartOffset` = `windowStartOffset`).
- `ModKey.TAB ->`: `if (!onTableTab(abs)) insertTab()`.
- `onArrow`: для `LEFT`/`RIGHT` при `ModKey.ALT in activeModifiers`:
  `if (onTableMoveColumn(abs, -1|+1)) { /* журнал уже в VM */ } else
  moveCursorHorizontal(...)`; `UP`/`DOWN` и остальные случаи — без изменений.
  Alt остаётся залипшим.
- Синхронизация поля после операции — существующий `LaunchedEffect(text, …,
  selectionRequest, …)`: НИЧЕГО не переделывать; после `return true` экран
  не трогает `fieldValue` сам.

## Acceptance criteria

- [x] JVM-тесты (TC-8): (а) не-windowed: Tab в таблице → буфер выровнен,
      `selectionRequest` с новым курсором, undo возвращает прежнее;
      (б) windowed: таблица частично за окном — выравнивается вся, окно не
      сдвинулось (lineCount тот же); (в) moveColumn ±1 и край → true без
      правки буфера; (г) вне таблицы → false, `insertTab`-путь не затронут;
      (д) повторный Tab в выровненной таблице → true, курсор в следующей
      ячейке, буфер без изменений; `saveState` → Idle, история: одна запись на
      операцию.
- [x] `./gradlew :app:testDebugUnitTest` зелёный (JAVA_HOME=/opt/homebrew/opt/openjdk@17,
      ANDROID_HOME="$HOME/Library/Android/sdk") — 447 тестов, 0 падений.
- [x] `.maestro/92_table_edit.yaml` + seed-файл `.maestro/fixtures/tables.org`
      добавлены (синтаксис по образцу соседних флоу; НЕ запускались — нет
      эмулятора у executor).

## Не делать

- Не менять `OrgTable` (баги движка — сообщить в отчёте, не чинить молча).
- Не трогать outline (T-184), подсветку S-030 (debounce-контур), оконную
  механику T-162, KeyBar-вёрстку.
- Не запускать Maestro/эмулятор, не собирать APK, не коммитить.

## История изменений

- 2026-11-15: реализовано. `EditorViewModel`: `onTableTab(absoluteOffset)` /
  `onTableMoveColumn(absoluteOffset, delta)` + общая приватная
  `applyTableAction` (движок `OrgTable` как есть, буфер — дифф-полоса через
  `EditorBuffer.replaceRange`, поэтому разделители строк вне таблицы
  сохраняются), журнал `ui.editor.table.align` / `…move_column`
  (`result=ok|noop`, `columns`, `lines`, `delta=left|right`).
  `EditorScreen`: параметры-lambdas `onTableTab`/`onTableMoveColumn` с
  дефолтами `{ false }`, проброс `viewModel::…`, `ModKey.TAB` и `LEFT/RIGHT`
  при `ModKey.ALT in activeModifiers`; абсолютный оффсет =
  `fieldOrigin() + selection.start`.
- 2026-11-15: уточнения семантики, принятые на ревью (и реализованные):
  - `TableResult.columns > 0` = «курсор в таблице, операция применима» →
    VM возвращает `true` и публикует `selectionRequest` даже при
    `changed = false` (иначе `Tab` в уже выровненной таблице вставил бы
    табуляцию в текст, а не перевёл курсор);
  - `changed = true` = «строки изменились» → только тогда трогаются буфер,
    история (`undoWindows.addLast(previousSnapshot)`, `redoWindows.clear()`,
    `history.record`, `trimWindowHistory`), `saveState = Idle` и
    `windowDocument.update` (число строк не меняется — окно не двигается);
  - край колонки: `columns > 0`, `changed = false`, курсор не меняется →
    `true`, журнал `result=noop`, буфер не трогается.
- 2026-11-15: одно отклонение/расширение по ходу — `selectionRequest` теперь
  применяется и в **не-windowed** ветке `LaunchedEffect` в `EditorContent`
  (раньше `publishSelection` публиковал запрос только при наличии окна, и
  `Tab` в файле < 150 КиБ выровнял бы таблицу, но не сдвинул курсор).
  Запрос применяется только при новом `token`, поэтому поведение загрузки,
  undo/redo и набора не меняется; для сужённого (не-windowed) документа
  оффсеты пересчитываются через `fieldOrigin()` (начало фокуса), что
  выполняет FR-B3 «работает в narrowing».
- 2026-11-15: журнал пишется только когда курсор в таблице (`columns > 0`);
  вне таблицы событий нет (иначе каждое нажатие `Tab`/стрелки засоряло бы
  журнал). Ошибка движка (число строк изменилось при `changed = true`) —
  событие `result=error` с `EventKind.ERROR`, буфер не меняется.
- 2026-11-15: Maestro 92 — тапы по KeyBar сделаны по подписи
  (`contentDescription`: `Tab`, `Alt`, `←`): привязки `testTag` →
  resource-id (`testTagsAsResourceId`) в приложении нет, `id:` в Maestro для
  Compose-элементов не работает. Флоу не запускался (нет эмулятора).
