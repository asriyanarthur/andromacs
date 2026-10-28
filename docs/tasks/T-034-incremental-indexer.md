# T-034: Инкрементальный индексатор из зеркала (M5)

- **ID:** T-034
- **Статус:** done (JVM-индексатор проверен; WorkManager/Room-обвязка не проверены — нет SDK)
- **Milestone:** M5
- **Связь со спецификацией:** S-006

## Контекст

Индексация не должна блокировать UI и не должна перечитывать неизменённые файлы.
Зеркало уже содержит fingerprint/size/mtime, парсер умеет читать документ, a
`IndexDao.replaceFile` даёт транзакционную замену строк файла.

## Что сделано (2026-10-29)

### Чистый индексатор (`:core:parser`)

`OrgIndexer` за интерфейсами (без Room/Android/FileFingerprint):

- вход: `List<IndexFile>` (`relativePath`, sha256, size, mtime) + `OrgIndexStore` +
  `OrgIndexDocumentReader` + `OrgIndexFingerprintSource`;
- для каждого файла:
  - fingerprint совпал с предыдущим `org_files` → **SKIP без чтения документа**;
  - новый/изменённый → прочитать `OrgDocument`, смаппить в `OrgIndexRows`, вызвать
    `store.replaceFile` (Room `@Transaction`);
  - перед записью **re-check** фактического fingerprint в зеркале; файл изменился →
    ничего не писать, ошибка «will retry», строка остаётся старой; файл исчез → удалить
    строку;
- после прохода удалить строки, чьих путей больше нет в зеркале;
- `onProgress(IndexProgress)` на каждый файл; `isCancelled` проверяется между файлами и
  перед записью; отмена возвращает `IndexResult(cancelled = true)`;
- ошибка чтения/записи одного файла попадает в `IndexResult.errors`, остальные
  обрабатываются дальше;
- `IndexResult(indexed, skipped, removed, errors, cancelled)`.

Решение: JVM-индексатор **синхронный** — не добавляет `kotlinx-coroutines` в
`:core:parser`; отмена — явный callback, Room-адаптер выполняет suspend DAO через
`runBlocking` на IO-диспетчере. Это сохраняет отсутствие новых зависимостей.

### Android-обвязка (`:app/core/index`)

- `SafOrgIndexer`: settings → rootId → `FileStateStore` (список файлов) → `OrgIndexer`;
  читает документы из **зеркала**, re-check делает по фактическим байтам mirror-файла;
  работает под общим `AppContainer.mirrorMutex` и на `Dispatchers.IO`.
- `RoomOrgIndexStore`: `IndexDao` → `OrgIndexStore`; `getAllFiles`/`replaceFile`/
  `deleteFile`.
- `IndexWorker` (`CoroutineWorker`, unique one-off work `andromacs-org-index`,
  `REPLACE`, backoff 30 s): запускает `SafOrgIndexer.index`; ошибки setup/provider →
  `Result.retry`; per-file ошибки не валят worker.
- `IndexStatusStore` + `IndexStatus` (`running/processed/total/indexed/skipped/removed/
  errors/errorMessage/finishedAt`) — отдельный поток для T-036.
- `IndexScheduling` (`IndexScheduler` + `NoOpIndexScheduling`).

### Когда запускается

- после foreground `FolderSync.sync` в `FolderSetupViewModel` — `indexScheduling.enqueue()`;
- после background `MirrorSyncWorker.sync` — `enqueue()`;
- после успешного save/capture/`USE_MINE`/`KEEP_THEIRS`/`COPY` через callback
  `SafSavePipeline.onIndexInvalidated`.

Очередь уникальная (`REPLACE`), поэтому sync/save-всплеск схлопывается в один проход.
Индексация сериализуется с sync/save через `mirrorMutex`.

### Тесты (факт)

`OrgIndexerTest` — **8 тестов** с in-memory fake-индексом:

- неизменённый fingerprint → skip, **0 чтений**;
- new/modified → replace, корректный sha/заголовок;
- deleted → remove;
- fingerprint изменился во время чтения → нет записи, есть error;
- файл исчез во время чтения → удаление строки;
- отмена между файлами → cancelled, оставшиеся не читаются;
- ошибка чтения одного файла → остальные индексируются;
- пустой вход → очистка stale-строк.

Итог: `:core:parser:test` — **122 теста, 0 ошибок** (было 114; +8).
`:core:io` 200, `:core:editor` 41.

App/Room/WorkManager-обвязка **не компилировалась и не запускалась** (нет SDK).

## Acceptance criteria

- AC-1: повторная индексация не трогает неизменённые файлы (0 чтений) — ✅ JVM.
- AC-2: изменённый/удалённый файл обновляет/удаляет только свои строки — ✅ JVM
  (`replaceFile` транзакционный из T-033; Room не запускался).
- AC-3: индексация фоном, UI не блокируется — ✅ по дизайну (WorkManager), не проверено.
- AC-4: re-check перед записью; устаревший результат не пишется — ✅ JVM.
- AC-5: ошибки/отмена не оставляют частично обновлённый файл — ✅ JVM (replaceFile
  транзакционный; отмена между файлами).

## Definition of done

- Стандарт; S-006/STATE/BACKLOG/CHANGELOG/roadmap обновлены.
- `./scripts/check.sh` ✅ (JVM; Android SKIP).
- Room/WorkManager-обвязка честно помечена unverified; дерево чистое.

## Необходимые тесты

- unit JVM: fake-индекс, skip/new/modified/deleted, re-check, cancel, errors, empty — ✅ 8.
- Robolectric/worker: не запускались; нужен SDK.

## Риски

- Room/WorkManager/SafOrgIndexer не компилировались; SQL/DAO/WorkManager поведение
  выявит SDK-прогон (`:app:kspDebugKotlin`, `:app:testDebugUnitTest`).
- `runBlocking` в Room-адаптере блокирует IO-поток на время DAO-вызова; индекс идёт
  последовательно, это осознанный компромисс без новой зависимости.
- Индекс не хранит rootId: при смене папки относительные пути могут смешаться. Очистка
  индекса при смене папки — отдельное решение (T-035/настройки).
- Если mirror-файл меняется между parse и re-check, файл остаётся старым в индексе до
  следующего прохода (явная ошибка, без «полузаписи»).
- Ошибки отдельных файлов не повторяются автоматически до следующего enqueue.

## Зависимости

От: T-033. На: T-035.

## Оценка сложности

M

## Затронутые файлы

- `core/parser/.../{OrgIndexer}.kt` (+`OrgIndexerTest`)
- `app/.../core/index/{IndexStatus,IndexScheduling,IndexScheduler,SafOrgIndexer,IndexWorker}.kt`
- `app/.../core/database/IndexEntityMapper.kt`
- `app/.../app/AppContainer.kt`, `core/mirror/{SafSavePipeline,MirrorSyncWorker}.kt`,
  `feature/files/FolderSetupViewModel.kt`, `MainActivity.kt`
- docs/05/06/S-006/STATE/BACKLOG/CHANGELOG/roadmap

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M5 по S-006) |
| 2026-10-29 | Реализовано: `OrgIndexer` + fake-тесты 8 (parser 122), `SafOrgIndexer`/`IndexWorker`/`IndexStatus`, enqueue после sync/save; Room/WorkManager не проверены (нет SDK). |
