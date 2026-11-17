# T-228: Быстрое меню левого свайпа — правая панель вместо bottom-sheet (dogfood M47)

- **ID:** T-228
- **Статус:** `done` (2026-11-17; **AC-13 подтверждён владельцем 2026-11-17**, M47 закрыт)
- **Milestone:** M47 (dogfood-фикс, паттерн T-222…T-224 для M46)
- **Связь со спецификацией:** S-038 (FR-G3/G4/G6 ред. T-228, AC-11 ред., §17)
- **Исполнитель:** executor-pro (M: навигация/состояние, единый диспетчер «Назад», многофайловая правка — R-MODEL)

## Контекст

Замечание владельца по dogfood M47: «почему при свайпе справа налево в
задачах открывается панель снизу? исправь чтобы справа открывалась».
T-227 сделал быстрое меню как `ModalBottomSheet` (`MxQuickMenuSheet`) —
оно выезжает снизу. Должно выезжать СПРАВА — один в один как панель
фильтров повестки (`RightDrawerHost` + `AgendaFilterPanel`, S-039 FR-C1/C5).

Текущее состояние (после T-227, коммит 89522de):
- `feature/agenda/RightDrawerHost.kt` — кастомный правый drawer: overlay-Box,
  scrim (тап закрывает, тег `agenda-filter-panel-scrim`), slide ~250 мс
  (`Animatable`), лист `min(320.dp, screenWidthDp−48.dp)` (тег
  `agenda-filter-panel`), `systemBarsPadding`. Теги ЗАШИТЫ.
- `feature/mx/MxQuickMenuSheet.kt` — ModalBottomSheet с пунктами
  `MxPaletteItem` (тег `outline-quick-menu`, пункты `outline-quick-item-<id>`).
- `OutlineScreen.kt` — `var quickMenuOpen by rememberSaveable` (локально),
  `MxQuickMenuSheet` через `runMxCommand`; горизонтальный детектор на корне
  Scaffold (ключ `onOpenDrawer`): влево → `quickMenuOpen = true` +
  `ui.mx.quick_open`, вправо → `onOpenDrawer?.invoke()`.
- `AppRoot.kt` — `filterPanelOpen` hoisted (строки ~140–164):
  `openDrawer` закрывает правую панель, `openFilterPanel` закрывает левый
  drawer; `BackSignals(filterPanelOpen=…, drawerOpen=…, …)` →
  `NavigationBackHandler`.
- `ui/navigation/BackRouting.kt` — чистый приоритет: `CloseFilterPanel` →
  `CloseDrawer` → `HandledByScreen` → `Pop` → `ExitApp`; JVM-матрица
  `BackRoutingTest`.
- `ui/navigation/BackDispatcher.kt` — `NavigationBackHandler(navState,
  signals, onCloseDrawer, onHandledByScreen, onPop, onCloseFilterPanel={})`.
- `OutlineScreenTest` — тесты жестов T-227 (`leftSwipe_opensQuickMenu_…`,
  `rightSwipe_opensTheFileDrawer`, `rowTap_stillOpensRowMenu_…` — там
  `Espresso.pressBack()` закрывает sheet); прецедент обёртки
  `NavigationBackHandler` + `OutlineRoute` — строки ~500–575.
- `.maestro/39c_mx_gestures.yaml` — шаг 3: левый свайп → меню → тап пункта.

## Описание работы

1. **`RightDrawerHost` → `ui/navigation/RightDrawerHost.kt`** (package
   `com.example.andromacs.ui.navigation`, рядом с `DrawerHost`): перенос без
   изменения механики; теги параметризовать:
   `scrimTag: String = "agenda-filter-panel-scrim"`,
   `panelTag: String = "agenda-filter-panel"` (дефолты сохраняют agenda-теги —
   `AgendaScreenTest` не правится). Импорт в `AgendaScreen` обновить.
2. **`BackRouting`**: новый сигнал `outlineQuickPanelOpen: Boolean = false`
   и исход `BackOutcome.CloseQuickPanel`; приоритет — СРАЗУ после
   `CloseFilterPanel`, до `CloseDrawer` (панели разных экранов, одновременно
   не открыты). KDoc-матрицу обновить. **`BackDispatcher`**: параметр
   `onCloseQuickPanel: () -> Unit = {}` + ветка `CloseQuickPanel`.
3. **`AppRoot`**: `var quickPanelOpen by rememberSaveable { mutableStateOf(false) }`;
   `openQuickPanel` = `ui.mx.quick_open` НЕ дублировать (жест уже пишет) —
   только `quickPanelOpen = true` + закрыть левый drawer если открыт;
   `closeQuickPanel` = `AppLog.event("ui.outline.quick_panel.close")` +
   `quickPanelOpen = false`. `openDrawer` дополнительно закрывает
   `quickPanelOpen` (взаимное исключение, паттерн `filterPanelOpen`).
   `BackSignals(outlineQuickPanelOpen = quickPanelOpen && top is Screen.Outline)`;
   `NavigationBackHandler(onCloseQuickPanel = closeQuickPanel)`.
   `OutlineRoute` получает `quickPanelOpen`, `onOpenQuickPanel`,
   `onCloseQuickPanel` (новые параметры роута и экрана, дефолты
   `false`/`{}`/`{}` — прямые вызовы/тесты не ломаются).
4. **`OutlineScreen`**: убрать локальный `quickMenuOpen` и `MxQuickMenuSheet`;
   корень — `Box(fillMaxSize) { Scaffold(…); RightDrawerHost(open =
   quickPanelOpen, onClose = onCloseQuickPanel, scrimTag =
   "outline-quick-panel-scrim", panelTag = "outline-quick-panel") {
   MxQuickPanel(…) } }` (паттерн AgendaScreen: overlay поверх контента).
   Горизонтальный детектор (ключ `quickPanelOpen`, как agenda по
   `filterPanelOpen`): влево → `if (!quickPanelOpen) onOpenQuickPanel()`
   (+ существующий `ui.mx.quick_open`); вправо →
   `if (quickPanelOpen) onCloseQuickPanel() else onOpenDrawer?.invoke()`.
   Пункт меню: `onCloseQuickPanel()` + `runMxCommand(command)` (FILE-ветка
   `isearch-forward` → find-панель, сброс pending, `ui.mx.command`).
5. **`MxQuickMenuSheet.kt` удалить → `MxQuickPanel.kt`** (dumb-содержимое
   правой панели, паттерн `AgendaFilterPanel`): `Column(fillMaxSize,
   verticalScroll, padding 16.dp, spacedBy 12.dp)` { шапка `Row`:
   `Text(mx_quick_panel_title, titleMedium, weight 1f)` + `IconButton` «✕»
   (`outline-quick-panel-close`, contentDescription `mx_quick_panel_close`);
   пункты `MxPaletteItem(testTag = "outline-quick-item-<id>")` }.
6. **Строки**: `mx_quick_panel_title` = «Команды», `mx_quick_panel_close` =
   «Закрыть меню».
7. **Тесты/флоу** — ниже. Поведение agenda НЕ меняется (теги-дефолты,
   `AgendaScreenTest` прогоняется как регресс без правок).

## Acceptance criteria

- AC-1: левый свайп на outline открывает панель СПРАВА (`outline-quick-panel`
  видим, её левый край правее центра экрана; slide-анимация), scrim
  (`outline-quick-panel-scrim`) затемняет контент и закрывает тапом; «✕»
  (`outline-quick-panel-close`) закрывает; заголовок «Команды».
- AC-2: тап `outline-quick-item-isearch-forward` закрывает панель и открывает
  панель «Найти» внизу; `runMxCommand`/pending/журнал без изменений.
- AC-3: «Назад» при открытой панели закрывает её ПЕРВОЙ (до pending/narrowing
  и выхода) — `BackOutcome.CloseQuickPanel`; правый свайп при открытой панели
  закрывает её (drawer не открывается); открытие левого drawer закрывает
  панель и наоборот.
- AC-4: agenda без регресса (теги `agenda-filter-panel*` сохранены,
  существующие тесты зелёные без правок семантики).
- AC-5: JVM (`BackRoutingTest` + новые, `:app:testDebugUnitTest`), instrumented
  затронутых классов, Maestro `--only 00,39c` (+38 по желанию), visual sanity
  light+dark — зелёные; сборка не сломана.

## Необходимые тесты

- **JVM `BackRoutingTest`**: `outlineQuickPanelOpen` приоритетнее
  drawer/narrowing/pop/exit (матрица «всё открыто»); закрыта — обычный
  приоритет; на корне outline закрывает панель, не выходит.
- **Instrumented `OutlineScreenTest`** (правки тестов T-227):
  - `leftSwipe_…`: панель `outline-quick-panel` displayed + позиция справа
    (`boundsInRoot.left > centerX` экрана); тап пункта → find-панель +
    панель закрыта;
  - новый: тап scrim закрывает панель; «✕» закрывает;
  - `rightSwipe_…`: при закрытой панели — drawer; при открытой — панель
    закрыта, drawer НЕ вызван;
  - `rowTap_stillOpensRowMenu_…`: вместо `Espresso.pressBack()` на sheet —
    обёртка `NavigationBackHandler` (прецедент строк ~500–575) с
    `BackSignals(outlineQuickPanelOpen = …)` + `onCloseQuickPanel` —
    «Назад» закрывает панель, затем тап строки открывает меню строки;
  - новый: «Назад» с открытой панелью И активным narrowing — сначала панель
    (guard/narrowing не тронут), второй «Назад» — narrowing.
- **`AgendaScreenTest`**: без правок (регресс).
- **Maestro `39c_mx_gestures.yaml`**: шаг 3 — после левого свайпа видны
  «Команды» и `isearch-forward` (панель справа); тап пункта → find-панель;
  трассировку обновить (R-TRACE: «панель справа», scrim). Остальные шаги
  без изменений. 39a/39b не трогать.

## Проверки (команды исполнителя)

```bash
# JAVA_HOME=/opt/homebrew/opt/openjdk@17, ANDROID_HOME=$HOME/Library/Android/sdk
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.outline.OutlineScreenTest,com.example.andromacs.feature.agenda.AgendaScreenTest
# Visual sanity (ДО отчёта): APK на эмулятор; скриншоты light+dark outline с
# открытой правой панелью (+ scrim/закрытие); uiautomator dump — панель справа,
# ниже статус-бара; «Назад» закрывает панель. Пути скриншотов + memory_pressure -Q.
.maestro/run.sh --device emulator-5554 --only 00,39c --no-build --keep-emulator
```

НЕ запускать: полный check.sh/сьют/Maestro/check-90/перф/lint (быстрый режим).

## Риски

- Перенос `RightDrawerHost` сломает agenda-импорт/теги → дефолты тегов +
  прогон `AgendaScreenTest` как регресс.
- Детектор под overlay: scrim консюмит тапы, но не горизонталь — правый свайп
  по scrim закрывает панель (как agenda); проверить instrumented.
- `quickPanelOpen` переживает навигацию (hoisted) → сигнал скоуплен
  `top is Screen.Outline`, чужие экраны не перехватываются.

## Зависимости

- От: T-227 (M47), S-039 (RightDrawerHost/FR-C5), S-026 (единый диспетчер).

## Оценка сложности

M (навигация/состояние + ~9 файлов, быстрый цикл).

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/agenda/RightDrawerHost.kt`
  (перенос в `ui/navigation/RightDrawerHost.kt`, теги-параметры)
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt` (импорт)
- `app/src/main/java/com/example/andromacs/ui/navigation/BackRouting.kt`,
  `BackDispatcher.kt`
- `app/src/main/java/com/example/andromacs/ui/AppRoot.kt`
- `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/mx/MxQuickMenuSheet.kt`
  (удалить) → `MxQuickPanel.kt` (новый)
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/com/example/andromacs/ui/navigation/BackRoutingTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/outline/OutlineScreenTest.kt`
- `.maestro/39c_mx_gestures.yaml`
- Запрещено: `EditorScreen.kt`, `:core:*`, `DrawerHost.kt`, `AgendaFilterPanel.kt`,
  `AgendaScreenTest.kt`, фикстуры, `run.sh`, docs/ (docs — primary).

## Запреты

- Не коммитить; не менять семантику agenda-жестов/панели фильтров; не трогать
  палитру свайпа вверх (остаётся bottom-sheet); не логировать запросы;
- Не останавливать демоны/эмулятор (тёплый контур); `--keep-emulator`;
- Не запускать полный гейт (быстрый режим).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-17 | Создано (dogfood-замечание владельца: меню должно открываться справа) |
| 2026-11-17 | Реализовано (executor-pro qwen4-max-preview). Проверки: `:app:testDebugUnitTest` 548/0 (BackRoutingTest 40, +8: матрица «всё открыто», корень outline, приоритеты); `:app:assembleDebug` PASS; R-INSTR OutlineScreenTest 43/43 (+4 новых) + AgendaScreenTest 51/51 БЕЗ правок (регресс); Maestro `--only 00,39c` 2/2. Visual sanity: `T/opencode/t228-sanity/` (панель light+dark, scrim, find, dump'ы 01–06): лист справа (x≈240…1080 на 1080×2400), ниже статус-бара, «Назад» закрыл первой, панель пережила light→dark (hoisted saveable). Отклонения (обоснованы): (1) позиционный ассерт контракта `left > centerX` геометрически несовместим с шириной min(320 dp, экран−48 dp) — заменён якорем правого края + не-полная-ширина + старт сверху (интент AC сохранён; ошибка контракта primary); (2) `openQuickPanel` читает `drawerState.targetValue` в момент вызова (защита от устаревшего захвата, дисциплина T-214). В круге 1 — одно падение instrumented → фикс в том же круге → точечный
перезапуск OutlineScreenTest (R-RERUN); root-cause по отчёту исполнителя —
позиционный ассерт из п.1 (несовместим с механикой agenda), иных расхождений
не заявлено. Ревью primary: diff по контракту (523 строки OutlineScreen — реиндентация обёртки Box, `-w` = 60/27), dark-скриншот проверен. Круги: 2 (1 — executor-pro реализация; 2 — executor flash: trailing newline в MxQuickPanel.kt по ревью + compileDebugKotlin PASS; не проваленный круг). Память free 73→72%, тёплый контур сохранён. Деплой — реестр |