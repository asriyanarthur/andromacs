# T-354: Гейт M83 (буферные списки) — перф, visual, Maestro, деплой, dogfood

- **ID:** T-354
- **Статус:** `todo`
- **Milestone / связь:** M83 (гейт) / [S-061](../specs/S-061-buffer-lists.md) AC-5, AC-6
- **Движок (R-ENGINE):** `не применимо`

## Цель

Полный гейт фазы B: перф-базы не ухудшены, визуал и E2E зелёные, деплой с
чек-листом dogfood (смена семантики тапа — пункт обязателен).

## AC

- AC-1: замеры до/после (повестка 1413, outline 400k, скролл) — в реестре
  таймингов; бюджеты docs/11 соблюдены.
- AC-2: check.sh, connected (shard), Maestro 43/43 (shard), check-90 — зелёные.
- AC-3: visual sanity light/dark povestki/outline/clocktable; строковые курсоры
  удалены (поиск по коду).
- AC-4: деплой + реестр; dogfood-чек-лист владельцу (тап/двойной тап, регион,
  M-w, поиск, clocktable).

## Проверки

```bash
. scripts/env.sh
./scripts/check.sh
scripts/connected-shard.sh
.maestro/run.sh --shard 1/2 & .maestro/run.sh --shard 2/2 & wait
scripts/visual-sanity.sh
```

## История

| Дата | Что |
|---|---|
| 2026-12-09 | Создано по S-061 (R-TASK). Круги: 0. |
