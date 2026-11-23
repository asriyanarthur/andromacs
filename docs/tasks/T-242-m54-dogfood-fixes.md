# T-242: Dogfood-фиксы M54 — паритет *Occur*, фильтр буферов, прыжок без narrowing

- **ID:** T-242
- **Статус:** `done`
- **Milestone:** M54
- **Связь со спецификацией:** [S-041](../specs/S-041-occur-and-buffer-list.md)
  ред. M54 dogfood (FR-O9, FR-B2/B3 ред., FR-O4 ред.; AC-13…AC-16)
- **Обоснование выбора движка:** `Rust/нативно` — UI/навигация/фильтр,
  Emacs не участвует (ADR-0017 §4, R-ENGINE).

## Контекст

Dogfood владельца 2026-11-23 (сборка `5836325`), три замечания:

1. «Сделай чтобы буфер occur имел те же опции что и обычный буфер: кнопку
   M-x, панель слева и панель справа».
2. «Сделай чтобы поиск в панели слева учитывал и буферы тоже».
3. «Открыл occur, из него тапнул на найденное — суженая заметка открылась в
   два шага (автоматически сузилась и это было заметно глазу). И назад тоже
   дважды пришлось нажимать чтобы вернуться к occur. Сделай чтобы в один
   шаг работало. Для этого убери сужение при тапе на заметку из occur».

Решения зафиксированы в S-041 (ред. M54 dogfood, §18 п.9). Код-точки
(разведка T-238…T-240):

- `AppRoot.kt`: `showDrawer` (~:217, Outline/Agenda/Search/Editor — добавить
  Occur); `quickPanelOpen` hoisted (~:214); сигнал
  `outlineQuickPanelOpen = quickPanelOpen && top is Screen.Outline`
  (расширить на Occur); `drawerContent` передаёт `currentPath =
  currentFilePath` (для Occur — `BufferListModel.OCCUR_PATH`);
  `bufferSheetOpen`/`onSheetBufferClick`/`killBuffer` готовы; wiring
  правой панели outline — образец для Occur.
- `OccurScreen.kt`: `OccurRoute(registry, repository, onBack, onJump)` —
  добавить колбэки панелей/FAB; жесты — образец `OutlineScreen`
  (горизонтальный детектор консюмит раньше anchoredDraggable, S-038
  FR-G3/G4).
- `MxCommands.kt`: ALL=22, forEditor=12, forAgenda=3, QUICK_OUTLINE=1;
  `MxPaletteSheet`/`MxFab`/`MxQuickPanel`/`RightDrawerHost` — готовы.
- `FileDrawerContent.kt`: фильтр `drawer-filter` сейчас ВНУТРИ DrawerFiles
  (:~305, rememberSaveable :270) и буферы не фильтрует; секция DrawerBuffers
  выше (:~295).
- `OccurNavigation.jumpTarget`: `initialFocus = true` → **false**.
- `BufferNavigation.switchTo`: replace только на Outline/Editor → добавить
  Occur.
- Флоу 99: ассерт «Фокус: Задача два» и обход через кнопку «Назад» шапки —
  убрать/заменить (один системный back). Флоу 37/100 используют фильтр
  панели (текстовые матчеры) — проверить после переноса поля.

## Описание работы

1. **Прыжок без narrowing (FR-O4 ред., замечание 3).**
   `OccurNavigation.jumpTarget`: outline-цель `initialFocus = false`
   (scroll-only, прецедент S-032 FR-B2). KDoc/тесты обновить. Системная
   «Назад» с экрана-прыжка → сразу `*Occur*` (сужения нет — диспетчер pop).
   Флоу 99: убрать ассерт фокуса, «Назад» — ОДИН системный back; трассировка
   обновить (R-TRACE). OccurScreenTest: прыжок без сужения + один back.
2. **Паритет `*Occur*` (FR-O9, замечание 1).**
   - `MxCommands.forOccur()` = 3 (kill-buffer, list-buffers,
     switch-to-buffer, по id); `QUICK_OCCUR` = тот же состав; JVM-тест
     (ALL/forEditor/forAgenda/QUICK_OUTLINE НЕ меняются).
   - `OccurScreen`: FAB `MxFab(testTag="occur-mx-fab")` overlay в области
     списка → `MxPaletteSheet` с forOccur(); диспетчер: kill-buffer →
     kill `*Occur*` (AppRoot killBuffer, afterKill pop), list-buffers →
     onOpenDrawer, switch-to-buffer → onSwitchToBuffer (hoisted sheet).
   - Левая панель: `showDrawer` + Occur; ☰ в шапке Occur (паттерн
     OutlineScreen, тег `drawer-open`); свайп слева направо → onOpenDrawer;
     строка `*Occur*` в секции буферов выделена (currentPath = OCCUR_PATH).
   - Правая панель: свайп справа налево → `RightDrawerHost` + `MxQuickPanel`
     с QUICK_OCCUR (параметризовать состав, если сейчас захардкожен);
     открытость hoisted в AppRoot (тот же quickPanelOpen, сигнал расширить
     на Occur); scrim/✕/«Назад» — существующий паттерн FR-G3; приоритеты
     BackOutcome НЕ менять.
   - `BufferNavigation.switchTo`: вершина Occur → replace (снапшот живёт в
     реестре); JVM-тест.
3. **Фильтр панели — обе секции (FR-B2 ред., замечание 2).**
   Поле фильтра (`drawer-filter`, contentDescription «Фильтр по имени или
   пути») hoisted на уровень FileDrawerContent и рендерится НАД обеими
   секциями (под DrawerHeader); query rememberSaveable на этом уровне.
   Буферы фильтруются тем же предикатом, что файлы (имя ИЛИ путь,
   регистр не важен — `FileListFilter`/общая чистая функция); `*Occur*`
   матчится «occur». Нет совпадений в буферах — секция скрыта. Поведение
   секции файлов (фильтр/сброс/пусто) — БЕЗ изменений. Теги буферов
   сохраняются. FileDrawerTest/BufferDrawerFlowTest: фильтр буферов +
   перенос поля; флоу 37/100 проверить (при необходимости править с
   трассировкой).
4. **Docs/журнал.** Журнал: `ui.mx.open` screen=occur, `ui.mx.command`
   (target=file/buffer), `ui.occur.quick_open`/закрытие правой панели —
   паттерн FR-G6 S-038 (без запросов). Строки: описания команд уже есть;
   новых строк минимум (contentDescription FAB — существующий
   `mx_fab_description`). Amend-баннер S-038 не нужен (составы outline/
   editor/agenda не меняются; forOccur — новый, S-041). Этот файл:
   трассировки, числа, отклонения.

## Acceptance criteria

- AC-13…AC-16 — по [S-041 §13 ред. M54 dogfood](../specs/S-041-occur-and-buffer-list.md).

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md (≤3 строк).
- «Круги: N; модель каждого круга» — в истории.
- Коммиты — Conventional Commits (исполняет primary после ревью).

## Необходимые тесты

- JVM: MxCommandsTest (forOccur=3/QUICK_OCCUR, составы 22/12/3/1 не
  изменились), BufferNavigationTest (replace с Occur), OccurNavigationTest
  (initialFocus=false), предикат фильтра буферов (имя/путь/регистр/occur).
- Instrumented (R-INSTR, точечно): OccurScreenTest (FAB→палитра 3,
  левая панель/☰, правая панель/свайп, «Назад» панели первой, прыжок без
  сужения + один back), FileDrawerTest/BufferDrawerFlowTest (фильтр обеих
  секций, поле над секциями), OutlineScreenTest/EditorScreenTest —
  регресс затронутых (если правки их задели).
- Maestro: 99 обновлён (трассировка), одноразовый прогон автором
  `--only 00,99,100` + регресс `--only 00,37` (фильтр); полный сьют НЕ гонять.
- Visual sanity light+dark: Occur с FAB/панелями, панель с фильтром над
  секциями; скриншоты прочитать; uiautomator dump в connected НЕ делать
  (testing-flaky п.19).

## Команды проверки (быстрый режим)

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=<затронутые FQCN>
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,99,100 --keep-emulator
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,37 --keep-emulator
```

Эмулятор поднят (тёплый контур) — переиспользовать, не гасить.

## Риски

- Жесты Occur vs вертикальный скролл списка: детектор консюмит горизонталь
  раньше drawer (паттерн OutlineScreen FR-G4) — проверить скролл списка.
- Перенос поля фильтра меняет layout панели: флоу 37 (eraseText+back при
  фокусе фильтра) и 100 (фильтр «second») могут потребовать правок —
  трассировка обязательна (R-TRACE).
- VM-key outline при initialFocus=false отличается от focus-прыжка T-239:
  кэш буфера (T-238) keyed by path — восстановление свёртки не должно
  сломаться; проверить сценарий «occur → прыжок → Назад → occur → Назад →
  исходный outline со свёрткой».

## Запреты

- Приоритеты BackOutcome, MxPaletteSheet/MxFab internals, save-pipeline,
  зеркало/индекс, пользовательские данные — не менять.
- Составы ALL/forEditor/forAgenda/QUICK_OUTLINE — не менять (новый только
  forOccur/QUICK_OCCUR).
- Не коммитить; не останавливать демоны/эмулятор.
- В отчёте: `memory_pressure -Q` (free %).

## Зависимости

- От: T-238/T-239/T-240 (готовы). На: закрытие M54 (dogfood владельца).

## Оценка сложности

M/L (навигация/hoisted-состояние/жесты — executor-pro, R-MODEL)

## Затронутые файлы

- `app/.../feature/occur/{OccurScreen,OccurNavigation}.kt` (+тесты)
- `app/.../feature/mx/MxCommands.kt` (+тест), `MxQuickPanel.kt`
  (параметризация состава, если нужна)
- `app/.../feature/buffer/BufferNavigation.kt` (+тест)
- `app/.../feature/files/FileDrawerContent.kt` (+instrumented)
- `app/.../ui/AppRoot.kt` (showDrawer/сигнал/currentPath/wiring панелей)
- `.maestro/99_occur.yaml` (+37/100 при необходимости)
- docs: этот файл; STATE/BACKLOG/CHANGELOG — primary

## Результат (круг 1, executor-pro qwen4-max-preview)

### Что сделано по 3 фиксам

1. **Прыжок без narrowing (замечание 3, AC-15).** `OccurNavigation.jumpTarget`:
   outline-цель `initialFocus = false` (scroll-only, KDoc обновлён). Системная
   «Назад» с экрана-прыжка → сразу `*Occur*` (один шаг, сужения нет — диспетчер
   pop). JVM: `OccurNavigationTest`/`OccurViewModelTest` (focus=false).
   Instrumented: `OccurScreenTest.tapMatch_jumpsScrollOnly_backReturnsToTheListInOneStep`
   (нет focus, один pressBack) и `fullRoundTrip` (2 back, кэш свёртки цел).
   Флоу 99: убран ассерт «Фокус: Задача два» (+`assertNotVisible`), обход через
   кнопку шапки заменён ОДНИМ системным `back`; трассировка обновлена (R-TRACE).
2. **Паритет `*Occur*` (замечание 1, AC-13).** `MxCommands.forOccur()` = 3
   (kill-buffer/list-buffers/switch-to-buffer по id) + `QUICK_OCCUR` = тот же
   состав; JVM-тест (ALL=22/forEditor=12/forAgenda=3/QUICK_OUTLINE=1 не менялись).
   `OccurScreen`: `MxFab(testTag="occur-mx-fab")` overlay области контента →
   `MxPaletteSheet(forOccur())`; диспетчер kill-buffer → kill `*Occur*` (AppRoot
   `onBufferKill(OCCUR_PATH)`/afterKill pop), list-buffers → onOpenDrawer,
   switch-to-buffer → hoisted bufferSheetOpen. Левая панель: `showDrawer` + Occur,
   ☰ (тег `drawer-open`), свайп слева направо → onOpenDrawer; `currentPath` на
   Occur = `BufferListModel.OCCUR_PATH` (строка `*Occur*` выделена — `isCurrent`
   в DrawerBuffers больше не исключает occur). Правая панель: свайп справа налево
   → `RightDrawerHost` + `MxQuickPanel(QUICK_OCCUR)` (состав уже параметризован);
   открытость — тот же hoisted `quickPanelOpen`, сигнал `outlineQuickPanelOpen`
   расширен на `top is Occur`; приоритеты BackOutcome НЕ менялись.
   `BufferNavigation.switchTo`: вершина Occur → replace (+JVM-тест). Журнал:
   `ui.mx.open` screen=occur, `ui.mx.command` target=buffer, `ui.occur.quick_open`
   (жест) / `ui.occur.quick_close` (AppRoot closeQuickPanel скоуплен top); запросы
   не логируются.
3. **Фильтр панели — обе секции (замечание 2, AC-14).** Поле `drawer-filter`
   hoisted на уровень `FileDrawerContent` (rememberSaveable там же), рендерится
   НАД обеими секциями (под DrawerHeader). Общий предикат `FileListFilter.matches`
   (имя ИЛИ путь, регистр не важен) + `BufferListFilter` (app, JVM-тест);
   `*Occur*` матчится «occur»; нет совпадений — секция буферов скрыта. Поведение
   секции файлов и теги `drawer-buffer*`/`drawer-file*` без изменений.
   `FileDrawerTest` (+4 теста: обе секции/occur/скрытие/позиция поля над секциями),
   `BufferDrawerFlowTest` (+1: фильтр буферов). Флоу 100: сброс сохранённого
   запроса перед MRU-ассертами (фильтр теперь скрывает demo.org) + трассировка;
   флоу 37 — без правок, PASS (eraseText/back-последовательность сохранена).

### Числа тестов (было → стало)

- JVM `:app`: 798 → **810** (+12: BufferListFilterTest 7, MxCommandsTest 4,
  BufferNavigationTest 1), 0 failures. `:core:io`: 249 → **253** (+4 matches).
- Instrumented (затронутые классы): **57/57**, 0 failed/0 skipped
  (OccurScreenTest 22, FileDrawerTest 13, BufferDrawerFlowTest 14, OccurVisualTest 8).
- Maestro: 99 PASS, 100 PASS, 37 PASS (точечно, `--only` + 00).

### Команды и результаты

- `JAVA_HOME=… ANDROID_HOME=… ./gradlew :core:io:test :app:testDebugUnitTest` —
  BUILD SUCCESSFUL (810 app / 253 core:io, 0 fail).
- `./gradlew :app:connectedDebugAndroidTest -P…class=OccurScreenTest,FileDrawerTest,BufferDrawerFlowTest,OccurVisualTest`
  — 57 tests, 0 failed (8m37s).
- `.maestro/run.sh --device emulator-5554 --only 00,99,100 --keep-emulator` —
  00/99 PASS, 100 FAIL (моя YAML-ошибка `extendedWaitUntil: id` — не поддерживает
  id, только текст); после фикса `--only 00,100 --no-build` — PASS.
- `.maestro/run.sh --device emulator-5554 --only 00,37 --keep-emulator --no-build`
  — PASS.
- OutlineScreenTest/EditorScreenTest не запускались: их код-пути не задеты
  (OutlineScreen/EditorScreen не правились; MxCommands — только добавления).

### Трассировки (R-TRACE)

- **99:** demo.org → M-x occur → «Задача» → *Occur* (1 совпадение, номер 6) →
  тап → outline ПРОКРУЧЕН к «Задача два» БЕЗ баннера «Фокус» (assertNotVisible) →
  ОДИН системный back → *Occur* (тот же снапшот) → ✕ → outline-прыжок. PASS.
- **100:** demo.org → фильтр «second» (обе секции фильтруются, demo.org скрыт) →
  second.org → ☰ → сброс запроса (tap drawer-filter / eraseText / back гасит IME)
  → 2 строки MRU (second.org `.`/demo.org) → тап текущего → редактор → dirty →
  ✕ → «Не сохранять» → demo.org, файл цел. PASS.
- **37:** без правок; перенос поля не сломал eraseText+back (фокус поля
  сохраняется, панель всегда в композиции). PASS.

### Visual sanity (light+dark, скриншоты прочитаны)

- `t242-{light,dark}-occur-quick.png`: правая панель «Команды» + ✕, 3 buffer-команды
  (моно-id + ru-описание), scrim, ниже статус-бара; обе темы читаемы.
- `t242-{light,dark}-drawer-filter.png`: поле «Фильтр по имени или пути» под
  шапкой НАД обеими секциями; `*Occur*` выделен (`.`), home.org ниже; файлы и
  навигация на месте; обе темы читаемы.
- `assertBelowStatusBar` для occur-mx-fab/drawer-filter/occur-count — в тестах.
- uiautomator dump внутри connected НЕ делался (testing-flaky п.19).

### Память

`memory_pressure -Q`: free 60% (до) → 59% (после). Демоны/эмулятор не останавливались.

### Отклонения от задачи (с обоснованием)

- `MxQuickPanel` строки/✕ оставлены с тегами `outline-quick-item-*`/
  `outline-quick-panel-close` (общий компонент, одновременно открыта одна панель —
  конфликтов нет); состав параметризован (commands), scrim/лист получили
  occur-теги (`occur-quick-panel*`). Внутренности MxPaletteSheet/MxFab не менялись.
- FAB `*Occur*` показан во всех состояниях экрана (не только Ready): buffer-команды
  применимы к сессии, а не к совпадениям (паритет с буфером).
- Добавлен `BufferListFilter` (app) — тонкая обёртка над общим
  `FileListFilter.matches` для JVM-теста предиката буферов (требование задачи).
- `OccurViewModelTest` (2 ассерта focus=true→false) обновлён вслед за FR-O4 ред.
  (не указан явно в списке тестов задачи, но ассертит ту же цель прыжка).

### План коммитов (Conventional Commits, каждый зелёный; исполняет primary)

1. `fix(occur): jump from occur is scroll-only, one-step Back (S-041 FR-O4 ред.)`
   — OccurNavigation + OccurNavigationTest/OccurViewModelTest + OccurScreenTest
   (jump-тесты) + .maestro/99_occur.yaml.
2. `feat(occur): buffer parity — M-x FAB/palette, left/right panels, replace switch
   (S-041 FR-O9)` — MxCommands(+test), OccurScreen, AppRoot, BufferNavigation(+test),
   OccurScreenTest (parity-тесты), OccurVisualTest.
3. `feat(drawer): panel filter filters both sections (S-041 FR-B2 ред.)` —
   FileListFilter(+test), BufferListFilter(+test), FileDrawerContent,
   FileDrawerTest, BufferDrawerFlowTest, .maestro/100_buffers.yaml.
4. `docs(tasks): T-242 done — result, traces, counts` — этот файл + CHANGELOG.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-23 | Создано (primary): dogfood владельца, 3 замечания → S-041 ред. M54 dogfood |
| 2026-11-23 | Реализовано (executor-pro qwen4-max-preview): 3 фикса, JVM 810/253, instrumented 57/57, Maestro 99/100/37 PASS, visual light+dark. Круги: 1; executor-pro qwen4-max-preview |

## Деплой (deployer, 2026-11-23; строку реестра пишет primary)

- Сборка после коммита `a2923e4` (дерево чистое): `:app:assembleDebug` —
  BUILD SUCCESSFUL; release не собирался.
- APK: `andromacs-app-debug-arm64-v8a.apk`, **48 025 354 Б**, скопирован в
  `/Users/asriyanarthur/all/projects/2021-01-01 progs/`.
- sha256 (src == dst, проверено primary):
  `41f92ea1d89c1094ce3304ccd81f49ca99f6c31618693251c6b7eeb3f9007b8e`.
- Факты деплоя — [реестр](../history/deployments.md) (строка M54 dogfood-фиксы).
- `memory_pressure -Q`: free 61%. Демоны/эмулятор не останавливались.
- **Ожидается повторный dogfood владельца (AC-16) → закрытие M54 (AC-12).**
