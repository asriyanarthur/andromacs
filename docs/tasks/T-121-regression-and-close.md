# T-121: Регресс, E2E и закрытие M23 (S-021)

- **ID:** T-121
- **Статус:** `done`
- **Milestone:** M23
- **Связь со спецификацией:** S-021 (AC-6)

## Контекст

После T-117…T-120 меняются пути разбора, индексации и повестки — надо убедиться,
что ничего не сломано, и закрыть майлстоун по правилам
[docs/15-agent-workflow.md](../15-agent-workflow.md) (п. 7).

## Описание работы

1. `./scripts/check.sh` — зелёный (JVM-тесты + lint + сборка; при наличии SDK).
2. Полный E2E (Maestro) на эмуляторе arm64 — без регрессий; при наличии
   эмулятора — новый флоу «Настройки → ключевые слова → сохранить → agenda без
   `CANCELLED`».
3. Обновление документов: `docs/STATE.md`, `docs/BACKLOG.md`,
   `docs/14-roadmap.md` (M23), `CHANGELOG.md`, файлы задач T-117…T-121.
4. Коммиты — Conventional Commits, по одному на задачу.

## Acceptance criteria

- AC-1: `scripts/check.sh` — SUCCESS (или честный skip без SDK).
- AC-2: E2E — без регрессий (11/11 PASS на эмуляторе arm64).
- AC-3: STATE/BACKLOG/роадмап/CHANGELOG обновлены, задачи T-117…T-121 —
   `done`.
- AC-4: коммиты в формате Conventional Commits.

## Definition of done

- AC выполнены; документы обновлены; коммиты сделаны.

## Необходимые тесты

- `./scripts/check.sh`; Maestro (`./.maestro`).

## Риски

- Эмулятор может быть недоступен → честная запись в STATE/BACKLOG, что
  Android-часть не проверена.

## Зависимости

- От: T-117, T-118, T-119, T-120.

## Оценка сложности

S (полдня)

## Затронутые файлы

- `docs/STATE.md`, `docs/BACKLOG.md`, `docs/14-roadmap.md`, `CHANGELOG.md`,
  `docs/tasks/T-117…T-121`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-13 | Создано |
| 2026-11-13 | **Сделано:** `scripts/check.sh` — SUCCESS (1211 тест, 0 failures; Rust 19/19; lint 0 errors; assembleDebug OK); полный Maestro на эмуляторе arm64 — **12/12 PASS** (новый флоу `65_todo_keywords.yaml`); документы обновлены (STATE/BACKLOG/роадмап/CHANGELOG/спека/задачи). |
