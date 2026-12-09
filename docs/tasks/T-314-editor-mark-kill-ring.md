# T-314: Kill-ring и mark/region в редакторе

- **ID:** T-314
- **Статус:** `done` (закрыт вместе с M80 — 2026-12-08, «работает»/
  «подтверждаю»; ревью и dogfood — [архив M80](../history/milestones/M80.md))
- **Milestone:** M80
- **Связь со спецификацией:** [S-059](../specs/S-059-mark-copy-yank.md)
  FR-1…FR-6
- **Движок:** `нативно` — UI-состояние; движение — `EmacsMotion`

## Цель

`C-SPC` в редакторе ставит mark, движение расширяет регион; `M-w` копирует,
`C-y`/`M-y` вставляют из внутреннего kill-ring (20 элементов, Emacs
yank-pop).

## Файлы (факт)

- `ui/edit/KillRing.kt` (новый) — `KillRing` (20, вытеснение, `head`/`older` с
  заворотом по кругу), `Region` (полуоткрытый диапазон + `clampTo`/`text`),
  `Regions` (`of`, `text`, `rowRange` — задел T-315);
- `feature/editor/EmacsKeys.kt` — `SET_MARK` (`C-SPC`, `C-@`, `Ctrl+Space`,
  `Ctrl+2`), `KILL_RING_SAVE` (`M-w`), `YANK` (`C-y`), `YANK_POP` (`M-y`) —
  оба пути (символ + физическая клавиша), Emacs-имена в журнале;
- `feature/editor/EditorViewModel.kt` — `MarkState` (mark/регион/цикл
  yank-pop), `setMark`/`killRingSave`/`killRingHead`/`yank`/`yankPop`/
  `clearMark`, `publishPoint` публикует диапазон при активном mark; mark
  снимается набором, загрузкой/выгрузкой буфера и отчётом о выделении
  пользователя (`onSelectionChanged`); ring живёт в VM (переживает reload,
  §6);
- `feature/editor/EditorScreen.kt` — ветки `runEmacsKey` для четырёх команд,
  системный буфер обмена (`LocalClipboardManager`), баннер «Mark is not set»
  (`editor-no-mark`, авто-скрытие 3 с), modeline-строка региона
  (`editor-mark-modeline`), M-x-запасной вход;
- `feature/mx/MxCommands.kt` + `MxMode.EDITOR` — `set-mark-command`,
  `kill-ring-save`, `yank`, `yank-pop` (EDITOR-only, алиасы по смыслу);
- `res/values/strings.xml` — `editor_no_mark`, `editor_mark_region` и
  описания четырёх команд.
- тесты: JVM `KillRingTest` (16 кейсов), `EmacsKeysTest` (+3), 
  `EditorViewModelMarkTest` (17); instrumented `EditorScreenTest` (+5).

## Контракт (как реализовано)

1. `KillRing(capacity = 20)`: `push` (пустой текст не кладётся; подряд идущие
   дубликаты сохраняются — Emacs), `head`, `older` (заворот к голове),
   `resetCycle`. `Regions.text/of/rowRange`; `Region.clampTo/text` не бросают
   на устаревших границах.
2. `C-SPC`: mark = point, регион пуст; движения `C-f/b`, `M-f/b`, `C-a/e`,
   `C-n/p`, `C-v/M-v`, `M-</M->` расширяют (VM публикует `[mark, point]`
   отсортированным); повторный `C-SPC` при активном регионе **снимает** его
   (Emacs `deactivate-mark`), иначе ставит mark; `C-g`, набор, тап/выделение и
   reload снимают.
3. `M-w`: тач-выделение поля, иначе регион mark/point → системный буфер +
   ring; **снимает mark**, point — на конце копии (Emacs `kill-ring-save`):
   следующий `C-y` вставляет после неё, а не заменяет выделение; пустой регион
   или нет mark — no-op + баннер `editor-no-mark`.
4. `C-y`: вставка головы ring в point (активный регион заменяется), одна
   правка (undo/dirty/окно через `applyMxEdit`); `M-y` сразу после — замена
   на `older`; любая другая правка/команда/тап завершает цикл.
5. Вставка — через общий `replaceRange` → `applyMxEdit` (undo, dirty, окно,
   сужение).
6. Журнал `ui.editor.emacs_key command=set-mark-command|kill-ring-save|yank|
   yank-pop source=hardware`; содержимое и запрос не логируются.

## AC — самопроверка

- AC-1: JVM `KillRingTest` — ring 20/вытеснение/`older`-цикл, `Regions`
  (нормализация, текст, кламп, строки) — 16/16 зелёные.
- AC-2: JVM `EmacsKeysTest` — `C-SPC`/`C-@`/`Ctrl+Space`/`Ctrl+2`, `M-w`,
  `C-y`, `M-y` на обоих путях, Emacs-имена журнала — зелёные.
- AC-3: instrumented `EditorScreenTest` — `emacsMark_…copiesRegion` (C-SPC +
  M-f + M-w → «hello» в `ClipboardManager`), `emacsKillRingSave_withoutMark_
  showsBanner`, `emacsYank_insertsTheCopiedRegion`,
  `emacsYankPop_replacesTheLastYankWithAnOlderRingItem`,
  `emacsCtrlG_clearsTheMarkRegion` — все 5 зелёные (74/74 класса).
- AC-4: `EditorScreenTest` 74/74, `EmacsKeysTest` 20/20,
  `:app:testDebugUnitTest` целиком — зелёный.
- AC-5 (dogfood): APK задеплоен, чек-лист ниже — ожидает владельца.

## Проверки (факт прогона)

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest                      # зелёный (все классы :app)
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=\
com.example.andromacs.feature.editor.EditorScreenTest  # 74/74, 0 failed
scripts/visual-sanity.sh                              # light/dark — читаемо
```

## Dogfood (R-DEPLOY)

1. Открыть файл в редакторе → `Ctrl+Space` → над текстом появляется строка
   «Mark · регион 0».
2. `Alt+f` дважды → в строке региона число растёт (регион расширяется).
3. `Alt+w` → вставить в другое приложение — там скопированный фрагмент.
4. `Ctrl+y` в редакторе → фрагмент вставлен в курсор.
5. Сразу `Alt+y` → вставка заменяется предыдущим скопированным.
6. `Alt+w` без mark → баннер «Mark is not set», копии нет.
7. M-x (`FAB`) → найти «копировать» → та же команда работает без клавиатуры.

## Запреты (соблюдены)

- `C-v` (page down) и системные `C-c`/`C-x` не тронуты.
- Экранных кнопок нет — только клавиши и M-x-вход (решение P-004).
- `EmacsMotion` не изменён.

## История

| Дата | Что |
|---|---|
| 2026-12-06 | Создано по S-059 (решения владельца в P-004) |
| 2026-12-06 | Круг 1: `KillRing`/`Regions`, ключи обеих раскладок, VM mark/ring, экран (буфер обмена, баннер, modeline), M-x ×4, тесты JVM+instrumented, visual sanity. Круги: 1 (без переработок контракта; одна правка instrumented-теста — ожидаемая строка с точкой `M->` перед финальным `\n`). |
| 2026-12-06 | Круг 2 (dogfood-вопрос владельца «как выйти из C-SPC»): регион **залипал** после `M-w`, а cursor оставался в его начале — `C-y` заменял бы выделение. Исправлено по Emacs: `M-w` снимает mark и ставит point на конец копии; повторный `C-SPC` снимает регион. Спек FR-2/FR-4 уточнены. Круг: `дефект`, нашёлся на dogfood-вопросе (unit-тесты фиксировали старое поведение). |
| 2026-12-09 | Статус в файле приведён к архиву: `done`, задача закрыта вместе с M80 (2026-12-08) |
