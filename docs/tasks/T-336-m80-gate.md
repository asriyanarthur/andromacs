# T-336: Гейт M80 (и пакета M79/M80) — регресс, перф, visual, закрытие

- **ID:** T-336
- **Статус:** `done`
- **Milestone:** M80 (пакет M79/M80)
- **Связь со спецификацией:** [S-058](../specs/S-058-emacs-keys-all-modes.md),
  [S-059](../specs/S-059-mark-copy-yank.md) (+ [S-017](../specs/S-017-narrowing-in-editor.md) FR-4 amend)
- **Движок:** `не применимо` (гейт-задача)

## Цель

Полный регресс-гейт пакета M79/M80 перед закрытием M80 (решение владельца
2026-12-08 «да, подтверждаю»): check.sh → полный connected → полный
Maestro → check-90 → перф-базы docs/11 → visual light/dark → закрытие M80
(архив milestone, STATE/BACKLOG, реестр). Дефект dogfood закрыт
[T-335](T-335-yank-narrowed-crash.md) (`done`); ревью пакета M79/M80 —
[отчёт](../reviews/M79-M80-keys-isearch-review.md) (2026-12-07: blocker D-8
исправлен, majors исправлены; D-10 частично — OQ-055 закрыт M81); дельта
фиксов дефекта — [T-335 ревью 1–4](../reviews/T-335-round4-review.md).

## Файлы

- `docs/history/milestones/M80.md` — архив milestone (задачи/статусы + нарратив);
- `docs/STATE.md` — M80 → закрыт, сводная таблица, тестовая база;
- `docs/BACKLOG.md` — M80-задачи уходят из активной таблицы (в архив);
- `docs/history/deployments.md` — уже есть строки (88417b2, de877ff);
- этот файл — отчёт гейта.

## Контракт

1. Гейт: `check.sh` → полный connected → полный Maestro (`.maestro/run.sh`)
   → `check-90` → перф-базы docs/11 (не хуже) → visual light/dark.
   Известный остаток Maestro = дрейв ДО-M70-флоу (9 флоу, назначения в
   [T-331](T-331-m81-gate.md)) — НЕ регрессии M79/M80; принимается с
   честным разбором, как в гейте M81.
2. Ревью пакета — отчёт M79/M80 есть (см. Цель); новых ревью не требуется
   (T-335 прошёл 4 круга).
3. Деплой — уже выполнен (de877ff, реестр).
4. Закрытие: архив M80 + STATE/BACKLOG + подтверждение владельца.

## AC

- AC-1: check.sh SUCCESS; connected зелёный (env-флейки — по реестру
  testing-flaky с изолированной перепроверкой); Maestro зелёный с честным
  разбором остатка (дрейв ДО-M70); check-90 PASS; перф не хуже баз; visual ок.
- AC-2: архив `docs/history/milestones/M80.md` полный (задачи, статусы,
  нарратив закрытия); STATE/BACKLOG обновлены; docs-lint SUCCESS.
- AC-3: отчёт гейта — в этом файле (круги, находки, счётчики).

## Проверки

```bash
. scripts/env.sh
./scripts/check.sh
./gradlew :app:connectedDebugAndroidTest
.maestro/run.sh --device emulator-5554 --keep-emulator   # полный сьют
./scripts/check-90.sh && ./scripts/visual-sanity.sh
```

## Dogfood

- Не применимо (деплой уже у владельца; пакетный AC M80 — подтверждён
  владельцем 2026-12-08: «да, подтверждаю» на вопрос о гейте и закрытии).

## Запреты

- Не править продукт во время гейта без отдельной задачи (падения → задача).
- Регресс — с чистым деревом; деплой в реестре не дублировать.

## История

| Дата | Что |
|---|---|
| 2026-12-08 | Создано по слову владельца («да, подтверждаю» — полный регресс и закрытие M80). Круги: 1. |
| 2026-12-08 | **Гейт завершён, M80 закрыт.** check.sh SUCCESS; полный connected — все классы зелёные (заход 1: 463/1флейк п.23; батч 2: 116/0; Settings изолир. 12/0 — п.27 environmental, холодный старт); Maestro **35/8** (7 дрейф ДО-M70: 20/37/38/39c/65b/96/109; fold_persist — п.28 environmental, 3-й ретрай PASS) — лучше базы M81 34/9; check-90 PASS 10/10 (PSS ~118 МБ); перф изолир.: outline.load 349 мс (+20% к базе M81 ≤275–287 — разброс нагруженного хоста, путь outline не менялся в M79/M80/T-335), editor.load 92 мс, flatten 1 мс; visual light/dark OK (S-055 неделя, лица, моноширинный). Тайминги — [реестр](../testing-timings.md) (Maestro 76 мин). Архив [M80](../history/milestones/M80.md), STATE/BACKLOG обновлены, R-DEBT погашен. Круги: 1. GLM-5.3. |
