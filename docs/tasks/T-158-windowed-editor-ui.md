# T-158: UI — BasicTextField в окне (EditorContent)

- **ID:** T-158
- **Статус:** `done` (2026-11-14 — окно в `EditorContent`: текст поля =
  `windowText`, сдвиг чанками с пиксельной коррекцией, selection в absolute,
  T-136/keybar/DatePicker через absolute↔local; ниже порога путь байт-в-байт
  прежний. Инстрементальные AC-1…AC-3 проверены гейтом T-161 — финал зелёный;
  десинк координат раунда 1 исправлен T-162)
- **Milestone:** M36
- **Связь со спецификацией:** [S-029](../specs/S-029-windowed-editor.md) FR-2…
  FR-7; [ADR-0020](../adr/0020-windowed-editor.md) §1/§4/§8; детали — T-155 §6
- **Обоснование выбора движка (ADR-0017 §4):** нативно — UI редактора; Emacs
  не участвует.

## Контекст

Для документов >150 КиБ поле должно показывать `buffer.windowText(editWindow)`
вместо всего текста; скролл/каретка управляют окном (сдвиг чанками,
пиксельный offset по `TextLayoutResult`, отложенный сдвиг при
`TextFieldValue.composition != null`). T-136-тап, Shift+swipe, DatePicker и
стрелки keybar (S-024) переводятся в absolute-координаты. Ниже порога — путь
без изменений.

## Описание работы

По T-155 §6 (T-158): `EditorScreen.kt` (+ возможно новый
`WindowedEditorField.kt`): оконный режим по `serializedSize > 150 КиБ`;
контейнер со скроллом окна; сдвиг у границ с пересчётом пиксельного offset;
сохранить bring-into-view/FR-E11; selection не теряется при сдвиге;
инструменты T-136/keybar/DatePicker — через absolute↔local слой (T-157).

## Acceptance criteria (из T-155 §6)

- AC-1: набор ≥20 символов в начале/середине/конце окна без ANR (эмулятор —
  гейт T-161).
- AC-2: сдвиг окна не теряет курсор/выделение (instrumented).
- AC-3: тап/DatePicker/keybar работают на границе окна.
- AC-4: autofill-посылка ≤ размера окна (метрика T-160).
- AC-5: файлы ≤150 КиБ — поведение прежнее (E2E 50/80 без правок).

## Definition of done

- AC выполнены (проверка — целевые unit/instrumented + compile; полный гейт —
  T-161); обновлён только этот файл; коммит — primary.

## Необходимые тесты

- `EditorScreenTest` (+оконные кейсы), unit-тесты offset-перевода.

## Риски

- IME-composing сбрасывается при сдвиге → отложенный сдвиг + чанк ≥ нескольких
  экранов (ADR-0020); offset-баги — основная зона регрессий (T-155 §8.3) →
  тесты границ обязательны.

## Зависимости

- От: T-156, T-157; на: T-159, T-161.

## Оценка сложности

L

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`
  (+ новый `WindowedEditorField.kt` при выделении), `EditorScreenTest.kt`

## Запреты

- НЕ менять контракты `EditorBuffer`/`EditHistory` (T-156); НЕ трогать
  save-pipeline; НЕ запускать check.sh/Maestro/connected (гейт — T-161);
  НЕ коммитить; docs — только свой task-файл.

## Отчёт о реализации (2026-11-14)

- `EditorContent` показывает `windowText(editWindow)`, если VM отдала окно
  (`EditorWindowState.window != null`, т.е. >150 КиБ); иначе — прежний
  whole-file/narrowed текст без изменений.
- Правка поля уходит в `onWindowTextChanged(window, text)`; `TextFieldValue.text`
  остаётся локальным.
- selection/cursor хранятся в **absolute** offset'ах и пересчитываются в
  локальные при смене окна — сдвиг окна не теряет курсор/выделение (AC-2,
  инстрементально — T-161).
- Непрерывность скролла: `verticalScroll` остаётся; top-строка вьюпорта
  сообщается VM (`onWindowScrolledToLine`), окно двигается чанками; после смены
  окна скролл корректируется на `deltaLines × lineHeight`, сохраняя absolute-top.
- IME-composing (фактическая реализация): guard по
  `TextFieldValue.composition != null` в оконном режиме. Пока композиция
  активна: (а) внешняя перепись `TextFieldValue` (смена окна/`selectionRequest`/
  undo) и (б) пиксельная коррекция `scrollState` — ОТКЛАДЫВАЮТСЯ
  (`pendingWindowSync`); также откладываются VM-уведомления о курсоре
  (`onSelectionChanged`) и скролле (`onWindowScrolledToLine`), которые могли бы
  сдвинуть окно под композицией, — они паркуются в `pendingSelectionReport`/
  `pendingScrollLine`. При завершении композиции (ключ эффекта —
  `fieldValue.composition == null`) отложенная перепись + коррекция скролла +
  флаш уведомлений применяются одним прогоном. `onValueChange` по-прежнему
  выставляет `fieldValue = value` немедленно (композиция живёт в value);
  ниже порога guard не действует.
- Инструменты: тап T-136 и DatePicker работают в локальных offset'ах, окно
  запоминается в `PendingDatePick` (сдвиг инвалидирует выбор); Shift+swipe и
  стрелки keybar — локальные визуальные строки, absolute-selection репортится в VM.
- Новый `EditorWindowDocument.kt` — адаптер `WindowDocument` к `EditorBuffer`.

### AC

- AC-1…AC-3 (набор/сдвиг/границы) — инстрементальные, **не запускались** (нет
  устройства): добавлены `windowedFieldShowsOnlyTheWindowText`,
  `belowThresholdDocumentKeepsTheWholeFileField` в `EditorScreenTest` (compile
  проверен). Полный прогон — T-161.
- AC-4 (autofill payload ≤ окна) — следует из `windowText`-поля; метрика T-160.
- AC-5 — ниже порога кодовая ветка прежняя; существующие E2E 50/80 не менялись.

### Риски/остаточное

- Маппинг скролл→строки использует высоту моноширинной строки (без учёта переноса
  длинных строк); при wrap возможен неточный сдвиг — проверка/калибровка на
  эмуляторе в T-161.
- Continuous-scroll коррекция проверена только логикой/компиляцией; визуальная
  проверка — T-161.
- **Composing-guard проверяется вручную на гейте T-161:** русская раскладка
  Gboard (composing активен), печать/скролл у нижней границы окна — композиция
  должна доживать до коммита, окно/скролл сдвигаются после коммита.
  Robolectric-Compose в проекте нет; unit-проверка покрывает только чистое
  решение `shouldApplyWindowedSync(composing, hasExternalWork)`
  (`WindowedEditorSyncTest`).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано (спайк T-155, ADR-0020) |
| 2026-11-14 | Реализовано окно в `EditorContent`, absolute-selection, сдвиг+коррекция скролла, absolute-перевод инструментов |
| 2026-11-14 | Закрыто `done`: гейт T-161 зелёный после фикса T-162 (десинк координат) — Maestro 16/16, check-90 10/10, сохранение побайтовое, окно стабильно |
