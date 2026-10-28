# T-032: Capture-lite: быстрая заметка в inbox

- **ID:** T-032
- **Статус:** done (JVM-логика проверена; Compose/SAF не проверялись — нет SDK)
- **Milestone:** M4
- **Связь со спецификацией:** S-005

## Контекст

US-10: быстро добавить мысль/задачу, не открывая редактор. Целевой файл — `inbox.org` в
корне выбранной папки; запись идёт через уже готовый save pipeline (T-029) и правила
конфликтов T-030.

## Что сделано (2026-10-29)

### Формат записи (`:core:editor.CaptureFormat`)

```
* 2026-10-29 14:05:33
<текст заметки>
```

- timestamp-заголовок в локальной зоне (для тестов зона передаётся), без prompt-а
  заголовка — capture остаётся быстрым;
- пустой inbox → запись с заголовка;
- существующий файл: пустая строка-разделитель перед заголовком; если не было финального
  `\n`, строка сначала закрывается;
- сохраняются BOM, стиль переносов (LF/CRLF), Unicode; заметка всегда заканчивается
  newline; пустая/пробельная заметка отклоняется.

Решение по пути: capture-lite **фиксирован на `inbox.org`** (константа
`CaptureFormat.INBOX_RELATIVE_PATH`, проверяется через `ScanPath`). Настройка
произвольного файла через DataStore вынесена за M4: UI выбора нет, а фиксированный inbox
покрывает US-10 и не добавляет неописанный экран настроек.

### Pipeline (`:core:io`)

- `SaveExternalFile.create(bytes)` + `SavePipeline.create(path, bytes)` — создание
  отсутствующего документа через SAF, запись в зеркало, затем `upsert` с revision;
  если файл уже появился — `Conflict` без записи.
- `CapturePipeline`:
  1. читает актуальные внешние байты;
  2. нет файла → `create`; есть → append + `save`;
  3. `FILE_MISSING`/появление файла в гонке → повтор (до 3 попыток);
  4. conflict → **перечитывает последнюю внешнюю версию, дописывает в неё** и сохраняет
     через T-030 `USE_MINE` (внешняя версия остаётся recovery-копией в
     `.conflict-backups/`). Это append-only сценарий, поэтому отдельный диалог не нужен;
     молчаливой потери внешних правок нет.
- `SafSavePipeline` реализует `CaptureRepository` и использует тот же `mirrorMutex`, что
  sync/editor save; `SafExternalFile.create` создаёт sibling-документ через
  `DocumentsContract.createFile`.

### UI

- FAB «+» на списке файлов (`capture-open`) → `CaptureScreen`: многострочное поле,
  «Добавить в inbox.org», индикатор сохранения, понятная ошибка.
- После успеха — возврат к списку, `refresh()` и баннер «Создан inbox.org» /
  «Заметка добавлена в inbox.org».
- `CaptureViewModel`: пустой ввод не отправляется; ошибки SAF оставляют текст для повтора.

### Тесты (факт)

- `CaptureFormatTest` — **7 тестов**: пустой inbox, без финального `\n`, CRLF, Unicode,
  BOM, пустой ввод, зона timestamp.
- `CapturePipelineTest` — **6 тестов**: create, append, conflict → append к последней
  версии + recovery, provider error, unsafe path, blank note.
- `SavePipelineTest` +3 (create: успех/файл появился/ошибка после зеркала), всего 27.
- Итог: `:core:io:test` — **200 тестов, 0 ошибок**; `:core:editor:test` — **41**;
  `:core:parser:test` — **106**.
- App-тесты (написаны, **не запускались**): `CaptureViewModelTest` 4,
  `CaptureScreenTest` 3 (instrumented).

## Acceptance criteria

- AC-1: заметка добавляется в `inbox.org` и видна после refresh. ✅ JVM/код; device
  не проверялся.
- AC-2: пустой ввод не создаёт мусор; SAF-ошибка показывается. ✅ VM/JVM + UI-код.
- AC-3: путь безопасен (фиксированная константа + `ScanPath`); при конфликте файл не
  теряется — перечитывается и сохраняется с recovery. ✅ JVM.
- AC-4: unit-тесты capture/пути; UI — заготовка. ✅.

## Definition of done

- JVM-тесты; app-часть unverified без SDK; docs/05, docs/10, S-005 обновлены.
- `./scripts/check.sh` ✅ (Android SKIP).
- docs/T-032, STATE, BACKLOG, CHANGELOG, roadmap обновлены.

## Необходимые тесты

- unit JVM: формат (7), pipeline (6), create (3) — ✅.
- instrumented: ввод → сохранение — 3 заготовки, не запускались.

## Риски

- `SafExternalFile.create`/`DocumentsContract.createFile` не проверены на устройстве;
  некоторые провайдеры могут авто-переименовать при гонке (pipeline проверяет
  fingerprint перед create).
- Фиксированный `inbox.org`; настраиваемый файл — позже (потребуется DataStore/UI).
- Capture читает файл целиком (как и save pipeline) — для inbox это приемлемо.
- Если SAF записал заметку, а manifest `upsert` упал, повторный capture может дописать
  её ещё раз (дубль); состояние согласуется следующим sync/повтором, данные не теряются.
- `.conflict-backups/` не чистится автоматически (см. T-030).

## Зависимости

От: T-029, T-030. На: завершение M4.

## Оценка сложности

M

## Затронутые файлы

- `core/editor/.../CaptureFormat.kt` (+тесты)
- `core/io/.../save/{SavePipeline,CapturePipeline}.kt` (+тесты)
- `app/.../feature/capture/**`, `core/mirror/SafSavePipeline.kt`,
  `SafExternalFile.kt`, `feature/files/FolderSetupScreen.kt`, `MainActivity.kt`,
  `res/values/strings.xml`
- app tests, docs/05, docs/10, S-005

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M4 по S-005) |
| 2026-10-29 | Реализовано: `CaptureFormat`, `CapturePipeline` + `SavePipeline.create`, FAB/экран/VM, conflict-retry через USE_MINE; +16 JVM-тестов (io 200/editor 41). Android/SAF не проверены (нет SDK). |
