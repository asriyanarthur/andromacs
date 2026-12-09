# T-046: Feature flag `emacs_engine_enabled` (M8)

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-046
- **Статус:** done (JVM-фабрика/launcher проверены; Android launching/settings UI не проверялись)
- **Milestone:** M8
- **Связь со спецификацией:** S-008

## Контекст

Движок выключен по умолчанию (ADR-0005). M8 добавляет DataStore-флаг, команду запуска
и фабрику `EmacsEngine`: Noop при выключенном флаге/невалидной команде, реальный клиент
при включённом. Запуск процесса — тонкая Android/JVM-обвязка; сеть не используется
(ADR-0010).

## Что сделано (2026-10-29)

### Настройки (`:app`, `core.settings`)

- `FolderSettings`: `emacsEngineEnabled: Boolean = false`,
  `emacsEngineCommand: String? = null`.
- `FolderSettingsRepository`: `writeEmacsEngineEnabled(enabled)`,
  `writeEmacsEngineCommand(command?)`; `null`/пустая строка удаляет ключ.
- `DataStoreFolderSettingsRepository`: ключи `emacs_engine_enabled` (default `false`),
  `emacs_engine_command` (default `null`).
- `FolderSettingsRepository`-факи в тестах обновлены; `saveFolder` в фейке теперь
  сохраняет emacs-поля (`copy`), а не пересоздаёт снапшот.

### Фабрика и провайдер (`:core:emacs`, чистый JVM)

- `EmacsEngineConfig(enabled, command, workingDirectory, allowedRoot, environment,
  clientConfig)`.
- `EmacsEngineFactory.create(config, launcher)`:
  - `enabled = false` → `NoopEmacsEngine`, launcher не вызывается;
  - пустая/`null` команда → Noop;
  - невалидный `ProcessSpec` (относительный путь, `~`, NUL, workingDir вне mirror root)
    → Noop;
  - исключение launcher'а → Noop;
  - иначе `EmacsEngineClient` + `StdioEmacsTransport` по `ProcessSpec`.
- `ClosingEmacsEngine` закрывает процесс даже если `shutdown` RPC не ответил;
  `ProcessClosingTransport` убивает процесс при `transport.close()`.
- `EmacsEngineProvider`: `StateFlow<EmacsEngine>`, `reconfigure(config)` (не пересоздаёт
  при неизменной конфигурации; новый движок публикуется, затем старый `shutdown`),
  `close()`. Ошибки создания → Noop, исключения не выходят наружу.

### Запуск процесса

- `EmacsProcessLauncher` (интерфейс) + `JvmProcessLauncher`:
  `ProcessBuilder(spec.commandLine())` **без shell**, `directory` = mirror root,
  окружение очищается и заполняется отфильтрованным whitelist'ом, stderr →
  `ProcessBuilder.Redirect.DISCARD` (иначе sidecar зависает на полном pipe).
- Проверено реальными процессами на JVM: `/bin/echo` (literal `;`, `&&`, `|`, `$()`),
  `/bin/cat` (roundtrip через `StdioEmacsTransport`), `/usr/bin/env` (env-фильтр).
- Запуск на Android-устройстве **не проверялся** (нет SDK/эмулятора); API тот же
  `ProcessBuilder`, minSdk 26.

### Wiring (`:app`)

- `AppContainer.emacsEngineProvider` — ленивый, стартует с Noop;
  `refreshEmacsEngine()` перечитывает настройки; `emacsEngine`/`emacsEngines`
  (`StateFlow`) для UI; `closeEmacsEngine()`.
- `AndromacsApplication.onCreate` читает флаг в фоне (`Noop` до включения).
- `MainActivity` наблюдает `emacsEngines` через `collectAsState`, поэтому статус-строка
  Files обновляется после подмены движка.
- Изменение настройки → `refreshEmacsEngine()` (вызов из T-047 после сохранения);
  при выключенном флаге базовые сценарии не затрагиваются.

### Тесты

- `EmacsEngineFactoryTest` — **9**: disabled/blank/null → Noop без запуска, валидная
  команда → клиент + argv/workingDir, unsafe command/path → Noop, падение launcher'а →
  Noop, provider без изменений/с пересозданием + shutdown старого, ошибка создания →
  Noop, close фабричного движка закрывает процесс.
- `JvmProcessLauncherTest` — **3**: реальные процессы (`/bin/echo`, `/bin/cat`,
  `/usr/bin/env`), shell-метасимволы literal, env-фильтр.
- `:core:emacs:test` — **53 теста, 0 ошибок** (было 41; +12).
- `:core:io` 200, `:core:parser` 157, `:core:editor` 41.
- `:app`: добавлен тест DataStore-флагов (`DataStoreFolderSettingsRepositoryTest`)
  и обновлён фейк репозитория; **не запускались** (нет SDK).

## Acceptance criteria

- AC-1: default выключен; Noop не делает I/O — ✅ JVM (флаг default `false`, фабрика
  не вызывает launcher).
- AC-2: включение → клиент, выключение → Noop — ✅ JVM + `EmacsEngineProvider`.
- AC-3: ошибка запуска → Noop/без краша — ✅ JVM.
- AC-4: флаг не влияет на SF/SAF/редактор/agenda fallback — ✅ код: базовые сценарии
  не читают движок; UI-часть не проверена.

## Definition of done

- docs/06/09/S-008/STATE/BACKLOG/CHANGELOG/roadmap обновлены.
- `./scripts/check.sh` ✅; Android/launcher/settings UI — T-047; дерево чистое.

## Необходимые тесты

- unit: factory decisions/fallback, provider reconfigure/shutdown, real JVM launcher — ✅ 12.
- DataStore flag (fake/real DataStore) — тест добавлен, **не запускался** (`:app`).
- Android launch/settings UI — T-047, не проверялись.

## Риски

- Android `ProcessBuilder`/исполняемый файл на устройстве не проверены; команда по
  умолчанию `null`, поэтому реального запуска нет.
- `shutdown` клиента может занимать до таймаута; процесс всё равно закрывается через
  `finally` (`ClosingEmacsEngine`).
- stderr sidecar отбрасывается — диагностика ограничена.
- `emacs_engine_command` — единственный исполняемый путь без shell-разбора; UI-валидация
  появится в T-047.

## Зависимости

От: T-045. На: T-047.

## Оценка сложности

M

## Затронутые файлы

- `core/emacs/.../{EmacsEngineFactory,EmacsProcessLauncher}.kt` (+тесты)
- `app/.../core/settings/{FolderSettings,FolderSettingsRepository,DataStoreFolderSettingsRepository}.kt`
- `app/.../{AppContainer,AndromacsApplication,MainActivity}.kt`
- docs/06, docs/09, STATE/BACKLOG/CHANGELOG/roadmap

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M8 по S-008) |
| 2026-10-29 | Реализовано: DataStore-флаг/команда, фабрика Noop/Client, провайдер с reconfigure, JVM-launcher; +12 тестов (emacs 53). Android не проверен. |
