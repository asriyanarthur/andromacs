# ADR-0001: Kotlin + Jetpack Compose как основной стек

- **Status:** accepted
- **Date:** 2026-10-28

## Context

Новое Android-приложение для Org-mode. Нужен современный, поддерживаемый, тестируемый UI-стек.
Требования: нативность, производительность, лёгкость декларативного UI для деревьев/списков.

## Decision

- Язык: **Kotlin**.
- UI: **Jetpack Compose** (+ Material 3), если для конкретного экрана (редактор) не будет доказана необходимость иного подхода — тогда отдельный ADR.
- Асинхронность: **Kotlin Coroutines + Flow**.
- Сборка: Gradle Kotlin DSL, Version Catalog (см. ADR-0008).

## Consequences

- Декларативный UI упрощает экраны outline/списков и state-хостинг.
- Единый язык (Kotlin) для UI и логики; чистые JVM-модули переиспользуются (ADR-0009).
- Compose-тесты возможны, но не обязательны на старте (см. docs/13-testing-strategy.md).

## Alternatives considered

- **XML Views:** отклонено — больше boilerplate, слабее производительность списков.
- **Flutter/React Native:** отклонено — не нативный стек, лишний runtime, не совпадает с целями «нативного быстрого приложения».
