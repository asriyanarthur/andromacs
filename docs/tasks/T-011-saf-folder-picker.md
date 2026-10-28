# T-011: Выбор папки через ACTION_OPEN_DOCUMENT_TREE

- **ID:** T-011
- **Статус:** done
- **Milestone:** M1
- **Связь со спецификацией:** S-002

## Контекст

После M0 приложение показывает только bootstrap-экран. Первый шаг M1 — системный пикер папки.

## Описание работы

1. `core.io`: обёртка над `ActivityResultContracts.OpenDocumentTree` (launcher + обработка `null`/`takePersistableUriPermission`).
2. `feature.files`: экран «Выберите папку» (EmptyState + кнопка).
3. Результат выбора → DataStore (`folder_uri`), обработка отказа.
4. Навигация: bootstrap → экран выбора (до M1-списка — заглушка «папка выбрана»).

## Что сделано (2026-10-29)

- `feature.files`:
  - `FolderSetupState` — состояния `Loading`, `NoFolder(accessFailed)`, `Loaded(folderUri)`.
  - `FolderSetupViewModel` — восстановление сохранённой папки при старте, обработка результата
    пикера, persistable-разрешение, запись `folder_uri`; `null` (отмена) состояние не меняет.
  - `FolderSetupScreen.kt` — `FolderSetupRoute` (launcher `ActivityResultContracts.OpenDocumentTree`),
    `FolderSetupScreen` (заголовок/объяснение/кнопка «Выбрать папку»), заглушка «Папка выбрана»
    с кнопкой «Выбрать другую папку». Material3, без новых зависимостей.
- `core.io` (Android-слой в `:app`):
  - `FolderAccess` — интерфейс (`persistPermission`, `isAccessible`) для JVM-тестов ViewModel.
  - `SafFolderAccess` — `takePersistableUriPermission(READ|WRITE)` (fallback на READ, если
    провайдер дал только чтение) + проверка сохранённого grant и доступности дерева через
    `DocumentsContract`/`ContentResolver` на `Dispatchers.IO`.
- `core.settings` (новый пакет):
  - `FolderSettingsRepository` — интерфейс (`readFolderUri`, `writeFolderUri`).
  - `DataStoreFolderSettingsRepository` — DataStore Preferences, файл `settings`, ключ `folder_uri`.
- `app`: `AppContainer` (ручной DI, OQ-009); `MainActivity` теперь запускает `FolderSetupRoute`
  вместо bootstrap-экрана. `BuildInfo.BOOTSTRAP_MESSAGE` сохранён для regression-теста S-001.
- Manifest **не изменён**: новых разрешений нет.

## Acceptance criteria

- AC-1: Пикер открывается; выбранная папка сохраняется и восстанавливается. — Реализовано
  (`FolderSetupRoute` + `FolderSetupViewModel`); на устройстве **не проверено** (нет SDK/эмулятора).
- AC-2: Отмена диалога не меняет состояние (остаёмся на экране выбора). — Реализовано
  (`onFolderPicked(null)` = no-op); покрыто JVM-тестом `cancelled picker keeps the current state`.
- AC-3: `READ|WRITE` persistable-разрешение запрошено и зафиксировано. — Реализовано
  (`SafFolderAccess.persistPermission`, `FLAG_GRANT_READ_URI_PERMISSION or FLAG_GRANT_WRITE_URI_PERMISSION`);
  на устройстве **не проверено**.

## Definition of done

- AC реализованы (см. оговорки о проверке на устройстве).
- JVM-тесты `:core:io:test` зелёные (25 тестов, без изменений в `:core:io`).
- Новые JVM-тесты ViewModel написаны в `app/src/test`; **не выполнены** — модуль `:app`
  требует Android SDK для запуска unit-тестов, SDK в окружении нет.
- `scripts/check.sh` — зелёный с честным SKIP Android-части.
- Документы обновлены; коммиты Conventional Commits.

## Необходимые тесты

- unit: маппинг результата (`Uri?` → состояние), fake-репозиторий — `FolderSetupViewModelTest`
  (10 тестов: Restore → NoFolder/Loaded, cancel, успешный выбор, отказ в разрешении,
  недоступное дерево, ошибки чтения/записи DataStore).
- instrumented: `FolderSetupScreenTest` (4 теста, статичный экран; сам системный пикер
  не автоматизируется). **Не выполнены** — нет SDK/эмулятора.
- Robolectric/DataStore-тест `DataStoreFolderSettingsRepository` не добавлен: требует
  Android-контекста; интерфейс покрыт fake-репозиторием в ViewModel-тестах.

## Риски

- Разные поведения пикера на вендорских оболочках → не закладываться на автотест UI-пикера.
- `ActivityResultContracts.OpenDocumentTree` не отдаёт `Intent.flags`, поэтому persistable-флаг
  задаётся как READ|WRITE с fallback на READ; на некоторых провайдерах возможен только READ.
- `androidx.documentfile` отсутствует в зависимостях; проверка дерева сделана через
  `DocumentsContract` (эквивалент `DocumentFile.fromTreeUri(...)`). OQ-012 закрыт
  [ADR-0011](../adr/0011-saf-traversal-with-documentscontract.md): зависимость не добавляем.

## Зависимости

От: T-006. На: T-012.

## Оценка сложности

M

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/core/io/{FolderAccess,SafFolderAccess}.kt`
- `app/src/main/java/com/example/andromacs/core/settings/{FolderSettingsRepository,DataStoreFolderSettingsRepository}.kt`
- `app/src/main/java/com/example/andromacs/feature/files/{FolderSetupState,FolderSetupViewModel,FolderSetupScreen}.kt`
- `app/src/main/java/com/example/andromacs/app/AppContainer.kt`
- `app/src/main/java/com/example/andromacs/MainActivity.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/com/example/andromacs/feature/files/FolderSetupViewModelTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/files/FolderSetupScreenTest.kt`
- `app/src/main/AndroidManifest.xml` (без изменений разрешений)

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-28 | Создано (bootstrap-декомпозиция M1) |
| 2026-10-29 | Реализовано: пикер, persistable-разрешение, `folder_uri` в DataStore, восстановление при старте, ViewModel + тесты. Статус `todo` → `done`. Android-сборка не проверена (нет SDK). |
| 2026-10-29 | OQ-012 закрыт ADR-0011 (обход через `DocumentsContract`). T-012 расширил репозиторий до `folder_root_id`/`last_scan_at` — ViewModel-тесты обновлены. |
