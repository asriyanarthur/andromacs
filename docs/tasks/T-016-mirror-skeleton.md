# T-016: Скелет менеджера зеркала

- **ID:** T-016
- **Статус:** done (чистая логика проверена на JVM; Android-обвязка не собиралась — нет SDK)
- **Milestone:** M2
- **Связь со спецификацией:** S-003
- **Связанные ADR:** 0002, 0003, 0009

## Контекст

Зеркало — приватная копия выбранных файлов (ADR-0002). Нужна структура и базовые
операции до появления sync/manifest (T-017/T-018). Плюс важный нюанс из T-012:
`folder_root_id` — «сырой» `DocumentsContract` id (`primary:Org`, может содержать
`:` и `/`), его нельзя использовать как имя каталога.

## Что сделано (2026-10-29)

### Где что лежит (решение)

- **`:core:io`** (`com.example.andromacs.core.io.mirror`) — вся файловая логика:
  `rootIdToDirName`, `MirrorStore` на `java.io`/`java.nio`. Никаких Android-типов,
  поэтому все операции реально тестируются на JVM с tmp-каталогом (ADR-0009).
- **`:app`** (`com.example.andromacs.core.mirror`) — только обвязка:
  `AndroidMirrorStore.create(context)` → `MirrorStore(filesDir/mirror)`.
  Добавлен в `AppContainer` (`mirrorStore`) для T-017.

### `rootIdToDirName(rootId): String?` (`:core:io`)

Схема: `<ascii-prefix>-<sha256-prefix>`.

- только `[A-Za-z0-9._-]` остаются в префиксе, остальное → `_`;
- префикс обрезается по краям (`._-`), ограничен 40 символами; если пуст — `root`;
- суффикс — первые 24 hex-символа SHA-256 **полного** raw id (96 бит);
- результат: один безопасный сегмент пути, ≤ 65 ASCII-символов, без `/`, `\`, NUL,
  не `.`/`..`, не скрытый;
- детерминирован: одинаковый id → одинаковое имя в любом процессе;
- санитизированные коллизии (`primary:Org` vs `primary/Org`) различаются хешем;
- `null` для blank id (зеркало без tree id невозможно).

Пример: `primary:Org` → `primary_Org-<24 hex>`. Обратного декодирования нет: raw id
остаётся в DataStore, имя — производное.

### `MirrorStore` (`:core:io`)

- `rootDir(rootId)` / `ensureRoot(rootId)` / `ensureDir(rootId, relativePath)`.
- `read(rootId, relativePath): ByteArray`.
- `writeAtomically(rootId, relativePath, content)`: sibling temp
  `.<name>.tmp-<uuid>` → `fsync` → `Files.move(ATOMIC_MOVE|REPLACE_EXISTING)` с
  fallback на обычный move; temp удаляется в `finally`.
- `deletePath(rootId, relativePath)`: файл или каталог (рекурсивно), удаление root
  через этот метод запрещено.
- `clearAll(rootId)`: удаляет только вычисленный каталог `mirror/<rootIdDirName>`;
  остальные корни не трогаются; отсутствующий → `false`.
- Path validation **переиспользует** `ScanPath.normalize` из T-013 (без дублирования):
  запрет `..`, `.`, абсолютных путей, пустых сегментов, `/`/`\`/NUL.
- Defence in depth: canonical-проверка, что цель внутри canonical root и root внутри
  `mirror/`; попытка записи через symlink наружу отклоняется.
- Рекурсивное удаление — `Files.walkFileTree` без `FOLLOW_LINKS`: symlink удаляется
  как файл, его цель не затрагивается.
- Все операции — на обычных `File`/`nio`, не thread-safe (один sync-worker на T-020).

## Acceptance criteria

- AC-1: Структура `mirror/<rootId>/…` создаётся; пути валидируются. — Реализовано
  (`mirror/<rootIdDirName>/…`), покрыто `MirrorStoreTest`; на Android не проверялось.
- AC-2: unit-тесты path validation (таблица, включая traversal). — `ScanPathTest`
  расширен (`/abs`, `C:\abs`, `//server`, trailing slash) + `MirrorStoreTest` прогоняет
  небезопасные пути через все операции; всё выполнено на JVM.
- AC-3: Операции не выходят за пределы корня зеркала. — canonical containment +
  symlink-тесты (запись через symlink наружу отклонена; `clearAll` не трогает цель
  symlink'а); `clearAll` удаляет только подкаталог.

## Definition of done

- AC реализованы; Android-сборка не проверена (нет SDK), но `MirrorStore` полностью
  JVM-тестируем.
- `:core:io:test` — ✅ 84 теста, 0 ошибок (10 классов; +23 теста T-016).
- `scripts/check.sh` — ✅ exit 0, Android-часть честно SKIP.
- Документы обновлены; коммиты Conventional Commits.

## Необходимые тесты

- unit (`:core:io`, **выполнены**):
  - `MirrorRootIdTest` (7): детерминизм, sanitize `:`/`/`, коллизии, один безопасный
    сегмент, blank → null, длинные Unicode id, ведущие точки.
  - `MirrorStoreTest` (15): создание базы/корня/вложенных папок, atomic write/read,
    перезапись без temp-файлов, пустой файл, ошибки чтения, таблица traversal-путей,
    существующий файл вместо каталога, удаление файла/каталога, отсутствующий путь,
    изоляция `clearAll`, разные raw id → разные каталоги, symlink-атаки.
  - `ScanPathTest` (+1): абсолютные/trailing-slash/Windows-пути.
- instrumented — не требуются для скелета; Android-обвязка проверяется при наличии SDK.

## Риски

- `canonicalFile`-проверка — best effort: TOCTOU-гонка с подменой symlink возможна
  только при доступе к приватному `filesDir` (вне модели угроз); для записи зеркала
  процесс один.
- `writeAtomically`/`read` принимают `ByteArray` — для больших файлов нужен streaming
  API в T-017 (S-003 §6).
- `ATOMIC_MOVE` на экзотических ФС может не поддерживаться — есть fallback, но на
  Android-устройствах не проверялось.
- Имя каталога зеркала необратимо (хеш); raw root id хранится в DataStore — при потере
  настроек зеркало можно удалить (`clearAll` требует root id) или оставить сиротой;
  очистка сирот — отдельная задача при необходимости.
- `MirrorStore` не потокобезопасен; параллельные вызовы должен сериализовать sync-слой.

## Зависимости

От: T-012 (root id), T-013 (ScanPath). На: T-017…T-020.

## Оценка сложности

M

## Затронутые файлы

- `core/io/src/main/java/com/example/andromacs/core/io/mirror/{MirrorRootId,MirrorStore}.kt`
- `core/io/src/test/java/com/example/andromacs/core/io/mirror/*`, `ScanPathTest`
- `app/.../core/mirror/AndroidMirrorStore.kt`, `app/.../app/AppContainer.kt`
- `docs/06-data-model.md`, `docs/07-file-access-and-sync.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-28 | Создано (bootstrap-декомпозиция M2) |
| 2026-10-29 | Реализовано: `rootIdToDirName`, `MirrorStore` в `:core:io` (+23 теста), Android-обвязка `AndroidMirrorStore`, path validation через `ScanPath`, symlink/containment-защита, atomic write. Статус `todo` → `done`. Android-сборка не проверена (нет SDK). |
