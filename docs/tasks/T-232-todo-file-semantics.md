# T-232: TODO-семантика из файла — #+TODO: определяет done/workflow (S-021 ред. M50)

- **ID:** T-232
- **Статус:** `done`
- **Milestone:** M50
- **Связь со спецификацией:** S-021 (ред. 2026-11-22: FR-4…FR-12, AC-7…AC-11),
  S-037 FR-T2 (ред. M50); OQ-039/040 закрыты решением владельца
- **Исполнитель:** executor-pro (L: core+Room v3+повестка+outline/editor+цикл,
  ~20 прод-файлов + ~16 тестовых; R-MODEL)

## Контекст

Решение владельца 2026-11-22: «сделай чтобы вместо настройки брались
значения из файла (#+todo)». Сейчас двойной источник: распознавание ключей
per-file (`OrgTodoKeywords.effectiveSet` внутри reader'а — уже работает),
а «завершённость» — глобальная настройка (`RoomAgendaRepository` →
`AgendaSelector.select(keywords)`, фейсы outline/editor, `nextOf` цикла).
Нужно: done/workflow ВСЕГДА из эффективного набора файла (`#+TODO:` файла →
настройка-fallback → умолчание). Повестка смешивает файлы → per-row `isDone`
в индексе Room (v3, деструктивная миграция — прецедент T-172).

Карта кода (разведка explore, проверь при работе):
- `core/parser/TodoKeywords.kt` — `TodoKeywordSet(active, done)`, `isDone`
  (:50), `nextOf` (:70), `DEFAULT` (:93, done=DONE/CANCELLED/CANCEL);
  `TodoKeywordSpec.fromTextOrDefault` (:182).
- `core/parser/OrgParseConfig.kt` — `OrgTodoKeywords.effectiveSet(text,
  configured)` (:98) — УЖЕ есть, использовать.
- `core/parser/OrgIndexRows.kt` — `HeadlineIndexRow` (:34, паттерн derived
  `plannedKind` :45), `OrgIndexMapper.map` (:84) / `flatten` (:133).
- `core/parser/AgendaSelection.kt` — `AgendaSelector.select(rows, today,
  weekEnd, keywords=DEFAULT)` (:60), `isActiveTodo` (:113, trim/uppercase);
  `AgendaEntryMapper.fromRow`.
- `core/parser/AgendaFilter.kt` — `AgendaFilters.availableTodoKeywords(
  groups, keywords=DEFAULT)` (:48).
- `core/emacs/EmacsAgenda.kt` — `EmacsAgendaMapper.toGroups` (:47), rows
  из engine entries (:57), `select` без keywords (:71) — DEFAULT-дыра.
- `app/core/database/IndexEntities.kt` — `HeadlineEntity` (:35, todoKeyword
  :48); `AppDatabase.kt` version=2 (:23), `fallbackToDestructiveMigration`
  (:40), комментарий v2=T-172 (:17–19); `IndexEntityMapper.kt` (:20,:52);
  `IndexDao.kt` `getAgendaCandidates` (:70, todoKeyword IS NOT NULL, без
  done-условия).
- `app/core/index/SafOrgIndexer.kt` — configured set (:80,:111), `reset()`
  (:171); `AppContainer.applyTodoKeywords` (:360) → reset +
  `IndexCoordinator.invalidate(KEYWORDS)`.
- `app/core/database/RoomAgendaRepository.kt` (:27–36) — единственный
  продакшн-вызов select с глобальным набором.
- `app/feature/agenda/AgendaViewModel.kt` — `state.todoKeywords` (:89),
  `availableTodoKeywords(result.groups)` БЕЗ набора (:235,:335);
  factory (:438); `AppRoot.kt` (:108–115,:315) — источник.
- `app/feature/agenda/AgendaRowText.kt` (:93–104) — done-стиль по
  `todoKeywords.isDone`; вызов `AgendaScreen.kt` (:742).
- `app/feature/outline/OutlineScreen.kt` — глобальный набор из AppRoot
  (:544), `rawRow`/`scanBlockGuarded` (:1114,:1296…);
  `OutlineFaceText.kt` (:135,:159,:208); `OutlineViewModel` параметра
  набора НЕ имеет; `OutlineDocumentRepository.kt` (:73,:104,:110).
- `app/feature/editor/EditorScreen.kt` (:553–581) — scanBlock по строкам.
- `app/feature/todo/MirrorTodoCycleRepository.kt` — `keywords()` (:37,:65
  nextOf,:108 парсинг); wiring `AppContainer.kt` (:570).
- Настройка: `FolderSettings.todoKeywords` (:36), DataStore-ключ
  `todo_keywords`, `SettingsViewModel` (:164–192), `SettingsScreen`
  (:202–245) — лейбл «Ключевые слова (формат Emacs)» (Maestro 65 тапает его).
- Фикстуры Maestro: `#+TODO:` НЕТ ни в одной (.maestro/fixtures) — повестка
  на них живёт на fallback; `test-fixtures/org/todo.org` несёт
  `#+TODO: TODO(t) NEXT(n) WAITING(w) | DONE(d)` (JVM).
- Флоу 65 сохраняет настройку «TODO NEXT | DONE SHIPPED» и НЕ сбрасывает —
  последующие флоу живут с ней; новый 65b должен быть НЕЗАВИСИМ от настройки.

## Описание работы

1. **`:core:parser`**:
   - `HeadlineIndexRow` + `isDone: Boolean = false` (derived-кэш, KDoc как
     у `plannedKind`: старые строки до rebuild работают, UI трактует false
     как активный).
   - `OrgIndexMapper.map(..., keywords: TodoKeywordSet = DEFAULT)` —
     новый параметр; `isDone = keywords.isDone(todoKeyword normalized)`
     (trim/uppercase как `isActiveTodo`); null-ключевик → false.
   - `AgendaSelector.select(rows, today, weekEnd)` — параметр `keywords`
     УДАЛИТЬ; кандидат = ключевик непустой И `!row.isDone`; KDoc/счётчик
     `droppedByDoneKeyword` сохранить. `AgendaEntry` + `isDone` (из row).
   - `AgendaFilters.availableTodoKeywords(groups)` — без набора: уникальные
     ключевики записей всех групп (порядок первого появления
     overdue→today→thisWeek→noDate, дедуп); KDoc.
2. **`:core:emacs` `EmacsAgendaMapper`**: rows `isDone = false` + комментарий
   (семантика `agenda/build` — только активные записи, как org-agenda).
   ПРОВЕРЬ `agenda/build` в `app/src/main/assets/emacs/andromacs-bridge.el`:
   если движок возвращает и done-записи — маппь состояние движка (не
   глобальный набор!); задокументируй вывод в отчёте.
3. **Room v3 (`:app`)**: `HeadlineEntity.isDone: Boolean = false`;
   `AppDatabase` version=3 + комментарий (v3 = isDone, T-232, S-021 ред.);
   `IndexEntityMapper` — оба направления. Деструктивный fallback уже есть.
   ПРОВЕРЬ: после пересоздания БД индекс полностью перестраивается
   существующим механизмом (пустой индекс → полный проход
   IndexCoordinator/SafOrgIndexer на старте); если нет — добавь триггер
   rebuild при апгрейде (требование AC-9: старых строк без isDone нет).
4. **Индексация**: `SafOrgIndexer` — на файл вычислить
   `OrgTodoKeywords.effectiveSet(text, configuredSet)` (текст уже читается)
   и передать в `OrgIndexMapper.map`; прочие вызовы map (core `OrgIndexer`
   и др.) — проводка параметра.
5. **Повестка**: `RoomAgendaRepository` — select без глобального набора
   (чтение настройки для селектора убрать); `AgendaViewModel` —
   `availableTodoKeywords(groups)` из данных; `state.todoKeywords` и
   параметр `todoKeywords` AgendaRoute/factory/AppRoot — убрать, если
   больше не используется; `AgendaRowText` — done-стиль по `entry.isDone`
   (параметр набора убрать, если не нужен), проводка `AgendaScreen`.
6. **Outline-фейсы**: `OutlineViewModel` — `val todoKeywords:
   StateFlow<TodoKeywordSet>` = effectiveSet(`Loaded.rawText`, fallback)
   (fallback — параметр конструктора из AppRoot `container.todoKeywords()`);
   `OutlineScreen`/Route — фейсы (`rawRow`/`scanBlockGuarded`) из набора VM,
   не из глобального параметра AppRoot (параметр Route остаётся источником
   fallback). Loading/Error — fallback.
7. **Редактор**: `EditorScreen` scanBlock — effectiveSet по тексту буфера
   (первая `#+TODO:`-строка; `OrgTodoKeywords.keywordSetFromLine` по строкам)
   + fallback настройки (существующий источник).
8. **TODO-цикл**: `MirrorTodoCycleRepository` — effectiveSet из текста файла
   (документ уже читается) → `nextOf` набора файла; `keywords()` — fallback.
9. **Настройка**: `SettingsScreen` — подсказка/хелпер «Для файлов без
   `#+TODO:`; файл со своей директивой использует её» (новая строка
   ресурса); ЛЕЙБЛ поля «Ключевые слова (формат Emacs)» НЕ менять (флоу 65).
   `applyTodoKeywords` (reset+invalidate) — без изменений.
10. **Тесты** (сигнатуры + новая семантика):
    - core: `OrgIndexMapperTest` (isDone из набора файла: `TODO NEXT | DONE
      CANCEL` → CANCEL done, CANCELLED активный; fallback), `AgendaSelectionTest`
      (per-row isDone, смесь файлов; тесты параметра keywords переписать),
      `AgendaFilterTest` (чипы из групп), `TodoKeywordSetTest`/`OrgTodoKeywordsTest`
      (без изменений семантики — проверить компиляцию), `OrgFaceScannerTest`
      (сигнатуры), emacs-тесты `EmacsAgendaMapper` (обновить).
    - app JVM: `RoomAgendaRepositoryTest` (per-file done через rows),
      `AgendaViewModelTest` (чипы из данных), `AgendaRowTextTest` (done-стиль
      по entry.isDone), `MirrorTodoCycleRepositoryTest` (порядок из директивы
      файла: `#+TODO: TODO NEXT | DONE CANCEL` → цикл TODO→NEXT→DONE→CANCEL→
      удаление; CANCELLED не из набора → первый active), `OutlineViewModelTest`
      (todoKeywords effective: с директивой / без / fallback),
      `OutlineFaceTextTest` (сигнатуры).
    - instrumented/Robolectric (определи по расположению): `IndexDaoTest`,
      `IndexEntityMapperTest`, `SafOrgIndexerTest` (isDone roundtrip;
      индексация файла с директивой и без), `SettingsScreenTest` если есть.
11. **Maestro**:
    - новая фикстура `.maestro/fixtures/keywords.org`:
      `#+TODO: TODO NEXT | DONE CANCEL`, задачи с SCHEDULED на сегодня
      (активная дата — паттерн agenda.org): «TODO Активная файловая»,
      «CANCEL Отменённая по-файловому», «CANCELLED Отменённая глобально»
      (уникальные имена, не пересекаются с agenda.org/demo.org);
    - новый флоу `.maestro/65b_todo_file_semantics.yaml` (после 65,
      НЕЗАВИСИМ от настройки): launchApp → «Agenda: …» → видна «CANCELLED
      Отменённая глобально» (вне done набора файла — активна, даже если
      настройка считает CANCELLED done) → видна «TODO Активная файловая» →
      НЕ видна «CANCEL Отменённая по-файловому» (done набора файла).
      Трассировка R-TRACE после каждого шага;
    - `65_todo_keywords.yaml` — комментарии под fallback-семантику (шаги
      не менять); комментарии счётчика файлов drawer (11→12) в
      00/37/39a/39b/39c/30b где упоминается.

## Acceptance criteria

- AC-1: индекс несёт per-row isDone (набор файла); Room v3; после апгрейда
  индекс перестроен; смена настройки перестраивает индекс (fallback).
- AC-2: повестка: done по набору файла (смесь файлов корректна); чипы —
  из видимых строк; engine-путь без глобального набора.
- AC-3: фейсы outline/редактора и TODO-цикл — из набора файла.
- AC-4: настройка — fallback, лейбл прежний, подсказка обновлена; JVM
  затронутых модулей + R-INSTR затронутых классов зелёные; visual sanity.
- AC-5: флоу 65b создан (трассировка), 65/комментарии обновлены; сьют НЕ
  гонять (tester точечно 00,65,65b,70,80 после ревью).

## Проверки (executor, ДО отчёта)

Окружение: `JAVA_HOME=/opt/homebrew/opt/openjdk@17`,
`ANDROID_HOME="$HOME/Library/Android/sdk"`.

1. `./gradlew :core:parser:test :core:emacs:test :app:testDebugUnitTest`
   (+ `:core:editor:test` если задет).
2. R-INSTR — затронутые instrumented-классы (определи по diff androidTest;
   минимум IndexDaoTest/SafOrgIndexerTest если они instrumented):
   `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<FQCN через запятую>`.
   Эмулятор уже запущен (тёплый контур, НЕ гасить). После connected —
   SAF-grant стирается (testing-flaky п.14): переустанови APK и перевыбери
   папку для visual sanity.
3. Visual sanity: `:app:assembleDebug` + установка; keywords.org запушить в
   seed-папку (`seed_device()` в run.sh); скриншоты light+dark: повестка
   (CANCELLED-задача видна, CANCEL-задачи нет), outline keywords.org
   (фейсы: CANCEL серый done, CANCELLED активный), настройки (подсказка);
   ПРОЧИТАЙ скриншоты; uiautomator — FAB на месте (регресс M48).
4. `memory_pressure -Q` (free %) в отчёт.

НЕ запускать: полный connected/Maestro-сьют, lint/check-90/perf,
assembleRelease.

## Запреты

- Не коммитить; не править `docs/` (зона primary).
- Не менять: распознавание ключей парсером (effectiveSet уже работает),
  группировку/сортировку повестки, save-pipeline, FAB/палитру M-x (M48),
  STARTUP-свёртку (M49), навигацию, диспетчер «Назад».
- Не менять лейбл поля настройки (флоу 65) и шаги существующих флоу.
- Не останавливать демоны/эмулятор (тёплый контур).

## Риски

- Room v2→v3: деструктивный fallback пересоздаёт БД — проверить, что
  индексация восстанавливает данные автоматически (прецедент T-172);
  иначе явный rebuild-триггер (AC-9).
- Engine-путь (`agenda/build`): проверить bridge — возвращает ли done;
  глобальный набор не использовать ни в каком пути.
- Большой радиус сигнатур (~16 тестовых классов) — компиляция направляет;
  семантику тестов не «подгонять» под код, а проверять по спеке.
- Флоу 65 оставляет настройку SHIPPED — 65b независим (директива файла).
- Чипы из данных могут показать ключевики вне настройки — это намеренно
  (per-file workflow), зафиксировано FR-6.

## Зависимости

- От: S-021 ред. 2026-11-22 (accepted), S-037 FR-T2 ред., OQ-039/040
  (закрыты). На: деплой deployer, точечный Maestro tester, dogfood (AC-11).

## Оценка сложности

L (~20 прод-файлов + ~16 тестовых + фикстура/флоу; критический путь —
Room v3 + сигнатура AgendaSelector; ≈3–5 ч).

## Затронутые файлы

См. «Описание работы» (пути указаны); сводно: core/parser (OrgIndexRows,
AgendaSelection, AgendaFilter + тесты), core/emacs (EmacsAgenda + тесты),
app database (IndexEntities, AppDatabase, IndexEntityMapper, IndexDao),
app index (SafOrgIndexer), RoomAgendaRepository, AgendaViewModel/
AgendaRowText/AgendaScreen, OutlineViewModel/OutlineScreen/OutlineFaceText,
EditorScreen, MirrorTodoCycleRepository, SettingsScreen/strings, AppRoot/
AppContainer (проводка fallback), тесты (~16 классов), .maestro
(keywords.org, 65b, комментарии 65/00/37/39a/39b/39c/30b).

## Результат реализации (executor-pro + ревью primary, 2026-11-22)

Круги: 1; executor-pro qwen4-max-preview. Diff: 48 файлов, +871/−228.

- Шаги 1–11 выполнены. JVM: `:core:parser:test` **359/0**, `:core:emacs:test`
  **99/0**, `:app:testDebugUnitTest` **569/0**. R-INSTR 4 класса
  (Agenda/Outline/Editor/SettingsScreenTest): 113 тестов, 1 падение
  (SettingsScreenTest — высота колонки после новой подсказки) → фикс
  `performScrollTo()` → повтор 6/0; итого зелёные.
- **Room v3 на устройстве (AC-9):** старый M49-APK (user_version=2, 3857
  строк) → установка нового → user_version=3, isDone есть, 3886 строк
  перестроены; keywords.org: TODO isDone=0, CANCEL=1, CANCELLED=0.
- **Bridge (`agenda/build`):** движок возвращал done-записи (active-p
  исключал только литерал DONE) → per-file done-фильтрация в bridge:
  `:done` захватывается в org-буфере из `org-done-keywords` (файловый
  `#+TODO:`), wire-формат не изменён; host-Emacs probe подтвердил
  исключение CANCEL/DONE per-file. EmacsAgendaMapper: isDone=false.
- **Visual sanity (light+dark, прочитаны):** повестка — CANCELLED-задача
  видна (активный фейс), CANCEL-задачи нет; outline — CANCEL done-фейс,
  CANCELLED активный; настройки — подсказка fallback, лейбл прежний;
  FAB на месте (регресс M48), drawer «Файлов .org: 12». Память free 48→59%.
- **Отклонения (приняты ревью):** (1) фикстура keywords.org — директива
  `TODO NEXT CANCELLED | DONE CANCEL` вместо литеральной `TODO NEXT | DONE
  CANCEL`: probe доказал, что слово вне effectiveSet не распознаётся
  (todoKeyword=null → не кандидат повестки), ожидание контракта было
  недостижимо без смены распознавания (запрещено); спека уточнена
  (AC-7/edge case/FR-5, история 2026-11-22). (2) bridge.el — per-file
  done-фильтрация (шаг 2 предписывал маппить состояние движка).
  (3) SettingsScreenTest — performScrollTo к emacs-status-detail.
- **Наблюдение (не блокер):** `effectiveTodoKeywords` в редакторе сканирует
  строки буфера при каждом highlight-debounce; при директиве в начале файла
  — ранний выход, без директивы — O(строк) на фоне (Dispatchers.Default).
  Кандидат в оптимизацию: кэш набора на ревизию буфера.
- Ревью primary: diff ядра/bridge/app-проводки/фикстур/флоу проверен
  read-only; CJK/whitespace чисто; спека уточнена под отклонение 1.
- Закрыто (primary/tester/deployer, 2026-11-22): коммит `fcdf0f3`; деплой —
  [реестр](../history/deployments.md) (sha256 полный:
  `52bc1d46c0e862a7b3de6ff1aa149c10c979c2599572f4779d5529fec32ef662`);
  точечный Maestro tester'а `--only 00,65,65b,70,80` — **PASS=5/FAIL=0**
  (`.maestro/out/20261122-135539`; 00 — 26 с, 65 — 28 с, 65b — 7 с,
  70 — 21 с, 80 — 35 с). **AC-11 подтверждён владельцем 2026-11-22**
  («принимаю»); M50 закрыт и перенесён в [архив](../history/milestones/M50.md).
- Замечание tester'а: `run.sh --no-build` всё равно переустанавливает
  существующий APK + `pm clear` — не запускать одновременно с пересборкой
  того же файла (testing-flaky п.15 уточнён).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-22 | Создано (primary): решение владельца по OQ-039/040, спека S-021 ред. 2026-11-22, разведка explore, контракт executor-pro |
| 2026-11-22 | Реализовано (executor-pro, круги: 1): шаги 1–11, 3 обоснованных отклонения (фикстура/bridge/scroll-тест), JVM 359+99+569/0, R-INSTR 113/0 после фикса, Room v3 rebuild на устройстве, visual sanity; ревью primary принято, спека уточнена, статус done |
| 2026-11-22 | Закрыто primary: коммит `fcdf0f3`, деплой (реестр), точечный Maestro 00/65/65b/70/80 — 5/5 (tester); AC-11 — dogfood владельца ожидается |
| 2026-11-22 | AC-11 подтверждён владельцем («принимаю»); M50 закрыт, архив M50.md |