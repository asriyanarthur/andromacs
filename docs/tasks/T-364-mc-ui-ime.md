# T-364: mc-UI — fake-курсоры, modeline, IME-адаптер mc-режима, VM

- **ID:** T-364
- **Статус:** `todo` (план 2026-12-10; старт — команда владельца
  2026-12-10 «приступай к реализации», порядок M85→M86; после T-363)
- **Milestone:** M85
- **Связь со спецификацией:** [S-064](../specs/S-064-multiple-cursors.md)
  FR-4…FR-7/FR-10, TC-5/TC-6; [ADR-0025](../adr/0025-multiple-cursors-fanout.md)
  п.3/5/6
- **Обоснование выбора движка:** `не применимо` — нативно/Kotlin (UI/VM);
  запись — существующий save-pipeline, Org-семантика не затрагивается
  (R-ENGINE).

## Контекст

`EditorScreen.kt`: `BasicTextField` ~L2703, `onValueChange` ~L2705–2743
(префикс-инъекция, эхо-защита `imeStaleSelection`, `submitText`/
`reportSelection`), блок-курсор `drawWithContent` ~L2769+, оконный текст
`EditorBuffer.windowText()/editableText()`; `EditorViewModel`: point/mark —
абсолютные LF-offset'ы (`MarkState` L169–176, `setMark` L1687, `movePoint`
L1585), undo — `EditHistory` (whole-buffer снапшоты). Ядро mc — T-362,
клавиши/реестр — T-363.

## Описание работы

1. VM: `MultiCursorState` в состоянии редактора; исполнение mc-команд
   (маркировка T-362, fan-out операций, классификация FR-7: fan-out/
   run-once/absorb/неклассифицированная→once; движения — только
   `C-f/b/n/p`, `M-f/b`, `C-a/e`, `M-<`/`M->` — run-once (ред. M-2 ревью);
   `M-w` — порядок буфера/пропуск без mark/снятие mark'ов, `M-y` — якорь
   point − длина последнего yank (ред. m-4)); lifecycle FR-6 (вход/выходы,
   save run-once, undo один снапшот на fan-out-команду, clamp курсоров;
   дрейф offset'ов после undo — ожидаемое поведение, ред. m-6);
   `M-w`-join через `\n` / `C-y` fan-out (дефолт §10 P-009).
2. UI-рендер: fake-курсоры/регионы — спаны в существующем `drawWithContent`
   (оконные координаты — маппинг T-157/T-158); modeline `mc:N` (N включает
   master); подсказки ошибок пакета (стиль S-059).
3. IME-адаптер mc-режима: перехват `onValueChange` до `submitText` —
   diff в координатах поля (окна) → перевод в абсолютные LF-offset'ы
   (маппинг T-157/T-158) → классификатор: операция в master (вставка
   символа/строки, удаление назад/вперёд, замена региона) → fan-out →
   поле из модели (`imeResyncTick`); неклассифицируемый diff
   (автокоррекция вне master, selectAll+набор, регион master с
   fake-курсорами) → фолбэк только master + подсказка, fake-курсоры
   переживают со сдвигом/clamp (S-064 FR-4, ред. M-4 ревью);
   composition — fan-out по коммиту; эхо-защита сохраняется; вне
   mc-режима поток не меняется. Оконный режим: fan-out через контроллер
   окна VM — границы edit-window/narrowing и якорь скролла
   пересчитываются после каждой fan-out-операции (ред. M-5 ревью).
4. Instrumented `EditorMultiCursorTest` (инъекция `KeyInput`, S-060 FR-11):
   сценарии S-064 §4, журнал, modeline, lifecycle; оконный/narrowed-кейс
   (расширение `EditorWindowedNarrowedTest` или новый класс).
5. Visual sanity (`scripts/visual-sanity.sh`): light/dark читаемость
   fake-курсоров/регионов.

## Acceptance criteria

- AC-1: TC-5 — классификация команд (движения по перечню FR-7, `M-<`
  run-once), M-w-join/без mark'ов, M-y-якорь, undo-один-шаг + дрейф
  курсоров, лимит (master в счёте), lifecycle-выходы, M-x toggle вне mc —
  no-op, классификатор IME-diff с фолбэком (unit `:app`).
- AC-2: TC-6 — сценарии §4 на эмуляторе через инъекцию: набор/Backspace/
  `C-j`/движения на всех курсорах; `C-SPC` multi-mark; `C-g` двухступенчатый;
  `RET`-выход без newline; журнал `command=mc/… source=…`.
- AC-3: оконный режим — курсоры вне окна получают правки; окно следует за
  master; после правки вне окна границы edit-window и якорь скролла
  корректны, байты вне правок сохранены (ред. M-5); narrowing —
  поиск/правки в доступной части.
- AC-4: вне mc-режима поведение редактора не изменилось (существующие
  instrumented-классы зелёные без правок ожиданий); эхо-защита жива.
- AC-5: visual light/dark — fake-курсоры/регионы читаемы; testTags сохранены.

## Definition of done

AC выполнены; unit + connected затронутых классов зелёные (R-INSTR);
visual sanity до коммита; docs обновлены; коммит Conventional; ревью
пакета — T-365. Круги/модель — в историю.

## Dogfood-чек-лист

Не применимо (продуктовый dogfood — гейт T-365, чек-лист P-009 §7).

## Необходимые тесты

- unit `:app`: `EditorViewModelMultiCursorTest` (классификация/lifecycle/undo);
- instrumented: `EditorMultiCursorTest` (новый), оконный/narrowed-кейс;
- существующие 6 классов редактора — регресс без правок ожиданий.

## Риски

- Эхо-гонки IME → вердикт T-361 (OQ-S064-2), деградация локализована;
  тесты на быстрый набор/автоповтор.
- Два писателя selection → в mc-режиме модель единственный писатель
  fan-out; поле переиздаётся из модели (ADR-0025 п.3).

## Зависимости

- От: T-362, T-363, вердикты T-361; на: T-365.

## Оценка сложности

L (2–3 дня)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/editor/EditorViewModel.kt`
- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/editor/EditorState.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/editor/EditorMultiCursorTest.kt` (новый)
- unit-тесты `:app`

## Точка возобновления

Создан 2026-12-10 (план). Старт — по команде владельца после T-363.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-10 | Создан по команде владельца «распиши задачи» (P-009 accepted) |
| 2026-12-10 | Контракт уточнён по ревью постановки S-064 (M-2/M-4/M-5/m-4/m-5/m-6): перечень движений, классификатор IME-diff с фолбэком, оконный контроллер VM, детали M-w/M-y, mc:N с master, дрейф после undo |
