# T-258: org-clocktable — метод моста clock/table + буфер *Clocktable* (M59)

- **ID:** T-258
- **Статус:** `todo`
- **Milestone / связь:** M59 / S-045 FR-C1/FR-C2 (S-043 FR-11, пункт 11);
  amend S-009 FR-3/OQ-014, S-011 (+метод), S-038 (+команда), S-041 (буфер)
- **Исполнитель:** executor-pro (L: мост + selftest + UI-буфер, R-MODEL)
- **Движок:** `Emacs-sidecar` — org-clocktable вне модели v1 («хвост»,
  ADR-0017 §4, R-ENGINE); read-only метод, провод S-008 v1 не меняется.

## Цель

M-x `org-clocktable` → диалог scope (текущий файл / все файлы зеркала) +
block (сегодня / эта неделя) → буфер `*Clocktable*` (read-only) с
ASCII-таблицей org-clocktable. Без движка — честное сообщение.

## Файлы

- `app/src/main/assets/emacs/andromacs-bridge.el` — метод `clock/table`
  (params: scope path|"all", block today|thisweek, опц. step day):
  org-clocktable read-only (require org-clock лениво; stale-buffer
  паттерн T-245; path-validation S-008); ответ {table, truncated};
  byte-budget 60000; версия моста 6→7 (+docstring). Пустые CLOCK →
  пустая таблица/нули (org-семантика), битый scope → invalid-params.
- `emacs/tests/andromacs-bridge-self-test.el` + фикстуры
  `emacs/tests/fixtures/clock-*.org` (bridge-only, НЕ в test-fixtures/org):
  паритет с прямым org-clocktable, scope/block, бюджет, версия 7,
  пустые данные.
- Клиент движка (`core/emacs` EmacsEngine/клиент + app-репозиторий по
  образцу agenda/query): метод clockTable, perf.emacs.call clock/table.
- UI: диалог scope/block (`clocktable-scope-file`/`-all`,
  `clocktable-block-today`/`-week`, `clocktable-run`); буфер
  `*Clocktable*` — read-only текст в буфер-модели S-041 (MRU/kill/switch,
  паттерн *Occur*), AppMono, горизонтальный скролл; ошибки движка —
  сообщение (паттерн T-055); без движка — сообщение до запроса.
- `MxCommands.kt` — org-clocktable (agenda/outline/editor).
- НОВЫЙ флоу `.maestro/105_clocktable.yaml` (движок включён, фикстура с
  CLOCK) — одноразовый прогон автором ОБЯЗАТЕЛЕН (`--only 00,86,105`),
  трассировка R-TRACE.
- Запрещено: провод-протокол/лимиты других методов, save-pipeline,
  ClockEngine (clock-in/out) не менять; вставка таблицы в файл — не v1.

## AC

- AC-1: clock/table строит таблицу на фикстурах (паритет с
  org-clocktable), scope/block работают, selftest зелёный (×2),
  версия моста 7, protocolVersion "1".
- AC-2: M-x → диалог → буфер *Clocktable* с ASCII-таблицей; буфер в
  buffer-модели (switch/kill); без движка — сообщение; ошибки движка —
  сообщение.
- AC-3: JVM клиент/VM зелёные; instrumented точечно; флоу 105 PASS
  (прогон автором); visual sanity; перф cold/warm зафиксирован
  (docs/11 § «Долг» при >100 мс — через primary).

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :core:emacs:test :app:testDebugUnitTest
ANDROID_HOME="$HOME/Library/Android/sdk" ./scripts/emacs-bridge-selftest.sh --serial emulator-5554
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,86,105 --keep-emulator
```

(Selftest требует установленный APK + данные движка: при отсутствии —
run.sh --only 00,86, затем selftest; testing-flaky п.15.) Эмулятор
тёплый, не гасить. Замедления — фиксировать, не оптимизировать.

## Запреты

- Не коммитить; STATE/BACKLOG/CHANGELOG/docs/11 — primary; демоны не гасить.
- В отчёте: memory_pressure -Q (free %).

## Зависимости

- От: M58 (очередь milestone). На: финальный гейт пакета S-043.

## История

| Дата | Что |
|---|---|
| 2026-11-24 | Создано (primary): S-045 accepted |
