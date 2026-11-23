# T-235: M-x в редакторе — FAB + палитра 7 команд (M53)

- **ID:** T-235
- **Статус:** `done` (2026-11-23; AC-18…AC-20 выполнены и проверены,
  задеплоен; **AC-21 подтверждён владельцем 2026-11-23 («принимаю»)**,
  M53 закрыт — [архив](../history/milestones/M53.md); коммиты исполнены primary)
- **Milestone:** M53
- **Связь со спецификацией:** [S-038](../specs/S-038-mx-command-palette.md)
  §5.6 (ред. M53, FR-E1…E6, AC-18…AC-21, TC-9…TC-11); OQ-S038-1 (редактор)
- **Обоснование выбора движка:** `Rust/нативно` — команды редактора
  (TodoCycle/PlanningEdit/действия VM) работают без Emacs; sidecar не
  участвует (ADR-0017 §4, R-ENGINE).

## Контекст

M-x есть в outline (17 команд) и agenda (1) — реестр нейтрален, состав и
диспетчеризация живут в экранах (`MxCommands.forAgenda`,
`OutlineScreen.runMxCommand`). В редакторе M-x нет (S-038 §3, вне скоупа
M47). Решения владельца 2026-11-22: FAB «M-x» в редакторе **видна всегда
над KeyBar, в т.ч. при открытой клавиатуре**; состав v1 — **7 команд**.
Инфраструктура переиспользуется как есть: `MxFab` (`feature/mx/MxFab.kt:34-44`),
`MxPaletteSheet` (`MxPaletteSheet.kt:54-118`, теги `mx-*`, полная высота).

Точки кода (разведка 2026-11-22):
- `app/.../feature/mx/MxCommands.kt:18-148` — реестр (ALL=17), `filter`
  (:157-163), `forAgenda` (:173-174), `QUICK_OUTLINE` (:181-182);
- `app/.../feature/editor/EditorScreen.kt` — EditorRoute (:98-241),
  Scaffold/TopAppBar (:300-330), поле `editor-text` (:968), KeyBar (:985),
  PlanningDateDialog (:1168-1206, S-024 FR-D — НЕ менять);
- `app/.../feature/editor/EditorViewModel.kt` — `save` (:674), `undo`
  (:550), `redo` (:560), `showWholeFile` (:537), `onTextChanged` (:234),
  `onSelectionChanged` (:507), `windowState` (:140);
- `:core:editor` — `PlanningEdit` (T-208: set/remove planning-строки по
  headlineStartLine); TODO-цикл — чистый `TodoKeywordEdit`
  (`core/editor/.../TodoKeywordEdit.kt`, `TodoEditResult`/`TodoTarget`;
  потребитель-образец — `feature/todo/MirrorTodoCycleRepository.kt`);
- wiring редактора: `AppRoot.kt:461-470` — колбэки навигации НЕ нужны.

## Описание работы

1. **Реестр (FR-E2).** Editor-only записи `save-buffer`/`undo`/`undo-redo`
   (kind FILE, описания/алиасы по спеке) + `MxCommands.forEditor()` = 7
   (org-todo, org-schedule, org-deadline, save-buffer, undo, undo-redo,
   widen). `ALL` (17) и `forAgenda` (1) НЕ меняются — JVM-тест фиксирует.
2. **Заголовок под курсором (FR-E3).** Чистая функция `:core:editor`
   (например `HeadingAtCursor.find(text, cursorLine): Int?`): скан вверх
   от строки курсора до `^\*+ ` (CRLF/BOM-совместимо); полный буфер VM,
   не окно (учесть offset окна S-029 при маппинге курсора). Курсор вне
   заголовка (до первого `*`) → null.
3. **Диспетчер редактора (FR-E3/E4).** В EditorScreen: `runMxCommand`
   по образцу outline, но без pending: FILE-команды сразу
   (save/undo/redo/showWholeFile); org-todo — `TodoKeywordEdit` на строке
   заголовка; org-schedule/org-deadline — DatePickerDialog (паттерн
   S-038 FR-P4: начальная дата — существующая этого типа или сегодня,
   «Убрать дату» при наличии; теги `editor-mx-date-picker`,
   `editor-mx-planning-remove`) → `PlanningEdit.set/remove`. Правки —
   ОДНИМ изменением буфера через существующий путь VM (dirty, один шаг
   undo, без форс-сейва). Нет заголовка → `editor_mx_no_headline`
   (баннер/снекбар по паттерну экрана), буфер не меняется.
4. **FAB (FR-E1).** `MxFab(testTag="editor-mx-fab")` — overlay в области
   текста над KeyBar (BottomEnd, 16 dp), видна в Loaded всегда (в т.ч.
   IME открыта — область сжимается существующими insets, FAB над KeyBar,
   KeyBar не перекрыта). Loading/Error — скрыта. Скролл/ввод не ломать.
5. **Журнал (FR-E5).** `ui.mx.open` screen=editor; `ui.mx.command`
   target=buffer. Запросы не логировать.
6. **Строки.** `mx_desc_save_buffer`/`mx_desc_undo`/`mx_desc_undo_redo`,
   `editor_mx_no_headline`, алиасы — по FR-E2.
7. **Флоу (AC-20).** НОВЫЙ `.maestro/97_mx_editor.yaml` на СУЩЕСТВУЮЩИХ
   seed-фикстурах (todo.org и т.п.): открыть файл → курсор на задачу →
   FAB → «todo» → ключевик сменился; M-x → «sched» → DatePicker → OK →
   SCHEDULED; «сохр» → save-buffer. Одноразовый прогон автором
   `--only 00,97` ОБЯЗАТЕЛЕН + трассировка в этот файл (R-TRACE).

## Acceptance criteria

- AC-18…AC-21 — по [S-038 §13 ред. M53](../specs/S-038-mx-command-palette.md).

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md (≤3 строк).
- «Круги: N; модель каждого круга» — в истории ниже.
- Коммиты — Conventional Commits; коммит ДО деплоя.

## Необходимые тесты

- JVM: `MxCommandsTest` — forEditor=7, ALL=17/forAgenda=1 без изменений,
  fuzzy по новым алиасам; `HeadingAtCursor` (на заголовке/в теле/planning/
  до первого заголовка/null, CRLF); VM-тест команд (todo/planning через
  движки, один undo-шаг, no-headline без правки).
- Instrumented (R-INSTR, точечно): `EditorScreenTest` — FAB в Loaded/при
  IME над KeyBar, тап → sheet 7 пунктов, save-buffer → save, org-todo на
  курсоре, no-headline сообщение, widen.
- Maestro: `97_mx_editor` — `--only 00,97` один раз автором + трассировка.
- Visual sanity light+dark (быстрый режим §2): ОБЯЗАТЕЛЬНО скриншот с
  открытой клавиатурой — FAB над KeyBar, не перекрывает её и текст-поле.

## Команды проверки (быстрый режим)

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :core:editor:test :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=<FQCN EditorScreenTest>
.maestro/run.sh --device emulator-5554 --only 00,97
```

Полный регресс/сьют НЕ гонять.

## Риски

- Оконный редактор (S-029): курсор/строка окна ≠ абсолютная строка буфера
  → маппинг через windowState проверить тестом (правка на заголовке вне
  окна тоже применяется).
- FAB при IME может перекрыть KeyBar/текст → visual sanity с клавиатурой
  обязателен; при перекрытии — коррекция отступа, не скрытие (решение
  владельца: видна всегда).
- Двойной ввод planning (новый командный диалог vs существующий
  PlanningDateDialog) → существующий диалог НЕ трогать, новый — отдельный.

## Запреты

- НЕ трогать `feature/outline`, `LinkResolver`, `core/database`, индекс,
  фикстуры `id-*`, `.maestro/run.sh` (параллельная/предшествующая T-234).
- НЕ менять палитры/жесты outline и agenda, `MxPaletteSheet`, `MxFab`,
  BackRouting/AppRoot, существующий `PlanningDateDialog` (S-024 FR-D).
- Навигационных команд в редакторе нет (не-цель M53); новых зависимостей
  нет; пользовательские данные не удалять.
- Демоны/эмулятор не останавливать (тёплый контур).

## Зависимости

- От: T-208 (PlanningEdit), T-230 (MxFab), T-229 (sheet); старт ПОСЛЕ
  отчёта T-234 (общие эмулятор и strings.xml — последовательно).
- На: — (M53 закрывается dogfood владельца).

## Оценка сложности

M (Compose UI/состояние редактора + :core:editor + реестр)

## Затронутые файлы

- `app/.../feature/mx/MxCommands.kt` (+тест)
- `core/editor/.../HeadingAtCursor.kt` (новый, +тест)
- `app/.../feature/editor/{EditorScreen,EditorViewModel}.kt` (+тесты)
- `app/.../res/values/strings.xml`
- `.maestro/97_mx_editor.yaml` (новый)
- docs: STATE, BACKLOG, CHANGELOG, этот файл; OQ-S038-1 → закрыт при закрытии M53

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-22 | Создано (primary): ред. M53 к S-038 §5.6; решения владельца — FAB всегда над KeyBar, 7 команд |
| 2026-11-23 | Реализовано (executor-pro qwen4-max-preview): реестр forEditor=7 + editor-only записи, HeadingAtCursor (:core:editor), M-x команды VM одним изменением буфера, FAB/палитра/DatePicker/баннер в EditorScreen, строки, флоу 97; найден и исправлен латентный краш ↑/↓ при курсоре в конце текста (см. «Отклонения»); JVM/instrumented/Maestro/visual sanity — зелёные. Круги: 1; executor-pro qwen4-max-preview |
| 2026-11-23 | **«Принимаю» владельца** — AC-21 подтверждён, M53 закрыт и перенесён в [архив](../history/milestones/M53.md); OQ-S038-1 закрыт полностью; спека ред. M53 → implemented |

## Результат (2026-11-23, executor-pro qwen4-max-preview)

### Что сделано

1. **Реестр (FR-E2).** `MxCommands`: константы `SAVE_BUFFER`/`UNDO`/`UNDO_REDO`,
   editor-only список `EDITOR_FILE` (kind FILE, алиасы/описания по спеке),
   `forEditor()` = 7 (org-deadline, org-schedule, org-todo, save-buffer, undo,
   undo-redo, widen — строчные, затем файловые, по id). `ALL` (17) и
   `forAgenda` (1) НЕ изменены — зафиксировано JVM-тестом.
2. **Заголовок под курсором (FR-E3).** Новый чистый
   `core/editor/.../HeadingAtCursor.kt`: `find(buffer, cursorLine): Int?` —
   скан вверх до `^\*+ `, клампинг строки, CRLF/BOM-совместимо (линии буфера
   без разделителей/BOM). Работает по полному буферу VM.
3. **VM (FR-E3/E4).** `EditorViewModel`: `mxHeadingLine(offset)` (маппинг
   абсолютного LF-смещения в строку полного буфера, в т.ч. оконный режим
   S-029), `mxCycleTodo(offset, fallback)` (эффективный набор: `#+TODO:`
   файла > fallback; движок `TodoKeywordEdit`), `mxPlanningDateAt(line, type)`
   (начальная дата диалога), `mxSetPlanningAt(line, type, date?)`
   (`PlanningEdit.set/remove`). Правки — `applyMxEdit`: ОДНО изменение буфера
   (dirty, один шаг undo, redo сбрасывается, без форс-сейва); окно сужения и
   edit-window следуют за вставкой/удалением строки.
4. **UI (FR-E1/E2/E3/E6).** `EditorScreen`: `MxFab(testTag="editor-mx-fab")` —
   overlay BottomEnd 16 dp в области текста (Box weight(1f)) НАД KeyBar;
   видна всегда в Loaded (IME сжимает область существующим imePadding),
   скрыта в Loading/Error. Тап → общий `MxPaletteSheet` (как есть, теги
   `mx-*`) с `forEditor()`. Диспетчер `runMxCommand`: FILE-команды сразу
   (save/undo/redo/showWholeFile), org-todo — по курсору, org-schedule/
   org-deadline — НОВЫЙ отдельный `EditorMxPlanningDialog` (теги
   `editor-mx-date-picker`, `editor-mx-planning-remove`; «Убрать дату» при
   наличии записи); существующий `PlanningDateDialog` (S-024 FR-D) НЕ тронут.
   Нет заголовка → баннер `editor-mx-no-headline` (3 с), буфер не меняется.
   Pending-режима нет; BackRouting/AppRoot/backGuard не менялись.
5. **Журнал (FR-E5).** `ui.mx.open` screen=editor (тап FAB), `ui.mx.command`
   id+target=buffer (диспетчер). Запросы не логируются — подтверждено
   logcat прогона 97.
6. **Строки.** `mx_desc_save_buffer`/`mx_desc_undo`/`mx_desc_undo_redo`,
   `editor_mx_no_headline`; заголовки диалога/«Убрать дату»/OK/Отмена —
   существующие (`outline_schedule_title` и т.д.).
7. **Флоу (AC-20).** `.maestro/97_mx_editor.yaml` на СУЩЕСТВУЮЩЕЙ seed-фикстуре
   demo.org; одноразовый прогон автором `--only 00,97` — PASS (трассировка ниже).

### Самопроверка по AC

- **AC-18** (FAB над KeyBar, видна при IME; палитра 7; скролл/ввод целы;
  outline 17/agenda 1 без изменений): instrumented `mxFab_visibleInLoaded`/
  `_hiddenInLoading`/`_hiddenInError`, `mxFab_opensPaletteWithTheSevenEditorCommands`
  (7 пунктов, outline-команд нет); флоу 97 — `assertVisible: "M-x"` при
  открытой IME + 4 открытия палитры; visual sanity light+dark с клавиатурой:
  FAB [891,1097][1038,1244] целиком выше KeyBar [21,1286][1059,1454]
  (зазор 42 px = 16 dp), скриншоты — артефакты прогона
  `.maestro/out/20261123-000948/editor-ime-{light,dark}.png` (локально,
  out/ в gitignore — как все артефакты прогонов); JVM
  `editor-only entries do not change ALL or forAgenda`. Скролл/ввод:
  существующие instrumented (windowed/whole-file) и флоу 92-паттерн не
  тронуты, поле перенесено в Box без изменения modifier-цепочки
  (fillMaxSize вместо fillMaxWidth+weight — та же область).
- **AC-19** (команды на заголовке под курсором; dirty+undo; no-headline без
  правки; FILE → действия VM): JVM `EditorViewModelTest` — 9 новых тестов
  (цикл TODO→NEXT, директива файла, вставка/удаление ключевика, planning
  set/replace/remove по шагам undo, no-headline/no-op без правки, сужение
  растёт, оконный курсор → заголовок ВНЕ окна); instrumented
  `mxOrgTodo_cyclesTheHeadlineUnderTheCursor` (NEXT + dirty + undo откат),
  `mxOrgTodo_withoutHeadline_showsMessageAndKeepsTheBuffer`,
  `mxSchedule_insertsPlanningLineThroughDatePicker`,
  `mxSchedule_removeDeletesTheExistingPlanningEntry`,
  `mxSaveBuffer_invokesSaveAndClosesTheSheet`, `mxUndoAndRedo_…`,
  `mxWiden_invokesShowWholeFile`; флоу 97 — файл на устройстве после
  save-buffer: `* NEXT Задача два` + `SCHEDULED: <2026-11-23 Mon>`.
- **AC-20** (JVM/instrumented зелёные; новый флоу одноразово автором +
  трассировка; visual sanity light+dark с IME): числа ниже; прогон
  `--only 00,97` PASS=2 FAIL=0 (артефакты `.maestro/out/20261123-000948`);
  трассировка ниже; скриншоты light+dark прочитаны.
- **AC-21** (деплой + dogfood): деплой выполнен deployer'ом 2026-11-23
  (коммит `564c5ce`, sha256 совпадает — [реестр](../history/deployments.md));
  подтверждение владельца получено 2026-11-23 («принимаю», M53 закрыт).

### Тесты: было/стало

| Набор | Было (HEAD 8cf4dd7) | Стало |
|---|---|---|
| `:core:editor:test` | 299/0 | **310/0** (+11 `HeadingAtCursorTest`) |
| `:app:testDebugUnitTest` | 641/0 | **654/0** (+4 `MxCommandsTest`, +9 `EditorViewModelTest`) |
| instrumented `EditorScreenTest` | 12/0 | **23/0** (+11 M-x, R-INSTR точечно) |
| Maestro `--only 00,97` | — | **PASS=2 FAIL=0** (00 + новый 97) |

Команды:
```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :core:editor:test :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.editor.EditorScreenTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,97 --keep-emulator
```
Полный сьют/регресс НЕ гонялся (быстрый режим). Демоны/эмулятор не
останавливались (тёплый контур); memory free 58% на момент отчёта.

### Трассировка флоу 97 (R-TRACE)

Прогон-1 (`out/20261123-000632`): FAIL на первом «↑» — краш
`IllegalArgumentException: offset(199) out of bounds [0,199)` в
`moveCursorVertical` (существующий латентный баг S-024 FR-E10:
`getBoundingBox(offset)` при курсоре == text.length; начальный курсор
whole-file режима — как раз конец текста). Исправлено клампингом
boxOffset (см. «Отклонения»). Прогон-2 (`out/20261123-000948`): PASS.
Состояния после шагов (прогон-2):

1. `launchApp` → повестка (S-022); seed восстановлен run.sh, папка выбрана
   флоу 00 (pm clear стёр выбор — 00 в --only обязателен, R-RERUN).
2. ☰ → scroll → `demo.org` → outline demo.org (16 строк, «Заголовок один» виден).
3. «Редактировать» → редактор ЦЕЛИКОМ (без сужения), курсор в конце текста.
4. Тап «50%, 75%» (ниже текста) → курсор в конец буфера, IME + KeyBar открыты;
   `assertVisible "M-x"` — FAB над KeyBar (AC-18 при IME).
5. «↑»×10 → курсор на строках 5–6 (заголовок «Задача два» / его PROPERTIES —
   обе резолвятся в заголовок 5 сканом вверх; допуск 6–11 нажатий).
6. FAB → палитра (7 команд) → «todo» → org-todo → sheet закрыт, буфер:
   `* NEXT Задача два` (TODO→NEXT, дефолтный набор S-021; dirty, один undo-шаг).
7. FAB → «sched» → org-schedule → DatePicker «Запланировать (SCHEDULED)»
   (начальная дата — сегодня, записи нет) → OK → planning-строка вставлена
   после заголовка: `SCHEDULED: <2026-11-23 Mon>` над :PROPERTIES:.
8. FAB → «сохр» (русский алиас) → save-buffer → save() VM → баннер
   «Сохранено»; файл на устройстве содержит NEXT + SCHEDULED (проверено
   `adb shell cat`).
9. FAB → «widen» → no-op (сужения нет), файл цел, FAB на месте.

Журнал прогона-2 (diagnostics.logcat): `ui.mx.open screen=editor` ×4;
`ui.mx.command id=org-todo/org-schedule/save-buffer/widen target=buffer` ×4;
запросов палитры в журнале нет (FR-E5).

### Отклонения от контракта

1. **Краш-фикс `moveCursorVertical`** (EditorScreen.kt, +4 строки): латентный
   баг KeyBar ↑/↓ (S-024 FR-E10) — `getBoundingBox(offset)` падал при курсоре
   в самом конце текста (offset == length). Обязательный прогон нового флоу
   вскрыл его (прецедент T-233 — для этого и нужен одноразовый прогон
   автором). Фикс минимальный: `boxOffset = offset.coerceAtMost(length-1)`,
   поведение при offset < length не меняется. Покрыт флоу 97 (↑×10 из
   конца текста). Вне списка затронутых файлов задачи, но в том же файле и
   необходимо для AC-20.
2. **Сигнатура `HeadingAtCursor.find(buffer, cursorLine)`** вместо
   предложенной `find(text, cursorLine)` («например» в контракте): линии
   `EditorBuffer` уже очищены от CRLF/BOM — отдельная нормализация текста не
   нужна; маппинг offset→line живёт в VM (LF-пространство редактора).
3. **Фикстура флоу 97 — demo.org**, не todo.org: todo.org лежит в
   `test-fixtures/org/` и run.sh его НЕ сидит (сидинг — `.maestro/fixtures/`
   + id-* + perf); demo.org — существующая seed-фикстура с TODO-задачей,
   контракт «на СУЩЕСТВУЮЩИХ seed-фикстурах» соблюдён.
4. **IME-кейс TC-10 instrumented**: compose-тест не может надёжно поднять
   системную IME — геометрия «FAB над KeyBar при IME» проверена флоу 97
   (`assertVisible "M-x"` при открытой клавиатуре) + visual sanity
   (uiautomator bounds + скриншоты light/dark).

### План коммитов (исполняет primary; Conventional Commits, каждый — зелёный)

1. `feat(editor): HeadingAtCursor — заголовок под курсором (T-235, S-038 FR-E3)`
   — `core/editor/.../HeadingAtCursor.kt` + `HeadingAtCursorTest.kt`
   (`:core:editor:test` 310/0).
2. `feat(mx): editor-only save-buffer/undo/undo-redo + forEditor=7 (T-235, S-038 FR-E2)`
   — `MxCommands.kt`, `strings.xml`, `MxCommandsTest.kt` (app JVM 654/0;
   ALL=17/forAgenda=1 не изменились).
3. `feat(editor): M-x команды буфера в VM одним изменением (T-235, S-038 FR-E3/E4)`
   — `EditorViewModel.kt` + `EditorViewModelTest.kt` (app JVM 654/0).
4. `feat(editor): FAB M-x над KeyBar + палитра 7 команд + DatePicker (T-235, S-038 FR-E1…E6)`
   — `EditorScreen.kt` (включая краш-фикс ↑/↓, см. отклонение 1) +
   `EditorScreenTest.kt` (JVM 654/0, instrumented EditorScreenTest 23/0).
5. `test(maestro): флоу 97_mx_editor — M-x редактора (T-235, AC-20)`
   — `.maestro/97_mx_editor.yaml` (--only 00,97 PASS=2).
6. `docs(m53): T-235 реализован — статусы, доказательства, трассировка`
   — task-файл, STATE, BACKLOG, CHANGELOG (docs-lint OK).

Деплой — deployer ПОСЛЕ коммитов (R-DEPLOY); AC-21 закрывается dogfood
владельца; OQ-S038-1 закрывается полностью при закрытии M53 (зона primary).
