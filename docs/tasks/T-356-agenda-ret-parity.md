# T-356: Повестка — RET-варианты и паритет keymap ↔ M-x

- **ID:** T-356
- **Статус:** `todo`
- **Milestone / связь:** M84 / [S-062](../specs/S-062-agenda-keymap-parity.md) FR-2, FR-4
- **Движок (R-ENGINE):** `нативно`

## Цель

`C-u RET` открывает строку с сужением; каждая команда клавиатуры повестки имеет
запись M-x с тем же именем и наоборот; журнал одинаков для обоих путей.

## Файлы

- `app/.../feature/agenda/AgendaScreen.kt` (keymap), реестр M-x повестки (S-049);
- тесты: unit паритета множеств команд + instrumented C-u RET;
- запрещено: имена команд вне реестра S-049, журнал ui.agenda.key.

## AC

- AC-1 (TC-3): множества команд keymap↔реестр совпадают (кроме явно «только M-x»).
- AC-2: C-u RET открывает с сужением; RET — как раньше.
- AC-3: журнал `ui.agenda.key command=<имя>` для клавиши и M-x идентичен.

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
