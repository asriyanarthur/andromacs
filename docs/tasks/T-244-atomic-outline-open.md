# T-244: Атомарное открытие outline из agenda — один кадр вместо трёх (M54)

- **ID:** T-244
- **Статус:** `in-progress`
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
