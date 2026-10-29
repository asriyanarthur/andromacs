# T-041: `:core:emacs` — модель протокола и NDJSON (M7)

- **ID:** T-041
- **Статус:** done (JVM-модуль проверен; Emacs/клиент не реализованы)
- **Milestone:** M7
- **Связь со спецификацией:** S-008

## Контекст

M7 — только контракт Emacs-моста. Нужен чистый JVM-модуль без Android: модели
запросов/ответов, JSON-RPC 2.0 поверх NDJSON, ошибки, path/payload guards.

## Что сделано (2026-10-29)

### Модуль

- Новый `:core:emacs` (Kotlin JVM 17), зависимость только `:core:io` (для `ScanPath`);
  внешних зависимостей нет.
- `settings.gradle.kts`, `scripts/check.sh`, `scripts/maybe-run-tests.sh` включают
  `:core:emacs:test`.

### JSON/NDJSON

- Ручной JSON-кодек (`JsonCodec`/`JsonValue`) без kotlinx.serialization:
  объекты/массивы/строки/целые числа/bool/null; escapes `\" \\ \b \f \n \r \t \uXXXX`;
  Unicode/кириллица; парсер отклоняет дробные числа/мусор с `JsonParseException`.
- JSON-RPC 2.0 (`JsonRpcCodec`):
  - `RpcRequest(id: Long, method, params)`, `RpcResponse(id?, result?/error?)`,
    `RpcError(code,message,data?)`;
  - NDJSON: один объект на строку, encode + `\n`;
  - неизвестные top-level поля игнорируются; params без поля → `{}`;
  - malformed/неверная версия/нет id/response с result+error → `DecodeResult.Failure`
    с `-32700`, без исключения;
  - id пробрасывается.

### Типизированные методы

`EmacsMethods` + `EmacsCall` для всех 11 методов:
`hello`, `status`, `file/index`, `file/changed`, `outline/query`, `agenda/build`,
`capture/run`, `refile/run`, `export/run`, `cancel`, `shutdown`.

Typed params/results: `HelloParams/Result`, `StatusParams/Result`, `FileIndexParams/Result`,
`FileChangedParams`, `OutlineQueryParams/Result`, `AgendaBuildParams/Result`,
`CaptureRunParams/Result`, `RefileRunParams/Result`, `ExportRunParams/Result`,
`CancelParams`, `ShutdownParams`, `AckResult`, `TextRange`, `OutlineItem`, `AgendaItem`.
`EmacsCall.toRequest(id)` сериализует params.

### Ошибки / path / payload

- `EmacsErrorCode` — `-32700` parse, `-32601` method, `-32602` params, `-32001` path,
  `-32002` timeout, `-32003` busy, `-32004` crashed; `RpcError`, `EmacsProtocolException`.
- `MirrorPath.validate` использует `ScanPath` + дополнительные запреты `~`; отказ
  `..`, абсолютных, `\`, NUL, пустых сегментов, `.`; код `-32001`.
- `PayloadLimits`: **64 KiB** сообщение, **16 KiB** patch; запрещены поля
  `content/body/text/fileContent/file_content/bytes`; проверка после encode/decode.
- `FileChangedParams` проверяет patch на этапе создания; `JsonRpcCodec` проверяет
  размер сообщения и forbidden-поля на encode/decode.

### Тесты (факт)

- `JsonRpcCodecTest` — **7**: round-trip всех 11 calls, escaping/Unicode, response/error,
  unknown fields, missing params, malformed таблица, JSON arrays/numbers.
- `ProtocolGuardTest` — **6**: valid paths, traversal table, path в typed calls,
  forbidden content, oversized message/patch, constants.
- `:core:emacs:test` — **13 тестов, 0 ошибок**.
- `:core:io` 200, `:core:parser` 157, `:core:editor` 41.
- `./scripts/check.sh` — SUCCESS (Android skip).

## Acceptance criteria

- AC-1: Round-trip всех типов запросов/ответов/ошибок — ✅ 13 JVM.
- AC-2: Malformed/partial/unknown NDJSON → parse error, не исключение — ✅.
- AC-3: Path traversal-таблица отклоняется `-32001` без диска — ✅.
- AC-4: Payload guard/лимиты — ✅; внешних зависимостей нет.

## Definition of done

- docs/09/S-008/STATE/BACKLOG/CHANGELOG/roadmap обновлены; модуль в settings/check.
- Android не требуется; дерево чистое.

## Необходимые тесты

- unit: roundtrip всех методов, parse/unknown/version, errors, path table, payload — ✅.
- Клиент/Emacs — T-042/T-043.

## Риски

- Ручной JSON — риск экзотических escape/control chars; покрыты Unicode/quotes/control.
- Строгая схема params (object, integer id) может потребовать расширения; версия `hello`.
- Payload 64 KiB/16 KiB — эвристика v1, возможны большие patch → invalid params.
- Запрет `~` в путях Protocol; org-файлы с `~` в имени не пройдут (осознанно).

## Зависимости

От: S-008. На: T-042.

## Оценка сложности

M

## Затронутые файлы

- `core/emacs/build.gradle.kts`, `settings.gradle.kts`, scripts
- `core/emacs/.../{JsonValue,JsonCodec,JsonRpcCodec,EmacsErrors,MirrorPath,PayloadGuard,EmacsProtocol}.kt`
- tests, docs/09/S-008/STATE/BACKLOG/CHANGELOG/roadmap

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M7 по S-008) |
| 2026-10-29 | Реализовано: `:core:emacs` JSON/NDJSON/типы/ошибки/path/payload; 13 JVM-тестов; check.sh обновлён. |
