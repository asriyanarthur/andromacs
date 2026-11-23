# T-247: Коалесинг стартовых refresh — один query, trailing не теряется (M55)

- **ID:** T-247
- **Статус:** `todo`
- **Milestone:** M55
- **Связь со спецификацией:** S-042 FR-3 (AC-3 спеки); закрывает хвост
  STATE «3 refresh на старте» (замечание tester T-221)
- **Обоснование выбора движка:** `Rust/нативно` — триггеры/состояния VM и
  журнал, Emacs не участвует (ADR-0017 §4, R-ENGINE).

## Контекст

Хвост STATE (tester T-221): на старте Activity повестка делает 3 refresh
подряд — `LaunchedEffect(Unit) { viewModel.refresh() }`
(`AgendaScreen.kt` :129) + первые эмиссии indexStatus/mirrorStatus
(`AgendaViewModel` init :137-156 → `scheduleRefresh`). Текущий
`refresh()` (:172) немедленно отменяет `loadJob` и стартует новый;
`scheduleRefresh` (:365-377) дебаунсит 350 мс (`REFRESH_DEBOUNCE_MS` :418)
и затем зовёт `refresh(forceNative=true)`. Отменённый запрос попадает в
журнал как `perf.agenda.query outcome=failure`:
`EventLog.measureSuspend` (`core/logging/.../EventLog.kt` :93-107) пишет
FAILURE на любой Throwable, включая CancellationException. Первый экран
ждёт ~1 с (S-042 §1.3).

После T-246 дефолт нативный (~30 мс) — цена очереди ушла, но залп из трёх
запросов и failure-записи остались.

## Описание работы

1. **Коалесинг залпа в один query** (FR-3.1): стартовый триггер экрана и
   первые эмиссии подписок объединяются в один `perf.agenda.query`.
   Механизм — debounce-окно ~200 мс (параметр; `REFRESH_DEBOUNCE_MS`
   350→200, решение OQ-S042-3) + single-flight `loadJob`, с **leading
   edge**: первый триггер загружает немедленно (бюджет первого кадра
   ≤100 мс, FR-3.4 — ждать 200 мс нельзя), последующие в окне
   коалесцируются; trailing-перезагрузка — если события пришли ПОСЛЕ
   leading-загрузки (последнее событие не теряется, FR-3.3). Дизайн
   конкретного механизма — за исполнителем; ограничения:
   - вне старта каждый завершённый index-pass/mirror-sync обновляет
     повестку (T-129) — дебаунс не глотает события;
   - `perf.agenda.refresh_trigger` (source) сохраняется; для триггера
     экрана — source=`screen` (атрибут уже есть, значение добавить);
   - `runQuery`/`clearQuery`/`retry`/фильтры — немедленные, как сейчас
     (коалесинг только для refresh-триггеров).
2. **Намеренная отмена ≠ failure** (FR-3.2): коалесцированный/отменённый
   запрос — либо `outcome=coalesced`, либо запись не создаётся (выбор —
   за исполнителем, зафиксировать в отчёте). Варианты: (а) специальная
   обработка CancellationException в `measureSuspend` (новый
   `TimingOutcome`, напр. COALESCED; затронут `core/logging` + его тесты);
   (б) VM не даёт отменённому запросу попасть в measure-запись.
   Семантика прочих measure-вызовов не должна меняться; check-90 не
   ломается.
3. **JVM-тесты** (TC-3, `AgendaViewModelTest`): залп из 3 триггеров
   (экран + index + mirror) → 1 запись `perf.agenda.query` (проверка по
   журналу — паттерн существующих тестов / recentRecords); trailing-
   событие после окна → перезагрузка состоялась; намеренная отмена — не
   failure; одиночный refresh вне старта работает немедленно.
   Если затронут `core/logging` — `EventLogTest` дополнить/адаптировать.
4. **Замер на эмуляторе** (до/после): холодный старт приложения →
   logcat `AndromacsPerf`/`AndromacsEvent`: число `perf.agenda.query` на
   старте (было 3, из них 2 failure; цель — 1, без failure; допустим
   trailing-запрос, если индекс реально обновился во время старта) и
   длительность первого query (≤100 мс). Замер ДО снять на текущей
   сборке до правок; числа и трассировка — в этот файл.
5. **Instrumented/флоу точечно**: `AgendaScreenTest` (если правился
   экран/VM-контракт), Maestro `--only 00,70,80` (80 — сценарий T-129
   «правка → сохранение → повестка обновилась», trailing не теряется).
   Правки флоу — только если сломаны, с трассировкой (R-TRACE).

## Acceptance criteria

- AC-1: стартовый залп → 1 `perf.agenda.query` в журнале (не 3);
  намеренные отмены не пишутся как `outcome=failure`; первый кадр
  ≤100 мс (замер в task-файле).
- AC-2: trailing-событие не теряется: правка → save → index-pass →
  повестка обновлена (флоу 80 PASS; JVM-тест).
- AC-3: вне старта поведение подписок T-129 не изменилось;
  `perf.agenda.refresh_trigger` сохранён.
- AC-4: JVM `:app:testDebugUnitTest` (+ `:core:logging:test`, если
  затронут) зелёные; затронутые instrumented-классы зелёные; Maestro
  00,70,80 PASS.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: этот файл (замеры до/после, «Круги: N; модель»),
  STATE/BACKLOG/CHANGELOG — primary; хвост T-221 в STATE снимается.
- Коммиты — Conventional Commits (исполняет primary после ревью).

## Необходимые тесты

- JVM: коалесинг залпа (1 query), trailing, outcome отмены, немедленный
  одиночный refresh; EventLogTest — если менялся measureSuspend.
- Instrumented: AgendaScreenTest (точечно, R-INSTR).
- Maestro: `--only 00,70,80` (точечно).

## Команды проверки (быстрый режим)

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest :core:logging:test
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.agenda.AgendaScreenTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,70,80 --keep-emulator
```

Эмулятор переиспользовать (тёплый контур), не гасить.

## Риски

- Leading-edge + trailing: если index-pass завершается во время
  leading-загрузки, trailing даст ВТОРОЙ query — это корректно (новые
  данные), но журнал старта должен показывать отсутствие failure и
  ≤100 мс первый кадр; зафиксировать фактическое число в отчёте.
- Гонка «подписка эмитит до первого collect»: drop(1) в init (:144-150)
  сохраняет семантику — не менять порядок эмиссий сторов.

## Запреты

- `runQuery`/query-режим, фильтры, секции/свёртку, навигацию — не менять.
- Подписки indexStatus/mirrorStatus не удалять (T-129).
- Не коммитить; не останавливать демоны/эмулятор.
- В отчёте: `memory_pressure -Q` (free %).

## Зависимости

- От: **T-246** (тот же `AgendaViewModel.kt` — строго ПОСЛЕ, R-PARALLEL).
  На: T-248 (гейт), закрытие хвоста T-221.

## Оценка сложности

M (состояния VM + журнал + замеры — executor-pro, R-MODEL)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaViewModel.kt`
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt` (:129, триггер экрана)
- `app/src/test/java/com/example/andromacs/feature/agenda/AgendaViewModelTest.kt`
- `core/logging/src/main/java/com/example/andromacs/core/logging/EventLog.kt` /
  `LogRecord.kt` (+ `EventLogTest.kt`) — если выбран вариант outcome=coalesced

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-23 | Создано (primary): S-042 accepted («apply»), план §12 п.3 |
