# T-231: #+STARTUP — начальная свёртка outline (S-040)

- **ID:** T-231
- **Статус:** `done`
- **Milestone:** M49
- **Связь со спецификацией:** S-040 (FR-1…FR-6, AC-1…AC-4, TC-1…TC-5)
- **Исполнитель:** executor-pro (M/L: core+VM+тесты+фикстуры/флоу; R-MODEL)

## Контекст

Приложение игнорирует `#+STARTUP:` (наблюдение T-230): файлы владельца и
фикстуры с `overview` открываются развёрнутыми. Спека S-040 принята
запросом владельца 2026-11-21. Механика: чистый разбор директивы
(`:core:parser`, паттерн `OrgTodoKeywords` в `OrgParseConfig.kt`) + чистый
маппинг в `FoldingState` + применение в `OutlineViewModel.load()` с
reveal цели (фокус/скролл) и expandAll при активном sparse-фильтре.
UI outline не меняется (folding уже приходит из VM). Существующая
семантика: folding сбрасывается при КАЖДОЙ (ре)загрузке (OQ-006) — STARTUP
переигрывается каждый load, персистентности нет.

Текущий код (ориентиры):
- `OutlineViewModel.load()` (~222–262): `_folding.value = FoldingState()`
  в начале; после `Loaded` — `refreshClockTotals()` + `reapplyNarrowing(document)`.
- `reapplyNarrowing` (~274–303): фокус из `initialStartLine`/сессии;
  `resolveFocus(document.roots, anchor)` — чистая функция core.
- `setFilter` (~571–573): `narrowingSession.setFilter(relativePath, filter)`.
- `FoldingState` (core/parser/FoldingState.kt): `collapsed: Set<FoldingKey>`,
  `collapseAll(document)` (все родители), `expandAll()`, `toggle`.
- `OrgTodoKeywords` (core/parser/OrgParseConfig.kt): паттерн разбора
  директив — regex `^\s*#\+(?:TODO|…):(.*)$` IGNORE_CASE, `fromLine`/
  `fromLines`/`effectiveSet(text, …)`.
- JVM-тесты VM: `OutlineViewModelTest` — `FakeOutlineRepository(loaded(document))`,
  `loaded()` несёт `rawText`; helper `viewModel(repo, ioDispatcher=…)`.
- Instrumented: `OutlineScreenTest` — `OutlineRoute(relativePath, repository=
  FakeOutlineRepository(document, documentRaw), narrowingSession, backGuard, …)`
  (паттерн ~560–586); `LoadedOutline()` helper.

## Описание работы

1. **`core/parser/src/main/java/com/example/andromacs/core/parser/OrgStartup.kt`**
   (новый, паттерн OrgTodoKeywords):
   - тип видимости: `sealed interface StartupVisibility` —
     `Overview`, `Content`, `ShowAll` (showall+showeverything),
     `ShowLevels(val levels: Int)` (2…5);
   - `fun fromLine(line: String): StartupVisibility?` — regex
     `^\s*#\+STARTUP:(.*)$` IGNORE_CASE; токены по whitespace; последний
     токен видимости строки выигрывает; неизвестные игнорируются;
     не-директива/нет токена видимости → null;
   - `fun fromText(text: String): StartupVisibility?` — проход по
     `text.lineSequence()`, последний непустой результат `fromLine`
     выигрывает (порядок файла).
   - KDoc: S-040 FR-1, T-231; Emacs-семантика (последний токен, неизвестные
     игнорируются, content без скрытия тела — §3 спеки).

2. **`core/parser/src/main/java/com/example/andromacs/core/parser/StartupFolding.kt`**
   (новый): `object StartupFolding { fun initial(document: OrgDocument,
   visibility: StartupVisibility?): FoldingState }` — null/Content/ShowAll →
   `FoldingState()`; Overview → `FoldingState().collapseAll(document)`;
   ShowLevels(n) → свёрнуты все родители с `level >= n` (обход дерева,
   ключи `FoldingKey.of`; листья не сворачивать). Чистая, без аллокаций
   сверх множества ключей.

3. **JVM-тесты core** (новые `OrgStartupTest.kt`, `StartupFoldingTest.kt`
   в `core/parser/src/test/...`): TC-1 (≥8) и TC-2 (≥5) спеки.

4. **`OutlineViewModel.kt`**:
   - в `load()` после `reapplyNarrowing(result.document)` (ветка Loaded):
     `_folding.value = initialFolding(result.document, result.rawText)`;
   - private fun `initialFolding(document, rawText)`: если
     `_narrowing.value.filter.isActive` → `FoldingState()`; иначе
     `StartupFolding.initial(document, OrgStartup.fromText(rawText))` +
     reveal: цель = `_narrowing.value.focus?.let { resolveFocus(document.roots, it) }`
     ?: `initialStartLine?.let { findHeadline(document.roots, it) }`;
     если цель найдена — удалить из collapsed ключи СТРОГИХ предков
     (найди путь `findPath(roots, startLine): List<Headline>?`, предки =
     все кроме последнего; сама цель НЕ разворачивается);
   - журнал после вычисления: `AppLog.event("ui.outline.startup",
     attributes = mapOf("visibility" to <overview|content|showall|showlevels-N|none>,
     "collapsed" to <размер collapsed>))` (строки/запросы не логируются);
   - `setFilter`: после `narrowingSession.setFilter(...)` — если
     `filter.isActive` → `_folding.value = FoldingState()` (FR-4);
   - KDoc/комментарии: S-040 FR-3/FR-4/FR-5, T-231; семантика сброса при
     каждой загрузке сохраняется.

5. **JVM-тесты VM** (`OutlineViewModelTest.kt`, дополнить): TC-3 (≥6) —
   overview → свёрнут; без директивы → пусто; reload переигрывает;
   initialStartLine глубокого ребёнка → предки развёрнуты, цель свёрнута;
   initialFocus=false → предки цели скролла развёрнуты; активный фильтр
   при загрузке → развёрнуто; setFilter(активный) → развёрнуто. rawText
   фейкового результата варьируется (helper `loaded()` сейчас фиксирует
   rawText — добавь вариант с параметром).

6. **Instrumented** (`OutlineScreenTest.kt`, 1–2 теста, TC-4):
   `OutlineRoute` + `FakeOutlineRepository(document, rawText)` где rawText
   начинается с `#+STARTUP: overview` (документ TestDocuments/parseDocument
   с вложенностью) → после load дети скрыты (`assertDoesNotExist` по
   дочерней строке), родитель видим; тап `outline-mx-fab` → палитра
   открывается (регресс T-230). Существующие тесты не ломать (их rawText
   без STARTUP).

7. **Фикстуры Maestro**:
   - `.maestro/fixtures/demo.org`: удалить строку `#+STARTUP: overview`
     (механика-флоу 30–50 требуют развёрнутого дерева; поведение demo.org
     в рантайме НЕ меняется — он и так открывался развёрнутым);
   - новые `.maestro/fixtures/startup-overview.org` (`#+STARTUP: overview`,
     2–3 верхних заголовка с детьми/внуками, тела строк) и
     `.maestro/fixtures/startup-levels.org` (`#+STARTUP: show2levels`,
     дерево уровней 1–3); структура простая, тексты русские (как demo.org);
   - `.maestro/30b_startup_overview.yaml` (новый, TC-5, трассировка
     R-TRACE комментариями после каждого шага): launchApp → «Agenda: …» →
     ☰ → scrollUntilVisible startup-overview.org → тап → верхний заголовок
     видим, ребёнок НЕ видим → тап FAB «M-x» → «развернуть» →
     org-show-suball → ребёнок видим → back → ☰ → startup-levels.org →
     заголовок уровня 2 видим, уровня 3 НЕ видим. Паттерн открытия файла —
     как в 39a (drawer, scrollUntilVisible).
   - `.maestro/39a_mx_palette.yaml`: комментарий шага 1 про «#+STARTUP:
     overview в фикстуре» привести к реальности (фикстура без STARTUP,
     дерево развёрнуто; show-suball — страховка порядка); шапку — ред.
     T-231; шаги НЕ менять.
   - Комментарии «файлов .org теперь 9» в 00/37/39a/39b/39c (где есть) →
     11 (две новые фикстуры); шаги scrollUntilVisible не менять.

## Acceptance criteria

- AC-1: TC-1/TC-2 зелёные; обзор/уровни/развёрнуто/последний-токен по спеке.
- AC-2: TC-3 зелёные (reveal цели, фильтр, reload); TC-4 зелёный.
- AC-3: `:core:parser:test` + `:app:testDebugUnitTest` зелёные; R-INSTR
  `OutlineScreenTest` зелёный; visual sanity выполнен; флоу обновлены
  (сьют НЕ гонять — tester точечно после ревью).
- AC-4: grep-чистота: `OrgStartup`/`StartupFolding` используются VM;
  `FoldingState`/`OutlineTree`/UI не изменены семантически.

## Проверки (executor, ДО отчёта)

Окружение: `JAVA_HOME=/opt/homebrew/opt/openjdk@17`,
`ANDROID_HOME="$HOME/Library/Android/sdk"`.

1. `./gradlew :core:parser:test :app:testDebugUnitTest`.
2. R-INSTR: `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.outline.OutlineScreenTest`
   (эмулятор уже запущен — тёплый контур; не гасить).
3. Visual sanity (быстрый режим §2): `:app:assembleDebug` + установка;
   новые фикстуры запушить в seed-папку эмулятора (путь — `seed_device()`
   в `.maestro/run.sh`, туда же обновлённый demo.org); скриншоты light+dark:
   startup-overview.org (свёрнутое дерево, FAB на месте), раскрытие через
   M-x, demo.org (развёрнутое, регресс); прочитать скриншоты;
   `uiautomator dump` — FAB ниже статус-бара/выше gesture-бара (регресс
   T-230). Тап FAB открывает палитру.
4. `memory_pressure -Q` (free %) в отчёт.

НЕ запускать: полный connected/Maestro-сьют, lint/check-90/perf,
assembleRelease. Точечный Maestro (00,30,30b,35,39a,40,80) — tester.

## Запреты

- Не коммитить; не править `docs/` (зона primary).
- Не менять семантику `FoldingState`/`OutlineTree`/`OutlineNarrowing`,
  UI `OutlineScreen`/`AgendaScreen`, палитру/реестр M-x, навигацию,
  диспетчер «Назад», hoisted-состояние, agenda-секции, редактор.
- Не менять шаги существующих флоу (только комментарии/фикстура demo.org);
  флоу 40/80 НЕ править (они работают со свёрнутым деревом/reveal).
- Не останавливать демоны/эмулятор (тёплый контур).

## Риски

- Флоу 30–50 сломаются, если demo.org останется с STARTUP → строка удаляется
  (рантайм-поведение demo.org не меняется, он и так открывался развёрнутым).
- Цель скролла скрыта свёрнутым предком → reveal строгих предков (FR-3),
  проверяется TC-3 и флоу 80 (tester).
- Sparse-фильтр прячет совпадения под свёрнутыми родителями → expandAll
  при активном фильтре (FR-3/FR-4).
- Производительность home.org (~10 800 строк) → разбор O(строк) один раз
  за load; perf-гейт не в быстром режиме, флоу 40 у tester'а.

## Зависимости

- От: S-040 (accepted), T-230 (наблюдение + FAB). На: деплой deployer,
  точечный Maestro tester, dogfood владельца (AC-4).
- R-DEBT: M48 (AC-17) не подтверждён — M49 независим (folding, не палитра),
  старт разрешён; долг станет 2/2.

## Оценка сложности

M (≈13 файлов: 2 core main + 2 core test + VM + VM test + instrumented +
3 фикстуры + 1 новый флоу + комментарии 4–5 флоу; ≈2–3 ч).

## Затронутые файлы

- `core/parser/src/main/java/com/example/andromacs/core/parser/OrgStartup.kt` (новый)
- `core/parser/src/main/java/com/example/andromacs/core/parser/StartupFolding.kt` (новый)
- `core/parser/src/test/java/com/example/andromacs/core/parser/OrgStartupTest.kt` (новый)
- `core/parser/src/test/java/com/example/andromacs/core/parser/StartupFoldingTest.kt` (новый)
- `app/src/main/java/com/example/andromacs/feature/outline/OutlineViewModel.kt`
- `app/src/test/java/com/example/andromacs/feature/outline/OutlineViewModelTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/outline/OutlineScreenTest.kt`
- `.maestro/fixtures/demo.org`, `.maestro/fixtures/startup-overview.org` (новый),
  `.maestro/fixtures/startup-levels.org` (новый)
- `.maestro/30b_startup_overview.yaml` (новый), `.maestro/39a_mx_palette.yaml`,
  `.maestro/00_setup_folder.yaml`, `.maestro/37_drawer_search.yaml`,
  `.maestro/39b_mx_schedule.yaml`, `.maestro/39c_mx_gestures.yaml` (комментарии)

## Самопроверка по AC (executor-pro, 2026-11-21)

- [x] AC-1: TC-1 `OrgStartupTest` 13 тестов, TC-2 `StartupFoldingTest` 8 —
  `:core:parser:test` 350/0 (было 329). Последний токен/регистр имени/
  неизвестные токены/show6levels — по спеке; overview/show2levels подтверждены
  на эмуляторе (скриншоты 01, 08).
- [x] AC-2: TC-3 — 10 новых тестов в `OutlineViewModelTest` (64 всего):
  reveal строгих предков (фокус и скролл), фильтр при загрузке, setFilter,
  reload, журнал; TC-4 — 2 новых instrumented-теста. `:app:testDebugUnitTest`
  558/0 (было 548); R-INSTR `OutlineScreenTest` 44/0 (было 42).
- [x] AC-3: JVM+R-INSTR зелёные (команды ниже); visual sanity light+dark
  выполнен (8 скриншотов прочитаны); флоу 30b создан, 39a/00/37/39b/39c —
  только комментарии (diff проверен: шагов не менялось); сьют НЕ гонялся
  (точечный 00,30,30b,35,39a,40,80 — tester после ревью).
- [x] AC-4 (частично, до dogfood): grep — `OrgStartup.fromText`/
  `StartupFolding.initial` используются в `OutlineViewModel.initialFolding`;
  `FoldingState.kt`/`OutlineTree`/`OutlineScreen`/`AgendaScreen`/палитра/
  навигация не тронуты (git status). Деплой+dogfood владельца — за primary/
  deployer (вне скоупа executor).

Проверки (факт):
1. `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME=… ./gradlew
   :core:parser:test :app:testDebugUnitTest` — BUILD SUCCESSFUL, 350/0 + 558/0.
2. R-INSTR `:app:connectedDebugAndroidTest -P…class=…OutlineScreenTest` —
   44 теста, 0 failures, 0 skipped (новые: startupOverview_hidesChildrenAndKeepsTheMxFab,
   startupOverview_showSuballThroughThePaletteExpandsTheTree).
3. Visual sanity: `:app:assembleDebug` + `adb install -r`; фикстуры запушены в
   `/sdcard/Documents/org-e2e`; после connected SAF-grant стёрт (testing-flaky
   п.14) — папка перевыбрана через пикер adb-тапами. Скриншоты (прочитаны):
   `/private/var/folders/ff/wygk2lmj7_j30q0d0l4qbd6w0000gn/T/opencode/t231-visual/`
   01-light-startup-overview-collapsed, 02-light-palette-open,
   03-light-startup-overview-expanded, 04-light-demo-expanded,
   05-dark-startup-overview-collapsed, 06-dark-startup-overview-expanded,
   07-dark-demo-expanded, 08-light-startup-levels. FAB bounds
   [891,2148][1038,2295] (1080x2400): ниже статус-бара (136), выше
   gesture-бара (2337), правый отступ 42 px = 16 dp; тап открывает палитру;
   M-x → org-show-suball разворачивает; demo.org развёрнут (регресс).
4. `memory_pressure -Q`: free 79% до / 73% после.

Отклонения: (1) кириллический запрос «развернуть» в visual sanity набрать
нельзя (`adb input text` — только ASCII, ADB-IME/clipboard на AVD нет) —
скриншоты раскрытия сделаны латинским fuzzy-запросом `show-suball` (тот же
путь палитра→org-show-suball); алиас «развернуть» проверен instrumented
TC-4 (`performTextInput("развернуть")`, зелёный) и зашит во флоу 30b.
(2) Журнал `ui.outline.startup` пишется в обеих ветках (фильтр активен и
обычная): visibility — директива файла, collapsed — итоговый счётчик.
(3) Счётчик «9» в комментариях прочих флоу (30/30a/35/36/38/39/50/70) не
трогал — контракт ограничил правку 00/37/39a/39b/39c.

## Закрытие (primary, 2026-11-21)

- Ревью принято (R-REVIEW): код/тесты/фикстуры/флоу по контракту; правки
  существующих флоу — только комментарии (diff проверен); отклонения
  executor'а обоснованы. Коммит `0eaf117`.
- Деплой — [реестр](../history/deployments.md) (sha256 полный:
  `3165b01a198ecc3a301732d50fec4d1ff1591892700ad2572dda9ca014205560`).
- Точечный Maestro (tester): `--only 00,30,30b,35,39a,40,80` —
  **PASS=7/FAIL=0** (повторный прогон `.maestro/out/20261121-135346`;
  00 — 29 с, 30 — 21 с, 30b — 37 с, 35 — 36 с, 39a — 78 с, 40 — 37 с,
  80 — 37 с). Первый прогон (0/7) — средовая гонка: commit `install -r`
  завершился после `launchApp` и убил приложение посреди SAF-выбора
  (не код T-231); случай внесён в testing-flaky.md п.15.
- Перф в норме: `perf.outline.load` 63 мс, `perf.agenda.query` 159 мс
  (прогон 40, home.org с overview).
- **AC-4 подтверждён владельцем 2026-11-22** («принимаю»): home.org
  открывается согласно своему STARTUP, фокус/скролл из повестки видимы.
  M49 закрыт и перенесён в [архив](../history/milestones/M49.md).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-21 | Создано (primary): запрос владельца, спека S-040, контракт executor-pro |
| 2026-11-21 | Реализовано: core OrgStartup/StartupFolding + тесты, VM initialFolding/reveal/setFilter + журнал, instrumented TC-4, фикстуры/флоу 30b + комментарии. Круги: 1; executor-pro qwen4-max-preview |
| 2026-11-21 | Закрыто primary: ревью принято, коммит `0eaf117`, деплой (реестр), точечный Maestro 7/7 (первый прогон — средовая гонка install, testing-flaky п.15); AC-4 — dogfood владельца ожидается |
| 2026-11-22 | AC-4 подтверждён владельцем («принимаю»); M49 закрыт, архив M49.md |
