# 09. Emacs Bridge

> **Поправка ADR-0024 (2026-12-06, ред. P-008 2026-12-09):** Emacs обязателен
> и всегда включён. Флаг `emacs_engine_enabled`, внешняя команда
> `emacs_engine_command`, режим «движок выключен» и сообщения о нём удалены
> (S-063, T-347/T-348); автоперезапуск после смерти процесса — S-063 FR-3.
> Исторические разделы ниже описывают то, что было сделано тогда.

Спецификация: [docs/specs/S-008-emacs-bridge-protocol.md](specs/S-008-emacs-bridge-protocol.md).
ADR: 0005 (файл удалён 2026-12-09; решение отменено ADR-0024), [0006](adr/0006-no-full-file-shuttling-to-emacs.md).

## Статус

- В MVP (M7) реализуется **только контракт**: интерфейс, протокол, фейковый движок, тесты.
  Задачи T-041…T-044: `:core:emacs` (NDJSON/path/payload), `EmacsEngine` + Noop/Fake,
  клиент (timeout/queue/availability), wiring/закрытие M7.
- Реальная интеграция внешнего процесса — M8 (тогда за feature flag; флаг убран в P-008). **Не блокирует MVP.**
- Бинарник Emacs не считается легко исполняемым внутри обычного Android-приложения; проектировали как внешний интеграционный слой; с ADR-0024 движок обязательный и всегда включённый.
- **M15 (T-088):** разбор/индексация/agenda/outline закрыты нативно (Rust-ядро) —
  sidecar для этих задач больше не нужен.
- **M16 ([ADR-0017](adr/0017-rust-only-parser-emacs-for-the-tail.md), спека
  [S-016](specs/S-016-emacs-sidecar-for-unsupported-org-semantics.md)):** Emacs
  **остаётся в APK** — как путь для сценариев, которые Rust-ядро не моделирует
  (произвольные `org-query`, `org-capture`, refile по правилам Emacs, export).
  Правило выбора движка («когда Rust, когда Emacs») — ADR-0017 §4; write-path
  через движок включается только после протокола записи (риски R1–R10 —
  [T-067](tasks/T-067-engine-write-spike.md)).

## Архитектура

```
app ── EmacsEngine (interface) ──► EmacsEngineClient ──► локальный IPC ──► Emacs sidecar
      ├─ FakeEmacsEngine (тесты, дефолт)          (JSON-RPC/NDJSON, без сети)
      └─ NoopEmacsEngine (движок отключён)
```

- **Абстракция обязательна:** `EmacsEngine` / `OrgSemanticEngine` / `ExternalOrgEngine` — всё приложение зависит только от интерфейса.
- Канал — **только локальный безопасный** (unix domain socket в filesDir, либо stdin/stdout подпроцесса). **Сетевые сокеты запрещены.**
- Файлы целиком не передаются: передаются пути в зеркале, ревизии, хэши, диапазоны изменений, конкретный запрос (ADR-0006).

## Безопасность

- Рабочая директория движка — только `filesDir/mirror/<rootId>/` (chroot-подобная логика на уровне протокола).
- Path traversal-защита: нормализация пути, запрет `..`, запрет абсолютных путей, отклонение симлинков наружу.
- Никаких сетевых endpoint'ов; данные не покидают устройство.
- Таймауты на каждый запрос; движок можно отменить (`cancel`) и выключить (`shutdown`).

## Протокол (JSON-RPC 2.0 поверх NDJSON)

Методы v1:

| Метод | Назначение | Идемпотентность |
|---|---|---|
| `hello` | рукопожатие, версии протокола/движка | да |
| `status` | состояние движка, текущие задачи | да |
| `file/index` | попросить движок проиндексировать файл в зеркале (по path + hash + revision) | да |
| `file/changed` | уведомить о диапазоне изменений (path, revision, range, patch) | да |
| `outline/query` | семантический запрос по outline (сложные выборки, не покрытые нативным парсером) | да |
| `agenda/build` | полный agenda (произвольный org-query) | да (для одинаковых входов) |
| `capture/run` | capture-шаблон → файл | **нет** (пишет файл) — используется при осознанной команде |
| `refile/run` | перенос заголовка между файлами | **нет** (пишет файлы) |
| `export/run` | экспорт (html/pdf/…) → файл | **нет** (создаёт файл) |
| `cancel` | отменить выполняющуюся операцию | да |
| `shutdown` | завершить движок | да |

Каждый метод в спецификации S-008 описан: входные параметры, ответ, ошибки, идемпотентность, таймауты, поведение при недоступности движка.

### Типы v1 (`:core:emacs`, T-041)

| Метод | Params | Result |
|---|---|---|
| `hello` | `HelloParams(clientVersion, protocolVersion)` | `HelloResult(protocolVersion, engineVersion)` |
| `status` | `StatusParams(verbose)` | `StatusResult(available, busy, tasks)` |
| `file/index` | `FileIndexParams(path, hash, revision)` | `FileIndexResult(indexed, elapsedMs?)` |
| `file/changed` | `FileChangedParams(path, revision, range?, patch?)` | `AckResult(ok)` |
| `outline/query` | `OutlineQueryParams(path, query)` | `OutlineQueryResult(items)` |
| `agenda/build` | `AgendaBuildParams(query)` | `AgendaBuildResult(entries)` |
| `capture/run` | `CaptureRunParams(path, template, title?)` | `CaptureRunResult(path, line)` |
| `refile/run` | `RefileRunParams(sourcePath, sourceLine, targetPath, targetLine?)` | `RefileRunResult(sourcePath, targetPath)` |
| `export/run` | `ExportRunParams(path, format, outputPath?)` | `ExportRunResult(outputPath)` |
| `cancel` | `CancelParams(requestId?)` | `AckResult(ok)` |
| `shutdown` | `ShutdownParams(force)` | `AckResult(ok)` |

Правила кодека:

- JSON-RPC 2.0, integer `id`; unknown top-level fields ignored (forward compatibility);
- `params` — JSON object; missing params → `{}`;
- JSON — ручной кодек без внешних зависимостей; один NDJSON-месседж на строку;
- **лимит сообщения 64 KiB**, **лимит patch 16 KiB**; поля `content/body/text/bytes`
  в params запрещены (payload guard);
- невалидная строка/версия/структура → `DecodeResult.Failure` с `-32700`, не исключение;
- path validation: относительный путь в корне зеркала; отказ `..`, absolute, `~`, `\`,
  NUL, пустых сегментов → `EmacsProtocolException(PATH)` / `-32001`.

### Пример

```json
{"jsonrpc":"2.0","id":7,"method":"file/index","params":{"path":"notes/plan.org","hash":"sha256:ab12…","revision":42}}
{"jsonrpc":"2.0","id":7,"result":{"ok":true,"indexed":123,"elapsedMs":41}}
{"jsonrpc":"2.0","id":7,"error":{"code":-32001,"message":"path not in allowed root","data":{"path":"../etc/passwd"}}}
```

## Ошибки и недоступность

- Коды: `-32700` parse, `-32601` method not found, `-32602` invalid params, `-32001` path violation, `-32002` timeout, `-32003` engine busy, `-32004` engine crashed/restarted.
- Движок недоступен ⇒ `EmacsEngine.availability: Flow<Availability>` = `UNAVAILABLE`; UI показывает статус и не блокирует базовые сценарии; движок восстанавливается сам (S-063).
- Повторные попытки: только идемпотентные методы, с exponential backoff, не более N раз.

## Интерфейс (черновик)

```kotlin
interface EmacsEngine {
    val availability: Flow<Availability>            // AVAILABLE | STARTING | UNAVAILABLE
    val protocolVersion: String
    suspend fun hello(timeout: Duration): HelloResult
    suspend fun status(timeout: Duration): StatusResult
    suspend fun fileIndex(request: FileIndexRequest, timeout: Duration): FileIndexResult
    suspend fun fileChanged(request: FileChangedRequest, timeout: Duration): Unit
    suspend fun outlineQuery(request: OutlineQueryRequest, timeout: Duration): OutlineQueryResult
    suspend fun agendaBuild(request: AgendaBuildRequest, timeout: Duration): AgendaBuildResult
    suspend fun cancel(): Unit
    suspend fun shutdown(): Unit
}
```

`FakeEmacsEngine` реализует контракт детерминированно (скриптуемые ответы/ошибки/таймауты) — используется в unit-тестах приложения и в UI-превью.

### Реализованный контракт (T-042)

- `:core:emacs` содержит `EmacsEngine` (чистый JVM; `kotlinx-coroutines-core` для
  `Flow`/suspend, `:core:parser` для общих agenda-моделей с T-048),
  `EngineAvailability`, `EngineResult<T>`.
- Все методы принимают `timeout: Duration = EmacsEngine.DEFAULT_TIMEOUT` (**10 s**);
  результаты типизированы моделями T-041 (`HelloResult`, `StatusResult`, …).
- `NoopEmacsEngine`: availability `UNAVAILABLE`, все методы → `EngineResult.Failure`
  с `-32004`, без побочных эффектов.
- `FakeEmacsEngine`: FIFO-очередь `FakeReply` (`Success/Error/Timeout/Unavailable`),
  опциональный `delayMillis`, `setAvailability`; `shutdown` переводит в `UNAVAILABLE`.
- Таймаут на уровне клиента/транспорта — T-043; fake-сценарий `Timeout` возвращает
  `-32002` без ожидания.

### Клиент (T-043)

- `EmacsTransport` — `connect/send/receive/cancelActive/close`; реальный канал M8.
- `EmacsEngineClient`:
  - один активный запрос, очередь до 8 (default), переполнение → `-32003`;
  - timeout на запрос (default 10 s), timeout → `-32002`, availability не ломается;
  - монотонные id; чужие/дублирующие response игнорируются;
  - parse → `-32700` + UNAVAILABLE, transport/EOF → `-32004` + UNAVAILABLE;
  - `hello` восстанавливает AVAILABLE из UNAVAILABLE;
  - backoff только для idempotent-методов; capture/refile/export — одна попытка;
  - `cancel` отменяет активный Job; `shutdown` закрывает транспорт.
- `EmacsResultCodec` декодирует typed results; `LineTransport` — in-memory тестовая
  заглушка.

### M8 integration points (T-044 seam)

- `AppContainer.emacsEngine`: держатель публикует встроенный движок всегда
  (ADR-0024); `NoopEmacsEngine` — только результат сбоя запуска (флаг
  `emacs_engine_enabled` убран в P-008).
- Статус availability уже показывается в списке файлов; расширенный экран — T-047.
- `agenda/build` — первый semantic path (T-048): движок при AVAILABLE, иначе/при
  ошибке — нативный agenda (см. раздел ниже).
- Перед `file/index`/`file/changed` — сверка manifest fingerprint/revision (T-049).
- Никакого запуска процессов/сетевых сокетов в M7.
- M8 план: T-045 (stdio/Unix socket + безопасный argv) ✅, T-046
  (фабрика; флаг `emacs_engine_enabled` убран в P-008) ✅, T-047 (настройки/расширенный статус) ✅,
  T-048 (`agenda/build` + fallback) ✅, T-049 (ревизии/SAF sync/закрытие) ✅.
  **M8 закрыт** с оговоркой: реальный Android-процесс/Emacs не проверялись (нет SDK,
  OQ-001).

### Транспорты (T-045)

- **`StdioEmacsTransport`** (`:core:emacs`): обёртка над InputStream/OutputStream
  sidecar. Send: NDJSON + LF + flush; receive: `BufferedReader.readLine` (LF/CRLF,
  пустые строки), EOF/IOException → `null`. `cancelActive` — no-op: закрытие stdin
  остановило бы весь sidecar; клиент отменяет корутину. `close` идемпотентен.
  Блокирующий readLine не прерывается отменой корутины — документированное ограничение.
- **Unix socket:** не реализован в T-045. `UnixDomainSocketAddress` есть в JDK 17, но
  Android runtime его не гарантирует; Android-путь (`LocalSocket`/launcher) — T-046.
- **`ProcessSpecBuilder`:** argv — `List<String>` без shell-конкатенации; shell-символы
  остаются literal; executable абсолютный; workingDir внутри mirror root; абсолютные
  path-аргументы только mirror/whitelist; `~` запрещён; env whitelist
  `PATH/HOME/LANG/LC_ALL/TMPDIR`.

### Настройки, фабрика и запуск (T-046)

- **DataStore:** ключи `emacs_engine_enabled`/`emacs_engine_command` и методы
  `writeEmacsEngine*` удалены в P-008 (T-347): движок всегда включён, настроек
  выключения нет.
- **`EmacsEngineConfig`** (`:core:emacs`): `workingDirectory`, `allowedRoot`,
  env, `EmacsClientConfig` (queue/attempts), `bundled` (единственный источник
  движка; поля `enabled`/`command` убраны в P-008).
- **`EmacsEngineFactory.create(config, launcher)`:** `enabled=false`, пустая/невалидная
  команда (относительный путь, `~`, NUL, workingDir вне зеркала) или падение launcher'а →
  `NoopEmacsEngine`; иначе `EmacsEngineClient` + `StdioEmacsTransport` по
  `ProcessSpec`. Ошибки не пробрасываются в UI.
- **`EmacsEngineProvider`:** `StateFlow<EmacsEngine>`; `reconfigure(config)` не
  пересоздаёт движок при неизменной конфигурации, при изменении создаёт новый,
  публикует его и затем `shutdown` старого; `close()` глушит движок и отдаёт Noop.
  `ClosingEmacsEngine` закрывает процесс даже если `shutdown` RPC не ответил.
- **`JvmProcessLauncher`:** `ProcessBuilder(argv)` без shell, `directory` = mirror root,
  пустое окружение + whitelist, stderr → `DISCARD` (иначе sidecar может зависнуть на
  полном pipe). Проверен реальными JVM-процессами (`/bin/echo`, `/bin/cat`,
  `/usr/bin/env`), но **не** на Android-устройстве (нет SDK).
- **Wiring (`:app`):** `AppContainer.emacsEngineProvider` ленивый, стартует с Noop;
  `refreshEmacsEngine()` перечитывает настройки (вызывается в
  `AndromacsApplication.onCreate` и должен вызываться после сохранения настроек в
  T-047); `emacsEngines: StateFlow` наблюдается в `MainActivity`; при выключенном
  флаге базовые сценарии не меняются (ADR-0005).

### Экран настроек (T-047)

- `feature.settings`: `SettingsRoute`/`SettingsScreen` + `SettingsViewModel`
  (ключ `settings`), вход — кнопка «Настройки» в шапке Files (`files-settings`).
- Валидация команды (`EmacsCommandValidator`, `:core:emacs`): абсолютный путь без
  аргументов, `~`, shell-метасимволов, NUL и пробелов; типизированные причины
  (`EmacsCommandValidation.Invalid.Reason`) отображаются inline; фабрика использует тот
  же валидатор, поэтому невалидный путь никогда не запускает процесс.
- `save()` → `writeEmacsEngineEnabled`/`writeEmacsEngineCommand` → `refreshEmacsEngine()`
  (без перезапуска приложения); пустая строка очищает команду.
- `retry()` → `EmacsEngineProvider.restart()` (новый инстанс даже при неизменной
  конфигурации) → `hello` (таймаут 2 с) для `engineVersion`/`protocolVersion`.
- `shutdown()` → `engine.shutdown(2 с)`; базовые экраны продолжают работать, для
  повторного запуска нужен «Перезапустить» (shutdown не пересоздаёт движок).
- Статус: выключен → объяснение; иначе availability + версии + последняя ошибка.
- Compose/навигация **не компилировались и не проверялись** на устройстве (нет SDK).

### `agenda/build` и fallback (T-048)

- `EmacsAgendaSource(engine = { current }, timeout = 1 s, query = "")`:
  - `availability.first() != AVAILABLE` → `Unavailable`, запрос **не отправляется**
    (выключенный движок не задерживает нативный agenda);
  - иначе `agendaBuild(AgendaBuildParams(query), timeout)` в `withTimeoutOrNull`;
    `Failure`/исключение/таймаут → `Failed(reason)`.
- `AgendaLoader(native, engine)` выбирает источник: `Loaded` → `AgendaSource.EMACS`,
  `Unavailable` → native без пометки, `Failed` → native + `engineError` для UI.
  Agenda показывается всегда (ADR-0005).
- Таймаут **1 с**: локальный IPC должен отвечать быстрее; после этого нативный путь,
  чтобы экран не ждал Emacs. Значение параметризовано.
- Маппинг: `EmacsAgendaMapper.toGroups` проецирует `AgendaItem` на `HeadlineIndexRow`
  и вызывает тот же `AgendaSelector`, что и нативный путь → идентичные фильтрация
  `DONE`, разбор дат (ISO/`<...>`/`[...]`), секции и сортировка; `path + startLine`
  сохраняются для навигации. Небезопасные пути (`..`, absolute, `~`) отбрасываются.
- Payload: только `{"query": ""}` (полный agenda-вид); содержимого файлов нет, запрос
  проходит `PayloadGuard` (ADR-0006).
- UI: строка `agenda-source` — «Agenda: Emacs» / «Agenda: нативная» /
  «нативная · Emacs не ответил».
- **Custom query (T-055):** `EmacsAgendaSource.loadQuery(query, …)` передаёт org-query
  как есть (без интерпретации); `AgendaViewModel.runQuery` при успехе показывает
  группы движка, при `Unavailable`/`Stale`/`Failed` — сообщение и нативный
  отфильтрованный список. Клиентские фильтры в query-режиме не применяются; фильтр по
  тегам всегда нативный (агenda/build не возвращает теги). `refresh()` выходит из
  query-режима.

### Capture через движок (T-054, не используется)

- `capture/run` реализован в контракте (T-041/T-042), но приложение его не вызывает:
  сайдкар отсутствует, а движок писал бы файлы напрямую вне save-pipeline
  (зеркало/SAF/ревизии/конфликты). Нативный `captureTemplate` — единственный путь
  (тогда ADR-0005, отменён ADR-0024); кнопка «через Emacs» появилась с реальным sidecar.

### Ревизии зеркала и уведомления движку (T-049)

- `MirrorToEngineSync` (`:core:emacs`) держит `path → revision`, подтверждённые движком,
  и диффит их с **текущим manifest** (`FileState`):
  - неизвестный путь → `file/index(path, hash, revision)`;
  - известный с новой ревизией → `file/changed(path, revision)` (без `range/patch`);
  - совпало → ничего; удалённый → забывается локально (в v1 нет `file/delete`);
  - небезопасные пути не отправляются. Содержимое файлов не передаётся никогда
    (ADR-0006), payload проходит `PayloadGuard`.
- События **не накапливаются**: при недоступном движке `reconcile` возвращает
  `EngineUnavailable`; следующий успешный проход (после sync/save/включения/рестарта)
  досылает расхождения, после рестарта процесса — полный `file/index`.
  Ошибка останавливает проход; подтверждённые пути сохраняются, следующий проход
  продолжает. Вызовы сериализованы `Mutex`.
- Свежесть: `isFresh(manifest)`; `EmacsAgendaSource` при stale-зеркале не опрашивает
  движок → нативный agenda + метка «движок не синхронизирован».
- Интеграция (`:app`): `EmacsMirrorIndexer` + хуки `SafMirrorSyncEngine.onSynced` и
  `SafSavePipeline.onMirrorChanged` (fire-and-forget в `applicationScope`);
  `refreshEmacsEngine`/`restartEmacsEngine` делают `hello` (2 с) и
  `reconcileCurrent()`.
- Ограничения: known-карта в памяти (рестарт → полный re-index), удаления движку не
  сообщаются, уведомление асинхронное (первое открытие agenda после sync может быть
  нативным).

### Встроенный движок (M10, ADR-0012, S-010)

- **Что изменилось (M10):** встроенный Emacs, который приложение несёт в APK,
  стал основным движком. Внешняя команда `emacs_engine_command` позже удалена
  вместе с настройкой выключения (P-008, OQ-050): движок всегда встроенный.
- **Бинарник:** Termux `emacs` 31.1-3 (bionic ELF) в `jniLibs/<abi>/libemacs.so`,
  запускается по пути `applicationInfo.nativeLibraryDir + "/libemacs.so"` (Android
  запрещает exec из writable-каталога). Библиотеки-зависимости лежат рядом;
  `DT_RUNPATH` переписан в `$ORIGIN` (проверено на эмуляторе), поэтому
  `LD_LIBRARY_PATH` не нужен. Упаковка — `jniLibs.useLegacyPackaging = true`,
  иначе `nativeLibraryDir` пуст.
- **Данные:** `assets/emacs/emacs-31.1-3-data.zip` (lisp + `etc/{DOC,themes,charsets,schema}`,
  без `.el.gz` при наличии `.elc`) распаковывается один раз в
  `filesDir/emacs/<version>/`, штамп `installed.version`; при смене версии каталог
  пересоздаётся. Мост — `andromacs-bridge.el` рядом с данными.
- **Запуск:** `argv = [libemacs.so, -Q, --batch, -l, <bridge.el>]`,
  env `EMACSLOADPATH=<data>/lisp`, `EMACSDATA=<data>/etc` (+ whitelist
  `PATH/HOME/LANG/LC_ALL/TMPDIR`). `allowedArgumentPaths` пропускает путь моста,
  рабочий каталог — по-прежнему зеркало.
- **Мост (`andromacs-bridge.el`, GPL-3.0-or-later):** NDJSON JSON-RPC 2.0 на
  stdin/stdout. В batch-режиме Emacs читает строку через `(read-string "")`
  (`read-line` в Emacs 31 нет), отвечает `send-string-to-terminal` (гарантирует
  flush). v1: `hello` → `{protocolVersion:"1", engineVersion:"GNU Emacs 31.1 /
  andromacs-bridge 1"}`, `status` → `{available:true,busy:false,tasks:[]}`,
  `cancel` (no-op), `shutdown` (ответ + выход). Остальные методы → `-32601`,
  битый JSON → `-32700`, внутренняя ошибка → `-32603` без падения цикла.
- **Проверено на эмуляторе (arm64, API 35):** процесс `libemacs.so` под uid
  приложения; `hello`/`status` отвечают (транскрипт ниже), настройки показывают
  «Режим: встроенный Emacs 31.1-3», «Emacs-движок: доступен», версию движка и
  протокола. x86_64-бинарник собран, но не запускался.
- **Размер:** debug-APK 14.3 MB → **44.0 MB** (arm64-v8a), x86_64 — 44.2 MB;
  lisp-ассет ≈22.5 MB, библиотеки ≈13.5 MB на ABI; после распаковки ≈79 MB.

```text
$ adb shell run-as com.example.andromacs ... lib/arm64/libemacs.so -Q --batch -l andromacs-bridge.el
{"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"1","engineVersion":"GNU Emacs 31.1 / andromacs-bridge 1"}}
{"jsonrpc":"2.0","id":2,"result":{"available":true,"busy":false,"tasks":[],"protocolVersion":"1","engineVersion":"GNU Emacs 31.1 / andromacs-bridge 1","verbose":true}}
{"jsonrpc":"2.0","id":3,"error":{"code":-32601,"message":"method not supported: agenda/build"}}
```

- **Найдено и исправлено при интеграции (только на устройстве/в реальном
  процессе):** `ProcessBuilder.Redirect.DISCARD` отсутствует в Android →
  `NoSuchFieldError` и падение приложения; `JvmProcessLauncher` теперь дренирует
  stderr в daemon-поток (`stderrTail`), а фабрика ловит `Throwable` (кроме
  `VirtualMachineError`). Клиент отправлял `encodeNdjson` (с `
`) в транспорт,
  который сам добавляет LF → `IllegalArgumentException`; исправлено на
  `encodeRequest` (+ регресс-тест).
- **Границы:** эмулятор только arm64 → x86_64 не запускался; юридический разбор
  GPLv3-распространения до публичного релиза обязателен (MANIFEST.md).

### Семантические методы движка (M11, S-011)

Мост реализует `agenda/build`, `file/index`, `file/changed`, `outline/query`
(T-062…T-066). Формат провода — S-008 v1 без изменений; добавлено только
аддитивное поле `truncated` (старые пики его не шлют, кодек по умолчанию
`false`).

- **Источник данных** — зеркало: рабочий каталог движка `filesDir/mirror`,
  корень = подкаталог с `state.tsv`; на проводе пути **относительно корня**,
  ровно те, что в манифесте/нативном outline. Содержимое файлов не передаётся
  (ADR-0006): мост читает зеркало сам.
- **Query** — org MATCH (`org-map-entries`): `TODO="WAITING"`, `+work`,
  `LEVEL=2`, `LEVEL>1`… Пустой query: `outline/query` — все заголовки,
  `agenda/build` — все активные TODO (TODO/NEXT/WAITING, кроме DONE; набор
  ключевых слов как у нативного парсера, `#+TODO:` в файле переопределяет).
- **Заголовки/даты:** `startLine` 0-based (как нативный парсер), `title` без
  TODO/приоритета/тегов (хвостовой `[#A]` срезается — совместимость с T-021),
  `date` — ISO `YYYY-MM-DD`, DEADLINE важнее SCHEDULED (в т.ч. на разных
  строках planning-блока).
- **`file/index`/`file/changed`** — in-memory org-индекс `path → headlines`;
  `file/index` отвечает `{indexed, elapsedMs}`, `file/changed` — `{ok:true}`
  (перечитывает файл, потому что patch/range в v1 не передаётся).
  `MirrorToEngineSync` теперь проходит с реальным sidecar; приложение логирует
  результат (`AndromacsEmacs: mirror reconciled (sync): file/index=3
  file/changed=1`).
- **Лимиты (OQ-016):** таймаут 3 s (было 1 s), лимит 2000 entries и 60 000
  байт на результат; при усечении `truncated=true`, клиент показывает «Движок
  вернул только первые записи». Так ответ всегда < 64 KiB и не становится
  parse error.
- **Ошибки:** traversal/absolute/`~` → `-32001` (мост проверяет путь сам),
  отсутствующий файл/битый match → `-32602`, неизвестный метод → `-32601`,
  внутренняя ошибка → `-32603`.
- **UI:** agenda — метка «Agenda: Emacs» (T-048), при падении движка
  «нативная · Emacs не ответил»; outline — меню «Emacs-запрос…» (диалог с
  MATCH-строкой, результаты с переходом к строке, пометка об усечении).

Проверки (эмулятор arm64, API 35; реальный `libemacs.so`, зеркало из 3 файлов):

```text
$ ./scripts/emacs-bridge-selftest.sh          # 36 проверок, 0 failures
ok 7 - deadline wins over scheduled (planning.org:3)
ok 14 - cyrillic title
ok 16 - default budget truncates a large agenda
ok 23 - file/index counts headlines
ok 27 - outline/query returns every headline
ok 36 - missing file is rejected without prompting

$ adb shell ... libemacs.so -Q --batch -l andromacs-bridge.el      # 0.52 s холодная, 2 запроса
{"jsonrpc":"2.0","id":2,"result":{"entries":[
 {"path":"planning.org","startLine":2,"title":"Submit tax declaration","date":"2026-04-30","todo":"TODO"},
 {"path":"planning.org","startLine":15,"title":"Water the plants","date":"2026-03-02","todo":"NEXT"},
 {"path":"unicode.org","startLine":5,"title":"Написать отчёт","date":null,"todo":"TODO"}],
 "truncated":false}}
```

```text
I AndromacsEmacs: emacs engine ready: GNU Emacs 31.1 / andromacs-bridge 2 (protocol 1)
I AndromacsEmacs: mirror reconciled: file/index=3 file/changed=0
I AndromacsEmacs: mirror reconciled (sync): file/index=0 file/changed=1   # после правки файла в SAF
```

UI: agenda — «Agenda: Emacs», «Просрочено (3)» с датами 2026-03-02/03-20/04-30;
после kill движка — «Agenda: нативная · Emacs не ответил» с нативными записями.
Outline (`todo.org`, запрос `LEVEL=2`): «Buy replacement screws · строка 6»,
«Review by colleague · строка 15».

**Не проверено:** instrumented-тесты диалога outline-запроса; x86_64-запуск;
Фаза 4 (write-path) — только spike T-067.

## Открытые вопросы

- Конкретный способ запуска sidecar на Android (Termux, собственный бинарник, внешняя машина) — M8, см. [docs/OPEN-QUESTIONS.md](OPEN-QUESTIONS.md) и [emacs/notes.md](../emacs/notes.md).
- Синхронизация изменений, сделанных движком, обратно в SAF (движок пишет в зеркало ⇒ app делает push через обычный sync-путь).
