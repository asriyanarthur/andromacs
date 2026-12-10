# Независимое ревью T-373 (R-REVIEW-IND) — байтовая граница сужения EGV

- **Задача:** T-373 «вставка в конце суженной задачи показывает следующую задачу»
- **Коммит:** `3570e28` (один коммит; HEAD на момент ревью)
- **Вход:** спека S-017 (FR-3/FR-4 amend T-335 + amend T-373, FR-5), S-029,
  S-059 FR-5, ADR-0020 §3/§6, ADR-0025; контракт T-373 (§ Контракт реализации,
  AC-1…AC-4, Риски, Запреты); diff `git show 3570e28`. История реализации и
  объяснения автора не запрашивались; отчёт о реализации в task-файле
  использован только как перечень заявленных проверок (не как доказательство).
- **Ревьюер:** субагент, свежий контекст. Код не правился; единственная запись —
  этот отчёт.
- **Метод:** статический разбор diff + текущего кода всех путей правок/-view/
  undo; сверка raw-счётчика тестов; трассировка граничных случаев по коду
  (JVM-прогоны ревьюером не выполнялись — репродьюсеры ниже даны как
  тест-спецификации для исполнителя).

## Вердикт

**Условный pass.** Основной дефект (AC-1) исправлен корректно: маркер EGV
заведён, главные пути (yank/M-y, typing whole-file/windowed, undo/redo, widen,
mc-вставка) покрыты, null-режим конструктивно сохранён, запреты соблюдены,
амандмент D-1-ожиданий обоснован. Однако найдены **6 major** дефектов на
вторичных путях/граничных случаях, где маркер теряется, не сдвигается или
невидимый хвост редактируется/раскрывается — включая два пути молчаливой
порчи скрытого текста следующей задачи. Закрытие T-373 без их разбора
(фикс либо явный амандмент контракта + принятие владельцем) не рекомендуется.

**Счётчик: blocker 0 / major 6 / minor 2.**

| # | Severity | Суть | Путь |
|---|---|---|---|
| D1 | major | E′==B (удаление всего видимого среза) канонизируется в окно на 1 строку и раскрывает скрытый хвост | canonicalizeNarrowingEnd |
| D2 | major | query-replace в partial-режиме ищет и ПРАВИТ скрытый хвост (корпус не клипнут, кламп входов отсутствует) | replaceCorpus / applyReplacement |
| D3 | major | org-table Tab/перенос колонки — путь правок без поддержания маркера: сброс endOffset → раскрытие хвоста; если слитая строка — строка таблицы, хвост перезаписывается | applyTableAction |
| D4 | major | mc `C-d` на EGV удаляет первый символ скрытого хвоста (диапазон правки не клампится [B,E]) | mcDeleteForward / MultiCursorState.deleteForward |
| D5 | major | headline-команда на слитой строке, начинающейся с `*` (yank заголовка без `\n`): маркер не двигается → своя вставка обрезается в видимой части; предпосылка контракта ложна | shiftNarrowingEndForMxEdit no-span |
| D6 | major | mc fan-out замены региона, кончающейся на E (C-y с регионом до point-max, null-режим): partial не создаётся, своя правка становится невидимой (класс N-1/D-1) | shiftNarrowingEndForMc |
| D7 | minor | stale-маркер в uncapped-ветке onWindowTextChanged: write-диапазон берётся из ТЕКУЩЕГО маркера, а текст — из (возможно устаревшего) клипа поля | onWindowTextChanged |
| D8 | minor | пробелы тест-покрытия против граничных случаев контракта (в т.ч. все пути D1–D6) | тесты |

---

## 1. Что проверено и подтверждено (без дефектов)

### 1.1 Полнота маркера на заявленных контрактом путях (п.1 проверки)

- `replaceRange` (yank/M-y): точный `MxEditSpan(from,to,lenLF)` + кламп входов
  к `[B,E]` только в partial (EditorViewModel.kt:2099–2152) ✓; маркер после
  построчного сдвига (1543–1545) ✓; LF-длина `after`/курсора ✓.
- `mxInsertText`: кламп offset к `[B,E]` в partial, span, `editedEndLineExclusive`
  (паритет D-1/D-2) ✓ (1111–1145).
- `applyReplacement`: span передан ✓, `searchFrom` в LF-длине ✓ — НО кламп
  входов отсутствует (см. D2).
- `applyMxEdit` без span (planning/TODO/clock/ID): маркер трогается только в
  partial, `editedLine < endExclusive−1 → E += Δбайт` ✓ (1714–1727) — НО
  предпосылка «merged-строка не начинается с `*`» ложна (см. D5).
- `onTextChanged`: partial → `replaceRanges(RangeEdit(B,E,text))`, хвост вне
  write-диапазона ✓, `E′ = B + lenLF(text)`, канонизация ✓ (621–636); null →
  прежний `replaceWindowEdit` (разделитель сохраняется движком, слияния нет —
  подтверждено по EditorBuffer.kt:308–353: «The separator after the
  replacement stays present when the range is followed by more lines») ✓.
- `onWindowTextChanged`: обе ветки ✓ (706–786). Capped (`E ≥ we`):
  preserving-endings write + байтовая дельта окна; `we−ws` в LF-координатах
  корректно (ветка недостижима при окне до EOF без финального `\n`, т.к.
  `E < docLen` строго — off-by-one нет). Uncapped (`E < we`):
  `replaceRanges([ws,E))`, `E′ = ws + lenLF(text)`, editWindow производный от
  канонизированной внешней границы ✓. Маркер обновляется ОТДЕЛЬНО от
  `keepNarrowingCoveringWindow` (early-return delta==0 не пропускает маркер,
  m6) ✓. T-162-консистентность capped-ветки сохранена (write по переданному
  окну); uncapped — см. D7.
- mc fan-out: байтовый fold по сортированным правкам старого буфера против
  oldE ✓ (1737–1767); crossing — defensive `start+lenLF+acc` ✓; правки после
  E не трогают ✓; `shiftMcBoundaries.boundaryInsert` растит окно на delta==0
  граничной вставке (паритет D-1, санкционировано контрактом) ✓ (2920–2948).
  Пробелы: D4 (C-d за E), D6 (замена региона до E в null-режиме).
- Undo/redo: `WindowSnapshot.narrowingEndOffset` ✓ (3429–3435, 3599+);
  `currentSnapshot()` пишет во всех путях ДО правки ✓; `applyRestoredWindow`
  валидирует инвариант к восстановленному буферу, невалиден → сброс ✓
  (3121–3148); redo-снапшот `pushSnapshot(currentSnapshot())` ✓; после widen
  undo не re-narrow'ит (early-return `current.window == null`) ✓.
- Сброс: `showWholeFile` (3003), `releaseBuffer` (599), `resolveNarrowing`
  (3487–3501, свежие состояния), `mxNarrowToSubtree` (1167), TheirLoaded
  (3300) — свежий `EditorNarrowingState()` → endOffset=null ✓;
  `applySessionNarrowing` «local window wins» — early-return сохраняет
  endOffset ✓ (3544); `revalidateWindow` сбрасывает невалидный маркер ✓
  (3561–3576).
- Occur-edit: apply ещё не подключён (`ceaseEdit()` — seam T-368,
  OccurViewModel.kt:178) — write-пути в буфер нет, вне объёма ✓.

### 1.2 Сохранность хвоста и FR-5 (п.2)

- Write-пути partial (`replaceRanges [B,E)` / `[ws,E)`) не включают хвост в
  диапазон; `EditorBuffer.replaceRanges` сохраняет байты вне правок
  (BOM/CRLF/финальный newline — ADR-0020 §3, EditorBuffer.kt:639–759) ✓.
- Insertion-пути (`withEditableText` splice в replaceRange/mxInsertText/
  applyReplacement) сохраняют хвост дословно (чистая вставка/замена внутри
  `[B,E]`) ✓ — при условии клампа входов (нарушен в D2).
- JVM-тест `crlf bytes survive partial typing` проверяет CRLF-документ
  побайтово ✓; widen-тесты (JVM + instrumented) закрепляют «буфер не чинится» ✓.
- Нарушения сохранности хвоста: D2 (правка хвоста query-replace), D3
  (перезапись хвоста table-выравниванием), D4 (удаление символа хвоста mc C-d).

### 1.3 Регресс-безопасность null-режима (п.3)

- Вся новая логика под guard `endOffset != null` / `span != null`, либо
  создаёт partial только на граничном merge (правила маркера контракта) ✓.
- Субфиксы санкционированы контрактом и корректны:
  - LF-длина вместо `text.length` (replaceRange/mxInsertText/applyReplacement) —
    меняет поведение только для CRLF/CR-вставок (латентный баг R-ARCH §4.6) ✓;
  - `mxInsertText.editedEndLineExclusive` — для внутренних вставок
    `editedEnd ≤ end+delta` (no-op в shiftNarrowingForMxEdit), меняет только
    delta==0 граничную вставку (паритет D-1) ✓;
  - `shiftMcBoundaries.boundaryInsert` — меняет только delta==0 чистую
    вставку ровно на END (паритет D-1 для mc/окна) ✓; для вставки с `\r\n`
    `added` считает `\n` корректно; одиночный `\r` на границе — `inside += 1`
    совпадает с фактической нормализацией движка (случайно корректно).
- Построчная логика D-1/D-2/N-1 (`shiftNarrowingForMxEdit`) не менялась ✓;
  канонизация в null-режиме со span воспроизводит построчный результат для
  внутренних правок (E остаётся на начале строки) и создаёт partial только на
  граничном merge (вставка без `\n`, удаление граничного `\n` — оба
  санкционированы правилами маркера) ✓.
- T-334 (ходьба): `pointMax = narrowingEnd` в movePoint/movePointTo/mcBounds;
  EmacsMotion не менялся, кламп конструктивен ✓ (JVM-тест движений +
  instrumented C-e/C-n/C-f зелёные по отчёту).

### 1.4 Инвариант/канонизация (п.4)

- Инвариант `lineStart(end−1) < E < lineStart(end)`, `E < docLen` соблюдается
  конструктивно в канонизации ✓; валидация в applyRestoredWindow/
  revalidateWindow ✓.
- EOF без финального newline: вставка на point-max=docLen → `E′==docLen` →
  null-режим до EOF ✓ (partial на EOF невозможен: merge требует следующей
  строки). CRLF-вставка: `lfText` + нормализация движка ✓.
- Пустой срез / backspace до B: **дефект D1**.
- Сужение из одной строки: partial представим ✓, но D1/D5 достижимы именно
  на нём; тестами не покрыто (D8).

### 1.5 View (п.5)

- Клип `text`/`findCorpus` до `E − origin`, origin = windowStartOffset
  (оконный) / Σ(buffer[i].length+1) (narrowed whole-file) — координатно
  консистентно с `lineOfAbsoluteOffset`/BufferWindowDocument ✓;
  `coerceIn(0, raw.length)` defensive ✓.
- Ключи remember: `text` (buffer, narrowWindow, editWindow, narrowEndOffset) ✓,
  `findCorpus` (buffer, narrowWindow, narrowEndOffset) ✓ — m4 закрыт;
  `findCorpusOrigin` от endOffset не зависит ✓; `currentFieldRange` включает
  `text.length` ✓.
- Выборка/курсор: localSelection/absoluteCursorOffset/mcPoint/applyMcPoint/
  applyInsertedRegion клампятся длиной клипа существующими coerce-путями ✓
  (EditorScreen.kt:1559–1633); IME submitText шлёт клипнутый текст поля ✓.
- `narrowedWindowOf`/валидация partial в view — через
  `narrowEndOffset = narrowing.endOffset?.takeIf { narrowWindow != null }` +
  coerce клипа ✓ (defensive).

### 1.6 Тесты и амандмент (п.6)

- Репродьюсер AC-1 ✓ (instrumented + JVM-паритет visibleSlice).
- **Амандмент 2 D-1-ожиданий обоснован AC-2:** прежние ассерты
  (`rowC* C`/`rowA* C` целиком) закрепляли дефект; новые ассерты СТРОЖЕ
  (endOffset + клип + raw-срез), буферные и undo-ассерты сохранены дословно,
  лишних ослаблений нет ✓; D-2 `assertNull` — добавление ✓.
- Новые тесты соответствуют списку контракта (13 JVM + 7 instrumented + 1
  синтетический экран-кейс m4) ✓; синтетический m4-кейс обоснован
  (продуктовые пути меняют буфер синхронно с маркером) ✓.
- Страж полноты: raw `@Test` в androidTest = **527** — пересчитано ревьюером
  независимо, совпадает с EXPECTED_TOTAL ✓ (дельта T-367/dogfood легитимна —
  сырой счётчик сходится на HEAD).
- AC-3/AC-4 (Maestro, мутации m1–m4/m6) — приняты как заявленные в отчёте о
  реализации; независимо не перепрогонялись. Мутации проверяют реализованные
  пути; пути D2–D6 мутационным планом не покрыты (следствие D8).
- Пробелы покрытия — D8.

### 1.7 Запреты (п.7)

- `EditorWindow`/`EmacsMotion` не менялись (в diff нет core-файлов) ✓.
- Буфер не «чинится» разделителем (widen-тесты закрепляют слитые байты) ✓.
- Новых зависимостей нет (`WindowEdit` — существующий класс core.editor) ✓.
- Red-репродьюсер закоммичен вместе с фиксом (один коммит) ✓.

---

## 2. Дефекты

### D1 — major: канонизация E′==B раскрывает скрытый хвост (удаление всего видимого среза)

**Локация:** `EditorViewModel.canonicalizeNarrowingEnd`,
EditorViewModel.kt:1672–1676 (`maxOf(line, startLine + 1)`).

**Механизм.** В partial-режиме удаление всего видимого диапазона `[B,E)`
(выделить всё + DEL/kill, либо backspace до B) даёт `E′ = B`. Канонизация:
`e == lineStartOffset(startLine)` → ветка «E на начале строки k» c
`k == startLine` → окно `(start, max(k, start+1)) = (start, start+1)`,
`endOffset = null`. Слитая строка после удаления состоит ТОЛЬКО из скрытого
хвоста (следующая задача) и оказывается целиком в окне → следующая задача
видна под баннером прежнего фокуса. Контракт предписывает `window=(start,k)`
— при `k==start` это ПУСТОЕ окно; `EditorWindow` допускает
`endExclusive == startLine` (EditorWindow.kt:20–22), `windowText` пустого
окна = "" — т.е. контрактное поведение представимо, реализация от него
отклонилась. Emacs: сужение остаётся пустым (BEGV==EGV), хвост не виден.

**Достижимые пути:** `onTextChanged("")` partial-ветка (636);
`replaceRange(B,E,"")` (C-w региона, span → `shiftMarkerForEdit` → B);
mc fold (удаление всего среза); `onWindowTextChanged` uncapped при `ws==B`.

**Нарушение:** S-017 FR-4 amend T-373 («следующая задача за EGV НЕ видна»),
контракт § Канонизация; класс дефекта AC-1 (через удаление вместо вставки).

**Репродьюсер (JVM, паттерн EditorViewModelNarrowingEndTest):**
```kotlin
@Test fun `delete-all of partial slice keeps the next task hidden`() = runTest {
    val vm = merged() // "* A\n* B\nbody\nrowA* C\n", window (1,4), EGV=17
    vm.onTextChanged("") // поле показало клип; выделено всё и удалено
    assertEquals("* A\n* C\n", vm.text())          // буфер: хвост сохранён
    // ОЖИДАНИЕ (канон Emacs / контракт window=(start,k)):
    assertTrue(vm.visibleSlice().isEmpty())         // сужение пустое
    // ФАКТ: window=(1,2), endOffset=null, visibleSlice()=="* C\n" — задача C видна
}
```
Вариант через C-w: mark=4, point=17, `replaceRange`-эквивалент (kill региона)
— тот же результат. Вариант single-line narrowing: `"* A\n* B\n"`, сужение
[0,1), yank "x" на 4 → E=5; удалить [0,5) → окно (0,1) показывает "* B".

**Существующие тесты:** не покрыто (все partial-тесты удаляют лишь часть
среза; `backspace eating the merge` останавливается на E′=13 > B).

---

### D2 — major: query-replace в partial-режиме ищет и правит скрытый хвост

**Локация:** `replaceCorpus` (EditorViewModel.kt:1387–1395) — корпус =
`windowText(narrowing.window)` БЕЗ клипа до endOffset; `applyReplacement`
(1439–1462) — НЕТ клампа входов к `[B,E]`.

**Механизм.** View-корпус поиска клипнут (EditorScreen.kt:1665–1675), но
VM-корпус query-replace — нет: окно сужения округлено вверх до слитой строки,
и `windowText` включает скрытый хвост. Матч в хвосте (исходный текст
следующей задачи) находится, `confirmReplace`/`replaceAll` пишет абсолютный
диапазон ЗА EGV. Маркер crossing-defensive (`E = from+lenLF`) перепрыгивает
внутрь хвоста → часть следующей задачи становится видимой. Контракт п.1
прямо требует: «replaceRange…, mxInsertText, **applyReplacement** — … в
partial-режиме входы клампятся к `[B,E]`» — кламп не реализован; клип корпуса
не сделан (в отличие от find).

**Нарушение:** FR-4 amend («НЕ редактируется»), FR-5 (байты хвоста не
сохраняются), контракт п.1. Молчаливая порча скрытого текста.

**Репродьюсер (JVM):**
```kotlin
@Test fun `query-replace in partial mode cannot touch the hidden tail`() = runTest {
    val vm = merged() // EGV=17; хвост "* C" начинается с offset 17
    val started = vm.startQueryReplace("C", "Z", regexMode = false, absoluteCursorOffset = 4)
    assertEquals(ReplaceStartResult.Started, started) // матч в хвосте найден — уже дефект
    vm.confirmReplace()
    // ОЖИДАНИЕ: хвост дословно сохранён, следующая задача не правится/не видна
    assertEquals("* A\n* B\nbody\nrowA* C\n", vm.text())
    assertTrue(!vm.visibleSlice().contains("* Z"))
    // ФАКТ: text()=="* A\n* B\nbody\nrowA* Z\n", endOffset=20,
    // visibleSlice()=="* B\nbody\nrowA* Z" — хвост отредактирован и раскрыт
}
```
(Имена API сверить с фактическими сигнатурами `startQueryReplace`/
`ReplaceStartResult`; суть — матч за EGV и его замена.)

**Существующие тесты:** EditorFindReplaceTest — без partial-режима; не покрыто.

---

### D3 — major: org-table правки (Tab/перенос колонки) не поддерживают маркер

**Локация:** `applyTableAction`/`applyTableLines`
(EditorViewModel.kt:843–920) — пишет буфер через
`buffer.replaceRange(first, oldEnd+1, lines)`, НЕ вызывает
`shiftNarrowingForMxEdit`/маркерные хелперы; только `revalidateWindow`.

**Механизм (два варианта).**
1. Выравнивание меняет длины строк таблицы ДО слитой строки → абсолютный
   `endOffset` перестаёт удовлетворять инварианту → `revalidateWindow`
   сбрасывает `endOffset = null` → окно (округлённое до слитой строки)
   показывает ЦЕЛУЮ слитую строку, включая следующую задачу — баг T-373
   повторяется.
2. Если последняя строка тела задачи — строка таблицы (`| … |`), yank без
   `\n` на point-max сливает вставку со следующей задачей ВНУТРИ табличной
   строки (`| c | d |X* B`). Строка по-прежнему начинается с `|` →
   `OrgTable.alignAt` считает её строкой таблицы и ПЕРЕЗАПИСЫВАЕТ целиком
   (padding ячеек) → скрытый хвост `* B` модифицируется (FR-5) и/или
   раскрывается после сброса маркера.

**Нарушение:** FR-4 amend (маркер сквозь правки), FR-5; п.1 проверки
(«есть ли путь, где маркер теряется и баг повторяется» — да). Путь не列入
контрактный список путей правок — пробел контракта, но дефект против спеки.

**Репродьюсер (JVM):**
```kotlin
@Test fun `table align in partial mode keeps the marker and the tail`() = runTest {
    // сужение [0,3): "* A\n| a |b|\n| c |d|\n* B\n" (невыровненная таблица)
    val vm = loaded(/* fixture */, narrowingSession = /* focus A, 0..2 */)
    val egv = /* lineStartOffset(3) */
    vm.yank(egv) // kill-ring "X" → "| c |d|X* B", partial EGV
    assertTrue(vm.narrowingState.value.endOffset != null)
    vm.onTableTab(/* offset внутри строки 1 */)
    // ОЖИДАНИЕ: маркер жив (сдвинут байтовой дельтой), хвост "* B" дословно,
    // следующая задача не видна
    assertTrue(vm.narrowingState.value.endOffset != null)
    assertTrue(vm.text().endsWith("|X* B\n") /* хвост нетронут */)
    assertTrue(!vm.visibleSlice().contains("* B"))
    // ФАКТ: endOffset==null (revalidateWindow сбросил), visibleSlice содержит "* B";
    // при варианте 2 байты хвоста изменены паддингом
}
```

**Существующие тесты:** табличные тесты — без сужения/partial; не покрыто.

---

### D4 — major: mc `C-d` на EGV удаляет символ скрытого хвоста

**Локация:** `mcDeleteForward` (EditorViewModel.kt:2635–2654) →
`MultiCursorState.deleteForward` (core/editor/MultiCursorState.kt:88–97):
диапазон `[point, min(bufferLength, point+1))` клампится длиной БУФЕРА, не
EGV. `mcBounds` клампится только позиции курсоров, не диапазоны правок.

**Механизм.** В partial-режиме master/fake может стоять ровно на E
(`M->`/движения клампятся EGV). `C-d` fan-out создаёт правку `[E, E+1)` —
удаляет ПЕРВЫЙ СИМВОЛ скрытого хвоста (исходный текст следующей задачи).
Fold маркера трактует её как crossing (`crossed = E`) — маркер остаётся
валидным, видимая часть не меняется → порча скрытого текста МОЛЧАЛИВАЯ.
(Аналог в null-режиме на построчном point-max — пре-existing дефект того же
класса S-064; в partial-режиме контракт явно обещает сохранность хвоста во
write-путях.) Симметрично `deleteBackward` на B правит текст ДО сужения
(pre-existing, отметить при фиксе).

**Нарушение:** FR-4 amend («НЕ редактируется»), FR-5, контракт п.5
(сохранность хвоста сквозь mc).

**Репродьюсер (JVM):**
```kotlin
@Test fun `mc C-d at EGV must not delete the hidden tail`() = runTest {
    val vm = merged() // EGV=17, хвост "* C" с offset 17
    // mc-режим: master на EGV (M->), fake внутри (например offset 8)
    vm.mcMarkNextLines(8); vm.movePointTo(8, 17, "hardware", "test") // clamp к EGV
    vm.mcDeleteForward()
    // ОЖИДАНИЕ: правка на E инертна (Emacs: end-of-buffer), хвост дословно
    assertEquals("* A\n* B\nody\nrowA* C\n", vm.text()) // удалён только символ у fake
    // ФАКТ: "* A\n* B\nody\nrowA C\n" — '*' скрытого хвоста удалён
}
```

**Существующие тесты:** EditorMultiCursorTest — без partial; не покрыто.

---

### D5 — major: headline-команда на слитой строке, начинающейся с `*`, не двигает маркер (предпосылка контракта ложна)

**Локация:** `shiftNarrowingEndForMxEdit`, no-span ветка
(EditorViewModel.kt:1719–1723): `editedLine < endExclusive−1` иначе E не
двигается. Компромисс контракта (R-ARCH §4.5) опирается на предпосылку
«Merged-строка не начинается с `*` → headline-команды её не таргетируют».

**Механизм.** Yank ЗАГОЛОВКА без завершающего `\n` на point-max — штатный
сценарий (копия `C-a…C-e…M-w` заголовка не включает `\n`; ровно этот жест
используется в instrumented-тесте M-y самой задачи). Слитая строка
`* TODO Task A* TODO Task B` начинается с `* ` → `HeadingAtCursor.find`
(Regex `^\*+ `, HeadingAtCursor.kt:25–37) таргетирует её. `org-todo` вставляет
`TODO ` в НАЧАЛО слитой строки (правка ДО E), но `editedLine == endExclusive−1`
→ E не двигается. Результат: видимый клип обрезается по старому E — собственная
вставка пользователя частично/целиком исчезает из видимой части, курсор
клампится ложным E; при укорачивающей правке (цикл снимает keyword) инвариант
может нарушиться → сброс маркера → раскрытие хвоста. Emacs: insertion-type t
сдвинул бы EGV за вставленный keyword.

**Нарушение:** FR-4 amend («Маркер сдвигается правками до/на EGV»).
Реализация следует контракту — дефект КОРНЯ в предпосылке контракта; нужен
амандмент (разрешить сдвиг E для no-span правок внутри слитой строки ДО E,
либо кламп/запрет headline-таргетинга слитой строки), не только код-фикс.

**Репродьюсер (JVM):**
```kotlin
@Test fun `org-todo on a starred merged line shifts EGV`() = runTest {
    // "* A\n* B\n", сужение [0,1); kill-ring "* X"
    val vm = loaded("* A\n* B\n", killRing = ring("* X"), narrowingSession = focusA(0..0))
    vm.yank(4) // "* A\n* X* B\n", window (0,2), EGV=7
    vm.movePointTo(4, 5, "hardware", "test") // курсор на слитой строке
    vm.mxCycleTodo(5) // вставка "TODO " в начало слитой строки (до EGV)
    // ОЖИДАНИЕ (FR-4, insertion-type t): EGV=12, visibleSlice=="* A\n* TODO X"
    assertEquals(12, vm.narrowingState.value.endOffset)
    assertEquals("* A\n* TODO X", vm.visibleSlice())
    // ФАКТ: EGV=7, visibleSlice=="* A\n* T" — своя вставка обрезана
}
```

**Существующие тесты:** не покрыто (M-y-тест вставляет заголовок, но
headline-команду на слитой строке не выполняет).

---

### D6 — major: mc-замена региона, кончающаяся на E (null-режим), не создаёт partial — своя правка невидима

**Локация:** `shiftNarrowingEndForMc` (EditorViewModel.kt:1745–1749):
`boundaryInsert` требует ЧИСТОЙ вставки (`start == end`); замена региона
`[s, E) → text` без `\n` не проходит → early-return в null-режиме.
`shiftMcBoundaries` для такой правки: `else -> inside += delta` (delta = −1)
→ окно УСЫХАЕТ и исключает слитую строку.

**Механизм.** Null-режим, mc fan-out `C-y` с активным регионом до point-max
(эквивалент одиночного `C-y` с регионом — который контрактом T-335 N-1 и
span-путём T-373 корректно покрыт): регион `[s,E)` заменяется текстом без
`\n`, последняя строка сливается со следующей задачей. Маркер не создаётся,
окно сужается на 1 → собственная правка пользователя (и остаток его последней
строки) НЕВИДИМЫ до widen; следующий набор пишет по урезанному окну. Это
класс D-1/N-1 («невидимая вставка/замена за статической границей», dogfood
M80), воспроизведённый через mc. Поведение пре-existing (не регресс коммита),
но контракт п.5 сузил создание partial до «граничной вставки», тогда как
FR-4 amend T-335 явно включает «замену, заканчивающуюся на границе конца
(C-y с регионом до point-max, M-y)» — пробел контракта против спеки.

**Нарушение:** S-017 FR-4 amend T-335 (N-1) для mc fan-out/fallback.

**Репродьюсер (JVM):**
```kotlin
@Test fun `mc region-yank ending at point-max stays visible`() = runTest {
    // "* A\n* B\nbody\n* C\n", сужение [1,3), null-режим, E=13
    val vm = loaded(fixture, narrowingSession = sessionB())
    // mc: master mark=8 (начало "body"), point=13 (EGV); fan-out C-y "X"
    vm.mcMarkNextLines(8) // либо等效 mc-вход с регионом master
    vm.mcSetMark(); vm.movePointTo(8, 13, "hardware", "test")
    vm.mcInsert("X") // регион [8,13) → "X": "* A\n* B\nX* C\n"
    // ОЖИДАНИЕ (FR-4 N-1 / паритет одиночного replaceRange):
    // partial EGV=9, visibleSlice=="* B\nX"
    assertEquals(9, vm.narrowingState.value.endOffset)
    assertEquals("* B\nX", vm.visibleSlice())
    // ФАКТ: endOffset==null, window=(1,2), visibleSlice=="* B\n" — правка невидима
}
```
Тот же результат через fallback (`mcFallbackEdit` → `applyMcEdit` с одной
правкой). Одиночный `C-y` с регионом (replaceRange span) — зелёный контроль
(контракт N-1 работает).

**Существующие тесты:** не покрыто.

---

### D7 — minor: stale-маркер в uncapped-ветке onWindowTextChanged (T-162 не распространён на маркер)

**Локация:** EditorViewModel.kt:724–731 — write-диапазон `[ws, partialEnd)`
берётся из ТЕКУЩЕГО `_narrowing.value.endOffset`, тогда как submitted-текст
принадлежит клипу поля, который мог устареть (IME composing откладывает
синхронизацию; `fieldValueWindow` отслеживает окно, но не маркер).

**Механизм.** Если маркер сдвинулся не-typing путём (yank/M-x/mc) во время
composing, коммит шлёт старый клип + набранные символы; VM пишет
`[ws, currentE)` старым текстом → содержимое между старым и новым E
(например, только что вставленный yank-текст) затирается. Инвариант T-162
«текст и окно — консистентная пара» не распространён на endOffset. Класс
гонки пре-existing (в null-режиме аналогичный stale-window сценарий теряет
yank так же), маркер добавляет новое измерение; последствие ограничено
доступной областью (хвост за E сохраняется). Требуется детерминированный
instrumented-репродьюсер ( composing + аппаратный C-y на EGV + коммит);
статическая трассировка достаточна для классификации minor.

**Репродьюсер (instrumented, описание):** оконный partial-режим; начать
IME-composing строки; аппаратный `C-y` на EGV (маркер сдвинулся, синхронизация
поля отложена composing-guard); завершить composing коммитом → ассерт:
вставленный yank-текст присутствует в буфере и видимой части. ОЖИДАНИЕ:
присутствует; ФАКТ (трассировка): затирается stale-клипом.

---

### D8 — minor: пробелы тест-покрытия против граничных случаев контракта

Не покрыто тестами (всё — достижимые состояния partial-режима):
1. удаление всего среза / backspace до B (D1) — в т.ч. single-line narrowing;
2. сужение из ОДНОЙ строки + граничная вставка (все JVM/instrumented-тесты
   используют ≥2-строчное сужение [1,3)/[0,1)+тело);
3. EOF без финального newline + граничная вставка (канонизация `E==docLen`;
   ветка конструктивно верна, но не закреплена);
4. query-replace в partial (D2);
5. org-table правки в partial (D3);
6. mc `C-d`/`C-w` на границах EGV/B (D4);
7. headline-команда на слитой строке с `*` (D5);
8. mc-замена региона до E в null-режиме (D6);
9. вставка CRLF-ТЕКСТА (kill-ring с `\r\n`) в LF-документ — `lfText`-субфикс
   проверен только на CRLF-документе, не на CRLF-вставке;
10. мутационный план m1–m4/m6 не включает путей D2–D6 (следствие: мутации
    зелёные, а дефекты живы — план проверяет реализованное, не полноту).

Каждый пункт закрывается тестом-репродьюсером соответствующего дефекта
(D1–D6) либо тривиальным JVM-кейсом (2,3,9).

---

## 3. Оценка AC

| AC | Статус | Комментарий |
|---|---|---|
| AC-1 | ✓ (заявлено + подтверждено кодом/тестами) | основной сценарий исправлен; репродьюсер корректен |
| AC-2 | ✓ | регресс заявлен зелёным; амандмент 2 D-1-ожиданий обоснован, буфер/undo-ассерты сохранены, лишних ослаблений нет; null-режим конструктивно байт-в-байт (санкционированные субфиксы корректны) |
| AC-3 | ✓ (принято как заявлено) | Maestro 00/50/97/90 — независимо не перепрогонялся |
| AC-4 | ✓ (принято как заявлено) | m1–m4/m6 red→green заявлены; m4-проверяемость обеспечена синтетическим кейсом; полнота мутационного плана ограничена (D8.10) |

AC формально выполнены, но FR-4 amend/FR-5 нарушаются на путях D1–D6 —
это дефекты против спеки, не против буквы AC.

## 4. Рекомендации

1. **D2, D4** (молчаливая порча скрытого текста) — исправить до закрытия
   T-373 либо явно выделить в отдельную задачу с принятием владельца;
   минимальные фиксы: клип `replaceCorpus` до EGV + кламп входов
   `applyReplacement` к `[B,E]` (контракт п.1 уже требует); кламп диапазонов
   mc-правок к `[B,E]` в partial (инертность C-d на E, как Emacs
   end-of-buffer).
2. **D1** — канонизация `k==start`: пустое окно `(start,start)` по контракту
   (EditorWindow это допускает) либо иное представление пустого среза;
   не раскрывать хвост.
3. **D3** — включить table-путь в маркерное поддержание (сдвиг E байтовой
   дельтой строк до слитой строки; слитую строку таблицы выравнивать только
   до EGV либо не трогать) — требуется решение R-ARCH (путь вне контрактного
   списка).
4. **D5, D6** — амандмент контракта (R-ARCH): предпосылка «merged не
   начинается с `*`» ложна; mc-правило создания partial уже, чем FR-4 N-1.
   Реализация следует контракту — дефекты класса «пробел контракта»,
   фикс через уточнение правил + код.
5. **D7** — распространить T-162-инвариант на маркер (передавать
   field-tracked endOffset вместе с окном либо отклонять/пересчитывать
   stale-коммиты); допустимо отдельной задачей (пре-existing класс гонки).
6. **D8** — добавить репродьюсеры D1–D6 в EditorViewModelNarrowingEndTest/
   EditorNarrowedYankTest и расширить мутационный план новыми путями.
7. Повторное независимое ревью после фиксов (R-REVIEW-IND) — на пакет
   изменений по D1–D6.

## 5. Приложение: проверенные файлы

- diff `3570e28`: EditorState.kt (+endOffset, KDoc инварианта),
  EditorViewModel.kt (+394/−67: маркерные хелперы, partial-ветки typing,
  mc fold, снапшоты, клампы, субфиксы), EditorScreen.kt (клип text/findCorpus,
  remember-ключи), EditorViewModelMarkTest.kt (амандмент D-1/D-2),
  EditorViewModelNarrowingEndTest.kt (13 JVM), EditorNarrowedYankTest.kt
  (7 instrumented), EditorScreenStateTest.kt (+1 m4-синтетика),
  connected-shard.sh (EXPECTED_TOTAL 527 — raw-счётчик сверен независимо),
  S-017 FR-4 amend, CHANGELOG, task-файл.
- Контекст (не менялся): EditorBuffer.kt (replaceRanges/replaceWindowEdit/
  PreservingEndings/windowText), EditorWindow.kt, MultiCursorState.kt,
  HeadingAtCursor.kt, EmacsMotion (не в diff — запрет соблюдён),
  OccurViewModel.kt (apply — seam T-368, вне объёма).

---

# Круг 2 (коммит b7dd42b)

- **Вход:** спека S-017 (FR-3/FR-4 amend T-335 + amend T-373, FR-5), ADR-0020
  §3/§6; контракт T-373 (§ Контракт реализации + § Амандменты контракта по ревью
  круг 2 + отчёты кругов); отчёт круга 1 (D1–D8, рекомендации §4); diff
  `git show b7dd42b`. Контекст круга 1 (`3570e28`) — только взаимодействие,
  целиком не перепроверялся. История реализации и объяснения автора не
  запрашивались; отчёт о фикс-круге в task-файле использован только как перечень
  заявленных проверок (не как доказательство).
- **Ревьюер:** субагент, свежий контекст. Код не правился; единственная запись —
  эта секция.
- **Метод:** статический разбор diff + текущего кода всех затронутых путей и их
  downstream (пустое окно, undo/redo, screen, wrap query-replace, table-движок,
  mc/IME). Трассировка граничных случаев по коду. JVM/instrumented/Maestro
  ревьюером независимо не перепрогонялись — репродьюсеры ниже даны как
  тест-спецификации для исполнителя (паритет метода круга 1).

## Вердикт круга 2

**Условный pass.** Фикс-круг корректно реализует амандменты контракта и закрывает
НЕПОСРЕДСТВЕННЫЕ сценарии D1–D6 без регресса null-режима: core `pointMin`/
`pointMax` аддитивны (дефолты байт-в-байт прежние, защитный coerce не инвертирует
диапазон), вся новая VM-логика под guard `endOffset != null` / `span != null`,
запреты соблюдены (`EditorWindow`/`EmacsMotion` не менялись, буфер не «чинится»).
**D2 и D6 закрыты полностью и корректно.** D1/D3/D4/D5 закрыты в своих
непосредственных сценариях, но downstream/граничные пробелы амандментов остаются
(код следует букве амандмента, а амандмент неполон — класс «пробел контракта»,
как D5 круга 1). Найдена **1 major** (N1, downstream D1) и **4 minor** (N2–N5).
Закрытие T-373 без разбора N1 не рекомендуется; N2–N5 — по решению владельца
(фикс либо явный амандмент + принятие).

**Счётчик новых находок круга 2: blocker 0 / major 1 / minor 4.**

| # | Severity | Суть | Путь | Связь |
|---|---|---|---|---|
| N1 | major | пустое окно D1 = null-режим; следующий набор (`replaceWindowEdit` empty-range) сливает текст со скрытым хвостом и раскрывает его — симптом T-373 возвращается | onTextChanged / onWindowTextChanged null-ветка | downstream D1 |
| N2 | minor | table-отказ проверяет ТОЛЬКО слитую строку; выравнивание табличных строк ПОСЛЕ неё (вне сужения) пишется, и их байтовая дельта сдвигает E → раскрытие хвоста + правка скрытых строк | applyTableAction refusal + marker shift | остаток D3 |
| N3 | minor | D5-правило сдвигает E для ЛЮБОЙ внутристрочной правки слитой строки (deltaLines==0), в т.ч. ПОСЛЕ E (короткий yank `"*"` + org-todo) → хвост раскрывается | shiftNarrowingEndForMxEdit no-span | остаток D5 |
| N4 | minor | D4-кламп не распространён на `mcImeEdit.DeleteForward` (и fallback `DeleteBackward`): диапазон клампится длиной БУФЕРА, не EGV/B | mcImeEdit | неполнота D4 |
| N5 | minor | undo/redo снапшота пустого окна: `looksLikeFocusHeadline` читает строку ЗА окном (хвост) → «фокус не найден» → widen, хвост виден | applyRestoredWindow | downstream D1 |

## Статус D1–D7 (круг 2)

| # | Статус | Комментарий |
|---|---|---|
| D1 | закрыт частично | канонизация E′==B → пустое окно `(start,start)` корректна (EditorViewModel.kt:1708–1720), null-режим сохраняет ≥1 строку; screen/percent/revalidate пустое окно переживают. НО downstream: N1 (набор раскрывает хвост), N5 (undo/redo widen) |
| D2 | закрыт | `replaceCorpus` клипнут до EGV (1408–1422), `applyReplacement` кламп `[B,E]` (1474–1482); wrap-семантика сохранена (cursor coerce в клип, searchFrom/wrapLimit в LF-дельте); положительный контроль в тесте |
| D3 | закрыт частично | отказ на изменении слитой строки + сдвиг E байтовой дельтой для таблиц до границы корректны (860–906), moveColumnAt покрыт тем же refusal, noop-журнал корректен. НО остаток N2 (строки после слитой) |
| D4 | закрыт частично | core pointMin/pointMax аддитивны + защитный coerce; mcDeleteForward/mcDeleteBackward/mcImeEdit.DeleteBackward клампят partial; fallback через rangeFor. НО N4 (DeleteForward не клампится) |
| D5 | закрыт частично | амандмент соответствует коду (1772–1777): внутристрочная правка слитой строки deltaLines==0 сдвигает E; вставка/удаление строк вокруг — нет. НО N3 (правка ПОСЛЕ E при коротком yank) |
| D6 | закрыт | boundaryEdit расширен с чистой вставки на замену до E без `\n` (1803–1807); shiftMcBoundaries mergeText растит окно (3026–3038, guard endExclusive<lineCount); M-5/M-6 не сломаны (проверки заявлены зелёными) |
| D7 | отложен обоснованно | пре-existing класс гонки T-162 (stale-маркер composing); отсрочка приемлема, отдельная задача по запросу владельца (рекомендация §4.5 круга 1 допускает) |

## 1. Что проверено и подтверждено (без дефектов)

### 1.1 D1 — канонизация и непосредственный downstream пустого окна
- `canonicalizeNarrowingEnd` (1708–1720): при `e == lineStartOffset(line)`,
  `line == startLine` и `current.endOffset != null` → `endExclusive = startLine`
  (пустое окно), `endOffset = null`. Null-режим (`current.endOffset == null`)
  сохраняет `maxOf(line, startLine+1)` — прежняя конвенция ≥1 строки ✓.
- `EditorWindow` допускает `endExclusive == startLine` (EditorWindow.kt:20–22) ✓;
  `windowText` пустого окна = "" (EditorBuffer.kt:262) ✓.
- `revalidateWindow` (3658–3673): пустое окно `endExclusive <= lineCount`,
  `endOffset == null` → early-return, окно не сбрасывается ✓.
- screen: `narrowedWindowOf` (3901–3905) принимает пустое окно
  (`endExclusive <= lineCount`); `text` = "" (1228–1239); `statusPercent`
  accessible=0 → `EditorStatus.percent` возвращает 100 («Bot»), деления на ноль
  нет (EditorStatus.kt:34) ✓.
- JVM-тесты D1 (delete-all + single-line) корректны: буфер/хвост сохранён,
  visibleSlice пуст ✓. **Пробел — downstream N1/N5 (ниже).**

### 1.2 D2 — query-replace
- `replaceCorpus` клипается до EGV (1417–1418), паритет view-корпуса поиска ✓.
- `applyReplacement` кламп входов `[B,E]` в partial (1478–1482), defense in depth
  поверх клипнутого корпуса ✓; span передаётся в applyMxEdit → маркер сдвигается ✓.
- wrap-семантика не сломана: `startQueryReplace` cursor coerce в
  `[origin, origin+corpus.length]` (1287), `wrapLimit`/`searchFrom` в абсолютных
  LF-координатах, дельта после wrap-правки следует за длиной (1496–1497) ✓.
- тест: NoMatches для «C» (только в хвосте) + положительный контроль «rowA»→«rowZ»
  (E=17 не меняется) — ассерты строгие, не ослаблены ✓.

### 1.3 D3 — org-table (непосредственные сценарии)
- отказ при изменении слитой строки (865–870): `result.lines[mergedLine] !=
  buffer[mergedLine]` → noop-журнал + `false`; буфер/маркер нетронуты ✓.
- moveColumnAt идёт через тот же applyTableAction → тот же refusal ✓.
- таблицы строго до слитой строки: сдвиг E байтовой дельтой (898–906),
  `minOf(oldE+deltaBytes, cap)`, канонизация; число строк не меняется ✓.
- D3-фикстуры сверены трассировкой: refusal-кейс (слитая строка сама табличная,
  выравнивание меняет её → отказ) и shift-кейс («| a |b|»→«| a | b |», +2 байта,
  E=egv+3, хвост «X* B» дословно) — ожидания корректны ✓. **Пробел — N2.**

### 1.4 D4 — core + mc (заявленные пути)
- core `deleteBackward`/`deleteForward` (MultiCursorState.kt:80–113): аддитивные
  `pointMin=0`/`pointMax=editableLength` — дефолты байт-в-байт прежние;
  защитный `coerceAtMost(point)`/`coerceAtLeast(point)` даёт zero-width, не
  инверсию ✓. 3 core-теста (кламп/инертность C-d на EGV/DEL на B) корректны ✓.
- VM `mcDeleteForward` max=EGV (2708), `mcDeleteBackward` min=B (2679–2683),
  `mcImeEdit.DeleteBackward` min=B (2744–2759); fallback через rangeFor ✓.
  null-режим не клампится (max=length/min=0) — нулевое изменение ✓.
- mc-DEL-фикстура (fake на 13 удаляет разделитель 12, «body» склеивается с
  видимой частью, master на B инертен, E=16) — трассировка подтверждает
  ожидание, ассерт не ослаблен ✓. **Пробел — N4.**

### 1.5 D5 — headline на слитой строке (непосредственный сценарий)
- амандмент соответствует коду (1772–1777): `editedLine == endExclusive−1 &&
  deltaLines == 0 → oldEnd + deltaBytes`; вставка/удаление строк вокруг
  (deltaLines != 0) и правки после слитой строки E не двигают ✓.
- D5-тест (yank «* X», org-todo вставляет «TODO » ДО E, E=12, visibleSlice
  «* A\n* TODO X») — трассировка подтверждает, ассерты строгие ✓. **Пробел — N3.**

### 1.6 D6 — mc-замена региона до E
- `shiftNarrowingEndForMc.boundaryEdit` (1803–1807): `edit.end == oldE &&
  replacement.isNotEmpty() && !endsWith("\n")` — создание partial расширено с
  чистой вставки на замену (FR-4 amend T-335 N-1) ✓; чистое удаление (empty repl)
  и замена с `\n` partial не создают ✓.
- `shiftMcBoundaries.mergeText` (3026–3038): замена, кончающаяся ТОЧНО на END
  (`endOffset == lineStartOffset(endExclusive)`), без `\n`, растит окно на 1;
  guard `endExclusive < old.lineCount` (EOF не растёт) ✓; partial-режим не
  растит повторно (E < lineStart(endExclusive), условие ложно) ✓.
- D6-тест (fallback, регион [4,13)→«X», E=5, visibleSlice «X») — трассировка
  подтверждает; M-5/M-6 mc-кейсы не сломаны (заявлены зелёными) ✓.

### 1.7 Регресс-безопасность / запреты
- core-дефолты аддитивны, null-режим конструктивно байт-в-байт прежний ✓.
- `EditorWindow`/`EmacsMotion` не менялись (diff только VM + MultiCursorState +
  тесты + docs) ✓; буфер не «чинится» разделителем ✓; новых зависимостей нет ✓.
- EXPECTED_TOTAL без изменений (527) — новые тесты JVM/core, raw-счётчик
  androidTest не затронут ✓.

## 2. Новые находки круга 2

### N1 — major: пустое окно D1 — null-режим; следующий набор раскрывает скрытый хвост (downstream D1)

**Локация:** `onTextChanged` null-ветка (EditorViewModel.kt:637–644) →
`EditorBuffer.replaceWindowEdit` empty-range (EditorBuffer.kt:319–329);
аналогично `onWindowTextChanged` null-ветка → `replaceWindowEditPreservingEndings`
→ `insertAtBoundary` (EditorBuffer.kt:486–489).

**Механизм.** Канонизация D1 создаёт пустое окно `(start,start)` с
`endOffset = null` (инвариант non-null маркера для пустого окна невозможен:
`lineStart(end−1) < E < lineStart(end)` не определён при `end == start`). Т.е.
пустое окно — это NULL-режим. Следующий набор идёт по null-ветке
`replaceWindowEdit(empty range, text)`: текст БЕЗ завершающего `\n` вставляется
на границе строки и физически сливается со СЛЕДУЮЩЕЙ строкой — которая после
delete-all состоит ТОЛЬКО из скрытого хвоста (следующая задача). Окно растёт до
`(start, start+1)`, `endOffset` остаётся null → видимая часть = вся слитая строка
включая хвост. Симптом T-373 («следующая задача видна») возвращается на следующем
же keystroke. Emacs: набор в пустом сужении (BEGV==EGV) двигает EGV за вставленный
текст (insertion-type t), хвост остаётся скрыт.

**Достижимость:** сужение → partial (yank на point-max) → выделить всё видимое +
DEL (delete-all, сценарий D1) → набрать символ. Штатная последовательность
«переписать тело задачи». Both whole-file и оконный режим.

**Нарушение:** S-017 FR-4 amend T-373 («следующая задача за EGV НЕ видна»),
FR-5; амандмент D1 («хвост не раскрывается») — закрыт только в момент delete-all,
не сквозь последующие правки. Пробел амандмента: он не описывает downstream
пустого окна (null-режим с 0 строк — состояние, которого прежде не было).

**Репродьюсер (JVM, паттерн EditorViewModelNarrowingEndTest):**
```kotlin
@Test fun `typing into the emptied partial slice keeps the next task hidden`() = runTest {
    val vm = merged()                 // "* A\n* B\nbody\nrowA* C\n", window (1,4), EGV=17
    vm.onTextChanged("")              // D1: пустое окно (1,1), хвост скрыт
    assertTrue(vm.visibleSlice().isEmpty())
    vm.onTextChanged("x")             // следующий набор
    // ОЖИДАНИЕ (канон Emacs / FR-4): хвост "* C" скрыт, виден только "x"
    assertEquals("x", vm.visibleSlice())
    // ФАКТ: buffer=="* A\nx* C\n", window=(1,2), endOffset=null,
    //       visibleSlice()=="x* C\n" — задача C раскрыта
}
```
Вариант single-line: `"* A\n* B\n"`, сужение [0,1), yank "x" → E=5;
`onTextChanged("")` → окно (0,0); `onTextChanged("y")` → «y* B» виден.
Оконный вариант — через `onWindowTextChanged` (insertAtBoundary merge).

**Существующие тесты:** D1-тесты проверяют только delete-all в одиночку;
набор после delete-all не покрыт.

**Направление фикса (для исполнителя, не правка ревью):** пустое окно должно
сохранять маркерную семантику при последующих правках — либо typing-ветка
распознаёт пустое окно и создаёт partial на merge (как span-пути yank/mxInsertText
уже делают корректно), либо иное представление пустого среза, не сваливающееся в
null-режим. Span-пути (yank/mxInsertText/mc) на пустом окне partial создают
корректно — дефект специфичен для typing/null-ветки.

---

### N2 — minor: table-отказ проверяет только слитую строку; строки ПОСЛЕ неё правятся и сдвигают E (остаток D3)

**Локация:** `applyTableAction` refusal (EditorViewModel.kt:865–870) + marker
shift (898–906); `OrgTable.tableRange` (OrgTable.kt:82–90) — таблица = максимальная
цепочка смежных табличных строк, может продолжаться ЗА слитой строкой.

**Механизм.** Refusal срабатывает только если изменена САМА слитая строка
(`result.lines[mergedLine] != buffer[mergedLine]`). Если слитая строка — табличная
и УЖЕ выровнена (не меняется), а табличные строки ПОСЛЕ неё (вне сужения, за EGV)
меняются, отказ не срабатывает: `applyTableLines` пишет их (байты за EGV
изменены — FR-4/FR-5), а marker shift считает `deltaBytes` по ВСЕМУ буферу
(включая post-E дельту) → E сдвигается на чужую дельту → часть хвоста раскрывается
(при большой дельте — cap → сброс маркера → раскрытие целой слитой строки).

**Достижимость (контривед):** требует yank ТОЧНО выровненного табличного фрагмента
(например `"| q    "` с точным padding) + невыровненные табличные строки за
сужением. Не штатный жест, но логический пробел реален: отказ должен проверять
ЛЮБУЮ строку `>= mergedLine`, а не только слитую; дельта для E — только по правкам
ДО E.

**Нарушение:** FR-4 amend («правки после EGV маркер не трогают», «не
редактируется»), FR-5. Амандмент D3 сформулирован уже спеки («выравнивание,
затрагивающее слитую строку» — только слитая, не строки после).

**Репродьюсер (JVM):**
```kotlin
@Test fun `table align must not edit rows after the merged line`() = runTest {
    // "* A\n| a | b |\n| x | y |\n| long | z |\n", сужение [0,2) (focus A 0..1)
    val ring = KillRing().apply { push("| q    ") } // точно выровненный фрагмент
    val vm = loaded(fixture, killRing = ring, narrowingSession = focusA(0..1))
    val egv = /* lineStart(2) */ 14
    vm.yank(egv) // слитая строка 2 = "| q    | x | y |", EGV=21, window (0,3)
    vm.onTableTab(5) // выравнивает строки 1..3; слитая строка 2 НЕ меняется,
                     // строки 1 и 3 (за EGV) меняются
    // ОЖИДАНИЕ: отказ ЛИБО сдвиг E только по pre-E дельте; строка 3 дословна, хвост скрыт
    assertTrue(vm.text().endsWith("| long | z |\n"))   // строка 3 не правится
    assertTrue(!vm.visibleSlice().contains("| x"))     // хвост скрыт
    // ФАКТ: строка 3 → "| long | z |   |" (+4), E=21+11=32 (вместо 28),
    //       visibleSlice раскрывает "| x " хвоста
}
```

**Существующие тесты:** D3-тесты — слитая строка меняется (refusal) либо таблица
строго до слитой; случай «слитая не меняется + строки после меняются» не покрыт.

---

### N3 — minor: D5 сдвигает E для внутристрочной правки ПОСЛЕ E при коротком yank (остаток D5)

**Локация:** `shiftNarrowingEndForMxEdit` no-span (EditorViewModel.kt:1772–1777);
`TodoKeywordEdit.insert` (TodoKeywordEdit.kt:101–115) — вставка keyword после
stars+whitespace.

**Механизм.** D5-правило `editedLine == endExclusive−1 && deltaLines == 0 →
oldEnd + deltaBytes` предполагает, что внутристрочная правка слитой строки всегда
ДО E. Но если yank КОРОЧЕ stars+gap (например `"*"`), E оказывается в начале
слитой строки, а keyword-вставка org-todo (после stars+space) — ПОСЛЕ E.
Правка после EGV не должна двигать маркер (Emacs), но правило сдвигает E на
deltaBytes → часть скрытого хвоста раскрывается.

**Достижимость (контривед):** yank одиночной `"*"` (или `"**"`) на point-max +
org-todo на слитой строке. Копирование одного символа-звёздочки — легальный, но
нештатный жест. Для yank полноценного заголовка (`"* X"`) keyword-вставка ДО E —
непосредственный сценарий D5 корректен.

**Нарушение:** FR-4 amend («правки после EGV его не трогают»). Амандмент D5
(«внутристрочные правки … меняют видимый префикс ДО E») — предпосылка не всегда
верна. No-span путь не знает позицию правки внутри строки и не может отличить
до-E от после-E.

**Репродьюсер (JVM):**
```kotlin
@Test fun `org-todo after a short star yank must not shift EGV past the edit`() = runTest {
    // "* A\n* B\n", сужение [0,1) (focus A 0..0), kill-ring "*"
    val vm = loaded("* A\n* B\n", killRing = ring("*"), narrowingSession = focusA(0..0))
    vm.yank(4)                       // "* A\n** B\n", EGV=5, window (0,2)
    vm.mxCycleTodo(5, TodoKeywordSet.DEFAULT) // вставка "TODO " на offset 7 (> EGV=5)
    // ОЖИДАНИЕ (Emacs: правка после EGV): EGV остаётся 5, виден "*"
    assertEquals(5, vm.narrowingState.value.endOffset)
    // ФАКТ: EGV=10, visibleSlice=="** TOD" — байты хвоста раскрыты
}
```
Смежное наблюдение (не отдельный дефект): при снятии keyword, ПЕРЕСЕКАЮЩЕМ E
(yank `"* TODO"` + хвост `" rest"`), no-span byte-delta аппроксимация даёт E′ на 1
меньше канонного `from+lenLF` — видимо сужение чуть короче, но хвост скрыт;
последствие ограничено, в рамках принятой амандментом аппроксимации.

**Существующие тесты:** D5-тест — yank полноценного заголовка (правка до E);
короткий yank / правка после E не покрыты.

---

### N4 — minor: D4-кламп не распространён на mcImeEdit.DeleteForward (неполнота D4)

**Локация:** `mcImeEdit` DeleteForward-ветка (EditorViewModel.kt:2771–2792):
`rangeFor` клампится `length` (весь буфер), `state.deleteForward(..., edit.count)`
без `pointMax`; fallback `DeleteBackward` (2768) — `maxOf(0, at−count)`, не B.

**Механизм.** D4-амандмент клампит `C-d`/`DEL`/`IME-backspace`, но не
`IME-forward-delete`. В partial-режиме `mcImeEdit.DeleteForward(at=E, count≥1)`
удаляет первый символ скрытого хвоста (диапазон не клампится EGV) — тот же дефект,
что D4, через непроклампленный путь. Аналогично fallback `DeleteBackward(at=B)`
правит текст ДО сужения.

**Достижимость:** UI-путь сейчас не генерирует out-of-range diff (поле клипнуто до
EGV, forward-delete на конце поля невозможен) — независимо не воспроизводится без
гонки D7 (stale-поле). Но `mcImeEdit` — публичный API VM; defense-in-depth должен
клампить, как mcDeleteForward. Классификация minor (гигиена/неполнота амандмента,
не самостоятельно достижимый UI-дефект).

**Нарушение:** FR-4 amend / FR-5 (потенциально), дух D4 («mc-удаления клампятся
[B,E]»). Амандмент D4 перечисляет не все deletion-пути.

**Репродьюсер (JVM, прямой вызов API):**
```kotlin
@Test fun `mc IME forward-delete at EGV must not delete the hidden tail`() = runTest {
    val vm = merged()                 // EGV=17, хвост "* C" с offset 17
    vm.mcMarkNextLines(8)
    vm.movePointTo(8, 17, "hardware", "test") // master на EGV
    vm.mcImeEdit(McImeEdit.DeleteForward(at = 17, count = 1))
    // ОЖИДАНИЕ: инертно на EGV (end-of-buffer), хвост дословно
    assertEquals("* A\n* B\nbody\nrowA* C\n", vm.text())
    // ФАКТ: удалён '*' хвоста → "* A\n* B\nbody\nrowA C\n"
}
```

**Существующие тесты:** D4-тесты — C-d/DEL (mcDeleteForward/mcDeleteBackward);
mcImeEdit.DeleteForward на EGV не покрыт.

---

### N5 — minor: undo/redo пустого окна — looksLikeFocusHeadline читает хвост → widen (downstream D1)

**Локация:** `applyRestoredWindow` (EditorViewModel.kt:3225–3228) →
`looksLikeFocusHeadline` (3604–3608): `buffer.lines.getOrNull(window.startLine)`.

**Механизм.** Для пустого окна `(start,start)` `lines[startLine]` — строка ЗА
окном (скрытый хвост, следующая задача), а не сфокусированный заголовок. После
delete-all заголовок фокуса удалён, хвост не содержит title →
`looksLikeFocusHeadline` = false → undo/redo снапшота пустого окна сбрасывает
окно в widen (`focusLost`). Хвост становится виден (весь файл). Проверка
`looksLikeFocusHeadline` пре-existing (класс валидации FR-8), но пустое окно —
новое состояние D1, делающее её достижимой именно для сужения с удалённым
заголовком. Спека edge case «пользователь удалил сфокусированный заголовок →
диапазон остаётся текстовой областью» — widen с пояснением это санкционированный
FR-8 fallback, не молчаливая порча; потому minor.

**Достижимость:** delete-all (пустое окно) → undo → redo.

**Нарушение:** FR-4 amend (хвост виден после redo), FR-8 edge case (диапазон
должен оставаться). Пре-existing класс валидации, newly reachable via D1.

**Репродьюсер (JVM):**
```kotlin
@Test fun `redo of the emptied slice keeps the narrowing`() = runTest {
    val vm = merged()
    vm.onTextChanged("")              // пустое окно (1,1)
    vm.undo()                         // восстанавливает partial (1,4) EGV=17
    vm.redo()                         // восстанавливает снапшот пустого окна (1,1)
    // ОЖИДАНИЕ: пустое сужение сохранено, хвост скрыт
    assertNotNull(vm.narrowingState.value.window)
    assertTrue(vm.visibleSlice().isEmpty())
    // ФАКТ: window=null, focusLost=true, visibleSlice=="* A\n* C\n" (весь файл)
}
```

**Существующие тесты:** undo/redo partial covered (снапшот с endOffset), но
undo/redo именно пустого окна — нет.

## 3. Достаточность тестов круга 2

- **+11 JVM +3 core** соответствуют заявленным D1–D6/D8-репродьюсерам; ожидания
  сверены трассировкой (D3-фикстуры, mc-DEL fake-разделитель, D5/D6/EOF/CRLF) —
  все корректны, **ослабленных ассертов нет**: D1 ассертит пустой visibleSlice +
  сохранность буфера; D2 — NoMatches + положительный контроль с точным EGV;
  D3 — дословный буфер + точный EGV + скрытость хвоста; D4 — точный буфер + EGV;
  D5/D6 — точный буфер + EGV + visibleSlice; core — точный буфер + masterPoint.
- **Пробелы покрытия** (следствие N1–N5): набор после delete-all (N1);
  undo/redo пустого окна (N5); таблица со слитой строкой, не меняющейся при
  выравнивании, и строками после неё (N2); короткий yank + org-todo (N3);
  mcImeEdit.DeleteForward на EGV (N4). Каждый закрывается репродьюсером
  соответствующей находки.
- Мутационный план круга 2 не расширялся (m1–m4/m6 круга 1); пути N1–N5 мутациями
  не покрыты — то же ограничение полноты, что D8.10 круга 1 (наблюдение, не
  отдельный дефект: контракт круга 2 мутации не требовал).
- Заявленные проверки круга 2 (JVM полные SUCCESS, instrumented 129/129,
  check.sh SUCCESS, Maestro 4/4 с environmental-ретраем 00, 9 red до фикса)
  приняты как заявленные в отчёте о фикс-круге; независимо не перепрогонялись.
  Red→green репродьюсеров D1–D6 согласуется с трассировкой (до фикса каждый из
  D1–D6 действительно давал описанный дефект).

## 4. Оценка AC и рекомендаций круга 1

| Пункт | Статус | Комментарий |
|---|---|---|
| AC-1 | ✓ | основной сценарий остаётся исправленным (круг 1 подтверждён; круг 2 не регрессит) |
| AC-2 | ✓ | регресс заявлен зелёным; null-режим конструктивно прежний (core-дефолты аддитивны); амандменты D3/D5/D6 зафиксированы в контракте до фикса |
| AC-3 | ✓ (принято как заявлено) | Maestro 4/4; ретрай 00 — environmental (SAF-пикер), путь фиксом не затронут |
| AC-4 | ✓ (принято как заявлено) | мутации круга 1 m1–m4/m6; полнота плана ограничена (наблюдение §3) |
| Ревью §4.1 (D2/D4) | выполнено частично | D2 полностью; D4 — заявленные пути, пробел N4 |
| Ревью §4.2 (D1) | выполнено частично | пустое окно по контракту; downstream N1/N5 |
| Ревью §4.3 (D3) | выполнено частично | решение primary (отказ + сдвиг) реализовано; пробел N2 |
| Ревью §4.4 (D5/D6) | выполнено частично | амандменты + код; D6 полностью, D5 пробел N3 |
| Ревью §4.5 (D7) | выполнено | отсрочка с обоснованием, приемлема |
| Ревью §4.6 (D8) | выполнено частично | репродьюсеры D1–D6 добавлены; downstream-пробелы §3 |

## 5. Рекомендации круга 2

1. **N1 (major)** — разобрать до закрытия T-373: пустое окно не должно сваливаться
   в null-режим typing-путей (фикс typing-ветки либо иное представление пустого
   среза + амандмент контракта D1). Минимальный репродьюсер — §2 N1.
2. **N2–N5 (minor)** — по решению владельца: фикс в этом же пакете (все четыре
   локальны: refusal по строкам `>= mergedLine` + дельта только pre-E; уточнение
   D5-правила/кламп headline-таргетинга; кламп mcImeEdit.DeleteForward/fallback;
   валидация пустого окна в applyRestoredWindow) либо явный амандмент + принятие
   с отдельной задачей. N4/N5 разумно закрыть сразу (однострочные кламп/условие).
3. Повторное независимое ревью (R-REVIEW-IND) — на пакет по N1 (+N2–N5, если
   фиксируются); круг 3.
4. D7 — оставить отложенным (пре-existing T-162), отдельная задача по запросу
   владельца; N4 отмечает смежный непроклампленный путь, который стоит включить
   в ту же задачу, если она будет открыта.

## 6. Приложение: проверенные файлы круга 2

- diff `b7dd42b`: EditorViewModel.kt (+141/−39: D1-канонизация, D2-клип/кламп,
  D3-refusal/сдвиг, D4-клампы mc, D5-no-span, D6-boundaryEdit/mergeText),
  MultiCursorState.kt (+32/−16: аддитивные pointMin/pointMax + coerce),
  EditorViewModelNarrowingEndTest.kt (+175: 11 JVM), MultiCursorStateTest.kt
  (+27: 3 core), task-файл (амандменты + отчёт круга 2), отчёт круга 1 (в коммите).
- Контекст (трассировка downstream, не менялся): EditorBuffer.kt
  (replaceWindowEdit empty-range / insertAtBoundary / windowText / grownWindow),
  EditorWindow.kt, EditorScreen.kt (narrowedWindowOf / text / statusPercent),
  EditorStatus.kt (percent), OrgTable.kt (tableRange/alignAt/moveColumnAt),
  TodoKeywordEdit.kt (insert/remove), HeadingAtCursor.kt, McImeDiff.kt,
  keepNarrowingCoveringWindow / revalidateWindow / applyRestoredWindow /
  looksLikeFocusHeadline / shiftMcBoundaries / applyMcEdit (noop-guard m-1).

---

# Круг 3 (коммит e139435)

- **Вход:** спека S-017 (FR-3/FR-4 amend T-335 + amend T-373, FR-5); контракт
  T-373 (§ Контракт реализации, § Амандменты по ревью круг 2 (круг 3): N1/N4/N5,
  N2/N3 отложены владельцем); отчёт кругов 1–2 (D1–D8, N1–N5); diff
  `git show e139435`. Контекст `3570e28`/`b7dd42b` — только взаимодействие,
  целиком не перепроверялся. История реализации и объяснения автора не
  запрашивались; отчёт о фикс-круге в task-файле использован только как перечень
  заявленных проверок (не как доказательство).
- **Ревьюер:** субагент, свежий контекст. Код не правился; единственная запись —
  эта секция.
- **Метод:** статический разбор diff + текущего кода затронутых путей и их
  downstream (`canonicalizeNarrowingEnd`, `keepNarrowingCoveringWindow`,
  `EditWindowController`, `EditorBuffer.replaceWindowEdit`/`insertAtBoundary`,
  `applyRestoredWindow`/`resolveNarrowing`/`windowFor`, `mcBounds`/`movePointTo`).
  Трассировка граничных случаев по коду. JVM/instrumented/Maestro ревьюером
  независимо не перепрогонялись — репродьюсеры ниже даны как тест-спецификации
  для исполнителя (паритет метода кругов 1–2).

## Вердикт круга 3

**Условный pass.** N5 закрыт полностью и корректно; N4 закрыт в основном
сценарии (DeleteForward fan-out/fallback клампится EGV, null-режим байт-в-байт
прежний); N1 закрыт для whole-file typing (одно- и многострочный набор,
трассировка + тест) и для оконного ОДНОстрочного набора, но **оконный
многострочный batch-набор в пустое окно не канонизируется** — собственная
правка пользователя становится невидимой (класс D-1/N-1, FR-4 amend T-335).
Запреты соблюдены (`EditorWindow`/`EmacsMotion` не менялись, буфер не «чинится»,
новых зависимостей нет, null-режим конструктивно прежний). N2/N3/D7 отложены
владельцем — фикс круга 3 их не усугубил (не переподнимаются).

**Счётчик новых находок круга 3: blocker 0 / major 1 / minor 1.**

| # | Severity | Суть | Путь | Связь |
|---|---|---|---|---|
| K1 | major | оконный многострочный набор (без завершающего `\n`) в пустое окно: `keepNarrowingCoveringWindow` растит outer до непустого ДО N1-блока → блок пропускается → null-окно на 1 строку, собственные строки правки невидимы | onWindowTextChanged N1-блок / keepNarrowingCoveringWindow | остаток N1 |
| K2 | minor | fallback `DeleteBackward` клампится только снизу (`partialMin`); верх `edit.at` не клампится `partialMax` — out-of-range API-вызов правит хвост за EGV | mcImeEdit DeleteBackward fallback | остаток N4 (defense-in-depth) |

## Статус N1/N4/N5 (круг 3)

| # | Статус | Комментарий |
|---|---|---|
| N1 | закрыт частично | whole-file: пустое окно → `E′=B+lenLF(text)`, без `\n` partial / с `\n` построчно — корректно (тест + трассировка). Оконный: однострочный merge (delta==0) корректен; многострочный batch без `\n` — K1 |
| N4 | закрыт (основной сценарий) | DeleteForward fan-out (`rangeFor`/`deleteForward(pointMax)`) + fallback клампятся EGV; null-режим `partialMax=length`/`partialMin=0` — нулевое изменение. Остаток K2 (minor, верх fallback DeleteBackward) |
| N5 | закрыт | `looksLikeFocusHeadline(empty)=true`; undo/redo пустого снапшота сохраняет сужение (тест); `resolveNarrowing`/`windowFor` пустых окон не создают → ложных сужений нет |

## 1. Что проверено и подтверждено (без дефектов)

### 1.1 N1 — whole-file typing (onTextChanged)
- N1-блок (EditorViewModel.kt:645–652) в null-ветке срабатывает ТОЛЬКО при
  `window.startLine == window.endExclusive` (старое окно пустое); непустое
  null-окно и partial-ветка не затронуты → нормальный typing не сломан ✓.
- `replaceWindowEdit` empty-range (EditorBuffer.kt:321–329) вставляет текст на
  границе B; без `\n` сливается со следующей строкой (хвост). `b` считается по
  СТАРОМУ буферу — для вставки на B координата B в новом буфере не меняется ✓.
- `canonicalizeNarrowingEnd(next, start, B+lenLF(text))` (1712–1744): без `\n`
  E внутри слитой строки → partial `(start, line+1)`, хвост скрыт; с `\n`
  E на начале строки → построчный конец; `E==docLen` → до EOF ✓.
- Тест `typing after delete-all…`: «X» → buffer `* A\nX* C\n`, EGV=5,
  visibleSlice «X»; «X\nY» → partial-ветка `replaceRanges([4,5))`, EGV=7,
  visibleSlice «X\nY» — трассировка подтверждает, ассерты строгие ✓.
- `text==""` в пустое окно → `replaceWindowEdit` no-op (`normalized==windowText`)
  → early-return, состояние не меняется ✓.

### 1.2 N1 — оконный однострочный набор (onWindowTextChanged)
- Пустое outer `(s,s)`, `endOffset=null` → null-ветка (740–744):
  `replaceWindowEditPreservingEndings` empty-range → `insertAtBoundary`
  (EditorBuffer.kt:486–489) merge без `\n`, delta строк == 0.
- `keepNarrowingCoveringWindow` (3565–3579): delta==0 → early-return, outer
  остаётся `(s,s)` → N1-блок (776–784) срабатывает: `ws=B`,
  `canonicalize(updated, s, B+lenLF(text))` → partial, хвост скрыт ✓.
- `EditWindowController.setOuterBounds`/`setWindow` для пустых bounds дают
  окно `(s,s)` (EditWindowController.kt:248–252, 270–274) — пустое сужение
  переживает controller ✓. `ws` по `window.startLine` == `outerAfter.startLine`
  (bounds-check 708–711 принуждает editWindow==(s,s)) — координатно консистентно ✓.
- Набор с завершающим `\n` (delta>0): `keepNarrowing` растит outer ровно на
  число новых строк → построчный конец, хвост скрыт — корректно (N1-блок не
  нужен, результат совпадает с амандментом) ✓.

### 1.3 N4 — mcImeEdit (заявленные пути)
- `partialMin`/`partialMax` (2753–2761): partial → B/EGV; null → 0/length.
  DeleteForward fan-out `rangeFor` (2799–2802) клампится `partialMax`,
  `state.deleteForward(pointMax=partialMax)` (2808), fallback (2817)
  `minOf(partialMax, at+count)` ✓.
- Курсоры клампятся `[B,E]` (`mcBounds` 2315–2322, `movePointTo` 1993–1996) →
  нижняя граница fan-out безопасна; region-ветка (mark) в пределах `[B,E]` ✓.
- Тест `mc IME delete-forward at EGV…`: master на E=17 инертен (zero-width),
  fake на 13 удаляет «r», EGV=16 — трассировка подтверждает ✓.
- null-режим: `partialMax=length`, `partialMin=0` — все клампы сводятся к
  прежним `length`/`0`, нулевое изменение поведения ✓.

### 1.4 N5 — looksLikeFocusHeadline / undo-restored
- `looksLikeFocusHeadline` (3630–3638): пустое окно → true (проверять нечего);
  непустое — прежняя проверка `*`+title ✓.
- `applyRestoredWindow` (3244–3270): empty-window снапшот → true → окно
  сохраняется, `endOffset` валидируется (null для пустого) → нет ложного
  «фокус потерян»/widen ✓. Тест `undo redo of empty narrowing snapshot…`:
  undo → EGV=17, redo → window `(1,1)`, visibleSlice пуст, focusLost=false —
  трассировка подтверждает ✓.
- Ложных сужений не создаёт: `resolveNarrowing` (3610–3624) берёт окно из
  `windowFor` (3640–3647), который для пустого range возвращает null →
  пустые окна в resolve не попадают; `applySessionNarrowing` (3660–3677)
  «local window wins» сохраняет пустое окно без re-resolve ✓.

### 1.5 Регресс-безопасность / запреты
- Вся новая логика под guard пустого окна / `endOffset != null`; null-режим
  конструктивно байт-в-байт прежний ✓.
- `EditorWindow`/`EmacsMotion` не менялись (diff только VM + тесты + docs) ✓;
  буфер не «чинится» разделителем ✓; новых зависимостей нет ✓.
- EXPECTED_TOTAL не затронут (новые тесты JVM) ✓.
- N2/N3/D7 (отложены владельцем): фикс круга 3 их путей не касается —
  не усугублены ✓.

## 2. Новые находки круга 3

### K1 — major: оконный многострочный набор в пустое окно — собственная правка невидима (остаток N1)

**Локация:** `onWindowTextChanged` N1-блок (EditorViewModel.kt:776–784) в
связке с `keepNarrowingCoveringWindow` (3565–3579, вызов 760).

**Механизм.** Пустое outer `(s,s)` (после delete-all partial-среза), набор
многострочного текста БЕЗ завершающего `\n` одним коммитом (IME-paste/batch):
`insertAtBoundary` вставляет строки и сливает последнюю со скрытым хвостом,
delta строк > 0. `keepNarrowingCoveringWindow` (вызывается ДО N1-блока) растит
outer на delta: `(s,s) → (s,s+1)`. N1-блок проверяет `outerAfter.startLine ==
outerAfter.endExclusive` — outer уже НЕ пустое → блок пропускается;
`markerTarget == null` (null-режим) → маркер не создаётся. Результат:
null-окно `(s,s+1)` показывает только ПЕРВУЮ набранную строку; остальные
строки правки (слитая с хвостом) — ЗА окном, невидимы до widen. Хвост при этом
скрыт (FR-5 не нарушена), но СОБСТВЕННАЯ правка пользователя невидима — класс
D-1/N-1 («невидимая вставка за статической границей», dogfood M80).

Асимметрия с whole-file: там N1-блок проверяет СТАРОЕ окно (`window.startLine ==
window.endExclusive`, 649) и срабатывает независимо от роста `edit.window`;
в оконном проверяется outer ПОСЛЕ `keepNarrowing` — рост маскирует пустоту.

**Достижимость:** оконный режим (>150 KiB) → сужение → partial (yank на
point-max) → выделить всё видимое + DEL (пустое окно, editWindow стартует на
границе сужения) → многострочная вставка одним коммитом (paste). Последовательный
посимвольный набор НЕ задевает (каждый коммит однострочный; Enter идёт через
partial-ветку). Уже уже N1, но штатный жест (paste в опустошённую задачу).

**Нарушение:** S-017 FR-4 amend T-335 («вставка на границе конца принадлежит
диапазону — конец растёт до exclusive-конца последней ТРОНУТОЙ строки») и
амандмент N1 («оконный typing-путь канонизирует `E′=B+lenLF(text)`»).

**Репродьюсер (JVM, паттерн `windowed partial typing preserves the hidden tail`):**
```kotlin
@Test fun `windowed multiline typing into emptied slice keeps own lines visible`() = runTest {
    // >150 KiB фикстура (как windowed partial typing), сужение Sub, yank "rowA"
    // на EGV → partial; editWindow стартует на границе сужения (ws==B).
    val viewModel = /* windowed merged fixture */
    val editWindow = requireNotNull(viewModel.windowState.value.window)
    viewModel.onWindowTextChanged(editWindow, "")          // delete-all → пустое (s,s)
    assertTrue(viewModel.visibleSlice().isEmpty())
    val empty = requireNotNull(viewModel.windowState.value.window)
    viewModel.onWindowTextChanged(empty, "X\nY")           // batch без завершающего \n
    // ОЖИДАНИЕ (амандмент N1 / FR-4): partial E=B+3, видны ОБЕ свои строки, хвост скрыт
    assertEquals("X\nY", viewModel.visibleSlice())
    assertEquals(/* B+3 */ , viewModel.narrowingState.value.endOffset)
    // ФАКТ: endOffset==null, window=(s,s+1), visibleSlice()=="X\n" — «Y» невидим
}
```

**Существующие тесты:** N1-тест круга 3 — только whole-file (`onTextChanged`);
оконный N1 (одно- и многострочный) не покрыт. Однострочный оконный корректен
по трассировке, но также не закреплён тестом.

**Направление фикса (для исполнителя, не правка ревью):** фиксировать пустоту
outer ДО `keepNarrowingCoveringWindow` (паритет whole-file: захват старого
окна) либо вычислять `markerTarget` для пустого outer в null-ветке; канонизация
`E′=ws+lenLF(text)` после роста outer. Однострочный случай (delta==0) уже
корректен — фикс не должен его регрессить.

---

### K2 — minor: fallback DeleteBackward не клампится сверху (partialMax) — defense-in-depth асимметрия (остаток N4)

**Локация:** `mcImeEdit` DeleteBackward fallback (EditorViewModel.kt:2794):
`mcFallbackEdit(maxOf(partialMin, edit.at - edit.count), edit.at, "")` —
низ клампится B, верх `edit.at` НЕ клампится `partialMax`.

**Механизм.** Амандмент N4 требует кламп `[B,E]` для fallback DeleteBackward.
DeleteForward fallback клампится сверху (`minOf(partialMax, at+count)`, 2817),
DeleteBackward — только снизу. Для in-contract входов (`edit.at ≤ E`, поле
клипнуто) верх естественно ≤ E — дефект не проявляется. Для out-of-range
API-вызова (`edit.at > E`, тот же класс stale-поля/публичного API, что сам N4)
диапазон `[max(B,at−count), at)` выходит за EGV → правит байты скрытого хвоста.
`mcFallbackEdit` (2841–2846) coerces к длине БУФЕРА, не EGV.

**Достижимость:** UI-путь не генерирует `at > E` (поле клипнуто до EGV) —
как и сам N4, это гигиена публичного API / defense-in-depth, не самостоятельно
достижимый UI-дефект. Классификация minor.

**Нарушение:** дух амандмента N4 («fallback DeleteBackward клампятся [B,E]»);
FR-4 amend / FR-5 потенциально (при out-of-range входе).

**Репродьюсер (JVM, прямой вызов API):**
```kotlin
@Test fun `mc IME backward-delete fallback must not edit past EGV`() = runTest {
    val viewModel = merged()                       // EGV=17, хвост "* C" с 17
    viewModel.mcMarkNextLines(8)
    viewModel.movePointTo(8, 8, "hardware", "test") // master 8 ≠ edit.at → fallback
    viewModel.mcImeEdit(McImeEdit.DeleteBackward(at = 19, count = 1)) // out-of-range
    // ОЖИДАНИЕ: кламп [B,E] → инертно/в пределах [B,17], хвост дословно
    assertEquals("* A\n* B\nbody\nrowA* C\n", viewModel.text())
    // ФАКТ: from=max(4,18)=18, to=19 → удалён пробел хвоста → "rowA*C\n"
}
```

**Существующие тесты:** N4-тест — DeleteForward fan-out на EGV; fallback
DeleteBackward (тем более out-of-range) не покрыт.

**Направление фикса:** `minOf(partialMax, edit.at)` верх fallback DeleteBackward
(паритет DeleteForward fallback); для `at ≤ E` поведение не меняется.

## 3. Достаточность тестов круга 3

- **+3 JVM** соответствуют заявленным N1/N4/N5-репродьюсерам; ожидания сверены
  трассировкой — корректны, **ослабленных ассертов нет**: N1 — точный буфер +
  EGV + visibleSlice (одно- и многострочный); N4 — точный буфер + EGV; N5 —
  EGV после undo + окно/visibleSlice/focusLost после redo.
- **Пробелы покрытия** (следствие K1/K2 + незакрытые ветви амандмента):
  1. оконный N1 — однострочный (корректен по трассировке, не закреплён) и
     многострочный (K1, дефект);
  2. N1 набор с завершающим `\n` в пустое окно (построчная канонизация —
     трассировка верна, теста нет);
  3. N4 fallback DeleteForward / DeleteBackward (в т.ч. out-of-range K2);
  4. N5 redo пустого окна в ОКОННОМ режиме (тест — whole-file).
- Мутационный план круга 3 не расширялся; пути K1/K2 мутациями не покрыты —
  то же ограничение полноты, что D8.10 круга 1 / §3 круга 2 (наблюдение, не
  отдельный дефект: контракт круга 3 мутации не требовал).
- Заявленные проверки круга 3 (3 red→green, JVM полные SUCCESS, instrumented
  129/129, check.sh SUCCESS, Maestro 4/4 + check-90 FAIL=0) приняты как
  заявленные в отчёте о фикс-круге; независимо не перепрогонялись. Red→green
  N1/N4/N5 согласуется с трассировкой (до фикса каждый давал описанный дефект).

## 4. Оценка AC и рекомендаций круга 2

| Пункт | Статус | Комментарий |
|---|---|---|
| AC-1 | ✓ | основной сценарий остаётся исправленным (круг 1 подтверждён; круг 3 не регрессит) |
| AC-2 | ✓ | регресс заявлен зелёным; null-режим конструктивно прежний; амандменты N1/N4/N5 зафиксированы в контракте до фикса |
| AC-3 | ✓ (принято как заявлено) | Maestro 4/4 + check-90 FAIL=0 |
| AC-4 | ✓ (принято как заявлено) | мутации круга 1 m1–m4/m6; полнота плана ограничена (§3) |
| Ревью круга 2 §5.1 (N1) | выполнено частично | whole-file + оконный однострочный; остаток K1 (оконный многострочный) |
| Ревью круга 2 §5.2 (N4/N5) | выполнено | N5 полностью; N4 основной сценарий, остаток K2 (minor) |
| Ревью круга 2 §5.4 (D7) | выполнено | отложен обоснованно, не усугублён |

## 5. Рекомендации круга 3

1. **K1 (major)** — разобрать до закрытия T-373: оконный N1-блок должен
   фиксировать пустоту outer ДО `keepNarrowingCoveringWindow` (паритет
   whole-file) либо канонизировать маркер для пустого outer в null-ветке.
   Минимальный репродьюсер — §2 K1. Закрепить тестом и однострочный оконный
   случай (сейчас корректен, но не покрыт).
2. **K2 (minor)** — по решению владельца: однострочный кламп
   `minOf(partialMax, edit.at)` в fallback DeleteBackward (паритет
   DeleteForward) либо явный амандмент + принятие (defense-in-depth,
   UI-недостижим). Разумно закрыть сразу.
3. Повторное независимое ревью (R-REVIEW-IND) — на пакет по K1 (+K2, если
   фиксируется); круг 4.
4. N2/N3/D7 — оставить отложенными (решение владельца); фикс круга 3 их не
   усугубил. Пробелы тест-покрытия §3 (завершающий `\n`, fallback-пути,
   оконный N5) закрыть вместе с K1/K2.

## 6. Приложение: проверенные файлы круга 3

- diff `e139435`: EditorViewModel.kt (+38/−4: N1 whole-file/оконный блоки,
  N4 partialMin/partialMax + клампы DeleteForward/fallback DeleteBackward,
  N5 looksLikeFocusHeadline empty→true), EditorViewModelNarrowingEndTest.kt
  (+44: 3 JVM N1/N4/N5), task-файл (амандменты круга 3 + отчёт).
- Контекст (трассировка downstream, не менялся): EditorBuffer.kt
  (replaceWindowEdit empty-range / replaceWindowEditPreservingEndings /
  insertAtBoundary / grownWindow / windowText), EditWindowController.kt
  (setOuterBounds / setWindow / onDocumentChanged пустых bounds),
  canonicalizeNarrowingEnd / keepNarrowingCoveringWindow / revalidateWindow /
  applyRestoredWindow / resolveNarrowing / windowFor / applySessionNarrowing /
  mcBounds / movePointTo / mcFallbackEdit.

---

# Круг 4 (коммит 8ace96d)

- **Вход:** спека S-017 (FR-3/FR-4 amend T-335 + amend T-373, FR-5); контракт
  T-373 (§ Контракт реализации, § Амандменты по ревью круг 3 (круг 4): K1/K2,
  отчёты кругов); отчёт кругов 1–3 (D1–D8, N1–N5, K1/K2); diff `git show 8ace96d`.
  Контекст `3570e28`/`b7dd42b`/`e139435` — только взаимодействие, целиком не
  перепроверялся. История реализации и объяснения автора не запрашивались; отчёт
  о фикс-круге в task-файле использован только как перечень заявленных проверок
  (не как доказательство).
- **Ревьюер:** субагент, свежий контекст. Код не правился; единственная запись —
  эта секция.
- **Метод:** статический разбор diff + текущего кода затронутых путей и их
  downstream (`onWindowTextChanged` N1-блок / `keepNarrowingCoveringWindow`,
  `canonicalizeNarrowingEnd`, `mcFallbackEdit` и все 12 вызывающих путей,
  `mcImeEdit`, `EditWindowController.setOuterBounds/setWindow/onDocumentChanged`,
  `EditorBuffer.insertAtBoundary/grownWindow/windowText`). Трассировка граничных
  случаев по коду. JVM/instrumented/Maestro ревьюером независимо не перепрогонялись
  — паритет метода кругов 1–3; red→green и полные гейты приняты как заявленные.

## Вердикт круга 4

**Pass.** K1 и K2 закрыты полностью и корректно; новых дефектов не найдено.
Запреты соблюдены (`EditorWindow`/`EmacsMotion` не менялись — diff только VM +
JVM-тесты + task-docs; буфер не «чинится»; новых зависимостей нет; null-режим
конструктивно прежний). Отложенные владельцем D7/N2/N3 фикс круга 4 не усугубил
(их путей не касается).

**Счётчик новых находок круга 4: blocker 0 / major 0 / minor 0.**

## Статус K1/K2 (круг 4)

| # | Статус | Комментарий |
|---|---|---|
| K1 | закрыт | `outerWasEmpty` фиксируется по СТАРОМУ outer (`narrowingBefore.window`) ДО `keepNarrowingCoveringWindow` (EditorViewModel.kt:763–764); N1-блок (785–788) проверяет `outerWasEmpty`, а не пустоту `outerAfter` → рост outer при многострочном batch не маскирует пустоту. Паритет whole-file N1 (проверка старого окна). Трассировка + тест подтверждают |
| K2 | закрыт | кламп `[B,E]` перенесён в `mcFallbackEdit` (2849–2859) — покрывает ВСЕ 12 fallback-вызовов (mcYank/mcYankPop/mcInsert/mcDeleteBackward/mcDeleteForward overlap + mcImeEdit Insert/DeleteBackward/DeleteForward/Replace/Fallback и их overlap-фолбэки). Верх клампится (`to.coerceIn(from, partialEnd)`), инверсии нет; null-режим не клампится; возврат `Region(from, …)` использует клампнутый `from` |

## 1. Что проверено и подтверждено (без дефектов)

### 1.1 K1 — оконный batch-набор в пустое окно
- `outerWasEmpty = narrowingBefore.window?.let { it.startLine == it.endExclusive } == true`
  (763–764) захватывается ДО `keepNarrowingCoveringWindow` (765). `narrowingBefore`
  снят на 719, `_narrowing` между 719 и 765 не меняется (правка обновляет `_state`,
  не `_narrowing`) → `outerWasEmpty` отражает именно СТАРОЕ outer ✓.
- N1-блок (785–788): `markerTarget == null && outerWasEmpty && outerAfter != null`
  → `canonicalize(updated, outerAfter.startLine, ws + lfText(text).length)`,
  `ws = lineStartOffset(window.startLine)` по СТАРОМУ буферу. Для вставки на
  границе B пустого окна координата B в новом буфере не меняется ✓.
- **Многострочный batch без `\n` («X\nY»):** null-ветка →
  `replaceWindowEditPreservingEndings((s,s), "X\nY")` → `insertAtBoundary`
  (EditorBuffer.kt:444–506): блок `["X","Y"]`, `mergeTail=false`, последняя
  строка блока сливается с хвостом (`"Y* tail…"`, строка s+1), delta=+1,
  `grownWindow(s,2)=(s,s+2)`. `keepNarrowing` растит outer `(s,s)→(s,s+1)`.
  `outerWasEmpty=true` → N1-блок срабатывает: `E′=B+3` внутри строки s+1 →
  partial `(s,s+2)`, `endOffset=B+3`. Видны ОБЕ свои строки «X\nY», хвост скрыт ✓.
  До фикса: `outerAfter=(s,s+1)` непустое → блок пропускался → `endOffset=null`,
  «Y» невидим (K1 red) — согласуется с заявленным red→green ✓.
- **Однострочный («X»):** `insertAtBoundary` merge, delta=0 → `keepNarrowing`
  early-return, outer остаётся `(s,s)`; `outerWasEmpty=true` → N1-блок:
  `E′=B+1` → partial `(s,s+1)`, «X» виден, хвост скрыт. Не регрессит (до фикса
  тоже корректен — `outerAfter` пустое) ✓.
- **С завершающим `\n` («X\n» из пустого):** delta=+1, `keepNarrowing` растит
  `(s,s+1)`; N1-блок `E′=B+2=lineStart(s+1)` → канонизация в построчный конец
  `(s,s+1)`, `endOffset=null`, хвост скрыт ✓. (В тесте второй шаг «X\n» идёт уже
  из partial-состояния после «X» через uncapped-ветку `replaceRanges([B,E))` —
  `markerTarget!=null`, N1-блок не участвует; результат построчный, корректен ✓.)
- **Взаимодействие с capped/uncapped (`markerTarget != null`):** N1-блок guarded
  `markerTarget == null` — взаимоисключающ с marker-блоком (769–780), двойного
  срабатывания нет. Marker-блок кругом 4 не менялся ✓.
- **Нормальный typing непустого окна:** `outerWasEmpty=false` → N1-блок
  пропускается; поведение непустого null-окна и partial-веток не изменилось ✓.
- **Гарнесс `windowedNarrowed()`:** фикстура ~336 KiB (>150 KiB → оконный режим);
  outer 115 строк ≈ 4 KiB < 64 KiB byte-cap и < `targetLines=400` →
  `setOuterBounds` даёт `editWindow == outer` (EditWindowController.kt:266–281).
  После yank `editWindow=(6000,6116)=outer`; `onWindowTextChanged(editWindow,"")`
  опустошает ВЕСЬ outer → `(6000,6000)`, `visibleSlice` пуст (D1-канонизация
  partial→empty, `current.endOffset!=null`) → предусловие K1 достигнуто ✓.
  `requireNotNull(windowState.window)` неявно гарантирует оконный режим (в
  whole-file он null → тест упал бы, не «прошёл молча») ✓.

### 1.2 K2 — кламп fallback-путей
- `mcFallbackEdit` (2845–2883): `from = start.coerceIn(0,full)`,
  `to = endExclusive.coerceIn(from,full)` (прежняя защита от инверсии), затем в
  partial (`window!=null && endOffset!=null`): `b = lineStartOffset(startLine)`,
  `from = from.coerceIn(b, partialEnd)`, `to = to.coerceIn(from, partialEnd)`.
  Инвариант partial `B < E` (KDoc + `revalidateWindow`) гарантирует `b < partialEnd`
  → `coerceIn` корректен, инверсии нет; `to ≥ from` сохранён ✓.
- Покрыты ВСЕ fallback-пути (12 вызовов, grep подтверждён): overlap-фолбэки
  mcYank(2630)/mcYankPop(2658)/mcInsert(2678)/mcDeleteBackward(2710)/
  mcDeleteForward(2735) + mcImeEdit Insert(2769)/DeleteBackward(2786,2798)/
  DeleteForward(2809,2821)/Replace(2830)/Fallback(2834). Верх диапазона теперь
  клампится EGV для всех (асимметрия N4/K2 устранена) ✓.
- Двойной кламп с вызывающим путём (`maxOf(partialMin,…)`/`minOf(partialMax,…)`)
  идемпотентен (`coerceIn` композиция), инверсии не создаёт ✓.
- null-режим: `endOffset==null` → блок не выполняется; `window==null` → не
  выполняется. Нулевое изменение поведения ✓.
- Возврат `Region(from, (from+text.length).coerceAtMost(editableLength(next)))`
  (2882) использует клампнутый `from` — консистентен с фактической правкой ✓.
- **K2-тест трассировка:** `merged()` EGV=17; `mcMarkNextLines(8)` (master 8,
  fake 13), `movePointTo(8,17)` → master=17 (clamp EGV). `mcImeEdit(DeleteBackward(19,1))`:
  `at=19≠17` → fallback `mcFallbackEdit(maxOf(4,18)=18, 19, "")` → кламп
  `from=18→17`, `to=19→17` → zero-width `[17,17)` → `replaceRanges` no-op,
  `applyMcEdit` noop-guard (m-1) по содержанию → буфер/маркер нетронуты.
  `text()=="* A\n* B\nbody\nrowA* C\n"`, `endOffset=17`, возврат `true` ✓.
  До фикса: `[18,19)` удалял пробел хвоста → «rowA*C» (K2 red) ✓.
- `McImeEdit.DeleteBackward(at,count)` positional-args соответствуют sealed
  interface (McImeDiff.kt:85) ✓.

### 1.3 Регресс-безопасность / запреты
- Diff только `EditorViewModel.kt` (+27/−7), `EditorViewModelNarrowingEndTest.kt`
  (+75), task-docs (+29). `EditorWindow`/`EmacsMotion`/core не менялись ✓.
- Вся новая логика под guard пустого СТАРОГО outer (`outerWasEmpty`) /
  `endOffset != null`; null-режим конструктивно байт-в-байт прежний ✓.
- Буфер не «чинится» разделителем; новых зависимостей нет ✓.
- EXPECTED_TOTAL не затронут (новые тесты JVM, androidTest raw-счётчик прежний) ✓.
- D7/N2/N3 (отложены владельцем): путей круга 4 не касаются — не усугублены ✓.

## 2. Наблюдения (не дефекты)

1. **Восстановление null-паритета delete-all (благотворный побочный эффект K1).**
   До круга 4 N1-блок проверял пустоту `outerAfter`: при delete-all НЕпустого
   null-окна (`editWindow==outer`) `keepNarrowing` усушал outer до `(s,s)`, и блок
   ЛОЖНО срабатывал → `canonicalize` с `current.endOffset==null` ре-гроуил окно до
   `(s,s+1)` (показывал строку за удалённым диапазоном — остаточная N1-утечка в
   null-режиме, внесённая кругом 3). Круг 4 (`outerWasEmpty=false` для старого
   непустого окна) блок пропускает → окно остаётся пустым `(s,s)` = пре-T-373
   паритет; следующий набор корректно создаёт partial через N1. Это УЛУЧШЕНИЕ
   (устраняет остаточную утечку), не регресс; полный JVM-гейт заявлен зелёным →
   ни один тест не опирался на ре-гроу. Отмечено для полноты, дефектом не является.
2. **Остаточные пробелы покрытия (не требовались контрактом круга 4).** Из §3
   круга 3 не закрыты: N4 fallback `DeleteForward` out-of-range; N5 redo пустого
   окна в ОКОННОМ режиме (тест — whole-file). K2-кламп теперь покрывает и
   `DeleteForward` fallback конструктивно (общий `mcFallbackEdit`), но отдельного
   теста нет. Не усугублены; закрыть по желанию владельца вместе с отложенными.
3. **`Region` в `mcFallbackEdit` использует `text.length` (raw), не LF-длину**
   (2882) — для CRLF-вставки конец региона в raw-символах. Пре-existing (круг 4
   менял только кламп `from`/`to`, не формулу конца), не усугублён; вне объёма
   круга 4.

## 3. Достаточность тестов круга 4

- **+3 JVM** соответствуют заявленным K1/K2-репродьюсерам и амандменту; ожидания
  сверены трассировкой — корректны, **ослабленных ассертов нет**:
  - K1 batch: `assertNotNull(endOffset)` + точный `visibleSlice=="X\nY"` +
    `text().contains("Y* tail 0")` (хвост слит, но скрыт) — строгие ✓;
  - N1 оконный однострочный/`\n`: точный `visibleSlice` («X», затем «X\n»),
    `assertNotNull`/`assertNull(endOffset)`, скрытость хвоста — конструктивно
    зелёные до фикса (закреплены), корректны ✓;
  - K2 fallback: точный буфер + `endOffset=17` + возврат `true` — строгий ✓.
- Гарнесс `windowedNarrowed()` валиден (оконный режим, `editWindow==outer`,
  delete-all опустошает outer) — трассировка §1.1 подтверждает достижимость
  предусловия K1 ✓.
- Мутационный план круга 4 не расширялся; пути K1/K2 мутациями не покрыты — то же
  ограничение полноты, что D8.10 круга 1 / §3 кругов 2–3 (наблюдение, не дефект:
  контракт круга 4 мутации не требовал).
- Заявленные проверки круга 4 (2 red→green, JVM точечный/полный SUCCESS,
  instrumented 129/129, check.sh SUCCESS, Maestro 4/4 + check-90 FAIL=0) приняты
  как заявленные в отчёте о фикс-круге; независимо не перепрогонялись. Red→green
  K1/K2 согласуется с трассировкой (до фикса каждый давал описанный дефект).

## 4. Оценка AC и рекомендаций круга 3

| Пункт | Статус | Комментарий |
|---|---|---|
| AC-1 | ✓ | основной сценарий остаётся исправленным (круг 1 подтверждён; круг 4 не регрессит) |
| AC-2 | ✓ | регресс заявлен зелёным; null-режим конструктивно прежний (+ восстановление паритета delete-all, §2.1); амандменты K1/K2 зафиксированы в контракте до фикса |
| AC-3 | ✓ (принято как заявлено) | Maestro 4/4 + check-90 FAIL=0 |
| AC-4 | ✓ (принято как заявлено) | мутации круга 1 m1–m4/m6; полнота плана ограничена (§3) |
| Ревью круга 3 §5.1 (K1) | выполнено | `outerWasEmpty` по старому outer; batch/однострочный/`\n` корректны, тесты закрепляют |
| Ревью круга 3 §5.2 (K2) | выполнено | кламп в `mcFallbackEdit` покрывает все fallback-пути, верх клампится, null-режим прежний |
| Ревью круга 3 §5.4 (D7/N2/N3) | выполнено | отложены обоснованно, не усугублены |

## 5. Рекомендации круга 4

1. K1/K2 закрыты — препятствий к закрытию T-373 со стороны ревью нет (при
   подтверждении владельца/dogfood). Новых находок нет.
2. Остаточные пробелы покрытия §2.2 (N4 fallback DeleteForward, оконный N5) и
   отложенные D7/N2/N3 — по решению владельца, отдельными задачами; круг 4 их
   не усугубил.
3. Наблюдение §2.1 (null-паритет delete-all) и §2.3 (Region raw-length) —
   информативно; действий не требуют.

## 6. Приложение: проверенные файлы круга 4

- diff `8ace96d`: EditorViewModel.kt (+27/−7: K1 `outerWasEmpty` + условие
  N1-блока; K2 кламп `[B,E]` в `mcFallbackEdit`), EditorViewModelNarrowingEndTest.kt
  (+75: гарнесс `windowedNarrowed` + 3 JVM K1/N1-оконный/K2), task-файл
  (амандменты круга 4 + отчёт).
- Контекст (трассировка downstream, не менялся): EditorBuffer.kt
  (`insertAtBoundary`/`grownWindow`/`replaceWindowEditPreservingEndings`/
  `windowText`), EditWindowController.kt (`setOuterBounds`/`setWindow`/
  `onDocumentChanged` пустых bounds, `EditWindowPolicy` targetLines/byte-cap),
  `canonicalizeNarrowingEnd`/`keepNarrowingCoveringWindow`/`revalidateWindow`/
  `mcImeEdit`/`mcFanOutOverlaps`/`applyMcEdit` (noop-guard m-1)/`movePointTo`/
  `mcMarkLines`/`mcBounds`, McImeDiff.kt (`McImeEdit.DeleteBackward/DeleteForward`).