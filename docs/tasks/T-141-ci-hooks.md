# T-141: Минимальный CI: git-хуки и workflow-файл

- **ID:** T-141
- **Статус:** `done` (2026-11-14 — реализовано; `bash -n` и YAML чисты,
  `install-hooks.sh` идемпотентен; `gradlew`/`check.sh` не запускались по запрету
  задачи — сборка не затрагивается)
- **Milestone:** M30
- **Связь со спецификацией:** нет (обслуживание инфраструктуры; не продуктовая
  функциональность — docs/15 §1). Решение из архитектурного ревью 2026-11-14.
- **Обоснование выбора движка (ADR-0017 §4):** не применимо — Org-семантика не
  затрагивается, Emacs не участвует.

## Контекст

Все гейты (`scripts/check.sh`, Maestro) запускаются вручную; git remote нет —
внешний CI недоступен. Нужна автоматическая точка запуска проверок: pre-push
хук локально + готовый GitHub Actions workflow на будущее (активируется при
появлении remote).

## Описание работы

1. `.githooks/pre-push` — запускает `scripts/check.sh`; nonzero-код блокирует
   push; обход — штатный `git push --no-verify` (упомянуть в комментарии хука).
2. `scripts/install-hooks.sh` — `git config core.hooksPath .githooks` +
   проверка исполняемости; идемпотентный.
3. `.github/workflows/check.yml` — ubuntu-latest, JDK 17 (temurin), кэш Gradle;
   шаги: `./scripts/check.sh` (включает gradle test/lint/assembleDebug и
   подготовку Rust). Файл инертен до появления remote — это ок.
4. Краткая инструкция в комментарии каждого файла (что запускает, как обойти).

## Acceptance criteria

- AC-1: `bash -n` чист для всех новых скриптов; хук и install-скрипт исполняемые
  (`chmod +x`).
- AC-2: `scripts/install-hooks.sh` идемпотентен, ставит `core.hooksPath`.
- AC-3: workflow валиден синтаксически (YAML); использует только `scripts/check.sh`.
- AC-4: существующие файлы не изменены (только новые).

## Definition of done

- AC выполнены; сборка не сломана (ничего не собирается — только скрипты).
- Обновлён **только этот файл задачи** (STATE/BACKLOG/CHANGELOG консолидирует
  primary после ревью — задача идёт параллельно с другими).
- Коммиты — не делать (коммитит primary после ревью).

## Чеклист

- [x] `.githooks/pre-push` — запускает `scripts/check.sh` из корня репо,
  nonzero блокирует push, обход `git push --no-verify` в комментарии; `chmod +x`.
- [x] `scripts/install-hooks.sh` — `git config core.hooksPath .githooks` +
  `chmod +x` на хуки, идемпотентен; `chmod +x`.
- [x] `.github/workflows/check.yml` — ubuntu-latest, temurin JDK 17, кэш Gradle
  (`actions/setup-java` `cache: gradle`), единственный шаг проверки —
  `./scripts/check.sh`.
- [x] `bash -n` чист для обоих скриптов; YAML разобран парсером.
- [x] Сухой прогон `install-hooks.sh` дважды: второй запуск ничего не меняет.
- [x] Существующие файлы не изменены (только новые + эта карточка).

## Необходимые тесты

- `bash -n` (синтаксис); сухой прогон `install-hooks.sh` в репо.

## Риски

- Хук замедлит push (полный check.sh ~минуты) → митигация: `--no-verify`
  документирован в хуке.
- Workflow не проверяем без remote → митигация: только `check.sh`, минимум шагов.

## Зависимости

- От: —; на: — (независим, можно параллельно с T-142).

## Оценка сложности

S

## Затронутые файлы

- `.githooks/pre-push`, `scripts/install-hooks.sh`, `.github/workflows/check.yml`

## Запреты

- НЕ запускать `./gradlew` и `scripts/check.sh` (параллельно работает эмулятор —
  экономия RAM); только `bash -n`.
- НЕ править STATE/BACKLOG/CHANGELOG/README и любой код `app/`, `core/`, `rust/`.
- НЕ коммитить.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано (план архитектурного оздоровления) |
| 2026-11-14 | Реализовано: `.githooks/pre-push`, `scripts/install-hooks.sh`, `.github/workflows/check.yml`. Проверка: `bash -n` (оба скрипта), YAML-парсер (ruby), двойной прогон `install-hooks.sh` (идемпотентность), изолированный прогон хука в тестовом git-репо (exit 0 при успехе, exit 1 при падении check). Workflow инертен до появления remote. |
