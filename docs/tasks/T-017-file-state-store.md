# T-017: Трекинг состояния файлов (manifest + revisions)

- **ID:** T-017
- **Статус:** done (чистая логика проверена на JVM; Android-код не менялся)
- **Milestone:** M2
- **Связь со спецификацией:** S-003
- **Связанные ADR:** 0003, 0009

## Контекст

После T-016 есть зеркало `mirror/<rootIdDirName>/…`, но нет состояния «какой файл с каким
fingerprint/revision синхронизирован». Нужен manifest, переживающий перезапуск и
пересоздаваемый вместе с зеркалом.

## Что сделано (2026-10-29)

### Где хранится состояние и в каком формате (решение)

**Где:** `<mirror>/<rootIdDirName>/state.tsv` — файл внутри корня зеркала, запись через
`MirrorStore.writeAtomically` (temp + atomic move).

Почему не DataStore:
- состояние принадлежит одному корню и должно удаляться вместе с ним (`clearAll` уже
  удаляет каталог — T-016); в DataStore остались бы сиротские записи;
- несколько корней (OQ-010) потребовали бы ручного namespacing;
- JSON/line-файл проще пересоздать и отладить; новых зависимостей нет.

**Формат:** line-oriented UTF-8, v1 (ручной кодек, без JSON-зависимости):

```
andromacs-mirror-state<TAB>1
nextRevision<TAB>42
file<TAB><escaped relative path><TAB><sha256><TAB><size><TAB><mtime|-><TAB><revision><TAB><syncedAt>
```

- путь — единственное свободное поле; `\`, TAB, LF, CR экранируются (`\\`, `\t`, `\n`, `\r`),
  поэтому Unicode, кавычки и управляющие символы round-trip'ятся;
- записи сортируются по пути при записи — стабильный diff/тесты;
- `-` в mtime означает `null` (провайдер не отдал);
- неизвестная версия/битый UTF-8/битая запись/duplicate path → **пустой** `FileState`
  (следующий sync пересоберёт зеркало), без краха;
- `nextRevision` «самолечится» до `max(заголовок, max(revision)+1)`;
- `upsert` присваивает следующую монотонную ревизию каждому входу; `remove` ревизию не
  расходует. При потере/порче manifest счётчик начинается с 1 — это допустимо, зеркало
  производное (ADR-0003, FR-8).

### Потоковые примитивы (`:core:io`)

- `StreamHashing` — SHA-256 с буфером 8 КиБ; `digest` возвращает hash + size;
  `sha256(InputStream)`; поток **не закрывается**.
- `StreamCopy` — потоковое копирование с подсчётом байт; `copyFileTo`.
- `FileFingerprint`:
  - `of(bytes)` — in-memory, для маленьких данных/тестов;
  - `of(path)` теперь **потоковый** (8 КиБ), mtime из ФС;
  - `ofStream(input, mtime)` — для SAF-потоков, mtime передаётся из cursor'а.
- `MirrorStore.writeAtomically(rootId, path, InputStream)` — temp+rename, поток не
  закрывается; при обрыве чтения предыдущая версия файла не портится, temp удаляется.

### Модель и `FileStateStore` (`:core:io`)

- `TrackedFile(relativePath, fingerprint, revision, syncedAtEpochMillis)`.
- `FileState(nextRevision, files)` + `operator get(path)`.
- `FileStateUpdate(relativePath, fingerprint, syncedAtEpochMillis)` — вход `upsert`
  (ревизию присваивает хранилище).
- `FileStateStore(mirrorStore, rootId)`:
  - `load(): FileState` — отсутствие/порча → пустое состояние;
  - `upsert(entries): FileState` — валидирует пути через `ScanPath`, присваивает ревизии,
    пишет атомарно;
  - `remove(path): FileState` — no-op для отсутствующего, пишет без bump'а ревизии;
  - `synchronized` read-modify-write в пределах экземпляра.
- Android-обвязка не нужна: `FileStateStore` конструируется из `AppContainer.mirrorStore`
  и `rootId` в T-018.

## Acceptance criteria

- AC-1: manifest переживает перезапуск; повреждённый manifest → пересчёт, не крах. —
  Реализовано; тесты: новый экземпляр `FileStateStore` читает состояние, битые кейсы
  дают пустое состояние, следующий `upsert` его пересоздаёт.
- AC-2: unit-тесты load/upsert/remove/повреждённый файл. — `FileStateStoreTest` (14
  тестов), реально выполнены.
- AC-3: `revision` монотонно растёт при наших записях. — Присваивается из
  `nextRevision`, сохраняется между экземплярами; тесты на замену записи и переоткрытие.

## Definition of done

- AC реализованы; `:core:io:test` — ✅ 110 тестов, 0 ошибок (13 классов; +26 T-017).
- `scripts/check.sh` — ✅ exit 0, Android-часть честно SKIP.
- Android-код не менялся в этой задаче → SDK-риск минимален; сборка `:app` всё равно
  не проверена (нет SDK).
- Документы обновлены; коммиты Conventional Commits.

## Необходимые тесты

- unit (`:core:io`, **выполнены**):
  - `StreamHashingTest` (6): совпадение с `of(bytes)`, пустой поток, границы 8 КиБ,
    фикстуры включая `large.org`, поток не закрывается, mtime из `ofStream`.
  - `StreamCopyTest` (3): точность/счётчик, пустой поток, файл→поток.
  - `MirrorStoreTest` (+3): потоковая запись, обрыв чтения не портит target и temp,
    поток не закрывается.
  - `FileStateStoreTest` (14): missing, persist+reload, замена/revision, между
    экземплярами, remove/no-op, Unicode/кавычки/tab/LF, 10 битых кейсов, invalid UTF-8,
    rebuild, self-heal `nextRevision`, `clearAll` удаляет state, unsafe paths, пустой
    upsert, стабильный формат/сортировка.
- instrumented — не требуются: Android-кода нет.

## Риски

- Line-формат ручной; любое изменение формата требует bump'а версии и теста на чтение
  старой версии (сейчас v1).
- Manifest читается целиком (`ByteArray`); для 1000 файлов это ~100–200 КБ — приемлемо;
  при росте — потоковый парсер/БД (M5).
- `nextRevision` сбрасывается при потере manifest (зеркало пересоздаётся); ревизии не
  являются глобально уникальными идентификаторами.
- `synchronized` защищает только один экземпляр/процесс; параллельные процессы/потоки
  должны сериализоваться sync-слоем (T-020).
- Файл `state.tsv` не является `.org` и лежит в корне; скан его не видит, но sync не
  должен случайно копировать/удалять его как пользовательский файл.
- Android-поведение `java.nio`/атомарного move не проверено на устройстве.

## Зависимости

От: T-016. На: T-018, T-019.

## Оценка сложности

M

## Затронутые файлы

- `core/io/src/main/java/.../core/io/StreamHashing.kt`, `StreamCopy.kt`, `FileFingerprint.kt`
- `core/io/src/main/java/.../core/io/mirror/{FileState,FileStateStore,MirrorStore}.kt`
- `core/io/src/test/java/...` (новые/расширенные тесты)
- `docs/06-data-model.md`, `docs/specs/S-003-org-file-mirror.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-28 | Создано (bootstrap-декомпозиция M2) |
| 2026-10-29 | Реализовано: потоковые hash/copy, `FileFingerprint.of(path)` потоковый, `MirrorStore` streaming write, `TrackedFile`/`FileState`/`FileStateUpdate`, `FileStateStore` с line-format `state.tsv`, ревизии, corruption→empty, `clearAll` удаляет state. +26 JVM-тестов. Статус `todo` → `done`. Android-сборка не проверена (нет SDK). |
