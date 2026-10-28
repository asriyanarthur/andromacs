# Changelog

Все заметные изменения проекта фиксируются здесь в формате [Keep a Changelog](https://keepachangelog.com/ru/1.1.0/).
Версионирование пока ведётся по майлстоунам (M0–M9), см. [docs/14-roadmap.md](docs/14-roadmap.md).

## [M0] Repository bootstrap

### Added

- Репозиторий: git, `.gitignore`, `LICENSE` (Apache-2.0), `README.md`.
- Полный каркас SDD-документации: vision, scope, requirements, architecture, data model, file sync, parser, emacs bridge, UI flows, performance, security, testing, roadmap, agent workflow, STATE, BACKLOG, OPEN-QUESTIONS, DECISIONS.
- 10 ADR (Kotlin/Compose, SAF+зеркало, файлы как источник правды, Room как кэш, Emacs как опциональный sidecar, запрет прогона целых файлов в Emacs, SDD-процесс, toolchain, чистые JVM-модули, запрет сети в MVP).
- Спецификации S-001…S-008 и шаблоны спецификаций/задач.
- Декомпозиция M0–M3: задачи T-001…T-026, BACKLOG.
- Gradle-проект: Kotlin DSL, Version Catalog, wrapper 8.14.6, AGP 8.13.2, Kotlin 2.3.21, Compose BOM 2026.01.01, compileSdk 36 / minSdk 26.
- Модуль `:app`: минимальный Compose-экран «andromacs: SDD bootstrap successful», тема, иконка, unit/Robolectric-заготовки, androidTest-заготовка.
- Модуль `:core:io` (чистый JVM): `FileFingerprint` (SHA-256/size/mtime), `FileChangeDetector` (added/modified/deleted/unchanged) + unit-тесты, работающие без Android SDK.
- Корпус тестовых фикстур `test-fixtures/org/` (11 файлов, включая edge cases).
- Скрипты `scripts/check.sh`, `scripts/maybe-run-tests.sh`.
- Каталог `emacs/` с заметками по интеграции.

### Changed

- Проект переименован: **OrgDroid → andromacs** (`rootProject.name`, app label, package `com.example.andromacs`, docs, системное свойство фикстур `andromacs.fixtures.dir`).

### Removed

- (пусто)
