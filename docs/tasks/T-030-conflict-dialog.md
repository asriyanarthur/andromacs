# T-030: Конфликт-диалог: Моя / Внешняя / Копия

- **ID:** T-030
- **Статус:** done (JVM-часть выполнена; Android/SAF/UI не проверялись — нет SDK)
- **Milestone:** M4
- **Связь со спецификацией:** S-005

## Контекст

Внешнее изменение не должно затирать правки молча (US-11). `SaveConflict` из T-029 уже
содержит manifest/external fingerprints; нужно три явных исхода и recovery-копия
внешней версии при выборе «Моя».

## Что сделано (2026-10-29)

### Чистая модель (`:core:io`, `core.io.save`)

```kotlin
enum class SaveDecision { NO_CONFLICT, CONFLICT, EXTERNAL_DELETED, SAVE_ERROR }

fun decideSave(tracked: TrackedFile?, external: FileFingerprint?): SaveDecision

enum class ConflictResolution { USE_MINE, KEEP_THEIRS, SAVE_COPY }

sealed interface ConflictOutcome {
    data class MineSaved(result: SaveSuccess, recoveryPath: String)
    data class TheirsLoaded(bytes: ByteArray, fingerprint: FileFingerprint, revision: Long)
    data class CopySaved(fileName: String, fingerprint: FileFingerprint)
    data class ConflictAgain(conflict: SaveConflict)
    data class Error(code: SaveErrorCode, message: String?, mirrorWritten: Boolean)
}
```

Матрица preconditions: tracked+совпадает → `NO_CONFLICT`; tracked+отличается или
untracked → `CONFLICT`; внешний файл отсутствует → `EXTERNAL_DELETED`; ошибка чтения →
`SAVE_ERROR`. При `CONFLICT`/`EXTERNAL_DELETED`/`SAVE_ERROR` save не пишет ничего.

`SavePipeline.resolve`:

- **USE_MINE**:
  1. перечитывает внешний fingerprint + байты; если файл изменился после диалога —
     `ConflictAgain` (никакой перезаписи);
  2. пишет внешние байты в **recovery-папку зеркала**
     `mirror/<root>/.conflict-backups/<dir>/<name>.conflict-<UTC>.org`;
  3. только затем обычный save (mirror mine → SAF → `upsert` revision);
  4. `MineSaved(recoveryPath)`. Папка `.conflict-backups/` исключена из orphan cleanup
     (`MirrorOrphans`), поэтому копия не удаляется следующим sync.
- **KEEP_THEIRS**:
  - читает текущие внешние байты (если файл исчез — `FILE_MISSING`);
  - записывает их в зеркало и `upsert` manifest (новый fingerprint/revision/syncedAt);
  - возвращает `TheirsLoaded(bytes, …)`, по которым ViewModel пересоздаёт `EditorBuffer`;
    dirty снимается, внешний файл не трогается.
- **SAVE_COPY**:
  - генерирует sibling-имя `conflictCopyName(name, now)`; при существующей копии
    пробует `-1`, `-2`… (до лимита), существующие файлы не перезаписывает;
  - создаёт копию через `SaveExternalFile.createCopy`; оригинал и manifest не меняются;
  - возвращает `CopySaved(fileName)`.
- **FILE_MISSING**: UI показывает явное действие «Сохранить копию»; VM вызывает
  `SavePipeline.saveCopy` — файл заново под исходным именем **не** «воскрешается»
  (это было бы неожиданно), создаётся sibling-копия.

`conflictCopyName` получил необязательный `attempt` (суффикс `-N`), старые вызовы
совместимы.

### Android/UI

- `SafExternalFile`: `readCurrentBytes`, `copyExists`, `createCopy`; родительская папка
  резолвится по пути независимо от существования оригинала (для FILE_MISSING/копии).
- `SafSavePipeline` реализует `resolve`/`saveCopy` через тот же общий `mirrorMutex`.
- `EditorViewModel`:
  - `EditorSaveState.TheirsLoaded` / `CopySaved(fileName)`;
  - `resolveConflict(USE_MINE|KEEP_THEIRS|SAVE_COPY)`: Saving → соответствующий результат;
    KEEP_THEIRS заменяет буфер внешним и делает его clean; SAVE_COPY оставляет оригинал
    dirty (копия — не сохранение оригинала);
  - `saveCopy()` для FILE_MISSING;
  - `ConflictAgain` обновляет `saveState.Conflict` (диалог показывается снова).
- `EditorScreen`: AlertDialog с тремя кнопками «Моя версия» / «Внешняя версия» /
  «Сохранить копию» (dismiss без выбора ничего не пишет); баннеры
  «Загружена внешняя версия», «Сохранена копия: имя»; для FILE_MISSING — действие
  «Сохранить копию».
- Preview обеих версий упрощён до короткого external hash в объяснении (полные preview —
  позже; большие файлы не грузятся в диалог).

### Тесты (JVM, выполнены)

`SavePipelineTest` — **24 теста** (было 15, +9), `SaveDecisionTest` — **5**:
- матрица: совпадение/расхождение/untracked/отсутствующий файл и `SAVE_ERROR`;
- USE_MINE: recovery-копия внешних байт в `.conflict-backups/...`, mirror/SAF получают
  мою версию, revision 2; внешняя версия изменена после диалога → `ConflictAgain`, без
  записи; ошибка backup → внешний файл не тронут; повторный save после USE_MINE проходит
  без конфликта (revision 3);
- KEEP_THEIRS: буфер-байты = внешние, зеркало/manifest обновлены, внешний файл не
  записан; FILE_MISSING;
- SAVE_COPY: существующее имя → `-1`, содержание копии/new bytes, оригинал/зеркало/
  manifest не тронуты; повторное копирование в ту же миллисекунду → `-1` (первая копия
  не перезаписана); копия при отсутствии оригинала;
- плюс `MirrorOrphansTest`: `.conflict-backups/` не считаются сиротами;
- `ConflictCopyNameTest`: суффикс `-N`.
- **Итог:** `:core:io:test` — **191 тест, 0 ошибок** (+16); `:core:parser` 106,
  `:core:editor` 25.

### App-тесты (написаны, не запускались — нет SDK)

- `EditorViewModelTest` +4 (всего 14): USE_MINE clean/recovery, KEEP_THEIRS external/
  clean, SAVE_COPY dirty/name, FILE_MISSING → saveCopy.
- `EditorScreenTest` +1 (всего 7): диалог и кнопка «Моя версия».
- `:app`/Compose/SAF не компилировались; instrumented-проверка на устройстве — позже.

## Acceptance criteria

- AC-1: Все три исхода работают и покрыты тестами — ✅ JVM (fake SAF); Android-адаптер
  не проверен на устройстве.
- AC-2: Внешний файл не удаляется/не перезаписывается без явного выбора — ✅ conflict
  path пишет только выбранное; восстановление внешней версии для USE_MINE.
- AC-3: Копия с UTC-именем и коллизией `-N`, `.org` — ✅ JVM.
- AC-4 (доп.): FILE_MISSING предлагает действие «Сохранить копию» — реализовано в VM/UI,
  UI не запускался.

## Definition of done

- AC реализованы; новых разрешений/внешних зависимостей нет.
- `:core:io:test` 191, `:core:parser` 106, `:core:editor` 25 — ✅.
- `./scripts/check.sh` — ✅ (Android SKIP).
- docs/07, S-005, docs/10, STATE, BACKLOG, CHANGELOG, roadmap, T-030 обновлены.

## Необходимые тесты

- unit JVM: три исхода, recovery, коллизия имени, FILE_MISSING — ✅.
- instrumented: диалог/три действия на устройстве — **не запускался**.

## Риски / ограничения

- Android `SafExternalFile.createCopy`/`readCurrentBytes` не проверены; `createFile`
  с существующим именем может авто-переименовать у провайдера (pipeline предварительно
  проверяет имя, но гонка возможна). Recovery-копии занимают место в зеркале; очистка —
  отдельно.
- USE_MINE: между диалогом и действием файл перечитывается; при изменении снова
  показывается конфликт. Между проверкой и записью остаётся микро-гонка (нет file lock
  в SAF) — осознанно.
- KEEP_THEIRS пишет внешние байты в зеркало/manifest; если manifest-upsert упадёт,
  зеркало уже внешнее (`mirrorWritten=true`), буфер не сбрасывается.
- SAVE_COPY оставляет оригинал и буфер dirty; пользователь видит баннер с именем копии.
- Preview содержимого не показывается (только hash/объяснение) — UI упрощён.
- FILE_MISSING не «воскрешает» файл; только явная копия рядом.

## Зависимости

От: T-029. На: T-032.

## Оценка сложности

M

## Затронутые файлы

- `core/io/src/main/java/.../ConflictCopyName.kt`, `ConflictBackups.kt`,
  `core/io/save/SavePipeline.kt`, `core/io/mirror/MirrorOrphans.kt` (+тесты)
- `app/.../core/mirror/{SafExternalFile,SafSavePipeline}.kt`
- `app/.../feature/editor/{EditorSaveState,EditorViewModel,EditorScreen}.kt`,
  `res/values/strings.xml`, `MainActivity` (передача callbacks)
- app tests, docs/07/10, S-005

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M4 по S-005) |
| 2026-10-29 | Реализовано: `SaveDecision`/`decideSave`, `ConflictResolution`/`ConflictOutcome`, USE_MINE с recovery в `.conflict-backups`, KEEP_THEIRS с обновлением зеркала/manifest, SAVE_COPY с коллизией `-N`, FILE_MISSING saveCopy; UI-диалог/баннеры; +16 JVM-тестов (io 191). Android/UI не проверены (нет SDK). |
