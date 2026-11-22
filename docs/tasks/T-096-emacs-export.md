# T-096: Emacs-export — html/txt через temp-файл зеркала → SAF

- **ID:** T-096
- **Статус:** `todo`
- **Milestone:** M51
- **Связь со спецификацией:** S-016 (US-23, FR-11; OQ-029 закрыт; этап 7)
- **Обоснование выбора движка:** Emacs-sidecar — export по правилам Org
  (ox-html/ox-ascii) вне модели v1; latex/pdf исключены владельцем.
- **Исполнитель:** executor-pro (M: мост + выдача файла, UI минимальный)

## Контекст

ADR-0023 §3: `export/run` (метод v1 уже объявлен: `ExportRunParams(path,
format, outputPath)`) — движок экспортирует в НОВЫЙ temp-файл, путь задаёт
приложение (`mirror/.exports/<unique>.html|txt`), исходник только читается.
Мост сейчас отвечает `-32601` на export/run (selftest ожидает ошибку — кейс
обновить). Выдача пользователю — SAF `ACTION_CREATE_DOCUMENT` (без новых
разрешений, ADR-0010/0002).

## Описание работы

1. **Мост**: обработчик `export/run` — проверка пути исходника; проверка
   `outputPath`: строго внутри `.exports/`, файл НЕ существует (иначе
   `-32001`); `format` только `html`/`txt` (иначе `-32602`); экспорт
   `org-html-export-to-html`/`org-ascii-export-to-ascii` во временный буфер
   с записью в `outputPath` (единственная запись моста — только новый
   temp-файл). Исходный `.org` не меняется.
2. **App**: `EmacsExportSource` (`:core:emacs`) — вызов + маппинг ошибок;
   генерация уникального `outputPath`; после успеха — SAF
   `ACTION_CREATE_DOCUMENT` (mime text/html|text/plain, имя `<file>.html|txt`),
   копирование temp → выбранный документ; для txt допустимо показать текст
   в диалоге с кнопкой «Сохранить через SAF». После передачи/отмены temp
   удаляется; `.exports/` зачищается при старте приложения.
3. **UI**: M-x команда `org-export` (FILE, «(Emacs)») → выбор формата
   (html/txt) → индикатор «Emacs отвечает…» → SAF-диалог / текст.
   Выключенный движок → недоступно с пояснением.
4. **Тесты**: JVM — source (fake: success/failure/timeout), guard пути
   `.exports/` (чистая проверка), зачистка; selftest — export html/txt
   (содержимое непустое, исходник не изменён, отказ на существующий
   outputPath/вне `.exports/`/latex); instrumented — затронутые классы
   (R-INSTR); Maestro — `87_emacs_export.yaml` + трассировка (R-TRACE;
   SAF-диалог на эмуляторе: DocumentsUI), сьют НЕ гонять.

## Acceptance criteria

- AC-1: html/txt экспортируются по правилам Emacs; исходный `.org`
  байт-в-байт не изменён (selftest).
- AC-2: запись моста возможна ТОЛЬКО в новый файл внутри `.exports/`
  (отказы: существующий файл, вне каталога, latex/pdf — selftest).
- AC-3: результат отдан через SAF; temp удалён; `.exports/` зачищен при старте.
- AC-4: выключенный движок → пункт недоступен; ошибка/таймаут → сообщение,
  приложение живо; `error.emacs.*` в журнале.
- AC-5: JVM + затронутые instrumented + selftest зелёные; visual sanity.

## Проверки

- `./gradlew :core:emacs:test :app:testDebugUnitTest`; connected затронутых
  классов (R-INSTR); visual sanity; `scripts/emacs-bridge-selftest.sh`.
- НЕ запускать: полный Maestro/connected-сьют, check-90.

## Запреты

- Не коммитить. Не менять исходные `.org` из elisp. Не добавлять разрешения
  (INTERNET/MANAGE_EXTERNAL_STORAGE). Демоны не останавливать.

## Затронутые файлы

- `andromacs-bridge.el`, `andromacs-bridge-self-test.el`;
- `core/emacs/.../` новый `EmacsExport.kt` (+ Noop/Fake уже имеют exportRun);
- `app/.../feature/mx/MxCommands.kt`, `feature/outline/OutlineScreen.kt`,
  SAF-выдача (`core/mirror/` или новый helper), `AppContainer.kt` (зачистка),
  `strings.xml`, `.maestro/87_emacs_export.yaml`.

## Зависимости

- От: T-094/T-095 (мост версии 3, паттерны); на: T-097.

## Оценка сложности

M.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-22 | Создано (primary) по ADR-0023; OQ-029 закрыт (html/txt) |