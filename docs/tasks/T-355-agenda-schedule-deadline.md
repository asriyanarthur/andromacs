# T-355: Повестка — `s`/`d` (SCHEDULED/DEADLINE) через save-pipeline

- **ID:** T-355
- **Статус:** `todo`
- **Milestone / связь:** M84 / [S-062](../specs/S-062-agenda-keymap-parity.md) FR-1, FR-3, FR-5
- **Движок (R-ENGINE):** `нативно` (планирование — модель v1; запись — save-pipeline)

## Цель

Клавиши `s`/`d` планируют строку под point через существующий date-picker и
save-pipeline; текст буфера повестки напрямую не меняется.

## Файлы

- `app/.../feature/agenda/AgendaViewModel.kt`, `AgendaScreen.kt` (keymap);
- date-picker редактора (переиспользовать, не менять);
- тесты: JVM VM (read-only-инвариант, конфликт, отмена) + instrumented;
- запрещено: save-pipeline, протокол S-016, движковые строки (no-op).

## AC

- AC-1 (TC-1): `s`/`d` пишут timestamp в файл; конфликт — диалог; отмена — no-op.
- AC-2 (TC-2): read-only-инвариант буфера (текст до пересборки идентичен).
- AC-3: строки без startLine — no-op + журнал; затронутые тесты зелёные.

## Проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<затронутые>
```

## История

| Дата | Что |
|---|---|
| 2026-12-09 | Создано по S-062 (R-TASK). Круги: 0. |
