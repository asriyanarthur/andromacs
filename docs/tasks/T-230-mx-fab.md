# T-230: M-x — плавающая кнопка (FAB) вместо полосы-ручки «⌃»

- **ID:** T-230
- **Статус:** `done`
- **Milestone:** M48
- **Связь со спецификацией:** S-038 (ред. 2026-11-20: FR-M1/M2, FR-F1,
  FR-G1/G2, §7/§8, AC-14…AC-17, TC-5/TC-8)
- **Исполнитель:** executor-pro (M: Compose UI + тесты + флоу, >3 файлов;
  R-MODEL)

## Контекст

Решение владельца 2026-11-20: «замени выезжающую снизу панель по кнопке (^)
на стандартную кнопку в правом нижнем углу поверх всего. пусть она запускает
открытие меню M-x». Сейчас внизу outline/agenda — полоса-ручка `MxHandle`
(28 dp, глиф «⌃», свайп вверх/тап открывает палитру `MxPaletteSheet`,
ред. M47/T-227). Полосу заменяем стандартной Material3 FAB «M-x» — overlay
в правом нижнем углу ОБЛАСТИ КОНТЕНТА (не всего экрана: кнопка не должна
перекрывать modeline agenda и панель «Найти» outline). Тап открывает палитру.
Палитра (sheet на всю высоту, T-229), реестр команд, pending-режим,
горизонтальные жесты, правая панель, диспетчер «Назад», AppRoot — НЕ меняются.

## Описание работы

1. **`feature/mx/MxHandle.kt` удалить; создать `feature/mx/MxFab.kt`**
   (тот же пакет):
   ```kotlin
   @Composable
   fun MxFab(onOpen: () -> Unit, testTag: String, modifier: Modifier = Modifier)
   ```
   — стандартный `androidx.compose.material3.FloatingActionButton`
   (дефолтные размер 56 dp и цвета `primaryContainer`/`onPrimaryContainer`),
   контент — `Text(stringResource(R.string.mx_prefix))` («M-x»), стиль
   `MaterialTheme.typography.labelLarge.copy(fontFamily = AppMono)`
   (`com.example.andromacs.ui.theme.AppMono`). На modifier —
   `.semantics { contentDescription = stringResource(R.string.mx_fab_description) }`
   и `.testTag(testTag)` (паттерн MxHandle). Никаких жестовых детекторов.
   KDoc: S-038 FR-M1 ред. 2026-11-20, T-230; заменяет MxHandle (ред. M47).

2. **`OutlineScreen.kt`**:
   - импорт `MxHandle` → `MxFab`;
   - удалить блок `MxHandle` в конце Column (комментарий «S-038 FR-M1
     (ред. M47, T-227)…» + `if (state is OutlineState.Loaded && rows.isNotEmpty())`,
     сейчас ~строки 906–921);
   - Box области контента `Box(modifier = Modifier.weight(1f))` (внутри
     Scaffold content, ~строка 871) → `Box(modifier = Modifier.weight(1f).fillMaxWidth())`;
     ПОСЛЕ `when (state) { … }` внутри этого Box добавить:
     ```kotlin
     // S-038 FR-M1 (ред. 2026-11-20, T-230): FAB — overlay в правом нижнем
     // углу области контента; панель «Найти» (под этой областью) не перекрывает.
     if (state is OutlineState.Loaded && rows.isNotEmpty()) {
         MxFab(
             testTag = "outline-mx-fab",
             onOpen = {
                 mxSheetOpen = true
                 AppLog.event("ui.mx.open", attributes = mapOf("screen" to "outline"))
             },
             modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
         )
     }
     ```
   - комментарий у `OutlineFindPanel` (~1133–1135, «the element right above
     the M-x strip now») привести к новой реальности: панель — самый низ
     контента, кнопка M-x — overlay в области списка (FR-F1 ред. 2026-11-20).

3. **`AgendaScreen.kt`**:
   - импорт `MxHandle` → `MxFab`;
   - удалить блок `MxHandle` под `AgendaModeline` (комментарий «S-038 FR-G2
     (ред. M47, T-227)…», ~строки 392–404);
   - Box области контента `Box(modifier = Modifier.weight(1f))` (~строка 299)
     → `Box(modifier = Modifier.weight(1f).fillMaxWidth())`; ПОСЛЕ
     `when { … }` внутри этого Box добавить MxFab БЕЗ условия (видна во всех
     состояниях, FR-G2): `testTag = "agenda-mx-fab"`, тот же `onOpen`
     (`mxSheetOpen = true` + `ui.mx.open` screen=agenda),
     `modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)`.
     Комментарий: FAB над modeline, modeline не перекрывает (ред. 2026-11-20).

4. **`res/values/strings.xml`**: `mx_handle_description` («Командная панель
   M-x — свайп вверх») → `mx_fab_description` («Командная панель M-x»).
   Других использований старой строки в коде нет (проверить grep).

5. **`OutlineScreenTest.kt`** (androidTest):
   - все `outline-mx-handle` → `outline-mx-fab`; имена тестов
     `mxHandle_*` → `mxFab_*`, `tappingTheMxHandle_opensThePalette` →
     `tappingTheMxFab_opensThePalette`;
   - удалить helper `swipeUpOnHandle()` и тест
     `swipingUpOnTheHandle_opensThePalette` (свайп больше не открывает
     палитру, FR-G1 ред. 2026-11-20);
   - `findPanel_isRenderedBelowTheList`: вместо `handleTop` — bounds кнопки
     (`outline-mx-fab`): сохранить `findTop > rowTop`, добавить
     `fabBounds.bottom <= findTop` (кнопка целиком выше панели «Найти») и
     проверку правого якоря: `rootBounds.right - fabBounds.right` ≈ 16 dp
     (`16f * composeRule.density.density`, допуск ±2 px);
   - комментарии sections/тестов привести к ред. 2026-11-20 (T-230).

6. **`AgendaScreenTest.kt`** (androidTest):
   - все `agenda-mx-handle` → `agenda-mx-fab`; `mxHandle_isVisible_*` →
     `mxFab_isVisible_*`;
   - `swipeUpOnHandle_opensPalette_tapOrgCapture_callsCallback` →
     `tappingTheFab_opensPalette_tapOrgCapture_callsCallback`: вместо
     `performTouchInput { swipe(...) }` — `performClick()`; проверки палитры
     и колбэка сохранить;
   - `tappingTheHandle_opensPalette` → `tappingTheFab_opensPalette`
     (performClick уже есть);
   - в `mxFab_isVisible_inList` добавить геометрию: кнопка выше modeline —
     `fabBounds.bottom <= onNodeWithTag("agenda-source").boundsInRoot.top`.

7. **Maestro-флоу `.maestro/39a_mx_palette.yaml`, `39b_mx_schedule.yaml`,
   `39c_mx_gestures.yaml`** (обновить, НЕ запускать сьют — быстрый режим §4):
   - `assertVisible: "⌃"` → `assertVisible: "M-x"`; `tapOn: "⌃"` →
     `tapOn: "M-x"`;
   - шаги «свайп вверх по полосе-ручке» (`swipe: start 50%,96% end 50%,79%`)
     → `tapOn: "M-x"` (39a шаг 1, 39b шаг 1, 39c шаг 1);
   - комментарии/трассировку (R-TRACE) переписать под FAB: кнопка в правом
     нижнем углу области контента, тап открывает палитру; устаревшие
     координаты полосы [0,2263][1080,2337] убрать; состояния после шагов
     сохранить точными; шапку каждого флоу — «ред. 2026-11-20, T-230»;
   - остальные шаги (fuzzy, pending, DatePicker, свайп вниз закрытия sheet,
     горизонтальные свайпы, drawer) — без изменений.

## Acceptance criteria

- AC-1: `MxHandle.kt` удалён, `MxFab.kt` создан; в коде нет ссылок на
  `MxHandle`/`mx_handle_description`/`*-mx-handle` (grep чистый, включая
  тесты и флоу).
- AC-2: outline (Loaded, непустой) — FAB `outline-mx-fab` в правом нижнем
  углу области контента (align BottomEnd, 16 dp); тап открывает `mx-sheet`;
  в Loading/Error/пустом файле кнопки нет; панель «Найти» не перекрыта.
- AC-3: agenda — FAB `agenda-mx-fab` видна во всех состояниях, выше modeline;
  тап открывает палитру с `org-capture`; колбэк capture работает.
- AC-4: вертикальный скролл списков и горизонтальные жесты не затронуты
  (детекторов на кнопке нет; тесты жестов зелёные).
- AC-5: проверки ниже зелёные; visual sanity light+dark выполнен.

## Проверки (executor, ДО отчёта)

Окружение: `JAVA_HOME=/opt/homebrew/opt/openjdk@17`,
`ANDROID_HOME="$HOME/Library/Android/sdk"`.

1. `./gradlew :app:testDebugUnitTest` (JVM затронутого модуля; 30–60 с).
2. R-INSTR — затронутые instrumented-классы на эмуляторе:
   `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.outline.OutlineScreenTest,com.example.andromacs.feature.agenda.AgendaScreenTest`
   (эмулятор поднять ОДИН раз, если не запущен; тёплый контур — не гасить).
3. Visual sanity (быстрый режим §2, ОБЯЗАТЕЛЬНО): `:app:assembleDebug` +
   установка на эмулятор; скриншоты light+dark agenda и outline (прочитать:
   FAB в правом нижнем углу, читаема в dark, не перекрывает modeline/✕
   панели «Найти»); `uiautomator dump` — bounds FAB ниже статус-бара и выше
   gesture-бара, правый край ≈ экран−16 dp; тап FAB открывает палитру на
   ОБОИХ экранах (проверить dump/скриншот `mx-sheet`); открыть панель
   «Найти» в outline — убедиться, что ✕/› не перекрыты.
4. `memory_pressure -Q` (free %) в отчёте.

НЕ запускать: полный connected-сьют, Maestro-сьют, lint/check-90/perf
(быстрый режим §3; точечный Maestro 00,39a,39b,39c — tester после ревью).

## Запреты

- Не коммитить; не править `docs/` (зона primary).
- Не менять `MxPaletteSheet`, `MxCommands`, `MxQuickPanel`, VM, AppRoot,
  `RightDrawerHost`, диспетчер «Назад», навигацию, hoisted-состояние.
- Не менять поведение палитры/команд/pending — только триггер и его место.
- Не останавливать Gradle/Kotlin-демоны и эмулятор (тёплый контур).
- Не запускать `:app:assembleRelease`.

## Риски

- FAB перекрывает интерактивные элементы → размещение в Box области
  контента (не корне Box экрана): modeline и панель «Найти» вне области;
 геометрия проверяется тестами и visual sanity.
- Maestro `tapOn: "M-x"` матчит и label поля палитры → тапы по кнопке в
  флоу происходят только при закрытом sheet (порядок шагов сохранён).
- Семантика FAB (merge) → contentDescription/testTag на том же узле,
  `performClick` в тестах работает (стандартный M3-паттерн).

## Зависимости

- От: S-038 ред. 2026-11-20 (принята владельцем запросом), T-227/T-228/T-229
  (текущая механика). На: гейт не требуется (быстрый режим); деплой —
  deployer после коммита; точечный Maestro — tester.

## Оценка сложности

M (≈9 файлов: 3 main + strings + 2 androidTest + 3 флоу; ≈1–2 ч).

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/mx/MxHandle.kt` (удалить)
- `app/src/main/java/com/example/andromacs/feature/mx/MxFab.kt` (новый)
- `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/androidTest/java/com/example/andromacs/feature/outline/OutlineScreenTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaScreenTest.kt`
- `.maestro/39a_mx_palette.yaml`, `.maestro/39b_mx_schedule.yaml`,
  `.maestro/39c_mx_gestures.yaml`

## Результат реализации (executor-pro, 2026-11-20)

Круги: 1; executor-pro qwen4-max-preview.

- Шаги 1–7 выполнены: `MxHandle.kt` удалён, `MxFab.kt` создан (M3 FAB 56 dp,
  `primaryContainer`, «M-x» labelLarge/AppMono, semantics+testTag, без
  жестовых детекторов); теги `outline-mx-fab`/`agenda-mx-fab`; строка
  `mx_fab_description`; тесты и флоу 39a/39b/39c обновлены (свайп → тап,
  трассировка R-TRACE сохранена, устаревшие координаты полосы убраны).
- **Отклонение от шага 2 (обоснованное):** FAB outline размещён не во внешнем
  Box области контента, а в Box ОБЛАСТИ СПИСКА внутри `OutlineContent`
  (LazyColumn обёрнут в `Box(weight(1f).fillMaxWidth())`, FAB — его overlay;
  колбэк `onOpenMx` передаётся из `OutlineScreen`, `mxSheetOpen`/журнал не
  тронуты). Причина: панель «Найти» рендерится ВНУТРИ `OutlineContent` (низ
  той же области контента), а не под внешним Box, как предполагал контракт;
  FAB во внешнем Box перекрывал ✕/› панели — 2 падения instrumented
  (`findPanel_isRenderedBelowTheList`, `findClose_hidesThePanelAndClearsTheQuery`).
  Размещение в области списка соответствует FR-F1 («кнопка живёт в области
  списка») и AC-14: при открытой панели область списка сжимается, кнопка
  целиком выше панели. Agenda — размещение по контракту (modeline действительно
  под областью контента).
- Проверки: `:app:testDebugUnitTest` — 548 тестов, 0 failures (повторно после
  фикса); R-INSTR `OutlineScreenTest`+`AgendaScreenTest` — 93 теста, 0 failures
  (первый прогон 91/93 → фикс размещения → 93/93); visual sanity: скриншоты
  light+dark agenda/outline, палитра по тапу FAB на обоих экранах (agenda —
  только org-capture), панель «Найти» не перекрыта (FAB bottom 2085 < ✕ top
  2180 px), ✕ закрывает панель, вертикальный скролл не открывает палитру;
  uiautomator: FAB 147×147 px (56 dp), правый край 1080−1038=42 px=16 dp,
  выше gesture-бара, ниже статус-бара; agenda FAB bottom 2231 < modeline top
  2284. Память: free 74% → 56%. Эмулятор/демоны не гасились (тёплый контур).
- Закрыто (primary/tester/deployer, 2026-11-20): ревью primary принято
  (отклонение по размещению обосновано, спека уточнена); коммит `ca1d0a2`;
  деплой — [реестр](../history/deployments.md) (sha256 полный:
  `e7989e9fbac81114c6f9bd91b85e55f6dce4da711e041275615031ee89cf4e1c`);
  точечный Maestro tester'а `--only 00,39a,39b,39c` — **PASS=4/FAIL=0**
  (`.maestro/out/20261120-104239`; 00 — 37 с, 39a — 113 с, 39b — 50 с,
  39c — 39 с). **AC-17 подтверждён владельцем 2026-11-22** («принимаю»,
  dogfood на сборке `0eaf117`); M48 закрыт и перенесён в
  [архив](../history/milestones/M48.md).
- Наблюдение (вне скоупа, pre-existing): `#+STARTUP: overview` фикстуры
  demo.org приложением не применяется (обработки STARTUP нет в коде) — дерево
  открывается развёрнутым; на флоу 39a не влияет (шаг 1 — org-show-suball).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-20 | Создано (primary): запрос владельца, спека S-038 ред. 2026-11-20, контракт executor-pro |
| 2026-11-20 | Реализовано (executor-pro qwen4-max-preview, круги: 1): шаги 1–7, фикс размещения FAB outline в области списка (2 падения instrumented → 93/93), проверки зелёные, статус `done` |
| 2026-11-20 | Закрыто primary: ревью принято, коммит `ca1d0a2`, деплой (реестр), точечный Maestro 00/39a/39b/39c — 4/4 (tester); AC-17 — dogfood владельца ожидается |
| 2026-11-22 | AC-17 подтверждён владельцем («принимаю»); M48 закрыт, архив M48.md |
