# T-318: Маршрутизация моделей и правила экономии флоу (укороченная форма)

- **ID:** T-318
- **Статус:** done
- **Milestone / связь:** сопровождение процесса (решение владельца 2026-12-07; продолжение T-296)
- **Движок:** не применимо (процесс/конфиг, app-код не меняется)

## Цель

Оформить решение владельца 2026-12-07: glm-5.3 — primary-исполнитель,
qwen4-max — спеки/независимое ревью/эскалация, deepseek-v4.1-flash —
разведка/рутина; kimi исключён, glm-5.4 не берём (без скидки в Go).
Добавить в канон правила экономии и делегирования.

## Файлы

- `docs/15-agent-workflow.md` — новые R-DELEG/R-ESC/R-VARIANT/R-CTX/R-PRE-REV;
  ред. R-MODEL (счётчики в отчёте пакета) и R-PARALLEL (ссылка на R-DELEG).
- `.opencode/opencode.jsonc` — default glm-5.3; explore/general — flash, steps 12.
- `.opencode/agents/reviewer.md` — ревьюер qwen4-max#high, read-only.
- `docs/STATE.md`, `CHANGELOG.md`, `docs/history/process-notes.md`.
- Запрещено к правке: app/core-код, остальные правила docs/15.

## AC

- AC-1: docs/15 содержит R-DELEG, R-ESC, R-VARIANT, R-CTX, R-PRE-REV;
  R-MODEL требует счётчики делегаций/эскалаций/находок ревью в отчёте пакета.
- AC-2: `.opencode/opencode.jsonc`: model — glm-5.3; explore/general —
  deepseek-v4.1-flash (`#low`/`#high`), steps 12; reviewer — qwen4-max#high,
  правки только `docs/reviews/**`.
- AC-3: kimi в конфиге и каноне не используется; glm-5.4 не используется.
- AC-4: docs-lint зелёный; конфиг — валидный JSON.

## Проверки

- `./scripts/docs-lint.sh`; JSON.parse конфига (node).
- НЕ запускать: сборку/тесты/Maestro (app-код не меняется).

## Dogfood

- Не применимо (процессная задача без деплоя).

## Запреты

- Не менять app/core-код и wire-контракты; не менять правила docs/15 вне
  списка AC-1; не использовать kimi/glm-5.4.

## История

| Дата | Что |
|---|---|
| 2026-12-07 | Создано и выполнено по запросу владельца («оформи»). Круги: 1; qwen4-max (основная сессия). Решение владельца: glm-5.3 — primary (скидка в Go), qwen4-max — спеки/ревью/эскалация, deepseek-v4.1-flash — разведка/рутина; kimi убран; glm-5.4 без скидки — не берём. |