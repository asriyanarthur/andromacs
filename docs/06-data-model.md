# 06. Data Model

> **Поправка ADR-0024 (2026-12-06):** Emacs обязателен и всегда включён;
> ключи `emacs_engine_enabled`/`emacs_engine_command` (раздел «Настройки»)
> подлежат удалению вместе с выбором движка — реализация новой спекой
> (судьба внешней команды — OQ-050).

## Принцип

**Источник правды — файлы `.org`.** Все модели ниже — либо представления файлового содержимого (доменные),
либо кэш (Room), который можно удалить и пересоздать в любой момент.

## Доменные модели (core, чистый Kotlin)

### FileFingerprint

Отпечаток содержимого файла. Реализован в `:core:io` (M0).

```kotlin
data class FileFingerprint(
    val sha256Hex: String,          // SHA-256 содержимого (hex)
    val sizeBytes: Long,
    val lastModifiedEpochMillis: Long?,  // null — недоступно (например, не у всех SAF-провайдеров)
)
```

Правила:

- Равенство содержимого определяется по `sha256Hex` (size — быстрый предварительный фильтр).
- Только изменение mtime **не** является изменением содержимого (не копируем в зеркало).
- Пустой файл имеет известный хэш `e3b0c44…`.

### TrackedFile / FileState (M2)

```kotlin
data class TrackedFile(
    val relativePath: String,        // путь относительно корня выбранной папки, всегда '/' и без '..'
    val fingerprint: FileFingerprint,
    val revision: Long,              // монотонная ревизия зеркала (bump при каждой записи нами)
    val syncedAtEpochMillis: Long,
)
```

### FileChange (M2)

```kotlin
enum class ChangeType { ADDED, MODIFIED, UNCHANGED, DELETED }
data class FileChange(val type: ChangeType, val relativePath: String,
                      val previous: FileFingerprint?, val current: FileFingerprint?)
```

Детектор уже реализован в `:core:io` (M0) и покрыт тестами.

### OrgDocument / Headline / outline (M3, spec S-004)

```kotlin
data class Headline(
    val level: Int,               // 1..N
    val title: String,            // текст без TODO/приоритета/тегов
    val todoKeyword: String?,     // TODO|DONE|NEXT|WAITING|...
    val priority: Char?,          // A|B|C
    val tags: List<String>,
    val planning: Planning?,      // scheduled/deadline/closed (сырой текст)
    val properties: Map<String, String>,
    val body: String = "",        // собственный текст заголовка (M19, spec S-018)
    val startLine: Int,           // 0-based, строка заголовка
    val endLine: Int,             // ЭКСКЛЮЗИВНО: следующий заголовок того же/меньшего уровня или EOF
    val children: List<Headline>,
)
data class Planning(val scheduled: String?, val deadline: String?, val closed: String?)
data class Block(val startLine: Int, val endLine: Int, val kind: BlockKind)  // [start, end)
enum class BlockKind { DRAWER, SRC }
data class OrgDocument(
    val path: String,             // путь в зеркале
    val lines: Int,
    val roots: List<Headline>,
    val blocks: List<Block>,      // drawers/src, включая :PROPERTIES:, в порядке исходника
)
```

Позиции (`startLine`/`endLine`) — обязательны: на них строится editing, folding, переходы из agenda.
`endLine` — эксклюзивный (`[startLine, endLine)`); `blocks.endLine` — на единицу после
закрывающей строки или EOF для незакрытых блоков (T-022).

`body` (M19, [S-018](specs/S-018-body-alongside-headline.md)) — **собственный текст
заголовка**: обычные текстовые строки, следующие за заголовком, до первого
подзаголовка. Планинг, `:PROPERTIES:`, прочие drawer'ы, `#+BEGIN_SRC…#+END_SRC`,
комментарии (`#…`) и ключевые строки (`#+…`) в тело **не входят**; текст
подзаголовка принадлежит подзаголовку. Поле считает Rust-ядро (ADR-0017) и едет в
том же плоском блобе, что и остальная модель; версия кэша разбора — 2 (T-107).

### Narrowing и фокус на поддереве (M12, spec S-012)

Реализовано в `:core:parser` (T-069). Сужение — только представление: формат `.org`
не меняется, состояние живёт в памяти (OQ-017).

```kotlin
data class OutlineFilter(
    val todoKeywords: Set<String> = emptySet(),  // OR внутри группы
    val tags: Set<String> = emptySet(),         // OR внутри группы
    val priority: Char? = null,                 // A/B/C
    val text: String? = null,                   // подстрока заголовка, case-insensitive
)

data class OutlineNarrowing(
    val filter: OutlineFilter = OutlineFilter(),
    val focusStartLine: Int? = null,            // 0-based startLine фокус-заголовка
)
```

> В M17 (S-017) `focusStartLine` заменён якорем `OutlineFocus` — см. следующий
> раздел; поведение outline для пользователя не изменилось.

Правила:

- группы критериев соединяются по **AND**, значения внутри группы — по **OR**;
  TODO-ключевые слова, теги и приоритет сравниваются точно, текст — регистронезависимо;
- `narrow(roots)` — чистая функция: фокус ограничивает дерево заголовком и его потомками,
  фильтр оставляет совпавшие заголовки и их предков (`org-sparse-tree`), несовпавшие ветки
  скрываются; порядок и вложенность сохраняются;
- сужение применяется **до** folding; ключ строки UI — прежний `startLine`.

### Сужение в редакторе (M17, spec S-017)

Фокус стал **якорем** (T-100), а состояние сужения — **состоянием сессии** (T-101):

```kotlin
data class OutlineFocus(                 // :core:parser
    val title: String,                    // заголовок как в модели
    val level: Int,                       // уровень заголовка
    val startLine: Int,                   // строка-подсказка (где был в прошлый раз)
)

data class OutlineNarrowing(              // :core:parser
    val filter: OutlineFilter = OutlineFilter(),
    val focus: OutlineFocus? = null,      // якорь вместо focusStartLine: Int?
)

data class FileNarrowing(                 // :app, per-path состояние сессии
    val filter: OutlineFilter = OutlineFilter(),
    val focus: OutlineFocus? = null,
    val focusRange: IntRange? = null,     // разрешённые строки поддерева (включительно)
)
```

- `resolveFocus(roots, focus)` — чистое пере-разрешение якоря: точная строка +
  заголовок + уровень → ближайший заголовок с тем же заголовком/уровнем →
  `null` (фокус сбрасывается, фильтр сохраняется).
- `NarrowingSession` (`:app`, в `AppContainer`) — общепроцессное per-path
  хранилище: переживает переходы outline↔editor и перезагрузку документа; в
  памяти процесса, не персистится (OQ-017).
- Редактор работает с **окном** над полным буфером (T-102, `:core:editor`):

```kotlin
data class EditorWindow(val startLine: Int, val endExclusive: Int)  // полуинтервал строк
data class WindowEdit(val buffer: EditorBuffer, val window: EditorWindow)
```

  `replaceWindowEdit(window, text)` переписывает только диапазон и возвращает
  окно, следующее за текстом; **все байты вне диапазона не меняются**.

## Room-схема (кэш/индекс, M5; ADR-0004)

Только кэш. Пересоздаётся из зеркала. Схема T-033 (`:app/core/database`, version 1,
`exportSchema=false`, destructive migration — кэш допустимо пересоздавать):

| Таблица | Назначение | Ключевые колонки |
|---|---|---|
| `org_files` | индекс файлов | `relativePath` (PK), `sha256Hex`, `sizeBytes`, `mtimeMillis` (nullable), `syncedAtMillis` |
| `headlines` | кэш заголовков | `id` (PK auto), `filePath`, `headlineIndex` (ordinal), `level`, `todoKeyword`, `priority`, `title`, `tags` (JSON-массив), `startLine`, `endLine`, `plannedDate` |
| `agenda_entries` | **M6** (производная agenda) | отложена; в M5 хранится raw `plannedDate` (deadline приоритетно) |

Правила:

- `headlines.filePath` — не FK в «главную» таблицу-истину, а кэш-ключ.
- При изменении файла: удалить старые строки файла и вставить новые в одной
  `@Transaction` (`IndexDao.replaceFile`).
- Индексы: `headlines(filePath, startLine)` — unique; `headlines(todoKeyword)`;
  `headlines(plannedDate)`.
- Теги — JSON-строка (`TagJsonCodec`): в M5 по тегам не ищем, отдельная таблица/join не нужна.
- `plannedDate` — сырой Org-текст, нормализация/`agenda_entries` — M6.
- `plannedDate` при отсутствии `SCHEDULED`/`DEADLINE` — активный таймстамп из
  тела заголовка, `plannedKind = "body"` (S-031 FR-A5, T-303); `plannedKind` —
  `deadline` | `scheduled` | `body` | `null`, Room-схема v5 (destructive-сброс
  кэша, ADR-0004).

## Структура приватного зеркала (filesDir)

```
filesDir/
  mirror/
    <rootIdDirName>/               # rootIdToDirName(folder_root_id): ASCII-префикс + SHA-256
      state.tsv                    # manifest: nextRevision + файлы (line-format v1, T-017)
      <relative/path/file.org>     # 1:1 к структуре пользовательской папки
  cache/                           # прочие производные (опционально)
```

- Относительные пути — единственный ключ; запрещены `..`, абсолютные пути, симлинки наружу.
- Зеркало полностью пересоздаваемо (удалить каталог → следующий sync восстановит из SAF).
- Manifest (`state.tsv`) лежит в корне зеркала, пишется атомарно через `MirrorStore` и
  удаляется вместе с корнем (`clearAll`). Формат — line-oriented UTF-8 v1:
  `nextRevision` + строки `file<TAB>path<TAB>sha256<TAB>size<TAB>mtime<TAB>revision<TAB>syncedAt`.
  Битый/отсутствующий manifest → пустое состояние и пересборка, не крах.
- `revision` — монотонный счётчик зеркала, хранится в manifest; `upsert` присваивает
  следующую ревизию, `remove` её не расходует.
- `folder_root_id` — «сырой» SAF tree id (`primary:Org`, может содержать `:` и `/`), поэтому
  каталог называется `rootIdToDirName(folder_root_id)` (T-016, `:core:io`):
  `<ASCII-префикс>-<96-битный SHA-256>`; имя детерминированное, безопасное и ≤ 65 символов.
  Raw id остаётся в DataStore, имя каталога не декодируется обратно.

## Настройки (DataStore Preferences)

- `folder_uri` + `folder_root_id` — выбранная папка.
- `last_scan_at`, `mirror_enabled` (`Boolean`, default `true`) — статус/настройка фоновой
  синхронизации (T-020); foreground-скан синхронизирует зеркало независимо от неё.
- `capture_templates` (String, JSON, T-054) — пользовательские capture-шаблоны; встроенный
  inbox-шаблон не хранится и всегда доступен. Формат — ручной JSON-кодек
  `CaptureTemplateCodec`; битое значение = пустой список.
- Настройки UI (тема, размер шрифта — позже).
- Emacs-движок (M8, T-046): `emacs_engine_enabled` (`Boolean`, default `false`) и
  `emacs_engine_command` (String, absolute executable path, default `null` = не задан).
  При выключенном флаге или пустой команде используется `NoopEmacsEngine` (ADR-0005);
  команда никогда не интерпретируется shell'ом (T-045).

## Восстановимость

| Данные | Где | Восстанавливаемы? |
|---|---|---|
| Содержимое `.org` | внешняя папка (SAF) | — (истина) |
| Зеркало | filesDir/mirror | да, из SAF |
| Room | внутренняя БД | да, из зеркала |
| Настройки/разрешения | DataStore + persistable URI | нет (перевыбор папки после переустановки — норма) |
