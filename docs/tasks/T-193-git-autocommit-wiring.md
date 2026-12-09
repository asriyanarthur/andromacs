# T-193: Автокоммит при сохранении и после синка + настройка «История версий»

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-193
- **Статус:** `done` (2026-11-15; check.sh SUCCESS, `:app` 459/0, +12 новых
  тестов; отклонение: хук `onSynced` в `SafMirrorSyncEngine` уже был — его
  вызов вынесен наружу `syncMutex.withLock` (AC-3))
- **Milestone:** M42
- **Связь со спецификацией:** S-035 (FR-B, FR-C, FR-D, FR-H, FR-I; TC-2, TC-3; AC-2, AC-3, AC-7)

## Контекст

T-192 дал чистый модуль `:core:git` (`GitHistory`, `JGitHistory.open(gitDir,
workTree)`, `commitAll/history/content/reset`, результаты sealed — рабочие
ошибки не бросаются). Эта задача подключает его в `:app`: автокоммит по двум
триггерам (сохранение — с дебаунсом; синк зеркала — немедленно), настройка
DataStore + тумблер в Settings, журнал/perf. UI-экрана версий здесь НЕТ
(T-194).

Точки, найденные разведкой (проверить актуальность чтением кода):
- Ворота сохранений: `app/src/main/java/com/example/andromacs/core/mirror/SafSavePipeline.kt:45-55` —
  конструктор с коллбэками `onIndexInvalidated: () -> Unit` и
  `onMirrorChanged: suspend (rootId, relativePath) -> Unit`; вызываются после
  успеха всех операций (`save:66-67`, `resolve:89-90`, `saveCopy:106-107`,
  `capture:136-140`, `captureTemplate:180-181`, `refile:232-239`). Через них
  же идут properties/clock/refile-репозитории.
- Wiring: `app/.../app/AppContainer.kt:498-514` — `safSavePipeline by lazy`,
  лямбда `onMirrorChanged = { rootId, _ -> applicationScope.launch { logReconcile("save", emacsMirrorIndexer.onFileSaved(rootId)) } }`
  (relativePath сейчас игнорируется — задействовать).
- Синк: `app/.../core/mirror/SafMirrorSyncEngine.kt` (`sync`/`syncLocked`,
  ~:44-119; есть/должен быть хук `onSynced(rootId)` — если хука нет, добавить
  коллбэк в конструктор по образцу SafSavePipeline, не меняя публичного
  поведения); создаётся в `AppContainer.kt:439-453`. Триггеры синка:
  WorkManager периодика 6 ч (`MirrorSyncScheduler`/`MirrorSyncWorker`),
  передний план (`MainActivity.onStart` → `syncInBackground(force=true)`,
  T-128), «Обновить список», `FolderObserver` (debounce 2 с).
- Мьютекс: `AppContainer.kt:435-436` `val mirrorMutex` — git-операции под
  ним НЕ выполнять (свой `gitMutex`).
- Настройки: `app/.../settings/DataStoreFolderSettingsRepository.kt` —
  `object Keys` (:104-122), паттерн boolean-ключа `mirror_enabled`
  (`MIRROR_ENABLED_NAME`/`booleanPreferencesKey`/чтение `?: true`/
  `writeMirrorEnabled` через `dataStore.edit`); `FolderSettings.kt:26-34`;
  интерфейс `FolderSettingsRepository.kt:16-63`.
- Тумблер в UI: `app/.../feature/settings/SettingsScreen.kt:236-251` —
  Row+Switch паттерн `emacs-enabled`; `SettingsViewModel.kt`,
  `SettingsUiState :36-80`.
- Журнал: `app/.../core/logging/AppLog.kt:11-49` — `event/counter/measure/measureSuspend`
  (пример: `EditorViewModel.kt:677-685`).
- Пути: зеркало — `AndroidMirrorStore.create(context)` → `filesDir/mirror`,
  корень root — `MirrorStore` (`mirror/<rootIdToDirName(rootId)>`,
  `MirrorRootId.kt:32-47`); gitdir — `File(context.filesDir, "git/<тот же rootIdDir>")`.

## Описание работы

1. **Зависимость**: `app/build.gradle.kts` — `implementation(project(":core:git"))`.
2. **`GitVersioning`** — новый класс `app/.../core/git/GitVersioning.kt`:
   - конструктор: `context`/`filesDir`, `folderSettingsRepository`,
     `mirrorStore` (или резолвинг root-каталога зеркала тем же путём, что
     `SafSavePipeline.prepare():257-298`), `scope: CoroutineScope`,
     `ioDispatcher`, `debounceMillis = 30_000`;
   - внутри: `gitMutex: Mutex`; ленивый `GitHistory` на текущий root
     (gitdir `filesDir/git/<rootIdDir>`, worktree — корень зеркала root);
     при смене rootId — переоткрытие; история недоступна (нет папки /
     `mirror_enabled=false` / `git_history_enabled=false`) → все операции
     no-op;
   - `onSaved(rootId: String, relativePath: String)` — отметить dirty
     (накопить пути) → (пере)запустить debounce-job: через `debounceMillis`
     тишины → `commitNow(trigger="save", message="save: <≤3 пути, далее … +N>")`;
   - `onSynced(rootId: String)` — отменить debounce, немедленно
     `commitNow(trigger="sync", message="sync")`;
   - `flush()` — немедленный коммит, если есть dirty (вызывается из
     `MainActivity.onStop`);
   - `commitNow`: `gitMutex.withLock { withContext(ioDispatcher) { … } }`,
     весь вызов в `AppLog.measureSuspend("perf.git.commit", attributes=mapOf("trigger" to trigger))`,
     результат `NothingToCommit` — тихо; `Corrupt`/`Failed` →
     `AppLog.event("git.error", attributes=…)` — НИКАКИХ исключений наружу и
     никакого влияния на save/sync (FR-H);
   - публичные методы для T-194: `history(relativePath, limit)`,
     `content(relativePath, hash)`, `commitNowSync(...)`/`resetHistory()` —
     под тем же `gitMutex`, с `perf.git.history`/`perf.git.content`;
   - чтение настроек (`git_history_enabled`, `mirror_enabled`, `folder_root_id`)
     — `readFolderSettings()` перед каждой операцией (дёшево) или кэшем с
     инвалидацией — на усмотрение, но выключение настройки должно
     останавливать коммиты без перезапуска приложения.
3. **Wiring в `AppContainer`**:
   - `private val gitVersioning: GitVersioning by lazy { … }` + публичный
     геттер (нужен T-194);
   - лямбда `onMirrorChanged` в `safSavePipeline` (:498-514): добавить
     `gitVersioning.onSaved(rootId, relativePath)` (relativePath больше не
     игнорируется; порядок — после/параллельно с emacs-индексацией, не
     блокируя её);
   - синк: передать в `SafMirrorSyncEngine` хук
     `onSynced = { rootId -> gitVersioning.onSynced(rootId) }` (если хука
     нет — добавить параметр конструктора с дефолтом `{}` и вызвать после
     успешного `sync`, НЕ внутри `mirrorMutex.withLock`, чтобы не
     удлинять критическую секцию);
   - `MainActivity` — в существующий `onStop` (рядом с :112-117) добавить
     `container.gitVersioning.flush()`.
4. **Настройка `git_history_enabled`** (паттерн `mirror_enabled`):
   - `Keys`: `GIT_HISTORY_ENABLED_NAME = "git_history_enabled"` +
     `booleanPreferencesKey`; чтение в `readFolderSettings()` с дефолтом
     `?: true`; `writeGitHistoryEnabled(enabled)` — `dataStore.edit`;
   - поле `gitHistoryEnabled: Boolean = true` в `FolderSettings`;
   - метод в интерфейсе `FolderSettingsRepository`;
   - `SettingsUiState` + `SettingsViewModel` (load/toggle) + тумблер
     «История версий» в `SettingsScreen` (Row+Switch, testTag
     `git-history-enabled`, подпись-пояснение «Локальная git-история
     org-файлов: автокоммит при сохранении и синхронизации»);
   - строковые ресурсы — в ru-ресурсы (основной язык UI).
5. **Журнал/perf** (FR-I): `perf.git.commit{trigger}`, `perf.git.history`,
   `perf.git.content` (measureSuspend); `git.error{operation, reason}`;
   событий `ui.versions.*` в этой задаче нет (T-194).
6. **Тесты** (TC-2, TC-3) — `app/src/test/java/...`:
   - `GitVersioningTest` (Robolectric или чистый JVM с tempdir — как
     удобнее существующему контуру `:app`; JGit настоящий, gitdir/worktree —
     temp-каталоги; `kotlinx-coroutines-test` StandardTestDispatcher для
     дебаунса): серия `onSaved` → один коммит после advance на 30 с;
     `onSynced` → немедленный коммит; `flush` → коммит без ожидания;
     `git_history_enabled=false` → коммитов нет; `mirror_enabled=false` →
     коммитов нет; `Corrupt`-репо → `git.error`, вызывающий поток жив;
     сообщение `save:` с ≤3 путями и `… +N`;
   - `SettingsViewModelTest` — +кейсы нового тумблера (паттерн emacs);
   - `DataStoreFolderSettingsRepositoryTest` — +ключ (дефолт true,
     запись/чтение).

## Acceptance criteria

- AC-1: после успешного сохранения в истории root появляется коммит
  `save: <path>` (дебаунс 30 с, серия схлопывается; onStop-флаш работает) —
  покрыто unit-тестами.
- AC-2: после синка зеркала — коммит `sync` (нет изменений → коммита нет) —
  unit-тесты.
- AC-3: git-операции не выполняются внутри `mirrorMutex` и не влияют на
  результат save/sync; исключение JGit → только `git.error` в журнале.
- AC-4: настройка `git_history_enabled` (дефолт true) + тумблер в
  SettingsScreen (testTag `git-history-enabled`); выключение прекращает
  коммиты без перезапуска.
- AC-5: `perf.git.commit{trigger}` виден в журнале; `scripts/check.sh` —
  SUCCESS; существующие тесты (включая `FolderSetupViewModelTest`,
  `SettingsViewModelTest`) не сломаны.

## Definition of done

- AC выполнены; `./scripts/check.sh` зелёный
  (`JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk"`).
- CHANGELOG.md обновлён.
- **НЕ редактировать** `docs/STATE.md`, `docs/BACKLOG.md`, `docs/tasks/*`,
  `docs/specs/*`; **не коммитить** (`git commit` — primary после ревью);
  **не запускать** Maestro/эмулятор; демоны Gradle не останавливать.

## Необходимые тесты

- Unit `:app` (список в п.6). E2E — в T-195, здесь не запускать.

## Риски

- Хук `onSynced` может отсутствовать или вызываться внутри `mirrorMutex` →
  добавить/вынести наружу секции (иначе коммит удлиняет синк).
- Дебаунс-джобы в `applicationScope` — не терять отмену при смене rootId.
- Чтение настроек на каждый коммит — держать дешёвым (одна `readFolderSettings`).

## Зависимости

- От: T-192; на: T-194 (использует `GitVersioning`), T-195.

## Оценка сложности

M (1–2 дня)

## Затронутые файлы

- `app/build.gradle.kts`
- `app/src/main/java/com/example/andromacs/core/git/GitVersioning.kt` (новый)
- `app/src/main/java/com/example/andromacs/app/AppContainer.kt`
- `app/src/main/java/com/example/andromacs/core/mirror/SafMirrorSyncEngine.kt` (хук onSynced)
- `app/src/main/java/com/example/andromacs/MainActivity.kt` (onStop-флаш)
- `app/src/main/java/com/example/andromacs/settings/DataStoreFolderSettingsRepository.kt`,
  `FolderSettings.kt`, `FolderSettingsRepository.kt`
- `app/src/main/java/com/example/andromacs/feature/settings/SettingsScreen.kt`,
  `SettingsViewModel.kt`; строковые ресурсы
- тесты `app/src/test/java/...`
- `CHANGELOG.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-15 | Создано (primary, по S-035/ADR-0022) |
| 2026-11-15 | Реализовано executor'ом: GitVersioning + триггеры save/sync/flush, настройка git_history_enabled, 12 тестов; статус done |
