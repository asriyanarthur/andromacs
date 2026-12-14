# START HERE — вход в проект

> Единственная точка входа для новой сессии/контрибьютора (T-396). Этот файл
> отвечает только на вопрос «с чего начать»; правила живут в
> [docs/15-agent-workflow.md](15-agent-workflow.md). Если для старта пришлось
> прочитать целиком больше двух-трёх документов из карты ниже — вернись
> сюда: маршрут построен так, чтобы этого не требовалось.

## Кто есть кто

- **primary** — исполнитель: спеки, задачи, код, проверки, коммиты
  (по умолчанию — модель основной сессии).
- **владелец** — принимает спеки, dogfood на телефоне, закрывает milestone.
- **reviewer** — независимое ревью со свежим контекстом; вход — только
  спека + task-контракт + `git diff`.

## Сценарий A — продолжить работу (новая сессия primary)

1. [HANDOFF.md](HANDOFF.md) — точка возобновления (≤150 строк).
2. [STATE.md](STATE.md) — текущее состояние.
3. [BACKLOG.md](BACKLOG.md) — активные задачи.
4. Task-файл из «Следующих шагов» HANDOFF — контракт задачи; дальше — код.

## Сценарий B — новая задача

1. [15-agent-workflow.md](15-agent-workflow.md) — обязательные правила
   (R-TASK, гейты, запреты).
2. [DECISIONS.md](DECISIONS.md) + ADR по затрагиваемой области.
3. Task-файл в [tasks/](tasks/) **до кода** (R-TASK):
   [TEMPLATE.md](tasks/TEMPLATE.md) / [TEMPLATE-S.md](tasks/TEMPLATE-S.md).
4. Гейты: `scripts/check.sh` (pre-push, включает docs-lint);
   commit-msg хук (Conventional Commits + ссылка на задачу).

## Сценарий C — независимое ревью (R-REVIEW-IND)

1. Вход: спека + task-контракт + `git diff` диапазона. Историю реализации
   и объяснения автора **не читать**.
2. Формат отчёта: blocker/major/minor, каждая находка — с
   тестом-репродьюсером; отчёт — в [reviews/](reviews/).
3. Minor после PASS — без нового круга (ADR-0028).

## Карта

| Что | Где |
|---|---|
| Правила процесса | [15-agent-workflow.md](15-agent-workflow.md) |
| Текущее состояние | [STATE.md](STATE.md) |
| Активные задачи | [BACKLOG.md](BACKLOG.md) |
| Точка возобновления | [HANDOFF.md](HANDOFF.md) |
| Уроки и подводные камни | [lessons.md](lessons.md) |
| Flaky-реестр проверок | [testing-flaky.md](testing-flaky.md) |
| Решения | [DECISIONS.md](DECISIONS.md), [adr/](adr/) |
| Полная проверка | `scripts/check.sh` |
