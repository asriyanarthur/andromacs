# T-161: Финальный гейт S-029 — E2E «набор в большом файле», замеры, снятие guard'а

- **ID:** T-161
- **Статус:** `in-progress: артефакты готовы` (E2E-флоу 90, run.sh, check-90.sh;
  прогон — зона tester)
- **Milestone:** M36
- **Связь со спецификацией:** [S-029](../specs/S-029-windowed-editor.md)
  AC-1…AC-7; [ADR-0020](../adr/0020-windowed-editor.md) §9; план гейта —
  T-155 §7
- **Обоснование выбора движка (ADR-0017 §4):** нативно; Emacs не участвует.

## Контекст

Финальная верификация оконного редактора и закрытие M36/S-029.

## Описание работы

По T-155 §7:
1. **Tester:** `scripts/check.sh`; `:app:connectedDebugAndroidTest`; новый
   E2E-флоу `.maestro/90_editor_large_typing.yaml` (runner кладёт копию
   `test-fixtures/org/large-400k.org` в `org-e2e/large-edit.org`; открытие →
   «Редактировать» → (до снятия guard — «Всё равно редактировать») → набор
   20–24 символов в начале/середине/конце → «Сохранить») + проверки runner'ом:
   файл изменён ТОЛЬКО маркером (побайтово хвост), logcat без FATAL/
   TransactionTooLarge для app, `dumpsys activity lastanr` чист, процесс жив,
   в журнале `perf.editor.*`/`perf.editor.window`/`ui.editor.save`, PSS delta
   vs demo.org; полный Maestro 15/15 + 90 без правок старых флоу.
2. **Executor (после зелёного гейта):** снятие guard-диалога для оконных
   документов (предикат T-160: «max line > ~96 КиБ»); S-029 → `implemented`;
   docs/11 — таблица «до/после» (открытие, 1-й/20-й keystroke, сдвиг окна,
   размер окна/посылки, PSS delta; оговорка ADR-0014); STATE/BACKLOG/
   CHANGELOG по правилу 7.

## Acceptance criteria

- AC-1: S-029 AC-1…AC-7 выполнены (AC-6 — editor-attributable delta).
- AC-2: E2E 15/15 + 90 PASS; старые флоу не правились.
- AC-3: check.sh + connected — 0 failures.
- AC-4: guard снят для оконных файлов, сохранён для патологии длинной строки.
- AC-5: документы закрыты (S-029 implemented, ADR-0020 без правок или с
  amendments, docs/11, STATE/BACKLOG/CHANGELOG).

## Definition of done

- AC выполнены; коммит — primary после ревью.

## Необходимые тесты

- Новый флоу 90 + проверки runner'а (T-155 §7.3).

## Риски

- Гейт вскроет offset/IME-регрессии → фикс в T-158/T-159, повтор гейта;
  guard до зелёного гейта не снимать.

## Зависимости

- От: T-156…T-160; на: OQ-018 (финальные числа — реальное устройство).

## Оценка сложности

M

## Затронутые файлы

- `.maestro/90_editor_large_typing.yaml`, `.maestro/run.sh`, docs (по списку),
  `LargeFileEditPolicy`/`EditorRoute` (снятие guard'а)

## Артефакты E2E (подготовлено, прогон не выполнялся)

- `.maestro/90_editor_large_typing.yaml` — launch → «☰» → `large-edit.org` →
  outline → «Редактировать» → диалог «Большой файл» → «Всё равно
  редактировать» → тап по полю (50 %, 15 %: строки `#+TITLE/#+AUTHOR/пустая`,
  до первого `SCHEDULED` — DatePicker не откроется) → `inputText`
  `T161-MARKER-LARGE-E2E` (21 ASCII) → «Сохранить» → «Сохранено» → back →
  outline. Без рутинных скриншотов (T-116). В комментарии зафиксировано: шаг
  диалога убирается после guard-switch (T-160/финал T-161).
- `.maestro/run.sh` (аддитивно): при setup — очистка logcat (crash-буфер без
  чужих FATAL прошлых прогонов) и снимок `lastanr.before`; push
  `test-fixtures/org/large-400k.org` → `/sdcard/Documents/<seed>/large-edit.org`;
  после прогона флоу 90 — вызов `.maestro/check-90.sh`, его PASS/FAIL идут в
  отчёт (tee в `out/<ts>/check-90.log`), FAIL инкрементит общий FAILED.
- `.maestro/check-90.sh` — побайтовая проверка файла (размер = исходник +
  маркер, маркер ровно один, префикс/хвост `cmp`), нет дубликата
  «large-edit (1).org», crash-буфер без `TransactionTooLargeException`/FATAL,
  `dumpsys activity lastanr` без пакета, `pidof` жив, в журнале
  `perf.editor.window` + `ui.editor.save`; PSS — информационно.
- Проверено: `bash -n` для обоих скриптов, YAML парсится (Ruby/Psych, 17
  шагов). Эмулятор/maestro/gradle не запускались.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано (спайк T-155, ADR-0020) |
| 2026-11-14 | Подготовлены E2E-артефакты гейта: флоу 90, пост-проверки check-90.sh, аддитивные правки run.sh (статус in-progress, прогон — tester) |
