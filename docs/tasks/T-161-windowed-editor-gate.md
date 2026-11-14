# T-161: Финальный гейт S-029 — E2E «набор в большом файле», замеры, снятие guard'а

- **ID:** T-161
- **Статус:** `done` (2026-11-14 — финальный гейт S-029 зелёный: JVM **1521**/0
  (в т.ч. editor 213, app 361×2), Rust **19/0**, lint 0 errors, `assembleDebug`
  OK; connected **99/0** (1 штатный skip); Maestro **16/16 PASS** (включая
  `90_editor_large_typing`, артефакты `.maestro/out/20261114-222449`);
  `check-90.sh` **10/10**; guard-switch проверен вручную — см. историю)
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

## Раунд 1 (2026-11-14, HEAD d0e6fe7) — FAIL по AC-2

- **AC-1 ВЫПОЛНЕН:** краша/TransactionTooLarge/ANR нет; окно открылось
  (bytes=14921, lines=400, start=0); Skipped frames от процесса app при
  открытии — 0 (baseline 554–577); PSS 125.7 МиБ / Java 30.5 (baseline
  149–159/32–35); perf.editor.save 1308 мс success.
- **AC-2 НЕ ВЫПОЛНЕН (критично):** набор портит документ — вставки применяются
  по неверным абсолютным смещениям: маркер «T161-MARKER-LARGE-E2E» размазан
  («T» в строке 1, 11 строк на границе окна ~400, «-E-MAR161» у строки 10431);
  независимо воспроизведено adb-набором («abcde» в стр. 201, 8 симв. на стр.
  400, «rnijkfg» у EOF). Окно телепортируется 0 ↔ 10439 (EOF), shifts
  417→523, **2196 событий perf.editor.window за набор 20 символов** —
  десинхронизация координатных систем fieldValue ↔ windowState (+ feedback-
  loop скролла). Фикс — **T-162**.
- **check-90.sh:** файл получен, дубликата нет, crash/lastanr/процесс/журнал —
  PASS; размер/маркер/побайтовая сверка — FAIL (следствие дефекта выше).
- **check.sh:** SUCCESS — JVM 1510/0, Rust 19/19, lint 0. **Connected:**
  100/0 (1 skipped штатно).
- **Артефакты флоу (не продуктовые):** FAIL 40 — флоу не обновлён под guard
  T-154 (диалог «Большой файл ~402 КиБ» закрывает «Сохранить»); FAIL 90 —
  нестабилен: `hideKeyboard` шлёт BACK → при спрятанной IME открывается
  диалог «Несохранённые изменения». Фикс — **T-163**.
- Замеры для docs/11 собраны (таблица в отчёте tester'а; набор ≈2.1 с/символ —
  латентность IME/Gboard на эмуляторе, не app; ANR нет).
- Composing-guard: пропущено (русская раскладка Gboard на AVD не настроена;
  финальная проверка — устройство пользователя).

## Раунд 2 (2026-11-14, HEAD 37882ff) — продукт ЗЕЛЁНЫЙ

- **AC-1 PASS, AC-2 PASS.** check.sh SUCCESS: JVM **1514**/0 (app 718=359×2,
  editor 210, io 243, parser 218, emacs 99, logging 26); connected **100/0**
  (1 skipped штатно; единственный fail первого прогона — артефакт эмулятора
  `-no-window`, с окном зелёный). Maestro **15/16**: все PASS кроме 90 —
  падение на последнем шаге `back` (IME открыта, BACK гасит клавиатуру;
  вручную второй BACK выводит в outline) — **баг флоу, не приложения** →
  T-164.
- **check-90.sh — 10/10 PASS:** размер 409237+21=409258, маркер ровно 1
  (offset 19), префикс/хвост байт-в-байт, crash-буфер чист, ANR нет, процесс
  жив, `perf.editor.window` + `ui.editor.save` в журнале. Ручная независимая
  проверка: `orig[:19]+ins+orig[19:] == new` — истинно.
- **Окно стабильно:** 5 событий за все прогоны (lines=400, bytes≈14.9K,
  shifts=0, start=0; телепортов к EOF нет — было 2196 событий в раунде 1).
- Замеры (раунд 2): outline 0.52 с (parse 502 мс); редактор ~3.7 с с guard /
  Skipped(app) 8; набор 20 симв. ≈11 с (≈0.55 с/симв, латентность IME
  эмулятора), ANR нет; save 0.37 с UI / perf.editor.save 760 мс; PSS 125 МиБ /
  Java 30.8 (baseline 149–159/32–35). Скролл у границы окна: текст корректно
  кончается, тап у края окно не сдвигает (сдвиг только кареткой за границу) —
  известное ограничение до chunked-scroll polish (контур M37+).
- **Остаток до закрытия M36:** T-164 (guard-switch на предикат «строка >96
  КиБ» + fix флоу 90 back/hideKeyboard + снятие guard-шагов 40/90) → финальная
  верификация → doc-закрытие.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано (спайк T-155, ADR-0020) |
| 2026-11-14 | Раунд 1: AC-1 PASS, AC-2 FAIL (десинк координат — T-162), флоу 40/90 — T-163; гейт будет перезапущен |
| 2026-11-14 | Раунд 2: продукт зелёный (AC-1/AC-2 PASS, check-90 10/10, 1514 JVM, 100/0 connected); остаток — баг флоу 90 и guard-switch (T-164) |
| 2026-11-14 | Подготовлены E2E-артефакты гейта: флоу 90, пост-проверки check-90.sh, аддитивные правки run.sh (статус in-progress, прогон — tester) |
| 2026-11-14 | Финал: **16/16 PASS** (90_editor_large_typing вкл.; `.maestro/out/20261114-222449`); `check-90.sh` **10/10** (409237+21=409258 Б, маркер 1 на offset 19, префикс/хвост байт-в-байт, crash-буфер чист, ANR нет, процесс жив); guard-switch проверен вручную (large-edit.org — сразу редактор, 0 `large_file_warning`; longline.org 100 000 Б — диалог, «Отмена» → outline, sha256 файла прежний); гейт закрыт — статус `done` |
