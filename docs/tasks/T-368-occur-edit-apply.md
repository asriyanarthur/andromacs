# T-368: occur-edit apply — cross-buffer/save-pipeline, конфликты, M-x/паритет

- **ID:** T-368
- **Статус:** `todo` (S-065 accepted 2026-12-10 «ок по постановке»;
  старт — команда владельца 2026-12-10 «приступай к реализации», порядок
  M85→M86; после T-367)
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
   файл не пишется; одна undo-запись на пакет — `C-/` возвращает все
   строки, ред. F-6 ревью); буфера нет → stale-токен (текущая ревизия
   файла != `sourceRevision` → Refused до guard, ред. F-2) → mirror bytes →
   line edits (apply-plan T-366) → `saveRepository.save` штатным
   fingerprint-CAS (без параметра ревизии: `sourceRevision` — токен
   stale-детекта, не параметр записи, ред. F-1); revision null и буфера
   нет → Refused «источник недоступен». Buffer-path — stale-токен:
   счётчик правок буфера (аддитивный счётчик VM и поле снапшота; растёт
   на любую правку, вкл. undo/redo) изменился со скана → Refused.
2. Конфликты (порядок: stale-токен → content guard → freshness mirror vs
   manifest/`SaveOutcome.Conflict`): любой отказ → отказ всего пакета,
   выход в read-only, правки отбрасываются с явным сообщением, снапшот
   пересканируется тем же запросом (источник недоступен — stale-снапшот),
   журнал (S-051, без диалога; ред. F-4); сообщение причины в UI
   (T-367 модель).
3. Успех apply: снапшот обновлён (тексты строк + spans перескан T-366 +
   метаданные: `sourceRevision` — новая ревизия из `SaveOutcome.Saved` /
   новое значение счётчика, stale-флаг, `sourceView`; ред. F-5 — второй
   цикл правок+apply без ложного stale), выход в read-only occur; журнал
   `ui.occur.edit_apply applied=N|refused=…`; abort —
   `ui.occur.edit_abort discarded=N`, источник не тронут.
4. Lifecycle FR-7: уход с экрана/смена буфера/новый occur → отброс правок;
   поворот — правки сохраняются (состояние в VM, T-367).
5. M-x: `occur-edit-mode`, `occur-cease-edit`, `occur-abort-edit`,
   `occur-mode-goto-occurrence` в `MxCommands.forOccur()`; команда вне
   своего режима — no-op + сообщение (ред. F-8); паритет-страж
   keymap↔registry (паттерн S-062, мутационный контроль; mode-зависимый
   `C-c C-c`: goto в read-only / cease в edit, ред. F-8).
6. Тесты: JVM (резолв цели/stale-токен/guard/lifecycle/журнал/метаданные/
   undo-пакет) + instrumented (apply в открытый редактор → буфер dirty +
   `C-/` отменяет пакет; apply в файл → одна запись, индекс обновлён;
   stale-отказ, вкл. сдвиг строк при дубликатах; состояние после отказа;
   повторный apply).

## Acceptance criteria

- AC-1: TC-4 — резолв цели (буфер/файл/недоступен), stale-токен (ревизия
  файла/счётчик правок буфера, вкл. сдвиг строк при дубликатах),
  all-or-nothing guard, lifecycle-отброс, журнал apply/abort; spans
  перескан; метаданные после успеха + повторный apply (ред. F-5).
- AC-2: источник — открытый редактор: apply правит буфер (dirty), файл не
  пишется; одна undo-запись на пакет — `C-/` в редакторе возвращает все
  строки (ред. F-6); сохранение редактора записывает правки
  (интеграционный тест).
- AC-3: источник — файл без редактора: одна запись save-pipeline (штатный
  fingerprint-CAS, без параметра ревизии), индекс/повестка обновлены;
  байты вне dirty-строк сохранены.
- AC-4: stale/изменённая строка → отказ всего пакета + журнал, без диалога
  и частичной записи (S-051); после отказа — read-only occur, правки
  отброшены с явным сообщением, перескан тем же запросом (источник
  недоступен — stale-снапшот) (ред. F-4).
- AC-5: M-x-команды в реестре/журнале, команда вне режима — no-op +
  сообщение; паритет-страж зелёный (mode-зависимый `C-c C-c`);
  save-pipeline контракты не изменены.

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
| 2026-12-10 | Контракт уточнён по ревью постановки S-065 (F-1/F-2/F-4/F-5/F-6/F-8): штатный fingerprint-CAS вместо «CAS по sourceRevision», stale-токен до guard, состояние после отказа, метаданные после успеха, undo-пакет, mode-зависимый паритет |
