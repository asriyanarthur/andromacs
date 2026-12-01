# T-267: EditorViewModel.movePoint — document-координаты + окно (S-047 FR-4)

- **ID:** T-267
- **Статус:** `done` (2026-12-01)
- **Milestone / связь:** M62 / [S-047](../specs/S-047-emacs-cursor-keys.md) FR-4/FR-4a/FR-4b/FR-4c/FR-6
- **Движок:** нативно

## Цель

Исполнение команд `EmacsMotion` (T-266) в VM: point в абсолютных
LF-координатах, окно следует через существующий `ensureVisible`, публикация
курсора существующим `selectionRequest`-механизмом; текст/undo/dirty не
трогаются.

## Файлы

- `app/src/main/java/com/example/andromacs/feature/editor/EditorViewModel.kt`
- unit-тесты: существующий тест-класс VM в `app/src/test/.../editor/` (найти
  `EditorViewModelTest*`; если нет — новый `EditorViewModelMovePointTest.kt`)
- запрещены: `EditorScreen.kt` (T-268), `EmacsMotion.kt` (контракт T-266),
  `EditWindowController.kt`, `BufferWindowDocument.kt`.

## Контракт

```kotlin
/** S-047 FR-4. [absoluteOffset] — point экрана (absoluteCursorOffset()).
 *  [viewportLines] — реальный viewport экрана; page = max(1, viewportLines-2).
 *  [source] — "keybar"|"hardware" (журнал). true = команда исполнена. */
fun movePoint(
    command: EmacsMotion.Command,
    absoluteOffset: Int,
    viewportLines: Int,
    source: String,
): Boolean
```

- Документ для motion: кэш `Pair<EditorBuffer, BufferWindowDocument>` по
  идентичности буфера; переиспользовать живой `windowDocument`, если его
  буфер совпадает (оконный режим), иначе новый `BufferWindowDocument(buffer)`
  (whole-file). Буфер иммутабельный → кэш инвалидируется каждой правкой сам.
  Lookup O(log n), без полного скана файла на нажатие (FR-4a).
- Границы: `_narrowing.value.window` → `pointMin = lineStartOffset(startLine)`,
  `pointMax = lineStartOffset(endExclusive)` (для `endExclusive == lineCount`
  адаптер возвращает `documentLength()`); без сужения — `0/documentLength()`.
- Goal column: поле VM `goalColumn: Int?`; сохраняется из `PointMotion`;
  сбрасывается в `onSelectionChanged` (правки/тапы/стрелки) и в
  `onTextChanged`/`onWindowTextChanged`.
- Публикация: оконный режим — `controller.ensureVisible(EditorWindow(line,
  line))` → `currentEditWindow = controller.window` → `publishWindow()` →
  `publishSelection(target, target)`; whole-file — паттерн `applyJump`:
  `selectionStart/End = target`, `selectionToken++`, `_selectionRequest.value
  = EditorSelectionRequest(target, target, selectionToken)`.
- Журнал: `ui.editor.emacs_key`, атрибуты `command` (`Command.logName`),
  `source`. Текст буфера не логируется.
- НЕ вызывать: `submitText`/`onWindowTextChanged`, history, saveState —
  буфер не меняется (FR-4b). Loaded отсутствует → `false`, без журнала.

## AC

- AC-1: `movePoint` двигает selectionRequest в обоих режимах (windowed /
  whole-file); текст буфера, history, dirty не меняются (тест).
- AC-2: оконный режим: цель за пределами окна → окно сдвигается
  (`ensureVisible`), `windowState` публикуется; narrowing-границы
  соблюдаются (тест).
- AC-3: goal column живёт между подряд C-n/C-p и сбрасывается правкой/
  `onSelectionChanged` (тест).
- AC-4: журнал `ui.editor.emacs_key` с command/source (тест через AppLog-
  механизм существующих тестов VM).
- AC-5: `:app:testDebugUnitTest` — зелёный.

## Проверки

- `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :app:testDebugUnitTest`
- НЕ запускать: connected/Maestro/check.sh (T-268/T-270).

## Запреты

- Не менять `EditorScreen.kt`, core-модули, wire-контракт.
- Не трогать scroll-driven shift (закомментированный блок T-161/T-162).

## История

| Дата | Что |
|---|---|
| 2026-12-01 | Создано (S-047 accepted) |
| 2026-12-01 | Реализовано: `movePoint` + `MotionDocumentAdapter` (BufferWindowDocument не тронут — адаптер поверх кэша строк; контракт уточнён по ходу: адаптер вместо прямого переиспользования), goal column + сбросы в onSelectionChanged/onTextChanged/onWindowTextChanged. `EditorViewModelMovePointTest` 12 тестов (оба режима, сдвиг окна, narrowing, goal, журнал, токены). Проверки: `:app:testDebugUnitTest` BUILD SUCCESSFUL (12/0 новых, регрессий нет). Круги: 1; qwen4-max (primary) |
