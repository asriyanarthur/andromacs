# Ревью S-053 «Редактируемая повестка» (T-288/T-289) — отчёт независимого тестировщика

> **Итог фиксов (2026-12-03, коммит `79bcbc9`).** D-1…D-6 исправлены, тесты
> ревьюера переименованы из `defect_*` в `cursor_*` и включены в регресс.
> Проверки: unit 1075/0, agenda instrumented 84/0 (AgendaScreenTest 66,
> AgendaCursorFocusTest 13, AgendaFocusRestorationTest 5).
> Уточнение по D-1: причиной дублей был не только ключ — `AgendaPresentation`
> отдаёт запись и в бакете «Сегодня», и под её собственной датой; `AgendaLayout`
> теперь рисует строку один раз (под своей датой), а ключ несёт день группы.


- **Репозиторий:** `/Users/asriyanarthur/andromacs`, HEAD `9907538` (main).
- **Проверяемая фича:** `adc7fc6` — `AgendaLayout`/`AgendaCursor`, `cursorKey` в VM,
  `f`/`b`/`t` в `AgendaScreen`.
- **Контракт:** `docs/specs/S-053-agenda-editable-cursor.md`, задачи
  `docs/tasks/T-288-*`, `docs/tasks/T-289-*`.
- **Прогоны (база, до моих тестов):**
  - `./gradlew :app:testDebugUnitTest` — **BUILD SUCCESSFUL** (1063 теста, 0 падений);
  - `./gradlew :app:connectedDebugAndroidTest -P...class=...AgendaScreenTest` —
    **66/66 зелёных**.

Итог: основной сценарий (`f`/`b`/`t`, подсветка, инертность при панели/M-x/pending-row,
живучесть курсора при refresh/смене вида/сворачивании) действительно работает.
Но найдено **6 дефектов**, из них один — **blocker** (падение `LazyColumn` на
легитимных строках org-запроса), остальные — расхождения с FR-7/FR-8/§7 и с
требованием «нет записи туда, куда пользователь не смотрит».

Все дефекты покрыты новыми тестами (см. §«Добавленные тесты»). Тесты с префиксом
`defect_` **падают на текущем HEAD** — это репродьюсеры, а не регрессии.

---

## 1. Найденные дефекты

### D-1 (blocker) — одинаковые ключи `LazyColumn` для строк org-запроса → падение списка

- **Где:** `app/src/main/java/com/example/andromacs/feature/agenda/AgendaLayout.kt:75-83`
  (`rowKeyOf` = `"${filePath}:${startLine}"`, `lazyKeyOf` = `"dates-$rowKey"` /
  `"${section.name}-$rowKey"`), используется как `key` в
  `AgendaScreen.kt:665` (`items(items = items, key = { item -> item.key })`).
- **Причина:** ключ строки не содержит даты. Emacs-мост (`andromacs-bridge.el:1198`
  `andromacs-bridge--agenda`) выдаёт по одному `AgendaItem` **на каждую плановую дату**
  заголовка, т.е. один и тот же `path:startLine` приходит на два дня. `AgendaPresentation.dateGroups`
  раскладывает такие записи в разные дни — и в `items` появляются два `Row` с
  идентичным `key`. `EmacsAgendaMapper.toGroups` (`core/emacs/.../EmacsAgenda.kt:70-94`)
  дедупликации не делает.
- **Минимальный сценарий:** повестка в режиме «Даты», org-запрос по диапазону дат
  (`<2026-03-10 Wed>--<2026-03-11 Thu>`), где один TODO имеет `SCHEDULED` на 10-е и
  `DEADLINE` на 11-е (или один заголовок с датой-диапазоном).
- **Ожидаемое:** список рисует обе строки (два дневных заголовка + две строки).
- **Фактическое:** `java.lang.IllegalArgumentException: Key "dates-a.org:5" was already
  used. If you are using LazyColumn/Row please make sure you provide a unique key for
  each item.` — экран падает (в проде это краш при открытии результата запроса).
- **Покрытие:** `AgendaCursorFocusTest.defect_engineRowsForTwoDaysDoNotCrashTheList`
  (instrumented, падает с этим самым исключением) и
  `AgendaCursorContractTest.defect_engineRowsWithTheSameHeadlineHaveUniqueKeys` (unit,
  проверяет уникальность ключей; падает: `unique=3` при 4 элементах).
- **Почему это не поймали:** в unit-тестах `AgendaLayoutTest` фикстуры всегда дают
  уникальные `startLine`, а в `AgendaScreenTest` org-запрос через движок не рендерится
  (движок в тестах не участвует).

### D-2 (major) — курсор «повисает» на несуществующем ключе после org-запроса; `t` перестаёт работать

- **Где:** `AgendaViewModel.kt:391-407` — ветка `is EmacsAgendaLoad.Loaded` делает
  `_state.value.copy(groups = result.groups, …)` **без** `withReanchoredCursor`;
  `setViewMode` (`AgendaViewModel.kt:466-485`) — единственное место, где `lastCursorIndex`
  обновляется при смене вида.
- **Сценарий:** «Неделя» → курсор на `TODAY-a.org:1` → выполнить org-запрос через
  правую панель; движок возвращает ту же запись, но уже в `THIS_WEEK`.
- **Ожидаемое (FR-8, US-6):** «курсор следует за `файл:строка`» — курсор на
  `THIS_WEEK-a.org:1`, `cursorEntry()` возвращает запись, `t` работает.
- **Фактическое:** `cursorKey = "TODAY-a.org:1"` (ключа в новом списке нет),
  `cursorEntry() == null`. На экране подсветки нет вовсе; первое `f` перескакивает на
  первую строку списка, `t` на «невидимом» курсоре молча ставит курсор вместо записи.
  Дополнительно `runQuery` не сбрасывает и `lastCursorIndex` (он остался от старого
  списка), поэтому последующий clamp тоже смещён.
- **Покрытие:** `AgendaCursorContractTest.defect_queryResultDoesNotLeaveDanglingCursorKey`,
  `AgendaCursorContractTest.defect_queryKeepsTheCursorOnItsEntry` (оба падают).

### D-3 (major) — clamp-индекс устаревает после смены режима вида: курсор уезжает на чужую строку

- **Где:** `AgendaViewModel.kt:466-485` (`setViewMode` считает позицию и делает
  `next.copy(cursorKey = reanchored)`, но **не** пишет `lastCursorIndex`),
  `AgendaViewModel.kt:611-619` (`withReanchoredCursor` берёт `lastCursorIndex`,
  оставшийся от прошлого режима), `AgendaViewModel.kt:165`.
- **Сценарий:** «Даты» (4 просроченные строки впереди) → курсор на `a.org:3` (индекс 5)
  → переключить на «Неделю» (индекс 1) → запись `a.org:3` стала DONE → `refresh()`.
- **Ожидаемое (FR-8/T-288 AC-3):** clamp по **прежнему порядковому номеру** той
  раскладки, где курсор реально стоял, т.е. по индексу 1 в «Неделе» → `TODAY-a.org:20`.
- **Фактическое:** clamp по индексу 5 из «Дат» → `TODAY-a.org:24`. Курсор переезжает
  на 4 строки ниже, чем был.
- **Покрытие:** `AgendaCursorContractTest.defect_viewModeSwitchRefreshesTheFallbackOrdinal`
  (падает: ожидалось `TODAY-a.org:20`, получено `TODAY-a.org:24`).

### D-4 (major) — `t` пишет в строку, которой нет на экране (экран ошибки / загрузки)

- **Где:** `AgendaScreen.kt:562` (`keysBlocked = mxSheetOpen || filterPanelOpen ||
  planningTarget != null`) — состояние `errorMessage`/`loading` не учитывается;
  `AgendaScreen.kt:292-307` (`onTodoAtCursor` берёт `viewModel.cursorEntry()`, который
  читает `state.groups`), а `AgendaViewModel.kt:269-276` при ошибке **сохраняет старые
  `groups`** и лишь ставит `errorMessage`.
- **Сценарий:** повестка загружена, курсор поставлен; следующий `refresh()` падает
  (ошибка чтения/индекса) → экран рисует `AgendaError`, но `groups` остались прежними →
  нажать `t`.
- **Ожидаемое (S-053 §7):** «Пустая повестка/**ошибка**/загрузка: клавиши инертны
  (нет строк — нет курсора)» — записи нет, журнала нет.
- **Фактическое:** вызывается `onCycleTodo(filePath, startLine)` для невидимой строки →
  **запись в файл с экрана ошибки**; в журнал пишется `ui.agenda.key`. (§7 говорит
  «нет строк — нет курсора»; но `state.sections`/`dateGroups` непусты, а экран их не
  рисует.)
- **Покрытие:** `AgendaCursorFocusTest.defect_errorStateDoesNotWriteBlindly` (падает:
  `t must not write to an invisible row, got [(a.org, 0)]`).

### D-5 (major) — FR-7 не выполнен: исполнение `t` не журналируется как `ui.mx.command`

- **Где:** `AgendaScreen.kt:290-307` — `onTodoAtCursor` пишет только `ui.agenda.key`.
- **Сценарий:** курсор на строке, `t`.
- **Ожидаемое (FR-7, дословно):** «Факт исполнения `org-todo` дополнительно
  журналируется существующим `ui.mx.command` (`id=org-todo`, `target=agenda-row`)».
- **Фактическое:** событие `ui.mx.command` не пишется вовсе (`got []`). Диагностика
  не может отличить `t` от pending-row-пути, а спека обещает `target=agenda-row`,
  которого в коде нет ни для одного пути (pending-row пишет `target=row`,
  `AgendaScreen.kt:271`).
- **Покрытие:** `AgendaCursorFocusTest.defect_todoFromCursorJournalsMxCommand` (падает).

### D-6 (minor) — журнал `ui.agenda.key` пишется на пустой повестке и на экране ошибки

- **Где:** `AgendaViewModel.kt:562-581` (`moveCursor` логирует всегда, даже когда
  `AgendaCursor.move` вернул `key = null`, `boundary = true`).
- **Сценарий:** пустая повестка (или ошибка), нажать `f`/`t`/`b`.
- **Ожидаемое (S-053 §7):** «нет строк — нет курсора, журнал `boundary` **не пишется**».
- **Фактическое:** на каждое нажатие — `ui.agenda.key {command=next-row,
  source=hardware, boundary=true}`; на пустом списке их уже 3 после трёх клавиш.
  Кроме того, `command` выбирается по знаку `delta`, а не по фактической команде:
  `t` без курсора (FR-3: «только ставит курсор») журналируется как `next-row`.
- **Покрытие:** `AgendaCursorContractTest.defect_emptyAgendaDoesNotJournalKeys` (unit) и
  `AgendaCursorFocusTest.defect_emptyAgendaDoesNotJournalKeyPresses` (instrumented через
  `AgendaRoute`) — оба падают.

---

## 2. Что проверено и проблем не найдено

| Пункт контракта | Как проверено | Результат |
|---|---|---|
| **FR-1: порядок `items` == рендер** (DATES/WEEK/LIST, свёрнутые секции, дневные заголовки только в WEEK) | `AgendaCursorFocusTest.render_matchesTheLayoutInDatesAndWeek` — для каждого режима сверяет набор и вертикальный порядок `agenda-row-*` с `AgendaLayout.items`; `render_datesHasNoSectionHeaders` | ок, ни одна строка не потеряна/не задвоена (кроме D-1) |
| **FR-1: testTag'и и LazyColumn-ключи прежние** | тот же тест + существующий `AgendaScreenTest` (66/66) | ок |
| **FR-2: `f`/`b`, `C-f`/`C-b`, `n`/`p`** | `AgendaCursorFocusTest.keys_ctrlAliasesMoveTheCursor` (реальные `keyDown(CtrlLeft)`+`Key.F/N/B/P`), `AgendaCursorContractTest.keys_mapExactContract` | ок, маппинг точный: `C-t` не перехватывается, Alt/Meta не перехватываются, `W`/`X`/`Z` — не v1 |
| **FR-2: заголовки пропускаются, границы clamp без переноса** | `AgendaCursor.move` in `AgendaLayoutTest` + `AgendaCursorContractTest.cursor_edgesJournalBoundaryOnlyAtTheEdge` | ок, `boundary=true` ровно на границе |
| **FR-2: без курсора первое нажатие — первая/последняя строка** | существующие `AgendaLayoutTest.cursor_firstPressLandsOnFirstOrLastRow`, `AgendaScreenTest.cursor_fThenB_movesTheHighlight` | ок |
| **FR-3: `t` без курсора только ставит курсор и не пишет** | `AgendaScreenTest.cursor_tWithoutCursorOnlyPlacesIt` | ок |
| **FR-3: `t` вызывает `onCycleTodo(filePath, startLine)` строки под курсором** | `AgendaScreenTest.cursor_tCyclesTodoOfTheCursoredRow` | ок |
| **FR-4: инертность при M-x-sheet + возврат фокуса** | `AgendaCursorFocusTest.keys_areInertWhileMxSheetIsOpen_andWorkAgainAfterClose`, `AgendaFocusRestorationTest.focusReturnsAfterTheMxSheetCloses` | ок; после `Back` фокус автоматически у корневого `Box`, клавиши снова работают |
| **FR-4: инертность при панели фильтров + возврат фокуса** | `AgendaScreenTest.cursor_isInertWhileTheFilterPanelIsOpen`, `AgendaFocusRestorationTest.focusReturnsAfterTheFilterPanelCloses` | ок |
| **FR-4: инертность при DatePicker** | `AgendaCursorFocusTest.keys_areInertWhileThePlanningDatePickerIsOpen` | ок (`planningTarget != null` гейтит и `f`, и `t`) |
| **FR-4: фокус берётся без тапа, в т.ч. после возврата с другого экрана** | `AgendaCursorFocusTest.agendaTakesKeyboardFocusWithoutATap`, `AgendaFocusRestorationTest.keysWorkAfterReturningToTheAgendaScreen`, `emptyAgendaKeepsTheFocusSoKeysDoNotCrash` | ок — тап не нужен, фокус восстанавливается |
| **FR-4: pending-row (S-051) — `f`/`b` двигают, `t` не пишет** | `AgendaCursorFocusTest.keys_pendingRow_movesTheCursorButNeverWrites` | ок |
| **FR-5: подсветка + `selected`, тег строки прежний** | `AgendaScreenTest.cursor_rowUnderCursorIsSelected`, `AgendaCursorFocusTest.cursor_selectedRowIsTheOneUnderTheKey` (проверяет и `assertIsNotSelected` у соседней строки) | ок |
| **FR-6: строка-курсор проскроллена в видимую область** | `AgendaCursorFocusTest.cursor_movesTheListSoTheRowStaysVisible` (80 строк, 60 шагов) | ок — строка внутри viewport; частично видимая снизу докручивается ровно на высоту строки, лишних скачков нет |
| **FR-8: курсор переживает refresh и следует за `файл:строка` в другую секцию** | `AgendaCursorContractTest.cursor_followsTheEntryIntoAnotherSection`, существующие `AgendaViewModelTest.cursorSurvives*` | ок (для нативного `refresh`) |
| **FR-8: clamp при исчезновении строки без смены режима** | `AgendaCursorContractTest.cursor_clampAfterRowDisappearsUsesTheNearestOrdinal` | ок |
| **FR-8: пустой список → `cursorKey = null`** | существующий `AgendaViewModelTest.cursorIsClearedWhenAgendaBecomesEmpty`, `AgendaCursorContractTest` | ок |
| **§9/FR-7: в `ui.agenda.key` нет путей и заголовков** | `AgendaCursorContractTest.cursor_doesNotJournalFilePathsOrTitles` (атрибуты сверяются с `secret title`/`a.org`) | ок — только `command`/`source`/`boundary` |
| **TC-2: рендер == `items` по числу и порядку** | `AgendaCursorFocusTest.render_matchesTheLayoutInDatesAndWeek` | ок |
| **Устойчивость к пустому списку (NPE/краш)** | `AgendaFocusRestorationTest.emptyAgendaKeepsTheFocusSoKeysDoNotCrash` | ок, краша нет (но есть D-6) |
| **`AgendaKeys` не переиспользует `EmacsKey`, `t` не перехватывает модификаторы** | `AgendaCursorContractTest.keys_mapExactContract` + чтение `AgendaKeys.kt` | ок |
| **Свёрнутая секция: строки в `items` исчезают, курсор не остаётся на невидимой строке** | `AgendaLayoutTest.collapsedSectionKeepsHeaderAndHidesItsRows`, `AgendaViewModelTest.collapsingTheCursorSectionDropsTheCursor` | ок |
| **Однократная запись при `t` (NFR-3)** | по коду: `onCycleTodo` → `AppRoot.kt:706-718` → `TodoCycleRepository.cycle` → один `save`; второго места записи в фиче нет | ок |

### Отдельно: почему D-1 не виден в существующих тестах

`AgendaLayoutTest` строит фикстуры с уникальными `startLine` в каждой строке; ни один
существующий тест не подаёт один и тот же `filePath:startLine` дважды в `groups`. В
`AgendaScreenTest` движок не используется вовсе. Дыра — не в реализации `AgendaLayout`
как таковой, а в том, что ключ строки не различает день, а мост легитимно отдаёт одну
запись несколько раз.

---

## 3. Добавленные тесты

Ничего в main-коде не менялось, git не трогался (никаких commit/checkout/stash).

| Файл | Тип | Что покрывает |
|---|---|---|
| `app/src/test/java/com/example/andromacs/feature/agenda/AgendaCursorContractTest.kt` (new) | unit | маппинг клавиш, границы+журнал, FR-8 (смена вида/фильтр/сворачивание/refresh), пустая повестка (§7), org-query (US-6, D-1/D-2), clamp-ординал после смены вида (D-3), приватность журнала, уникальность/порядок ключей раскладки |
| `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaCursorFocusTest.kt` (new) | instrumented | TC-2 (рендер == `items`, порядок и единственность), Ctrl-алиасы, инертность M-x/панели/DatePicker/pending-row, `t` без курсора, `selected`-семантика, фокус без тапа, авто-скролл, пустая повестка/ошибка через `AgendaRoute`, `ui.mx.command` от `t`, краш LazyColumn на двух днях (D-1) |
| `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaFocusRestorationTest.kt` (new) | instrumented | владение фокусом: на входе, при открытии/закрытии M-x-sheet и панели, при возврате с другого экрана, на пустой повестке |

**Результаты прогонов с новыми тестами:**

- `:app:testDebugUnitTest` — **1075 тестов, 5 падений**, все 5 — мои `defect_*`
  репродьюсеры (D-1…D-3, D-6); остальные 1070 зелёные (включая все прежние 1063).
- `AgendaCursorFocusTest` — **13 тестов, 4 падения** — все `defect_*`
  (D-1, D-4, D-5, D-6); 9 guard-тестов зелёные.
- `AgendaFocusRestorationTest` — **5/5 зелёные**.
- `AgendaScreenTest` (прежний) — **66/66 зелёные**, регрессий нет.

Тесты названы `defect_*` намеренно: после исправления main-кода их надо
переименовать в обычные guard-тесты (именно это и есть критерий «дефект закрыт»).

---

## 4. Рекомендации (без правок кода — только к разбору)

1. **D-1:** включить дату/день в `lazyKeyOf` для DATES/движковых строк (например
   `dates-<date>-<file>:<line>`), либо дедуплицировать одинаковые `file:line` при
   сборке дейт-групп; `rowKeyOf` (идентичность курсора) можно оставить `file:line`.
2. **D-2:** в ветке `EmacsAgendaLoad.Loaded` пропустить состояние через
   `withReanchoredCursor` (как в `refresh`), а также пересчитать `lastCursorIndex`.
3. **D-3:** в `setViewMode` записывать `lastCursorIndex` позицией курсора в **новой**
   раскладке (сейчас `reanchor` вызывается, но индекс не сохраняется).
4. **D-4:** добавить `state.errorMessage != null || state.loading` в `keysBlocked`
   (или проверять, что экран реально рисует список в `onTodoAtCursor`).
5. **D-5:** писать `ui.mx.command {id=org-todo, target=agenda-row}` в `onTodoAtCursor`
   (и, для консистентности с S-051 FR-6, решить, должен ли `target` стал `agenda-row`
   и для pending-row-пути).
6. **D-6:** ранний выход из `moveCursor`, когда строк нет (или `result.key == null` и
   список пуст) — без записи в журнал; `command` для `t`-без-курсора логировать
   отдельно (или не логировать вовсе), а не как `next-row`.
