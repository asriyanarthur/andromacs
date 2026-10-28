# ADR-0009: Чистые JVM-модули для логики (тесты без Android SDK)

- **Status:** accepted
- **Date:** 2026-10-28

## Context

Значимая логика (парсер, детекция изменений, конфликты, протокол Emacs) должна тестироваться максимально дёшево.
Android-модуль (`:app`) невозможно сконфигурировать без Android SDK (AGP падает на конфигурации).

## Decision

- Доменная логика, не зависящая от Android, выносится в **чистые JVM-модули** (Kotlin JVM plugin).
- Первый модуль — `:core:io`: `FileFingerprint`, `FileChangeDetector` (M0, с тестами).
- Далее: `:core:parser` (M3), логика конфликтов/ревизий (M2/M4), сериализация протокола Emacs (M7).
- JVM-тесты читают golden-фикстуры `test-fixtures/org/` через системное свойство `andromacs.fixtures.dir`
  (задаётся в `core/*/build.gradle.kts` как `rootProject.file("test-fixtures/org")`), без дублирования фикстур.

## Consequences

- Тесты логики работают **без Android SDK** (проверено: `./gradlew :core:io:test`).
- Конфигурация всего билда (включая `:app` и AGP) работает без SDK; без SDK падает только
  **выполнение** задач `:app` с ошибкой «SDK location not found» (проверено на AGP 8.13.2).
- Android-специфичные обёртки (SAF, ContentResolver) остаются в `:app` и тестируются через Robolectric/instrumented.
- Запрет: не тащить Android-зависимости в JVM-модули; при необходимости — отдельный ADR.

## Alternatives considered

- **Вся логика в `:app`:** отклонено — тесты не запускаются без SDK; медленный цикл разработки.
- **Дублировать фикстуры в ресурсы модулей:** отклонено — дрейф копий; выбран путь через `andromacs.fixtures.dir`.
