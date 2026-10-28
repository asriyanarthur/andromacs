# T-033: Room-схема индекса и DAO (M5)

- **ID:** T-033
- **Статус:** done (JVM-маппинг проверен; Room/KSP/DAO-тесты требуют Android SDK)
- **Milestone:** M5
- **Связь со спецификацией:** S-006

## Контекст

Поиск и agenda требуют кэша заголовков. Room — **производный** слой: источник правды —
файлы/зеркало (ADR-0004). Задача создаёт схему и доступ к данным, без индексатора и UI.

## Что сделано (2026-10-29)

### KSP/Room (ADR-0008, DECISIONS)

- **KSP 2.3.12** — последняя версия линии 2.3.x на 2026-10-29. KSP с 2.3.0 не привязан к
  точной версии Kotlin; артефакт собран против Kotlin stdlib 2.3.20, совместим с Kotlin
  2.3.21. Min AGP 8.12.0 (проект 8.13.2). Конфигурация `:app:tasks` на Gradle 8.14.6
  прошла; **сам KSP/Room-код не компилировался** (нет SDK).
- `room-compiler` **2.8.5** (та же версия, что runtime), `room-testing` добавлен в
  Version Catalog для будущих Robolectric/migration-тестов, но **не подключён** к app:
  текущие DAO-тесты используют in-memory Room и не требуют его.
- KSP включён только в `:app`; JVM-модули не тронуты. `exportSchema=false`,
  `fallbackToDestructiveMigration()` — кэш пересоздаётся (ADR-0004), отдельный
  `room.schemaLocation` не нужен.

### Схема (`:app/core/database`)

`OrgFileEntity` (`org_files`): `relativePath` PK, `sha256Hex`, `sizeBytes`,
`mtimeMillis` (nullable — SAF не всегда даёт mtime), `syncedAtMillis`.

`HeadlineEntity` (`headlines`): `id` PK auto, `filePath`, `headlineIndex` (pre-order
ordinal), `level`, `todoKeyword`, `priority`, `title`, `tags` (JSON), `startLine`,
`endLine`, `plannedDate`.

Индексы: `(filePath, startLine)` unique; `todoKeyword`; `plannedDate`.

Решения:

- **tags — JSON-строка**, не отдельная таблица: в M5 по тегам не ищем, а join/второй DAO
  усложняют кэш; `TagJsonCodec` даёт детерминированное экранирование.
- **plannedDate** — raw Org-текст, `DEADLINE` приоритетно над `SCHEDULED`; нормализация
  и `agenda_entries` — M6 (кэш можно пересоздать/расширить destructive migration).
- **agenda_entries не создаётся в M5**: в T-033 нет источника нормализованных дат;
  таблица появится в M6 вместе с парсингом дат.
- **Один `IndexDao`** (abstract class): file/headline-операции вместе, чтобы
  `replaceFile` был настоящим `@Transaction` (upsert file + delete старых +
  insert новых). Отдельные DAO не дали бы атомарность без repository-обёртки.

DAO: `upsertFile/getFile/getAllFiles/countFiles`, `insertHeadlines/deleteHeadlinesByFile/
getHeadlinesByFile`, `searchByTitle` (LIKE NOCASE), `getByTodo`, `getPlanned`,
`replaceFile`, `deleteFile`, `clear`.

`AppDatabase` version 1, `indexDao()`; `AppContainer.appDatabase/indexDao` доступны для T-034.

### Маппинг — `:core:parser` (JVM)

Маппинг вынесен в `:core:parser`, потому что он зависит от `OrgDocument/Headline`, а не
от Android/Room. Он возвращает чистые `OrgFileIndexRow`/`HeadlineIndexRow` (без
`FileFingerprint`/Room), тестируется без SDK. `:app` `IndexEntityMapper` копирует поля в
`@Entity`; логики там нет.

`OrgIndexMapper`:

- pre-order flatten с `headlineIndex`;
- `priority: Char?` → `String?`;
- `tags` → JSON (`TagJsonCodec`);
- `plannedDate = deadline ?: scheduled`;
- `relativePath`/sha/size/mtime/syncedAt передаются вызывающим (T-034 возьмёт из
  манифеста/зеркала).

### Тесты (факт)

- `OrgIndexMapperTest` — **8 тестов** на фикстурах: метаданные файла, pre-order/позиции,
  TODO/priority/tags, deadline-over-scheduled, Unicode, JSON-экранирование, empty.org,
  валидация пустых метаданных.
- `:core:parser:test` — **114 тестов, 0 ошибок** (было 106).
- `:core:io` 200, `:core:editor` 41 — без изменений.
- `IndexDaoTest` — **6 Robolectric-тестов** (in-memory Room): replace без дублей,
  delete/clear, LIKE/todo/planned, отказ при чужом filePath. **Не запускались**:
  `:app` требует Android SDK.
- `:app`/KSP/Room **не компилировались**; это не выдуманный успех.

## Acceptance criteria

- AC-1: Схема покрывает поиск (title/todo/planned) и позиции; ключ `(filePath,startLine)`
  unique. ✅ (Room-схема написана, компиляция — на SDK).
- AC-2: replaceFile/deleteFile/clear транзакционные; повторный replace не плодит
  дубликаты. ✅ код + Robolectric-заготовка (не запущена).
- AC-3: DAO-тесты и JVM-маппинг. JVM-маппинг ✅; Robolectric ⛔️ до SDK.
- AC-4: БД — кэш: удаление/пересоздание не влияет на файлы; destructive migration. ✅
  по дизайну.

## Definition of done

- ADR-0008/DECISIONS/Version Catalog обновлены; S-006 accepted; docs/06 фактическая схема.
- `./scripts/check.sh` ✅ (JVM; Android SKIP).
- Room/KSP и DAO-тесты честно помечены unverified; дерево чистое.

## Необходимые тесты

- unit JVM: маппинг/JSON/позиции — ✅ 8.
- Robolectric: DAO CRUD/search/transaction — заготовка 6, не запускалась.
- На SDK: `./gradlew :app:kspDebugKotlin :app:testDebugUnitTest`.

## Риски

- **KSP 2.3.12** не проверен в KSP/Room-компиляции без SDK; риск несовместимости с
  Gradle 8.14.6/AGP 8.13.2 или Room 2.8.5. Проверка и fallback (2.3.10/2.3.4) — в
  ADR-0008. Конфигурация проекта проходит.
- Room-схема/DAO/запросы не проверены компилятором; возможны ошибки KSP (индексы,
  `@Transaction`, SQL), которые выявит первый SDK-прогон.
- `plannedDate` — raw deadline/scheduled; для agenda M6 потребуется нормализация и,
  вероятно, `agenda_entries`.
- `tags` JSON не декодируется в M5; поиск по тегам — позже.

## Зависимости

От: S-004 (модель парсера), T-029 (инвалидация после save). На: T-034, T-035.

## Оценка сложности

M

## Затронутые файлы

- `gradle/libs.versions.toml`, `app/build.gradle.kts`, `docs/adr/0008-*`
- `core/parser/.../OrgIndexRows.kt` (+тест)
- `app/.../core/database/{IndexEntities,IndexDao,AppDatabase,IndexEntityMapper}.kt`
- `app/.../app/AppContainer.kt`, `app/src/test/.../IndexDaoTest.kt`
- docs/06, S-006, DECISIONS, STATE, BACKLOG, CHANGELOG

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M5 по S-006) |
| 2026-10-29 | Реализовано: KSP 2.3.12 + room-compiler 2.8.5, Room entities/DAO/AppDatabase, JVM-маппинг, +8 JVM-тестов (parser 114), Robolectric-заготовка 6. Room/KSP не компилировались (нет SDK). |
