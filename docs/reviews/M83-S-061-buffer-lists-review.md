# Независимое ревью M83 — буферные списки S-061 (T-351 + T-352 + T-353)

- **Дата:** 2026-12-09
- **Ревьюер:** независимый, свежий контекст (R-REVIEW-IND, docs/15-agent-workflow.md)
- **Диапазон:** `git diff a126627^..HEAD` — код коммитов `a126627` (T-352:
  повестка/outline) и `48cbef9` (T-353: occur/clocktable/поиск). T-351
  (`ListBuffer`, коммит `54a9a1a`) предшествует диапазону; в диапазоне —
  его правки: T-352 (`MotionDocument`-адаптер, lazy `text`, арифметический
  `length`) и T-353 (кламп `lineLength` пустого буфера + JVM-страж).
  Docs-коммиты диапазона как код не анализировались. HEAD `726f481`,
  дерево чистое.
- **Вход (только это):**
  - спека `docs/specs/S-061-buffer-lists.md` (FR-1…FR-7, NFR-1/2, §7/§8,
    AC-1…AC-6); семантические каноны `S-059` (§8, FR-2/FR-4) и `S-060`;
  - контракты `docs/tasks/T-351…T-353` + вход пакетного ревью
    `docs/tasks/T-354-m83-gate.md` (F-1/F-2/F-3, отложенные D-3/D-4 T-353,
    D-7/D-8 T-352);
  - diff диапазона по файлам + текущие версии файлов; старый код
    (`git show a126627^:…`) — как контекст паритета.
  - История реализации и объяснения автора НЕ запрашивались; утверждения
    task-истории проверялись по коду, не принимались на веру.
- **Ограничения прогона:** сборки/тесты НЕ запускались (гейт T-354 идёт
  параллельно, эмулятор занят; по условию задачи). Репродьюсеры описаны,
  не исполнены. Отчёт — статический анализ diff + контекста.

## Итоговая оценка

Каркас буферной модели реализован верно: `ListBuffer` (координаты,
клампинг, регион с `\n`, пустой буфер, последняя строка без `\n`),
проекция offset→строка на всех поверхностях, пересборка буфера только при
смене данных/раскладки (NFR-1), спаны point/региона внутри строк (FR-5),
тап→point / двойной→открытие / RET (FR-4), структурная защита фокуса поля
поиска (FR-6), журнал и testTags сохранены (FR-7), строковые курсоры
`AgendaCursor`/`ListCursor` удалены (AC-6), запрещённые зоны (save-pipeline,
KeyHost/Keymap API, `core/keys`, версия/T-316, isearch-reveal T-333) в diff
не тронуты. Поверхности T-353 (occur/clocktable/поиск) несут канонические
стражи §8 (пустой регион no-op, живые mark/point, page-кламп, reverse-copy).

**Однако две поверхности T-352 (повестка, outline) несут дефекты, которые
круг T-353 исправил у себя и явно вынес в вход пакетного ревью:**
F-1 (копия пустого региона против S-059 §8) и F-2 (stale remember-проекция
`regionBounds` в outline `copyRegionCommand`) — обе подтверждены по коду,
severity **major**. Дополнительно найдена регрессия reanchor повестки при
week-shift+reload (D-1, major) и два minor (D-2 stale-чтения повестки,
D-3 пересборка base-спанов occur/поиск на keystroke). F-3 — расхождение
буквы FR-2 и реализации версии (осознанное, документировано в T-353;
нужен amend спеки либо решение владельца).

**blocker: 0 · major: 3 (F-1, F-2, D-1) · minor: 3 (F-3, D-2, D-3).**
Закрытие M83 по коду блокируют F-1/F-2/D-1 (фиксы тривиальны — паттерны
уже реализованы в T-353/версии); гейт T-354 (перф, Maestro 43/43, visual,
деплой, dogfood) в этом ревью не прогонялся.

---

## Подтверждение входа пакетного ревью (F-1/F-2/F-3)

### F-1 — ПОДТВЕРЖДЕНА, major — повестка и outline копируют пустой регион (против S-059 §8)

- **Файлы/строки:**
  - `app/src/main/java/com/example/andromacs/feature/agenda/AgendaViewModel.kt:749-752`
    (`regionText()`): `regionBounds()` при mark==point возвращает `(p, p)`,
    `buffer.text(p, p)` = `""` — **не null**;
  - `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt:1023-1042`
    (`copyRegionCommand`): проверка только `text == null`; `""` проходит →
    `clipboard.setText(AnnotatedString(""))` + `killRing?.push("")` +
    `onClearMark()`;
  - `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt:1315-1328`
    (`copyRegionCommand`): `bounds = (p, p)` → `buffer.text(p, p)` = `""` →
    `clipboard.setText("")` + `killRing?.push("")` + mark снят.
- **Канон:** S-059 §8 «Выделение пустое (mark == point) → no-op»;
  `VersionCursor.regionText` (`feature/versions/VersionCursor.kt:51-54`)
  возвращает null на пустом регионе; occur/clocktable/поиск (T-353) имеют
  явный guard `bounds.first == bounds.second → noMarkBanner, return`
  (`OccurScreen.kt:486`, `ClocktableScreen.kt:401`, `SearchScreen.kt:292`)
  и стражи `emptyRegion_mwIsNoOp` ×3.
- **Impact:** `M-w` сразу после `C-SPC` (без движения) затирает системный
  буфер пустой строкой (пользователь теряет ранее скопированное из внешних
  приложений — реальная потеря данных вне приложения), снимает mark и
  журналирует `kill-ring-save` вместо no-op. На обеих поверхностях T-352.
  **Частичная mitigation:** общий kill-ring НЕ загрязняется —
  `KillRing.push` имеет guard пустого текста (`ui/edit/KillRing.kt:37-38`,
  «пустой регион — не kill, S-059 §8»); `C-y` пустоту не вставит. Но
  системный буфер и mark — против §8 (канон версии/T-353: no-op + баннер,
  mark остаётся, курсор не меняется).
- **Покрытие тестами:** отсутствует. `AgendaScreenTest.region_altW_clearsMark_thenAltWShowsBanner`
  проверяет no-mark AFTER копии; `AgendaMarkRegionTest.setMarkAnchorsAtPointAndRegionStartsEmpty`
  ассертит только `from == to`, не `regionText() == null`. Outline
  `markRegionCopy…` всегда двигает point перед M-w. Пустой регион не
  покрыт ни JVM, ни instrumented/Robolectric.
- **Репродьюсер (instrumented, паттерн `OccurScreenTest.emptyRegion_mwIsNoOp`):**
  ```
  // AgendaScreenTest: setRegionContent(3 строки, killRing = ring)
  // (системный буфер в instrumented — внедряемый колбэк, урок T-315 ч.2;
  //  либо ассерт mark/баннер + JVM-страж regionText)
  pressKeyWithModifier(Key.Spacebar, ctrl = true)   // C-SPC, mark = point
  pressKeyWithModifier(Key.W, alt = true)           // M-w БЕЗ движения
  composeRule.waitForIdle()
  // ОЖИДАНИЕ (S-059 §8, канон версии/T-353): копии нет, системный буфер
  //   не изменён, баннер, mark НЕ снят (modeline региона на месте).
  // ФАКТ: clipboard == "" (затёрт), mark снят (modeline исчез),
  //   журнал kill-ring-save; ring не изменён (guard KillRing.push).
  ```
  JVM-вариант: `AgendaMarkRegionTest` — `setMark(); assertEquals(null, regionText())`
  (сейчас вернёт `""`). Outline-вариант: Robolectric
  `OutlineScreenRobolectricTest` — `performKeyInput(SPACE, ctrl=true);
  performKeyInput(W, alt=true); waitForIdle` → ассерт: modeline региона
  остался (mark не снят) / виден no-mark баннер, копия не произошла.
- **Фикс (не предлагая рефакторинг):** guard пустого региона по канону
  T-353 ×3 / версии T-316: повестка — `regionText()` возвращает null при
  `from == to` (или guard в `copyRegionCommand`); outline —
  `bounds.first == bounds.second → noMarkBanner, return`. Стражи
  `emptyRegion_mwIsNoOp` на обе поверхности.

### F-2 — ПОДТВЕРЖДЕНА, major — outline `copyRegionCommand` читает stale remember-проекцию

- **Файлы/строки:**
  `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt:1261-1263`
  (`val regionBounds = remember(mark, point) { … }`), `:1315-1321`
  (`copyRegionCommand` читает `regionBounds`, не живые mark/point).
- **Механика:** `point`/`mark` — `mutableStateOf`-делегаты: чтение внутри
  функции видит ЖИВОЕ значение. `regionBounds` — remember-проекция,
  вычисляется только при рекомпозиции. Серия инъекций/аппаратный autorepeat
  в одном кадре (C-SPC → C-f×k → M-w без рекомпозиции между ними):
  `mark`/`point` уже обновлены, `regionBounds` ещё null (или прежний) →
  `copyRegionCommand` видит `bounds == null` → баннер «Mark is not set»,
  **копии нет**; при частично устаревших границах — копия НЕ того фрагмента.
  Зеркало дефекта круга 1 T-353 (там исправлено живым чтением:
  `OccurScreen.kt:480-483`, `ClocktableScreen.kt:395-398`,
  `SearchScreen.kt:286-289` — с комментарием «серия клавиш может обогнать
  рекомпозицию»).
- **Почему тесты зелёные:** все стражи outline (`markRegionCopy…`,
  `killRingSave_withoutMark…`) идут с `waitForIdle` между клавишами
  (`OutlineScreenRobolectricTest.kt:2488-2497`) — рекомпозиция успевает,
  дефект замаскирован. В occur аналогичный burst-страж есть и он зелёный
  именно благодаря живому чтению: `OccurScreenTest.reverseRegionCopy`
  строки 1559-1561 — C-SPC, C-f, M-w ПОДРЯД без waitForIdle.
- **Репродьюсер (Robolectric, `OutlineScreenRobolectricTest`):**
  ```
  composeRule.setContent { LoadedOutline(killRing = ring) }
  composeRule.waitForIdle()
  performKeyInput(KeyCode.SPACE, ctrl = true)
  repeat(5) { performKeyInput(KeyCode.F, ctrl = true) }
  performKeyInput(KeyCode.W, alt = true)          // всё БЕЗ waitForIdle
  composeRule.waitForIdle()
  // ОЖИДАНИЕ: ring.head() == "* TOD" (как в существующем тесте с idle).
  // ФАКТ: ring.isEmpty(), виден outline-no-mark (regionBounds был null).
  ```
  Аппаратный сценарий: удержание C-f (autorepeat) + M-w в том же кадре.
- **Фикс:** живое чтение `mark`/`point` в `copyRegionCommand` (паттерн
  T-353 ×3): `val m = mark; val bounds = m?.let { minOf(it, point) to maxOf(it, point) }`.
  `regionBounds`-remember остаётся только для рендера/баннера.

### F-3 — ПОДТВЕРЖДЕНА, minor (спека-выравнивание) — версия не на ListBuffer, FR-2 буквально не выполнена

- **Файлы:** `docs/specs/S-061-buffer-lists.md` FR-2 («Каждая поверхность
  строит ListBuffer … версия — текст снимка»);
  `app/src/main/java/com/example/andromacs/feature/versions/FileVersionsScreen.kt:402-417`
  (`VersionCursor` + `ListMotionDocument(text.lines(), text.endsWith("\n"))`).
  В diff диапазона версия НЕ тронута (проверено: `git diff a126627^..HEAD
  -- feature/versions/` пуст).
- **Оценка:** отклонение ОСОЗНАННОЕ и обоснованное в контракте T-353
  (§ «Решения»: (а) `ListBuffer` по FR-1 не несёт завершающий `\n`, снимок
  версии — файловый текст с ним; (б) C-n/C-p версии — визуальные строки,
  паритет редактора T-273/T-316; перенос сломал бы санкционированное
  поведение). Семантика контракта S-061 (символьный point/mark, регион,
  M-w→ring+point в конце копии, тап→point, страницы, C-g, пустой регион
  no-op) выполнена T-316 и подтверждена `VersionCursor.kt:15-54` +
  существующими тестами `VersionViewScreenTest`. Кодового дефекта нет.
- **Репродьюсер (статический):** `grep -n "ListBuffer" app/src/main/java/com/example/andromacs/feature/versions/`
  → пусто; FR-2 требует «каждая поверхность». Расхождение буквы спеки и
  кода — зафиксировать.
- **Решение:** amend S-061 FR-2 (явное исключение версии: trailing `\n` +
  визуальные строки T-273, модель T-316) ЛИБО принятие отклонения решением
  владельца на гейте T-354. Правка кода не требуется и не рекомендуется
  (R-DISCIPLINE: сломает паритет T-316/T-273).

---

## Новые находки

### D-1 — major — повестка: reanchor point при week-shift+reload читает «гибридный» previous-layout (регрессия S-053 FR-8)

- **Файлы/строки:**
  `app/src/main/java/com/example/andromacs/feature/agenda/AgendaViewModel.kt:598-609`
  (`shiftWeek`: `_state.value = next` с НОВЫМ weekOffset ДО refresh),
  `:350` (refresh мутирует today/now до загрузки), `:384-397`
  (`reanchored(previous = _state.value, …)`), `:795-832`
  (`reanchorPoint`: `prevBuffer = bufferOf(previous)` → `positionOf(previous.point)`).
- **Механика:** `previous.point` — offset в БУФЕРЕ, который был на экране
  (старый weekOffset/today/now + старые groups). Но `previous` на момент
  reanchor уже содержит НОВЫЙ weekOffset (shiftWeek записал его до
  refresh) и/или новые today/now (refresh записал их до загрузки), при
  СТАРЫХ groups. `bufferOf(previous)` строит гибридную раскладку, которой
  на экране не было; `positionOf(previous.point)` проецирует offset на
  НЕПРАВИЛЬНУЮ строку/заголовок → reanchor следует за чужой identity
  (ветка 1/2) либо клампит offset (ветка заголовка). Старый код
  (`withReanchoredCursor`, `git show a126627^`) резолвил `previous.cursorKey`
  — строковый ключ, НЕ зависящий от раскладки, — и был иммунен. Регрессия
  публичного поведения reanchor (S-053 FR-8), которое S-061 FR-3 обязуется
  сохранить «через проекцию offset→строка».
- **Триггер:** `f`/`b` (неделя) всякий раз, когда меняется loaded span
  (каждый шаг вперёд и шаг назад со сужением — `maxOf(1, offset+1) !=
  loadedWeekSpan`), point на строке THIS_WEEK/датированной строке «Дат».
  Вариант того же корня: обычный refresh (index-pass) — today/now
  мутированы до загрузки, now-линия «Дат» сдвигается → проекция offset
  плывёт на grid-строки.
- **Репродьюсер (JVM, `AgendaViewModelTest`/`AgendaCursorContractTest`):**
  ```
  // WEEK view; repository: 1-й load (weekEnd=today+7) → TODAY=[T],
  //   THIS_WEEK=[W due today+3], NO_DATE=[N]; 2-й load (weekEnd=today+14)
  //   → + W2 due today+9.
  viewModel.refresh(); advanceUntilIdle()
  viewModel.setViewMode(WEEK)
  viewModel.setPoint(buf.offsetOf(rowLine(W), 0))   // point на W
  viewModel.nextWeek()                               // span 1→2 → refresh
  advanceUntilIdle()
  // ОЖИДАНИЕ (паритет старого cursorKey-reanchor): W в неделе 1 не
  //   отображается → ordinal-кламп: point на 2-й строке задач новой
  //   раскладки (W2), mark снят.
  // ФАКТ: гибридный previous (weekOffset=1 + старые groups) не содержит
  //   THIS_WEEK-строк; offset W проецируется на строку N → reanchor
  //   следует за N (sameKey найден) → point на NO_DATE-строке N.
  ```
- **Фикс:** reanchor должен читать previous-раскладку КАК ОНА БЫЛА на
  экране: в `shiftWeek` передавать `previous` (старый offset) в refresh
  явно, либо не мутировать `_state.value` до reanchor (вычислять
  reanchor от сохранённого снимка), либо в `reanchorPoint` резолвить
  identity по ключу строки, сохранённому до мутации. Минимально:
  `refresh(previousForReanchor: AgendaUiState? = null)` — shiftWeek
  передаёт снимок до смены offset. Страж — JVM-тест выше.

### D-2 — minor — повестка: обработчики команд читают composition-снимок `state` вместо живого VM (серия инъекций)

- **Файлы/строки:**
  `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt:1031-1032`
  (`copyRegionCommand`: `bounds` из `state.mark`/`state.point`),
  `:667-676` (`openRowAtCursor`: `buffer.rowOf(state.point)`),
  `:1266` (`ime-kill-ring-save`: гейт `state.mark != null`).
- **Механика:** `state` — параметр композиции, захваченный замыканием
  `onHostCommand`; KeyHost обновляет колбэк через
  `rememberUpdatedState`+`SideEffect` (`ui/keys/KeyHost.kt:294-302`) — т.е.
  замыкание ПОСЛЕДНЕЙ рекомпозиции. При серии инъекций в одном кадре
  VM-состояние уже ушло вперёд, `state` в замыкании — прежний. Текст копии
  ЖИВОЙ (`regionText()` → `viewModel.regionText()`, `AgendaScreen.kt:385`)
  — копия верна; но: (а) `bounds.second` устаревший → `onSetPoint` ставит
  point НЕ в конец копии (нарушение S-059 FR-4 при обратном выделении /
  autorepeat C-f+M-w); (б) RET в том же кадре после движений открывает
  строку под УСТАРЕВШИМ point; (в) IME `M-w` сразу после C-SPC в burst
  молча не копирует (гейт видит mark==null). Класс F-2, но слабее: копия
  не теряется (текст живой), страдает постановка point/выбор строки.
  Outline-аналоги (`openMenuAtPoint`, `jumpAtPoint` occur, `openAtPoint`
  search) читают живые делегаты — повестка отстаёт от канона пакета.
- **Репродьюсер (instrumented, `AgendaScreenTest`, без waitForIdle между клавишами):**
  ```
  setRegionContent(3 строки, killRing = ring)
  // обратное выделение burst'ом:
  performKeyInput(N); performKeyInput(N)            // point на Row2
  performKeyInput(SPACE, ctrl = true)               // mark = Row2
  performKeyInput(P); performKeyInput(P)            // point на Row0
  performKeyInput(W, alt = true)                    // M-w в том же кадре
  composeRule.waitForIdle()
  // ОЖИДАНИЕ: ring.head() == текст Row0..Row2 (живой — верно),
  //   point == rowOffset(Row2) (конец копии = mark).
  // ФАКТ: копия верна, но point == rowOffset(Row0) — bounds из
  //   устаревшего state (mark в снимке ещё null → onSetPoint не вызван).
  ```
  RET-вариант: `performKeyInput(N); performKeyInput(ENTER)` без idle →
  открывается строка под старым point (ассерт по журналу `ui.agenda.row.open`
  / открытому файлу).
- **Фикс:** живые делегаты VM в обработчиках: `viewModel.regionBounds()`
  для bounds, `viewModel.cursorEntry()` для RET (уже используется в
  `onTodoAtCursor`), `viewModel.markActive` для IME-гейта. Паттерн T-353.

### D-3 — minor — occur/поиск: base-AnnotatedString строки пересобирается на КАЖДОМ keystroke для всех видимых строк (FR-5/NFR-2)

- **Файлы/строки:**
  `app/src/main/java/com/example/andromacs/feature/occur/OccurScreen.kt:1000`
  (`val base = highlightedText(...)` — без remember; комментарий «base
  стабилен» неверен),
  `app/src/main/java/com/example/andromacs/feature/search/SearchScreen.kt:915`
  (`ContentResultRow`), `:1025` (`SearchResultRow`, `highlightedTitle`).
- **Механика:** item-лямбда LazyColumn читает `point` (`buffer.rowOf(point)
  == index`) → каждый keystroke рекомпозирует ВСЕ видимые строки; в каждой
  `highlightedText`/`highlightedTitle` строит новый base-AnnotatedString
  (append + цикл спанов). `display = remember(base, …)` попадает по
  структурному equals и спаны point/региона не пересобираются, но
  construction base — O(viewport) на keystroke. FR-5: «на keystroke
  пересобираются одна-две строки, не список»; NFR-2: «без дублирования
  AnnotatedString на каждый keystroke». Повестка/outline базы мемоизированы
  (`rowText`/`rawRow` в remember) — канон пакета; occur/поиск от него
  отстают. Impact низкий: occur ≤1000 строк, viewport ~15-20 строк, спанов
  на строку мало; аллокации, не перф-база.
- **Репродьюсер (статический + сценарий):** grep «val base = highlightedText»
  / «val title = highlightedTitle» — вызов вне remember. Динамический
  страж (Robolectric/instrumented): счётчик рекомпозиций строки
  (`SideEffect { recompositions++ }` в тестовом harness) + серия C-f без
  смены данных: ожидаемо — пересборка display только строки под point;
  факт — base конструируется на каждой видимой строке каждый keystroke
  (можно ассертить через alloc-трекинг `Debug.startAllocCounting` либо
  вынесением highlightedText в remember и сравнением).
- **Фикс:** `val base = remember(match.text, match.spans, findHighlights,
  currentHighlight) { highlightedText(...) }` (поиск — аналогично по
  ключам headline/query/mode). Не рефакторинг «заодно»: это выполнение
  FR-5/NFR-2 на затронутых поверхностях.

---

## Таблица находок

| ID | Severity | Файл:строка | Суть | Репродьюсер |
|---|---|---|---|---|
| F-1 | major | AgendaViewModel.kt:749 + AgendaScreen.kt:1023; OutlineScreen.kt:1315 | Пустой регион (mark==point) копируется: `clipboard.setText("")` затирает системный буфер + mark снят — против S-059 §8 no-op (ring защищён guard-ом `KillRing.push`) | C-SPC → M-w без движения; ассерт clipboard не изменён / mark остался / баннер (JVM: `regionText()==null`; instrumented/Robolectric — паттерн `emptyRegion_mwIsNoOp` T-353) |
| F-2 | major | OutlineScreen.kt:1261-1263, 1315-1321 | `copyRegionCommand` читает stale `remember(mark,point)`-проекцию: burst клавиш → копии нет / не тот фрагмент | Robolectric: C-SPC + 5×C-f + M-w БЕЗ waitForIdle → ожидаемо `ring.head()=="* TOD"`, факт ring пуст + no-mark баннер |
| F-3 | minor | S-061 FR-2 vs FileVersionsScreen.kt:402-417 | Версия сознательно не на ListBuffer (trailing `\n` + визуальные строки T-273/T-316); буква FR-2 не выполнена | grep ListBuffer в feature/versions/ → пусто; amend спеки либо решение владельца на гейте |
| D-1 | major | AgendaViewModel.kt:598-609, 350, 384-397, 795-832 | Reanchor при week-shift+reload проецирует offset на гибридный previous-layout (новый weekOffset + старые groups) → point следует за чужой строкой; регрессия key-based reanchor S-053 FR-8 | JVM: WEEK, point на THIS_WEEK-строке W, nextWeek+reload → ожидаемо ordinal-кламп на W2, факт point на NO_DATE-строке N |
| D-2 | minor | AgendaScreen.kt:1031-1032, 667-676, 1266 | Обработчики читают composition-снимок `state` (bounds копии, RET-строка, IME-гейт) — burst → point не в конце копии / RET открывает старую строку / IME M-w молчит | Instrumented burst без idle: обратное выделение + M-w → копия верна, point на старом конце; N+ENTER без idle → старая строка |
| D-3 | minor | OccurScreen.kt:1000; SearchScreen.kt:915, 1025 | Base-AnnotatedString видимых строк пересобирается на каждом keystroke (FR-5 «1–2 строки», NFR-2); комментарий «base стабилен» неверен | Статический grep + recomposition/alloc-страж в harness на серии C-f |

---

## Покрытие AC-1…AC-6 спеки тестами пакета

| AC | Статус | Чем покрыт (проверено по коду тестов) | Пробелы |
|---|---|---|---|
| AC-1 (ListBuffer JVM, пустой/границы/регион через строки, обратимость) | ✅ | `ListBufferTest` 7 тестов: обратимость на 8 буферах (вкл. пустой, одну строку, Unicode, 50 строк), клампинг, регион через строки с `\n`, последняя строка без `\n`, `lineLength` пустого (страж T-353). Мутационный контроль заявлен в T-351 (сдвиг границы → 5/6 красных) — НЕ перепроверялся | — |
| AC-2 (C-SPC+движение+M-w символьный фрагмент в ring; баннер в символах; instrumented) | ⚠️ частично | Повестка: `AgendaScreenTest.region_*` (modeline-символы, reverse-M-w D-1, spans заголовков D-2), `AgendaMarkRegionTest` (JVM), `SharedKillRingFlowTest` (символьный регион, +n миграция). Outline: Robolectric `markRegionCopy…`/`killRingSave_withoutMark…`. Occur/clocktable/поиск: `markRegionCopy…`, `reverseRegionCopy…`, `emptyRegion_mwIsNoOp` ×3 | **F-1**: пустой регион no-op не покрыт и не реализован на повестке/outline; **F-2**: burst-страж копии есть только в occur, outline замаскирован waitForIdle |
| AC-3 (тап→point, двойной/RET→открытие; instrumented обеих поверхностей) | ✅ (с оговоркой) | Повестка instrumented: `itemTap_opensFileWithoutFocus` (doubleClick), `ret_opensTheRowUnderTheCursor…`, `cursor_rowUnderCursorIsSelected`. Outline: Robolectric `singleTap_doesNotOpenMenu_doubleTapOpens`, `singleTap_movesPoint…RetOpensIt`, `ret_opensTheMenuOfTheRowUnderPoint` + 2 instrumented IME. Occur/поиск instrumented: `tapMatch_placesPointWithoutJumping`, `resultTap_placesPointWithoutOpening`, `ret_…` | Outline-тапы — Robolectric (канон T-352 контракта), не instrumented: буква AC-3 «instrumented обеих поверхностей» покрыта по существу (реальный Compose UI), зафиксировано как санкционированная интерпретация контракта |
| AC-4 (occur/clocktable/поиск/версия point/mark/регион; фокус поля; clocktable скролл) | ✅ | `OccurScreenTest` (motionKeys, pageClamp, ret, region×3), `ClocktableScreenTest` (motionEnd_scrollsToPointBelowTheFold, nextLine_scrollsTheReportStepwise, tap+region, leadingBlankLine, blankTable_markIsInert, pageClamp, reverse), `SearchScreenTest` (queryFocus_lettersDoNotMovePoint, ctrlG_leavesTheQueryField, contentScope_copy, pageClamp, reverse). Версия — существующий `VersionViewScreenTest` (T-316, прогон заявлен T-353; в diff не менялся) | — |
| AC-5 (перф-базы, Maestro 43/43, check.sh/connected) | ⏳ гейт T-354 | В этом ревью НЕ проверялось (запрет прогонов). Maestro-миграция диапазона проверена статически: 35/37/39/80/98/99/fold_persist → `tapOn`+`pressKey ENTER`; заголовки секций 75/85 и long-press флоу не тронуты — соответствует плану T-352/T-353 | Перф-замеры T-353 поверхностей (occur/поиск/clocktable) — в объём AC-1 гейта (наблюдение 5 ревью T-353) |
| AC-6 (журнал ui.<screen>.key, testTags, строковые курсоры удалены) | ✅ | Журнал: повестка — ручной (`move`/`copyRegionCommand`/`setMarkCommand`/`pageCursor`/ret, `journalCommands=false`; пустой буфер не журналируется), outline/occur/clocktable/поиск — хост (`journalCommands=true`; журнал резолва до диспетчера — паритет T-329, наблюдение M81 D-2, не регрессия); имена = logName EmacsMotion / реестр M-x. testTags `agenda-row-*`/`outline-row-*`/`occur-match-*`/`search-result-*`/`clocktable-table` сохранены (проверено по рендеру). `AgendaCursor` удалён из AgendaLayout.kt, `ui/list/ListCursor.kt` + `ListCursorTest.kt` удалены; grep по `app/src` — только комментарии/имена тест-классов | — |

---

## Проверка отложенных находок (не шире ли заявленного)

- **D-3/D-4 T-353 (dogfood M83):** пределы спан-каретки за ellipsis
  maxLines=2 и при point==length/пустой строке. Подтверждено по коду:
  occur `maxLines=2` (`OccurScreen.kt:1049`), поиск `maxLines=2`
  (`SearchScreen.kt:955, 1082`), каретка `coerceIn(0, length-1)`
  (`BufferRowVisuals.kt:43`). **Тот же класс проявляется и на повестке**
  (`maxLines=1` + Ellipsis, `AgendaScreen.kt:2287-2288, 2367-2368`) — это
  НЕ новая находка (класс D-8 T-352 санкционирован), но dogfood-чек-лист
  T-354 должен покрыть ellipsis-предел и повестки/поиска, не только occur.
  Арифметика тапа/копии за ellipsis верна (буфер несёт полный текст).
- **D-7 T-352 (мониторинг гейта):** гонка tapOn+ENTER с отложенным onClick
  (`combinedClickable` double-tap timeout). Область отложенного совпадает:
  Maestro 37/99 — единственный результат, point=0 уже на нужной строке
  (гонка не влияет, комментарий в флоу верен); 35/39/80/98/fold_persist —
  тап по потенциально НЕ первой строке + ENTER: гонка существует,
  отложена с мониторингом (при флейке — ретрай + semantics-маркер point).
  В продукте search/occur гонка устранена (фокус на тап-down, D-1 T-353);
  outline/повестка point ставится отложенным onClick — область D-7 не
  расширена.
- **D-8 T-352:** каретка на конце строки/пустой строке —
  `BufferRowVisuals.withPointRegionSpans` (пустая строка без спана,
  point==length крыт последний символ) — санкционированный предел,
  не дублируется.

## Наблюдения (вне дефектов)

1. **Буфер повестки строится дважды** (экран remember + VM-кэш,
   `AgendaScreen.kt:583` / `AgendaViewModel.kt:208-221`) — документированное
   решение T-352 («идентичны по построению»); NFR-2 «строки один раз»
   буквально — две проекции на смену данных, на keystroke ни одной.
   Дублирование ограничено (1413 строк), перф-замер гейта покажет.
   Синхронизация locale/заголовков защищена `updateLocale` (D-6 T-352).
2. **Двойной тап открывает СВОЮ строку** (occur/поиск/outline/повестка),
   не «строку под point» буквально FR-4 — осознанная интерпретация T-353
   (§ «Решения»: onClick при двойном тапе не срабатывает, point мог
   остаться на другой). Семантика «открыть то, что тапнул» — как прежний
   короткий тап; зафиксировано контрактом, не дефект.
3. **C-g поиска при активном mark** сначала снимает mark, фокус поля
   покидает вторым C-g (`SearchScreen.kt:375-384`) — единый приоритетный
   паттерн всех поверхностей (панель → mark → фокус); dogfood-сценарий 4
   (mark не ставился) не затронут. UX-нюанс, не нарушение FR-6.
4. **Outline point/mark не переживают выход с экрана** (hoisting в
   remember, санкционировано кругом 4 T-352); повестка — в VM (переживает,
   reanchor по identity). Асимметрия санкционирована контрактами.
5. **Clocktable: пересборка AnnotatedString всего отчёта на keystroke**
   (`ClocktableScreen.kt:729-770`) — прямо санкционировано FR-5 («один
   Text — спаны по всему тексту»); отчёт ограничен, не дефект.
6. **Запрещённые зоны не тронуты** (проверено `git diff --stat` по путям):
   `feature/versions/`, `core/keys/`, `ui/keys/` — пусто; в `core/` изменён
   только `core/editor/ListBuffer.kt` (+ тест). Save-pipeline/ADR-0023,
   Back-диспетчер ADR-0019, isearch-reveal T-333 (эффект reveal в
   ClocktableScreen сохранён, стражи `isearchReveal_*` заявлены зелёными)
   — без правок.
7. **Mark повестки переживает навигацию** (VM activity-scoped): обычный
   тап-открытие/RET снимает mark ДО ухода (`handleRowTap`,
   `AgendaScreen.kt:654`), но «открыть с фокусом» из меню и M-x-команды —
   нет; при возврате регион активен. Буква S-059 §8 «смена экрана с
   активным mark → mark сброшен» для повестки не выполнена, НО это
   паритет старого кода (`git show a126627^:…AgendaScreen.kt:595` — та же
   ветка `if (!focus) onClearMark()`), дизайн T-315/S-053 (point/mark в
   VM переживают навигацию) — НЕ регрессия пакета. Hoisted-поверхности
   (outline/occur/clocktable/поиск) mark при выходе теряют (§8 выполнена).
   Выравнивание повестки — отдельное решение владельца, вне объёма M83.

---

## Вердикт

- **blocker: 0**
- **major: 3** — F-1 (пустой регион копируется, повестка+outline),
  F-2 (stale regionBounds outline), D-1 (reanchor week-shift+reload).
- **minor: 3** — F-3 (FR-2 vs версия, amend/решение владельца),
  D-2 (stale composition-чтения повестки), D-3 (base-спаны occur/поиск
  на keystroke).

**Blocking для закрытия M83 по коду:** F-1, F-2, D-1. Все три — локальные
фиксы по уже реализованным в пакете канонам (T-353 guard пустого региона +
живые делегаты; key-based/снимочный reanchor повестки). После фиксов —
стражи-репродьюсеры из таблицы (JVM ×2, instrumented/Robolectric ×3) и
повторный прогон затронутых классов. F-3 — amend спеки либо решение
владельца на гейте (код не править). D-2/D-3 — рекомендуется починить
до/на гейте (не блокируют).

Закрытие M83 гейтится **T-354**: перф до/после (вкл. T-353 поверхности и
память 400k), visual light/dark, Maestro 43/43, check.sh/connected/check-90,
деплой + dogfood (тап/двойной тап, регион, M-w, поиск, clocktable;
ellipsis-предел повестки/поиска — см. проверку отложенных). Эти прогоны
в данном ревью НЕ выполнялись.

**Положительное (подтверждено по коду):**
- `ListBuffer`: обратимость offset↔position на всех достижимых offset-ах
  (вкл. `\n`-позиции), арифметический `length`/lazy `text` (NFR-1 outline
  400k), клампинг границ, пустой буфер inert во всех поверхностях (§8).
- Пересборка буфера — только по ключам данных/раскладки (remember/VM
  LayoutKey); keystroke не пересобирает список; спаны — 1–2 строки
  (повестка/outline), clocktable — санкционированный whole-text.
- SCROLL_UP/DOWN исключены из резолва движений на ВСЕХ четырёх
  list-поверхностях (урок круга 3 T-352 применён консистентно); страницы
  клампят point к видимой строке с живыми проекциями
  (`rememberUpdatedState`, D-4 T-352 / D-2 T-353).
- FR-6 поиска структурно защищён (`panelOwned = queryFocused ||
  mxSheetOpen` → PANEL-карта Unbound) + мгновенный возврат фокуса на
  тап-down (D-1 T-353) + страж `queryFocus_lettersDoNotMovePoint`.
- Тап→offset: пассивный Initial-pass захват + `TextLayoutResult`,
  ellipsis-сдвиги outline в обе стороны согласованы со спанами;
  truncate-режим учитывает скролл через window-координаты textBounds.
- Журнал FR-7: имена команд = реестр M-x/logName, source=hardware|ime,
  boundary-маркер на краях, пустой буфер повестки не журналируется;
  testTags строк сохранены; строковые курсоры удалены (AC-6).
- Maestro-миграция консистентна (tapOn+ENTER; doubleTapOn не работает с
  combinedClickable — урок зафиксирован); заголовки секций/long-press/
  pending-тапы не тронуты.

## Честно: что НЕ проверял

- **JVM/instrumented/Robolectric-тесты** — НЕ прогонял (запрет по условию:
  гейт T-354 параллельно). Зелёность наборов принимается по task-истории
  как утверждение автора, НЕ верифицировано независимо. Репродьюсеры
  находок описаны, не исполнены.
- **Перф-базы docs/11 (повестка 1413, outline 400k, скролл), память 400k,
  visual light/dark, Maestro 43/43, check.sh/check-90** — не проверял
  (гейт T-354). D-3 (base-спаны) и наблюдение 1 (двойной буфер повестки)
  требуют перф-подтверждения на гейте.
- **Реальное устройство / аппаратный autorepeat / IME-гонки** — статически
  (по коду), не эмпирически; F-2/D-2 burst-сценарии проверены только
  анализом механики Compose-рекомпозиции.
- **Версия (T-316) и редактор** — вне диапазона diff; читались как канон
  (VersionCursor, ListMotionDocument). Замечания по ним — не дефекты
  пакета.