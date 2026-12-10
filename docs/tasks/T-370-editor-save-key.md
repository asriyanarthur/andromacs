# T-370: C-x C-s = save-buffer (взаимозаменяем с кнопкой/M-x)

- **ID:** T-370
- **Статус:** `done` (2026-12-10, 1 круг, коммит `5c47119`; старт по команде
  владельца «п7. сделай чтобы они были взаимозаменяющими» — dogfood M85 п.7;
  ревью пакета M85 — T-365)
- **Milestone:** M85 (дефект-доработка dogfood, паттерн T-360)
- **Связь со спецификацией:** [S-047](../specs/S-047-emacs-cursor-keys.md) §3
  (C-x C-s был не-целью фазы 2 — владелец запросил сейчас);
  [S-064](../specs/S-064-multiple-cursors.md) FR-6/FR-7 (save — run-once,
  режим переживает); [S-049](../specs/S-049-mx-unified-registry.md) (имя
  команды = реестр M-x)
- **Обоснование выбора движка:** `не применимо` — клавиатурный слой/диспетчер
  редактора; Org-семантика и write-path не меняются (R-ENGINE).
- **Движок:** нативно/Kotlin.

## Контекст

Dogfood M85 п.7: владелец сохранял через `C-x C-s` — аккорд не связан
(префикс `C-x` в root пуст, S-047 §3 фаза 2), кнопка осталась активной.
Save существует двумя путями: кнопка top bar (`editor-save` → `onSave`) и
M-x `save-buffer` (`runMxCommand` → `onSave`); клавиатурный диспетчер
`runEditorCommand` ветки SAVE_BUFFER не имеет. Владелец: сделать пути
взаимозаменяемыми.

## Описание работы

1. `EditorKeys.kt`: в `editorKeymap` переопределить префикс `C-x` поверх
   root: `PrefixMap(PREFIX_C_X, { C-s → MxCommands.SAVE_BUFFER })`;
   `mcKeymap` наследует (save в mc — run-once, FR-7).
2. `EditorScreen.kt`: ветка `MxCommands.SAVE_BUFFER -> onSave()` в
   `runEditorCommand` (тот же `onSave`, что кнопка/M-x; журнал
   `ui.editor.emacs_key command=save-buffer` общим хвостом).
3. Прочие `C-x`-аккорды — «undefined key» (префикс умирает, T-313), как
   прежде с пустым префиксом root.

## Acceptance criteria

- AC-1: `C-x C-s` (key-события и коммиты ЙЦУКЕН в окне Ctrl) резолвится в
  `save-buffer` в EDITOR и MC; диспетчер вызывает тот же `onSave`
  (instrumented: счётчик save-репозитория = 1).
- AC-2: в mc-режиме сохранение через `C-x C-s` не выходит из режима
  (modeline жив) — паритет кнопке (FR-6/FR-7).
- AC-3: паритет keymap↔registry зелёный (save-buffer в реестре); прочие
  режимы/аккорды не затронуты (тесты без правок ожиданий).

## Definition of done

AC выполнены; unit + connected затронутых классов (R-INSTR); Maestro
точечный (00,50,97); docs обновлены; коммит Conventional; ревью пакета M85
(T-365) включает диапазон.

## Dogfood-чек-лист

Не применимо отдельно: п.7 чек-листа T-365 перепроверяется владельцем
(`C-x C-s` = кнопка = M-x).

## Необходимые тесты

- unit `:app` EditorKeysTest: резолв C-x→Prefix, C-x C-s→save-buffer
  (EDITOR и MC), коммиты 'ч'/'ы' в окне Ctrl;
- instrumented EditorKeysTest: C-x C-s вызывает save (calls=1);
- instrumented EditorMultiCursorTest: C-x C-s в mc — save + режим жив.

## Риски

- Переопределение C-x в EDITOR не должно задеть другие поверхности
  (root-префикс остаётся пустым для них).

## Зависимости

- От: dogfood M85 п.7 (T-365); на: закрытие M85.

## Оценка сложности

S (≤ полдня, ≤3 файлов кода)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/editor/EditorKeys.kt`
- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`
- unit/instrumented тесты редактора

## Результат (2026-12-10, круг 1)

- Биндинг `C-x` → `PrefixMap(C-s → save-buffer)` в `editorKeymap` поверх
  пустого root-префикса; `mcKeymap` наследует. Ветка `SAVE_BUFFER` в
  `runEditorCommand` → тот же `onSave`, что кнопка/M-x; журнал
  `ui.editor.emacs_key command=save-buffer` общим хвостом.
- AC-1: unit EditorKeysTest +2 (резолв EDITOR/MC key-событиями и
  ЙЦУКЕН-коммитами 'ч'/'ы'; прочие C-x — Unbound); instrumented
  EditorKeysTest `ctrlXCtrlS_dispatchesSaveLikeTheButton` (calls=1).
- AC-2: instrumented EditorMultiCursorTest `ctrlXCtrlS_savesInMcMode_andKeepsMode`
  (calls=1, modeline mc жив).
- AC-3: EditorKeymapParityTest/EditorMcKeysTest зелёные без правок;
  connected 32/32 (EditorKeysTest+EditorMultiCursorTest); check.sh SUCCESS;
  Maestro 00/50/97 — 3/3 PASS.
- Деплой итерационный (владелец перепроверяет п.7) — реестр деплоев.

## Точка возобновления

Задача закрыта 2026-12-10 (круг 1, `5c47119`). Ждём перепроверку п.7
владельцем на новом APK (C-x C-s = кнопка = M-x, в mc режим жив) и
перепроверку п.3 (<2 с / журнал). Закрытие M85 — T-365 после подтверждений.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-10 | Создан по команде владельца «сделай чтобы они были взаимозаменяющими» (dogfood M85 п.7) |
| 2026-12-10 | Круг 1 (primary, qwen4-max): биндинг + диспетчер + 4 теста; JVM/connected 32/32, check.sh SUCCESS, Maestro 00/50/97 PASS; коммит `5c47119`; статус done |