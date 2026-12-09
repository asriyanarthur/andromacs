# T-152: S-028 P1 — dirty из одного места, кэш editableText, дешёвый keystroke

- **ID:** T-152
- **Статус:** `done` (закрыт вместе с M35 — [архив](../history/milestones/M35.md)).
  2026-11-14 — FR-1…FR-3, FR-5 реализованы;
  `:core:editor` 158/158, `:app` 335/335, `assembleDebug` OK; гейт
  E2E/эмулятор и doc-закрытие — T-153)
- **Milestone:** M35
- **Связь со спецификацией:** [S-028](../specs/S-028-editor-large-file-p1.md)
  (accepted) — FR-1…FR-5
- **Обоснование выбора движка (ADR-0017 §4):** не применимо — редактор;
  Emacs не участвует.

## Контекст

Аудит T-150: keystroke на 400 КиБ ≈ 6 операций O(файла), 12–25 МиБ мусора;
`isDirty` считается `toBytes()` дважды из композиции (`EditorRoute` и
`EditorScreen`); тап модификатора keybar (S-024) пересобирает `editableText`
(1.7–3.9 МиБ) без изменения буфера. P0 (autofill-краш, undo-учёт) уже в T-151.
Виртуализация — НЕ здесь (фаза 2, ждёт OQ-018).

## Описание работы

1. **FR-1 dirty из одного места:** найти оба пересчёта dirty через `toBytes()`
   в композиции; оставить одно вычисление на изменение буфера (кэш по
   версии/экземпляру буфера), второе — читать готовое значение. Content-based
   dirty («туда-обратно» → clean) сохранить.
2. **FR-2 кэш `editableText`:** строка для `BasicTextField` — один раз на
   версию буфера (`remember(bufferVersion)`/`derivedStateOf`); состояние keybar
   (Esc/Ctrl/Alt/Shift/стрелки) не должно перестраивать текст документа.
3. **FR-3 дешёвый keystroke:** `withEditableText`/`onTextChanged` — убрать
   лишние полные проходы (нормализация/сравнение/копирование списков, которые
   можно считать инкрементально или переиспользовать); цель ≤ 2 O(файла)
   операций и ≤ 4 МиБ аллокаций на символ (400 КиБ). `:core:editor` менять
   можно минимально и только с тестами (byte-exact round-trip — святое).
4. **FR-5 проба:** дополнить `EditorLargeFileProbeTest` кейсами «keystroke
   до/после» (числа вывести; ассерты на корректность, не на время) и «тап
   модификатора не строит текст» (если проверяемо на JVM — иначе unit-тест кэша).

## Acceptance criteria

- AC-1…AC-3 спеки S-028 (числа пробы, кэш editableText, один dirty-путь).
- AC-4 (частично): `:core:editor:test`, `:app:testDebugUnitTest` — 0 failures,
  существующие ассерты не ослаблены; `assembleDebug` OK.
- Поведение 1:1: dirty/save/undo/сужённый режим (S-017)/keybar (S-024).

## Definition of done

- AC выполнены; обновлён только этот файл задачи (STATE/BACKLOG/CHANGELOG и
  docs/11 — в T-153); коммит — primary после ревью.

## Необходимые тесты

- Unit: кэш `editableText` (версия не изменилась → тот же экземпляр), dirty-кэш
  (повторный запрос без правки не сериализует), + существующие без изменений.
- JVM-проба: аллокации/операции на keystroke до/после.

## Риски

- Кэш разойдётся с буфером (stale dirty/текст) → митигация: инвалидация строго
  по версии буфера + тесты TC-2/TC-3 + E2E 50/80 в T-153.
- Инкрементальность сломает byte-exact round-trip → митигация: существующие
  тесты `:core:editor` (11 фикстур, BOM/CRLF) без ослаблений.

## Зависимости

- От: T-151 (закоммичен, ce31acb); на: T-153 (гейт/закрытие).

## Оценка сложности

M

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/editor/{EditorScreen.kt, EditorViewModel.kt}` (+ EditorRoute, где считается dirty)
- `core/editor/src/main/java/com/example/andromacs/core/editor/EditorBuffer.kt` (минимально, при необходимости)
- `core/editor/src/test/...` (проба + новые unit)

## Запреты

- НЕ делать виртуализацию/ленивую отрисовку/миграцию на TextFieldState (фаза 2);
  НЕ менять undo-семантику и лимиты; НЕ запускать check.sh/эмулятор/Maestro/
  connected (гейт — T-153/tester); НЕ править STATE/BACKLOG/CHANGELOG/docs
  (кроме своего task-файла); НЕ коммитить.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано (S-028 accepted, решение пользователя — минимальный объём) |
| 2026-11-14 | Реализовано FR-1…FR-3 + проба FR-5: кэши `editableText`/`isDirty`/
`serializedSize` в `EditorBuffer`, дешёвый `withEditableText`, `EditHistory` без
`toBytes`; `knownDirty` из `EditorRoute`, `remember(buffer, window)` в
`EditorContent`; новые тесты `EditorBufferCachingTest`; отчёт ниже |
| 2026-12-09 | Статус в файле приведён к архиву: `done`, задача закрыта вместе с M35 |

## Отчёт (2026-11-14)

### Где считалось повторно (до)

| Место | Что делало |
|---|---|
| `EditorScreen.kt:112` (`EditorRoute`) | `buffer.isDirty` → полный `toBytes()` на каждую рекомпозицию |
| `EditorScreen.kt:180` (`EditorScreen`) | тот же `isDirty` → **второй** `toBytes()` |
| `EditorScreen.kt:332` (`EditorContent`) | `buffer.editableText()` на каждую рекомпозицию, в т.ч. от состояния keybar (`activeModifiers` — локальный `mutableStateOf` в этом же composable) |
| `EditorBuffer.withEditableText` | `replace("\r\n","\n")` + `replace('\r','\n')` + сравнение с собранной `editableText()` (полная строка) |
| `EditHistory.record` / `init` / `reset` | `next.toBytes()` только чтобы узнать размер снапшота |

### Что изменено

- `core/editor/EditorBuffer.kt`
  - `editableText()` кэшируется на экземпляр (вернулась та же строка);
  - `isDirty` кэшируется на экземпляр; перед байтовым сравнением —
    short-circuit по размеру (`serializedSize != savedBytes.size` ⇒ dirty).
    Content-based семантика сохранена («туда-обратно» → clean);
  - новый `serializedSize` — точный размер `toBytes()` (BOM + UTF-8 строк и
    разделителей) без построения строки/массива, кэш на экземпляр;
  - `withEditableText`: нормализация CRLF только если в тексте есть `\r`;
    сравнение с текущим буфером — по распарсенным строкам (без второй полной
    строки), с сохранением «rendered»-равенства (хвостовая пустая строка без
    финального newline эквивалентна `"a\n"`).
- `core/editor/EditHistory.kt` — `Snapshot.bytes` берётся из
  `buffer.serializedSize` (учёт T-151 не тронут: каждый снапшот считается один
  раз). Undo-семантика/лимиты не менялись.
- `app/.../feature/editor/EditorScreen.kt` — `EditorRoute` считает dirty один
  раз и передаёт `knownDirty`; `EditorContent` строит строку поля через
  `remember(buffer, window)`, keybar-состояние не является ключом.

### Цифры (JVM-проба `EditorLargeFileProbeTest`, best-of-3)

| Метрика на 1 keystroke (слой буфера/VM) | До (T-150) | После (T-152) |
|---|---|---|
| large-400k.org (399 КиБ, ASCII) | 8.1 MiB | **1.46 MiB** |
| home.org (402 КиБ, кириллица) | 19.4 MiB | **2.21 MiB** |
| полных проходов O(файла) | ~6 | **2** (parse текста + `serializedSize`) |
| сериализаций документа на символ | 3 (сравнение, record, dirty) | **0** |
| `editableText`, повторное чтение | полная строка | **0 bytes**, тот же экземпляр |
| `isDirty`, повторное чтение | `toBytes()` | **0 bytes** |
| `isDirty` после правки | `toBytes()` | **0 bytes** (размер уже другой) |

`editor.keystroke.withEditableText` — 1.27 мс (синт.) / 1.69 мс (home.org)
против 1.3/1.9 мс; `EditHistory.record` на keystroke — 0.00 мс (размер из
кэша). Удержание буфера/снапшотов не выросло (1.28 MiB / 3.40 MiB).

### Тесты

- Новый `core/editor/.../EditorBufferCachingTest.kt` (8): идентичность
  `editableText` на версию буфера и инвалидация правкой; повторный `isDirty` —
  0 аллокаций; `isDirty` после правки — 0 аллокаций (short-circuit);
  content-based dirty после «туда-обратно»; `serializedSize == toBytes().size`
  на 12 фикстурах (вкл. `large-400k.org`), BOM/CRLF, surrogate pairs и lone
  surrogates; `withEditableText` не плодит новый буфер для эквивалентного
  текста.
- Проба `EditorLargeFileProbeTest` дополнена кейсами T-152 (кэши, keystroke
  после) — ассерты только на корректность (идентичность/эквивалентность), не
  на время.
- `:core:editor:test` — 158 тестов, 0 failures; `:app:testDebugUnitTest` — 335
  тестов, 0 failures; `:app:assembleDebug` — OK. Существующие ассерты не
  ослаблены.

### Отклонения / что осталось

- FR-2 проверен на уровне буфера (тот же экземпляр строки) и `remember`-ключом;
  отдельный Compose-тест «тап модификатора не строит текст» не добавлялся — в
  `:app` нет JVM Compose-инфраструктуры для unit-тестов (разрешено постановкой:
  «иначе unit-тест кэша»). Подтверждение на эмуляторе/в коде — T-153.
- `EditHistory.markSaved` по-прежнему сериализует документ дважды (save-путь,
  не keystroke) — не в объёме задачи.
