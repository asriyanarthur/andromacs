# T-020: Фоновая синхронизация зеркала (WorkManager)

- **ID:** T-020
- **Статус:** done (чистая политика проверена на JVM; Worker/API WorkManager не запускались — нет SDK)
- **Milestone:** M2
- **Связь со спецификацией:** S-003
- **Связанные ADR:** 0002, 0003, 0009

## Контекст

Sync нужно выполнять и без UI. WorkManager уже был в зависимостях; добавлены worker,
планировщик, `mirror_enabled` и общий статус для UI.

## Что сделано (2026-10-29)

### `MirrorSyncWorker` (`:app`, `core.mirror`)

`CoroutineWorker`:

1. читает `folder_uri`/`folder_root_id`/`mirror_enabled` из `FolderSettingsRepository`;
2. `mirror_enabled=false` или нет папки → `Result.success()` без работы;
3. проверяет доступ (`FolderAccess.checkAccess`):
   - `PERMISSION_DENIED`/`FOLDER_MISSING` → статус + `Result.failure()` (без retry: пока
     пользователь не выберет папку/не подключит носитель, повтор бессмыслен);
   - `PROVIDER_ERROR` → статус + `Result.retry()` (транзиентная ошибка провайдера);
4. при отсутствии `folder_root_id` пытается получить его из uri; если не вышло —
   публикует `rootIdMissing` и возвращает success (зеркало невозможно, но SAF-данные целы);
5. выполняет `SafMirrorSyncEngine.sync(folderUri, rootId)` (скан + merge scan warnings),
   публикует `MirrorStatus` и возвращает success;
6. `IOException`/provider-ошибки → `Result.retry()` (экспоненциальный backoff задан
   планировщиком: 30 с, WorkManager min 10 с); неизвестные ошибки → `Result.failure()`;
7. `CancellationException` **пробрасывается**, не считается ошибкой sync.

Worker использует `AndromacsApplication.container`, поэтому видит те же настройки,
`MirrorStore`, engine и status flow, что и UI.

### Планировщик (`MirrorSyncScheduler`)

- `PERIODIC_WORK_NAME` — unique periodic work, дефолт **6 часов**
  (`PERIODIC_INTERVAL_HOURS`; WorkManager минимум 15 минут), `ExistingPeriodicWorkPolicy.UPDATE`.
- `MANUAL_WORK_NAME` — unique one-time work, `ExistingWorkPolicy.REPLACE`.
- Оба: `BackoffPolicy.EXPONENTIAL`, 30 с.
- `onFolderSelected()` — schedule periodic; `onMirrorEnabledChanged(false)`/`onFolderCleared()`
  — cancel both.
- При успешном выборе папки/восстановлении доступной папки ViewModel вызывает
  `onFolderSelected`; при `NoFolder`/`FolderUnavailable` — `onFolderCleared`; после
  повторного доступа — снова schedule.
- Включение `mirror_enabled` при выбранной папке дополнительно ставит manual sync.

### Сериализация sync (решение)

- Один экземпляр `SafMirrorSyncEngine` в application-level `AppContainer`; внутри —
  `Mutex` вокруг **всего** sync (foreground ViewModel и worker).
- Плюс unique WorkManager names: periodic (UPDATE) и manual (REPLACE) не дублируются.
- Итог: параллельных записей в зеркало/manifest нет. Foreground «Обновить» по-прежнему
  делает скан+sync сразу (список обновляется), worker сериализуется с ним мьютексом.
- Отдельный `ForegroundInfo`/notification не добавлялся: нет новых разрешений и
  уведомлений; WorkManager выполняет sync как обычную фоновую работу.

### Результат для UI (решение)

- `MirrorStatusStore` — process-wide `StateFlow<MirrorStatus?>` в `AppContainer`;
  worker и ViewModel публикуют туда (`MirrorStatus` перенесён в `core.mirror`).
- После перезапуска процесса статус пуст; следующий foreground scan/sync его восстановит.
  Персистентный compact-status в DataStore не добавлялся: detail-данные (old/new hash)
  всё равно приходят из sync, а `last_scan_at` уже хранится.
- ViewModel `mirrorStatus` теперь читает тот же store, поэтому фоновый sync обновляет
  заголовок списка.

### `mirror_enabled` (DataStore, default true)

- `FolderSettings.mirrorEnabled`, `FolderSettingsRepository.writeMirrorEnabled`,
  ключ `mirror_enabled` в существующем DataStore Preferences.
- UI: `Switch` «Фоновая синхронизация» в заголовке списка; выключение отменяет
  periodic/manual, включение планирует periodic и (при папке) manual sync.
- Foreground-скан/refresh продолжает синхронизировать зеркало даже при выключенном
  фоновом режиме — это ручное действие пользователя.

### Android-обвязка / DI

- `AndromacsApplication` владеет `AppContainer`; MainActivity и worker используют один
  контейнер (engine + mutex + status store + settings).
- Manifest: добавлен `android:name=".AndromacsApplication"`, **новых разрешений нет**.
- WorkManager default-init (androidx.startup) без кастомной Configuration.

## Acceptance criteria

- AC-1: Worker выполняет sync без UI; повторный запуск не дублируется (unique work). —
  Реализовано планировщиком + mutex; на устройстве **не проверено** (нет SDK).
- AC-2: Отмена/недоступная папка → RETRY/отмена без краша. — Политика:
  permission/missing → failure, provider/IO → retry, cancellation → rethrow. Покрыто
  JVM-тестами политики; worker-обвязка не запускалась.
- AC-3: unit-тесты worker-логики (fake engine). — Чистая логика вынесена в
  `MirrorSyncDecisionPolicy` в `:core:io` и покрыта 9 тестами. Сам `MirrorSyncWorker`
  нельзя выполнить без Android SDK/WorkManager; честно помечено.

## Definition of done

- AC реализованы (Worker/WorkManager не проверены на устройстве).
- `:core:io:test` — ✅ 160 тестов, 0 ошибок (17 классов; +9 T-020).
- `scripts/check.sh` — ✅ exit 0, Android-часть честно SKIP.
- App-тесты (ViewModel/DataStore) написаны, но не запускались.
- Документы обновлены; M2 закрыт.

## Необходимые тесты

- unit (`:core:io`, **выполнены**): `MirrorSyncDecisionPolicyTest` (9) — disabled/no
  folder/Proceed, access failure vs retry, IO retry, permanent/unknown failure,
  cancellation → no decision.
- unit (`:app`, **не запущены**): `FolderSetupViewModelTest` (+4: mirror_enabled load,
  toggle+schedule, pick schedule, no-folder cancel), `DataStoreFolderSettingsRepositoryTest`
  (+1: mirror_enabled default/roundtrip).
- Worker/WorkManager (`TestListenableWorkerBuilder` и т.п.) — **не запускались**: нужен
  Android SDK/эмулятор; в этом окружении невозможно. Логика решения вынесена и покрыта.
- Instrumented/device: фоновый запуск, periodic 6h, backoff, отмена — за рамками.

## Риски

- WorkManager-специфика (unique work, UPDATE, backoff, Doze) не проверена на устройстве.
- Процессный `MirrorStatusStore` теряет статус при смерти процесса; после запуска
  foreground scan восстанавливает его.
- Worker и foreground sync сериализуются в одном процессе; отдельный процесс/несколько
  WorkManager-процессов не рассматривались (default single-process).
- `mirror_enabled` выключен, но foreground refresh всё равно синхронизирует зеркало —
  это осознанно (ручное действие), отражено в UI-подписи «Фоновая синхронизация».
- Если папка недоступна, periodic работа отменяется при старте/потере доступа; при
  восстановлении — планируется заново. Если приложение не открывали, WorkManager может
  выполнить старую работу один раз и вернуть failure (без бесконечного retry).
- Android-обвязка (Application/Worker/Scheduler) не компилировалась в этом окружении.

## Зависимости

От: T-018. На: M3+.

## Оценка сложности

M

## Затронутые файлы

- `core/io/.../mirror/MirrorSyncDecision.kt` + тест
- `app/.../core/mirror/{MirrorSyncWorker,MirrorSyncScheduler,MirrorScheduling,MirrorStatus,MirrorStatusStore}.kt`
- `app/.../AndromacsApplication.kt`, `MainActivity.kt`, `app/AppContainer.kt`, `AndroidManifest.xml`
- `app/.../core/settings/*`, `app/.../feature/files/*`, `strings.xml`, тесты

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-28 | Создано (bootstrap-декомпозиция M2) |
| 2026-10-29 | Реализовано: `MirrorSyncWorker`, `MirrorSyncScheduler` (unique periodic 6ч/manual, EXPONENTIAL 30с), `MirrorSyncDecisionPolicy` (+9 JVM-тестов), `mirror_enabled` + UI switch, общий `MirrorStatusStore`, application-level DI, mutex в `SafMirrorSyncEngine`. M2 закрыт. Android-часть не проверена (нет SDK). |
