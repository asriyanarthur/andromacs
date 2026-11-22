# T-235: M-x в редакторе — FAB + палитра 7 команд (M53)

- **ID:** T-235
- **Статус:** `todo`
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