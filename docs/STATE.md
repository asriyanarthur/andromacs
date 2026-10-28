# STATE — текущее состояние проекта

> Обновлять после каждой задачи (правило 7 из [docs/15-agent-workflow.md](15-agent-workflow.md)).
> Дата последнего обновления: 2026-10-29.

## Общий статус

- **Milestone:** M0 (Repository bootstrap) — **завершён** (с оговоркой: Android-сборка не проверена — нет SDK).
- **Milestone:** M1 (SAF folder access) — **в работе**: T-011 (выбор папки) — **done**;
  следующие — T-012 (остатки персистентности), T-013 (скан), T-014 (список), T-015 (недоступная папка).
- **Emacs-движок:** не требуется; только архитектурный контракт (M7).

## Что сделано (M0)

- git-репозиторий инициализирован; коммиты в формате Conventional Commits (см. `git log`).
- Полный каркас документации: vision…agent-workflow, STATE, BACKLOG, OPEN-QUESTIONS, DECISIONS, CHANGELOG.
- 10 ADR: [docs/adr/](adr/) (0001–0010).
- Спецификации: S-001 ✅ implemented; S-002…S-004 accepted; S-005…S-008 draft; TEMPLATE для спек и задач.
- Задачи: T-001…T-010 (M0, done), T-011 (M1, done), T-012…T-026 (todo) — см. [docs/BACKLOG.md](BACKLOG.md).
- Gradle-проект: Kotlin DSL, Version Catalog ([gradle/libs.versions.toml](../gradle/libs.versions.toml)), wrapper Gradle 8.14.6.
- Модуль `:app`: Compose-скелет, тема, иконка, манифест без разрешений.
- Модуль `:core:io` (чистый JVM): `FileFingerprint`, `FileChangeDetector` + unit-тесты.
- Фикстуры: 11 файлов в [test-fixtures/org/](../test-fixtures/org/).
- Скрипты: [scripts/check.sh](../scripts/check.sh), [scripts/maybe-run-tests.sh](../scripts/maybe-run-tests.sh).
- 2026-10-29: проект переименован **OrgDroid → andromacs** (см. CHANGELOG).

## Что сделано (M1, T-011)

- Экран «Выберите папку» (`feature.files`): заголовок, объяснение, кнопка; системный пикер
  `ActivityResultContracts.OpenDocumentTree`; отмена (`null`) не меняет состояние.
- Persistable-разрешение `READ|WRITE` (`SafFolderAccess`, fallback на READ).
- `folder_uri` в DataStore Preferences (`core.settings`, файл `settings`); восстановление при старте:
  сохранённая папка проверяется на persisted grant + доступность дерева (`DocumentsContract`).
- Навигация: `MainActivity` → `FolderSetupRoute`; если папки нет — экран выбора, если есть —
  заглушка «Папка выбрана» (список файлов — T-014).
- Ручной DI: `AppContainer`; манифест без новых разрешений (SAF не требует декларации).

## Результаты проверки (фактические, не выдуманные)

| Проверка | Результат | Комментарий |
|---|---|---|
| `./gradlew --version` | ✅ Gradle 8.14.6 (JDK 17, Homebrew) | работает |
| `./gradlew :core:io:test` (JVM) | ✅ 25 тестов, 0 ошибок (3 класса) | работает **без Android SDK**; T-011 не менял `:core:io` |
| Конфигурация билда (`projects`, `:app:tasks`) | ✅ без SDK | AGP 8.13.2 конфигурируется; каталог версий валиден |
| `:app:testDebugUnitTest` / `:app:compileDebugKotlin` / `assembleDebug` / lint | ⛔️ НЕ ПРОВЕРЕНО | без SDK падает на `SDK location not found…`; код T-011 в `:app` не компилировался в этом окружении |
| `FolderSetupViewModelTest` (10 тестов, `app/src/test`) | ⛔️ НЕ ЗАПУЩЕНЫ | модуль `:app` требует Android SDK для unit-тестов |
| `FolderSetupScreenTest` (4 instrumented-теста) | ⛔️ НЕ ЗАПУЩЕНЫ | нужен эмулятор/устройство |
| `scripts/check.sh` | ✅ exit 0, честный SKIP Android-части + инструкции | JVM-тесты зелёные, Android-часть пропущена с объяснением |

**Среда инициализации:** macOS, git 2.50.1, JDK 17 (Homebrew `openjdk@17`), Gradle 9.6.1 (системный, использован только для генерации wrapper), **Android SDK отсутствует**, Android Studio не установлена.

## Что нужно сделать человеку на машине с Android SDK

```bash
# 1. Установить Android Studio (или cmdline-tools) и SDK:
#    platforms;android-36, build-tools;36.0.0
# 2. Указать SDK (один из способов):
export ANDROID_HOME="$HOME/Library/Android/sdk"     # или путь к вашему SDK
# 3. Полная проверка:
./scripts/check.sh                                   # gradlew --version, tasks, test, lint, assembleDebug
# 4. Если что-то не совпало с зафиксированными версиями (ADR-0008) — обновить ADR.
```

Пока Android-сборка не пройдёт на реальном SDK, M0 и T-011 считаются «завершёнными с оговоркой»,
и это зафиксировано здесь, а не замаскировано под успех.

## Известные ограничения и открытые вопросы

См. [docs/OPEN-QUESTIONS.md](OPEN-QUESTIONS.md). Ключевые:

- Способ запуска Emacs-sidecar на Android (M8) — не решён.
- Форматы дат для agenda v1 (M6) — сужены до распространённых.
- Наблюдение за изменениями папки (ContentObserver vs периодический скан) — дефолт: активное + ручное.
- OQ-011: стирать ли `folder_uri`, если папка временно недоступна (дефолт: не стирать).
- OQ-012: добавлять ли `androidx.documentfile` (сейчас используется `DocumentsContract` без зависимости).

## Текущие решения, которые можно отменить позже (temporary)

- `targetSdk/compileSdk = 36`, `minSdk = 26` — см. ADR-0008.
- Фикстуры дублируются: канон в `test-fixtures/org/`, JVM-тесты читают их через `andromacs.fixtures.dir` (без копий) — пересмотреть при появлении instrumented-тестов.
- DI вручную; Dagger/Hilt — только с ADR, когда возникнет боль (OQ-009).
- Проверка SAF-дерева через `DocumentsContract` вместо `DocumentFile` — временно, пока нет зависимости
  `androidx.documentfile` (OQ-012).
