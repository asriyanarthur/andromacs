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