# T-147: S-026 — регресс, E2E 15/15, документы, закрытие M32

- **ID:** T-147
- **Статус:** `done`
- **Milestone:** M32
- **Связь со спецификацией:** [S-026](../specs/S-026-typed-navigation-stack.md)
  — AC-1, AC-5; FR-7
- **Обоснование выбора движка (ADR-0017 §4):** не применимо; Emacs не участвует.

## Контекст

Миграция (T-145/T-146) завершена; нужна независимая верификация «поведение не
изменилось» и закрытие майлстоуна.

## Описание работы

1. Tester: `scripts/check.sh` — SUCCESS; полный Maestro на эмуляторе arm64 —
   **15/15 PASS без правок `.maestro/*.yaml`**; при падении — лог шага и
   root-cause (фикс — отдельным заходом в T-146, не правкой флоу).
2. Executor: docs/10-ui-flows.md (навигация — стек), docs/05-architecture.md
   (раздел DI/навигации), STATE/BACKLOG/CHANGELOG по правилу 7; S-026 →
   `implemented`; ADR-0019 без изменений; этот файл → `done`.

## Acceptance criteria

- AC-1: E2E 15/15 PASS, флоу не правились.
- AC-2: check.sh SUCCESS (тестов не меньше, чем до M32).
- AC-3: docs/10, docs/05 обновлены; STATE/BACKLOG/CHANGELOG синхронизированы;
  S-026 `implemented`.

## Definition of done

- AC выполнены; коммит — primary после ревью.

## Результаты (2026-11-14)

- **AC-1 — выполнен:** полный Maestro на эмуляторе arm64 — **15/15 PASS без
  правок `.maestro/*.yaml`** (артефакты `.maestro/out/20261114-160301`);
  `OutlineScreenTest` 16/16 (system-back тест переведён на
  `NavigationBackHandler` — код, не флоу).
- **AC-2 — выполнен:** `scripts/check.sh` — **SUCCESS**: JVM-тесты **1370**,
  0 failures, 0 skipped (app 642 = 321 × 2 варианта, io 243, parser 218,
  editor 142, emacs 99, logging 26) — больше, чем до M32; Rust 19/19; lint
  0 errors; `assembleDebug` OK. Connected-сьют: 97 тестов, 0 failures,
  1 skipped (штатный assume `RustParserInstrumentedTest`).
- **AC-3 — выполнен:** обновлены `docs/10-ui-flows.md` (переходы через стек,
  приоритет «Назад»), `docs/05-architecture.md` (навигация/DI), `docs/STATE.md`,
  `docs/BACKLOG.md`, `CHANGELOG.md`; S-026 → `implemented`.
- **Сделано в T-145/T-146:** `Screen` (12 целей) / `NavState` (+`Saver`) /
  `BackRouting` (31 JVM-тест матрицы §8), `NavTransitions.openAgenda`
  (+8 тестов, push вместо `replaceAll`), `MainActivity` 572 → 84 строки,
  корневая композиция — `ui/AppRoot.kt`, единственный `NavigationBackHandler` +
  `ScreenBackGuard`; удалены `LocalDrawerOpen`, распределённые `BackHandler`
  экранов и мёртвый `DrawerBackPolicy`; root-swap с dedup (`[Files, Agenda]` +
  «папка вылечилась» → `[Agenda]`); ключи ViewModel и события `nav.*`/`ui.*.back`
  сохранены.
- **Документированное отклонение (T-146):** редкий edge «папка вылечилась, пока
  открыта повестка с экрана файлов» — «Назад» ведёт на повестку-корень вместо
  «Файлы»; матрицей §8 и E2E-флоу не покрыт.

## Необходимые тесты

- Прогон tester'ом; новых тестов нет.

## Риски

- Флоу 10/20 ассертят на `nav.*`-событиях — семантика должна сохраниться
  (T-074) → митигация: FR-6, при расхождении — правка кода, не флоу.

## Зависимости

- От: T-146; на: T-148 (S-027).

## Оценка сложности

S

## Затронутые файлы

- `docs/10-ui-flows.md`, `docs/05-architecture.md`, `docs/STATE.md`,
  `docs/BACKLOG.md`, `CHANGELOG.md`,
  `docs/specs/S-026-typed-navigation-stack.md`, этот файл

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано |
| 2026-11-14 | Гейт закрытия: E2E 15/15 без правок флоу, `check.sh` SUCCESS (1370 JVM, 0 failures), документы обновлены, S-026 → `implemented`; статус → `done` |
