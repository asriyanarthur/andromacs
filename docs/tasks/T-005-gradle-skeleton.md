# T-005: Gradle-каркас: Kotlin DSL, Version Catalog, wrapper

- **ID:** T-005
- **Статус:** done
- **Milestone:** M0
- **Связь со спецификацией:** S-001

## Контекст

Нужна воспроизводимая сборка: Kotlin DSL, Version Catalog, wrapper (ADR-0008).

## Описание работы

1. Wrapper: Gradle 8.14.6 (`gradle wrapper --gradle-version 8.14.6`).
2. `settings.gradle.kts`: pluginManagement (google/mavenCentral/portal), `dependencyResolutionManagement` (FAIL_ON_PROJECT_REPOS), модули `:app`, `:core:io`.
3. `gradle/libs.versions.toml`: версии из ADR-0008; библиотеки и плагины.
4. Корневой `build.gradle.kts` (плагины apply false); `gradle.properties`.
5. Модули: `app/build.gradle.kts` (AGP+Kotlin+Compose), `core/io/build.gradle.kts` (JVM, toolchain 17).

## Acceptance criteria

- AC-1: `./gradlew --version` работает (JDK 17).
- AC-2: `./gradlew -Dorg.gradle.configureondemand=true :core:io:test` проходит без Android SDK.
- AC-3: Версии в каталоге == ADR-0008.

## Definition of done

Стандарт.

## Необходимые тесты

Сборка — сам тест; юниты в T-007.

## Риски

- Конфигурация `:app` требует SDK → поэтому configure-on-demand для JVM-прогонов (задокументировано в scripts/check.sh и STATE).

## Зависимости

От: T-004. На: T-006, T-007.

## Оценка сложности

M

## Затронутые файлы

- `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `gradle/wrapper/*`, `gradlew*`, `app/build.gradle.kts`, `core/io/build.gradle.kts`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-28 | Создано и выполнено в рамках bootstrap |
