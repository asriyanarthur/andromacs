# T-043: Клиент Emacs-моста: таймауты/очередь/availability (M7)

- **ID:** T-043
- **Статус:** todo
- **Milestone:** M7
- **Связь со спецификацией:** S-008

## Контекст

Нужен безопасный клиент поверх `EmacsEngine`: таймауты, отмена, очередь (busy),
availability и retry только для идемпотентных методов.

## Описание работы

1. `EmacsEngineClient` (чистый JVM или app-адаптер — решить по T-041):
   - очередь запросов / `-32003 busy`;
   - timeout на каждый метод (default 10 s, injectable);
   - `cancel`/`shutdown`;
   - exponential backoff только для идемпотентных (`hello/status/file/index/…`);
   - availability Flow: STARTING → AVAILABLE → UNAVAILABLE при crash.
2. Маппинг ошибок протокола в typed results (`TIMEOUT`, `BUSY`, `PATH`, `CRASHED`).
3. Никаких сетевых сокетов; path validation из T-041.
4. Тесты с fake transport/FakeEngine: timeout, busy, cancel, retry limits,
   availability после crash.

## Acceptance criteria

- AC-1: Таймаут детерминированно даёт TIMEOUT; availability не ломается.
- AC-2: Одновременные запросы сериализуются/дают BUSY.
- AC-3: Повтор только идемпотентных методов, лимит попыток.
- AC-4: Crash/parse error → UNAVAILABLE/ошибка без падения приложения.

## Definition of done

- Стандарт; docs/09 обновлён; JVM-тесты; Android не требуется (канал M8).

## Необходимые тесты

- unit: timeout/busy/cancel/backoff/availability/parse-error.

## Риски

- Реальный канал (stdio/socket) — M8; клиент не должен предполагать транспорт.
- Таймауты и backoff должны быть инъектируемыми для тестов.

## Зависимости

От: T-042. На: T-044.

## Оценка сложности

M

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M7 по S-008) |
