# T-043: Клиент Emacs-моста: таймауты/очередь/availability (M7)

- **ID:** T-043
- **Статус:** done (JVM-клиент проверен; реальный транспорт — M8)
- **Milestone:** M7
- **Связь со спецификацией:** S-008

## Контекст

Нужен безопасный клиент поверх `EmacsEngine`: очередь, таймауты, отмена,
availability, backoff только для идемпотентных методов.

## Что сделано (2026-10-29)

### Транспорт (`:core:emacs`)

`EmacsTransport`: `connect(timeout)`, `send(line)`, `receive()`, `cancelActive()`,
`close()`. Реальный unix socket/stdio — M8. Для JVM-тестов добавлен `LineTransport`
(in-memory channel, без Android).

### `EmacsEngineClient`

- один активный запрос (`Mutex`), до `maxPending` (default 8) ожидающих; сверх лимита
  → `-32003 busy`;
- таймаут `kotlin.time.Duration` на запрос (10 s default); `withTimeout` покрывает
  connect/send/receive; timeout → `-32002`, availability **не** переводится в UNAVAILABLE;
- монотонный `AtomicLong` id; response сопоставляется по id, чужие/дублирующие id
  игнорируются; повторный корректный id — ошибка/ожидание;
- parse error → `-32700` и `UNAVAILABLE`; transport crash/EOF → `-32004` и `UNAVAILABLE`;
  успешный `hello`/запрос → `AVAILABLE`;
- recovery: `hello` можно вызвать из `UNAVAILABLE`, успешный handshake возвращает
  AVAILABLE; STARTING начальное состояние;
- backoff: только idempotent (`hello/status/file/index/file/changed/outline/agenda/
  cancel/shutdown`); `capture/refile/export` — ровно одна попытка;
- `cancel` отменяет активный Job и вызывает `transport.cancelActive()`; метод получает
  `-32002` («cancelled»);
- `shutdown` отправляет запрос, затем закрывает транспорт и ставит UNAVAILABLE.

### Типизированные результаты

`EmacsResultCodec` декодирует `HelloResult/StatusResult/FileIndexResult/AckResult/
OutlineQueryResult/AgendaBuildResult/CaptureRunResult/RefileRunResult/ExportRunResult`.

### Тесты (факт)

`EmacsEngineClientTest` — **11 тестов**:

- typed hello/status/file/index/agenda;
- timeout и availability;
- busy при переполнении очереди;
- parse error → `-32700`, crash → `-32004`, availability;
- recovery после UNAVAILABLE;
- чужие/дублирующие id;
- backoff только idempotent;
- cancel активного;
- shutdown/close;
- malformed result.

Итог: `:core:emacs:test` — **30 тестов, 0 ошибок** (было 19; +11).
`:core:io` 200, `:core:parser` 157, `:core:editor` 41.

## Acceptance criteria

- AC-1: timeout даёт TIMEOUT, availability не ломается — ✅ JVM.
- AC-2: одновременные запросы сериализуются/дают BUSY — ✅ JVM.
- AC-3: retry только idempotent, лимит попыток — ✅ JVM.
- AC-4: crash/parse error → UNAVAILABLE/ошибка без падения — ✅ JVM.

## Definition of done

- docs/09/S-008/STATE/BACKLOG/CHANGELOG/roadmap обновлены.
- `./scripts/check.sh` ✅; Android не требуется; дерево чистое.

## Необходимые тесты

- unit: queue/busy, timeout, parse/crash, recovery, ids, backoff, cancel, shutdown — ✅ 11.
- Реальный транспорт — M8.

## Риски

- Timeout-тест использует реальный 50 ms (без coroutines-test); на медленной машине
  возможна флакивость; fake timeout-сценарий T-042 остаётся детерминированным.
- `LineTransport` — тестовая заглушка, не production.
- Backoff включает BUSY/TIMEOUT/CRASHED; PARSE/PATH не ретраятся.
- `cancel` отменяет только активный Job; ожидающие запросы не отменяются.
- Реальный транспорт/сокет и Android wiring — T-044/M8.

## Зависимости

От: T-042. На: T-044.

## Оценка сложности

M

## Затронутые файлы

- `core/emacs/.../{EmacsTransport,EmacsEngineClient,EmacsResultCodec}.kt`
- `core/emacs/src/test/.../{EmacsEngineClientTest,LineTransport}.kt`
- docs/09/S-008/STATE/BACKLOG/CHANGELOG/roadmap

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M7 по S-008) |
| 2026-10-29 | Реализовано: `EmacsTransport`/`LineTransport`, `EmacsEngineClient` (queue/timeout/id/backoff/availability/cancel/shutdown), результат-декодеры; 11 JVM-тестов (emacs 30). Реальный канал — M8. |
