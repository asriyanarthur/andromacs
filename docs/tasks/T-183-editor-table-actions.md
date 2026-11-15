# T-183: Редактор — Tab/Alt-стрелки выполняют операции над org-таблицами

- **ID:** T-183
- **Статус:** `ready`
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

- [ ] JVM-тесты (TC-8): (а) не-windowed: Tab в таблице → буфер выровнен,
      `selectionRequest` с новым курсором, undo возвращает прежнее;
      (б) windowed: таблица частично за окном — выравнивается вся, окно не
      сдвинулось (lineCount тот же); (в) moveColumn ±1 и край → false, буфер
      не тронут; (г) вне таблицы → false, `insertTab`-путь не затронут;
      (д) `saveState` → Idle, история: одна запись на операцию.
- [ ] `./gradlew :app:testDebugUnitTest` зелёный (JAVA_HOME=/opt/homebrew/opt/openjdk@17,
      ANDROID_HOME="$HOME/Library/Android/sdk").
- [ ] `.maestro/92_table_edit.yaml` + seed-файл добавлены (синтаксис по образцу
      соседних флоу; НЕ запускать — нет эмулятора у executor).

## Не делать

- Не менять `OrgTable` (баги движка — сообщить в отчёте, не чинить молча).
- Не трогать outline (T-184), подсветку S-030 (debounce-контур), оконную
  механику T-162, KeyBar-вёрстку.
- Не запускать Maestro/эмулятор, не собирать APK, не коммитить.
