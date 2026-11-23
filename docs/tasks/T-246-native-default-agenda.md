# T-246: Нативный дефолтный вид agenda всегда + метка «нативная» (M55)

- **ID:** T-246
- **Статус:** `done`
- **Milestone:** M55
- **Связь со спецификацией:** S-042 FR-2 (AC-1, AC-4 спеки); amend S-007/
  S-031, дизайн T-048
- **Обоснование выбора движка:** `Rust/нативно` — семантика дефолтной
  agenda полностью в модели v1 (S-007/S-021/S-031, `#+TODO:` файла — M50),
  операция обязана работать без движка (ADR-0017 §4, R-ENGINE). Emacs —
  только query-режим («хвост», S-016).

## Контекст

Сейчас `AgendaViewModel.refresh()`
(`app/src/main/java/com/example/andromacs/feature/agenda/AgendaViewModel.kt`
:172-244) — engine-first (T-048): при AVAILABLE движке вызывает
`loader.load(today)` (`AgendaLoader`, `core/emacs/.../EmacsAgenda.kt` :182),
нативный путь — только fallback/forceNative (T-131)/теги. На корпусе
владельца это 181–356 мс на каждый refresh против 24–41 мс нативно
(замеры 2026-11-23, S-042 §1). После M15/M50 нативная семантика полная;
engine-first для дефолта противоречит ADR-0017 §4 и цели №1.

Query-режим (`runQuery` :275-351 → `source.loadQuery`) — НЕ меняется:
freshness-gate, fallback, метки (T-055). UI метки уже готовы
(`AgendaScreen.kt` :563-566: NATIVE → `agenda_source_native` «Agenda:
нативная», testTag `agenda-source` :575) — правки UI не требуются.

## Описание работы

1. **`refresh()` — всегда нативный путь** (FR-2.1): загрузка
   `repository.load(today)` напрямую, `source = AgendaSource.NATIVE`,
   `engineError = false`, `engineStale = false`, `truncated = false`.
   Engine-ветку (`loader.load`) из `refresh` убрать; параметр
   `forceNative` становится избыточным — удалить, вызовы обновить
   (`scheduleRefresh` :375, тесты). Поле `loader` и импорт `AgendaLoader`
   из VM убрать, если больше не используются; сам класс `AgendaLoader` в
   `:core:emacs` остаётся (публичный API, свои тесты; FR-2.1 запрещает
   ВЫЗОВ для дефолта, не существование класса).
2. **Подписки/фильтры/переходы — без изменений** (FR-2.3/2.4):
   `scheduleRefresh` (T-129), `applyFilter` (теги → нативно, как сейчас),
   `clearQuery`, `retry`, секции/свёртка (S-023/S-039), `today` (S-031
   FR-D1), журнал `perf.agenda.query`/`perf.agenda.sections` — сохранить.
   `perf.emacs.call agenda/build` на дефолтных загрузках больше не
   возникает (FR-2.5) — он приходит только из `loadQuery`.
3. **JVM-тесты** (`app/src/test/.../agenda/AgendaViewModelTest.kt`, TC-2):
   существующие engine-first тесты инвертируются под новую семантику:
   - `available engine provides agenda and reports emacs source` (:384) →
     дефолт ВСЕГДА нативный: при AVAILABLE движке и enqueued engine-ответе
     `refresh()` показывает данные репозитория, `source=NATIVE`, движок НЕ
     вызван (enqueued ответ не потреблён — проверяется последующим
     `runQuery` или счётчиком вызовов, если добавить в FakeEmacsEngine);
   - `truncated engine answer…` (:415) → семантика truncated переносится в
     query-режим (или адаптируется: дефолт не truncated);
   - `engine error falls back…` (:443), `stale mirror skips…` (:478) →
     дефолт нативный без флагов `engineError`/`engineStale` (движок не
     вызывается вовсе);
   - `unavailable engine uses the native path…` (:462) — остаётся зелёным;
   - `runQuery`-тесты (engine-путь, :158-260) — БЕЗ изменений семантики;
   - новые: refresh не вызывает `EmacsAgendaSource.load` при любой
     availability (AVAILABLE/UNAVAILABLE/ошибка); теги — нативные.
4. **Instrumented** (R-INSTR, точечно): `AgendaScreenTest` — метка
   дефолта «Agenda: нативная», состав секций, переход к заголовку;
   query-метка, если покрыта. Прогнать затронутые классы.
5. **Maestro точечно** (контракт требует явно): `--only 00,70,75,80,85`.
   Флоу используют толерантный матчер `Agenda: .*` (70:17, 85:24) — правки
   не ожидаются; если флоу сломан — чинить с письменной трассировкой
   (R-TRACE).
6. **Visual sanity** light+dark: экран agenda, метка «Agenda: нативная»
   читаема, секции как раньше.

## Acceptance criteria

- AC-1: дефолтный `refresh()` всегда нативный: движок не вызывается при
  любой availability; состав/секции/переходы 1:1 (JVM/instrumented
  зелёные); `perf.emacs.call agenda/build` на дефолте отсутствует.
- AC-2: метка дефолта «Agenda: нативная» (существующая строка), testTag
  `agenda-source` сохранён; query-режим «Agenda: Emacs» без изменений.
- AC-3: `runQuery`/freshness-gate/fallback (T-055), фильтры тегов,
  подписки T-129, сворачивание S-023/S-039 — без регресса.
- AC-4: JVM `:app:testDebugUnitTest` + `:core:emacs:test` зелёные;
  `AgendaScreenTest` зелёный; Maestro 00,70,75,80,85 PASS; visual sanity
  light+dark.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: этот файл (отчёт, «Круги: N; модель»), STATE/BACKLOG/
  CHANGELOG — primary.
- Коммиты — Conventional Commits (исполняет primary после ревью).

## Необходимые тесты

- JVM: AgendaViewModelTest (инверсия engine-first + новые TC-2),
  `:core:emacs:test` (AgendaLoader/маппер не сломаны).
- Instrumented: AgendaScreenTest (точечно, R-INSTR).
- Maestro: `--only 00,70,75,80,85` (точечно; полный сьют НЕ гонять).
- Visual sanity light+dark.

## Команды проверки (быстрый режим)

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest :core:emacs:test
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.agenda.AgendaScreenTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,70,75,80,85 --keep-emulator
```

Эмулятор: переиспользовать поднятый (тёплый контур); если не поднят —
поднимает run.sh. НЕ гасить в конце.

## Риски

- Параллельная T-245 (selftest моста) использует тот же эмулятор;
  `run.sh` делает `pm clear` — может стереть данные движка во время её
  прогона. Это environmental-конфликт, не дефект кода: при падении
  selftest-смежных проверок сверяться с docs/testing-flaky.md; свои
  проверки перезапускать точечно.
- Инверсия тестов: не потерять покрытие query-режима (engine-ветка жива
  в `runQuery`) — truncated/stale/unavailable должны остаться покрыты
  именно там.

## Запреты

- `runQuery`/`loadQuery`, freshness-gate, fallback T-055 — не менять.
- UI agenda (AgendaScreen), строки, навигацию/BackRouting, save-pipeline,
  зеркало/индекс — не менять (метка уже корректна для NATIVE).
- Не коммитить; не останавливать демоны/эмулятор.
- В отчёте: `memory_pressure -Q` (free %).

## Зависимости

- От: M50 (нативная семантика `#+TODO:`), T-131 (forceNative-прецедент).
  На: T-247 (коалесинг, тот же файл — ПОСЛЕ этой задачи, R-PARALLEL).
  Параллельна T-245 (файлы не пересекаются).

## Оценка сложности

M (VM + инверсия тестов + instrumented/флоу — executor-pro, R-MODEL)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaViewModel.kt`
- `app/src/test/java/com/example/andromacs/feature/agenda/AgendaViewModelTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaScreenTest.kt` (при необходимости)
- `.maestro/70,75,80,85` — только если сломаны (с трассировкой)

## Результат (круг 1, executor-pro qwen4-max-preview)

**Сделано.** Дефолтный вид agenda всегда нативный (S-042 FR-2): `refresh()`
загружает `repository.load(today)` напрямую, `source=NATIVE`,
`engineError/engineStale/truncated=false`; engine-ветка и параметр `forceNative`
удалены, поле `loader`/импорты `AgendaLoader`/`AgendaLoadResult` убраны из VM
(класс `AgendaLoader` в `:core:emacs` остался, его тесты не тронуты).
`scheduleRefresh` вызывает `refresh()` без флага. Query-режим
(`runQuery`→`loadQuery`, freshness-gate, fallback T-055), UI, навигация,
save-pipeline, зеркало — БЕЗ изменений. Подписки T-129, фильтры, секции/свёртка,
`today` (S-031 FR-D1), журнал `perf.agenda.query`/`sections` сохранены.

**Файлы (мой diff, 4 файла, +170/−63):**
- `app/.../agenda/AgendaViewModel.kt` — native-first `refresh()`, удаление
  engine-ветки/`forceNative`/`loader`.
- `app/.../agenda/AgendaViewModelTest.kt` — инверсия engine-first тестов + 2 новых
  TC-2 (refresh не вызывает движок при любой availability; теги нативные).
- `core/emacs/.../FakeEmacsEngine.kt` — счётчик `agendaBuildCalls` (доказательство
  «движок не вызван» для TC-2).
- `.maestro/70_agenda_home.yaml` — `scrollUntilVisible` для second.org (см.
  отклонение 1, R-TRACE).

**Тесты (было → стало):**
- JVM `:app:testDebugUnitTest`: 814/0 (T-244) → **816/0** (+2 новых TC-2).
  `AgendaViewModelTest`: 24 → **26/0**.
- JVM `:core:emacs:test`: **143/0** (AgendaLoader/маппер не сломаны).
- Instrumented `AgendaScreenTest` (точечно, R-INSTR): **55/0**.
- Maestro `--only 00,70,75,80,85`: **5/5 PASS**.
- Visual sanity light+dark: метка «Agenda: нативная» читаема в обеих темах,
  секции «Просрочено»(свёрнута)/«Сегодня», колонка времени, Emacs-строки на месте.
- Журнал (AC-1): `perf.agenda.query` присутствует, `perf.emacs.call agenda/build`
  на дефолте = **0** (диагностика Maestro-прогона).

**AC-самопроверка:**
- **AC-1** (дефолт всегда нативный, движок не вызывается, состав 1:1, нет
  `perf.emacs.call agenda/build`): JVM-тесты available/unavailable/error/stale +
  TC-2 ассертят `agendaBuildCalls=0` и `source=NATIVE`; instrumented 55/0; журнал
  `perf.emacs.call agenda/build`=0. ✔
- **AC-2** (метка «Agenda: нативная», testTag `agenda-source`, query «Emacs» без
  изменений): UI не тронут (AgendaScreen.kt вне diff); visual sanity обе темы;
  instrumented `engineSource_isLabeled`/modeline зелёные; runQuery-тесты
  `source=EMACS`. ✔
- **AC-3** (runQuery/freshness-gate/fallback T-055, теги, подписки T-129, свёртка
  S-023/S-039 без регресса): `runQuery` вне diff; runQuery-тесты семантики не
  меняли (truncated/error перенесены в query-режим); тесты тегов/подписок/свёртки
  зелёные; Maestro 75 (свёртка), 80 (T-129 edit-refresh), 85 (панель) PASS. ✔
- **AC-4** (JVM app+emacs зелёные, AgendaScreenTest зелёный, Maestro 00/70/75/80/85
  PASS, visual sanity): app 816/0, emacs 143/0, AgendaScreenTest 55/0, Maestro 5/5,
  sanity light+dark. ✔

**Отклонения (с обоснованием):**
1. **Правка флоу 70** (`scrollUntilVisible` для second.org вместо голого
   `visible:`). Латентная хрупкость, НЕ вызвана моей правкой (drawer не тронут):
   список файлов сортируется по mtime desc (`OrgFileSorting`), reseed кладёт все
   фикстуры с одинаковым mtime → тай-брейк по имени ставит second.org 7-м; с
   секцией «Буферы» (demo.org открыт шагом выше) он не влезает в первый экран
   drawer. На гейте second.org случайно был выше (y=1492) и проходился. Контракт
   разрешает чинить сломанный флоу с трассировкой (R-TRACE). Трассировка: после
   `tapOn ☰` drawer открыт, список в топе (agenda/demo/edit-flow/id-source/
   id-target/keywords/second…), second.org за краем → `scrollUntilVisible DOWN`
   находит его (лог: «Scrolling DOWN until second\.org», тап на y=955) →
   `tapOn second.org` открывает файл. Образец — уже имеющийся scroll для demo.org.
2. **Connected-прогоны №1–3 прерваны параллельным T-245** (его `run.sh` делал
   install/pm clear поверх моего instrumentation-батча — environmental,
   testing-flaky п.15). Числа 36/28/27 в этих прогонах — число успевших тестов,
   не размер класса (55). Прогон №4 в тихом окне = 55/0. Чужие процессы не
   останавливал.
3. **Повторный Maestro с `--no-build`**: APK уже актуален (собран connected-
   прогоном), правка YAML не требует пересборки; избегает гонки с пересборкой
   того же APK параллельным T-245 (testing-flaky п.15).

**План коммитов (Conventional Commits, исполняет primary после ревью):**
- `feat(agenda): нативный дефолтный вид всегда (S-042 FR-2, T-246)` —
  AgendaViewModel.kt.
- `test(agenda): инверсия engine-first + TC-2 нативного дефолта (T-246)` —
  AgendaViewModelTest.kt + счётчик FakeEmacsEngine.
- `test(maestro): флоу 70 — scroll до second.org (mtime-порядок, T-246 R-TRACE)` —
  70_agenda_home.yaml.

**Окружение:** `memory_pressure -Q` free **66%**. Эмулятор переиспользован
(тёплый контур), НЕ гасился; демоны НЕ останавливались. Тема возвращена в light
после sanity. Параллельный T-245 (bridge.el/selftest) — файлы не пересекаются,
его правки в моём diff отсутствуют.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-23 | Создано (primary): S-042 accepted («apply»), план §12 п.2 |
| 2026-11-23 | Реализовано (executor-pro qwen4-max-preview): нативный дефолт, инверсия тестов + TC-2, счётчик FakeEmacsEngine, фикс флоу 70 (R-TRACE). Круги: 1; executor-pro qwen4-max-preview. Статус done. |
