# T-273: C-n/C-p по экранным строкам (visual-line паритет, OQ-S047-3)

- **ID:** T-273
- **Статус:** `done` (2026-12-02)
- **Milestone / связь:** M62 / [S-047](../specs/S-047-emacs-cursor-keys.md) FR-1 (ред. 2026-12-02)
- **Движок:** нативно

## Цель

Dogfood: «C-n двигает несколько строк за нажатие». Измерения на эмуляторе
(журнал + маркеры, whole-file и windowed): ровно 1 ЛОГИЧЕСКАЯ строка за
нажатие; «несколько строк» — это wrap: логическая строка = несколько
экранных. Emacs владельца ходит по экранным строкам (visual-line-mode).
Пересмотр OQ-S047-3: C-n/C-p шагают по ВИЗУАЛЬНЫМ строкам окна; на границе
окна — fallback на логическую строку через VM (сдвиг окна).

## Файлы

- `EditorViewModel.kt`: `movePointTo(current, target, source, logName)` —
  публикация point (окно/selection/журнал) без motion-команды; общий хвост
  с `movePoint`.
- `EditorScreen.kt`: visual-ветка NEXT_LINE/PREVIOUS_LINE в `runEmacsKey`
  по `layout` (TextLayoutResult); `visualGoalColumn` (сброс любой другой
  командой/правкой/тапом); prop `onEmacsPointTo`; СНЯТЬ временный debug.ovc.
- тесты: `EditorViewModelMovePointTest` (movePointTo), `EditorScreenTest`
  (wrap: C-n внутри длинной строки = следующая экранная строка).
- спека S-047 (FR-1/FR-1a ред.), OPEN-QUESTIONS (OQ-S047-3 закрыт).
- запрещены: EmacsMotion/EmacsKeys/KeyBar/core.

## AC

- AC-1: C-n на длинной wrap-строке ставит курсор на следующую ЭКРАННУЮ
  строку той же логической строки (instrumented, маркер); C-p симметрично.
- AC-2: на границе окна C-n уходит на следующую логическую строку со
  сдвигом окна (существующее поведение, тест MovePointTest не сломан).
- AC-3: goal column сохраняется между визуальными шагами, сбрасывается
  другими командами/правкой.
- AC-4: журнал next-line/previous-line 1 событие на нажатие; debug.ovc снят.
- AC-5: :app:testDebugUnitTest + EditorScreenTest зелёные; Maestro 106 PASS.

## Проверки

- `./gradlew :app:testDebugUnitTest`
- `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.editor.EditorScreenTest`
- `.maestro/run.sh --device emulator-5554 --no-build --only 00,106 --keep-emulator`

## История

| Дата | Что |
|---|---|
| 2026-12-02 | Создано по итогам расследования dogfood-симптома: баг multi-line не воспроизведён (1 логическая строка/нажатие в обоих режимах); причина — wrap vs visual-line-mode Emacs владельца |
| 2026-12-02 | Реализовано: visual-ветка C-n/C-p по layout окна + `movePointTo` в VM; eol-коррекция (`getLineForOffset` относит offset `\n` к следующей строке — курсор в конце строки перепрыгивал строку) и длина визуальной строки без `\n` (`getLineEnd(false)` включает разделитель — пустая строка «длиной 1» давала прыжок через неё). Оба off-by-one = реальный «прыжок через строку» из dogfood. Проверки: EmacsMotion/MovePoint/EmacsKeys unit зелёные, EditorScreenTest 58/0 (wrap-тест, eol/empty-тест, goal-пара), Maestro 00,106,97,102,103 — 5/5. Круги: 2 (круг 1: тест goal-ожидание не учитывало сброс goal правкой — паритет Emacs; круг 2: eol/empty off-by-one найдены трассировкой layout); qwen4-max (primary) |
