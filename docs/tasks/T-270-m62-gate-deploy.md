# T-270: Финальный гейт M62 + деплой (S-047)

- **ID:** T-270
- **Статус:** `done` (2026-12-02)
- **Milestone / связь:** M62 / [S-047](../specs/S-047-emacs-cursor-keys.md) AC-1…AC-10
- **Движок:** не применимо (гейт)

## Цель

Гейт пакета S-047 (T-266…T-269), деплой APK в папку тестирования (R-DEPLOY),
обновление STATE/BACKLOG/CHANGELOG/реестра деплоев, перевод S-047 в
`implemented` (AC ожидает dogfood владельца).

## Файлы

- `docs/STATE.md`, `docs/BACKLOG.md`, `CHANGELOG.md` (≤3 строки),
  `docs/history/deployments.md`, шапка S-047, task-файлы T-266…T-270.
- код не меняется (фиксы гейта — отдельные task-файлы, R-TASK/R-E2E).

## Проверки (быстрый режим, docs/15 § «Режимы» п.5 — гейт пакета)

1. `scripts/check.sh` (JVM + lint + assembleDebug) — SUCCESS.
2. connected затронутых классов: `EditorScreenTest` (+ новые классы T-266…T-269).
3. Maestro точечно затронутые: `--only 00,90,97,102,103,104,106`
   (оконный редактор, M-x, find, replace, новый флоу клавиш).
4. check-90 (после сьюта, паттерн T-259) — если 90 прогонялся.
5. Visual sanity light+dark с IME (курсора-блок + KeyBar).
6. Деплой: сборка ПОСЛЕ коммита (чистое дерево) → cp → shasum → строка в
   реестр; путь/имя/размер в отчёте.
7. docs-lint — SUCCESS.

Полный регресс (все 40 флоу, полный connected) — только по запросу
владельца «проведи регресс» (docs/15 § «Режимы» п.5).

## AC

- AC-1: все проверки выше зелёные (или честный skip с причиной).
- AC-2: S-047 AC-1…AC-10 сверены письменно (каждый AC → где проверен).
- AC-3: деплой-строка в реестре; STATE/BACKLOG/CHANGELOG обновлены;
  S-047 `implemented`, AC ожидает dogfood.
- AC-4: RAM-отчёт: free % до/после; остановленное в конце блока перечислено.

## Запреты

- Не фальсифицировать успех проверок; при падении — root-cause + фикс-задача.
- Не выпускать release-сборку.

## История

| Дата | Что |
|---|---|
| 2026-12-01 | Создано (S-047 accepted) |
| 2026-12-02 | Гейт выполнен. check.sh SUCCESS; JVM 2225/0 (io 253, parser 409, editor 352, emacs 157, logging 27, git 12, app-debug 1015); connected EditorScreenTest+SettingsScreenTest 66/0; Maestro точечно 00,97,102,103,104,106,90 — 7/7 PASS (104 — после тест-онли фикса [T-271](T-271-gate-fix-flow104-seed.md): устаревшие dry-run counts против seed-набора M61, не регрессия S-047); check-90 FAIL=0 (PSS 197599 КБ); visual sanity light+dark с IME — блок читаем, KeyBar/faces целы. Деплой: артефакт `109be01` (итерация T-269), финальный пересбор после тест-онли коммита — см. реестр. Самопроверка S-047 AC-1…AC-10: AC-1 — EmacsKeysTest + instrumented keybar + Maestro 106 (цепочка M-</C-f/C-e + литерал z); AC-2 — instrumented hardware 6 тестов + приоритет replace; AC-3 — MovePointTest (буфер/undo/dirty) + C-g тесты; AC-4 — MovePointTest (сдвиг окна, M-</M->, narrowing) + Maestro 90; AC-5 — MovePointTest goal-серия; AC-6 — EmacsKeysTest insertedChar + instrumented multiChar/Ctrl+J; AC-7 — instrumented C-s/C-g + флоу 97/102/103 1:1; AC-8 — pixel-тесты + visual + тесты настройки; AC-9 — visual KeyBar + S-028-тесты в :app зелёные; AC-10 — MovePointTest журнал + check.sh. Круги: 1; qwen4-max (primary) |
