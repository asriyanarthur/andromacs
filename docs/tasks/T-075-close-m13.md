# T-075: Закрытие M13 (регресс, документация)

- **ID:** T-075
- **Статус:** `done`
- **Milestone:** M13
- **Связь со спецификацией:** S-013 (AC-5)

## Контекст

M13 (S-013) добавляет журнал событий и счётчики производительности. Нужно закрыть
milestone по правилам репозитория: регресс тестов, актуализация документов.

## Описание работы

1. Полный прогон: `./scripts/check.sh` — зафиксировать числа тестов и 0 failures.
2. `docs/11-performance.md` — раздел «Диагностика»: что меряем (список операций
   из T-074), порог «медленно» (500 мс), где смотреть (экран «Диагностика»,
   файл `diagnostics.log`).
3. `docs/05-architecture.md` — новый модуль `:core:logging` в списке модулей и
   роль `AppLog`.
4. `docs/DECISIONS.md` — строка про ADR-0013.
5. `docs/STATE.md` — статус M13, что сделано, что не проверено.
6. `docs/BACKLOG.md` — раздел M13, статусы T-072…T-075, итоговые числа тестов.
7. `CHANGELOG.md` — запись M13.
8. `docs/specs/S-013-…md` — статус `implemented` (с оговоркой, если
   instrumented-тесты UI не запускались).

## Acceptance criteria

- AC-1: все тесты зелёные (0 failures), числа зафиксированы в STATE/BACKLOG/CHANGELOG.
- AC-2: docs/11-performance.md, docs/05-architecture.md, DECISIONS, STATE, BACKLOG,
  CHANGELOG обновлены.
- AC-3: S-013 → `implemented` (или `accepted` с честной оговоркой).

## Definition of done

- AC выполнены; документы обновлены; сборка не сломана.
- Коммиты — Conventional Commits.

## Необходимые тесты

- Регресс: полный набор (`./scripts/check.sh`).

## Риски

- Нет Android SDK на машине → `:app`/Compose не компилируется; это фиксируется
  оговоркой, а не «зелёной» проверкой.

## Зависимости

- От: T-072, T-073, T-074. На: — .

## Оценка сложности

S (полдня)

## Затронутые файлы

- `docs/11-performance.md`, `docs/05-architecture.md`, `docs/DECISIONS.md`,
  `docs/STATE.md`, `docs/BACKLOG.md`, `docs/specs/S-013-…md`, `CHANGELOG.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-10 | Создано |
| 2026-11-10 | Выполнено: регресс `./scripts/check.sh` — SUCCESS (Android SDK 36 на машине), тесты **996** (io 219, parser 196, editor 92, emacs 99, logging 26, app 364 = 182 × 2 варианта сборки), 0 failures; `lint` и `assembleDebug` — SUCCESS. Документы: `docs/11-performance.md` (раздел «Диагностика»), `docs/05-architecture.md` (модуль `:core:logging`), DECISIONS (ADR-0013), STATE/BACKLOG/CHANGELOG; S-013 → implemented. Оговорка: instrumented-тесты UI не запускались (нужен эмулятор). |
