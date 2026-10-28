# S-001: Repository bootstrap (M0)

- **ID:** S-001
- **Статус:** implemented
- **Связанные ADR:** 0001, 0007, 0008, 0009, 0010
- **Milestone:** M0

## 1. Проблема

Нет репозитория, процесса и воспроизводимой сборки. Нужен фундамент, с которым будущие агенты работают по SDD без потери контекста.

## 2. Цель

Репозиторий с: документационным каркасом, ADR, спецификациями/задачами, Gradle-проектом (Kotlin DSL + Version Catalog), Compose-скелетом, JVM-тестами, скриптами проверки, фикстурами.

## 3. Не-цель

- Реализация M1–M9 функциональности.
- Инструментированные тесты как обязательные.
- Полная настройка CI.

## 4. Пользовательские сценарии

Разработчик/агент: клонирует репозиторий → читает STATE/README → запускает `./scripts/check.sh` → видит честный статус (что прошло, что пропущено и почему).

## 5. Функциональные требования

- FR-1: git-репозиторий с `.gitignore` (Android/Kotlin/Gradle/IDE/OS).
- FR-2: Документы: 00-vision … 15-agent-workflow, STATE, BACKLOG, OPEN-QUESTIONS, DECISIONS, CHANGELOG, README, LICENSE.
- FR-3: ADR 0001–0010; шаблоны спецификаций и задач; спецификации S-001…S-008.
- FR-4: Gradle: Kotlin DSL, Version Catalog (`gradle/libs.versions.toml`), wrapper.
- FR-5: Модуль `:app`: минимальный Compose-экран «andromacs: SDD bootstrap successful»; без разрешений в манифесте.
- FR-6: Модуль `:core:io` (чистый JVM): `FileFingerprint`, `FileChangeDetector` + unit-тесты.
- FR-7: Фикстуры `test-fixtures/org/` (11 файлов, включая edge cases).
- FR-8: `scripts/check.sh`: `gradlew --version`, `tasks`, `test`, `lint`, `assembleDebug`; при отсутствии SDK — понятный статус и команды для человека; `scripts/maybe-run-tests.sh` — JVM-тесты без SDK.

## 6. Нефункциональные требования

- Тесты JVM запускаются без Android SDK.
- Скрипты идемпотентны и не падают молча.

## 7. UX/UI требования

Экран-заглушка с текстом «andromacs: SDD bootstrap successful» (материальная тема, тёмная/светлая).

## 8. Edge cases

- Нет Java в PATH → скрипт объясняет и даёт команду установки.
- Нет Android SDK → скрипт запускает JVM-тесты, честно сообщает о пропуске Android-части.
- Пустая директория → корректная инициализация.

## 9. Security / Privacy

- Манифест без разрешений; без сетевых вызовов (ADR-0010).

## 10. Performance

- Не применимо (каркас); тесты — быстрые JVM-юниты.

## 11. Изменения в архитектуре

- Появление мультимодульности (`:app` + `:core:io`) — ADR-0009.
- Версии toolchain — ADR-0008.

## 12. План реализации

T-001 → T-010 (см. docs/tasks/), по порядку: репо → доки → ADR → спекs/задачи → Gradle → код → фикстуры → скрипты → верификация.

## 13. Критерии приёмки

- AC-1: `git log` содержит коммиты M0 в формате Conventional Commits.
- AC-2: Все документы из FR-2 существуют и непустые.
- AC-3: `./scripts/check.sh` выполняется и выдаёт честный отчёт (на машине без SDK — skip Android + зелёные JVM-тесты).
- AC-4: `:core:io` тесты проходят на JVM.
- AC-5: Версии из ADR-0008 совпадают с Version Catalog.
- AC-6: STATE.md отражает фактическое состояние (включая непроверенную Android-сборку при отсутствии SDK).

## 14. Тест-кейсы

- TC-1 (unit): SHA-256 пустого содержимого == `e3b0c44…` (FileFingerprintTest).
- TC-2 (unit): детектор изменений: added/modified/unchanged(mtime-only)/deleted (FileChangeDetectorTest).
- TC-3 (unit): фикстуры существуют и читаются через `andromacs.fixtures.dir` (FixtureFileTest).
- TC-4 (unit): BuildInfo содержит требуемый bootstrap-текст (в `:app`, при наличии SDK).

## 15. Зависимости

- От: ничего. На: весь проект.

## 16. Open Questions

- OQ-009 (DI), OQ-010 (несколько папок) — не блокируют M0.
