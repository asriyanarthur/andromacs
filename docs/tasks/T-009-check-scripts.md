# T-009: Скрипты проверки окружения

- **ID:** T-009
- **Статус:** done
- **Milestone:** M0
- **Связь со спецификацией:** S-001

## Контекст

Нужен единый способ проверить проект в любом окружении (с/без Java, с/без Android SDK).

## Описание работы

1. `scripts/check.sh`:
   - определение Java (PATH → известные JDK Homebrew); без Java — понятная ошибка и выход;
   - `./gradlew --version`;
   - детекция SDK (ANDROID_HOME/ANDROID_SDK_ROOT/local.properties/`~/Library/Android/sdk`);
   - SDK есть → `tasks`, `test`, `lint`, `assembleDebug`;
   - SDK нет → JVM-тесты `-Dorg.gradle.configureondemand=true :core:io:test` + внятный отчёт и команды установки SDK;
   - итоговый summary и ненулевой exit при провалах.
2. `scripts/maybe-run-tests.sh`: только JVM-тесты, с graceful-деградацией без Java.

## Acceptance criteria

- AC-1: На машине без SDK скрипт выводит статус «Android-часть пропущена» + команды для человека.
- AC-2: На машине с SDK запускает полный набор и возвращает код ошибки при провале.
- AC-3: Скрипты идемпотентны и `set -u`-безопасны.

## Definition of done

Стандарт.

## Необходимые тесты

Ручной прогон в обоих режимах (задокументирован в STATE).

## Риски

- Разные пути JDK на разных машинах → список кандидатов расширяем.

## Зависимости

От: T-005, T-007. На: CI (будущее).

## Оценка сложности

M

## Затронутые файлы

- `scripts/check.sh`, `scripts/maybe-run-tests.sh`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-28 | Создано и выполнено в рамках bootstrap |
