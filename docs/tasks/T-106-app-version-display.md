# T-106: Версия приложения в UI — пользователь видит, какая сборка установлена

- **ID:** T-106
- **Статус:** `done` (2026-11-11 — JVM-тесты и lint зелёные; E2E на эмуляторе
  arm64 — PASS)
- **Milestone:** M18
- **Связь со спецификацией:** S-013 (FR-6 — экран «Диагностика»), S-008 (FR — экран
  настроек), docs/10-ui-flows.md §7

## Контекст

Пользователь (разработчик, ведущий этот проект) не может понять, какая сборка
приложения стоит на устройстве:

- `versionName` = `0.1.0` и `versionCode` = `1` **не менялись с M0** — с
  майлстоуном M17 приложение ушло далеко, но номер версии тот же;
- на экране нет нигде ни номера версии, ни идентификатора сборки;
- версия движка Emacs видна («Режим: встроенный Emacs 31.1-3»), версия
  приложения — нет. Диагностический отчёт, который пользователь копирует
  разработчику, тоже не содержит версии: определить, к какому коммиту
  относится отчёт, невозможно.

Итог: сообщить о баге невозможно — нельзя сказать, на какой сборке он
воспроизводится.

## Описание работы

1. **Идентификация сборки в сборке** (`app/build.gradle.kts`):
   - `buildConfigField("String", "GIT_COMMIT", ...)` — короткий коммит
     (`git rev-parse --short HEAD`) исходного дерева на момент сборки;
   - изменённое рабочее дерево помечается суффиксом `+dirty` (сборка не
     соответствует ни одному коммиту — это обязано быть видно);
   - вне git-чекаута (архив исходников, CI без репозитория) — `unknown`;
     **сборка при этом не падает** (шаг обёрнут в `runCatching`).
2. **Модель** (`app/src/main/java/com/example/andromacs/app/AppVersion.kt`) —
   plain Kotlin, без Android-зависимостей:
   - `versionName`, `versionCode`, `buildType`, `gitCommit`;
   - `release` → `0.1.0 (1)`;
   - `commitLabel` → `f45587a` / `f45587a (незакоммиченные изменения)` /
     `неизвестно`;
   - `buildTypeLabel` → `отладочная` / `выпускная`;
   - `buildLabel` → `f45587a, отладочная`;
   - `AppVersion.current` — экземпляр из `BuildConfig` (сборка всегда знает
     себя).
3. **Экран «Настройки»** (`feature/settings/SettingsScreen.kt`) — секция
   «О приложении» внизу экрана:
   - «Версия: 0.1.0 (1)»;
   - «Сборка: f45587a, отладочная».
   Параметр `version` имеет значение по умолчанию `AppVersion.current` —
   экран тестируется с произвольной версией.
4. **Экран «Диагностика»** (`feature/diagnostics/`) — строка «Приложение:
   0.1.0 (1), сборка f45587a, отладочная» над путём к журналу; **копируемый
   отчёт** начинается со строк «Версия: …, сборка: …» — этого достаточно,
   чтобы отчёт разработчика был привязан к сборке.

## Обоснование выбора движка (ADR-0017 §4)

**Неприменимо** — задача не про Org-семантику, а про идентификацию сборки
приложения. Движок (Rust/Emacs) не участвует.

## Acceptance criteria

- AC-1: экран «Настройки» показывает версию и идентификатор сборки;
  `AppVersion.current` берёт значения из `BuildConfig` (никакого второго
  источника правды).
- AC-2: экран «Диагностика» показывает ту же строку, и копируемый отчёт
  содержит версию и сборку.
- AC-3: `GIT_COMMIT` попадает в `BuildConfig` при сборке; вне git-чекаута
  значение — `unknown`, **сборка не падает**.
- AC-4: изменённое рабочее дерево помечается `+dirty` — пользователь видит,
  что APK не соответствует коммиту.
- AC-5: unit-тесты на форматирование (`AppVersionTest`), на отчёт
  (`DiagnosticsViewModelTest`) и instrumented-тест экрана настроек; `:app`
  тесты и lint — зелёные.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: этот файл, CHANGELOG.md, docs/STATE.md, docs/BACKLOG.md.
- Коммиты — Conventional Commits.

## Необходимые тесты

- unit `:app`: `AppVersionTest` — форматирование версии, коммита, типа
  сборки, «грязного» дерева и неизвестного коммита (8 тестов).
- unit `:app`: `DiagnosticsViewModelTest` — отчёт содержит версию и сборку;
  состояние экрана несёт версию (+2 теста).
- instrumented `:app`: `SettingsScreenTest.appVersion_isShown` — экран
  показывает «9.9.9 (42)» и «abc1234, выпускная».

## Риски

- **Сборка вне git → «unknown»:** пользователь не увидит коммит. Митигация:
  значение `unknown` видно явно, версия (`0.1.0 (1)`) показывается всегда.
- **Gradle запускает `git` на этапе конфигурации:** замедляет конфигурацию
  на ~10 мс; при отсутствии git — `runCatching` → `unknown`, сборка не падает.
- **`GIT_COMMIT` в `BuildConfig` меняет хэш сборки:** пересборка после любого
  коммита — ожидаемо (иначе строка «Сборка: …» в UI была бы неверной).

## Зависимости

- От: — (независимая фича). На: — .

## Оценка сложности

S (полдня)

## Затронутые файлы

- `app/build.gradle.kts` (поле `GIT_COMMIT`)
- `app/src/main/java/com/example/andromacs/app/AppVersion.kt` (новое)
- `app/src/main/java/com/example/andromacs/feature/settings/SettingsScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/diagnostics/DiagnosticsScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/diagnostics/DiagnosticsViewModel.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/com/example/andromacs/app/AppVersionTest.kt` (новое)
- `app/src/test/java/com/example/andromacs/feature/diagnostics/DiagnosticsViewModelTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/settings/SettingsScreenTest.kt`
- `docs/10-ui-flows.md`, `docs/STATE.md`, `docs/BACKLOG.md`, `CHANGELOG.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-11 | Создано: версия приложения нигде не отображается, `versionName`/`versionCode` не менялись с M0, отчёт диагностики без версии — баг нельзя привязать к сборке |
| 2026-11-11 | Реализовано: `GIT_COMMIT` в `BuildConfig` (коммит + `+dirty` + `unknown` вне git), `AppVersion` (plain Kotlin, форматирование), секция «О приложении» в «Настройках», строка версии в «Диагностике» и в копируемом отчёте. `:app:testDebugUnitTest` — зелёный |
| 2026-11-11 | **Проверено на устройстве.** `:app:test` — 1090 тестов, 0 failures, 0 skipped; `lint` — 0 errors (34 warnings, все до T-106 — сверено с baseline через `git stash`); `assembleDebug` — SUCCESS. E2E `60_app_version.yaml` — PASS на эмуляторе arm64: в «Настройках» видно «Версия: 0.1.0 (1)» и «Сборка: f45587a (незакоммиченные изменения), отладочная», в «Диагностике» — строка «Приложение: 0.1.0 (1), сборка …». Регресс: полный E2E-набор (6 флоу) — PASS |
