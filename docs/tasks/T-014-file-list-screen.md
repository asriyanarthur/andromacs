# T-014: Экран списка файлов

- **ID:** T-014
- **Статус:** done (Android-сборка и запуск не проверены — нет SDK)
- **Milestone:** M1
- **Связь со спецификацией:** S-002
- **Связанные ADR:** 0011

## Контекст

После T-013 скан возвращает `List<OrgFileSummary>`, но UI показывал только количество
файлов. Нужен полноценный экран списка (S-002 FR-6/FR-7, US-02).

## Что сделано (2026-10-29)

- **`:core:io`**
  - `OrgFileSorting` — чистый компаратор: mtime **desc**, файлы без mtime — в конце,
    при равенстве (и для null) — по `relativePath` asc. Детерминированно.
  - 6 JVM-тестов `OrgFileSortingTest` (реально выполнены).
- **`FolderScanner`/прогресс**
  - `FolderScanner.scan(..., onProgress: (ScanProgress) -> Unit)`; `SafFolderScanner`
    прокидывает callback в `FolderTreeScanner`.
  - `FolderSetupState.Loading(progress)`; UI показывает «Сканирование: папок — N,
    файлов — M».
  - `FolderSetupViewModel` сортирует результаты через `OrgFileSorting.sorted(...)` и
    защищает состояние от progress-колбэков устаревшего скана (`scanToken`).
- **Экран (`FolderSetupScreen`)**
  - Заголовок «Файлы .org», uri папки, кнопки «Обновить» и «Выбрать другую папку»,
    счётчик файлов, `Сканировано: <относительное/абсолютное время>`, warnings.
  - `LazyColumn` с `key = relativePath`; `FileListItem`: имя, относительный путь
    (если отличается), размер через системный `Formatter.formatShortFileSize`,
    mtime через `DateUtils.getRelativeTimeSpanString` (недавние — относительно,
    старые — дата; локализация системная).
  - Пустое состояние: «Файлов .org нет» + объяснение.
  - Тап по файлу — явная заглушка: toast «Открытие «…» появится в M3»
    (`onFileClick`, `testTag("file:<relativePath>")` для UI-тестов).
  - Состояния `Loading`/`NoFolder`/`Error` сохранены; «Повторить» и «Выбрать другую
    папку» доступны из ошибки.
- **Решение по ViewModel:** отдельный `FilesViewModel` **не выделялся**. Сейчас один
  экран и один lifecycle; отдельный VM дублировал бы состояние папки/скана и требовал
  синхронизации между VM без навигации. Разделение — при появлении outline/editor (M3);
  причина зафиксирована в KDoc `FolderSetupViewModel`.
- Новых зависимостей/разрешений нет.

## Acceptance criteria

- AC-1: Список отображает результаты скана; пустое состояние корректно. — Реализовано
  (`LazyColumn` + `EmptyFilesContent`); на устройстве **не проверено** (нет SDK).
- AC-2: «Обновить» перезапускает скан. — Реализовано (`refresh()`), покрыто
  ViewModel-тестами; на устройстве не проверено.
- AC-3: ViewModel-состояния покрыты unit-тестами (fake scanner). — 21 тест
  `FolderSetupViewModelTest` (включая сортировку и прогресс); **не выполнены** — `:app`
  требует Android SDK.

## Definition of done

- AC реализованы (с оговоркой о проверке на устройстве).
- `:core:io:test` — ✅ 54 теста, 0 ошибок (+6 `OrgFileSortingTest`).
- `scripts/check.sh` — ✅ exit 0, Android-часть честно SKIP.
- Документы обновлены; коммиты Conventional Commits.

## Необходимые тесты

- unit (`:core:io`, **выполнены**): `OrgFileSortingTest` — 6 тестов (новые первыми,
  null в конце, tie-break по пути, все null, пустой список, без мутации входа).
- unit (`:app`, **не выполнены**): `FolderSetupViewModelTest` — 21 тест, добавлены
  «результаты сортируются по mtime desc» и «progress виден во время скана» (сбор
  состояний через `backgroundScope`).
- instrumented (`:app`, **не запускались**): `FolderSetupScreenTest` — 9 тестов:
  пикер, прогресс, список/счётчик, клик по `FileListItem`, пустое состояние,
  refresh, error/retry.

## Риски

- Форматирование размера/mtime зависит от локали и системных API; тесты на точные
  строки не пишем (проверяется наличие элементов, а не формат).
- `DateUtils`/`Formatter` на вендорских прошивках могут отличаться — на устройстве
  не проверялось.
- Список не виртуализирует группировку по папкам: плоский `LazyColumn` с
  `relativePath`; для 1000 файлов ок (S-002 §10), группировка — при необходимости.
- Один ViewModel на picker+list; при росте фичи (M3) разделить.

## Зависимости

От: T-013. На: M3 (открытие файла), T-015.

## Оценка сложности

M

## Затронутые файлы

- `core/io/src/main/java/com/example/andromacs/core/io/OrgFileSorting.kt` + тест
- `app/.../core/io/FolderScanner.kt`, `SafFolderScanner.kt`
- `app/.../feature/files/{FolderSetupState,FolderSetupViewModel,FolderSetupScreen}.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/test/.../FolderSetupViewModelTest.kt`, `app/src/androidTest/.../FolderSetupScreenTest.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-28 | Создано (bootstrap-декомпозиция M1) |
| 2026-10-29 | Реализовано: список `LazyColumn`, `FileListItem`, `OrgFileSorting` (mtime desc), прогресс скана, пустое состояние, toast-заглушка открытия. Отдельный `FilesViewModel` не выделялся (обоснование в описании). Статус `todo` → `done`. Android-сборка не проверена (нет SDK). |
