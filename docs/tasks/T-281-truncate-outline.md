# T-281: toggle-truncate-lines в outline — обрезка строк просмотра + M-x оттуда

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-281
- **Статус:** `done` (2026-12-02)
- **Milestone:** M65
- **Связь со спецификацией:** [S-048](../specs/S-048-toggle-truncate-lines.md)
  (ред. 2026-12-02: FR-1/FR-2, FR-8; AC-1/AC-2)
- **Обоснование выбора движка:** `Rust/нативно` — UI-слой отображения, без
  Org-семантики; Emacs-sidecar не требуется (ADR-0005).

## Контекст

Dogfood владельца 2026-12-02: «почему toggle-truncate-lines работает только в
режиме редактирования?» — команда была editor-only, а outline (основной
просмотр) рендерит raw-строки с переносом. В Emacs `toggle-truncate-lines`
действует в любом буфере, outline — тоже.

## Описание работы

1. `MxCommands`: `toggle-truncate-lines` переезжает из `EDITOR_FILE` в общий
   `FILE` (палитра outline тоже показывает команду: `ALL` 29→30,
   `FILE` 20→21); `EDITOR_FILE` снова 4; `forEditor` по-прежнему 20 (запись
   приходит из `ALL`); `forAgenda`/`forOccur`/`forClocktable` — без изменений.
2. `OutlineScreen`/`OutlineRoute`: props `truncateLinesEnabled` +
   `onToggleTruncateLines`; диспетчер `mxFileCommand` →
   `MxCommands.TOGGLE_TRUNCATE_LINES -> onToggleTruncateLines()` (журнал —
   существующий `ui.mx.command`, target=file).
3. `OutlineRow`: raw-текст строки — `softWrap = !truncateLinesEnabled`;
   при ON условный `Modifier.horizontalScroll(rowScrollState)` (поле меряется
   без ограничения ширины → без переноса, каждая строка слайса — одна
   линия); OFF — перенос 1:1. Скролл per-row (карточки независимы; общий
   window-hscroll как в Emacs — OQ-S048-4).
4. `AppRoot`: в `OutlineRoute` — `truncateLinesEnabled` из потока и
   `onToggleTruncateLines` (та же запись `writeTruncateLines(!value)` через
   `settingsScope`, что у редактора).
5. Тесты: `MxCommandsTest` (счётчики/диспетчеры outline), `OutlineScreenTest`
   (ON — horizontalScroll-ось у `outline-body-<line>`; OFF — нет; M-x
   dispatch), регресс `EditorScreenTest`.
6. Maestro-флоу 108: добавить переключение из outline (M-x → truncate → ON →
   M-x → OFF) перед редакторной частью; трассировка R-TRACE.
7. Visual sanity outline light+dark ON/OFF; деплой (R-DEPLOY).

## Acceptance criteria

- **AC-1.** `toggle-truncate-lines` есть в палитре outline (`ALL` 30) и
  редактора (`forEditor` 20); `EDITOR_FILE` 4; agenda/occur/clocktable палитры
  без изменений (unit).
- **AC-2.** ON в outline: raw-строки без переноса + горизонтальный скролл
  (semantics-ось, `maxValue>0`); OFF — перенос 1:1 (instrumented).
- **AC-3.** Переключение из outline пишет ту же настройку `truncate_lines`
  (журнал `ui.mx.command`, target=file); редактор видит её сразу (общий поток).
- **AC-4.** Регресс редактора: `EditorScreenTest` 65/0; unit затронутых
  модулей зелёные; Maestro `--only 00,108` PASS; visual light+dark.

## Проверки

- `./gradlew :app:testDebugUnitTest`.
- `./gradlew :app:connectedDebugAndroidTest` затронутые классы
  (`OutlineScreenTest`, `EditorScreenTest`) — на эмуляторе.
- `./.maestro/run.sh --device emulator-5554 --only 00,108`.
- Visual sanity outline: ON/OFF, light+dark; скриншоты читаются.
- Деплой: build после коммита → cp → shasum → реестр.

## Запреты

- Не менять `:core:*`, схему Room, save-pipeline.
- Не менять agenda/occur/clocktable палитры и их команды.
- Не менять семантику настройки `truncate_lines` (ключ/дефолт).

## История

| Дата | Что |
|---|---|
| 2026-12-02 | Создано по dogfood-запросу владельца (S-048 ред.) |
| 2026-12-02 | Выполнено: команда переехала в общий `FILE` (`ALL` 30, `EDITOR_FILE` 4, `forEditor` 20); outline props + диспетчер `mxFileCommand`; raw-строка без переноса + per-row hscroll. Конфликт жестов решён Initial-проходом: строка потребляет горизонтальный драг и скроллит себя (панель/drawer — по зазорам/коротким строкам), замерено на эмуляторе по журналу. Проверки: unit 1026/0; OutlineScreenTest 78/0, EditorScreenTest 65/0; Maestro `--only 00,108` 2/2 PASS; visual outline light+dark ON/OFF. Деплой — в этом же цикле. |

> Круги: 2 (первый — конфликт свайпа строки с экранной быстрой панелью; фикс — Initial-проход); модель основной сессии (deepseek-flash).
