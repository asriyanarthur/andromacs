# T-045: Реальный транспорт Emacs (stdio/Unix socket) (M8)

- **ID:** T-045
- **Статус:** todo
- **Milestone:** M8
- **Связь со спецификацией:** S-008

## Контекст

M7 дал `EmacsTransport` и клиент; реальный канал M8 — локальный stdio подпроцесса или
Unix domain socket в `filesDir`. Сетевые сокеты запрещены (ADR-0010).

## Описание работы

1. `StdioEmacsTransport` (InputStream/OutputStream, NDJSON строки) или
   `UnixSocketEmacsTransport` — выбрать по OQ-001; реализовать без Android-зависимостей
   в `:core:emacs` (потоковый транспорт), запуск процесса — в `:app`.
2. Безопасный запуск подпроцесса: argv как список, без shell; рабочая директория —
   зеркало; whitelist путей; никакой подстановки пользовательских строк в shell.
3. `connect/send/receive/close` с cancellation и EOF; line framing и лимит payload.
4. Тесты: in-memory/stream fake, line framing, EOF/crash, cancellation, argv-таблица.

## Acceptance criteria

- AC-1: Транспорт передаёт NDJSON строки без потери framing.
- AC-2: EOF/процесс-краш → клиент получает CRASHED/EOF, availability UNAVAILABLE.
- AC-3: Запуск без shell, пути/аргументы валидируются; нет сетевых API.
- AC-4: JVM-тесты транспорта без реального Emacs.

## Definition of done

- Стандарт; docs/09 обновлён; JVM-тесты; реальный бинарник — опционально/вручную.

## Риски

- Android не позволяет обычный fork/exec; OQ-001; реализация может быть ограничена
  внешним sidecar/Unix socket.
- Платформенные различия framing/буферизации.

## Зависимости

От: T-043. На: T-046.

## Оценка сложности

M/L

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M8 по S-008/OQ-001) |
