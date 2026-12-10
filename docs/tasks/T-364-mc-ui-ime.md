# T-364: mc-UI — fake-курсоры, modeline, IME-адаптер mc-режима, VM

- **ID:** T-364
- **Статус:** `done` (реализация 2026-12-10, коммит `167d885`; независимое
  ревью пакета — T-365, паттерн T-362; dogfood — гейт T-365)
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

**T-364 реализован 2026-12-10** (1 круг): VM mc-блок (маркировка/fan-out/
M-w-join/M-y-якорь/undo-clamp/lifecycle/оконные границы), IME-адаптер
(diff-классификатор + composition-baseline + ctrl-коммиты ЙЦУКЕН + фолбэк
M-4), рендер fake-курсоров/регионов, modeline mc:N, реестр M-x + паритет
(остаток T-363 AC-2 закрыт этим же коммитом). Зелёное: JVM :app/:core:editor/
:core:keys, check.sh SUCCESS, connected 99/99 (10 новых mc + 89 регресса
без правок ожиданий), Maestro 00/50/97 PASS, visual light/dark читаемы.
Следующее: T-365 (независимое ревью пакета T-363/T-364 → гейт → деплой →
dogfood). Артефакты visual: `build/visual-sanity/mc-t364/`.

## Отчёт о реализации (2026-12-10)

- **VM (`EditorViewModel`)**: `mc: MultiCursorState?` + `mcMasterPoint`
  (авторитетный point, находка 3) + `mcLastYankLength` (якорь M-y) +
  `mcState: StateFlow<McUiState>` (fake-курсоры, point, подсказки-токен).
  Маркировка FR-1 через ядро T-362 (ошибки — подсказки); fan-out
  insert/newline/DEL/C-d/движения whitelist/SetMark/M-w-join/M-y;
  `mcImeEdit` валидирует операцию против master (вне master → фолбэк);
  `mcFallbackEdit` — одна правка модели + remap fake (clamp внутри
  диапазона) + подсказка; `applyMcEdit` — один снапшот undo,
  `shiftMcBoundaries` пересчитывает narrowing/edit-window по всем правкам
  (M-5), окно следует за master; lifecycle-выходы: resetMark (load/release),
  mxNarrowToSubtree/showWholeFile/applySessionNarrowing, экран (dispose);
  undo/redo — `clampMcToBuffer` (дрейф ожидаем, m-6).
- **Аддитивное ядро (`MultiCursorState`, амандмент контракта)**:
  `replaceLastYank` (M-y fan-out) + публичный `remapOffset` (фолбэк VM);
  тесты TC-1-класса дополнены (4 теста).
- **Экран (`EditorScreen`)**: `McBinding` (состояние+диспетчеры одним
  параметром, `null` — прежнее поведение); карта MC переключается
  SideEffect; `runEditorCommand`/`runMxCommand` — mc-диспетчеры (фан-out
  движения от point VM, маркировка, quit/toggle, DEL/C-d/C-j, M-w/C-y/M-y);
  IME-адаптер `onValueChange`: ctrl-коммиты окна модификаторов
  (`ModifierMachine`, вне mc потребляются только маркирующие — AC-4),
  RET-коммит → выход, composition-baseline (модель на baseline, fan-out по
  коммиту), diff → `mcImeEdit`, поле переиздаётся из модели; синк-эффект
  whole-file не перезаписывает композицию; модификатор после префикса не
  убивает префикс (находка 1); C-g/quit/edit-lines/M-w/set-mark схлопывают
  selection СИНХРОННО (находка 4); рендер fake-курсоров (блок цвета master)
  и регионов (цвет выделения поля) в `drawWithContent`, вне окна не
  рисуются; modeline `mc:N` (тег `editor-mc-modeline`); баннер подсказок
  (`editor-mc-hint`); isearch C-s/C-r в mc — absorb+подсказка (оба пути
  доставки).
- **Реестр (остаток T-363 AC-2)**: 8 записей EDITOR (`mc/*` +
  `multiple-cursors-mode`; mark-next/previous-lines — mxOnly); паритет
  keymap↔registry — `EditorKeymapParityTest` (полный перебор аккордов
  EDITOR/MC, whitelist движений/фундаментальных, мутационный контроль в
  обе стороны); registry↔dispatcher — `MxCommandsTest.editorDispatchers`.
- **Журнал**: существующий `ui.editor.emacs_key command=<имя> source=…`
  (T-363 «без новых форматов»: имя события прежнее, имена команд mc/… —
  в атрибуте; формулировка FR-8 `ui.editor.key` прочитана как формат
  атрибутов, нового события не вводилось).
- **Тесты**: `McImeDiffTest` (16), `EditorViewModelMultiCursorTest` (24),
  `EditorViewModelMcLargeBufferTest` (1, байты вне правок точно),
  `EditorKeymapParityTest` (6), `MultiCursorStateTest` +4; instrumented
  `EditorMultiCursorTest` (8) + `EditorMultiCursorWindowedTest` (2).
- **Прогоны**: JVM :app 1416/0, :core:editor 420/0, :core:keys 44/0;
  check.sh SUCCESS; connected 99/99 за 2 м 07 с
  (8 классов редактора); Maestro 00/50/97 PASS; visual light/dark —
  fake-курсор/регион читаемы, `mc:2` в строке статуса над клавиатурой.
- **Круги: 1** (правки ожиданий тестов в том же круге: арифметика remap
  и transient-mark для C-j по региону — дефектов реализации не найдено;
  JVM-проба подтвердила корректность кода). Модель: primary (qwen4-max).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-10 | Создан по команде владельца «распиши задачи» (P-009 accepted) |
| 2026-12-10 | Контракт уточнён по ревью постановки S-064 (M-2/M-4/M-5/m-4/m-5/m-6): перечень движений, классификатор IME-diff с фолбэком, оконный контроллер VM, детали M-w/M-y, mc:N с master, дрейф после undo |
| 2026-12-10 | Реализован (`167d885`, 1 круг): VM mc-блок, IME-адаптер, рендер, modeline, реестр+паритет (AC-2 T-363), тесты JVM/connected/visual зелёные. Аддитивное ядро replaceLastYank/remapOffset — амандмент контракта. Круги: 1. Модель: primary (qwen4-max) |
