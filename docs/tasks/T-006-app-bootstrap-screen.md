# T-006: Модуль :app — Compose bootstrap-экран

- **ID:** T-006
- **Статус:** done
- **Milestone:** M0
- **Связь со спецификацией:** S-001

## Контекст

Минимальный Android-модуль, который соберётся при наличии SDK.

## Описание работы

1. Манифест без разрешений; тема `Theme.Andromacs` (Material Light NoActionBar); adaptive icon.
2. `MainActivity` + `BootstrapScreen` (Material3): «andromacs: SDD bootstrap successful».
3. `ui/theme/`: light/dark colorScheme.
4. `BuildInfo` (appName/packageName/bootstrapMessage) — используется UI и тестами.
5. Заготовки тестов: `BuildInfoTest` (JUnit), `ManifestSmokeTest` (Robolectric `@Config(sdk=[34])`), `MainActivityBootstrapTest` (androidTest, эмулятор).
6. Структура пакетов (core.*/feature.*/emacs.bridge) с README-описаниями.

## Acceptance criteria

- AC-1: Экран показывает точный текст «andromacs: SDD bootstrap successful».
- AC-2: Манифест не содержит разрешений.
- AC-3: `BuildInfoTest` проходит (при SDK — вместе с `testDebugUnitTest`).
- AC-4: Все пакеты из архитектуры (docs/05) созданы.

## Definition of done

Стандарт.

## Необходимые тесты

- unit: `BuildInfoTest`; Robolectric: `ManifestSmokeTest`; instrumented: `MainActivityBootstrapTest` (заготовка).

## Риски

- Без SDK сборка `:app` не проверяется → зафиксировано в STATE (не маскируется).

## Зависимости

От: T-005. На: M1+.

## Оценка сложности

M

## Затронутые файлы

- `app/build.gradle.kts`, `app/src/main/**`, `app/src/test/**`, `app/src/androidTest/**`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-28 | Создано и выполнено в рамках bootstrap |
