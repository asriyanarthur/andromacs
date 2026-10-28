# T-025: Outline-экран: дерево, бейджи TODO/тегов

- **ID:** T-025
- **Статус:** done (JVM-часть выполнена; `:app`/UI/SDK не собирались — нет SDK)
- **Milestone:** M3
- **Связь со спецификацией:** S-004

## Контекст

Главный экран чтения файла: переход из списка, дерево заголовков с метаданными,
базовый folding.

## Что сделано (2026-10-29)

### Навигация (без новых зависимостей)

- Compose Navigation **не добавлялась**: для двух экранов (Files → Outline) достаточно
  ручного back stack.
- `MainActivity`: `rememberSaveable` хранит относительный путь открытого файла; при
  `null` показывается `FolderSetupRoute`, иначе `OutlineRoute`; «Назад»/системный back
  (`BackHandler`) возвращают к списку. Путь переживает configuration change/process
  recreation.
- `OutlineRoute` создаёт `OutlineViewModel` с ключом `outline:<path>` и вызывает `load()`
  при входе, поэтому повторное открытие перечитывает файл из зеркала (после sync).
- `FolderSetupRoute` больше не показывает toast: тап по файлу вызывает
  `onFileClick(relativePath)`. Список остаётся activity-scoped и сохраняет состояние.
- Новых внешних зависимостей/разрешений нет; добавлена только внутренняя зависимость
  `:app → :core:parser`.

### Загрузка (`feature.outline`)

- `OutlineDocumentRepository` (interface) + `MirrorOutlineDocumentRepository`:
  `FolderSettingsRepository` → `folder_root_id` → `MirrorStore.read(rootId, relativePath)` →
  `OrgDocumentReader.read(ByteArrayInputStream)`. SAF напрямую не используется.
- `OutlineViewModel`: `Loading` → `Loaded(OrgDocument)` / `Error(reason, message)`;
  `retry()`; всё чтение/парсинг — на `Dispatchers.IO` (инъекция для тестов),
  `CancellationException` пробрасывается. Причины ошибок:
  `ROOT_ID_MISSING`, `NOT_IN_MIRROR` (файл не синхронизирован), `READ_ERROR`.
- `OutlineState` — sealed-состояния; UI показывает объяснение причины, деталь и «Повторить».

### Экран (`OutlineScreen`)

- Material3 `Scaffold` + `TopAppBar`: имя файла (из `relativePath`), кнопка «Назад».
- `LazyColumn` с ключом `headline.startLine` (стабильно для 10k заголовков):
  - отступ по уровню `(level-1)`, уровни > 8 — тот же отступ (чистый
    `OutlineTree.indentLevel`, не уезжает за экран);
  - TODO-бейдж: цвет по `TODO/NEXT/WAITING/DONE`, кастомный ключ — нейтральный
    `OTHER` (чистый `TodoBadges`);
  - приоритет `[#A]`, теги чипами `:tag:`, планирование одной строкой
    (`SCHEDULED`/`DEADLINE`/`CLOSED` через ` · `);
  - свойства — сворачиваемая секция «Свойства (N)» (по решению T-025);
  - тап по заголовку с детьми — базовый toggle `▸`/`▾`; состояние в памяти экрана
    (полный folding/персистентность — T-026).
- Пустой документ → «Нет заголовков»; loading/error — отдельные состояния.
- `OutlineTree.flatten(roots, collapsed)` (в `:core:parser`) скрывает потомков
  свёрнутого заголовка, сохраняя порядок и соседей.

### Тесты

- `:core:parser` (JVM, **выполнены**):
  - `OutlineTreeTest` (5): порядок обхода, скрытие поддерева, соседи, пустой документ,
    capped indent 1..100;
  - `TodoBadgesTest` (3): TODO/NEXT/WAITING/DONE, null, кастомный/регистр;
  - **`:core:parser:test` — 100 тестов, 0 ошибок (19 классов)**, +8 к T-024.
- `:app` unit (написаны, **не запускались** — нужен Android SDK):
  - `OutlineViewModelTest` (5): Loading, Loaded, NOT_IN_MIRROR, исключение → READ_ERROR,
    retry после ошибки (fake-репозиторий).
- Instrumented (написан, **не запускался** — нужен эмулятор):
  - `OutlineScreenTest` (4): TODO/приоритет/теги/планирование, empty, folding, error/retry.

## Acceptance criteria

- AC-1: `todo.org` отображается с корректными бейджами/тегами — реализовано
  (`TodoBadges` + чипы/планирование); UI-тест написан, но **не выполнен** без
  SDK/эмулятора. Чистая карта бейджей проверена JVM-тестами.
- AC-2: 10k заголовков — плавная прокрутка — реализованы стабильные ключи
  `startLine`, flatten без лишних копий; на устройстве **не проверено**.
- AC-3: ViewModel-состояния покрыты unit-тестами — тесты написаны; запуск требует
  Android SDK, поэтому в текущем окружении **не подтверждён**.

## Definition of done

- `:core:parser:test` — ✅ 100 тестов, 0 ошибок; `:core:io:test` — ✅ 160.
- `./scripts/check.sh` — ✅ (оба JVM-модуля; Android SKIP — нет SDK).
- `:app`/UI не компилировались и не запускались (честно отмечено).
- docs/10, T-025, STATE, BACKLOG, CHANGELOG, roadmap, S-004 обновлены.
- Новых разрешений/внешних зависимостей нет.

## Необходимые тесты

- unit: ViewModel — написаны (не запускались); чистая логика — ✅ JVM.
- instrumented: экран на fixture-данных — написан (не запускался).

## Риски

- Вся Compose/UI-часть не собиралась без Android SDK: возможны ошибки API/импортов,
  которые выявит первый прогон `:app:assembleDebug`/`testDebugUnitTest`.
- `OutlineViewModel` читает из зеркала; если файл изменился в SAF после sync, показывается
  старая копия до обновления списка (M4/T-019 sync решает).
- Folding-состояние локально и теряется при уходе с экрана; T-026.
- Ошибка «файла нет в зеркале» просит обновить список, но не запускает sync автоматически.
- `MirrorStore.read` отдаёт `ByteArray` — для очень больших файлов это копия в памяти;
  потоковое чтение из зеркала — возможная оптимизация позже.
- Глубокие уровни визуально ограничены 8; данные не теряются.

## Зависимости

От: T-024. На: T-026.

## Оценка сложности

L

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/outline/{OutlineState,OutlineDocumentRepository,OutlineViewModel,OutlineScreen}.kt`
- `app/src/main/java/com/example/andromacs/{MainActivity,app/AppContainer}.kt`,
  `feature/files/FolderSetupScreen.kt`, `res/values/strings.xml`, `app/build.gradle.kts`
- `app/src/test/.../feature/outline/OutlineViewModelTest.kt`,
  `app/src/androidTest/.../feature/outline/OutlineScreenTest.kt`
- `core/parser/src/main/java/.../OutlinePresentation.kt` + тесты
- `docs/10-ui-flows.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-28 | Создано (bootstrap-декомпозиция M3) |
| 2026-10-29 | Реализовано: ручная навигация Files→Outline, `OutlineViewModel`/repository (mirror→parser), экран с деревом/TODO/тегами/планированием/свойствами и базовым folding; чистая логика в `:core:parser` (+8 JVM-тестов); app/instrumented тесты написаны, но не запускались (нет SDK). |
