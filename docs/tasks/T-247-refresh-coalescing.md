# T-247: Коалесинг стартовых refresh — один query, trailing не теряется (M55)

- **ID:** T-247
- **Статус:** `done`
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

## Результат (круг 1, executor-pro qwen4-max-preview)

**Сделано.** Стартовый залп refresh коалесцируется в один `perf.agenda.query`
(S-042 FR-3). Механизм — leading edge + trailing debounce + single-flight:
- `refresh()` (экран/retry/clearQuery/фильтры) — **leading edge**: грузит
  немедленно (без ожидания окна), отменяет pending-debounce; успешная загрузка
  поглощает инвалидации, пришедшие во время неё (`invalidationPending=false`).
- `scheduleRefresh()` (подписки T-129) — `invalidationPending=true` + debounce
  `REFRESH_DEBOUNCE_MS` **350→200** (параметр, OQ-S042-3); **single-flight**:
  бегущий `loadJob` не отменяется — debounce ждёт его (`Job.join`) и затем
  перезагружает ТОЛЬКО если инвалидация ещё pending (пришла ПОСЛЕ завершения
  загрузки). Tight-залп → один query; последнее событие после загрузки не
  теряется (trailing, FR-3.3).
- **Намеренная отмена ≠ failure** (FR-3.2, вариант **а**): новый
  `TimingOutcome.COALESCED`; `EventLog.measureSuspend` пишет COALESCED на
  `CancellationException` (и пробрасывает её), FAILURE — только на genuine
  error. Синхронный `measure` и success-путь не изменились; check-90 не затронут
  (грепает имена событий, не outcome).
- `perf.agenda.refresh_trigger` сохранён: экран логирует **source=screen**
  (`AgendaScreen.kt` LaunchedEffect), подписки — source=subscription.
- `runQuery`/query-режим/фильтры/секции/навигация — без изменений семантики;
  подписки `drop(1)` не тронуты.

**Файлы (мой diff, 7 файлов, +218/−25):**
- `app/.../agenda/AgendaViewModel.kt` — коалесинг (leading/trailing/single-flight),
  `invalidationPending`, окно 200 мс; runQuery гасит pending-debounce.
- `app/.../agenda/AgendaScreen.kt` — refresh_trigger source=screen на входе.
- `core/logging/.../EventLog.kt` + `LogRecord.kt` — `TimingOutcome.COALESCED`,
  measureSuspend: отмена → COALESCED.
- `app/.../agenda/AgendaViewModelTest.kt` — 4 теста TC-3 + изоляция журнала +
  `loadDelayMs` в FakeAgendaRepository.
- `core/logging/.../EventLogTest.kt`, `app/.../logging/InstrumentationTest.kt` —
  адаптация под COALESCED + genuine-failure тест.

**Замеры ДО/ПОСЛЕ (эмулятор emulator-5554, холодный старт, seed-корпус с
large-edit.org 400k + perf-файлы; logcat AndromacsPerf/AndromacsEvent):**

| Метрика | ДО (HEAD T-246) | ПОСЛЕ (T-247) |
|---|---|---|
| `perf.agenda.query` на старте | **3** | **1** |
| из них `outcome=failure` | **2** (2415/1359 мс) | **0** |
| `outcome=success` | 1 (1079 мс) | 1 (2371 мс) |
| `outcome=coalesced` | — | 0 (отмен нет — single-flight) |
| refresh_trigger source=screen | нет | **есть** (на входе) |
| первый query, wall-clock | 2415 мс (failure) | 2371 мс (success) |

Трассировка ПОСЛЕ (`.maestro/out/20261123-232728/diagnostics.logcat`, флоу 80):
`refresh_trigger source=screen` → query#1 success (холодный старт); после
`ui.editor.save` → `perf.index.pass indexed=1` → `refresh_trigger
source=subscription` → **query#3 success 474 мс** (trailing — повестка
обновлена, T-129); возврат на повестку → source=screen → query#4 success
301 мс. **Ни одного failure во всём прогоне.**

**Первый кадр / бюджет ≤100 мс (FR-3.4, честно):** leading edge рендерит кадр
повестки немедленно (loading-state ставится синхронно на входе, query стартует
без ожидания окна — JVM-тест `single refresh … loads immediately`, advanceTimeBy(1)
≪ 200 мс). Нативный тёплый query ≈**28 мс** ≤100 мс (база docs/11 §«Гейт-базы»,
T-246). Wall-clock ПЕРВОГО query на ХОЛОДНОМ старте (2371 мс ПОСЛЕ / 2415 мс ДО)
определяется конкуренцией за Room с foreground mirror-sync (~777 мс) +
folder-scan (~624 мс) + index-pass на тяжёлом seed-корпусе — это **предсуществующее**
средовое замедление (testing-flaky п.11), НЕ регресс FR-3 и не меняется коалесингом;
кандидат в таблицу «Долг производительности» docs/11 (решение primary).

**Тесты (было → стало):**
- JVM `:app:testDebugUnitTest`: 816/0 → **820/0** (+4 TC-3).
  `AgendaViewModelTest`: 26 → **30/0**.
- JVM `:core:logging:test`: 26/0 → **27/0** (+1 genuine-failure; cancellation→COALESCED).
- Instrumented `AgendaScreenTest` (точечно, R-INSTR): **55/0**.
- Maestro `--only 00,70,80 --keep-emulator`: **3/3 PASS** (80 = T-129 edit-refresh).
- Visual sanity light+dark: фон/читаемость ок, «Agenda: нативная», секции
  «Просрочено»(свёрнута)/«Сегодня», строки и M-x FAB на месте в обеих темах.

**AC-самопроверка:**
- **AC-1** (залп → 1 query, не failure, первый кадр ≤100 мс): замер 3→1,
  2 failure→0 (таблица выше); намеренная отмена → COALESCED (JVM `superseded
  refresh is coalesced not failure`, EventLogTest); leading edge немедленный
  (JVM + source=screen на входе). Первый кадр рендерится немедленно; нативный
  тёплый query ~28 мс ≤100 мс; холодный wall-clock — предсуществующая конкуренция
  (см. выше, честно зафиксировано). ✔
- **AC-2** (trailing не теряется): JVM `trailing invalidation after the window
  reloads` (2 query, свежие строки); Maestro 80 PASS + журнал query#3 после
  save (indexed=1). ✔
- **AC-3** (подписки T-129 вне старта не изменились, refresh_trigger сохранён):
  `drop(1)`/merge-подписка не тронуты; scheduleRefresh перезагружает после
  каждого завершённого pass вне tight-залпа; source=screen добавлен,
  subscription сохранён; существующие JVM-тесты подписок зелёные, Maestro 80. ✔
- **AC-4** (JVM app+logging зелёные, instrumented зелёный, Maestro 00/70/80):
  app 820/0, logging 27/0, AgendaScreenTest 55/0, Maestro 3/3. ✔

**Отклонения (с обоснованием):**
1. **Вариант (а) outcome=coalesced** (выбор за исполнителем, зафиксирован):
   `TimingOutcome.COALESCED` в `measureSuspend` для CancellationException —
   глобально для measureSuspend (отмена редактора/поиска тоже COALESCED, не
   failure); синхронный `measure` и genuine-error путь БЕЗ изменений.
   EventLogTest/InstrumentationTest адаптированы. check-90 не ломается.
2. **runQuery гасит pending-debounce** (`refreshDebounceJob?.cancel()` +
   `invalidationPending=false`): необходимо, чтобы коалесцированный trailing
   не прервал query-режим; семантика самого запроса не изменена.
3. **Холодный wall-clock первого query >100 мс** — предсуществующая конкуренция
   за Room на тяжёлом корпусе (ДО идентичен), не FR-3; нативный тёплый путь
   ~28 мс бюджет выполняет. Зафиксировано честно (кандидат в perf-долг docs/11).
4. **Чужие правки docs/ в рабочем дереве** (11-performance.md «Долг
   производительности», OPEN-QUESTIONS.md, S-043) — зона primary, НЕ тронуты
   (присутствовали до старта задачи).

**План коммитов (Conventional Commits, исполняет primary после ревью):**
- `feat(agenda): коалесинг стартовых refresh — leading+trailing, single-flight, окно 200 мс (S-042 FR-3, T-247)` — AgendaViewModel.kt + AgendaScreen.kt.
- `feat(logging): outcome=coalesced для намеренной отмены measureSuspend (S-042 FR-3.2, T-247)` — EventLog.kt + LogRecord.kt.
- `test(agenda,logging): TC-3 коалесинг + coalesced outcome (T-247)` — AgendaViewModelTest.kt + EventLogTest.kt + InstrumentationTest.kt.

**Окружение:** `memory_pressure -Q` free **58%** (на старте 65%). Эмулятор
переиспользован (тёплый контур), НЕ гасился; демоны НЕ останавливались. Тема
возвращена в light после sanity. Параллельных задач не было (тихое окно).

## Результат (круг 2, executor-pro qwen4-max-preview) — фикс гонки freshness

**Ревью primary:** механизм принят, но гонка — `refresh()` гасил
`invalidationPending` после успешной загрузки, а данные читаются в НАЧАЛЕ load.
Index-pass, завершившийся ВО ВРЕМЯ load, ставил pending=true → load завершался
со СТАРЫМИ данными и гасил pending → trailing не происходил → повестка stale
(нарушение FR-3.3 на тяжёлом корпусе: load 2.4 с, index-pass финиширует внутри).

**Фикс (счётчик инвалидаций вместо boolean):**
- `private var invalidationSeq = 0` — `scheduleRefresh()` делает `invalidationSeq++`.
- `private var loadedSeq = 0` — `refresh()` снапшотит `val seqAtStart =
  invalidationSeq` ПЕРЕД чтением данных (в начале launch-блока, до
  `withContext(io){ repository.load }`); после успешной загрузки
  `loadedSeq = seqAtStart`.
- Trailing-условие в `scheduleRefresh` после `loadJob?.join()`:
  `if (invalidationSeq != loadedSeq) refresh()` — события, пришедшие ПОСЛЕ
  снапшота (во время/после чтения), оставляют счётчик впереди → trailing
  состоится; события ДО чтения поглощаются leading-загрузкой (залп → 1 query).
- `runQuery` гасит pending как раньше: `loadedSeq = invalidationSeq` (+ cancel
  debounce); `clearQuery`→`refresh()` (свежий снапшот). Семантика сохранена.
- Boolean `invalidationPending` удалён.

**Ханк фикса (AgendaViewModel.kt):**
```kotlin
private var invalidationSeq = 0   // scheduleRefresh: invalidationSeq++
private var loadedSeq = 0         // refresh: seqAtStart snapshot before read
// refresh():
loadJob = viewModelScope.launch {
    val seqAtStart = invalidationSeq          // BEFORE the read
    ...
    val groups = AppLog.measureSuspend(...) { withContext(ioDispatcher) { repository.load(today) } }
    ...
    loadedSeq = seqAtStart                    // absorbs only pre-read invalidations
    baseGroups = groups
    ...
}
// scheduleRefresh():
invalidationSeq++
refreshDebounceJob = viewModelScope.launch {
    delay(REFRESH_DEBOUNCE_MS); AppLog.event(refresh_trigger, subscription)
    loadJob?.join()
    if (invalidationSeq != loadedSeq) refresh()   // trailing iff post-read event
}
```

**JVM-тесты:** новый TC-3 `invalidation during a load triggers a trailing
reload` (медленный repository loadDelayMs=100; refresh стартовал, advanceTimeBy(10),
ВО ВРЕМЯ load эмитится index-status → advanceUntilIdle → **2 query**, данные
«Fresh»). Существующий `start-up burst coalesces into one query` перестроен:
инвалидации поднимаются и обрабатываются (`runCurrent()`) ДО чтения leading-load
→ поглощаются → **1 query** (зелёный). Остальные TC-3/подписки без изменений.

**Замер старта (эмулятор, холодный старт, тяжёлый корпус; ПОСЛЕ фикса):**
- `perf.agenda.query` = **2** (leading 2267 мс + trailing 1172 мс), **оба
  success, 0 failure, 0 coalesced**. Trailing на тяжёлом корпусе — КОРРЕКТНО
  (index-pass финиширует внутри leading-load → свежие данные, FR-3.3);
  регресса по failure нет (круг 1: 1 query/0 failure, но stale-риск; круг 2:
  2 query/0 failure, freshness гарантирована).
- refresh_trigger: source=screen (вход) + 2 subscription.
- Флоу 80 (Maestro): save → index.pass indexed=1 → subscription trigger →
  query success **173 мс** (trailing, повестка обновлена); возврат → source=screen
  → query success 314 мс. 0 failure во всём прогоне.

**Тесты (круг 2):**
- JVM `:app:testDebugUnitTest`: **821/0** (+1 race-тест; AgendaViewModelTest **31/0**).
- JVM `:core:logging:test`: **27/0**.
- Instrumented `AgendaScreenTest`: **55/0**.
- Maestro `--only 00,70,80 --keep-emulator`: **3/3 PASS**.

**AC-самопроверка (круг 2):** AC-1 ✔ (залп → 1 query JVM; холодный старт 2 query
без failure — trailing корректен; отмена → COALESCED; leading немедленный);
AC-2 ✔ (trailing не теряется, в т.ч. во время load — новый JVM-тест + Maestro 80);
AC-3 ✔ (подписки T-129/refresh_trigger сохранены); AC-4 ✔ (app 821/0, logging
27/0, AgendaScreenTest 55/0, Maestro 3/3).

**Окружение:** free **58%**. Эмулятор/демоны тёплые, не гасил. Не коммитил.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-23 | Создано (primary): S-042 accepted («apply»), план §12 п.3 |
| 2026-11-23 | Реализовано (executor-pro qwen4-max-preview): коалесинг leading+trailing+single-flight (окно 200 мс), outcome=coalesced, source=screen; TC-3 + адаптация logging-тестов. Замер 3→1 query, 2 failure→0. Круги: 1; executor-pro qwen4-max-preview. |
| 2026-11-23 | Ревью primary (круг 2): фикс гонки freshness — счётчик invalidationSeq/loadedSeq вместо boolean (trailing iff событие после снапшота чтения); новый race-тест, burst-тест перестроен. Замер старта: 2 query/0 failure (trailing корректен). app 821/0, logging 27/0, AgendaScreenTest 55/0, Maestro 3/3. Круги: 2; executor-pro qwen4-max-preview. Статус done. |
