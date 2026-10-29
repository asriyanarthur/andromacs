# T-042: `EmacsEngine` + Noop/Fake (M7)

- **ID:** T-042
- **Статус:** done (JVM-контракт/фейки проверены; Android/клиент не реализованы)
- **Milestone:** M7
- **Связь со спецификацией:** S-008

## Контекст

Приложение должно зависеть только от `EmacsEngine`; движок недоступен — штатное
состояние и базовые сценарии не ломаются (US-16).

## Что сделано (2026-10-29)

### Интерфейс (`:core:emacs`)

- `EmacsEngine`: `availability: Flow<EngineAvailability>`, `protocolVersion`, 11
  suspend-методов на типизированных моделях T-041.
- `EngineAvailability`: `AVAILABLE/STARTING/UNAVAILABLE`.
- `EngineResult<T>`: `Success(value)` / `Failure(RpcError)`.
- Default timeout — `EmacsEngine.DEFAULT_TIMEOUT = 10.seconds`; метод принимает
  `kotlin.time.Duration`.
- В `:core:emacs` добавлен только `kotlinx-coroutines-core` (JVM, без Android) — для
  `Flow`/`delay`. Других зависимостей нет.

### Noop

`NoopEmacsEngine`:
- `availability = UNAVAILABLE`;
- все методы сразу возвращают `EngineResult.Failure` с `-32004` («engine unavailable»);
- нет записи/чтения и побочных эффектов; приложение может работать без Emacs.

### Fake

`FakeEmacsEngine`:
- FIFO-очередь `FakeReply` (`Success/Error/Timeout/Unavailable`);
- `enqueueSuccess/enqueueError/enqueueTimeout/enqueueUnavailable`;
- `delayMillis` — опциональная задержка для корутинных сценариев;
- `setAvailability`; `shutdown` при успехе переводит в `UNAVAILABLE`;
- пустая очередь → `-32004`; нулевой timeout → `-32002`;
- при `STARTING/UNAVAILABLE` вызовы сразу fail.

### Тесты (факт)

`EmacsEngineTest` — **6 тестов**:
- Noop: availability, все 11 методов → `-32004`;
- Fake: hello→status→file/index→agenda/build success и типизированные результаты;
- error `-32003`, timeout `-32002`, unavailable `-32004`;
- availability transitions + shutdown;
- пустая очередь;
- zero timeout.

Итог: `:core:emacs:test` — **19 тестов, 0 ошибок** (было 13; +6).
`:core:io` 200, `:core:parser` 157, `:core:editor` 41.

## Acceptance criteria

- AC-1: Fake покрывает успех/ошибку/таймаут/недоступность детерминированно — ✅ JVM.
- AC-2: Noop не меняет файлы/состояние и возвращает Unavailable — ✅ JVM.
- AC-3: availability Flow корректен при старте/сбое/shutdown — ✅ JVM.
- AC-4: Все методы контракта реализованы и покрыты — ✅ тесты.

## Definition of done

- docs/09/S-008/STATE/BACKLOG/CHANGELOG/roadmap обновлены.
- `./scripts/check.sh` ✅; Android не требуется; дерево чистое.

## Необходимые тесты

- unit: Noop/Fake сценарии, availability, timeout/error — ✅ 6.
- Реальный транспорт/таймаут клиента — T-043.

## Риски

- Fake использует FIFO и `Any` для результатов: неверный тип сценария может дать
  `ClassCastException` в тесте (это ошибка теста, не контракта).
- `delayMillis` — реальная задержка, не fake clock; скриптовый `Timeout` детерминирован.
- `EngineResult.Failure` использует `RpcError`; клиентский маппинг TIMEOUT/BUSY — T-043.
- Android/Compose wiring — T-044.

## Зависимости

От: T-041. На: T-043.

## Оценка сложности

M

## Затронутые файлы

- `core/emacs/build.gradle.kts` (+kotlinx-coroutines-core)
- `core/emacs/.../{EmacsEngine,NoopEmacsEngine,FakeEmacsEngine}.kt` (+`EmacsEngineTest`)
- docs/09/S-008/STATE/BACKLOG/CHANGELOG/roadmap

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M7 по S-008) |
| 2026-10-29 | Реализовано: `EmacsEngine`/`EngineResult`/`EngineAvailability`, Noop/Fake, 6 JVM-тестов (emacs 19); добавлен coroutines-core в JVM-модуль. |
