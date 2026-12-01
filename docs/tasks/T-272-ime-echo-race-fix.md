# T-272: Фикс гонки IME-эха после потребления Emacs-комбинации (S-047 FR-2)

- **ID:** T-272
- **Статус:** `done` (2026-12-02, как hardening; истинная причина симптома — T-273)
- **Milestone / связь:** M62 / [S-047](../specs/S-047-emacs-cursor-keys.md) FR-2 (dogfood-баг)
- **Движок:** нативно

## Цель

Dogfood: за одно нажатие C-n курсор уходит на несколько строк (или не
двигается). Root-cause (воспроизведено на эмуляторе с Gboard, журнал +
маркер): комбинация потребляет IME-commit, не меняя `fieldValue`; курсор
приходит асинхронно через `selectionRequest` (LaunchedEffect), а Gboard
после commitText шлёт follow-up selection-only обновления
(setSelection/finishComposing) со СТАРЫМ курсором — нормальный путь
`onValueChange` перезаписывает ими выборку после синка (0 строк) либо
порядок событий даёт прыжок через строки. `performTextInput`/Maestro
inputText follow-up событий не шлют — тесты были зелёные.

## Файлы

- `app/src/main/java/com/example/andromacs/feature/editor/EditorViewModel.kt`
  (`movePoint` возвращает `Int?` — целевой абсолютный offset вместо Boolean)
- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`
  (prop `onEmacsMotion: (Command, Int, Int, String) -> Int?`; синхронное
  применение selection в `runEmacsKey`;.guard `imeStaleSelection` в
  `onValueChange`)
- тесты: `EditorViewModelMovePointTest`, `EditorScreenTest` (сигнатура),
  `.maestro/106_emacs_keys.yaml` (+шаг C-n → маркер на следующей строке)
- запрещены: `EmacsMotion.kt`, `EmacsKeys.kt`, KeyBar, core-модули.

## Контракт

- `movePoint(...): Int?` — target в абсолютных LF-координатах; `null` —
  буфер не Loaded. Журнал/окно/narrowing/goal — без изменений.
- `runEmacsKey` (motion): target != null → СРАЗУ
  `fieldValue = fieldValue.copy(selection = TextRange(local))`
  (local = target − fieldOrigin(), кламп к длине текста поля) +
  `absoluteSelection = TextRange(target, target)`; БЕЗ
  `reportSelection`/`onSelectionChanged` (goal column не сбрасывать).
  Оконный сдвиг окна по-прежнему через VM publishWindow/publishSelection —
  синк-эффект перестроит текст/выборку консистентно.
- Guard от IME-эха: при потреблении запомнить `imeStaleSelection =
  old.selection`; в нормальном пути `onValueChange`: если
  `value.text == fieldValue.text` и selection равен stale (или stale+1 —
  IME считает символ вставленным) — НЕ применять value (эхо reconciliaции);
  guard снимается при текстовом изменении или ином selection (действие
  пользователя).
- Maestro 106: после цепочки M-</C-f/C-e/z добавить ctrl+«n» → «w»:
  курсор обязан встать на строку 1 (пустую) → ассерт
  '(?s).*Демо-заметкаz\nw\n.*'.

## AC

- AC-1: ручной repro на эмуляторе с Gboard (тап Ctrl → «n» → маркер):
  маркер ровно на одной строке ниже исходной; журнал — 1 emacs_key на
  нажатие.
- AC-2: unit/инструментed затронутых классов зелёные (сигнатура Int?).
- AC-3: Maestro 00,106 — PASS; 97/102/103 без регрессий (точечно).
- AC-4: goal column не сбрасывается потреблением (MovePointTest серия).

## Проверки

- `./gradlew :app:testDebugUnitTest`
- `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.editor.EditorScreenTest`
- `.maestro/run.sh --device emulator-5554 --no-build --only 00,106,97,102,103 --keep-emulator`
- ручной repro: adb tap Ctrl/Gboard «n»/маркер + uiautomator dump текста.

## История

| Дата | Что |
|---|---|
| 2026-12-02 | Создано по dogfood-вопросу владельца («C-n двигает больше чем на символ» → несколько строк за нажатие); гипотеза root-cause: IME-эхо selection после потреблённого commit |
| 2026-12-02 | Расследование: трассировка onValueChange на эмуляторе с Gboard НЕ показала эхо-событий; маркеры в whole-file и windowed режимах встают ровно через 1 логическую строку. Гипотеза IME-эха не подтверждена. Оставлено как hardening: синхронное применение selection из возвращённого offset (устраняет асинхронный лаг selectionRequest) + guard selection-only эха для IME, которые их шлют. Истинная причина симптома владельца — wrap логических строк + eol/empty-line off-by-one визуального шага → [T-273](T-273-visual-line-cn-cp.md). Круги: 1; qwen4-max (primary) |
