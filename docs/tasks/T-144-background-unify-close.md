# T-144: S-025 — регресс, E2E, документы, закрытие M31

- **ID:** T-144
- **Статус:** `done` (2026-11-14 — гейт и E2E зелёные, документы
  синхронизированы, M31 закрыт; коммит — primary)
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

## Результаты проверки (2026-11-14, HEAD f8530a5 — отчёт tester)

- **AC-1** ✅ `scripts/check.sh` — SUCCESS: JVM-тесты **1300**, 0 failures
  (app 572, core/io 243, core/parser 218, core/editor 142, core/emacs 99,
  core/logging 26); Rust 19/19; lint 0 errors; `assembleDebug` OK.
- **AC-2** ✅ Maestro — **15/15 PASS** по продукту **без правок флоу**
  (артефакты `.maestro/out/20261114-143528`). Флоу 70/75/80 в первом прогоне
  упали с инфраструктурной ошибкой драйвера
  (`AndroidDriverTimeoutException`/`DeviceServerDied`); при повторе тех же трёх
  — PASS (падения не связаны с S-025).
- **AC-2 (кратность)** ✅ журнал флоу 80: после `ui.editor.save` — **ровно один**
  `perf.index.pass` (files=5 indexed=1 skipped=4), затем
  `perf.agenda.refresh_trigger source=subscription` — цель S-025 (×2 → ×1)
  достигнута на устройстве (ассерты Maestro на кратность не опираются).
- **AC-3** ✅ docs/05 (поток данных №5 — единый координатор), S-025 →
  `implemented`, STATE (блок M31 + «Итог»), BACKLOG (M31), CHANGELOG.
- **Честно (вне S-025):** connected-сьют — 5 хронических падений (Settings ×2,
  FolderSetup ×1, `OutlineScreenTest` ×2) на merged-дереве; к S-025 отношения
  не имеют, чинятся в M30/T-142 (раунд 2) — этой задачей не закрываются.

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
| 2026-11-14 | Tester: `check.sh` SUCCESS (JVM 1300/0 failures, Rust 19/19, lint 0, assembleDebug OK); Maestro 15/15 PASS без правок флоу; журнал 80 — один `perf.index.pass` на save (×2 → ×1) |
| 2026-11-14 | Документы: docs/05 (поток Index — единый `IndexCoordinator`), S-025 → `implemented`, STATE (M31 + «Итог»), BACKLOG (M31), CHANGELOG; статус задачи → `done`, M31 закрыт |
