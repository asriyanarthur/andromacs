# 05. Architecture

> **Поправка ADR-0024 (2026-12-06):** Emacs обязателен и всегда включён
> (ADR-0005 заменён). Инвариант 4 читается так: недоступность движка — отказ,
> а не пользовательский режим (OQ-049); контракт `EmacsEngine` остаётся
> единственной точкой зависимости.

## Обзор

```
                         ┌──────────────────────────────┐
                         │  Compose UI (feature.*)      │
                         │  files / outline / editor /  │
                         │  agenda / settings           │
                         └──────────────┬───────────────┘
                                        │ StateFlow / ViewModel
   ┌────────────────────────────────────┼───────────────────────────────────┐
   │                 :app (Android, com.example.andromacs)                    │
   │  ┌──────────────┐  ┌─────────────┐  ┌──────────────┐  ┌──────────────┐  │
   │  │ core.io      │  │ core.mirror │  │ core.database│  │ core.parser  │  │
   │  │ (SAF-адаптер)│  │ (зеркало,   │  │ (Room: кэш/  │  │ (инкремент., │  │
   │  │              │  │  sync,      │  │  индекс)     │  │  построчный) │  │
   │  │              │  │  конфликты) │  │              │  │              │  │
   │  └──────┬───────┘  └─────────────┘  └──────────────┘  └──────────────┘  │
   │         │                                                               │
   │  ┌──────▼───────────────────────┐    ┌───────────────────────────────┐  │
   │  │ emacs.bridge (EmacsEngine,   │    │ WorkManager: scan/sync/index  │  │
   │  │ JSON-RPC client, fakes)      │    │ (фоновые задачи)              │  │
   │  └──────────────────────────────┘    └───────────────────────────────┘  │
   └──────────────────────────────────────────────────────────────────────────┘
                    │                                  │
        SAF (external folder)            filesDir/mirror (приватное зеркало)
                    │                                  │
                    └──────────  синхронизация  ────────┘
                                   │ (локальный IPC, JSON-RPC/NDJSON)
                        ┌──────────▼──────────┐
                        │ Emacs sidecar        │  ← всегда включён (ADR-0024)
                        │ (внешний процесс)    │
                        └─────────────────────┘
```

## Слои и модули

### Модуль `:core:io` (чистый JVM, без Android)

- `FileFingerprint` (SHA-256, size, mtime), `FileChangeDetector`.
- **Причина отдельного модуля:** JVM-тесты работают без Android SDK (ADR-0009).
- Сюда же позже переедет вся чистая логика: парсер, ревизии, конфликты.

### Модуль `:core:editor` (чистый JVM)

- `EditorBuffer` — immutable byte-faithful line buffer (BOM, LF/CRLF, final newline).
- `EditHistory` — snapshot undo/redo: cap 100 шагов и 16 MiB, rebase dirty-baseline при save.
- `CaptureFormat` — форматирование timestamp-записи для `inbox.org`.
- **Причина отдельного модуля:** та же JVM-тестируемость без Android SDK (ADR-0009).

### Модуль `:core:emacs` (чистый JVM)

- JSON-RPC 2.0/NDJSON модели, typed calls/results, ошибки, path/payload guards (M7).
- Зависимость только от `:core:io` (`ScanPath`); без Android/сетевых API.

### Модуль `:core:logging` (чистый JVM)

- Журнал диагностики (M13, ADR-0013): `LogRecord` (событие/тайминг/счётчик),
  `LogSink`, `PerformanceCounters` (count/total/min/max/average), `EventLog`
  (фасад: события, измерения, кольцо последних записей), `LogFormatter`.
- Зависимость только от `kotlinx-coroutines-core` (suspend-вариант измерения);
  без Android- и сетевых API.
- **Причина отдельного модуля:** те же JVM-тесты без Android SDK (ADR-0009).

### Rust-ядро `rust/org-parser` (ADR-0016)

- Cargo-workspace `rust/`: `scanner` (порт построчных правил v1 — источник
  семантики), `syntax` (вендоренная `tree-sitter-org`: структура и база
  инкрементальности), `mapping` (CST → факты модели + диагностика),
  `flat`/`cache` (bincode wire-формат и кэш разбора).
- Интерфейс ядра описан UniFFI (`api.rs`); транспорт на Android и в JVM —
  JNI-мост `jni.rs` ↔ `NativeOrgParser` (`:core:parser`): один вызов —
  bincode-блоб → `OrgDocument`.
- Используется, когда `liborg_parser.so` загрузилась
  (`OrgDocumentReader.preferredEngine()`); иначе — прозрачный откат на
  Kotlin-парсер (NFR-14).
  **Уточнено ADR-0017 (2026-11-11):** Kotlin-парсер удалён, Rust-ядро — единственный
  источник модели; отката нет, при недоступности библиотеки приложение не падает,
  но функции на модели отключаются с явным сообщением (`error.parser.native`).
- Сборка: `scripts/build-rust.sh` (host + NDK, по умолчанию только
  `arm64-v8a`) → Gradle-задача `prepareRustParser` кладёт `liborg_parser.so`
  в `jniLibs` APK (как emacs-dist; `-PskipRustParser=true` — сборка без Rust).

### `:app` — Android-приложение

| Пакет | Ответственность | Спека |
|---|---|---|
| `com.example.andromacs.app` | Application, DI-корни, BuildInfo | S-001 |
| `core.common` | утилиты, Result-обёртки, диспетчеры | — |
| `core.io` | SAF-адаптер: `DocumentsContract`, чтение/запись через ContentResolver (ADR-0011) | S-002 |
| `core.mirror` | зеркало, синхронизация, трекинг состояния | S-003 |
| `core.database` | Room-кэш/индекс (не источник правды) | S-006 |
| `core.index` | Android-обвязка индексатора, worker, статус | S-006 |
| `core.parser` | парсер `.org` (позиции, инкрементальность) | S-004 |
| `core.logging` | журнал событий и счётчики производительности (Logcat + файл) | S-013 |
| `feature.files` | экран списка файлов | S-002 |
| `feature.outline` | дерево заголовков, folding | S-004 |
| `feature.editor` | редактирование, сохранение, конфликты, undo/redo | S-005 |
| `feature.capture` | быстрая заметка в `inbox.org` | S-005 |
| `feature.agenda` | простая повестка | S-007 |
| `feature.settings` | настройки, статус синхронизации | S-002 |
| `feature.diagnostics` | экран «Диагностика»: агрегаты и последние события | S-013 |
| `emacs.bridge` | `EmacsEngine`, протокол, фейки | S-008 |

### Потоки данных

1. **Scan:** SAF → список файлов → сравнение с предыдущим состоянием (`FileChangeDetector`) → обновление зеркала только изменённых.
2. **Open:** запрос → зеркало (быстрый локальный файл) → парсер → модель outline → UI.
3. **Save:** редактор → проверка ревизии → запись в зеркало → атомарная запись через SAF → обновление fingerprint.
4. **Capture:** текст заметки → `CaptureFormat` (timestamp-заголовок) → чтение текущего `inbox.org` → `SavePipeline.create/save` → SAF + манифест.
5. **Index:** любая инвалидация (save/capture, завершённый sync, смена TODO-ключевых слов, ручной запрос, `IndexWorker`) → `IndexCoordinator` — единственная точка исполнения прохода (S-025): коалисинг серии вызовов (не более одного отложенного прохода), проход целиком под общим `mirrorMutex`, публикация `IndexStatus` и `perf.index.pass` — только из координатора → тело прохода `SafOrgIndexer`/`OrgIndexer` (mirror manifest + document reader) → Room (кэш) → поиск/agenda; индекс пересоздаваем.
6. **Emacs:** только по явному запросу → JSON-RPC → результат → UI. Файлы целиком не передаются (ADR-0006).

## Ключевые инварианты

1. Внешний файл — источник правды; зеркало и Room — производные, пересоздаваемые.
2. Запись во внешний файл — только после проверки ревизии, атомарно, с конфликт-обработкой.
3. Тяжёлая работа — только в Dispatchers.IO/Default или WorkManager; никогда в main.
4. Emacs недоступен ⇒ всё работает; Emacs доступен ⇒ строго через контракт `EmacsEngine`.
5. Никакого сетевого I/O в MVP.

## Навигация

- Одна Activity: `MainActivity` (~84 строки) — только роутинг, без экран-флагов;
  корневая композиция и граф экранов — `ui/AppRoot.kt` (S-026).
- Модель — типизированный стек в `ui/navigation`: `Screen` (12 целей с
  параметрами: файл + `initialStartLine?`, поиск с экраном-источником и т.д.),
  `NavState` (push/pop/replace + `Saver` — переживает config change и смерть
  процесса), `NavTransitions` (`openAgenda`, открытие файла/поиска) — чистые
  функции над стеком, покрыты JVM-тестами.
- «Назад» — **единственный** `NavigationBackHandler` в корневой композиции;
  приоритет считает чистая `BackRouting`: (1) drawer открыта → закрыть;
  (2) контекстное действие верхнего экрана через `ScreenBackGuard` (editor
  dirty/conflict → диалог, outline narrowing → снять сужение) → остаться;
  (3) pop; (4) корень → выход из приложения (OQ-041).
- Ручных `rememberSaveable`-флагов экранов (`editing`, `searching`, `openFile`,
  `openAtLine`, …) больше нет — ветвление заменено `when (navState.top)`.
  `androidx.navigation` не добавлена; ADR-0019.

## DI

- Пока вручную (Application + фабрики ViewModel). Dagger/Hilt — не раньше, чем возникнет боль; добавление требует ADR.
- `AppContainer` — DI-корень; `NavState` — activity-scoped (в `MainActivity`),
  переживает переходы экранов и восстановление после смерти процесса.

## Ссылки

- [docs/06-data-model.md](06-data-model.md) — сущности и Room-схема.
- [docs/07-file-access-and-sync.md](07-file-access-and-sync.md) — SAF, зеркало, конфликты.
- [docs/08-local-org-parser.md](08-local-org-parser.md) — парсер.
- [docs/09-emacs-bridge.md](09-emacs-bridge.md) — Emacs-мост.
- ADR: [0001](adr/0001-use-kotlin-and-compose.md), [0002](adr/0002-use-saf-with-private-mirror.md), [0004](adr/0004-room-is-cache-only.md), [0009](adr/0009-pure-jvm-core-modules.md).
