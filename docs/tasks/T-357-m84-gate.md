# T-357: Гейт M84 (keymap повестки) — Maestro, перф, деплой, dogfood

- **ID:** T-357
- **Статус:** `todo`
- **Milestone / связь:** M84 (гейт) / [S-062](../specs/S-062-agenda-keymap-parity.md) AC-5
- **Движок (R-ENGINE):** `не применимо`

## Цель

Полный гейт фазы C + решение по occur-edit-mode (отдельная спека после M84).

## AC

- AC-1: check.sh, connected, Maestro 43/43 (включая флоу `s`/`d`), check-90.
- AC-2: замер `s`/`d` end-to-end — в реестре таймингов; бюджет как у `t`.
- AC-3: деплой + реестр + dogfood-чек-лист; решение по occur-edit зафиксировано.

## Проверки

```bash
. scripts/env.sh
./scripts/check.sh
scripts/connected-shard.sh
.maestro/run.sh --shard 1/2 & .maestro/run.sh --shard 2/2 & wait
```

## История

| Дата | Что |
|---|---|
| 2026-12-09 | Создано по S-062 (R-TASK). Круги: 0. |
