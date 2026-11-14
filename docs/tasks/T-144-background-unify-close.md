# T-144: S-025 — регресс, E2E, документы, закрытие M31

- **ID:** T-144
- **Статус:** `todo`
- **Milestone:** M31
- **Связь со спецификацией:** [S-025](../specs/S-025-unified-index-pipeline.md)
  — AC-4…AC-6
- **Обоснование выбора движка (ADR-0017 §4):** не применимо; Emacs не участвует.

## Контекст

T-143 ввёл `IndexCoordinator`/`StatusStore<T>`. Нужна независимая верификация и
закрытие майлстоуна.

## Описание работы

1. Tester: `scripts/check.sh` — SUCCESS; E2E на эмуляторе arm64 — флоу
   80/75/70/20/10 PASS **без правок флоу**; в журнале 80-го — один
   `perf.index.pass` на save (было ×2).
2. Executor: docs/05-architecture.md — поток «Index» (единый координатор);
   STATUS/BACKLOG/CHANGELOG по правилу 7; S-025 → `implemented`; этот файл →
   `done`.

## Acceptance criteria

- AC-1: check.sh SUCCESS (число тестов не уменьшилось).
- AC-2: E2E 80/75/70/20/10 PASS без правок `.maestro/*.yaml`.
- AC-3: docs/05 обновлён; S-025 `implemented`; STATE/BACKLOG/CHANGELOG синхронизированы.

## Definition of done

- AC выполнены; коммит — primary после ревью (или по его явному поручению).

## Необходимые тесты

- Прогон tester'ом (check.sh + E2E); новых тестов нет.

## Риски

- Флоу 10/20 ассертят на событиях журнала — при изменении кратности
  `perf.index.pass` возможен чувствительный ассерт → митигация: сначала читать
  лог упавшего шага (docs/15), правка флоу — только через primary.

## Зависимости

- От: T-143; на: S-026 (M32), S-027 (M33).

## Оценка сложности

S

## Затронутые файлы

- `docs/05-architecture.md`, `docs/STATE.md`, `docs/BACKLOG.md`, `CHANGELOG.md`,
  `docs/specs/S-025-unified-index-pipeline.md`, этот файл

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано |
