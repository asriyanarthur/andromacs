# Ревью T-335 круг 2 (дельта) — закрытие D-1..D-4 и регрессии закрытия

- **Роль:** независимый ревьюер (R-REVIEW-IND), свежий контекст.
- **Дата:** 2026-12-08.
- **Объект:** незакоммиченный diff рабочего дерева (13 файлов, +451/−24) + untracked `docs/tasks/T-335-yank-narrowed-crash.md`.
- **Вход:** контракт T-335, отчёт круга 1 (`T-335-round1-review.md`), S-017 (FR-3/FR-4 c амендом T-335, FR-5/FR-8), S-059 FR-5, сам `git diff`. История реализации не запрашивалась.

## Метод

1. Diff снят `git diff` (shell ревьюера ограничен `git diff*`/`git log*`/`git show*`; прогонов нет — read-only).
2. Окружающий код прочитан (не менялся): `EditorViewModel` (`applyMxEdit`, `shiftNarrowingForMxEdit`, `replaceRange`, `yank`/`yankPop`/`setMark`, `revalidateWindow`, `lineOfAbsoluteOffset`, вызовы M-x/query-replace), `EditorBuffer.windowText`, `EditHistory.record` (возвращает тот же instance — координаты `next` и `updated` не расходятся), `KillRing` (push/head/older), `EditWindowController` (клампы — по отчёту круга 1, код не тронут).
3. Граничные кейсы пересчитаны вручную по строкам/смещениям (LF-пространство `editableText`).
4. Числа гейтов приняты как заявленные, сверены арифметически по diff (D-4).

Промежуточное состояние круга 1 в git не зафиксировано (diff снят к HEAD); поведение кода ДО закрытия восстановлено по описанию в отчёте круга 1 (ранний выход `delta == 0`, граничная ветка `delta > 0`, формула `lineOf(after) + 1`) — это вход сверки, не история реализации.

## Закрытие дефектов круга 1

### D-1 (major) — ЗАКРЫТ

`shiftNarrowingForMxEdit`: ранний выход заменён на `if (delta == 0 && editedEndLineExclusive <= 0) return` — при известном конце правки граничная ветка достижима и при `delta == 0` (`EditorViewModel.kt:1460`, ветка `:1470–1476` с условием `delta > 0 || editedEndLineExclusive > current.endExclusive`). Оконная ветка `applyMxEdit`: guard `(delta != 0 || editedEndLineExclusive > window.endExclusive)` и `editedLine <= window.endExclusive` (`:1418–1424`), конец `maxOf(end + delta, editedEndLineExclusive)`.

Арифметика кейса из отчёта круга 1 (буфер `"* A\n* B\nbody\n* C\n"`, сужение `[1,3)`, point 13, ring `"rowA"`):
- next = `"* A\n* B\nbody\nrowA* C\n"`, lineCount 4 → 4, `delta = 0`; `after = 17`, `after - 1 = 16` → строка 3, `editedEndLineExclusive = 4`;
- `editedLine = lineOf(buffer, 13) = 3 == endExclusive`; guard не выходит (editedEnd 4 > 0); граничная ветка: `delta > 0` false, но `editedEnd 4 > 3` true → `end = max(3 + 0, 4) = 4`, `coerceIn(2, 4) = 4` → сужение `[1,4)`;
- срез `windowText([1,4)) = "* B\nbody\nrowA* C\n"` — содержит `rowA`. ✓
- Оконная ветка (windowed): guard true (4 > 3), `editedLine 3 <= 3` → `setWindow([1,4))`; outer bounds `[1,4)` не клампят. ✓

Остальные ветки guard не сломал (проверено ниже, «Регрессии закрытия»).

### D-2 (major) — ЗАКРЫТ

`replaceRange`: `editedEndLineExclusive = if (after > from) lineOfAbsoluteOffset(next, after - 1) + 1 else 0` (`:1819–1823`) — конец по последнему ВСТАВЛЕННОМУ символу. Обе ветки потребления используют `maxOf(end + delta, editedEndLineExclusive)` (сужение `:1474`, окно `:1422`).

Арифметика (тот же буфер/сужение, point 13):
- ring `"rowA\nrowB\nrowC\n"`: next = `"* A\n* B\nbody\nrowA\nrowB\nrowC\n* C\n"`, lineCount 7, `delta = 3`; `after = 28`, `after - 1 = 27` — `\n` строки 5 (`"rowC"`) → `editedEnd = 6`; `end = max(3 + 3, 6) = 6` → `[1,6)`; срез `"* B\nbody\nrowA\nrowB\nrowC\n"` — нетронутый `"* C"` (строка 6) ВНЕ среза. ✓
- ring `"rowA\nrowB\nrowC"` (слипание): next lineCount 6, `delta = 2`; `after - 1 = 26` — символ `'C'` слипшейся строки 5 `"rowC* C"` → `editedEnd = 6`; `end = max(5, 6) = 6` → `[1,6)` — слипшаяся строка видна. ✓
- Пустая вставка/удаление (`text == ""`): `after == from` → `editedEnd = 0` — прежнее поведение (рост только на `delta`, удаление на границе не двигает). ✓

### D-3 (minor) — ЗАКРЫТ

Тавтология `assertTrue(afterSelection.start >= 0)` удалена. В `SharedKillRingFlowTest` теперь три содержательных ассерта: курсор у конца сужения после `M->` (`atEndSelection.start >= atEndText.length - 1`, строка 313), видимость вставок (`afterText.contains("Row A") && contains("Row C")`, 331), рост среза (`afterText.length > atEndText.length`, 335 — сравнение с длиной ДО цикла `C-y`). Каждый falsifiable на старом коде (невидимая вставка не меняет срез). ✓

### D-4 (minor) — ЗАКРЫТ (арифметически)

- База HEAD: `docs/STATE.md` (старая сторона diff) — «unit 1264/0».
- Новые `@Test` в diff: `EditorViewModelMarkTest` +3 (граница multi-line, D-1 single-line, D-2 trailing-`\n`), `DiagnosticsViewModelTest` +3. Удалений `@Test` в diff нет. Итого +6 JVM.
- `SharedKillRingFlowTest` +1 — androidTest (connected), в unit-счёт правильно не входит; «репро (2/2)» согласуется с 2 тестами класса (1 существующий + 1 новый).
- 1264 + 6 = **1270** = заявлено в контракте («1270/0») и новом STATE. Сходится. ✓ (Пргон не выполнялся — read-only; число принимается как заявленное.)

## Новый дефект

### N-1 | major | `EditorViewModel.kt:1465–1469` (ветка 2 `shiftNarrowingForMxEdit`) | замена, заканчивающаяся на границе конца сужения, оставляет слипшийся хвост НЕвидимым (`C-y` с регионом до point-max; `M-y` после вставки с завершающим `\n`)

Закрытие применило формулу контракта AC-2 `end = max(end + delta, конец правки)` только к граничной ветке (`editedLine == endExclusive`) и окну. Ветка 2 (`editedLine < endExclusive` — правка ВНУТРИ диапазона) по-прежнему считает `end + delta` без `maxOf` с `editedEndLineExclusive`. Для чистой вставки внутрь это безопасно (`editedEnd ≤ end + delta` всегда), но для ЗАМЕНЫ (`replaceRange` с `from < to`: `C-y` с активным регионом, `M-y`/yankPop), у которой `to` ровно на границе конца сужения и текст НЕ заканчивается `\n`, слипшаяся строка оказывается за `end + delta`:

Условие гэпа: `editedEnd = lineOf(from) + k + 1 > end + delta = end + k − removedLines` ⟺ `removedLines > end − lineOf(from) − 1` — выполняется, когда регион съедает все `\n` до границы конца (`to == offset границы`) и вставка без хвостового `\n` сливается со строкой, которая после сжатия буфера индексом ≥ `end + delta`.

**Репродьюсер A — `M-y` после граничной вставки с `\n` (РЕГРЕССИЯ закрытия: на коде круга 1 этот сценарий был виден):**

```kotlin
@Test
fun `yankPop after trailing-newline yank keeps the replacement tail visible`() = runTest {
    val session = com.example.andromacs.feature.outline.NarrowingSession().apply {
        setFocus("todo.org", OutlineFocus(title = "B", level = 2, startLine = 1), 1..2)
    }
    val ring = KillRing().apply {
        push("rowA")                 // старший элемент — одна строка БЕЗ \n (копия повестки)
        push("rowA\nrowB\nrowC\n")   // голова — целые строки С \n (M-w региона строк)
    }
    val viewModel = loaded("* A\n* B\nbody\n* C\n", killRing = ring, narrowingSession = session)
    viewModel.yank(13)               // M-> + C-y: сужение [1,6) — D-2 закрыт корректно
    assertEquals(EditorWindow(1, 6), viewModel.narrowingState.value.window)
    viewModel.yankPop()              // M-y: замена [13,28) на "rowA"
    // AC-2: конец = max(6 + (-3), конец правки 4) = 4 — слипшаяся строка видна
    assertEquals(EditorWindow(1, 4), viewModel.narrowingState.value.window) // ФАКТ: [1,3)
    val slice = (viewModel.state.value as EditorState.Loaded)
        .buffer.windowText(viewModel.narrowingState.value.window!!)
    assertTrue(slice.contains("rowA")) // ФАКТ: срез "* B\nbody\n"
}
```

Пошагово: после `yank(13)` буфер `"* A\n* B\nbody\nrowA\nrowB\nrowC\n* C\n"` (7 строк), сужение `[1,6)`, `lastYank = [13,28)`. `yankPop` → `replaceRange(13, 28, "rowA")`: next = `"* A\n* B\nbody\nrowA* C\n"` (4 строки), `delta = −3`; `editedLine = lineOf(buffer, 13) = 3 < 6` → ветка 2: `end = 6 − 3 = 3` → `[1,3)`. `editedEnd = lineOf(next, 16) + 1 = 4 > 3` — игнорируется. Срез `"* B\nbody\n"`, вставленный `rowA` (слипшийся в строку 3 `"rowA* C"`) невидим, но уйдёт в save. Оконная ветка считает `max(6 − 3, 4) = 4`, но `setOuterBounds([1,3))` клампает окно до `[1,3)` — ошибка сужения распространяется на окно. Курсор (`after = 17`, строка 3) `ensureVisible` клампится в строку 1.

Достижимо штатными клавишами: `M-w` целых строк в редакторе (`C-SPC C-n M-w`, копия с `\n`) → сужение → `M->` → `C-y` → `M-y` (старший элемент — копия повестки без `\n`, точный сценарий владельца). На коде круга 1 первый yank давал `[1,7)` (перебор D-2), yankPop → `end = 7 − 3 = 4` → `[1,4)` — хвост был виден ПО ОШИБКЕ (перебор маскировал гэп ветки 2). Фикс D-2 убрал маску → регрессия закрытия.

**Репродьюсер B — `C-y` с регионом до point-max (существовал и на коде круга 1; инвариант 8 отчёта круга 1 «editedEnd ≤ end + delta для достижимых регионов» ошибочен):**

```kotlin
@Test
fun `region yank ending at point-max keeps the merged tail visible`() = runTest {
    val session = com.example.andromacs.feature.outline.NarrowingSession().apply {
        setFocus("todo.org", OutlineFocus(title = "B", level = 2, startLine = 1), 1..2)
    }
    val ring = KillRing().apply { push("rowA") }
    val viewModel = loaded("* A\n* B\nbody\n* C\n", killRing = ring, narrowingSession = session)
    viewModel.setMark(8)   // C-SPC в начале "body" (строка 2 внутри среза)
    viewModel.yank(13)     // M-> (point-max) + C-y: замена региона [8,13)
    // AC-2: конец = max(3 + (-1), конец правки 3) = 3 — слипшаяся строка видна
    assertEquals(EditorWindow(1, 3), viewModel.narrowingState.value.window) // ФАКТ: [1,2)
    val slice = (viewModel.state.value as EditorState.Loaded)
        .buffer.windowText(viewModel.narrowingState.value.window!!)
    assertTrue(slice.contains("rowA")) // ФАКТ: срез "* B\n"
}
```

Пошагово: `replaceRange(8, 13, "rowA")`: next = `"* A\n* B\nrowA* C\n"` (3 строки), `delta = −1`; `editedLine = 2 < 3` → ветка 2: `end = 3 − 1 = 2` → `[1,2)`; `editedEnd = lineOf(next, 11) + 1 = 3 > 2` — игнорируется. Срез `"* B\n"` — вставка целиком невидима. Это тот же корень M80 («невидимая вставка»), вариация: выделение до конца задачи + `C-y` однострочной копии повестки.

**Классификация:** major (невидимая правка, байты уходят в save; не краш и не потеря данных — не blocker). Оба репродьюсера — JVM, паттерн `EditorViewModelMarkTest`, падают на текущем diff. Направление исправления (для исполнителя, не правка ревьюера): формула `maxOf(end + delta, editedEndLineExclusive)` в ветке 2 — для чистых вставок внутрь и удалений (`editedEnd = 0`) она тождественна текущей, т.е. регрессий не несёт; симметрична граничной ветке и окну. После фикса — регресс-тесты A/B в сьюту.

## Регрессии закрытия — проверено

1. **Guard `delta == 0 && editedEnd <= 0`:** правка НАД диапазоном (`editedLine < startLine`) не изменена (ветка 1, сдвиг обеих границ на `delta`); при `delta == 0` и известном конце ветки 1/2 дают тот же диапазон (no-op; равное значение StateFlow не эмитится). Удаление на границе: `text == ""` → `editedEnd = 0`, `delta < 0` → условие граничной ветки false → `else -> return` — сужение не двигается ✓ (докстринг и аменд соблюдены).
2. **Координаты:** `editedLine` — СТАРЫЙ буфер (`lineOf(buffer, from)`), `editedEndLineExclusive` — НОВЫЙ (`lineOf(next, after - 1) + 1`); `EditHistory.record` возвращает тот же instance, `delta`/клампы по `updated.lineCount` — смешения пространств нет.
3. **`after > from` guard:** пустая вставка (`from == to`, `text == ""`) отсекается ещё `next === buffer`; удаление → `editedEnd = 0` → прежнее поведение. `after - 1 ≥ from ≥ 0` — отрицательного смещения нет.
4. **`coerceIn(start + 1, lineCount)` не бросает:** в достижимых граничных кейсах `editedLine == endExclusive` ⇒ `end ≤ oldLineCount − 1`; при `delta == 0` `end + 1 ≤ lineCount`, при `delta > 0` `end + delta + 1 ≤ lineCount`; `editedEnd ≤ lineCount` всегда. min ≤ max доказано для обеих веток.
5. **Тесты D-1/D-2 дискриминируют:** на коде ДО закрытия (по описанию круга 1) D-1-тест падает на `assertEquals(EditorWindow(1, 4))` (ранний выход `delta == 0` → `[1,3)`); D-2-тест падает на `assertEquals(EditorWindow(1, 6))` (`lineOf(after) + 1 = 7` → `[1,7)`). На HEAD падают оба (граничной ветки нет). Первый тест (multi-line без `\n`) — регресс-защита исходного фикса, арифметика `[1,6)` и среза `"* B\nbody\nrowA\nrowB\nrowC* C\n"` сошлась, undo-снапшот снимается до мутации (`:1396`) — возврат `[1,3)` корректен.
6. **`mxInsertText`/query-replace (`editedEnd = 0`):** `delta == 0` → ранний выход (как HEAD); `delta > 0` на границе → рост на `delta` (фикс круга 1, не изменён); `delta < 0` на границе → сужение не двигается. Оконная ветка при `editedEnd = 0`, `delta > 0`, `editedLine == end` теперь растит окно на `delta` (HEAD не растил из-за `<`) — это направленное улучшение T-335, клампится outer bounds, регрессией не является. Наблюдение круга 1 (слипшийся хвост multi-line M-x вставки без точного конца может остаться невидимым) остаётся — follow-up, не дефект этого diff.
7. **Аменд S-017 FR-4 vs код:** «вставка точно на границе конца принадлежит диапазону, конец растёт до exclusive-конца последней ТРОНУТОЙ строки» ✓ (граничная ветка); «завершающий `\n` НЕ включает нетронутую следующую строку» ✓ (`after - 1`); «вставка выше диапазона сдвигает обе границы» ✓; «удаление на границе конца диапазон не двигает» ✓. Расхождение: обещание «диапазон следует правкам (набор, M-x, `C-y`)» + формула AC-2 НЕ выполнены для замены, заканчивающейся на границе (N-1) — последняя тронутая строка невидима. Формулировка «удаление/правка на границе конца диапазон не двигают» неоднозначна («правка» может читаться как любая, включая замену-вставку, которая диапазон растит) — наблюдение ниже, наблюдаемого расхождения нет (непустая замена, начинающаяся ровно на point-max, через UI недостижима: регион пуст → вставка).
8. **Прочее:** `revalidateWindow` только роняет сужение при `end > lineCount` — роста не компенсирует (N-1 не «лечится» downstream); `windowText`/`setOuterBounds`/`ensureVisible` не тронуты; undo/redo-снапшоты до мутации; IME-пути (`onTextChanged`/`onWindowTextChanged`) через `applyMxEdit` не ходят. Диагностика (проводка, отказоустойчивость, кап 400 строк, ротация 512 КБ) — код идентичен проверенному в круге 1, инварианты 11–13 отчёта круга 1 остаются в силе.
9. **Запреты контракта:** файлы вне заявленного списка не тронуты (docs-реестры — штатное сопровождение); S-059/S-029 не менялись; S-017 — amend (разрешён); `diagnostics`-логгер/`CrashLogHandler` не тронут (в `AndromacsApplication` только публикация пути, конструкция handler идентична).

**Наблюдения (не дефекты, репродьюсеров нет):**
- Defensive-асимметрия окна (круг 1, инвариант 4) чуть расширилась: `editedLine <= endExclusive` при `delta < 0` на границе сжал бы окно без движения сужения — через UI недостижимо (регион на point-max пуст, курсор/выделение за срез не выходят, M-x целятся внутрь).
- Формулировка аменда «удаление/правка на границе конца» — уточнить до «удаление (правка, удаляющая содержимое)», чтобы не читалась как запрет роста для замены-вставки.
- Гейт connected по контракту «в прогоне» — числа connected/полного unit приняты как заявленные; закрытие T-335 требует завершённых гейтов (R-REVIEW-IND не подменяет прогон).

## Вердикт

**Не закрывать T-335 до исправления N-1 (major).** Blocker'ов нет.

D-1, D-2, D-3, D-4 закрыты корректно (арифметика граничных кейсов сошлась, тесты дискриминируют, счёт базы сходится). Однако формула AC-2 `end = max(end + delta, конец правки)` применена не во всех ветках потребления: ветка 2 `shiftNarrowingForMxEdit` (правка внутри диапазона) игнорирует `editedEndLineExclusive`, и замена, заканчивающаяся на границе конца сужения (`C-y` с регионом до point-max; `M-y` после вставки с завершающим `\n`), снова оставляет тронутую строку невидимой — тот же корень M80. Сценарий `C-y`+`M-y` — регрессия относительно кода круга 1 (перебор D-2 его маскировал). Оба репродьюсера JVM готовы выше; после фикса — прогон сьюты + новые регресс-тесты, затем круг 3 (дельта по ветке 2).

## Выжимка

- D-1 (major): **закрыт** — guard пропускает граничную ветку при `delta == 0`, кейс `[1,3)`→`[1,4)`, `rowA` в срезе.
- D-2 (major): **закрыт** — конец по `after - 1`; trailing-`\n` → `[1,6)` без `"* C"`, слипание → `[1,6)` с хвостом.
- D-3 (minor): **закрыт** — содержательные ассерты (видимость + рост среза + курсор).
- D-4 (minor): **закрыт** — 1264 + 6 новых JVM = 1270, сходится с контрактом/STATE.
- Новые дефекты: **0 blocker / 1 major / 0 minor** — N-1: ветка 2 без `maxOf(editedEnd)`, невидимый хвост замены на границе (`C-y` регион до point-max; `M-y` после trailing-`\n` вставки; второй сценарий — регрессия закрытия).
- Вердикт: **T-335 не закрывать** до фикса N-1 + регресс-тестов; затем дельта-ревью круга 3.
