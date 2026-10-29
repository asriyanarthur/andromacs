# S-008: Emacs bridge protocol (M7)

- **ID:** S-008
- **Обновление (M11):** методы `agenda/build`, `file/index`, `file/changed`,
  `outline/query` реализованы в мосте — см. [S-011](S-011-engine-semantic-methods.md).
- **Статус:** implemented (M7: T-041…T-044 done; M8: T-045…T-049 done — **M8 закрыт**;
  Android/UI wiring и реальный запуск на устройстве не проверены — нет SDK)
- **Связанные ADR:** 0005, 0006, 0010
- **Milestone:** M7

## 1. Проблема

Для сложных Org-операций нужен семантический движок; интеграция должна быть опциональной, безопасной и не влиять на базовый UX.

## 2. Цель

Контракт `EmacsEngine` + протокол (JSON-RPC/NDJSON) + фейковый движок + тесты. **Без запуска реального бинарника** (M8).

## 3. Не-цель

- Реальный запуск Emacs на устройстве (M8).
- Сетевые каналы; передача целых файлов (ADR-0006).

## 4. Пользовательские сценарии

- US-16: движок недоступен — всё работает.
- US-17: движок доступен — сложные операции с полной семантикой.

## 5. Функциональные требования

- FR-1: Интерфейс `EmacsEngine` (методы из [docs/09-emacs-bridge.md](../09-emacs-bridge.md)) + `FakeEmacsEngine` + `NoopEmacsEngine`.
  T-042: интерфейс и фейки в `:core:emacs`; `kotlinx-coroutines-core` только для
  `Flow`/suspend; `EngineAvailability`, `EngineResult`, default timeout 10 s.
- FR-2: `availability: Flow<Availability>` (AVAILABLE/STARTING/UNAVAILABLE).
- FR-3: JSON-RPC 2.0 поверх NDJSON; методы: `hello`, `status`, `file/index`, `file/changed`, `outline/query`, `agenda/build`, `capture/run`, `refile/run`, `export/run`, `cancel`, `shutdown`.
- FR-4: Для каждого метода: входные параметры, ответ, ошибки, идемпотентность, таймаут — таблицей в [docs/09](../09-emacs-bridge.md) и в тестах.
- FR-5: Path validation: только относительные пути в корне зеркала; отказ `..`/абсолютных (код `-32001`).
- FR-6: Ошибки: `-32700` parse, `-32601` method, `-32602` params, `-32001` path, `-32002` timeout, `-32003` busy, `-32004` crashed.
- FR-7: Клиент с таймаутами, `cancel`, экспоненциальным backoff только для идемпотентных методов.
  T-043: `EmacsEngineClient` — очередь 8/`-32003`, timeout/`-32002`, id matching,
  availability, retry только idempotent, cancel/shutdown; `LineTransport` для JVM-тестов,
  реальный канал — M8.
- FR-8: Сериализация запросов/ответов — в чистом JVM-модуле (ADR-0009), тестируется без Android.
  T-041: `:core:emacs` — ручной JSON/NDJSON, typed calls/results, ошибки, `MirrorPath`,
  `PayloadGuard` (64 KiB message / 16 KiB patch).

## 6. Нефункциональные требования

- Таймаут по умолчанию — конфигурируемый (дефолт 10 с); таймауты в тестах — детерминированные.
- Протокол стабилен между версиями приложения (версия протокола в `hello`).

## 7. UX/UI требования

- Статус движка — индикатор; недоступность — не блокирует UI.

## 8. Edge cases

- Движок упал между запросами → `-32004`, availability → UNAVAILABLE.
- Ответ не по протоколу → parse error, сессия перезапускается (fake test).
- Одновременные запросы → очередь/`-32003 busy`.
- Path traversal-попытки (`../x`, `/abs`, `~/x`) → отказ без обращения к диску.

## 9. Security / Privacy

- Только локальный канал (unix socket в filesDir или stdio подпроцесса); whitelist-корень зеркала; никаких данных наружу (ADR-0010).

## 10. Performance

- Накладные расходы протокола — минимальны (payload-лимиты в тестах: файлы целиком не передаются).

## 11. Изменения в архитектуре

- `emacs.bridge` (в `:app`): интерфейс, state machine доступности.
- Новый JVM-модуль `:core:emacs-protocol` (или `:core:io`-расширение): модель запросов/ответов, кодеки NDJSON.

## 12. План реализации

T-041 (`:core:emacs`: модели/NDJSON/ошибки/path/payload) ✅ → T-042 (`EmacsEngine` +
Noop/Fake) ✅ → T-043 (клиент: таймауты/очередь/availability/backoff) ✅ → T-044 (wiring,
статус, закрытие M7) ✅. M8: T-045 (транспорт/argv) ✅, T-046 (feature flag/фабрика/
launcher) ✅, T-047 (настройки/статус) ✅, T-048 (`agenda/build` + native fallback) ✅,
T-049 (ревизии зеркала, уведомления движку, закрытие M8) ✅. Детали транспорта —
в [docs/09-emacs-bridge.md](../09-emacs-bridge.md).

## 13. Критерии приёмки

- AC-1: Все методы покрыты тестами serialization (round-trip).
- AC-2: Fake engine имитирует: успех, ошибку, таймаут, недоступность.
- AC-3: Path validation отклоняет traversal (unit-таблица).
- AC-4: Приложение компилируется и работает с `NoopEmacsEngine` без изменений базовых сценариев.

## 14. Тест-кейсы

- TC-1 (unit): round-trip всех типов запросов/ответов/ошибок.
- TC-2 (unit): timeout → результат TIMEOUT, availability не ломается.
- TC-3 (unit): path validation таблица.
- TC-4 (unit): fake engine скрипты: hello→status→file/index→agenda/build.
- TC-5 (unit): payload-size guard (запросы не содержат содержимого файлов).

## 15. Зависимости

- От: S-003 (зеркало — рабочая директория движка). На: M8 (реальная интеграция).

## 16. Open Questions

- OQ-001 (способ запуска sidecar).
