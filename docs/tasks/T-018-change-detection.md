# T-018: Детекция изменений и внешний конфликт

- **ID:** T-018
- **Статус:** done (чистая логика проверена на JVM; Android-обвязка не собиралась — нет SDK)
- **Milestone:** M2
- **Связь со спецификацией:** S-003
- **Связанные ADR:** 0002, 0003, 0009

## Контекст

Нужен sync SAF → зеркало: копировать только изменённое, не перечитывать неизменённое,
фиксировать удаления и внешние изменения, не ломать manifest при отмене/ошибке.

## Что сделано (2026-10-29)

### `:core:io` — движок и поддержка

- **`OrgFileSummary.documentId`** — скан (T-013) теперь сохраняет SAF document id,
  чтобы sync мог открыть содержимое (`DocumentsContract.buildDocumentUriUsingTree`).
  Поле nullable и с дефолтом, UI/тесты не затронуты.
- **`MirrorSyncEngine`** (`core.io.mirror`), полностью JVM-тестируемый:
  1. загружает manifest (`FileStateStore`);
  2. если у файла совпадают **size и mtime** с manifest — берёт прежний fingerprint,
     содержимое **не читается** (быстрый путь);
  3. для новых/изменившихся по метаданным — открывает SAF-поток и стримит в
     **staged**-копию зеркала, одновременно считая SHA-256 (`StreamCopy.copyHashing`,
     один проход по SAF);
  4. `FileChangeDetector` классифицирует ADDED/MODIFIED/UNCHANGED/DELETED;
  5. ADDED/MODIFIED — `StagedMirrorWrite.commit()` (atomic replace), затем
     `FileStateStore.upsert(...)` **по одному файлу** (atomic per file), revision растёт;
     UNCHANGED с изменённым mtime — staged-копия выбрасывается, `updateMetadata`
     обновляет mtime **без bump'а revision**; DELETED — в результат;
  6. в конце `removeAll(deleted)` — один атомарный write manifest.
- **`MirrorContentSource`** — `fun interface` чтения SAF-потока по `OrgFileSummary`;
  Android-реализация отдельно, тесты используют in-memory fake.
- **`MirrorStore.stageAtomically` + `StagedMirrorWrite`** — копия во временный sibling,
  digest (SHA-256+size), `commit()` (atomic move) / `close()` (discard). Прерывание
  чтения/записи не трогает текущий файл зеркала.
- **`FileStateStore.updateMetadata`** — mtime-only обновление без revision bump;
  **`removeAll`** — удаление нескольких записей одним write.
- **`MirrorSyncResult`**: `changes`, `copied` (TrackedFile с ревизиями), `unchanged`,
  `deleted`, `externalChanges`, `warnings`; **`MirrorSyncProgress`** — колбэк на файл.
- **Отмена**: `checkCancelled()` между файлами и перед commit; `CancellationException`
  пробрасывается, все незакоммиченные staged-копии удаляются в `finally`, уже
  завершённые файлы остаются консистентными (per-file upsert).
- **Ошибки**: файл исчез/недоступен/provider-ошибка → `MirrorSyncWarning`, файл
  пропускается, остальные копируются; предыдущая запись manifest сохраняется, чтобы
  детектор не принял её за DELETED.

### Политика DELETED (решение)

- Удалённый в SAF файл **убирается из manifest** (manifest описывает текущее состояние
  SAF) и попадает в `MirrorSyncResult.deleted`.
- **Файл зеркала не удаляется** — политика удаления/сирот оставлена T-019. При
  необходимости T-019 найдёт сироты, сравнив файлы зеркала с manifest.
- Повторный sync не рапортует то же удаление снова (идемпотентность).

### Внешнее изменение / конфликт (решение)

- `MODIFIED` при наличии предыдущей записи → `MirrorExternalChange(previous, current)`
  в результате. Зеркало обновляется из SAF (SAF — источник правды, ADR-0003), но факт
  внешнего изменения не теряется: T-019/UI решат политику. Полноценный конфликт
  (docs/07) требует ещё и «грязного» локального состояния — это M4, когда появится
  редактирование; в M2 такой сигнал — `externalChanges`.
- mtime-only изменение не считается внешним изменением (content hash тот же).

### `:app` — Android-обвязка (не проверена)

- `SafMirrorContentSource` — `contentResolver.openInputStream(buildDocumentUriUsingTree)`
  по `documentId` из скана.
- `SafMirrorSyncEngine` — `folderScanner.scan(...)` + `MirrorSyncEngine` на
  `Dispatchers.IO`, отмена через `ensureActive`, scan warnings объединяются с sync
  warnings.
- `AppContainer.mirrorSyncEngine` (lazy). Планировщик/WorkManager — T-020.
- **Не проверено:** нет Android SDK/эмулятора; на устройстве SAF-потоки и document id
  не тестировались.

## Acceptance criteria

- AC-1: Копируются только изменённые файлы; неизменённые не трогаются (проверка по
  mtime зеркала). — Реализовано: metadata fast path без чтения; mtime-only staged
  discard; тесты проверяют mtime зеркала и отсутствие `open()`.
- AC-2: Внешнее изменение обнаруживается. — `MODIFIED` + `MirrorExternalChange`;
  тест с изменением содержимого между sync'ами.
- AC-3: unit-тесты: copy-only-changed, added/deleted/modified, потоковый хэш на
  large-фикстуре. — `MirrorSyncEngineTest` (14) + `StreamCopyTest`/`MirrorStoreTest`/
  `FileStateStoreTest`; всё выполнено.

## Definition of done

- AC реализованы (Android-обвязка не проверена).
- `:core:io:test` — ✅ 130 тестов, 0 ошибок (14 классов; +20 T-018).
- `scripts/check.sh` — ✅ exit 0, Android-часть честно SKIP.
- Документы обновлены; коммиты Conventional Commits.

## Необходимые тесты

- `MirrorSyncEngineTest` (14): added, unchanged без чтения, mtime-only, modified +
  revision/external change, deleted (manifest removed, mirror kept, idempotent),
  unreadable, disappeared, stream failure, cancellation + next sync, progress,
  large fixture streaming hash, Unicode/empty, unsafe scan path, second sync no rewrite.
- `FileStateStoreTest` (+3): `updateMetadata` без bump'а, запрет content-change,
  `removeAll`.
- `MirrorStoreTest` (+2): staged digest/commit, discard.
- `StreamCopyTest` (+1): `copyHashing`.
- Instrumented — не требуются для чистой логики; Android SAF-обвязка — за рамками
  окружения (нет SDK).

## Риски

- Быстрый путь доверяет `size+mtime`; внешнее изменение, сохранившее оба, будет
  пропущено (mtime ненадёжен у части провайдеров). Для M2 это принятый компромисс
  (S-003 §10); усиление — M4/T-019.
- При `mtime == null` или несовпадении mtime файл читается на каждом sync (нет
  дешёвого признака); mtime-only обновляется в manifest, чтобы не повторяться.
- Все изменённые файлы сначала стримятся в staged-копии, потом коммитятся: пик диска
  ≈ размер изменённых файлов; при отмене staged удаляются.
- `state`/`mirror` не потокобезопасны; sync сериализуется `@Synchronized` в engine и
  `synchronized` в store, но не между процессами (в приложении один процесс).
- Android-провайдеры могут не отдавать `documentId`/стрим; тогда warning, файл не
  синхронизируется.
- Внешние изменения автоматически попадают в зеркало (источник правды — SAF); UI-политика
  T-019 ещё не реализована.

## Зависимости

От: T-017. На: T-019, T-020.

## Оценка сложности

L

## Затронутые файлы

- `core/io/src/main/java/.../core/io/mirror/{MirrorSync,MirrorSyncEngine,MirrorStore,FileStateStore}.kt`
- `core/io/src/main/java/.../core/io/{StreamCopy,OrgFileSummary,FolderTreeScanner}.kt`
- `core/io/src/test/java/...` (engine/store/copy tests)
- `app/.../core/mirror/{SafMirrorSyncEngine,SafMirrorContentSource}.kt`, `app/.../app/AppContainer.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-28 | Создано (bootstrap-декомпозиция M2) |
| 2026-10-29 | Реализовано: `MirrorSyncEngine` (staged-копии + hash во время копирования), `MirrorContentSource`, `StagedMirrorWrite`, `updateMetadata`/`removeAll`, `documentId` в скане, `SafMirrorSyncEngine`/`SafMirrorContentSource`, external changes/warnings/cancellation/progress. +20 JVM-тестов (130 всего). Статус `todo` → `done`. Android-обвязка не проверена (нет SDK). |
