# andromacs

Android-приложение для работы с файлами [Org-mode](https://orgmode.org/) на телефоне.

**Статус проекта:** **M0–M29 и M31 реализованы**; M30 (CI-хуки + починка
chronic instrumented-падений) — на финальной верификации; план M32–M34
(навигационный стек S-026, ContentObserver S-027, аудит редактора) — в
[docs/BACKLOG.md](docs/BACKLOG.md). Тесты — **1300 JVM**, 0 failures;
`scripts/check.sh` — SUCCESS; E2E (Maestro, 15 флоу) — 15/15 PASS на эмуляторе
arm64. Парсер — **Rust-ядро** (единственный источник модели, ADR-0017);
встроенный Emacs 31.1 остаётся движком org-запросов повестки и `outline/query`
(ADR-0018; выключен по умолчанию, ADR-0005). Сборка — **только `arm64-v8a`**
(T-099). Юридический разбор GPLv3 отложен до планов публичного релиза
(ADR-0018, поправка 2026-11-14). Текущее состояние — в
[docs/STATE.md](docs/STATE.md).

## Идея

- Пользователь работает с обычными файлами `.org`, лежащими во внешней папке устройства (через Storage Access Framework).
- **Файлы `.org` — единственный источник правды.** База данных приложения — только кэш/индекс, который всегда можно пересоздать из файлов.
- Приложение быстрое и автономное: нативный Kotlin-слой отвечает за просмотр, навигацию
  по заголовкам, folding, редактирование, TODO/теги, поиск, agenda, refile, свойства,
  clocking, ссылки, capture-шаблоны и фильтры agenda.
- **Emacs — обязательный фоновый семантический движок** для сложных операций (полный agenda, capture, refile, export), **всегда включён** (ADR-0024). Приложение **несёт встроенный Emacs 31.1** (ADR-0012); движок стартует вместе с приложением и восстанавливается сам после смерти процесса. При отказе движка базовые сценарии работают, движковые функции дают явный отказ (OQ-049).

## Архитектура (кратко)

```
SAF (папка пользователя с .org)
        │  scan / watch / write-back
        ▼
Приватное зеркало (filesDir/mirror)  ────►  Room (кэш/индекс)  ────►  Compose UI
        ▲                                    (пересоздаётся из файлов)
        │ JSON-RPC (локальный канал), только фрагменты и патчи
Emacs sidecar (всегда включён, ADR-0024)
```

Подробно: [docs/05-architecture.md](docs/05-architecture.md), [docs/07-file-access-and-sync.md](docs/07-file-access-and-sync.md), [docs/09-emacs-bridge.md](docs/09-emacs-bridge.md).

## Процесс разработки: SDD

Разработка идёт строго по Spec-Driven Development:

1. Сначала спецификация → 2. декомпозиция на задачи → 3. реализация → 4. тесты и обновление документации.
5. **Крупная функциональность без спецификации не реализуется.**

Точка входа для новой сессии/контрибьютора: [docs/START-HERE.md](docs/START-HERE.md).
Обязательное чтение для агентов: [docs/15-agent-workflow.md](docs/15-agent-workflow.md).

Индекс документации:

| Документ | Содержание |
|---|---|
| [docs/STATE.md](docs/STATE.md) | Текущий статус проекта |
| [docs/BACKLOG.md](docs/BACKLOG.md) | Задачи и их статусы |
| [docs/OPEN-QUESTIONS.md](docs/OPEN-QUESTIONS.md) | Открытые вопросы |
| [docs/DECISIONS.md](docs/DECISIONS.md) | Журнал решений |
| [docs/14-roadmap.md](docs/14-roadmap.md) | Роадмап M0–M9 |
| [docs/adr/](docs/adr/) | Architectural Decision Records |
| [docs/specs/](docs/specs/) | Спецификации (S-001…) |
| [docs/tasks/](docs/tasks/) | Задачи (T-001…) |

## Сборка и проверка

Требования:

- JDK 17+ (проверено с OpenJDK 17).
- Android SDK (для сборки приложения; `compileSdk 36`, `minSdk 26`).

```bash
# Полная проверка (сама определяет, что доступно в окружении):
./scripts/check.sh

# Только JVM-тесты (работают БЕЗ Android SDK):
JAVA_HOME=/path/to/jdk17 ./gradlew :core:io:test :core:parser:test \
    :core:editor:test :core:emacs:test

# Сборка приложения (требует Android SDK; один APK arm64-v8a, T-099):
./gradlew test
./gradlew assembleDebug
```

Текущие JVM-наборы: `:core:io` 243, `:core:parser` 218, `:core:editor` 142,
`:core:emacs` 99, `:core:logging` 26, `:app` 572 (286 × 2 варианта сборки) —
итого **1300** тестов, 0 failures (2026-11-14); Rust — 19 cargo-тестов.
Локальные гейты: `scripts/install-hooks.sh` ставит три хука — pre-commit
(docs-lint), commit-msg (Conventional Commits + task-guard + fixture-guard),
pre-push (`scripts/check.sh`, включает docs-lint; T-141/T-396). CI
(GitHub Actions) — второй независимый гейт: тот же `scripts/check.sh`
на каждый push/PR (ADR-0028).

> В текущем окружении Android SDK 36 установлен: `scripts/check.sh` (test + lint +
> assembleDebug) — SUCCESS; instrumented-тесты (`androidTest`) по-прежнему требуют
> эмулятора и не запускались.

## Структура репозитория

```
app/                 — Android-приложение (Compose UI, SAF, Room, WorkManager)
core/io/             — чистый JVM: отпечатки файлов, зеркало, save-pipeline, поиск по тексту
core/parser/         — модель OrgDocument поверх Rust-ядра (JNI/bincode), индекс, agenda-логика
core/editor/         — чистый JVM: EditorBuffer, undo/redo, clocking, refile, properties
core/emacs/          — чистый JVM: контракт EmacsEngine, JSON-RPC/NDJSON, транспорт
core/logging/        — чистый JVM: журнал событий и счётчики производительности
rust/                — cargo-workspace: org-parser (сканер v1 + tree-sitter-org, JNI-мост)
docs/                — вся SDD-документация (vision, ADR, specs, tasks)
emacs/               — заметки по Emacs-sidecar (не код)
scripts/             — check.sh, build-rust.sh, emacs-dist.py, install-hooks.sh
.maestro/            — E2E-флоу (15) + run.sh
test-fixtures/org/   — golden-файлы .org для тестов
```

## Лицензия

**GPL-3.0-or-later** ([LICENSE](LICENSE)); решение и обоснование —
[ADR-0029](docs/adr/0029-license-gpl3-or-later.md). Приложение
распространяется вместе с GNU Emacs (GPL-3.0-or-later); сторонние
компоненты сохраняют свои лицензии (Roboto Mono — Apache-2.0,
[`third_party/RobotoMono-LICENSE.txt`](third_party/RobotoMono-LICENSE.txt)).

## Сторонние компоненты

- **Roboto Mono** (Regular/Bold/Italic/BoldItalic, статические TTF) —
  встроенный моноширинный шрифт приложения (S-034 ред. 2026-11-15, ADR-0021
  ревизия): ресурсы `app/src/main/res/font/roboto_mono_*.ttf`. Лицензия —
  [Apache License 2.0](third_party/RobotoMono-LICENSE.txt)
  (`third_party/RobotoMono-LICENSE.txt`).
