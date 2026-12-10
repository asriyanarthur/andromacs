# T-368: occur-edit apply — cross-buffer/save-pipeline, конфликты, M-x/паритет

- **ID:** T-368
- **Статус:** `todo` (S-065 accepted 2026-12-10 «ок по постановке»; план
  2026-12-10; **старт реализации — по отдельной команде владельца**)
- **Milestone:** M86
- **Связь со спецификацией:** [S-065](../specs/S-065-occur-edit-mode.md)
  FR-1 (M-x)/FR-5/FR-6/FR-7, TC-4; [ADR-0026](../adr/0026-occur-edit-batch-apply.md)
  п.2/3/7; [ADR-0023](../adr/0023-engine-computes-app-writes.md)
- **Обоснование выбора движка:** `не применимо` — нативно/Kotlin; запись —
  существующий save-pipeline (CAS) или открытый буфер редактора;
  Rust-ядро не затрагивается (R-ENGINE).

## Контекст

Write-path: `core/io/src/main/java/com/example/andromacs/core/io/save/SavePipeline.kt`
(`SaveOutcome` Saved/Conflict/Error), SAF-адаптер
`app/src/main/java/com/example/andromacs/core/mirror/SafSavePipeline.kt`;
паттерн точечной записи — `MirrorPlanningRepository.setPlanning`
(`app/.../feature/planning/MirrorPlanningRepository.kt` L46–95: mirror
bytes → правка → `saveRepository.save`). Конфликт записи — поведение S-051
(refresh+журнал, без диалога; решение владельца 2026-12-10, M84).
`OccurSnapshot.sourceRevision == null` для dirty-редактора; источник может
быть открытым буфером (`BufferRegistry`, `BufferView.EDITOR/OUTLINE`).
Ядро/клавиши — T-366/T-367.

## Описание работы

1. Apply-репозиторий occur-edit (паттерн `MirrorPlanningRepository`):
   резолв цели в момент apply — открытый буфер редактора для `sourcePath` →
   additive cross-buffer entry point правки `EditorBuffer` (буфер dirty,
   файл не пишется); буфера нет → mirror bytes → line edits (apply-plan
   T-366) → `saveRepository.save` с CAS по `sourceRevision`; revision null
   и буфера нет → Refused «источник недоступен».
2. Конфликты: `SaveOutcome.Conflict`/content-guard Refused → отказ всего
   пакета, refresh снапшота + журнал (S-051, без диалога); сообщение причины
   в UI (T-367 модель).
3. Успех apply: снапшот обновлён (тексты строк + spans перескан T-366),
   выход в read-only occur; журнал `ui.occur.edit_apply applied=N|refused=…`;
   abort — `ui.occur.edit_abort discarded=N`, источник не тронут.
4. Lifecycle FR-7: уход с экрана/смена буфера/новый occur → отброс правок.
5. M-x: `occur-edit-mode`, `occur-cease-edit`, `occur-abort-edit`,
   `occur-mode-goto-occurrence` в `MxCommands.forOccur()`; паритет-страж
   keymap↔registry (паттерн S-062, мутационный контроль).
6. Тесты: JVM (резолв цели/guard/lifecycle/журнал) + instrumented
   (apply в открытый редактор → буфер dirty; apply в файл → одна запись,
   индекс обновлён; stale-отказ).

## Acceptance criteria

- AC-1: TC-4 — резолв цели (буфер/файл/недоступен), all-or-nothing guard,
  lifecycle-отброс, журнал apply/abort; spans перескан.
- AC-2: источник — открытый редактор: apply правит буфер (dirty), файл не
  пишется; сохранение редактора записывает правки (интеграционный тест).
- AC-3: источник — файл без редактора: одна запись save-pipeline (CAS),
  индекс/повестка обновлены; байты вне dirty-строк сохранены.
- AC-4: stale/изменённая строка → отказ всего пакета + refresh + журнал,
  без диалога и частичной записи (S-051).
- AC-5: M-x-команды в реестре/журнале, паритет-страж зелёный; save-pipeline
  контракты не изменены.

## Definition of done

AC выполнены; unit + connected затронутых классов (R-INSTR); docs обновлены;
коммит Conventional; ревью пакета — T-369. Круги/модель — в историю.

## Dogfood-чек-лист

Не применимо (продуктовый dogfood — T-369).

## Необходимые тесты

- unit `:app`: apply-репозиторий (фейки save/буферов), lifecycle, паритет;
- unit `:core:io` — регресс без правок (контракты не меняются);
- instrumented: `OccurScreenTest`-кейсы apply/отказ (с T-367).

## Риски

- Гонка «буфер закрыли/открыли между scan и apply» → резолв в момент apply,
  guard по содержимому цели, отказ с подсказкой.
- Dirty-редактор источника → apply только в буфер; файл не пишется (тест).
- Cross-buffer API задевает активный редактор → additive entry point,
  регресс существующих классов редактора.

## Зависимости

- От: T-366, T-367; на: T-369.

## Оценка сложности

M–L (1,5–2 дня)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/occur/…` (apply-репозиторий, новый)
- `app/src/main/java/com/example/andromacs/feature/editor/EditorViewModel.kt` (additive entry point)
- `app/src/main/java/com/example/andromacs/feature/buffer/BufferRegistry.kt` (резолв/обновление снапшота)
- `app/src/main/java/com/example/andromacs/feature/mx/MxCommands.kt`
- `app/src/main/java/com/example/andromacs/ui/AppRoot.kt` (wiring)
- тесты `:app` (unit + instrumented)

## Точка возобновления

Создан 2026-12-10 (план); S-065 accepted 2026-12-10. Старт — по команде владельца.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-10 | Создан по команде владельца «распиши задачи» (S-065 proposed) |
| 2026-12-10 | S-065 accepted («ок по постановке»); статус todo |
