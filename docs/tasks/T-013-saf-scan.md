# T-013: Рекурсивный скан .org-файлов через SAF

- **ID:** T-013
- **Статус:** done (Android-сборка и запуск не проверены — нет SDK)
- **Milestone:** M1
- **Связь со спецификацией:** S-002
- **Связанные ADR:** 0011

## Контекст

Нужен обход выбранного дерева и список `.org`-файлов с метаданными. После T-011/T-012
есть выбор папки, persistable-разрешение, `folder_uri`/`folder_root_id`/`last_scan_at`
и API `writeLastScanAt(...)`.

## Что сделано (2026-10-29)

- **`:core:io` (чистая JVM-логика, реально покрыта тестами)**
  - `DocumentEntry` — Android-независимая запись о ребёнке дерева (`documentId`,
    `displayName`, `mimeType`, `sizeBytes`, `lastModifiedEpochMillis`,
    `MIME_TYPE_DIRECTORY`).
  - `DocumentTreeSource` — интерфейс листинга директории (Android-impl и fake).
  - `OrgFileSummary(relativePath, displayName, sizeBytes, lastModifiedEpochMillis)`.
  - `ScanResult(files, warnings)`, `ScanWarning(relativePath, reason)`,
    `ScanProgress(directoriesVisited, filesFound)`.
  - `ScanRules` — `.org` case-insensitive (OQ-005), пропуск скрытых (`.*`) и временных
    (`*~`, `#*#`, `.tmp/.temp/.swp/.swo/.part`); `*.org_archive` пока не включается.
  - `ScanPath` — безопасные относительные пути: запрет `..`, `.`, пустых/blank сегментов,
    `/`, `\`, NUL.
  - `FolderTreeScanner` — BFS-обход: один `listChildren` на директорию, защита от циклов по
    `documentId`, недоступная вложенная папка → `ScanWarning` (скан продолжается),
    недоступный корень → исключение, отмена через `checkCancelled` (пробрасывается
    `CancellationException`), прогресс по директориям, сортировка результата по пути.
- **`:app` (Android)**
  - `FolderScanner` — интерфейс для ViewModel.
  - `SafDocumentTreeSource` — `ContentResolver.query` по
    `buildChildDocumentsUriUsingTree` с projection `DOCUMENT_ID, DISPLAY_NAME, MIME_TYPE,
    SIZE, LAST_MODIFIED` (один курсор на директорию, ADR-0011); nullable-колонки
    обрабатываются.
  - `SafFolderScanner` — `withContext(Dispatchers.IO)`, root id берётся из
    `FolderSettings` или вычисляется через `DocumentsContract.getTreeDocumentId`,
    отмена через `ensureActive()` в цикле.
- **ViewModel/UI**
  - `FolderSetupState`: `Loading`, `NoFolder`, `Loaded(folderUri, rootId, files,
    lastScanAtEpochMillis, warnings)`, `Error(folderUri, rootId, message)`.
  - `FolderSetupViewModel`: скан после восстановления/выбора папки и по `refresh()`;
    успешный скан пишет `last_scan_at = now()`; ошибка скана → `Error`, ошибка записи
    `last_scan_at` не выбрасывает результаты; предыдущая цепочка отменяется.
  - Заглушка списка: количество найденных `.org`, число warning'ов, кнопки «Обновить»
    и «Выбрать другую папку»; экран `Error` с «Повторить». Полноценный список — T-014.
- **Зависимости/разрешения:** новых нет; `androidx.documentfile` не добавлен (ADR-0011).

## Acceptance criteria

- AC-1: Скан находит `.org` во вложенных папках; скрытые пропускаются. — Реализовано;
  покрыто JVM-тестами `FolderTreeScannerTest`/`ScanRulesTest` (реально выполнены).
- AC-2: 1000 файлов — без ANR (IO-диспетчер, прогресс). — Скан на `Dispatchers.IO`,
  один cursor на директорию, отмена через `ensureActive`, `ScanProgress` в чистом сканере
  реализован; UI-прогресс пока не подключён (спиннер, детальный прогресс — T-014).
  **На устройстве не проверено** (нет SDK/эмулятора), нагрузочный тест 1000 файлов не проводился.
- AC-3: unit-тесты фильтра и нормализации путей. — `ScanRulesTest` (6) и `ScanPathTest` (7)
  выполнены: 13 тестов зелёные.

## Definition of done

- AC реализованы (с оговоркой о проверке на устройстве).
- `:core:io:test` — ✅ 48 тестов, 0 ошибок (6 классов; 23 новых).
- `scripts/check.sh` — ✅ exit 0, Android-часть честно SKIP.
- Документы обновлены; коммиты Conventional Commits.

## Необходимые тесты

- unit (`:core:io`, **выполнены**): `FolderTreeScannerTest` (10: вложенность/фильтры,
  case-insensitive `.org`, директория `*.org`, недоступная вложенная папка, недоступный
  корень, цикл, BFS-порядок, отмена, прогресс, null size/mtime), `ScanRulesTest` (6),
  `ScanPathTest` (7).
- unit (`:app`, **не выполнены** — нужен SDK): `FolderSetupViewModelTest` (19 тестов:
  скан после restore/pick, root id, `last_scan_at`, `Loaded` с файлами/warnings,
  `Error`, отмена, refresh/retry, ошибки DataStore).
- instrumented (`:app`, **не выполнены** — нет эмулятора): `FolderSetupScreenTest` (6:
  пикер, loaded-заглушка, refresh, error/retry). Скан реального SAF-провайдера
  instrumented-тестом пока не покрыт — нужен fixture-провайдер (S-002 TC-3).

## Риски

- Провайдеры могут отдавать null `SIZE`/`LAST_MODIFIED`, неизвестный MIME для директорий
  или дубли `documentId` — обработано (null'ы сохраняются, цикл → warning), но на
  реальных вендорских провайдерах не проверялось.
- `folder_root_id` берётся из настроек, если задан; при рассинхронизации с uri скан
  использует сохранённый id. T-012/T-015 могут пересмотреть это.
- `rootId` может содержать `/` (`primary:Org/Sub`) — преобразование в каталог зеркала
  остаётся за T-016.
- Скан запускается на каждое открытие экрана (S-002 US-01); для больших деревьев нужен
  прогресс в UI (T-014) и, возможно, кэш (M2).

## Зависимости

От: T-012. На: T-014.

## Оценка сложности

M

## Затронутые файлы

- `core/io/src/main/java/com/example/andromacs/core/io/` (модель, правила, пути, сканер)
- `core/io/src/test/java/com/example/andromacs/core/io/` (тесты)
- `app/src/main/java/com/example/andromacs/core/io/` (`FolderScanner`, `SafFolderScanner`,
  `SafDocumentTreeSource`)
- `app/src/main/java/com/example/andromacs/feature/files/` (состояние, ViewModel, экран)
- `app/src/main/java/com/example/andromacs/app/AppContainer.kt`, `MainActivity.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/test/.../FolderSetupViewModelTest.kt`, `app/src/androidTest/.../FolderSetupScreenTest.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-28 | Создано (bootstrap-декомпозиция M1) |
| 2026-10-29 | OQ-012 закрыт ADR-0011: обход через `DocumentsContract` (один курсор на директорию), `DocumentFile` не используем. Добавлен шаг записи `last_scan_at` (готово в T-012). |
| 2026-10-29 | Реализовано: чистые фильтры/пути/`FolderTreeScanner` в `:core:io` (+23 JVM-теста), `SafFolderScanner` на `DocumentsContract`, состояния `Loaded(files)`/`Error`, скан после выбора и по «Обновить», запись `last_scan_at`. Статус `todo` → `done`. Android-сборка не проверена (нет SDK). |
