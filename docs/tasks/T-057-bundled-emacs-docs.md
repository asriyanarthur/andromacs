# T-057: ADR-0012 accepted, спека S-010 и декомпозиция

- **ID:** T-057
- **Статус:** `done`
- **Milestone:** M10
- **Связь со спецификацией:** S-010, ADR-0012

## Контекст

ADR-0012 («встроить бинарник Emacs в APK») был `proposed`. По правилам SDD
крупная функциональность требует accepted-спеки и декомпозиции до реализации.
Источник бинарника (Termux vs NDK), состав lisp и юридический пакет были
открытыми вопросами.

## Описание работы

- Перевести ADR-0012 в `accepted`, добавить раздел «Amendments» с фактическим
  решением (Termux `emacs` 31.1-3, замыкание `.so`, `$ORIGIN`, zip-asset,
  ABI-split, размеры, GPLv3).
- Строка в DECISIONS.md; OQ-001 — решён (внешняя команда остаётся override).
- Создать спеку S-010 (FR/AC/TC) и задачи T-058…T-061, строки в BACKLOG.

## Acceptance criteria

- AC-1: ADR-0012 — `accepted`, «Amendments» фиксирует источник/версию/лицензию.
- AC-2: DECISIONS и OQ-001 обновлены согласованно с ADR.
- AC-3: S-010 существует, содержит FR-1…FR-11, AC-1…AC-8, TC-1…TC-6.
- AC-4: T-058…T-061 созданы, BACKLOG содержит M10-таблицу.

## Definition of done

- AC выполнены; сборка не ломается; STATE/BACKLOG/CHANGELOG обновлены в том же
  коммите (docs-коммит).

## Необходимые тесты

- Не требуются (документация).

## Риски

- Расхождение спеки и реализации → AC сверяются по факту в T-061.

## Зависимости

- От: ADR-0012 (proposed). На: T-058…T-061.

## Оценка сложности

S

## Затронутые файлы

- `docs/adr/0012-bundle-emacs-binary.md`, `docs/DECISIONS.md`,
  `docs/OPEN-QUESTIONS.md`, `docs/specs/S-010-bundled-emacs-engine.md`,
  `docs/tasks/T-05{7,8,9}*.md`, `docs/tasks/T-06{0,1}*.md`, `docs/BACKLOG.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано; выполнено в M10 (см. STATE/CHANGELOG) |
