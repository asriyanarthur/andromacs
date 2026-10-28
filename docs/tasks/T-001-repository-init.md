# T-001: Инициализация репозитория

- **ID:** T-001
- **Статус:** done
- **Milestone:** M0
- **Связь со спецификацией:** S-001

## Контекст

Пустая директория. Нужен git-репозиторий и мета-файлы проекта.

## Описание работы

1. `git init` (локальная identity для агента при отсутствии глобальной).
2. `.gitignore`: Gradle/Android/Kotlin/IDE/OS (с сохранением `gradle-wrapper.jar`).
3. `LICENSE` (Apache-2.0).
4. `README.md`: описание проекта, статус, архитектура, инструкции по сборке.
5. `CHANGELOG.md` (Keep a Changelog, ведётся по майлстоунам).

## Acceptance criteria

- AC-1: `git status` чист после коммита; файлы под контролем.
- AC-2: `.gitignore` покрывает `local.properties`, `.idea/`, `build/`, `.gradle/`.
- AC-3: README содержит ссылки на STATE/BACKLOG/ADR и команды проверки.

## Definition of done

Стандарт (см. TEMPLATE): AC + обновление STATE/BACKLOG/CHANGELOG + Conventional Commits.

## Необходимые тесты

Нет (мета-задача).

## Риски

- Отсутствие git-identity → установлена локальная (задокументировано).

## Зависимости

На: T-002…T-010.

## Оценка сложности

S

## Затронутые файлы

- `.gitignore`, `LICENSE`, `README.md`, `CHANGELOG.md`, `.git/`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-28 | Создано и выполнено в рамках bootstrap |
