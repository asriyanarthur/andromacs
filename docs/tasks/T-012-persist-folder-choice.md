# T-012: Persistable-разрешение и хранение выбора (DataStore)

- **ID:** T-012
- **Статус:** done (Android-сборка и запуск не проверены — нет SDK)
- **Milestone:** M1
- **Связь со спецификацией:** S-002
- **Связанные ADR:** 0002, 0011

## Контекст

Выбор папки должен переживать перезапуск приложения. Базовое хранение `folder_uri` и
persistable-разрешение появились ещё в T-011; T-012 добавляет стабильный id корня и
метаданные скана, чтобы T-013 мог встроиться без изменения схемы настроек.

## Что сделано (2026-10-29)

- `core.settings`:
  - `FolderSettings` — снапшот `folder_uri` + `folder_root_id` + `last_scan_at`
    (все nullable, `hasFolder` = uri != null).
  - `FolderSettingsRepository`:
    - `readFolderSettings(): FolderSettings` — одно чтение DataStore;
    - `saveFolder(uri, rootId)` — атомарно пишет uri и root id и **сбрасывает**
      `last_scan_at` (новая папка ещё не сканировалась);
    - `writeLastScanAt(epochMillis)` — точка входа для T-013 после успешного скана.
  - `DataStoreFolderSettingsRepository` — ключи `folder_uri` (String),
    `folder_root_id` (String), `last_scan_at` (Long) в файле `settings`.
- `core.io`:
  - `FolderAccess.treeDocumentId(uri): String?` — `DocumentsContract.getTreeDocumentId`
    на `Dispatchers.IO`; `null` при `SecurityException`/`IllegalArgumentException`,
    пустой строке или не-content uri.
  - `SafFolderAccess` реализует метод; обход остаётся на `DocumentsContract` (ADR-0011).
- `feature.files`:
  - `FolderSetupState.Loaded(folderUri, rootId)` — root id доступен UI/следующим задачам.
  - `FolderSetupViewModel` при выборе: permission → доступность → `treeDocumentId` →
    `saveFolder(uri, rootId)` → `Loaded`; root id может быть `null` — папка всё равно
    выбрана по uri (безопасный дефолт).
  - Восстановление при старте читает uri + root id + `last_scan_at`; при невалидном/
    недоступном uri → `NoFolder` **без записи**: uri, root id и `last_scan_at` не трогаются
    (OQ-011). Отсутствующий root id при старте не пересчитывается (read-only восстановление).
- OQ-012 закрыт ADR-0011: `androidx.documentfile` **не добавлен**; T-013 сканирует через
  `DocumentsContract` (один cursor-запрос на директорию).

## Acceptance criteria

- AC-1: Перезапуск приложения не запрашивает папку повторно. — Реализовано (`restoreSavedFolder`
  + persistable grant); на устройстве **не проверено** (нет SDK/эмулятора).
- AC-2: Невалидный/отозванный uri → экран выбора (без крашей). — Реализовано; покрыто
  JVM-тестами ViewModel (fake), на устройстве **не проверено**.
- AC-3: Настройки покрыты unit-тестами (fake DataStore — in-memory). — Тесты написаны:
  ViewModel на fake-репозитории (13 тестов) + `FolderSettingsTest` (3) +
  `DataStoreFolderSettingsRepositoryTest` на реальном DataStore с tmp-файлом (5).
  **Не выполнены** в этом окружении: `:app` требует Android SDK.

## Definition of done

- AC реализованы (с оговоркой о проверке на устройстве).
- `:core:io:test` — зелёный (25 тестов, `:core:io` не менялся).
- `scripts/check.sh` — зелёный с честным SKIP Android-части.
- ADR-0011 создан, DECISIONS/OPEN-QUESTIONS обновлены.
- Документы обновлены; коммиты Conventional Commits.

## Необходимые тесты

- unit (JVM, fake): `FolderSetupViewModelTest` — 13 тестов: restore с root id и без,
  недоступная папка не меняет настройки, cancel, успешный выбор (uri + root id + сброс
  `last_scan_at`), `treeDocumentId == null`, падение `treeDocumentId`, отказ в разрешении,
  недоступное дерево, ошибки чтения/записи.
- unit (JVM, pure): `FolderSettingsTest` — дефолты, null root id, copy.
- unit (JVM, real DataStore + TemporaryFolder, **запустится при наличии SDK**):
  `DataStoreFolderSettingsRepositoryTest` — дефолты, round-trip uri/root id, null root id,
  `last_scan_at`, сброс при новой папке. Robolectric не требуется, Android-контекст не нужен.
- instrumented — не добавлялись (DataStore-путь покрыт JVM-тестом выше).

## Риски

- DataStore-тест использует `PreferenceDataStoreFactory` с tmp-файлом; при обновлении
  DataStore API проверить сигнатуру `create(produceFile=…)`.
- `folder_root_id` — «сырой» id (`primary:Org`, может содержать `/`); преобразование в имя
  каталога зеркала — ответственность T-016/T-013 (см. KDoc `FolderSettings`).
- Если провайдер не отдаёт tree document id, root id = null; T-013 должен предусмотреть
  fallback-идентификатор корня.

## Зависимости

От: T-011. На: T-013, T-015.

## Оценка сложности

M

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/core/settings/` (`FolderSettings`, репозиторий, DataStore)
- `app/src/main/java/com/example/andromacs/core/io/` (`FolderAccess`, `SafFolderAccess`)
- `app/src/main/java/com/example/andromacs/feature/files/` (`FolderSetupState`, `FolderSetupViewModel`)
- `app/src/test/java/com/example/andromacs/...` (тесты)
- `docs/adr/0011-*`, `docs/OPEN-QUESTIONS.md`, `docs/DECISIONS.md`, S-002, T-013

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-28 | Создано (bootstrap-декомпозиция M1) |
| 2026-10-29 | T-011 реализовал `folder_uri` + восстановление при старте. |
| 2026-10-29 | T-012: `folder_root_id`, `last_scan_at`, API для T-013, тесты на fake и реальном DataStore; OQ-012 закрыт ADR-0011. Статус `todo` → `done` (Android-сборка не проверена — нет SDK). |
