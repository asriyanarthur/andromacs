# T-125: Одно фиксированное имя APK

- **ID:** T-125
- **Статус:** `done`
- **Milestone:** M24 (сопровождение)
- **Связь со спецификацией:** — (инфраструктура сборки и деплоя; T-099)

## Контекст

Один и тот же артефакт назывался тремя способами:

| Где | Было |
|---|---|
| сборка (Gradle) | `app/build/outputs/apk/debug/app-arm64-v8a-debug.apk` |
| папка деплоя (`2021-01-01 progs`) | `andromacs-app-debug-arm64.apk` / `andromacs-app-debug-arm64-v8a.apk` |
| агент-деплойер (`.opencode/agents/deployer.md`) | `andromacs-app-debug-arm64.apk` |

Пользователь спросил, почему имя отличается, и попросил зафиксировать одно
имя и всегда его использовать.

## Описание работы

1. **Имя задаёт сборка** (`app/build.gradle.kts`): `androidComponents.onVariants`
   переименовывает выход варианта в
   `andromacs-app-<вариант>-arm64-v8a.apk`. Публичного API для переименования
   у AGP нет — используется класс реализации
   (`com.android.build.api.variant.impl.VariantOutputImpl`). Собирается ровно
   один ABI (arm64-v8a, T-099), поэтому имя однозначно.
2. **Все ссылки — на одно имя**:
   - `.maestro/run.sh` — путь к APK для E2E;
   - `.opencode/agents/deployer.md` — установка и копирование;
   - `docs/11-performance.md`, `docs/STATE.md`, `docs/specs/S-010`,
     `docs/tasks/T-061`, `docs/tasks/T-099` — упоминания старого имени;
   - локальный `AGENTS.md` (машина) — таблица деплоя.

## Acceptance criteria

- AC-1: `./gradlew :app:assembleDebug` даёт ровно один файл
  `app/build/outputs/apk/debug/andromacs-app-debug-arm64-v8a.apk`.
- AC-2: в папке деплоя лежит файл с **тем же** именем (обычный `cp` без
  переименования); старые имена (`app-arm64-v8a-debug.apk`,
  `andromacs-app-debug-arm64.apk`) больше не используются.
- AC-3: E2E-раннер ставит APK по тому же имени.
- AC-4: новых зависимостей и модулей нет; поведение приложения не меняется.

## Definition of done

- AC выполнены; сборка не сломана (`assembleDebug`, `check.sh`).
- Обновлены: этот файл, CHANGELOG.md, docs/BACKLOG.md, docs/STATE.md.

## Необходимые тесты

- `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew :app:assembleDebug` —
  в `app/build/outputs/apk/debug/` один APK с фиксированным именем.
- `scripts/check.sh` — SUCCESS.

## Риски

| Риск | Митигация |
|---|---|
| `VariantOutputImpl` — внутренний класс AGP | Сборка и `check.sh` зелёные; при обновлении AGP проверяем `assembleDebug` |
| Сборка нескольких ABI дала бы одинаковые имена | Собирается один ABI (T-099); при возврате x86_64 имя надо будет расширить |

## Зависимости

- От: T-099 (только arm64-v8a). На: —.

## Оценка сложности

S (полдня)

## Затронутые файлы

- `app/build.gradle.kts`
- `.maestro/run.sh`
- `.opencode/agents/deployer.md`
- `docs/11-performance.md`, `docs/STATE.md`, `docs/specs/S-010-bundled-emacs-engine.md`,
  `docs/tasks/T-061-bundled-emacs-e2e.md`, `docs/tasks/T-099-arm64-only-build.md`

## Ход выполнения

- `app/build.gradle.kts`: `androidComponents.onVariants` →
  `outputFileName = "andromacs-app-${variant.name}-arm64-v8a.apk"`.
- `.maestro/run.sh`: путь к APK — новое имя; переменная `ABI` удалена (была
  только для имени файла).
- `.opencode/agents/deployer.md`, `docs/*` — одно имя везде.
- Локальный `AGENTS.md` (не в git) — таблица деплоя обновлена на одно имя.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-13 | Создано и выполнено; статус `done` |
