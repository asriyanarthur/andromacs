# T-045: Реальный транспорт Emacs (stdio/Unix socket) (M8)

- **ID:** T-045
- **Статус:** done (JVM-транспорт/argv проверены; Android/реальный процесс не проверялись)
- **Milestone:** M8
- **Связь со спецификацией:** S-008

## Контекст

M7 дал `EmacsTransport`/клиент. M8 добавляет реальный локальный канал. Запуск
процесса/Android — T-046; здесь — чистый JVM-транспорт и безопасный argv.

## Что сделано (2026-10-29)

### Stdio

`StdioEmacsTransport(InputStream, OutputStream)`:

- `connect` — проверка закрытости, без I/O;
- `send` — NDJSON-строка + `\n`, flush, запрет CR/LF внутри строки;
- `receive` — `BufferedReader.readLine()`; LF/CRLF/пустые строки; EOF/IOException →
  `null` (клиент маппит в CRASHED);
- `cancelActive` — **no-op**: клиент уже отменяет корутину; закрытие stdin остановило
  бы весь sidecar, а не один запрос;
- `close` — идемпотентно закрывает writer/reader; receive после close → null.
- Ограничение: блокирующий `readLine` не прерывается корутинной отменой; клиентский
  timeout может вернуть управление, поток чтения освобождается только EOF/close.
  Задокументировано в docs/09.

### Socket

Unix-domain socket **не реализован** в этой задаче: `java.net.UnixDomainSocketAddress`
есть в JDK 17, но не гарантирован на Android runtime; Android-путь требует
`LocalSocket`/launcher (T-046). Оставлен документированный контур; stdio — минимальный
чистый транспорт M8.

### ProcessSpec / argv

`ProcessSpecBuilder.build(...)`:

- `executable` — абсолютный путь;
- `arguments` — `List<String>`, без shell/конкатенации; `;`, `&&`, `|`, `$()` остаются
  буквальными аргументами (тест);
- NUL запрещён; абсолютные path-аргументы только внутри mirror root или whitelist;
  `~` запрещён;
- `workingDirectory` — внутри `allowedRoot`;
- environment — whitelist `PATH/HOME/LANG/LC_ALL/TMPDIR`, остальное отбрасывается;
- `commandLine()` возвращает argv-список, не shell-строку.

### Тесты

- `StdioEmacsTransportTest` — **5**: send/flush/Unicode, LF/CRLF/empty/EOF, cancelActive
  без закрытия stdin, запрет line breaks/closed send, idempotent close.
- `ProcessSpecTest` — **6**: shell-метасимволы как literal argv, working dir root,
  env whitelist, absolute-path whitelist, relative executable/NUL, flags/paths.
- `:core:emacs:test` — **41 тест, 0 ошибок** (было 30; +11).
- `:core:io` 200, `:core:parser` 157, `:core:editor` 41.

## Acceptance criteria

- AC-1: NDJSON framing без потерь — ✅ JVM.
- AC-2: EOF/краш → transport null → CRASHED/UNAVAILABLE (клиент уже покрыт T-043) — ✅.
- AC-3: argv без shell, пути/env валидируются; сетевого кода нет — ✅ JVM.
- AC-4: JVM-тесты без Emacs — ✅ 11.

## Definition of done

- docs/09/STATE/BACKLOG/CHANGELOG/roadmap/OQ-001 обновлены.
- `./scripts/check.sh` ✅; Android/launcher — T-046; дерево чистое.

## Необходимые тесты

- JVM stdio framing/EOF/cancel/close, argv/env/path — ✅ 11.
- Unix socket — не реализован; Android/process launch — T-046.

## Риски

- Блокирующий stdin/stdout не прерывается coroutine cancellation; close/EOF нужен для
  освобождения.
- `cancelActive` no-op для stdio — семантика cancel зависит от sidecar.
- Unix socket/Android `LocalSocket` не проверены; T-046.
- Абсолютные path-аргументы вне whitelist запрещены; легитимный `--load=/abs` не
  распознаётся как path (ограничение v1).

## Зависимости

От: T-043. На: T-046.

## Оценка сложности

M

## Затронутые файлы

- `core/emacs/.../{StdioEmacsTransport,ProcessSpec}.kt` (+тесты)
- docs/09/OQ-001/STATE/BACKLOG/CHANGELOG/roadmap

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M8 по S-008/OQ-001) |
| 2026-10-29 | Реализовано: stdio NDJSON транспорт, ProcessSpec/argv/env/path safety; Unix socket отложен (Android). +11 JVM-тестов (emacs 41). |
