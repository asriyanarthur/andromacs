# Ревью T-307 — «курсор не уезжает за экран при проходе сетки времени»

- **Дата:** 2026-12-06
- **Предмет:** `1e9ac40` — только agenda-часть (T-307). Глифы T-306 и
  `IconGlyphCoverageTest` из того же коммита **не ревьюировались** (покрыто
  [S-056](S-056-review-monospace-everywhere.md)).
- **Вход:** контракт T-307 (AC-1…AC-5), S-053 FR-6/FR-8/FR-9 (автоскролл,
  живучесть курсора, вход), `git show 1e9ac40 -- …/feature/agenda/`,
  `AgendaScreen.kt`, `AgendaLayout.kt` (`AgendaCursor`), `AgendaLayoutTest`,
  `AgendaCursorFocusTest`/`AgendaScreenTest`.
- **Ревьюер:** независимая сессия (R-REVIEW-IND), история реализации не
  передавалась.
- **Итог:** круг 1 — 0 blocker, 1 major, 5 minor; круг 2 — 0/0/0
  (все замечания закрыты, см. раздел «Круг 2»).

## Blocker

Нет.

## Major

### D-1. Тесты не ловят удаление самой правки: «убери фикс» — всё зелёное

- **Где:** `AgendaScreen.kt:667–685` (проверка перед `animateScrollToItem`) и
  `AgendaLayoutTest.kt` (три новых теста).
- **Что не так:** все новые JVM-тесты проверяют только чистую функцию
  `AgendaCursor.isAdjacentRowStep`. Решение «нужен ли скролл» живёт в
  `LaunchedEffect` композабла и не покрыто ничем: если вернуть прежнюю строку
  `kotlin.math.abs(index - previous) == 1` (index — индекс элемента, дефект
  T-307) и оставить функцию на месте, JVM-набор остаётся зелёным. AC-1
  («unit-тест: при переходе между строками, разделёнными N элементами сетки,
  скролл нужен») формально закрыт лишь наполовину: проверено «функция
  считает смежность», а не «скролл нужен». Instrumented-набор в коммите не
  менялся (`AgendaScreenTest` уже покрывает только 80 untimed-строк без
  сетки — `cursor_movesTheListSoTheRowStaysVisible`), т.е. сквозной сценарий
  «`n`/`p` через `now` и часовые линии» нигде не зафиксирован.
- **Репро:** заменить в `AgendaScreen.kt:679–681` условие на
  `index >= 0 && previous >= 0 && kotlin.math.abs(index - previous) == 1` →
  `./gradlew :app:testDebugUnitTest --tests "*AgendaLayout*" --tests "*AgendaCursor*"`
  → 46/46 зелёные. Регрессия T-307 не обнаружена.
- **Ожидаемое исправление:** вынести решение о скролле в чистую функцию
  (например, `AgendaCursor.shouldScroll(items, previousKey, currentKey, wasKnown)`)
  и вызывать её из `LaunchedEffect` — тогда JVM-тест покрывает именно
  поведение экрана; либо (в дополнение) unit-тест, который на паре строк
  через сетку утверждает `abs(itemIndexOf(a) - itemIndexOf(b)) > 1` **и**
  `isAdjacentRowStep(a, b)`, т.е. явно исключает старый предикат. Желателен и
  instrumented-тест по образцу `cursor_movesTheListSoTheRowStaysVisible`, но с
  timed-строкой и `now` между строками.

## Minor

| ID | Дефект | Где | Статус/ожидание |
|---|---|---|---|
| D-2 | `cursor_stepAcrossTheTimeGridIsStillAdjacent` — вакуумная проверка: не вызывает `isAdjacentRowStep` и не сравнивает две строки, только структуру (`items.size > 3`, `itemIndexOf > 1`). Дублирует `dates_addsTheTimeGridOfTodayOnlyWhenTheWeekHasTimedRows` (строки 178–197) более слабыми утверждениями; имя обещает проверку автоскролла | `AgendaLayoutTest.kt:57–74` | Удалить или заменить на реальную пару строк: 9:00 и 15:00 + `now`, утверждение `itemIndexOf`-разрыва > 1 при `isAdjacentRowStep == true` |
| D-3 | Мёртвый код: `AgendaCursor.itemIndexOfRow` не вызывается нигде (экран использует `itemIndexOf`, контракт п.2 тоже говорит `itemIndexOf`); KDoc противоречит телу — «Position of [key] among the **rows**», а возвращается индекс в `items`, имя читается как «индекс строки среди элементов» | `AgendaLayout.kt:513–528` | Удалить функцию (для Row-ключа `itemIndexOf` и так даёт индекс элемента) |
| D-4 | `previousKey` не сбрасывается, когда `state.cursorKey == null` (ранний `return@LaunchedEffect`) → после «пустого» состояния (фильтр скрыл всё / ошибка) и возврата списка курсор встаёт на первую строку, а устаревший `previousKey` может оказаться соседней строкой — прокрутка на событии, которое контракт п.3 запрещает запускать. Тот же корень: `lastCursorIndex` теперь только флаг «предыдущий известен» и дублирует `previousKey != null` | `AgendaScreen.kt:668` | В ветке `null` сбрасывать `previousKey = null` и `lastCursorIndex = -1`; флаг «известен» брать из `previousKey` |
| D-5 | AC-3 называет несуществующие числа: `AgendaCursorFocusTest` на этом коммите содержит **14** `@Test`, а не 20; фактические instrumented-наборы — 83 + 14 + 6 = 103, в сообщении коммита — «97/97». Критерий приёмки не проверяем по документу | `docs/tasks/T-307-…md:44`, сообщение `1e9ac40` | Привести AC-3 и сообщение к фактическим числам (83/14/6) |
| D-6 | Форматирование: комментарий T-305 приклеен к строке сигнатуры (`fun dates_…() {        // T-305: …`, 134 символа), пустая строка между сигнатурой и комментарием потеряна (регрессия именно этого diff); в `AgendaLayout.kt` — полное имя `kotlin.math.abs` при том, что в `OutlineScreen`/`EditorScreen` он импортируется | `AgendaLayoutTest.kt:114`, `AgendaLayout.kt:510` | Вернуть перенос строки и импорт `kotlin.math.abs` |

## Проверено и корректно

- **Смежность по строкам (контракт п.1).** `isAdjacentRowStep` сравнивает
  `indexOf` (= порядковый номер среди `Row`), а не индекс элемента; часовые
  линии и `now` шаг не разрывают: для строк 9:00 и 15:00 с `now=13:15`
  индекс элемента расходится на 7+, а шаг по строкам — 1 (в обе стороны).
  Тест `cursor_isAdjacentRowStepComparesRowsNotItems` это ловит: при подмене
  тела функции на старый предикат он красный (проверено по построению
  раскладки и утверждениям теста).
- **Цель скролла (п.2).** `animateScrollToItem(AgendaCursor.itemIndexOf(…))` —
  индекс элемента строки в `LazyColumn` (у `Row` ключ уникален: `dates/day/
  section`+`file:line` в `lazyKeyOf`), а не номер строки среди строк.
  `itemIndexOfRow` не используется, поэтому цель скролла не подменена.
- **Прежние правила (п.3).** Вход: `previousKey == null` и
  `lastCursorIndex == -1` → нет скролла; смена вида/недели: отдельный эффект
  сбрасывает оба и делает `scrollToItem(0)`; фильтр/перезагрузка, где строка
  курсора исчезла: `reanchor` возвращает новый ключ, старого ключа в
  `items` нет → `indexOf == -1` → `false`; перестройка с сохранением ключа:
  порядковые номера равны → `abs == 0` (это даже строже прежнего правила).
  Смена фильтра с сохранением строки курсора — тот же ключ → без скролла.
- **Границы FR-2 (п.4).** На первой/последней строке `move` возвращает тот же
  `cursorKey`, `LaunchedEffect` не перезапускается — скролла нет.
- **WEEK/LIST.** Сетки там нет, шаг по строкам совпадает с шагом по элементам
  (регрессии нет); переход через заголовок дня/секции теперь прокручивает —
  это соответствует FR-6 «курсор всегда виден» и не нарушает запретов T-307.
- **Мусор.** Отладочных логов/`println` нет; новых импортов в
  `AgendaLayout.kt` нет; `import FontFamily` в `AgendaScreen.kt` относится к
  части T-306 и вне предмета. Публичный API `AgendaCursor` расширен только
  функциями (совместимо).

## Прогоны

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest --tests "*AgendaLayout*" --tests "*AgendaCursor*"
```

- `BUILD SUCCESSFUL`; `AgendaLayoutTest` 34/34, `AgendaCursorContractTest`
  12/12, 0 падений.
- Instrumented **не запускались** (эмулятор занят): AC-3, AC-4 и AC-5
  ревьюером не подтверждены — приняты по сообщению коммита.
- Мутационная проверка правки — аналитическая (см. D-1); код при ревью не
  менялся.
- Дерево после ревью: только добавленный этот отчёт (`git status` чист до
  него).

## Круг 2 (2026-12-06, ветка поверх `1e9ac40`)

- **Предмет:** исправления D-1…D-6 после круга 1 (коммит — отдельным
  `fix(agenda): замечания ревью T-307 …`).
- **Метод:** чтение diff/кода, JVM-прогон, instrumented-прогон на
  `emulator-5554`, мутационная проверка нового сквозного теста.
- **Итог круга 2:** 0 blocker, 0 major, 0 minor — все замечания закрыты.

| ID | Статус | Чем закрыт |
|---|---|---|
| D-1 | закрыт | решение о скролле вынесено в чистую `AgendaCursor.shouldScroll` (`AgendaLayout.kt`), экран вызывает её; JVM-тест `cursor_shouldScrollOnlyFollowsAStepToANeighbouringRow` покрывает её напрямую; `cursor_isAdjacentRowStepComparesRowsNotItems` явно утверждает `abs(itemIndexOf(9:00) − itemIndexOf(15:00)) > 1` при `isAdjacentRowStep == true`, т.е. старый предикат краснеет; добавлен сквозной `AgendaCursorFocusTest#cursor_scrollsAcrossTheTimeGridSoTheNextRowStaysVisible` (144 timed-строки, `now=13:15` между 13:10 и 13:20, list вверху, `n` → строка 13:20 видна). **Мутация:** при возврате item-index-предиката в `shouldScroll` сквозной тест красный (проверено), после восстановления — зелёный |
| D-2 | закрыт | вакуумный `cursor_stepAcrossTheTimeGridIsStillAdjacent` удалён; пара 9:00/15:00 + `now` перенесена в `cursor_isAdjacentRowStepComparesRowsNotItems` с реальным разрывом индексов |
| D-3 | закрыт | мёртвый `AgendaCursor.itemIndexOfRow` удалён |
| D-4 | закрыт | при `state.cursorKey == null` эффект сбрасывает `previousKey = null`; `lastCursorIndex` удалён — «предыдущий известен» = `previousKey != null` |
| D-5 | закрыт | AC-3 в T-307: `AgendaScreenTest` 83/83, `AgendaCursorFocusTest` 15/15; сообщение коммита круга 2 использует эти числа |
| D-6 | закрыт | в `AgendaLayoutTest` восстановлен перенос строки у `dates_pastBodyRowIsNotPrintedOnTheTodayLine`; в `AgendaLayout.kt` — `import kotlin.math.abs` |

**Прогоны круга 2:**

- JVM `:app:testDebugUnitTest --tests "*AgendaLayout*" --tests "*AgendaCursor*"`
  — `BUILD SUCCESSFUL`, `AgendaLayoutTest` 34/34, `AgendaCursorContractTest`
  12/12.
- instrumented: сквозной `cursor_scrollsAcrossTheTimeGridSoTheNextRowStaysVisible`
  и `cursor_movesTheListSoTheRowStaysVisible` — 2/2; полный прогон —
  `AgendaScreenTest` 85/85, `AgendaCursorFocusTest` 15/15,
  `EditorScreenTest` 69/69 (169/169).
- Мутация `shouldScroll` → item-index: сквозной тест `FAILED` (1 failure),
  восстановлено → зелёный.
