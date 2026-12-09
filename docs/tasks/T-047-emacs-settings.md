# T-047: Экран настроек Emacs-движка (M8)

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-047
- **Статус:** done (JVM-валидация проверена; Compose/эмулятор не проверялись — нет SDK)
- **Milestone:** M8
- **Связь со спецификацией:** S-008

## Контекст

M7/M8 показывали только компактную строку статуса в списке файлов. T-047 добавляет
экран настроек: включение движка, путь к исполняемому файлу с валидацией, расширенный
статус (availability, версия движка/протокола, ошибки, retry/shutdown). Движок остаётся
опциональным и не блокирует базовые сценарии (ADR-0005); сеть не используется (ADR-0010).

## Что сделано (2026-10-29)

### Валидация команды (`:core:emacs`, чистый JVM)

- `EmacsCommandValidator.validate(command)` → `EmacsCommandValidation.Valid(Path)` |
  `Invalid(reason)`.
- Причины: `EMPTY`, `NOT_ABSOLUTE`, `HOME_RELATIVE` (`~`), `SHELL_METACHARACTER`
  (`; | & $`, обратная кавычка, скобки, `< >`, кавычки, `\`, `* ? ! # { } [ ]`),
  `WHITESPACE` (вставленная команда с аргументами), `NUL`, `INVALID_PATH`.
- Решение: **только абсолютный путь** — приложение не использует shell и не делает
  PATH-lookup; рабочая директория sidecar — зеркало, поэтому `emacs` из PATH
  неоднозначен на Android.
- Внутренние пробелы отклоняются: путь с пробелом неотличим от `путь --batch`, а
  shell-подобный ввод должен давать видимую ошибку, а не literal argv.
- `EmacsEngineFactory` теперь использует тот же валидатор: невалидная команда → Noop.
- `EmacsEngineProvider.restart()` — пересоздание движка с текущей конфигурацией
  (retry после падения), даже если настройки не менялись.

### Экран (`feature.settings`)

- `SettingsViewModel`:
  - `load()` читает настройки, применяет `refreshEngine()`, затем `hello()` (2 с) для
    версий; `hello` не вызывается для Noop/выключенного движка;
  - `onEnabledChange`/`onCommandChanged` — черновик + live-валидация;
  - `save()` — пишет `writeEmacsEngineEnabled`/`writeEmacsEngineCommand`, вызывает
    `refreshEngine()`; невалидная команда блокирует запись; пустая строка → `null`;
  - `retry()` → `restartEngine()`, `shutdown()` → `engine.shutdown(2 с)`;
  - состояние: `loading`, `enabled`, `commandDraft`, `savedCommand`, `validation`,
    `availability`, `engineVersion`, `protocolVersion`, `errorMessage`, `notice`
    (`SAVED`/`RESTARTED`/`STOPPED`), `saving`; `canSave`.
- `SettingsScreen` (Compose, Material3):
  - switch `emacs-enabled` + предупреждение «экспериментально»;
  - поле `emacs-command` только при включении: `isError` + причина валидации;
  - кнопки `emacs-save` (disabled при невалидной команде/загрузке), `emacs-retry`,
    `emacs-shutdown`;
  - статус-карточка `emacs-status-detail`: выключен → объяснение, STARTING/AVAILABLE/
    UNAVAILABLE, версия движка/протокола, `emacs-error`, notice;
  - строка «сеть не используется».
- `SettingsRoute` создаёт ViewModel с ключом `settings`.

### Навигация

- В шапке Files — кнопка «Настройки» (`files-settings`).
- `MainActivity`: `settings` в `rememberSaveable`, ветка `SettingsRoute` перед
  capture/search/agenda; Back возвращает к Files.
- Попутно исправлена несбалансированная `}` в шапке Files (файл не компилировался):
  отдельный коммит `fix(files)`.

### Тесты

- `EmacsCommandValidationTest` — **8**: empty/blank/null, относительный путь, `~`,
  shell-символы, вставленная команда с аргументами, NUL, абсолютные пути + trim,
  типизированная причина.
- `EmacsEngineFactoryTest` +**1** (provider restart) → всего 10.
- `:core:emacs:test` — **62 теста, 0 ошибок** (было 53; +9).
- `:core:io` 200, `:core:parser` 157, `:core:editor` 41.
- `:app`: `SettingsViewModelTest` (**7**), `SettingsScreenTest` (instrumented, **5**),
  `DataStoreFolderSettingsRepositoryTest` +1 (флаги). Все **не запускались** — нет SDK.

## Acceptance criteria

- AC-1: статус/версия отображаются, недоступность объяснена — ✅ код/строки; UI не
  проверен (нет SDK).
- AC-2: переключатель сохраняется и применяется без перезапуска —
  `save()` → запись → `refreshEngine()` → `emacsEngines` наблюдается в MainActivity/
  ViewModel; ✅ код, VM-тесты не запускались.
- AC-3: retry/shutdown работают и не ломают base flows — `restart()`/`shutdown()`
  изолированы от файловых операций; при выключенном движке Files работает как раньше;
  ✅ код, device не проверен.
- AC-4: нет сети — нет `INTERNET`/сетевых API; только локальный процесс (ADR-0010).

## Definition of done

- docs/10, docs/09, S-008, STATE/BACKLOG/CHANGELOG/roadmap, settings README обновлены.
- `./scripts/check.sh` ✅ (Android SKIP); дерево чистое.

## Необходимые тесты

- unit: `EmacsCommandValidationTest` (JVM, выполнены), VM-тесты (написаны, не запускались).
- instrumented: `SettingsScreenTest` — заготовка, не запускалась.

## Риски

- Compose-экран/навигация не компилировались и не запускались — нет Android SDK.
- `hello()` может занимать до 2 с; при активном запросе движка он встаёт в очередь
  клиента (не блокирует UI, но задерживает статус).
- `restart()` при активном запросе закрывает старый движок; текущий вызов получит
  ошибку CRASHED — ожидаемо для ручного retry.
- Валидация проверяет только форму пути; существование/исполнимость файла не
  проверяется (Android-специфично; сообщит статус после запуска).
- `shutdown()` не пересоздаёт движок; после остановки нужен «Перезапустить».

## Зависимости

От: T-046. На: T-048.

## Оценка сложности

M

## Затронутые файлы

- `core/emacs/.../EmacsCommandValidation.kt` (+тест), `EmacsEngineFactory.kt`
- `app/.../feature/settings/{SettingsViewModel,SettingsScreen}.kt` (+тесты)
- `app/.../feature/files/FolderSetupScreen.kt`, `MainActivity.kt`, `AppContainer.kt`
- `app/src/main/res/values/strings.xml`
- docs/09, docs/10, S-008, STATE/BACKLOG/CHANGELOG/roadmap

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M8 по S-008) |
| 2026-10-29 | Реализовано: валидатор команды, экран настроек/статуса, навигация из Files, retry/shutdown; +9 JVM-тестов (emacs 62). Compose/Android не проверены. |
