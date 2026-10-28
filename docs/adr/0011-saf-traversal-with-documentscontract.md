# ADR-0011: Обход SAF-дерева через `DocumentsContract`, без `androidx.documentfile`

- **Status:** accepted
- **Date:** 2026-10-29

## Context

M1 требует рекурсивного обхода выбранного SAF-дерева и чтения метаданных файлов
(`relativePath`, `displayName`, `sizeBytes`, `lastModified`) — S-002 FR-4/FR-5.
Для 1000 файлов скан не должен блокировать UI (S-002 §10).

После T-011 проверка дерева уже сделана на framework-API (`DocumentsContract.getTreeDocumentId` +
`ContentResolver.query`), и вопрос OQ-012 остался: перейти ли на `DocumentFile`
(`androidx.documentfile:documentfile`) ради удобства обхода?

Факты на 2026-10-29:

- `androidx.documentfile:documentfile` **не входит** в текущий compile classpath `:app`
  (проверено `./gradlew :app:dependencies --configuration debugCompileClasspath` в T-011).
  Добавление — новая зависимость (правило 5 из docs/15-agent-workflow.md).
- Актуальная версия — **1.1.0** (май 2025). AAR ≈ 17 KB, зависимости: `androidx.core`
  (уже есть), `androidx.annotation` (уже есть), `org.jspecify:jspecify:1.0.0`.
  Размер не проблема, вопрос — польза.
- `DocumentFile` даёт удобный API: `fromTreeUri`, `listFiles`, `findFile`, `getName`,
  `length`, `lastModified`, `isDirectory`. Но каждое чтение свойства — отдельный
  `ContentResolver.query`: `listFiles()` возвращает объекты, а `name`/`size`/`mtime`/`type`
  для каждого файла запрашиваются **по одному** (O(N) запросов на N файлов).
  Для 1000 файлов это тысячи IPC/курсоров через DocumentsProvider.
- Прямой `DocumentsContract.buildChildDocumentsUriUsingTree(...)` + один `query` на
  директорию с projection `DOCUMENT_ID, DISPLAY_NAME, MIME_TYPE, SIZE, LAST_MODIFIED`
  даёт все метаданные детей за **один курсор на директорию** (O(число папок)).
- `DocumentFile` не решает проблем ненадёжных провайдеров: mtime/размер всё равно
  приходят из того же `DocumentsContract`, fallback'и всё равно писать нам.

## Decision

- **Не добавляем** `androidx.documentfile:documentfile`. Version Catalog и
  `app/build.gradle.kts` не меняются.
- Рекурсивный скан (T-013) реализуется на framework-API:
  `DocumentsContract.buildChildDocumentsUriUsingTree` + один `ContentResolver.query`
  на директорию, чтение колонок из одного `Cursor`.
- Android-обёртка сканера живёт в `:app` (`core.io`), а чистые функции
  фильтрации/нормализации путей — в JVM-модуле `:core:io` (ADR-0009) и тестируются
  без Android SDK.
- `SafFolderAccess.treeDocumentId(...)` (T-012) остаётся на `DocumentsContract.getTreeDocumentId`.
- Защита от циклов — множество посещённых document id/uri; ошибки чтения отдельной
  папки собираются в warnings и не роняют весь скан.

## Consequences

- Ноль новых зависимостей и версий; поведение консистентно с уже написанным
  `SafFolderAccess`.
- Метаданные читаются одним запросом на папку — важно для S-002 §10 (1000 файлов).
- Цена: больше кода в `:app`: projection, nullable-колонки, сборка child URI,
  обработка `SecurityException`/`IllegalArgumentException` и `CancellationException`.
  Логика обхода прячется за интерфейсом (fake в JVM-тестах), сам ContentResolver
  проверяется instrumented-тестом на fixture-провайдере.
- Если реальный провайдер потребует поведения, специфичного для `DocumentFile`,
  возврат к зависимости оформляется новым ADR, отменяющим этот.

## Alternatives considered

- **Добавить `androidx.documentfile:documentfile:1.1.0`:** отклонено — не даёт
  функциональных преимуществ, но добавляет зависимость и провоцирует O(N) запросов
  при чтении метаданных; для 1000 файлов это заметно медленнее одного курсора на папку.
- **`DocumentFile` только для `fromTreeUri`/`listFiles`, метаданные — прямыми запросами:**
  отклонено — смешение двух API без выгоды; `getTreeDocumentId` + `buildChildDocumentsUriUsingTree`
  покрывают то же самое.
- **`java.io.File` по пути из uri:** невозможно в scoped storage/SAF.
