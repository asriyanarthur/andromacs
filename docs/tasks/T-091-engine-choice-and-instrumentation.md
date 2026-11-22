# T-091: Read-only «хвост» — правило выбора движка (TC-4) и диагностика вызовов (FR-12)

- **ID:** T-091
- **Статус:** `done`
- **Milestone:** M51
- **Связь со спецификацией:** S-016 (FR-1, FR-12; TC-4; AC-1, AC-5; этапы 1–2 плана §12 — закрытие gaps)
- **Обоснование выбора движка:** Emacs-sidecar (инструментация вызовов sidecar);
  EngineChoice — чистое правило ADR-0017 §4, без движка в рантайме.
- **Исполнитель:** executor-pro (M: новый декоратор + проводка в AppContainer)

## Контекст

Read-only тракт S-016 УЖЕ существует (карта 2026-11-22): org-query agenda
(`AgendaFilterPanel` + `AgendaViewModel.runQuery` + `EmacsAgendaSource`,
метка «Agenda: Emacs»), outline-query (`OutlineViewModel.runEngineQuery:563`,
мост передаёт org-match verbatim). Gaps: (1) нет формализованного правила
выбора движка (TC-4); (2) FR-12 — вызовы движка не логируются в EventLog:
есть только `perf.agenda.query`/`perf.outline.query` на уровне UI,
`error.emacs.*` отсутствует вовсе.

## Описание работы

1. **EngineChoice** — чистый объект в `:core:emacs`
   (`core/emacs/src/main/java/com/example/andromacs/core/emacs/EngineChoice.kt`):
   формализация ADR-0017 §4 — вход: признаки сценария (семантика в модели v1,
   нужны правила Emacs вне модели, побочные эффекты по правилам Emacs,
   допустима деградация «движок выключен»), выход: `RUST_NATIVE` /
   `EMACS_SIDECAR` + причина. Unit-тесты на наборе сценариев-примеров
   (outline/folding/поиск/индекс/agenda по модели → Rust; org-query/capture/
   refile/export → Emacs) — это TC-4.
2. **InstrumentedEmacsEngine** — декоратор в `:app`
   (`app/src/main/java/com/example/andromacs/core/emacs/InstrumentedEmacsEngine.kt`),
   оборачивает `EmacsEngine` и логирует КАЖДЫЙ вызов через AppLog:
   `perf.emacs.call` (method, durationMs, outcome=success|failure|timeout|unavailable)
   и `error.emacs.<method>` при ошибке (код, сообщение БЕЗ пользовательских
   данных — только метаданные, S-016 §9).availability/protocolVersion
   делегируются без логирования. Dispatching НЕ менять (декоратор прозрачен).
3. Проводка: `AppContainer` оборачивает движок провайдера
   (`refreshEmacsEngine()`/`activateEmacsEngine()`, строки ~196–282) —
   все потребители (agenda, outline, MirrorToEngineSync) получают декоратор.
   существующие `perf.agenda.query`/`perf.outline.query` НЕ удалять.
4. Поведение agenda/outline-результатов не меняется (чистая наблюдаемость).

## Acceptance criteria

- AC-1: EngineChoice + тесты TC-4 зелёные (`:core:emacs:test`). ✅
  `EngineChoiceTest` 12/12 (модель→Rust; org-query/capture/refile/export→Emacs;
  спорные признаки→Emacs при любом Emacs-критерии; причина перечисляет критерии).
- AC-2: каждый вызов движка даёт `perf.emacs.call`; ошибка/таймаут даёт
  `error.emacs.*` с кодом; в журнале нет содержимого заметок. ✅ Декоратор
  логирует все 11 методов (wire-имена); `error.emacs.<method>` несёт числовой
  `code` + метаданный `message` (имя кода, НЕ wire-текст: мост эхом возвращает
  пользовательский запрос — S-016 §9); параметры запросов не логируются.
- AC-3: FakeEmacsEngine-тесты декоратора: success/failure/timeout/unavailable
  → правильные события; делегирование результатов 1:1. ✅
  `InstrumentedEmacsEngineTest` 12/12 (`assertSame` значений/ошибок, проброс
  timeout, availability/protocolVersion без логирования, отмена вызывающим
  без записей, проброс исключений).
- AC-4: `:core:emacs:test` и `:app:testDebugUnitTest` зелёные; сборка не сломана. ✅
  `:core:emacs:test` 111/0 (было 99, +12); `:app:testDebugUnitTest` 581/0
  (было 569, +12); `compileDebugKotlin` зелёный.
- AC-5: UI-поведение не изменилось (регресс: существующие тесты agenda/outline). ✅
  ViewModel/протокол/таймауты не тронуты; существующие agenda/outline-тесты в
  581 зелёные; `perf.agenda.query`/`perf.outline.query` сохранены.

## Ключевые решения

- **Проводка на фабрике провайдера** (`AppContainer.emacsEngineProvider`,
  лямбда `create`): оборачивается каждый реальный движок — начальное создание,
  `reconfigure` (`refreshEmacsEngine`), `restart` (`restartEmacsEngine`);
  `activateEmacsEngine`/agenda/outline/MirrorToEngineSync/settings-probe читают
  `emacsEngine` и получают декоратор автоматически.
- **NoopEmacsEngine НЕ оборачивается**: `activateEmacsEngine` и
  `SettingsViewModel` проверяют `is NoopEmacsEngine`, `provider.close()`
  публикует голый Noop; потребители не вызывают UNAVAILABLE-движок (сначала
  проверяют `availability`), поэтому ни один реальный вызов не минует журнал.
- **outcome**: `TIMEOUT→timeout`, `CRASHED→unavailable`, прочие коды и
  локальные исключения→`failure`, `Success→success`.
- **Приватность (S-016 §9)**: `message` в `error.emacs.*` — имя кода
  (`EmacsErrorCode`) либо `UNKNOWN`/класс исключения; сырой wire-текст не
  логируется (мост возвращает эхо пользовательского org-query).
- **Отмена вызывающим** (`CancellationException` из scope) пробрасывается без
  записей — это не исход движка (протокольная отмена приходит как TIMEOUT и
  логируется); иначе журнал забивался бы шумом повторных agenda-запросов.
- `perf.emacs.call` — событие с атрибутами method/durationMs/outcome (образец
  `perf.agenda.refresh_trigger`); `measureSuspend` не использован: его
  SUCCESS/FAILURE не различает четыре outcome и пометил бы `EngineResult.Failure`
  как успех.

## Проверки

- `./gradlew :core:emacs:test :app:testDebugUnitTest` (JAVA_HOME=/opt/homebrew/opt/openjdk@17, ANDROID_HOME=$HOME/Library/Android/sdk).
- НЕ запускать: полный connected-сьют, Maestro, check-90, эмулятор не нужен
  (UI не меняется, visual sanity не требуется).

## Запреты

- Не коммитить (primary ревьюит и коммитит). Не менять main-код agenda/outline
  ViewModel. Не трогать `andromacs-bridge.el`. Не менять протокол/таймауты/retry.
- Не останавливать демоны Gradle/Kotlin (тёплый контур).

## Затронутые файлы

- новые: `core/emacs/.../EngineChoice.kt` (100 строк) + `EngineChoiceTest.kt`
  (12 тестов), `app/.../core/emacs/InstrumentedEmacsEngine.kt` (194 строки) +
  `InstrumentedEmacsEngineTest.kt` (12 тестов);
- правка: `app/.../app/AppContainer.kt` (+12/−1: проводка декоратора в фабрике
  провайдера + KDoc). Итого 4 новых файла, 1 правка; `git diff --stat` —
  только AppContainer.kt.

## Зависимости

- От: T-090 (R-ENGINE); на: T-092 (переиспользует декоратор), T-094…T-096
  (новые методы автоматически логируются).

## Оценка сложности

M (1–2 дня эквивалента; жёсткий контракт).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-22 | Создано (primary): контракт по карте тракта; read-only этапы спеки уже реализованы, задача закрывает gaps FR-1/FR-12 |
| 2026-11-22 | Реализовано: EngineChoice (TC-4) + InstrumentedEmacsEngine (FR-12) + проводка в фабрике AppContainer.emacsEngineProvider; Noop не оборачивается (guard'ы `is NoopEmacsEngine`); приватность — code+метка вместо wire-текста. Проверки: `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :core:emacs:test :app:testDebugUnitTest` — BUILD SUCCESSFUL: emacs 111/0 (+12 EngineChoiceTest), app 581/0 (+12 InstrumentedEmacsEngineTest). Эмулятор/Maestro/connected не запускались (UI не меняется). Круги: 1; executor-pro qwen4-max-preview |
