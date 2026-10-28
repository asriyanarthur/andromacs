# ADR-0008: Toolchain и версии (зафиксировано на M0)

- **Status:** accepted
- **Date:** 2026-10-28

## Context

Нужно зафиксировать версии сборки так, чтобы проект воспроизводимо собирался.
Окружение инициализации (2026-10-28): Android SDK недоступен, поэтому выбор сделан в пользу
**максимально проверенной связки**, совместимой с compileSdk 36, и проверен по AAR-метаданным (`minCompileSdk`).

## Decision (зафиксировано в gradle/libs.versions.toml)

| Компонент | Версия | Обоснование |
|---|---|---|
| Gradle (wrapper) | **8.14.6** | совместим с AGP 8.13.x; последний патч 8.14 |
| AGP | **8.13.2** | последняя стабильная 8.x; протестирован до compileSdk 36; AGP 9.x требует Gradle 9 и новых требований — рискован без проверки на SDK |
| Kotlin | **2.3.21** | последняя стабильная 2.3.x; Compose-плагин версии = Kotlin |
| Compose BOM | **2026.01.01** | ui 1.10.x, material3 1.3.x — minCompileSdk ≤ 36 |
| compileSdk / targetSdk | **36** | Android 16; поддержан AGP 8.9.1+ |
| minSdk | **26** | Android 8.0; разумный охват + adaptive icons, java.time |
| JDK (toolchain) | **17** | минимум AGP; стабилен для Gradle daemon |
| core-ktx | 1.17.0 | minCompileSdk 36 (1.19 требует 37 — не берём) |
| activity-compose | 1.13.0 | minCompileSdk 36 |
| lifecycle | 2.9.4 | эпоха compileSdk 36 |
| coroutines | 1.11.0 | последняя стабильная |
| work-runtime-ktx | 2.12.0 | minCompileSdk 35 |
| datastore-preferences | 1.1.7 | консервативно |
| room-runtime/ktx | 2.8.5 | только runtime, см. ниже |
| junit | 4.13.2 | JVM |
| robolectric | 4.17 | androidTest-независимые unit-тесты |
| androidx.test runner/core/ext-junit/espresso | 1.7.0 / 1.7.0 / 1.3.0 / 3.7.0 | androidTest-заготовка |

## Отложенные решения

- **KSP и room-compiler отложены до M5** (T local index): подбор версии KSP под Kotlin 2.3.x будет сделан
  при включении Room-генерации, с обновлением этого ADR. В M0 Room присутствует только как runtime-зависимость (без кодогенерации).

## Consequences

- Обновление версий — только через изменение этого ADR + Version Catalog + проверку `./scripts/check.sh` на машине с SDK.
- Если после установки SDK выяснится несовместимость — править ADR и каталог, не тихую версию.

## Alternatives considered

- **AGP 9.5 / Kotlin 2.4 / compileSdk 37:** отклонено сейчас — новая мажорная линия AGP (built-in Kotlin и т.п.) не может быть проверена в среде без SDK; переход — отдельным ADR после проверки.
