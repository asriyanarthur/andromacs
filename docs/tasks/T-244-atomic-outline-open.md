# T-244: Атомарное открытие outline из agenda — один кадр вместо трёх (M54)

- **ID:** T-244
- **Статус:** `done`
- **Milestone:** M54
- **Связь со спецификацией:** S-012 FR-9 (автофокус при открытии, ред. M54
  dogfood-3), S-040 FR-3 (STARTUP), S-041 FR-B5 (кэш буфера); AC-1…AC-4 ниже
- **Обоснование выбора движка:** `Rust/нативно` — порядок публикации состояний
  VM, Emacs не участвует (ADR-0017 §4, R-ENGINE).

## Контекст

Dogfood владельца 2026-11-23 (сборка a2923e4, реальный home.org ~1007
заголовков): «переход из agenda по долгому тапу происходит в два действия,
визуально напрягает; посмотри тайминги».

**Диагноз по журналу владельца (primary, read-only):**
- long_press → nav.outline: 45–55 мс; perf.outline.load 16–22 мс (read 0–2,
  parse 14–17) — быстро;
- НО после load журнал показывает 2 серии по 9–10 пар
  `perf.outline.narrow`/`perf.outline.flatten` (интервал 1–2 мс) +
  `ui.outline.startup` между ними; полное визуальное «устаканивание»
  ~200 мс с промежуточными кадрами;
- `ui.outline.narrow_cancel` в журнале — нажатия «Назад» владельца (снимал
  сужение, т.к. открытие выглядело двухшаговым), НЕ авто-отмена.

**Корневая причина (код):** `OutlineViewModel.load()` публикует
`_state.value = Loaded` ДО того, как готовы narrowing и folding:
1. `rows` (combine state+narrowing+folding, :212-215) эмитит сразу при
   Loaded со СТАРЫМИ narrowing/folding → первый кадр: всё дерево развёрнуто
   (для home.org — 1007 заголовков);
2. `reapplyNarrowing` (:354) ставит фокус → второй кадр: суженое поддерево
   развёрнуто; прямая установка `_narrowing` (:459) + коллектор
   `narrowingSession.states` в init (:237-242) дают повторные эмиссии;
3. revision-проба (`withContext(IO)`, :361) + `initialFolding` (:366) →
   третий кадр: сужение + STARTUP-свёртка (финал).
`LaunchedEffect(rows, initialStartLine)` (OutlineScreen :1340-1346)
пере-скроллит при КАЖДОЙ эмиссии rows (в т.ч. при смене свёртки later).
Серии по 9–10 пар — повторные эмиссии narrowing (прямая установка +
коллектор сессии; проверить equality `asOutlineNarrowing()`).

## Описание работы

1. **Атомарная публикация (главный фикс).** В `load()` вычислить ВСЁ до
   публикации Loaded: `reapplyNarrowing(document)` → revision-проба →
   `initialFolding(...)` → `_folding.value = ...` → и только затем
   `_state.value = Loaded`. Пока state=Loading, `rows` пуст (экран показывает
   Loading) → первый кадр дерева — сразу финальный (сужение + свёртка).
   `refreshClockTotals()` не влияет на rows — порядок относительно него
   свободный. Failure-ветка без изменений. Reload-skip-ветка (T-238) уже
   атомарна (state Loaded, folding из кэша) — не сломать.
2. **Одна э миссия narrowing на логическое изменение.** Устранить дубль
   «прямая установка `_narrowing` в reapplyNarrowing + коллектор сессии»:
   либо полагаться только на коллектор (session.setFocus уже эмитит states),
   либо только на прямую установку с дедупликацией коллектора по equality.
   Проверить `asOutlineNarrowing()`/`OutlineNarrowing` на equality (data
   class со списками — ок; если есть нестабильные поля — починить).
   JVM-тест: открытие с initialFocus даёт РОВНО 1 э миссию rows после
   Loaded (счётчик через collect/Turbine-паттерн существующих тестов);
   сужение/снятие — по 1 эмиссии на действие.
3. **Однократный начальный скролл.** `LaunchedEffect(rows,
   initialStartLine)` → скролл к initialStartLine ОДИН раз на вход экрана
   (remember-флаг применения, сброс при смене initialStartLine/path), не
   при каждой эмиссии rows (смена свёртки/фильтра не дёргает скролл).
   `LaunchedEffect(scrollTarget, rows)` (явные прыжки) — сохранить, но
   скролл только при НОВОМ scrollTarget (флаг), не при каждом rows-изменении.
4. **Замер и доказательство.** На эмуляторе: seed-фикстура с #+STARTUP:
   overview + agenda-строка (или прямой push Outline с initialFocus) →
   logcat: число пар narrow/flatten на открытие ДО/ПОСЛЕ (цель ≤2, идеал 1),
   отсутствие кадра «всё дерево развёрнуто» (скриншот первого кадра /
   visual sanity). Числа и трассировка — в этот файл.
5. **Регресс.** JVM: OutlineViewModelTest/OutlineViewModelBufferTest
   (порядок публикации не ломает кэш/пропуск reload), narrowing-тесты.
   Instrumented точечно: OutlineScreenTest (фокус/сужение/свёртка/скролл).
   Maestro точечно: `--only 00,30,35,36,99` (открытие/narrow/back/occur);
   правки флоу — только если сломаны, с трассировкой (R-TRACE).
6. **Docs.** Баннер S-012 «ред. M54 dogfood-3 (T-244): автофокус при
   открытии атомарен — первый кадр дерева финальный (сужение+STARTUP),
   без промежуточных развёрнутых состояний»; этот файл; STATE/BACKLOG/
   CHANGELOG — primary.

## Acceptance criteria

- AC-1: долгий тап в agenda → outline открывается ОДНИМ визуальным шагом:
  первый кадр — суженое поддерево со STARTUP-свёрткой; промежуточного
  «всё дерево развёрнуто» нет (logcat + visual).
- AC-2: на открытие с initialFocus — ≤2 эмиссий rows (цель 1); серии
  9–10 пар narrow/flatten устранены (замер до/после в task-файле).
- AC-3: смена свёртки/фильтра не пере-скроллит к initialStartLine; явные
  прыжки (поиск/ссылки/engine) скроллят однократно.
- AC-4: JVM/instrumented затронутых классов зелёные; Maestro
  00,30,35,36,99 точечно PASS; reload-skip/кэш буфера (T-238) не сломаны;
  visual sanity light+dark; деплой + dogfood владельца.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md (≤3 строк).
- «Круги: N; модель каждого круга» — в истории.
- Коммиты — Conventional Commits (исполняет primary после ревью).

## Необходимые тесты

- JVM: счётчик эмиссий rows (открытие с фокусом = 1; сужение/снятие/свёртка
  = по 1); порядок публикации (Loaded только после готовности
  narrowing/folding); equality narrowing-проекций; reload-skip не затронут.
- Instrumented (R-INSTR точечно): OutlineScreenTest — открытие с фокусом,
  свёртка не дёргает скролл, прыжок по ссылке/поиску.
- Maestro: `--only 00,30,35,36,99` (точечно, полный сьют НЕ гонять).
- Visual sanity light+dark: первый кадр открытия из agenda (сужение+свёртка).

## Команды проверки (быстрый режим)

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.outline.OutlineScreenTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,30,35,36,99 --keep-emulator
```

Эмулятор поднят (тёплый контур) — переиспользовать, не гасить.

## Риски

- Порядок публикации: reapplyNarrowing пишет в NarrowingSession (общий) —
  коллектор может эмитить _narrowing ДО _state=Loaded (rows пуст — безопасно);
  проверить, что фокус не теряется при гонке collector/load.
- Однократный скролл: флаг remember не должен ломать повторный вход в экран
  (новый composition — новый флаг) и scrollTarget-прыжки после reload.
- equality-фикс narrowing может задеть editor-проекцию (S-017) — тесты
  EditorViewModelBufferTest/OutlineViewModelBufferTest обязательны.

## Запреты

- BackRouting-приоритеты, save-pipeline, зеркало/индекс, пользовательские
  данные — не менять; семантику narrowing/STARTUP не менять (только порядок
  публикации и число эмиссий).
- Не коммитить; не останавливать демоны/эмулятор.
- В отчёте: `memory_pressure -Q` (free %).

## Зависимости

- От: T-238 (кэш/reload-skip), T-231 (STARTUP). На: закрытие M54.

## Оценка сложности

M (состояния VM/эмиссии/скролл — executor-pro, R-MODEL)

## Затронутые файлы

- `app/.../feature/outline/OutlineViewModel.kt` (+тесты)
- `app/.../feature/outline/OutlineScreen.kt` (скролл-эффекты, +тесты)
- `app/.../feature/outline/NarrowingSession.kt`/проекция (если equality)
- docs: баннер S-012, этот файл; STATE/BACKLOG/CHANGELOG — primary

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-23 | Создано (primary): dogfood владельца + диагноз по журналу (трёхкадровое открытие, серии эмиссий) |
| 2026-11-23 | Реализовано (executor-pro qwen4-max-preview): атомарная публикация Loaded, WhileSubscribed rows (устранён fan-out retained-VM), однократный скролл; замеры ДО/ПОСЛЕ на эмуляторе. Круги: 1; executor-pro qwen4-max-preview |

## Результат (круг 1, executor-pro qwen4-max-preview)

### Что сделано

1. **Атомарная публикация** (`OutlineViewModel.load()`): ветка `Loaded`
   вычисляет `refreshClockTotals()` → `reapplyNarrowing(document)` →
   revision-проба → `initialFolding(...)` → `_folding.value`, и ТОЛЬКО затем
   `_state.value = Loaded`. Пока `Loading`, `rows` пуст (экран показывает
   Loading) → первый кадр дерева сразу финальный (сужение + STARTUP).
   Failure-ветка и reload-skip-ветка (T-238) не тронуты.
2. **Одна эмиссия narrowing / устранение серий 9–10 пар.** Проверка equality:
   `OutlineNarrowing`/`OutlineFilter`/`OutlineFocus`/`FileNarrowing` — data
   class со стабильными полями, `asOutlineNarrowing()` структурно равен →
   `MutableStateFlow` уже дедуплицирует прямую установку и коллектор ВНУТРИ
   одной VM (диагноз primary «дубль прямая+коллектор» сам по себе no-op).
   Реальная причина серий — **fan-out на retained-VM**: outline-VM
   activity-scoped и НЕ очищаются при pop (подтверждено: 1 load на 2 открытия
   через drawer, reload-skip T-238 работает), а `rows` был `Eagerly` → каждая
   retained-VM файла пересчитывала всё дерево на каждое изменение сессии.
   Фикс: `rows` → `SharingStarted.WhileSubscribed()` (narrow/flatten только
   пока экран наблюдает rows; idle-буферы держат `_narrowing` синхронным
   коллектором, но не flatten-ят) + явный equality-guard в коллекторе
   (`if (_narrowing.value != projected)`). Семантика narrowing/STARTUP не
   менялась.
3. **Однократный скролл** (`OutlineScreen.kt`): оба scroll-эффекта вынесены из
   `OutlineContent` в stateless `OutlineScreen` (переживает reload
   Loaded→Loading→Loaded). `initialScrollApplied` (remember по
   relativePath+initialStartLine) — скролл к initialStartLine ОДИН раз на вход
   экрана; `appliedScrollTarget` (remember по relativePath) — явный прыжок
   только при НОВОМ target. Смена свёртки/фильтра/reload не дёргает скролл.
   Новый composition (повторный вход) сбрасывает флаги. Неиспользуемые
   параметры `initialStartLine`/`scrollTarget` убраны из `OutlineContent`.

### Замер эмиссий ДО/ПОСЛЕ (эмулятор emulator-5554, logcat AndromacsPerf/AndromacsEvent)

Фикстура `agenda.org` (`#+STARTUP: overview` + задачи на сегодня), открытие
из agenda долгим тапом (initialFocus). Плоский файл → STARTUP-свёртка пуста
(collapsed=0), поэтому «третий» кадр свёртки не даёт эмиссии; на вложенном
файле (home.org владельца) кадров 3. Fan-out воспроизведён в ОДНОМ процессе
(3 retained-VM + свежее 4-е открытие; Maestro `launchApp` между флоу
перезапускает процесс — отдельные флоу fan-out не дают).

| Сценарий | ДО (narrow/flatten пар) | ПОСЛЕ |
|---|---|---|
| Одиночное открытие (fresh process) | 2 (кадр1 «всё дерево», кадр2 «сужено развёрнуто»; startup ПОСЛЕ) | **1** (startup ДО, финальный кадр) |
| Fan-out, 4-е открытие при 3 retained-VM | 5 (кадр1+кадр2 + 3 idle fan-out) | **1** (fan-out устранён) |
| Fan-out всего (4 открытия + 3 back) | 20 narrow | 7 narrow (4 открытия×1 + 3 back×1) |

Прогрессия ДО по мере накопления retained-VM: открытие1=2, 2=3, 3=4, 4=5 пар
(кадр1+кадр2 + N idle). При ~9 retained-VM (home.org владельца) это и есть
«серии 9–10 пар». ПОСЛЕ каждое открытие = 1 пара независимо от числа VM.
Трассировки: `before_single.logcat`, `before_fanout2.logcat`,
`after_single.logcat`, `after_fanout2.logcat` (временная папка сессии);
последовательность ПОСЛЕ: `nav.outline → perf.outline.load → ui.outline.startup
→ perf.outline.narrow/flatten (1)`.

### Visual sanity (первый кадр открытия из agenda)

- light: `after_first_frame_light.png` — баннер «Фокус: Утренняя встреча» +
  один заголовок (TODO-фейс красный, заголовок синий), фон светлый, читаемо;
  промежуточного «всё дерево развёрнуто» нет.
- dark: `after_first_frame_dark.png` (эмулятор `cmd uimode night yes`) — фон
  тёмный, фейсы читаемы (TODO лососевый, SCHEDULED жёлтый), тот же финальный
  суженый кадр.

### Тесты (было/стало)

- JVM `:app:testDebugUnitTest`: база **810** → **814** (4 новых T-244 теста),
  0 failures / 0 errors / 0 skipped.
  - `OutlineViewModelTest` 80/0 (вкл. 4 новых: `open with initialFocus emits
    the final rows exactly once` = ровно 1 непустая эмиссия rows; `Loaded is
    published only after narrowing and folding are ready`; `each narrowing
    action emits the projection once` (focus/widen по 1); `an idle retained
    ViewModel does not recompute rows on a session change` = fan-out фикс).
  - `OutlineViewModelBufferTest` 8/0, `EditorViewModelBufferTest` 8/0
    (reload-skip/кэш T-238 и equality S-017 не задеты).
  - 9 существующих rows-тестов адаптированы под WhileSubscribed
    (`observeRows` helper — коллектор в backgroundScope, паттерн
    FolderSetupViewModelTest).
- Core JVM `:core:io:test :core:parser:test :core:editor:test :core:emacs:test`
  — BUILD SUCCESSFUL (core не менялся).
- Instrumented (R-INSTR точечно) `OutlineScreenTest`: **60/60**, 0 failed
  (фокус/сужение/свёртка/скролл, вкл. `initialStartLine_scrollsToHeadline`).
  Смежные классы, компонующие изменённый `OutlineScreen`
  (`FileDrawerTest`, `BufferDrawerFlowTest`, `OccurScreenTest`): **56/56**,
  0 failed.
- Maestro `--only 00,30,35,36,99 --keep-emulator`: **PASS=5 FAIL=0**; правки
  флоу НЕ потребовались (регресса нет).

### Команды проверки

```
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :app:testDebugUnitTest   # 814/0
JAVA_HOME=… ./gradlew :core:io:test :core:parser:test :core:editor:test :core:emacs:test   # SUCCESS
JAVA_HOME=… ANDROID_HOME=… ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.outline.OutlineScreenTest   # 60/0
JAVA_HOME=… ANDROID_HOME=… .maestro/run.sh --device emulator-5554 --only 00,30,35,36,99 --no-build --keep-emulator   # 5/0
```

### Самопроверка по AC

- **AC-1** (один визуальный шаг, первый кадр финальный): атомарная публикация
  (load(): Loaded последним); замер ПОСЛЕ startup ДО единственной пары
  narrow/flatten; скриншоты light+dark — суженый кадр без промежуточного
  развёрнутого. ✅
- **AC-2** (≤2 эмиссий, цель 1; серии 9–10 устранены): JVM-тест = ровно 1;
  эмулятор одиночное 2→1, fan-out 5→1 (прогрессия 2/3/4/5 → 1). ✅
- **AC-3** (свёртка/фильтр не пере-скроллят; прыжки однократно): remember-флаги
  в OutlineScreen; OutlineScreenTest 60/0 (скролл-тесты зелёные). ✅
- **AC-4** (JVM/instrumented зелёные, Maestro точечно PASS, T-238 не сломан,
  visual light+dark): 814/0, 60/0, 5/0, buffer 8/0+8/0, скриншоты. Деплой +
  dogfood владельца — за primary (после коммита). ✅ (до деплоя)

### Отклонения от задачи (с обоснованием)

1. Fix #2 контракта («устранить дубль прямая-установка+коллектор») буквально
   no-op (StateFlow уже дедуплицирует равные проекции). Реальная причина
   серий 9–10 — fan-out retained-VM при `Eagerly rows` (подтверждено замером
   и JVM-тестом). Реализован `WhileSubscribed()` + equality-guard коллектора —
   устраняет серии, семантику narrowing/STARTUP не меняет. Продакшн-потребитель
   rows один (`collectAsState` в OutlineRoute) — WhileSubscribed безопасен.
2. Scroll-эффекты вынесены из `OutlineContent` в stateless `OutlineScreen`
   (чтобы флаг переживал reload и сбрасывался на новом composition); убраны 2
   неиспользуемых параметра `OutlineContent`. В рамках AC-3.
3. CHANGELOG/STATE/BACKLOG — зона primary (по контракту задачи); обновлён
   только этот task-файл.

### План коммитов (Conventional Commits, исполняет primary; каждый зелёный)

1. `fix(outline): атомарная публикация Loaded и однократный скролл при открытии (T-244)`
   — OutlineViewModel.load() + OutlineScreen scroll-эффекты.
2. `perf(outline): rows WhileSubscribed — без fan-out пересчёта retained-буферов (T-244)`
   — rows sharing + equality-guard коллектора.
3. `test(outline): счётчики эмиссий/порядок публикации/fan-out + адаптация rows-тестов (T-244)`
   — OutlineViewModelTest.
4. `docs(outline): результат T-244 (замеры ДО/ПОСЛЕ, трассировки)` — task-файл.
   (Можно объединить 1+2 в один `fix(outline): атомарное открытие outline из agenda — один кадр (T-244)`.)

### Окружение

- `memory_pressure -Q`: free **59%** (до работ 57%). Эмулятор emulator-5554
  поднят (тёплый контур), НЕ гасился; Gradle/Kotlin-демоны НЕ останавливались.
- Артефакты замеров/скриншоты — во временной папке сессии (не в git).

## Деплой (deployer, 2026-11-23; строку реестра пишет primary)

- Сборка после коммита `5291698` (дерево чистое): `:app:assembleDebug` —
  BUILD SUCCESSFUL; release не собирался; GIT_COMMIT в APK подтверждён.
- APK: `andromacs-app-debug-arm64-v8a.apk`, **48 025 354 Б**, скопирован в
  `/Users/asriyanarthur/all/projects/2021-01-01 progs/`.
- sha256 (src == dst, проверено primary):
  `4f59e496f39cfec2f2d6dfa1cefb4c6ca22dcb4cc4c8ce381761bfffaea855b5`.
- Факты деплоя — [реестр](../history/deployments.md) (строка M54 dogfood-3).
- `memory_pressure -Q`: free 58%. Демоны/эмулятор не останавливались.
- **Ожидается dogfood владельца (AC-4) → закрытие M54 (AC-12 S-041).**
