# T-324: `C-y` импортирует системный буфер (Emacs interprogram-paste)

> S-задача: amend спеки + одна функция VM + проводка колбэка + тесты.

- **ID:** T-324
- **Статус:** `done` (закрыт вместе с M80 — 2026-12-08, «работает»)
- **Milestone / связь:** M80 / [S-059](../specs/S-059-mark-copy-yank.md) FR-5 (amend), §3 (amend);
  продолжение T-322 по dogfood владельца 2026-12-07
- **Движок:** `не применимо`

## Цель

Dogfood: «вставка через C-y не происходит, а через вставку из буфера —
вставляет то что надо» (латиница). Причина: kill-ring живёт в памяти
процесса и умирает при перезапуске приложения, а системный буфер — нет;
между шагами dogfood приложение перезапускалось. Настоящий Emacs решает это
`interprogram-paste`: перед `C-y` значение системного буфера, не равное
голове kill-ring, входит в голову (затем yank вставляет голову). S-059 §3
объявляла импорт внешних копий не-целью — dogfood показал, что без него
`C-y` «мёртв» после перезапуска. Спека амендится, код следует Emacs.

## Файлы

- `docs/specs/S-059-mark-copy-yank.md` — FR-5 (interprogram-paste), §2/§3.
- `feature/editor/EditorViewModel.kt` — `yank(point, interprogramPaste)`:
  непустой текст, не равный голове ring, кладётся в голову перед вставкой.
- `feature/editor/EditorScreen.kt` — колбэк `onYank: (Int, String?) -> Region?`;
  оба вызова (клавиатура и палитра M-x) передают `clipboard.getText()`.
- Тесты: `EditorViewModelMarkTest` (JVM: импорт в пустой ring; буфер ==
  голова — без дубля; другой буфер — в голову и `M-y` листает общую
  историю), `EditorScreenTest` (instrumented: внешняя копия в системном
  буфере → `C-y` вставляет её).

## AC

- AC-1: ring пуст, системный буфер с текстом → `C-y` вставляет этот текст;
  он становится головой ring (`M-y` после этого листает историю).
  **Выполнено** — JVM `yank imports the system clipboard into an empty ring`
  + instrumented `emacsYank_importsTheSystemClipboard_whenTheRingDoesNotHoldIt`.
- AC-2: буфер равен голове ring → без дубля в ring, вставка как раньше.
  **Выполнено** — JVM `yank does not duplicate the clipboard equal to the head`
  (M-y листает к предыдущему внутреннему kill-у — дублирование различимо
  по тексту).
- AC-3: буфер пуст/null → прежнее поведение (`C-y` инертен, ring не меняется).
  **Выполнено** — дефолт `interprogramPaste = null`, прежние тесты yank зелёные.
- AC-4: read-only поверхности не меняются (`C-y` инертен, S-059 FR-7).
  **Выполнено** — `VersionViewScreenTest.yankAndYankPop…` без изменений,
  `KillRing` не тронут.

## Проверки (факт)

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest          # 1276/0 (+3 interprogram)
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=\
com.example.andromacs.feature.editor.EditorScreenTest    # 83/83 (+1)
# SharedKillRingFlowTest — стабильно зелёный (буфер==голова, без дубля)
```

## Dogfood

1. Повестка: `M-w` региона → **перезапустить приложение** → редактор →
   `C-y` — строки вставились (импорт системного буфера в kill-ring).
2. В другом приложении скопировать любой текст → редактор → `C-y` —
   вставилась внешняя копия; сразу `M-y` — вернулась последняя внутренняя.
3. В той же сессии: редактор `C-SPC`, `M-f`, `M-w`, `C-y` — вставка из
   ring без дублей в истории (`M-y` листает по-прежнему).

## Запреты

- Импорт только на `C-y` (индекс 0); `M-y` буфер не читает (как Emacs).
- Полная «история буфера обмена ОС» — по-прежнему не-цель: в ring входит
  только текущее значение буфера в момент `C-y`.
- Повестка/версия/outline не меняются; `KillRing` не меняется.

## История

| Дата | Что |
|---|---|
| 2026-12-07 | Создано по dogfood T-322 п.2 (буфер вставляет, C-y — нет; перезапуск приложения между шагами). Круги: 1; GLM-5.3. |
| 2026-12-07 | Реализовано: спека S-059 FR-5/§3 амендирована (Emacs interprogram-paste — был ошибкой не-цель), VM `yank(point, interprogramPaste)`, оба вызова экрана передают `clipboard.getText()`. JVM 1276/0 (+3), Editor 83/83 (+1), SharedKillRingFlowTest стабильно зелёный. Круги: 1; GLM-5.3. |
| 2026-12-09 | Статус в файле приведён к архиву: `done`, задача закрыта вместе с M80 (2026-12-08) |
