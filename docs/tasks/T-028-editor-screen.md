# T-028: Экран редактора и переход из outline

- **ID:** T-028
- **Статус:** done (код и JVM-логика готовы; `:app`/UI не собирались — нет SDK)
- **Milestone:** M4
- **Связь со спецификацией:** S-005

## Контекст

После T-027 есть буфер строк; нужен экран, в котором пользователь действительно
редактирует, видит «не сохранено» и осознанно выходит. Сохранение через SAF — T-029.

## Что сделано (2026-10-29)

### Модель редактирования (расширение `:core:editor`)

- В `EditorBuffer` добавлены:
  - `editableText()` — LF-нормализованный текст для текстового поля;
  - `withEditableText(text)` — замена содержимого из UI с сохранением BOM,
    `lineEndingStyle` и dirty-снимка; финальный newline следует введённому тексту.
- Смешанные исходные переносы сохраняются при загрузке; **после правки** строки
  нормализуются к стилю первого `\n` — осознанно и задокументировано.
- Парсер/`OrgDocument` при вводе **не вызываются** (никакого per-keystroke parsing).

### `feature.editor`

- `EditorDocumentRepository` + `MirrorEditorDocumentRepository`: настройки →
  `folder_root_id` → `MirrorStore.read` → `EditorBuffer.fromBytes`.
- `EditorViewModel`:
  - состояния `Loading` / `Loaded(buffer)` / `Error(ROOT_ID_MISSING|NOT_IN_MIRROR|READ_ERROR)` + `retry`;
  - `onTextChanged(text)` → `buffer.withEditableText` (без парсера);
  - `isDirty` из буфера; `requestExit()` возвращает `true` и поднимает
    `confirmDiscard: StateFlow<Boolean>` при несохранённых изменениях; `cancelExit()`;
  - загрузка/чтение на IO-диспетчере, отмена пробрасывается, reload сбрасывает dirty/диалог.

### `EditorScreen` (Material3)

- TopAppBar: имя файла, «Назад», маркер несохранённых изменений `●`, кнопка «Сохранить»
  (**disabled** до T-029 — pipeline ещё нет).
- `BasicTextField` на весь экран, моноширинный шрифт; значение — `buffer.editableText()`,
  изменения уходят в ViewModel.
- BackHandler и кнопка «Назад»: при dirty — диалог «Несохранённые изменения» с
  «Отменить изменения и выйти» / «Остаться»; чистый буфер выходит сразу.
- Loading/error с retry; пустой файл — пустое поле.
- Подсветка заголовков **отложена** (необязательный пункт T-028).

### Навигация

- `MainActivity`: к ручному back stack добавлен флаг `editing` (rememberSaveable):
  Files → Outline → Editor; back из редактора без изменений возвращает в Outline,
  грязный — только после подтверждения.
- В TopAppBar outline добавлена кнопка «Редактировать» (видна для загруженного файла).
- Новых зависимостей/разрешений нет; Compose Navigation не добавлялась.

### Тесты

- `:core:editor` (JVM, **выполнены**):
  - `EditorBufferTest` +5: `editableText` (CRLF→LF), `withEditableText` с BOM/CRLF,
    добавление/удаление финального newline, возврат к исходному → clean, вставленный
    CRLF нормализуется;
  - **`:core:editor:test` — 25 тестов, 0 ошибок (1 класс)**.
- `:app` unit (написаны, **не запускались** — нет SDK):
  - `EditorViewModelTest` (7): Loading/Loaded/error/exception, dirty при вводе,
    guard выхода + cancel, reload сбрасывает dirty/dialog.
- Instrumented (написаны, **не запускались** — нет эмулятора):
  - `EditorScreenTest` (4): файл/поле/disabled Save, dirty-маркер, discard-диалог,
    error/retry;
  - `OutlineScreenTest` +1: кнопка «Редактировать» (всего 6).

## Acceptance criteria

- AC-1: файл из зеркала открывается в редакторе, заголовок = имя файла — реализовано;
  UI-тест написан, но не выполнен без SDK.
- AC-2: правка делает dirty, «Сохранить» присутствует (disabled до T-029), back с dirty
  просит подтверждение — реализовано; VM-тесты написаны, запуск требует SDK.
- AC-3: переход outline → editor → назад не теряет список/outline-состояние —
  реализовано ручным back stack; на устройстве не проверено.

## Definition of done

- AC реализованы в коде; `:app`/Compose не компилировались (нет SDK) — отмечено.
- `:core:editor:test` — ✅ 25 тестов; `:core:io` 160, `:core:parser` 106.
- `./scripts/check.sh` — ✅ (три JVM-модуля; Android SKIP).
- docs/10, STATE, BACKLOG, CHANGELOG, roadmap, S-005 обновлены.

## Необходимые тесты

- unit JVM: чистая логика buffer — ✅; ViewModel — написан (не запускался).
- instrumented: экран/диалог — написан (не запускался).

## Риски / ограничения

- `:app`/Compose/навигация **не компилировались** без SDK; первый прогон может выявить
  API/импорт-ошибки.
- Сохранение не работает (кнопка disabled) — T-029; выход с dirty только отбрасывает
  изменения в памяти, без записи.
- `BasicTextField` с полным текстом; для очень больших файлов производительность не
  измерялась, ленивые окна — позже.
- После правки смешанные переносы нормализуются к первому стилю (до правки byte-exact
  сохраняются T-027).
- Undo/redo и подсветка заголовков не реализованы (T-031 / отложено).
- Folding/состояние outline сбрасывается при возврате из редактора (повторная загрузка).

## Зависимости

От: T-027. На: T-029, T-031.

## Оценка сложности

L

## Затронутые файлы

- `app/src/main/java/.../feature/editor/{EditorState,EditorDocumentRepository,EditorViewModel,EditorScreen}.kt`
- `MainActivity`, `app/AppContainer.kt`, `feature/outline/OutlineScreen.kt`,
  `feature/files` (без изменений API), `res/values/strings.xml`, `app/build.gradle.kts`
- `core/editor/.../EditorBuffer.kt` (+5 JVM-тестов)
- `app/src/test/.../EditorViewModelTest.kt`,
  `app/src/androidTest/.../EditorScreenTest.kt`, `OutlineScreenTest.kt`
- `docs/10-ui-flows.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M4 по S-005) |
| 2026-10-29 | Реализовано: `EditorViewModel` (Loading/Loaded/Error, dirty, exit-guard), `EditorScreen` (BasicTextField, маркер, disabled Save, discard-диалог), переход Outline→Editor; `EditorBuffer.editableText/withEditableText` (+5 JVM-тестов, всего 25); app/instrumented тесты написаны, не запускались (нет SDK). |
