# T-314: Kill-ring и mark/region в редакторе

- **ID:** T-314
- **Статус:** `in_progress`
- **Milestone:** M80
- **Связь со спецификацией:** [S-059](../specs/S-059-mark-copy-yank.md)
  FR-1…FR-6
- **Движок:** `нативно` — UI-состояние; движение — `EmacsMotion`

## Цель

`C-SPC` в редакторе ставит mark, движение расширяет регион; `M-w` копирует,
`C-y`/`M-y` вставляют из внутреннего kill-ring (20 элементов, Emacs
yank-pop).

## Файлы

- `ui/edit/KillRing.kt` (новый) — ring + `Regions`;
- `feature/editor/EmacsKeys.kt` — `SET_MARK`, `KILL_RING_SAVE`, `YANK`,
  `YANK_POP` (`C-SPC`/`M-w`/`C-y`/`M-y`, `C-@` как алиас);
- `feature/editor/EditorScreen.kt` — mark/region, копирование, вставка,
  подсказка «Mark is not set»;
- `feature/editor/EditorViewModel.kt` — публикация диапазона selection,
  вставка через существующий путь правки;
- `feature/mx/MxCommands.kt` + `MxMode.EDITOR` — `set-mark-command`,
  `kill-ring-save`, `yank` (запасной вход);
- тесты: JVM `KillRingTest`, `EmacsKeysTest`; instrumented `EditorScreenTest`.

## Контракт

1. `KillRing(capacity = 20)`: `push` (дубликат подряд не плодит? — push always,
   Emacs так делает), `head`, `older`; `Regions.text/rows`.
2. `C-SPC`: mark = point, регион пуст; движения (`C-f/b`, `M-f/b`, `C-a/e`,
   `C-n/p`, `C-v/M-v`, `M-</M->`) расширяют; повторный `C-SPC` — mark в
   текущий point; `C-g`/тап/набор/смена буфера снимают.
3. `M-w`: регион (или тач-selection) → системный буфер + ring; без mark —
   no-op + баннер `editor-no-mark`.
4. `C-y`: вставка `head` в point (замена региона), обычная правка; `M-y`
   сразу после — замена на `older`; любая другая команда завершает цикл.
5. Вставка — через `onTextChanged`/`submitText` (undo, dirty, окно).
6. Журнал `ui.editor.emacs_key command=set-mark-command|kill-ring-save|yank|yank-pop`.

## AC

- AC-1: JVM — ring (20, вытеснение, older), `Regions`, yank-pop-состояние.
- AC-2: JVM — `C-SPC`/`M-w`/`C-y`/`M-y` маппинг; `C-@` = `C-SPC`.
- AC-3: instrumented — `C-SPC`+`M-f`+`M-w` кладёт фрагмент в буфер обмена;
  `C-y` вставляет; `M-y` заменяет; `M-w` без mark — баннер.
- AC-4: `EditorScreenTest` зелёный; `EmacsKeysTest` зелёный.
- AC-5: dogfood.

## Проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest --tests "*KillRing*" --tests "*EmacsKeys*"
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.editor.EditorScreenTest
```

## Запреты

- Не менять `C-v` (page down) и системные `C-c`/`C-x`.
- Не добавлять экранные кнопки.
- Не трогать `EmacsMotion` (движение уже готово).

## История

| Дата | Что |
|---|---|
| 2026-12-06 | Создано по S-059 (решения владельца в P-004) |
