# T-029: Save pipeline: зеркало → SAF, ревизии

- **ID:** T-029
- **Статус:** done (JVM-часть выполнена; Android/SAF на устройстве не проверялись — нет SDK)
- **Milestone:** M4
- **Связь со спецификацией:** S-005

## Контекст

Сохранение должно пройти путь «буфер → зеркало → проверка внешнего fingerprint → SAF»
и не блокировать UI. `FileStateStore`/`MirrorStore` уже дают ревизии/манифест,
`SafMirrorContentSource` — чтение SAF; записи через SAF не было.

## Что сделано (2026-10-29)

### Чистый `SavePipeline` (`:core:io`, `core.io.save`)

Интерфейсы (JVM-тестируемые, без Android):

```kotlin
interface SaveStateStore {
    fun load(): FileState
    fun upsert(update: FileStateUpdate): TrackedFile
}
interface SaveMirror { fun write(relativePath: String, bytes: ByteArray) }
interface SaveExternalFile {
    fun currentFingerprint(): FileFingerprint?   // null = файл исчез
    fun write(bytes: ByteArray): ExternalWriteResult  // usedFallback
}
```

`SavePipeline.save(relativePath, bytes)`:

1. читает manifest (`SaveStateStore`) и текущий fingerprint внешнего файла;
2. нет внешнего файла → `Error(FILE_MISSING)`, запись не выполняется;
3. файл не в manifest или fingerprint не совпадает с внешним → `Conflict` с
   `SaveConflict(manifestFingerprint?, externalFingerprint)`; **ничего не пишется**;
4. пишет recovery-копию в приватное зеркало (атомарно через `MirrorStore`);
5. пишет во внешний файл (`SaveExternalFile`: atomic или fallback);
6. только после успешной внешней записи делает `upsert` manifest с новым fingerprint,
   bump revision и `syncedAt`; возвращает `Saved(fingerprint, revision, usedFallback)`.

Решения:
- **`upsert` (bump revision), а не `updateMetadata`**: содержимое изменилось;
  `updateMetadata` предназначен только для mtime-only sync (T-018).
- **Зеркало пишется до SAF**, манифест — только после успеха SAF. При ошибке SAF
  зеркало остаётся recovery-копией, manifest — со старой ревизией (UI получает
  `mirrorWritten=true`); следующий sync сможет согласовать.
- Ошибки SAF отображаются в `SaveErrorCode`: `PERMISSION_DENIED`, `PROVIDER_ERROR`,
  `FILE_MISSING`, `CONFLICT`; `CancellationException` пробрасывается, не превращается
  в ошибку сохранения.
- `SaveException` позволяет Android-адаптеру точно сообщить код; `SecurityException`,
  `FileNotFoundException`, `IOException` классифицируются автоматически.

### Android-обвязка

- `SafExternalFile` (`core.mirror`): resolution относительного пути от tree root
  (один cursor-запрос на директорию), чтение fingerprint через
  `openInputStream` + `FileFingerprint.ofStream`.
  - запись: sibling temp (`DocumentsContract.createFile`) → запись → best-effort
    `renameDocument(temp, originalName)`; если rename не поддержан/упал — удалить temp
    и прямая запись `openOutputStream(uri, "wt")` с `usedFallback=true`. Зеркало уже
    содержит recovery-копию.
  - файл исчез → `FILE_MISSING`; security → `PERMISSION_DENIED`; прочее → `PROVIDER_ERROR`.
- `SafSavePipeline` (`core.mirror`, реализует `EditorSaveRepository`):
  settings → root id/tree uri → `FileStateStore` + `MirrorStore` adapters →
  `SavePipeline`; всё на `Dispatchers.IO`.
- **Сериализация с sync**: `AppContainer.mirrorMutex` теперь общий для
  `SafMirrorSyncEngine` и `SafSavePipeline`; сохранение не гонится с фоновым sync.
- `EditorViewModel`:
  - `saveState: StateFlow<EditorSaveState>` — Idle/Saving/Saved(revision,fallback)/
    Conflict/Error(code,message);
  - `save()` снимает байты буфера, выполняет pipeline на IO; при успехе `markSaved()`
    **только если содержимое не изменилось во время записи**; при conflict/error буфер
    остаётся dirty;
  - `EditorScreen`: кнопка «Сохранить» активна при dirty и не во время Saving; баннер
    статуса (сохранено/fallback/конфликт/ошибка), коды показываются понятным текстом.
- Диалог выбора «Моя / Внешняя / Копия» — **T-030**; сейчас конфликт только
  отображается, запись не происходит.

### Тесты (JVM, выполнены)

`SavePipelineTest` — **15 тестов**:
- success (зеркало/внешний файл/ревизия/fingerprint/syncedAt), fallback-флаг;
- внешний файл изменён → `Conflict`, ни одного write/upsert;
- untracked manifest → conflict с `manifestFingerprint=null`;
- файл исчез → `FILE_MISSING`, без записи;
- Security/IOException на внешней записи → коды, `mirrorWritten=true`, manifest не
  сдвинут; ошибка зеркала → внешняя запись не начинается;
- повторное сохранение без внешних изменений → revision 2 → 3, без конфликта;
- Unicode/CRLF байт-точность mirror/external;
- mtime-only внешнее изменение не конфликт;
- FileNotFound при fingerprint → `FILE_MISSING`;
- ошибка manifest после SAF → `mirrorWritten=true`;
- небезопасный относительный путь отклоняется до чтения/записи;
- `CancellationException` пробрасывается.

**Итог:** `:core:io:test` — **175 тестов, 0 ошибок** (+15); `:core:parser` 106,
`:core:editor` 25.

### App-тесты (написаны, не запускались — нет SDK)

- `EditorViewModelTest` +3 (всего 10): save success → clean/revision; conflict → dirty;
  error → dirty/code. `EditorScreenTest` (6) — активная Save-кнопка и баннер ошибки
  (без запуска).
- `:app`/Compose/SAF не компилировались; instrumented-запись в реальный SAF — позже.

## Acceptance criteria

- AC-1: успешное сохранение проходит зеркало→SAF, fingerprint/revision обновляются —
  ✅ pure pipeline + fakes; Android-адаптер не проверен на устройстве.
- AC-2: повторное сохранение без внешних изменений не создаёт конфликт — ✅ тест.
- AC-3: сбой SAF (нет rename/ошибка) не теряет данные: зеркало остаётся, manifest не
  сдвигается, UI получает ошибку; всё на IO — ✅ pure tests + wiring; устройство не
  проверено.
- AC-4: unit-тесты политики/pipeline с fake SAF — ✅ 14 JVM-тестов.

## Definition of done

- AC реализованы; новых разрешений/внешних зависимостей нет.
- `:core:io:test` 175, `:core:parser` 106, `:core:editor` 25 — ✅.
- `./scripts/check.sh` — ✅ (Android SKIP).
- docs/07, S-005, STATE, BACKLOG, CHANGELOG, roadmap, T-029 обновлены.

## Необходимые тесты

- unit JVM: success/conflict/error/fallback/missing/repeat/unicode/cancel — ✅.
- instrumented: реальная запись в SAF — **не запускалась** (нет SDK/эмулятора).

## Риски / ограничения

- Android `SafExternalFile` не проверен: `renameDocument` поверх существующего файла
  поддержан не всеми провайдерами; при отказе используется прямая запись с recovery-копией
  в зеркале. Возможны провайдеры с нестандартным поведением.
- Если SAF-запись удалась, а manifest-upsert упал, внешний файл уже новый, manifest старый
  (`mirrorWritten=true`); следующий sync должен согласовать. Ретрай сохранения может
  потребовать решения T-030.
- Гонка с sync закрыта общим mutex только в одном процессе; WorkManager single-process
  предполагается.
- Диалог конфликта и «Сохранить как»/копия — T-030/T-032.
- `EditorBuffer` нормализует смешанные переносы после правки; сохранение пишет эти байты.
- Большие файлы сохраняются целиком в памяти (`ByteArray`); потоковая запись — позже.

## Зависимости

От: T-027, T-028. На: T-030, T-032.

## Оценка сложности

L

## Затронутые файлы

- `core/io/src/main/java/.../core/io/save/SavePipeline.kt` + `SavePipelineTest.kt`
- `app/.../core/mirror/{SafExternalFile,SafSavePipeline}.kt`,
  `SafMirrorSyncEngine.kt` (shared mutex), `AppContainer.kt`
- `app/.../feature/editor/{EditorSaveState,EditorViewModel,EditorScreen}.kt`,
  `MainActivity`, `res/values/strings.xml`
- app tests, docs/07, S-005

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M4 по S-005) |
| 2026-10-29 | Реализовано: pure `SavePipeline` (conflict/no-write, mirror→SAF, upsert revision), `SafExternalFile`/`SafSavePipeline`, общий mutex с sync, save-состояния/баннер/кнопка; +15 JVM-тестов (io 175). Android/SAF не проверены (нет SDK). |
