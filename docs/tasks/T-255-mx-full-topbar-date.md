# T-255: M-x полный реестр + чистка панели outline + вставка даты (M57)

- **ID:** T-255
- **Статус:** `done`
- **Milestone / связь:** M57 / S-043 FR-9, FR-10, FR-12 (пункты 9, 10, 12),
  OQ-S043-4/11 закрыты дефолтами; amend S-033/S-037/S-038
- **Исполнитель:** executor-pro (M/L: OutlineScreen + реестр + editor API)
- **Движок:** `Rust/нативно` (FR-12 — формат даты модель v1; остальное UI).

## Цель

1. FR-10: M-x показывает ВСЕ команды с живым диспетчером на экране
   (аудит forAgenda/forEditor/forOccur/QUICK_*); поиск моментальный
   (уже FuzzyMatch без debounce — подтвердить, ничего не дебаунсить).
2. FR-9: верхняя панель outline = только иконки ← и ☰; ✎ «Редактировать»
   в ряд баннера сужения (видна ВСЕГДА), ⤢ «Показать весь файл» рядом
   (только при сужении); ⌕ и ⋮ убрать — команды в M-x.
3. FR-12: M-x `org-time-stamp` (алиас `insert-date`) в редакторе —
   активный `<YYYY-MM-DD Day>` сегодня в курсор, один undo-шаг.

## Файлы

- `app/.../feature/mx/MxCommands.kt` — аудит: на каждом экране все
  команды с диспетчером (editor: +isearch-forward из T-254, +org-time-stamp;
  agenda: +agenda-help из T-249, остальные по живым колбэкам; occur:
  полный набор). Мёртвых пунктов быть не должно. Алиасы emacs-имён.
- `app/.../feature/outline/OutlineScreen.kt` (:1021-1142 TopAppBar,
  :1581-1600 баннер) — панель: ← (иконка, contentDescription «Назад»,
  testTag сохранить), ☰ (drawer-open); ⌕/«Редактировать»/⋮ убрать;
  ряд баннера: ✎ edit (всегда, testTag `outline-edit-action`) + ⤢ widen
  (при сужении, `outline-narrow-show-all` сохранить). Бывшие ⋮-команды
  (collapse/expand all, narrow, find, engine-query, clock-out, versions)
  — все доступны в M-x (диспетчеры уже есть :781-838; добавить
  недостающие id в реестр).
- `app/.../feature/editor/EditorViewModel.kt` — API вставки строки в
  позицию курсора через `applyMxEdit` (:823-859, одно изменение буфера,
  undo); `EditorScreen.kt` — диспетчер org-time-stamp: позиция курсора
  из fieldValue/TextFieldValue, вставка `<YYYY-MM-DD Day>` (день недели
  Locale.ENGLISH как org: Mon/Tue/…; форматтер — чистая функция,
  JVM-тест).
- Тесты: JVM MxCommands-полнота (каждый экран: все id с диспетчером),
  формат timestamp, insert-API (undo-шаг); instrumented
  OutlineScreenTest/EditorScreenTest (панель, ✎ всегда, M-x команды);
  Maestro точечно `--only 00,30,35,36,39a,97` (+ затронутые — по дереву),
  трассировки R-TRACE (панель изменилась — флоу ОБЯЗАТЕЛЬНО обновить).
- Запрещено: BackRouting (кроме уже добавленного T-254), навигацию,
  save-pipeline, runQuery не менять.

## AC

- AC-1: панель outline = ←/☰ иконки; ✎ всегда открывает редактор; ⤢ при
  сужении; ⌕/⋮ нет; все бывшие ⋮-команды в M-x работают.
- AC-2: M-x на каждом экране = все работающие команды (JVM-тест
  полноты); поиск фильтрует на каждый ввод (без debounce).
- AC-3: org-time-stamp вставляет `<сегодня Day>` в курсор, undo
  откатывает, день недели корректен (JVM + instrumented).
- AC-4: JVM/instrumented затронутые зелёные; Maestro точечно PASS;
  visual sanity light+dark (иконки, contentDescription).

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.outline.OutlineScreenTest,com.example.andromacs.feature.editor.EditorScreenTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,30,35,36,39a,97 --keep-emulator
```

Эмулятор тёплый, не гасить. Замедления — фиксировать, не оптимизировать.

## Запреты

- Не коммитить; STATE/BACKLOG/CHANGELOG — primary; демоны не гасить.
- В отчёте: memory_pressure -Q (free %).

## Зависимости

- От: T-254 (поиск в M-x/editor), T-249 (agenda-help). На: гейт M57.

## История

| Дата | Что |
|---|---|
| 2026-11-23 | Создано (primary): S-043 accepted |
| 2026-11-24 | Круг 1 (executor-pro qwen4-max-preview): реализовано FR-9/FR-10/FR-12, JVM 884/0, instrumented 107/0, статус `done` |
| 2026-12-01 | M57 закрыт: «принимаю» владельца — архив [M57](../history/milestones/M57.md) |

## Результат (круг 1, executor-pro qwen4-max-preview)

**Круги: 1; executor-pro qwen4-max-preview.**

**Сделано.**

- **FR-9 (панель outline).** `OutlineScreen.kt`:
  - TopAppBar = только иконки: ← (`IconButton`, testTag `outline-back`,
    contentDescription «Назад») и ☰ (`drawer-open`, сохранён). Заголовок-имя
    файла оставлен (информационный, не команда). ⌕ (`outline-search`),
    текстовая «Редактировать» и ⋮-меню удалены; состояние `menuExpanded` и
    неиспользуемые `canNarrow`/`searchLabel` убраны.
  - Новый ряд действий `OutlineActionRow` ВЫШЕ области списка (в Column
    экрана, рендерится в `Loaded`): ✎ edit (testTag `outline-edit-action`,
    contentDescription «Редактировать») виден ВСЕГДА — без сужения и для
    пустого документа; ⤢ widen (testTag `outline-narrow-show-all`,
    contentDescription «Показать весь файл») — только при сужении, рядом с ✎.
    Текст баннера сужения («Фокус: …» / критерии фильтра) перенесён в левую
    часть этого же ряда (строка `outline-narrow-banner` сохранена на тексте);
    отдельный `NarrowingBanner` в `OutlineContent` удалён.
  - Бывшие ⋮-команды доступны в M-x: collapse/expand all
    (`outline-hide-suball`/`org-show-suball`), narrow
    (`org-match-sparse-tree`), find (`isearch-forward`), clock-out
    (`org-clock-out`) — диспетчеры уже были; добавлены `org-query`
    («Emacs-запрос…», `engineDialogOpen = true`) и `org-version-history`
    («История версий», `onOpenVersions`). Видимость по живому колбэку (FR-T5):
    `org-clock-out` скрыт без `onClockOut`, `org-version-history` — без
    `onOpenVersions` (как прежний ⋮-пункт).
- **FR-10 (полнота M-x).** `MxCommands.kt`: ALL 22 → **24**
  (+`org-query`, +`org-version-history` в FILE-группе по id); editor-only
  +`org-time-stamp` → `forEditor()` 13 → **14**. Алиасы emacs-имён:
  `insert-date`/`time-stamp` (org-time-stamp), `engine-query` (org-query),
  `versions` (org-version-history). `forAgenda` (4) и `forOccur` (4) — без
  изменений (аудит: их диспетчеры уже полные). Поиск моментальный —
  `MxPaletteSheet.kt:61` `remember(commands, query) { FuzzyMatch.rank(...) }`
  без debounce (подтверждено, ничего не дебаунсилось). JVM-тест полноты:
  на каждом экране id-набор реестра == id-набору живых диспетчеров
  (зеркало when-веток), мёртвых пунктов нет.
- **FR-12 (org-time-stamp).** Новый VM-API `EditorViewModel.mxInsertText(
  absoluteCursorOffset, text)` — вставка в LF-позицию курсора через
  `withEditableText` ОДНИМ изменением буфера (`applyMxEdit`: dirty, один шаг
  undo, без форс-сейва); курсор после вставки publishing'ается
  `EditorSelectionRequest` (Emacs point). Работает в whole-file/narrowed/
  windowed режимах. Чистый форматтер `OrgTimestamp.active(date)` =
  `<YYYY-MM-DD Day>` (переиспользует locale-независимый
  `PlanningDate.formatDate`, день недели EN Mon…Sun). Диспетчер
  `EditorScreen`: `org-time-stamp` → `onMxInsertText(absoluteCursorOffset(),
  OrgTimestamp.active(LocalDate.now()))`; колбэк прокинут через
  EditorRoute → EditorScreen → EditorContent и подключён к VM.

**Решения (зафиксировано).**
1. Имя файла в TopAppBar оставлено (FR-9 «только иконки» относится к
   командам/действиям; заголовок — информация, не команда).
2. id бывших ⋮-команд: `org-query` (термин спек S-042/S-043 для
   engine-запроса) и `org-version-history` (org-префикс реестра); алиасы
   включают английские `engine-query`/`versions` для поиска.
3. ✎ вынесен в ряд НАД областью списка (не внутрь `OutlineContent`), чтобы
   быть видимым и для пустого документа/пустого сужения (FR-9 «ВСЕГДА»).
4. Форматтер — в `app/feature/editor/OrgTimestamp.kt` (не core), переиспользует
   `PlanningDate.formatDate` без дублирования; JVM-тест в `:app` (в рамках
   commanded `:app:testDebugUnitTest`).
5. `org-clock-out` переведён на видимость по колбэку (FR-T5) — в проде
   `onClockOut` всегда жив (`viewModel::clockOut`), состав палитры не меняется.

**Файлы (основные):**
- `app/.../feature/mx/MxCommands.kt` — +org-query/org-version-history (ALL=24),
  +org-time-stamp (forEditor=14), алиасы.
- `app/.../feature/outline/OutlineScreen.kt` — панель ←/☰; `OutlineActionRow`
  (✎ всегда, ⤢ при сужении, текст баннера); диспетчеры org-query/versions;
  видимость clock-out/versions по колбэку.
- `app/.../feature/editor/EditorViewModel.kt` — `mxInsertText` (один undo-шаг).
- `app/.../feature/editor/EditorScreen.kt` — `onMxInsertText` (3 слоя) +
  диспетчер org-time-stamp.
- `app/.../feature/editor/OrgTimestamp.kt` (новый) — чистый форматтер.
- `app/src/main/res/values/strings.xml` — mx_desc_org_query/
  org_version_history/org_time_stamp.
- Тесты JVM: `MxCommandsTest.kt` (полнота + составы), `OrgTimestampTest.kt`
  (новый), `EditorViewModelTest.kt` (insert/undo).
- Instrumented: `OutlineScreenTest.kt` (панель/✎/⤢/M-x-команды),
  `EditorScreenTest.kt` (14 команд + org-time-stamp).
- Maestro: 14 флоу обновлены под новую панель (см. ниже).

**Тесты.**
- JVM `:app:testDebugUnitTest` — **884 теста, 0 failures / 0 errors** (весь
  модуль). В нём: `MxCommandsTest` 35/0 (новые: полнота outline/editor/
  agenda/occur == диспетчеры, org-query/org-version-history/org-time-stamp),
  `OrgTimestampTest` 5/0 (формат, день недели по дням недели, EN при ru/de
  locale), `EditorViewModelTest` 64/0 (новые: `mxInsertText inserts at the
  cursor as one undo step`, middle-offset/clamp, no-op empty/no-buffer).
- Instrumented `OutlineScreenTest` + `EditorScreenTest` — **107/107 PASS,
  0 skipped** на emulator-5554 (новые: topBar ←/☰, ✎ без сужения/для пустого
  файла, ⤢ только при сужении + clear, org-query/versions через M-x;
  editor: 14 команд, org-time-stamp диспетчер).
- Maestro точечно `--only 00,30,35,36,38,39a,39c,40,50,95,97,100,102,37
  --keep-emulator` — первый прогон **12/14 PASS**; 50 и 97 упали на шаге
  `scrollUntilVisible demo.org` (drawer не открылся одиночным свайпом —
  environmental-флейк, НЕ панель: иерархия на падении — повестка, без
  «Обновить список»). Обход в рамках задачи: обоим флоу добавлен повторный
  свайп + ожидание «Обновить список» (паттерн 38/102). Точечный перепрогон
  `--only 00,50,97 --no-build` — **3/3 PASS** (50: demo.org обновлён,
  дубликата нет; 97: org-time-stamp вставка + undo прошли). Итого все 14
  затронутых флоу зелёные (12 первого прогона + 50/97 перепрогона).

**Обновлённые Maestro-флоу (R-TRACE, трассировки в комментариях «Состояние»):**
- 38: ⋮→«Найти» заменён на M-x→isearch-forward (оба входа).
- 39a: устаревший «Закрыть поиск» (✕ убран ещё T-254) → системный back;
  состав 22→24; +шаг 6 (org-query/org-version-history в палитре).
- 39c: «Закрыть поиск» → back.
- 40: ⋮→«Свернуть/Развернуть все» → M-x outline-hide-suball/org-show-suball;
  edit → id outline-edit-action.
- 95: ⋮→«История версий» → M-x org-version-history; маркеры «⋮» →
  «Редактировать» (✎ contentDescription); edit → id.
- 37: ⌕ «Поиск» шапки → поиск из панели (drawer-search); «Назад» outline →
  id outline-back.
- 50/80/90/92/97/98/100/102: tap «Редактировать» → id outline-edit-action.
- 97: +шаг org-time-stamp (два timestamp-группы DOTALL) + M-x undo (откат к
  одному timestamp); состав 13→14.
- 30/35/36: не тронуты (системный back/long-press, удалённых кнопок не касаются).

**AC (самопроверка).**
- AC-1: панель ←/☰ (`topBar_hasOnlyBackAndDrawerIcons`); ✎ всегда
  (`editAction_isVisibleWithoutNarrowing`, `editAction_isVisibleForAnEmptyDocument`,
  `editAction_callsCallback`); ⤢ при сужении (`widenAction_appearsOnlyWithNarrowing_andClearsIt`);
  ⌕/⋮ нет (assertDoesNotExist); бывшие ⋮-команды в M-x
  (`clockOutCommand`, `collapseAllCommand`, `mxOrgQuery`, `mxVersions` + JVM-полнота).
- AC-2: полнота на каждом экране (JVM `…registry matches the live dispatchers
  exactly` ×4); поиск без debounce (`MxPaletteSheet` remember(commands,query)).
- AC-3: org-time-stamp в курсор (`OrgTimestampTest` формат/день;
  `EditorViewModelTest` insert+undo; `EditorScreenTest` диспетчер; Maestro 97
  вставка+undo).
- AC-4: JVM 884/0, instrumented 107/0, Maestro 14/14 (12 + перепрогон 50/97),
  visual sanity light+dark (ниже).

**Visual sanity (emulator-5554, portrait 1080×2400).**
- Light (`t255-light.png`): панель = ← + «demo.org» + ☰; ⌕/«Редактировать»/⋮
  отсутствуют; ✎ виден в ряду действий БЕЗ сужения; ⤢ отсутствует; M-x FAB.
- Light + сужение (`t255-light-narrow.png`, долгий тап по «Задача два»):
  текст «Фокус: Задача два» слева в ряду, ✎ + ⤢ рядом справа; список сужен.
- Тап ✎ (outline-edit-action) открывает редактор сужённым («Сужено: Задача
  два», editor-text = поддерево) — AC-1 «✎ открывает редактор» визуально.
- Dark (`t255-dark.png`, `cmd uimode night yes`): фон тёмный, иконки ←/☰/✎/⤢
  и текст баннера читаемы, org-лица контрастны; панель та же.
- `uiautomator dump`: outline-back [12,158][138,284], drawer-open
  [944,158][1070,284], outline-edit-action [923,316][1049,442] — все НИЖЕ
  статус-бара (≈136 px); outline-search отсутствует; ⤢ появляется только
  при сужении. contentDescription сохранены в коде (Maestro-матч «Редактировать»
  во флоу 95 подтверждает a11y-метку ✎).
- Скриншоты: `/private/var/folders/ff/…/T/opencode/t255-{light,light-narrow,dark}.png`.
- Замедлений не замечено (перф не оптимизировался; NFR-3 — функционал в
  приоритете). Устройство возвращено в light (`cmd uimode night no`).

**Отклонения.** Нет. Запреты соблюдены: BackRouting/навигация/save-pipeline/
runQuery не менялись; `onSearch`-параметр OutlineScreen оставлен (wire не
тронут, глобальный поиск доступен из панели — drawer-search).

**План коммитов (исполнит primary):**
1. `feat(outline): icon-only top bar, always-visible edit action, former menu commands in M-x (S-043 FR-9/FR-10, T-255)` —
   `OutlineScreen.kt`, `MxCommands.kt`, `strings.xml`.
2. `feat(editor): org-time-stamp inserts an active timestamp at the cursor (S-043 FR-12, T-255)` —
   `EditorViewModel.kt`, `EditorScreen.kt`, `OrgTimestamp.kt`, `MxCommands.kt`.
3. `test(mx): registry completeness, timestamp format and insert undo (T-255)` —
   `MxCommandsTest.kt`, `OrgTimestampTest.kt`, `EditorViewModelTest.kt`,
   `OutlineScreenTest.kt`, `EditorScreenTest.kt`.
4. `test(maestro): update flows for the icon-only outline panel and M-x date (T-255)` —
   14 флоу.

**Окружение:** `memory_pressure -Q` free **67 %** (до прогона 59 %); эмулятор
(emulator-5554) и Gradle/Kotlin-демоны оставлены тёплыми (`--keep-emulator`).
