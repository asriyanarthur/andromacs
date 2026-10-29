# T-041: `:core:emacs` — модель протокола и NDJSON (M7)

- **ID:** T-041
- **Статус:** todo
- **Milestone:** M7
- **Связь со спецификацией:** S-008

## Контекст

M7 — только контракт Emacs-моста. Нужен чистый JVM-модуль, тестируемый без Android:
модели запросов/ответов, JSON-RPC 2.0 поверх NDJSON, ошибки и path validation.

## Описание работы

1. Новый модуль `:core:emacs` (Kotlin JVM).
2. Модели v1: `hello`, `status`, `file/index`, `file/changed`, `outline/query`,
   `agenda/build`, `capture/run`, `refile/run`, `export/run`, `cancel`, `shutdown`;
   `id`, `jsonrpc=2.0`, `method`, `params`, `result`, `error`.
3. NDJSON-кодек: encode request/response, decode по строкам; неизвестные поля
   игнорируются/ошибка — зафиксировать.
4. Коды ошибок `-32700/-32601/-32602/-32001…-32004`; типизированный `EmacsError`.
5. Path validation: только относительный путь в корне зеркала; отказ `..`, `/`, `~`,
   обратных слэшей (код `-32001`).
6. Payload-лимит: запрет передачи полного содержимого файла; только path/hash/revision/
   range/patch.
7. Никаких сетевых/Android-зависимостей.

## Acceptance criteria

- AC-1: Round-trip всех типов запросов/ответов/ошибок — byte/JSON-эквивалентность.
- AC-2: Malformed/unknown/partial NDJSON дают parse error, не исключение наружу.
- AC-3: Path traversal-таблица отклоняется с `-32001`, без обращения к диску.
- AC-4: Payload guard отклоняет field с полным содержимым; JVM-тесты зелёные.

## Definition of done

- Стандарт; docs/09 (таблица методов) уточнена; модуль подключён в settings;
  `check.sh` гоняет `:core:emacs:test`.
- Android не требуется.

## Необходимые тесты

- unit: roundtrip всех методов; parse/unknown/version; errors; path table; payload limit.
- Никаких device-тестов.

## Риски

- JSON-кодек без внешней библиотеки: ручная сериализация/экранирование — покрыть
  Unicode/control chars.
- Строгая схема может помешать будущим полям; версия протокола в `hello`.

## Зависимости

От: S-008. На: T-042.

## Оценка сложности

M

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M7 по S-008) |
