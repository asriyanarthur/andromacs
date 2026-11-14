# T-136: DatePicker для SCHEDULED/DEADLINE в редакторе

- **ID:** T-136
- **Спека:** S-024 (FR-D)
- **Статус:** `done`
- **Milestone:** M29

## Суть

В редакторе, при тапе по строке с `SCHEDULED:` или `DEADLINE:`, открывать Material 3 `DatePickerDialog`. Выбор даты заменяет timestamp в тексте.

## Что сделано

### 1. Чистые правила: `PlanningDate` (`:core:editor`)
Новый объект `com.example.andromacs.core.editor.PlanningDate` — без Android и
без вызовов парсера:

- `find(line)` — находит `SCHEDULED:`/`DEADLINE:` (регистронезависимо),
  возвращает тип, смещения ключевого слова и `<...>`-timestamp, разобранную
  дату (`null`, если timestamp отсутствует/не парсится). `CLOSED` и прочие
  planning-поля игнорируются.
- `nearest(targets, offset)` — выбирает нужную запись, когда на строке обе
  (`SCHEDULED` + `DEADLINE`); используется позицией тапа.
- `replaceDate(line, target, newDate)`:
  - дата парсится → меняются только дата и аббревиатура дня, время, диапазон
    времени и repeater сохраняются (`<2026-03-01 Sun 10:00-11:30 +1w>` →
    `<2026-03-08 Sun 10:00-11:30 +1w>`);
  - timestamp не парсится → `<...>` заменяется целиком (FR-D4);
  - timestamp отсутствует (`SCHEDULED:`) → после ключевого слова дописывается
    `<YYYY-MM-DD Day>`, лишние пробелы нормализуются.
- `formatDate(date)` — `YYYY-MM-DD Day` с английской трёхбуквенной
  аббревиатурой (как пишет Org), независимо от локали.

### 2. UI (`EditorScreen.kt`)
- `BasicTextField` переведён с `String` на `TextFieldValue`: позиция
  курсора/выделения нужна, чтобы отобразить координаты тапа в символ.
- Тап наблюдается в `Modifier.pointerInput` в `PointerEventPass.Initial` **без
  потребления**: поле по-прежнему ставит курсор, а тап по planning-строке
  дополнительно открывает диалог. Жесты-прокрутки/выделения (смещение больше
  `touchSlop`) игнорируются.
- Координата тапа через `TextLayoutResult.getOffsetForPosition` → строка →
  текст строки → `PlanningDate.find/nearest`.
- `DatePickerDialog` (`rememberDatePickerState`) инициализируется датой из
  timestamp, иначе `LocalDate.now()`. Confirm заменяет диапазон строки в тексте
  и вызывает существующий `onTextChanged` — правка идёт через обычный путь
  VM (undo-стек, грязный флаг), редактор остаётся в том же режиме (FR-D5).
  При открытом диалоге буфер мог измениться — строка переписывается только
  если всё ещё совпадает с запомненной.
- Журнал: `ui.editor.date_picker` с `planning_type` (`scheduled`/`deadline`),
  `old_date` (`none` для непарсящегося/пустого) и `new_date` (FR-D6).
- Строки `editor_date_picker_ok` / `editor_date_picker_cancel` в `strings.xml`;
  testTag диалога — `editor-date-picker`.

## Acceptance criteria

- AC-1: Тап по строке `SCHEDULED:`/`DEADLINE:` открывает DatePicker; выбор
  даты переписывает timestamp — ✅ `PlanningDateTest` (правила замены) +
  компиляция/тесты `:app`; instrumented-тест (TC-7) вне рамок задачи
  (instrumented/E2E в T-136 запускать запрещено).
- AC-2: Время и repeater сохраняются; непарсящийся/пустой timestamp
  обрабатывается по FR-D4 — ✅ `PlanningDateTest`.
- AC-3: `scripts/check.sh` — SUCCESS (см. «Ход выполнения»).
- AC-4: `CLOSED` и другие поля не затрагиваются — ✅ `PlanningDateTest`
  (`ignores CLOSED and body text`).

## Необходимые тесты

- `:core:editor` JVM: `PlanningDateTest` — поиск SCHEDULED/DEADLINE, обе записи
  на строке, игнор `CLOSED`, сохранение времени/repeater, замена
  непарсящегося timestamp, дописывание пустого, нормализация пробелов,
  формат дня недели, `nearest`.
- `:app` — существующие тесты редактора (`EditorViewModelTest`) остаются
  зелёными; нового ViewModel-кода не потребовалось.

## Отклонения / заметки

- Детект тапа реализован по позиции тапа (тап по planning-строке открывает
  диалог), а не по «курсору, стоящему на строке до тапа». Это соответствует
  формулировке задачи («when the user taps on a line… open a dialog») и AC-6;
  в спеке edge case «курсор не на SCHEDULED/DEADLINE» трактуется как тап вне
  planning-строки (там диалог не открывается).
- ViewModel не менялся: `onTextChanged` уже проводит правку через undo-стек и
  грязный флаг.
- Новых модулей/зависимостей/ADR нет (Material 3 уже в зависимостях).

## Затронутые файлы

- `core/editor/src/main/java/com/example/andromacs/core/editor/PlanningDate.kt` (новый)
- `core/editor/src/test/java/com/example/andromacs/core/editor/PlanningDateTest.kt` (новый)
- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`
- `app/src/main/res/values/strings.xml`
- `CHANGELOG.md`, этот файл

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано |
| 2026-11-14 | Выполнено: `PlanningDate` + DatePicker/тап в редакторе, тесты `:core:editor`, документация; статус `done` |
