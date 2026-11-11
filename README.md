# andromacs

Android-приложение для работы с файлами [Org-mode](https://orgmode.org/) на телефоне.

**Статус проекта:** **M0–M12 реализованы и закрыты.** Тесты — **934**, 0 failures
(включая `:app` Compose/Robolectric); `scripts/check.sh` — SUCCESS на машине с
Android SDK 36. Встроенный Emacs 31.1 (Termux-сборка, ADR-0012) проверен на
эмуляторе arm64: процесс `libemacs.so` из `nativeLibraryDir`, протокол
`hello`/`status`, семантические методы `agenda/build` (метка «Agenda: Emacs»),
`file/index`/`file/changed` и `outline/query` (меню «Emacs-запрос…»). В outline
есть narrowing и фокус на поддереве (S-012). Остаётся:
instrumented-тесты и ручной прогон экранов на устройстве, юридический разбор
GPLv3 до публикации, write-path через движок (только spike). Сборка — **только
`arm64-v8a`** (T-099): x86_64 больше не поддерживается. Чеклист — в
[docs/STATE.md](docs/STATE.md).

## Идея

- Пользователь работает с обычными файлами `.org`, лежащими во внешней папке устройства (через Storage Access Framework).
- **Файлы `.org` — единственный источник правды.** База данных приложения — только кэш/индекс, который всегда можно пересоздать из файлов.
- Приложение быстрое и автономное: нативный Kotlin-слой отвечает за просмотр, навигацию
  по заголовкам, folding, редактирование, TODO/теги, поиск, agenda, refile, свойства,
  clocking, ссылки, capture-шаблоны и фильтры agenda.
- **Emacs — опциональный фоновый семантический движок** для сложных операций (полный agenda, capture, refile, export). Приложение полностью работает без него и **несёт встроенный Emacs 31.1** (ADR-0012): включается в настройках, внешняя команда остаётся override.

## Архитектура (кратко)

```
SAF (папка пользователя с .org)
        │  scan / watch / write-back
        ▼
Приватное зеркало (filesDir/mirror)  ────►  Room (кэш/индекс)  ────►  Compose UI
        ▲                                    (пересоздаётся из файлов)
        │ JSON-RPC (локальный канал), только фрагменты и патчи
Emacs sidecar (опционально, не в MVP)
```

Подробно: [docs/05-architecture.md](docs/05-architecture.md), [docs/07-file-access-and-sync.md](docs/07-file-access-and-sync.md), [docs/09-emacs-bridge.md](docs/09-emacs-bridge.md).

## Процесс разработки: SDD

Разработка идёт строго по Spec-Driven Development:

1. Сначала спецификация → 2. декомпозиция на задачи → 3. реализация → 4. тесты и обновление документации.
5. **Крупная функциональность без спецификации не реализуется.**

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

Текущие JVM-наборы: `:core:io` 219, `:core:parser` 196, `:core:editor` 92,
`:core:emacs` 99, `:app` 164 × 2 варианта сборки — итого 934 теста, 0 failures
(2026-11-10).

> В текущем окружении Android SDK 36 установлен: `scripts/check.sh` (test + lint +
> assembleDebug) — SUCCESS; instrumented-тесты (`androidTest`) по-прежнему требуют
> эмулятора и не запускались.

## Структура репозитория

```
app/                 — Android-приложение (Compose UI, SAF, Room, WorkManager)
core/io/             — чистый JVM-модуль: файловые отпечатки и детекция изменений
docs/                — вся SDD-документация (vision, ADR, specs, tasks)
emacs/               — заметки по Emacs-sidecar (не код)
scripts/             — check.sh, maybe-run-tests.sh
test-fixtures/org/   — golden-файлы .org для тестов
```

## Лицензия

[Apache License 2.0](LICENSE).
