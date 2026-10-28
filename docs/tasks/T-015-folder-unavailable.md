# T-015: Обработка недоступной/отозванной папки

- **ID:** T-015
- **Статус:** done (Android-сборка и запуск не проверены — нет SDK)
- **Milestone:** M1
- **Связь со спецификацией:** S-002 (US-19, edge cases, AC-4)

## Контекст

Папка может быть удалена, накопитель отключён, а persistable-разрешение — отозвано.
Приложение обязано перейти в понятное состояние без крашей и без удаления файлов,
зеркала и настроек.

## Что сделано (2026-10-29)

- **`:core:io` — чистый маппинг ошибок доступа**
  - `FolderAccessProblem`: `PERMISSION_DENIED`, `FOLDER_MISSING`, `PROVIDER_ERROR`.
  - `FolderAccessCheck`: `Accessible` / `Inaccessible(problem)`.
  - `FolderAccessErrors.classify(Throwable?)`: `SecurityException` → revoked,
    `FileNotFoundException`/`IllegalArgumentException` → missing,
    `IOException` → provider error, прочее/`null` → не access-ошибка.
  - 7 JVM-тестов `FolderAccessErrorsTest` (реально выполнены).
- **Android-слой**
  - `FolderAccess.checkAccess(uri): FolderAccessCheck` вместо булева `isAccessible`.
  - `SafFolderAccess.checkAccess`: нет content-uri → `FOLDER_MISSING`; нет persisted
    read-grant → `PERMISSION_DENIED`; `query` вернул `null`/бросил → классификация
    (`PROVIDER_ERROR`/`SECURITY`/`MISSING`). Всё на `Dispatchers.IO`.
- **UI-состояние**
  - Новое `FolderSetupState.FolderUnavailable(folderUri, rootId, problem)` — отдельно
    от `NoFolder` (ничего не выбрано) и `Error` (не-access сбой скана).
  - Экран «Папка недоступна»: объяснение по причине (отозван доступ / папка не найдена /
    ошибка провайдера), uri, «Повторить» и «Выбрать другую папку».
- **Обнаружение**
  - при старте (`restoreSavedFolder`): checkAccess → `FolderUnavailable` вместо `NoFolder`;
  - при `refresh`: access-check перед сканом; отказ → `FolderUnavailable`;
  - при скане: access-исключения (`SecurityException`, `IOException` провайдера и т.п.)
    классифицируются в `FolderUnavailable`, прочие — в `Error`;
  - при возврате в приложение: `MainActivity.onResume()` → `FolderSetupViewModel.recheckAccess()`.
    ViewModel поднят на уровень Activity (`ViewModelProvider`), поэтому не нужна
    зависимость `lifecycle-runtime-compose`; проверка лёгкая (один запрос на IO), не
    пересканирует при валидном доступе и пропускается, пока идёт скан.
- **OQ-011 — закрыт.** При недоступности `folder_uri`, `folder_root_id`, `last_scan_at`
  **не стираются и не пересчитываются**; ничего не пишется. «Выбрать другую папку»
  штатно перезаписывает выбор. Покрыто ViewModel-тестами (настройки сравниваются до/после).
- Новых разрешений/зависимостей нет; файлы и зеркало не трогаются.

## Acceptance criteria

- AC-1: Отозванное разрешение → экран недоступности, без краша и без удаления файлов. —
  Реализовано; на устройстве **не проверено** (нет SDK/эмулятора).
- AC-2: Удалённая папка → понятное сообщение. — Реализовано (`FOLDER_MISSING` +
  отдельный текст); на устройстве не проверено.
- AC-3: unit-тест маппинга ошибок доступа → UI-состояния. — `FolderAccessErrorsTest`
  (7 тестов) + ViewModel-тесты переходов; маппер выполнен на JVM.

## Definition of done

- AC реализованы (с оговоркой о проверке на устройстве).
- `:core:io:test` — ✅ 61 тест, 0 ошибок (8 классов; +7 `FolderAccessErrorsTest`).
- `scripts/check.sh` — ✅ exit 0, Android-часть честно SKIP.
- Документы обновлены; коммиты Conventional Commits.

## Необходимые тесты

- unit (`:core:io`, **выполнены**): `FolderAccessErrorsTest` — 7 тестов классификации
  и `Inaccessible`-обёртки.
- unit (`:app`, **не выполнены** — нужен SDK): `FolderSetupViewModelTest` — 31 тест,
  добавлены: недоступная папка → `FolderUnavailable` с сохранением настроек; missing/
  provider/security проблемы; access-ошибка при скане; generic-ошибка остаётся `Error`;
  `recheckAccess` (revoked → unavailable, valid → без перескана, recovery → re-scan,
  без папки → no-op); refresh из `FolderUnavailable`.
- instrumented (`:app`, **не запускались**): `FolderSetupScreenTest` — 10 тестов,
  добавлен экран недоступной папки с «Повторить». Отзыв разрешения на реальном
  эмуляторе (S-002 TC-3) — за рамками окружения.

## Риски

- `checkAccess` делает один запрос к провайдеру; при `onResume` это лёгкая, но не
  бесплатная операция. Если станет заметно — кэшировать/проверять реже (M2).
- Некоторые провайдеры могут вернуть пустой курсор для удалённого дерева вместо
  исключения — тогда папка выглядит доступной и скан даёт пустой список; на устройстве
  не проверялось.
- `onResume`-проверка не пересканирует папку при валидном доступе (только доступность);
  актуализация списка — вручную «Обновить» или M2-синхронизация.
- `folder_root_id`/`last_scan_at` сохраняются намеренно (OQ-011); при долгой
  недоступности UI показывает старый uri — это ожидаемо.

## Зависимости

От: T-012, T-013. На: M2 (T-016).

## Оценка сложности

S

## Затронутые файлы

- `core/io/src/main/java/com/example/andromacs/core/io/FolderAccessCheck.kt` + тест
- `app/.../core/io/{FolderAccess,SafFolderAccess}.kt`
- `app/.../feature/files/{FolderSetupState,FolderSetupViewModel,FolderSetupScreen}.kt`
- `app/.../MainActivity.kt`, `app/src/main/res/values/strings.xml`
- `app/src/test/.../FolderSetupViewModelTest.kt`, `app/src/androidTest/.../FolderSetupScreenTest.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-28 | Создано (bootstrap-декомпозиция M1) |
| 2026-10-29 | Реализовано: `FolderUnavailable` + причины, `FolderAccessErrors` в `:core:io`, `checkAccess`, проверка на старте/refresh/скане/onResume, экран с «Повторить»/«Выбрать другую папку», OQ-011 закрыт. Статус `todo` → `done`. Android-сборка не проверена (нет SDK). |
